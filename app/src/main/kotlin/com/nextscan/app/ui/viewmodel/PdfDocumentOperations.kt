package com.nextscan.app.ui.viewmodel

import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Operaciones puras de edición estructural, limpieza de metadatos y unión de PDFs,
 * separadas de [NextScanViewModel] para mantener modularidad estricta (`≤ 400` líneas).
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
      val raw = runCatching { File(doc.filePath).readBytes() }
        .getOrElse { return@withContext Result.failure(IllegalStateException("No se encontró el PDF original.")) }
      val edited = engine.reorderAndTransformPdf(raw, specs).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_editado", edited)
    }

  suspend fun stripMetadata(doc: PdfDocumentEntry): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val raw = runCatching { File(doc.filePath).readBytes() }
        .getOrElse { return@withContext Result.failure(IllegalStateException("No se encontró el PDF.")) }
      val clean = engine.stripPdfMetadata(raw).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("${doc.displayName}_limpio", clean)
    }

  suspend fun mergeDocuments(selected: List<PdfDocumentEntry>): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val pdfBytesList =
        selected.map { doc ->
          runCatching { File(doc.filePath).readBytes() }
            .getOrElse { return@withContext Result.failure(IllegalStateException("No se pudo leer ${doc.displayName}.")) }
        }
      val merged = engine.mergePdfs(pdfBytesList).getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic("Unido_${selected.first().displayName}", merged)
    }
}
