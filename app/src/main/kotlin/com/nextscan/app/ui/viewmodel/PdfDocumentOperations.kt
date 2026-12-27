package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.EditablePdfPage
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
) {
  private suspend fun <T> runCpu(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runCpuTask(block) else withContext(Dispatchers.Default) { block() }

  private suspend fun readPdf(doc: PdfDocumentEntry): Result<ByteArray> =
    repository.readDocumentBytes(doc, isLowRamTier = isLowRamTier)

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

  suspend fun appendPdfBytes(
    doc: PdfDocumentEntry,
    extraPdfBytes: ByteArray,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, extraPdfBytes))
        .getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_ampliado", merged, initialFolder = doc.folder)
    }

  suspend fun appendBlankA4Page(doc: PdfDocumentEntry): Result<PdfDocumentEntry> =
    runCpu {
      val blank = engine.buildBlankA4Pdf().getOrElse { return@runCpu Result.failure(it) }
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, blank)).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_ampliado", merged, initialFolder = doc.folder)
    }

  suspend fun appendFramedImagePage(
    doc: PdfDocumentEntry,
    uri: Uri,
    scaleFraction: Float,
    preserveOriginalResolution: Boolean,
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
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, imagePagePdf)).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_ampliado", merged, initialFolder = doc.folder)
    }

  suspend fun stampSignature(
    doc: PdfDocumentEntry,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val stamped = engine.stampSignatureOnPdf(raw, signaturePng, placement)
        .getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_firmado", stamped, initialFolder = doc.folder)
    }

  suspend fun stripMetadata(doc: PdfDocumentEntry): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val clean = engine.stripPdfMetadata(raw).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_limpio", clean, initialFolder = doc.folder)
    }

  suspend fun addTextAnnotation(doc: PdfDocumentEntry, annotation: PdfTextAnnotation): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addTextAnnotationOnPdf(raw, annotation).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_anotado", out, initialFolder = doc.folder)
    }

  suspend fun applyRichTextBox(doc: PdfDocumentEntry, spec: PdfRichTextBoxSpec): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.applyRichTextBoxOnPdf(raw, spec).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_editado", out, initialFolder = doc.folder)
    }

  suspend fun stampImageOverlay(doc: PdfDocumentEntry, uri: Uri, spec: PdfImageOverlaySpec): Result<PdfDocumentEntry> =
    runCpu {
      val (name, imgBytes) = repository.readUriBytesBounded(uri).getOrElse { return@runCpu Result.failure(it) }
      DocumentSecurityValidator.validateImageBytes(imgBytes).onFailure { err ->
        return@runCpu Result.failure(IllegalArgumentException("«$name»: ${err.message ?: "Imagen no válida."}", err))
      }
      val normalized = ExifNormalizer.normalizeIfNeeded(imgBytes)
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.stampImageOnPdf(raw, normalized, spec).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_imagen", out, initialFolder = doc.folder)
    }

  suspend fun addHighlight(doc: PdfDocumentEntry, highlight: PdfHighlightPlacement): Result<PdfDocumentEntry> =
    addHighlightsBatch(doc, listOf(highlight))

  suspend fun addHighlightsBatch(doc: PdfDocumentEntry, highlights: List<PdfHighlightPlacement>): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addHighlightsBatchOnPdf(raw, highlights).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_resaltado", out, initialFolder = doc.folder)
    }

  suspend fun addWatermark(doc: PdfDocumentEntry, watermarkText: String): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addWatermarkToPdf(raw, watermarkText).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_marca", out, initialFolder = doc.folder)
    }

  suspend fun addPageNumbers(doc: PdfDocumentEntry): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val out = engine.addPageNumbersToPdf(raw).getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_numerado", out, initialFolder = doc.folder)
    }

  /** Comprime imágenes incrustadas de un PDF existente sin rasterizar texto vectorial. */
  suspend fun compressExistingPdf(
    doc: PdfDocumentEntry,
    profile: PdfExportProfile = PdfExportProfile.LIGERA,
  ): Result<PdfDocumentEntry> =
    runCpu {
      val raw = readPdf(doc).getOrElse { return@runCpu Result.failure(it) }
      val compressed =
        engine.compressExistingPdf(raw, profile.maxSidePx, profile.jpegQuality)
          .getOrElse { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_comprimido", compressed, initialFolder = doc.folder)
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
