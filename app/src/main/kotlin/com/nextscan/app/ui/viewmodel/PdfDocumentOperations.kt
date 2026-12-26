package com.nextscan.app.ui.viewmodel

import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfSignaturePlacement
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

  suspend fun mergeDocuments(selected: List<PdfDocumentEntry>): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val pdfBytesList =
        selected.map { doc ->
          repository.readDocumentBytes(doc).getOrElse { return@withContext Result.failure(it) }
        }
      val merged = engine.mergePdfs(pdfBytesList).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("Unido_${selected.first().displayName}", merged)
    }
}
