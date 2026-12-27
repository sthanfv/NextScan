package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.BlankPdfCreationSpec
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
  private suspend fun <T> runCpu(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runCpuTask(block) else withContext(Dispatchers.Default) { block() }

  private suspend fun readPdf(doc: PdfDocumentEntry): Result<ByteArray> =
    repository.readDocumentBytes(doc, isLowRamTier = isLowRamTier)

  private suspend fun persistEditorMutation(
    activeDoc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry?,
    editedBytes: ByteArray,
    legacySuffix: String,
    stepCount: Int = 0,
  ): Result<PdfDocumentEntry> {
    if (draftManager != null && sourceDoc != null) {
      return draftManager.recordBinaryEdit(sourceDoc, editedBytes, stepCount)
    }
    return repository.savePdfAtomic("${activeDoc.displayName}_$legacySuffix", editedBytes, initialFolder = activeDoc.folder)
  }

  private fun isIdentityPageOrder(doc: PdfDocumentEntry, specs: List<EditablePdfPage>): Boolean =
    specs.size == doc.pageCount &&
      specs.withIndex().all { (idx, p) -> p.sourcePage1Based == idx + 1 && p.extraRotationDeg == 0 }

  /**
   * Lee el PDF activo y materializa cualquier rotación o reordenamiento estructural pendiente
   * antes de ejecutar una mutación binaria, evitando pérdida silenciosa de cambios de página.
   */
  private suspend fun readPdfMaterialized(
    doc: PdfDocumentEntry,
    pendingPages: List<EditablePdfPage>,
  ): Result<ByteArray> {
    val raw = readPdf(doc).getOrElse { return Result.failure(it) }
    if (pendingPages.isEmpty() || isIdentityPageOrder(doc, pendingPages)) return Result.success(raw)
    return engine.reorderAndTransformPdf(raw, pendingPages)
  }

  /** Crea un nuevo documento PDF en blanco desde cero e inicia su sesión de borrador vivo. */
  suspend fun createNewBlankPdfSession(spec: BlankPdfCreationSpec): Result<PdfDocumentEntry> =
    runCpu {
      val blankBytes =
        engine.buildBlankPdf(spec.pageWidthPt, spec.pageHeightPt, spec.initialPages)
          .getOrElse { return@runCpu Result.failure(it) }
      val cleanTitle = spec.title.trim().ifBlank { "Documento_Nuevo" }
      val dm = draftManager
      if (dm != null) {
        dm.startNewBlankSession(cleanTitle, spec.folder, blankBytes, spec.initialPages)
      } else {
        repository.savePdfAtomic(cleanTitle, blankBytes, initialFolder = spec.folder)
      }
    }

  /** Compone múltiples capas (textos, imágenes, firmas y resaltados) sobre una página en un solo paso. */
  suspend fun composePageLayers(
    doc: PdfDocumentEntry,
    batch: PageCompositionBatch,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val composed = engine.composePageLayersOnPdf(raw, batch).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, composed, "compuesto", stepCount)
    }

  /** Consolida el borrador vivo (y cualquier reordenamiento pendiente) guardando el documento final. */
  suspend fun commitEditorSessionOverwrite(
    activeDoc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry,
    specs: List<EditablePdfPage>,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val finalBytes = readPdfMaterialized(activeDoc, specs).getOrElse { return@runCpu Result.failure(it) }
      // Solo envía a papelera si existe un documento previo en bóveda (los PDFs nuevos se guardan directo)
      if (sourceDoc.filePath.isNotBlank() && java.io.File(sourceDoc.filePath).exists()) {
        repository.moveDocumentToTrash(sourceDoc)
      }
      val saved = repository.savePdfAtomic(sourceDoc.displayName, finalBytes, initialFolder = sourceDoc.folder)
      if (saved.isSuccess) draftManager?.discardSession()
      saved
    }

  /** Consolida el borrador vivo guardándolo como un nuevo PDF con el nombre exacto elegido por el usuario. */
  suspend fun commitEditorSessionAsCopy(
    activeDoc: PdfDocumentEntry,
    specs: List<EditablePdfPage>,
    customName: String,
    folder: String,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(activeDoc).getOrElse { return@runCpu Result.failure(it) }
      val finalBytes =
        if (specs.isNotEmpty() && !isIdentityPageOrder(activeDoc, specs)) {
          engine.reorderAndTransformPdf(raw, specs).getOrElse { return@runCpu Result.failure(it) }
        } else {
          raw
        }
      val saved = repository.savePdfAtomic(customName, finalBytes, initialFolder = folder)
      if (saved.isSuccess) draftManager?.discardSession()
      saved
    }

  suspend fun saveReorderedPdf(
    doc: PdfDocumentEntry,
    specs: List<EditablePdfPage>,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val edited = engine.reorderAndTransformPdf(raw, specs).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_editado", edited, initialFolder = doc.folder)
    }

  suspend fun extractPageRange(
    doc: PdfDocumentEntry,
    fromPage1Based: Int,
    toPage1Based: Int,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val extracted = engine.splitPdfRange(raw, fromPage1Based, toPage1Based)
        .getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_p${fromPage1Based}_${toPage1Based}", extracted, initialFolder = doc.folder)
    }

  /** Extrae un subconjunto arbitrario (incluso no contiguo) de páginas a un nuevo PDF sin rasterizar. */
  suspend fun extractSelectedPages(
    doc: PdfDocumentEntry,
    selectedSpecs: List<EditablePdfPage>,
  ): Result<PdfDocumentEntry> =
    runCpu {
      if (selectedSpecs.isEmpty()) return@runCpu Result.failure(IllegalArgumentException("Selecciona al menos una página para extraer."))
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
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
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, extraPdfBytes)).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, merged, "ampliado", stepCount)
    }

  suspend fun appendBlankA4Page(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val blank = engine.buildBlankA4Pdf().getOrElse { return@runCpu Result.failure(it) }
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, blank)).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, merged, "ampliado", stepCount)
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
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, imagePagePdf)).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, merged, "ampliado", stepCount)
    }

  suspend fun stampSignature(
    doc: PdfDocumentEntry,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val stamped = engine.stampSignatureOnPdf(raw, signaturePng, placement).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, stamped, "firmado", stepCount)
    }

  suspend fun stripMetadata(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val clean = engine.stripPdfMetadata(raw).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, clean, "limpio", stepCount)
    }

  suspend fun addTextAnnotation(
    doc: PdfDocumentEntry,
    annotation: PdfTextAnnotation,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addTextAnnotationOnPdf(raw, annotation).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, out, "anotado", stepCount)
    }

  suspend fun applyRichTextBox(
    doc: PdfDocumentEntry,
    spec: PdfRichTextBoxSpec,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.applyRichTextBoxOnPdf(raw, spec).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, out, "editado", stepCount)
    }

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
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.stampImageOnPdf(raw, normalized, spec).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, out, "imagen", stepCount)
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
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addHighlightsBatchOnPdf(raw, highlights).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, out, "resaltado", stepCount)
    }

  suspend fun addWatermark(
    doc: PdfDocumentEntry,
    watermarkText: String,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addWatermarkToPdf(raw, watermarkText).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, out, "marca", stepCount)
    }

  suspend fun addPageNumbers(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addPageNumbersToPdf(raw).getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, out, "numerado", stepCount)
    }

  /** Comprime imágenes incrustadas de un PDF existente sin rasterizar texto vectorial. */
  suspend fun compressExistingPdf(
    doc: PdfDocumentEntry,
    profile: PdfExportProfile = PdfExportProfile.LIGERA,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdfMaterialized(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val compressed =
        engine.compressExistingPdf(raw, profile.maxSidePx, profile.jpegQuality)
          .getOrElse { return@runCpu Result.failure(it) }
      persistEditorMutation(doc, sourceDoc, compressed, "comprimido", stepCount)
    }

  suspend fun mergeDocuments(
    selected: List<PdfDocumentEntry>,
    onProgress: (String) -> Unit = {},
  ): Result<PdfDocumentEntry> {
    val pdfBytesList = ArrayList<ByteArray>(selected.size)
    for ((idx, doc) in selected.withIndex()) {
      onProgress("Leyendo documento ${idx + 1} de ${selected.size}…")
      val bytes = readPdf(doc).getOrElse { return Result.failure(it) }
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
