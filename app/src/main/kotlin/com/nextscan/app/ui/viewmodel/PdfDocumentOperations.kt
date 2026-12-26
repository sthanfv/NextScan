package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Operaciones puras de edición estructural, extracción de rangos, inserción de páginas,
 * estampado de firma manuscrita, limpieza de metadatos y unión de PDFs.
 */
internal class PdfDocumentOperations(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
) {
  suspend fun saveReorderedPdf(
    doc: PdfDocumentEntry,
    specs: List<EditablePdfPage>,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val edited = engine.reorderAndTransformPdf(raw, specs).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_editado", edited)
    }

  suspend fun extractPageRange(
    doc: PdfDocumentEntry,
    fromPage1Based: Int,
    toPage1Based: Int,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val extracted = engine.splitPdfRange(raw, fromPage1Based, toPage1Based)
        .getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_p${fromPage1Based}_${toPage1Based}", extracted)
    }

  suspend fun appendPdfBytes(
    doc: PdfDocumentEntry,
    extraPdfBytes: ByteArray,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val merged = engine.mergePdfs(listOf(raw, extraPdfBytes))
        .getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_ampliado", merged)
    }

  suspend fun stampSignature(
    doc: PdfDocumentEntry,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val stamped = engine.stampSignatureOnPdf(raw, signaturePng, placement)
        .getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_firmado", stamped)
    }

  suspend fun stripMetadata(doc: PdfDocumentEntry): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val clean = engine.stripPdfMetadata(raw).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_limpio", clean)
    }

  suspend fun addTextAnnotation(doc: PdfDocumentEntry, annotation: PdfTextAnnotation): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val out = engine.addTextAnnotationOnPdf(raw, annotation).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_anotado", out)
    }

  suspend fun addHighlight(doc: PdfDocumentEntry, highlight: PdfHighlightPlacement): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val out = engine.addHighlightOnPdf(raw, highlight).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_resaltado", out)
    }

  suspend fun addWatermark(doc: PdfDocumentEntry, watermarkText: String): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val out = engine.addWatermarkToPdf(raw, watermarkText).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_marca", out)
    }

  suspend fun addPageNumbers(doc: PdfDocumentEntry): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
      val out = engine.addPageNumbersToPdf(raw).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_numerado", out)
    }

  suspend fun mergeDocuments(selected: List<PdfDocumentEntry>): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val pdfBytesList =
        selected.map { doc ->
          repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
        }
      val merged = engine.mergePdfs(pdfBytesList).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("Unido_${selected.first().displayName}", merged)
    }

  suspend fun importAndMergeExternalUris(uris: List<Uri>): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val readPairs =
        uris.map { uri ->
          repository.readUriBytesBounded(uri).getOrElse { return@withContext Result.failure(it) }
        }
      if (readPairs.size == 1) {
        val (name, bytes) = readPairs.first()
        return@withContext repository.savePdfAtomic(name, bytes)
      }
      val merged = engine.mergePdfs(readPairs.map { it.second }).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("Unido_${readPairs.first().first}", merged)
    }
}
