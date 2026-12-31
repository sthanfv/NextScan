package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Operaciones puras de edición estructural, extracción de rangos, inserción de páginas,
 * estampado de firma manuscrita, limpieza de metadatos y unión de PDFs bajo concurrencia acotada.
 */
internal class PdfDocumentOperations(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val scheduler: ProcessingScheduler? = null,
  private val isLowRamTier: Boolean = false,
  private val draftManager: EditorWorkingDraftManager? = null,
) {
  private val materializer = PdfPageMaterializer(engine, repository, isLowRamTier, draftManager)

  private suspend fun <T> runCpu(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runCpuTask(block) else withContext(Dispatchers.Default) { block() }

  private suspend fun mutateBytes(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry?,
    stepCount: Int,
    pendingPages: List<EditablePdfPage>,
    legacySuffix: String,
    transform: (ByteArray) -> Result<ByteArray>,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = materializer.readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = transform(raw).getOrElse { return@runCpu Result.failure(it) }
      materializer.persistEditorMutation(doc, sourceDoc, out, legacySuffix, stepCount)
    }

  /** Crea un nuevo documento PDF en blanco desde cero e inicia su sesión de borrador vivo. */
  suspend fun createNewBlankPdfSession(spec: BlankPdfCreationSpec): Result<PdfDocumentEntry> =
    runCpu {
      val blankBytes =
        engine.buildBlankPdf(spec.pageWidthPt, spec.pageHeightPt, spec.initialPages)
          .getOrElse { return@runCpu Result.failure(it) }
      val cleanTitle = spec.title.trim().ifBlank { "Documento_Nuevo" }
      val dm = draftManager
      if (dm != null) dm.startNewBlankSession(cleanTitle, spec.folder, blankBytes, spec.initialPages)
      else repository.savePdfAtomic(cleanTitle, blankBytes, initialFolder = spec.folder)
    }

  /** Compone múltiples capas (textos, imágenes, firmas y resaltados) sobre una página en un solo paso. */
  suspend fun composePageLayers(
    doc: PdfDocumentEntry,
    batch: PageCompositionBatch,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "compuesto") { engine.composePageLayersOnPdf(it, batch) }

  /**
   * Paginación automática multipágina en un solo paso atómico:
   * crea las páginas en blanco adicionales necesarias y estampa cada trozo de texto
   * heredando exactamente el estilo (`fontId`, tamaño, alineación, color, fondo).
   */
  suspend fun applyAutoPaginatedText(
    doc: PdfDocumentEntry,
    batch: AutoPaginatedTextBatch,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "paginado") { initialBytes ->
      if (batch.chunks.isEmpty()) return@mutateBytes Result.success(initialBytes)
      val basePageCount = engine.inspectPdfPageCount(initialBytes).getOrDefault(doc.pageCount).coerceAtLeast(1)
      val start = batch.startPage1Based.coerceIn(1, basePageCount)
      val extraPages = (batch.chunks.size - 1).coerceAtLeast(0)
      var working = initialBytes
      if (extraPages > 0) {
        val blankExtra = engine.buildBlankPdf(595f, 842f, extraPages).getOrElse { return@mutateBytes Result.failure(it) }
        working = engine.mergePdfs(listOf(working, blankExtra)).getOrElse { return@mutateBytes Result.failure(it) }
        if (start < basePageCount) {
          // Inserta las páginas nuevas inmediatamente después de la página de inicio para conservar el flujo del documento
          val reordered = buildList(basePageCount + extraPages) {
            for (p in 1..start) add(EditablePdfPage(uid = "p$p", sourcePage1Based = p))
            for (p in (basePageCount + 1)..(basePageCount + extraPages)) add(EditablePdfPage(uid = "n$p", sourcePage1Based = p))
            for (p in (start + 1)..basePageCount) add(EditablePdfPage(uid = "t$p", sourcePage1Based = p))
          }
          working = engine.reorderAndTransformPdf(working, reordered).getOrElse { return@mutateBytes Result.failure(it) }
        }
      }
      val totalPagesAfter = basePageCount + extraPages
      val template = batch.templateTextBox
      for ((idx, chunkText) in batch.chunks.withIndex()) {
        val targetPage = (start + idx).coerceAtMost(totalPagesAfter)
        val layer: PageComposerLayer.TextBox =
          if (idx == 0) {
            template.copy(text = chunkText)
          } else {
            template.copy(
              id = java.util.UUID.randomUUID().toString(),
              xNorm = 0.07f,
              yNorm = 0.065f,
              widthNorm = 0.86f,
              heightNorm = 0.87f,
              text = chunkText,
            )
          }
        val pageLayers =
          if (idx == 0 && batch.firstPageErasePatches.isNotEmpty()) batch.firstPageErasePatches + layer else listOf(layer)
        working = engine.composePageLayersOnPdf(working, PageCompositionBatch(targetPage, pageLayers))
          .getOrElse { return@mutateBytes Result.failure(it) }
      }
      Result.success(working)
    }

  /** Consolida el borrador vivo en dos fases seguras: guarda y verifica primero antes de mover el original a la papelera. */
  suspend fun commitEditorSessionOverwrite(
    activeDoc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry,
    specs: List<EditablePdfPage>,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val finalBytes = materializer.readPdfMaterialized(activeDoc, specs).getOrElse { return@runCpu Result.failure(it) }
      val savedEntry = repository.savePdfAtomic(sourceDoc.displayName, finalBytes, initialFolder = sourceDoc.folder)
        .getOrElse { return@runCpu Result.failure(it) }
      val hadOriginal = sourceDoc.filePath.isNotBlank() && java.io.File(sourceDoc.filePath).exists() &&
        sourceDoc.filePath != savedEntry.filePath
      if (hadOriginal) {
        repository.moveDocumentToTrash(sourceDoc)
      }
      val finalEntry =
        if (hadOriginal && savedEntry.displayName != sourceDoc.displayName) {
          repository.renameDocument(savedEntry, sourceDoc.displayName).getOrDefault(savedEntry)
        } else {
          savedEntry
        }
      draftManager?.discardSession()
      Result.success(finalEntry)
    }

  /** Consolida el borrador vivo guardándolo como un nuevo PDF con el nombre exacto elegido por el usuario. */
  suspend fun commitEditorSessionAsCopy(
    activeDoc: PdfDocumentEntry,
    specs: List<EditablePdfPage>,
    customName: String,
    folder: String,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val finalBytes = materializer.readPdfMaterialized(activeDoc, specs).getOrElse { return@runCpu Result.failure(it) }
      val saved = repository.savePdfAtomic(customName, finalBytes, initialFolder = folder)
      if (saved.isSuccess) draftManager?.discardSession()
      saved
    }

  suspend fun saveReorderedPdf(doc: PdfDocumentEntry, specs: List<EditablePdfPage>): Result<PdfDocumentEntry> =
    runCpu {
      val raw = materializer.readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val edited = engine.reorderAndTransformPdf(raw, specs).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_editado", edited, initialFolder = doc.folder)
    }

  suspend fun extractPageRange(
    doc: PdfDocumentEntry,
    fromPage1Based: Int,
    toPage1Based: Int,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = materializer.readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val extracted = engine.splitPdfRange(raw, fromPage1Based, toPage1Based).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_p${fromPage1Based}_${toPage1Based}", extracted, initialFolder = doc.folder)
    }

  /** Extrae un subconjunto arbitrario (incluso no contiguo) de páginas a un nuevo PDF sin rasterizar. */
  suspend fun extractSelectedPages(doc: PdfDocumentEntry, selectedSpecs: List<EditablePdfPage>): Result<PdfDocumentEntry> =
    runCpu {
      if (selectedSpecs.isEmpty()) return@runCpu Result.failure(IllegalArgumentException("Selecciona al menos una página para extraer."))
      val raw = materializer.readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val extracted = engine.reorderAndTransformPdf(raw, selectedSpecs).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_sel_${selectedSpecs.size}p", extracted, initialFolder = doc.folder)
    }

  suspend fun appendPdfBytes(
    doc: PdfDocumentEntry,
    extraPdfBytes: ByteArray,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "ampliado") { engine.mergePdfs(listOf(it, extraPdfBytes)) }

  suspend fun appendBlankA4Page(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "ampliado") { raw ->
      val blank = engine.buildBlankA4Pdf().getOrElse { return@mutateBytes Result.failure(it) }
      engine.mergePdfs(listOf(raw, blank))
    }

  /** Inserta una hoja en blanco antes, después o al final heredando el tamaño de la página actual. */
  suspend fun insertBlankPageAt(
    doc: PdfDocumentEntry, position: com.nextscan.app.domain.model.BlankPageInsertPosition, referencePage1Based: Int,
    sourceDoc: PdfDocumentEntry? = null, stepCount: Int = 0, pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "ampliado") { raw ->
      com.nextscan.app.data.pdf.PdfBlankPageInserter.insertAt(engine, raw, doc.pageCount, position, referencePage1Based)
    }

  suspend fun appendFramedImagePage(
    doc: PdfDocumentEntry,
    uri: Uri,
    scaleFraction: Float,
    preserveOriginalResolution: Boolean,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val (name, imgBytes) = repository.readUriBytesBounded(uri).getOrElse { return@runCpu Result.failure(it) }
      DocumentSecurityValidator.validateImageBytes(imgBytes).onFailure { err ->
        return@runCpu Result.failure(IllegalArgumentException("«$name»: ${err.message ?: "Imagen no válida."}", err))
      }
      val normalized = ExifNormalizer.normalizeIfNeeded(imgBytes)
      val imagePagePdf =
        LocalMultiPagePdfCompiler.compileCustomFramedImagePageSync(
          imageBytes = normalized,
          scaleFraction = scaleFraction,
          preserveOriginalResolution = preserveOriginalResolution,
        ).getOrElse { return@runCpu Result.failure(it) }
      val raw = materializer.readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, imagePagePdf)).getOrElse { return@runCpu Result.failure(it) }
      materializer.persistEditorMutation(doc, sourceDoc, merged, "ampliado", stepCount)
    }

  suspend fun stampSignature(
    doc: PdfDocumentEntry,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "firmado") { engine.stampSignatureOnPdf(it, signaturePng, placement) }

  suspend fun stripMetadata(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "limpio") { engine.stripPdfMetadata(it) }

  suspend fun addTextAnnotation(
    doc: PdfDocumentEntry,
    annotation: PdfTextAnnotation,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "anotado") { engine.addTextAnnotationOnPdf(it, annotation) }

  suspend fun applyRichTextBox(
    doc: PdfDocumentEntry,
    spec: PdfRichTextBoxSpec,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "editado") { engine.applyRichTextBoxOnPdf(it, spec) }

  suspend fun stampImageOverlay(
    doc: PdfDocumentEntry,
    uri: Uri,
    spec: PdfImageOverlaySpec,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val (name, imgBytes) = repository.readUriBytesBounded(uri).getOrElse { return@runCpu Result.failure(it) }
      DocumentSecurityValidator.validateImageBytes(imgBytes).onFailure { err ->
        return@runCpu Result.failure(IllegalArgumentException("«$name»: ${err.message ?: "Imagen no válida."}", err))
      }
      val normalized = ExifNormalizer.normalizeIfNeeded(imgBytes)
      val raw = materializer.readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.stampImageOnPdf(raw, normalized, spec).getOrElse { return@runCpu Result.failure(it) }
      materializer.persistEditorMutation(doc, sourceDoc, out, "imagen", stepCount)
    }

  suspend fun addHighlight(doc: PdfDocumentEntry, highlight: PdfHighlightPlacement): Result<PdfDocumentEntry> =
    addHighlightsBatch(doc, listOf(highlight))

  suspend fun addHighlightsBatch(
    doc: PdfDocumentEntry,
    highlights: List<PdfHighlightPlacement>,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "resaltado") { engine.addHighlightsBatchOnPdf(it, highlights) }

  suspend fun addWatermark(
    doc: PdfDocumentEntry,
    watermarkText: String,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "marca") { engine.addWatermarkToPdf(it, watermarkText) }

  suspend fun addPageNumbers(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "numerado") { engine.addPageNumbersToPdf(it) }

  /** Comprime imágenes incrustadas de un PDF existente sin rasterizar texto vectorial. */
  suspend fun compressExistingPdf(
    doc: PdfDocumentEntry,
    profile: PdfExportProfile = PdfExportProfile.LIGERA,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    mutateBytes(doc, sourceDoc, stepCount, pendingPages, "comprimido") {
      engine.compressExistingPdf(it, profile.maxSidePx, profile.jpegQuality)
    }

  suspend fun mergeDocuments(
    selected: List<PdfDocumentEntry>,
    onProgress: (String) -> Unit = {},
  ): Result<PdfDocumentEntry> {
    val pdfBytesList = ArrayList<ByteArray>(selected.size)
    for ((idx, doc) in selected.withIndex()) {
      onProgress("Leyendo documento ${idx + 1} de ${selected.size}…")
      val bytes = materializer.readPdf(doc).getOrElse { return Result.failure(it) }
      pdfBytesList.add(bytes)
      if (idx + 1 < selected.size) scheduler?.breatheBetweenHeavySteps()
    }
    onProgress("Uniendo ${selected.size} PDFs sin perder calidad…")
    val merged = runCpu { engine.mergePdfs(pdfBytesList) }.getOrElse { return Result.failure(it) }
    val sharedFolder = selected.map { it.folder }.distinct().singleOrNull().orEmpty()
    return repository.savePdfAtomic("Unido_${selected.first().displayName}", merged, initialFolder = sharedFolder)
  }

  suspend fun importAndMergeExternalUris(
    uris: List<Uri>,
    onProgress: (String) -> Unit = {},
  ): Result<PdfDocumentEntry> {
    if (uris.size > DocumentSecurityValidator.MAX_IMPORT_PDF_BATCH) {
      return Result.failure(
        IllegalArgumentException(
          "Puedes importar hasta ${DocumentSecurityValidator.MAX_IMPORT_PDF_BATCH} documentos a la vez.",
        ),
      )
    }
    val readPairs = ArrayList<Pair<String, ByteArray>>(uris.size)
    for ((idx, uri) in uris.withIndex()) {
      onProgress(if (uris.size > 1) "Verificando documento ${idx + 1} de ${uris.size}…" else "Verificando documento…")
      val pair = repository.readUriBytesBounded(uri).getOrElse { return Result.failure(it) }
      DocumentSecurityValidator.validatePdfBytes(pair.second).onFailure { err ->
        val reason = err.message ?: "El archivo no es un PDF válido."
        return Result.failure(IllegalArgumentException("«${pair.first}»: $reason", err))
      }
      readPairs.add(pair)
      if (idx + 1 < uris.size) scheduler?.breatheBetweenHeavySteps()
    }
    if (readPairs.size == 1) {
      val (name, bytes) = readPairs.first()
      return repository.savePdfAtomic(name, bytes)
    }
    onProgress("Uniendo ${readPairs.size} documentos…")
    val merged = runCpu { engine.mergePdfs(readPairs.map { it.second }) }.getOrElse { return Result.failure(it) }
    return repository.savePdfAtomic("Unido_${readPairs.first().first}", merged)
  }
}
