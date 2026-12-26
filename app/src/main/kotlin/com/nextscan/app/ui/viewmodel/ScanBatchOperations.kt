package com.nextscan.app.ui.viewmodel

import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Operaciones del lote de escaneo óptico y exportación a PDF A4 / Modo Cédula con perfiles
 * deterministas de compresión (incluyendo «Ligera < 2 MB» para trámites).
 */
internal class ScanBatchOperations(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val perfProfile: DevicePerformanceProfile,
) {
  suspend fun processIncomingImage(rawBytes: ByteArray, filter: ScanFilterMode): Result<ScannedPageItem> =
    withContext(Dispatchers.Default) {
      val diagnosis = engine.inspectImageOptical(rawBytes).getOrElse { return@withContext Result.failure(it) }
      val processed =
        engine.processDocumentPage(
          inputBytes = rawBytes,
          quad = diagnosis.suggestedQuad,
          filterMode = filter,
          maxSidePx = perfProfile.recommendedMaxScanSidePx,
          jpegQuality = perfProfile.recommendedJpegQuality,
        ).getOrElse { return@withContext Result.failure(it) }
      val rawFile = repository.saveDraftBytes("raw", "img", rawBytes).getOrElse { return@withContext Result.failure(it) }
      val outFile = repository.saveDraftBytes("page", "jpg", processed).getOrElse { return@withContext Result.failure(it) }
      Result.success(
        ScannedPageItem(
          id = UUID.randomUUID().toString(),
          rawImagePath = rawFile.absolutePath,
          processedJpegPath = outFile.absolutePath,
          quad = diagnosis.suggestedQuad,
          filterMode = filter,
          adviceEs = diagnosis.adviceEs,
        ),
      )
    }

  suspend fun reprocessPage(
    target: ScannedPageItem,
    newFilter: ScanFilterMode,
    newQuad: DocumentQuadModel?,
  ): Result<ScannedPageItem> =
    withContext(Dispatchers.Default) {
      val rawBytes = runCatching { File(target.rawImagePath).readBytes() }
        .getOrElse { return@withContext Result.failure(IllegalStateException("El borrador original ya no existe.")) }
      val quad = newQuad ?: target.quad
      val processed =
        engine.processDocumentPage(
          inputBytes = rawBytes,
          quad = quad,
          filterMode = newFilter,
          maxSidePx = perfProfile.recommendedMaxScanSidePx,
          jpegQuality = perfProfile.recommendedJpegQuality,
        ).getOrElse { return@withContext Result.failure(it) }
      val outFile = repository.saveDraftBytes("page", "jpg", processed).getOrElse { return@withContext Result.failure(it) }
      repository.deleteDraftPaths(listOf(target.processedJpegPath))
      Result.success(target.copy(processedJpegPath = outFile.absolutePath, quad = quad, filterMode = newFilter))
    }

  suspend fun buildPdfBytesFromBatch(
    pages: List<ScannedPageItem>,
    idCardMode: Boolean,
    exportProfile: PdfExportProfile,
  ): Result<ByteArray> =
    withContext(Dispatchers.Default) {
      val effectiveMaxSide = minOf(exportProfile.maxSidePx, perfProfile.recommendedMaxScanSidePx.coerceAtLeast(1600))
      val effectiveQuality = exportProfile.jpegQuality
      val needsReencode =
        effectiveMaxSide != perfProfile.recommendedMaxScanSidePx ||
          effectiveQuality != perfProfile.recommendedJpegQuality

      val jpegs =
        pages.map { page ->
          val rawFile = File(page.rawImagePath)
          if (needsReencode && rawFile.exists()) {
            val rawBytes = runCatching { rawFile.readBytes() }.getOrNull()
            if (rawBytes != null && rawBytes.isNotEmpty()) {
              val reencoded =
                engine.processDocumentPage(
                  inputBytes = rawBytes,
                  quad = page.quad,
                  filterMode = page.filterMode,
                  maxSidePx = effectiveMaxSide,
                  jpegQuality = effectiveQuality,
                )
              reencoded.getOrNull()?.let { return@map it }
            }
          }
          runCatching { File(page.processedJpegPath).readBytes() }
            .getOrElse { return@withContext Result.failure(IllegalStateException("Falta un archivo temporal de página.")) }
        }
      if (idCardMode) {
        engine.buildIdCardPdf(jpegs[0], jpegs[1])
      } else {
        engine.buildPdfFromJpegs(jpegs)
      }
    }

  suspend fun exportBatch(
    pages: List<ScannedPageItem>,
    documentName: String,
    idCardMode: Boolean,
    exportProfile: PdfExportProfile = PdfExportProfile.EQUILIBRADA,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.Default) {
      val pdfBytes = buildPdfBytesFromBatch(pages, idCardMode, exportProfile)
        .getOrElse { return@withContext Result.failure(it) }
      repository.savePdfAtomic(documentName, pdfBytes)
    }
}
