package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import java.io.File
import java.util.UUID

/**
 * Operaciones del lote de escaneo óptico y compilación controlada a PDF multipágina A4 / Modo Cédula
 * con perfiles de compresión (`< 2 MB`) y programación por lotes que evita saturar CPU/RAM.
 */
internal class ScanBatchOperations(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val perfProfile: DevicePerformanceProfile,
  private val scheduler: ProcessingScheduler = ProcessingScheduler(perfProfile),
) {
  suspend fun importImageUrisBatch(
    uris: List<Uri>,
    filter: ScanFilterMode,
    onProgress: (String) -> Unit = {},
  ): Result<List<ScannedPageItem>> {
    if (uris.size > DocumentSecurityValidator.MAX_IMPORT_IMAGE_BATCH) {
      return Result.failure(
        IllegalArgumentException(
          "Puedes importar hasta ${DocumentSecurityValidator.MAX_IMPORT_IMAGE_BATCH} fotos a la vez.",
        ),
      )
    }
    val total = uris.size
    val added = ArrayList<ScannedPageItem>(total)
    for ((idx, uri) in uris.withIndex()) {
      onProgress(if (total > 1) "Verificando y mejorando foto ${idx + 1} de $total…" else "Verificando foto seleccionada…")
      val (name, bytes) = repository.readUriBytesBounded(uri).getOrElse { return Result.failure(it) }
      DocumentSecurityValidator.validateImageBytes(bytes).onFailure { err ->
        val reason = err.message ?: "La imagen no es válida."
        return Result.failure(IllegalArgumentException("«$name»: $reason", err))
      }
      val item = processIncomingImage(bytes, filter).getOrElse { return Result.failure(it) }
      added.add(item)
      if (idx + 1 < total) scheduler.breatheBetweenHeavySteps()
    }
    return Result.success(added)
  }

  suspend fun processIncomingImage(rawBytes: ByteArray, filter: ScanFilterMode): Result<ScannedPageItem> =
    scheduler.runCpuTask {
      val normalizedBytes = ExifNormalizer.normalizeIfNeeded(rawBytes)
      val diagnosis = engine.inspectImageOptical(normalizedBytes).getOrElse { return@runCpuTask Result.failure(it) }
      val effectiveSide = adaptiveMaxSide(perfProfile.recommendedMaxScanSidePx)
      val processed =
        engine.processDocumentPage(
          inputBytes = normalizedBytes,
          quad = diagnosis.suggestedQuad,
          filterMode = filter,
          maxSidePx = effectiveSide,
          jpegQuality = perfProfile.recommendedJpegQuality,
        ).getOrElse { return@runCpuTask Result.failure(it) }
      val rawFile = repository.saveDraftBytes("raw", "img", normalizedBytes).getOrElse { return@runCpuTask Result.failure(it) }
      val outFile = repository.saveDraftBytes("page", "jpg", processed).getOrElse { return@runCpuTask Result.failure(it) }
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

  /** Modo Libro: normaliza EXIF, divide una captura horizontal por el lomo central y genera 2 páginas en orden. */
  suspend fun processBookSpread(rawBytes: ByteArray, filter: ScanFilterMode): Result<List<ScannedPageItem>> {
    val split =
      scheduler.runCpuTask {
        val normalized = ExifNormalizer.normalizeIfNeeded(rawBytes)
        engine.splitBookSpreadJpeg(normalized)
      }.getOrElse { return Result.failure(it) }
    val leftPage = processIncomingImage(split.first, filter).getOrElse { return Result.failure(it) }
    scheduler.breatheBetweenHeavySteps()
    val rightPage = processIncomingImage(split.second, filter).getOrElse { return Result.failure(it) }
    return Result.success(listOf(leftPage, rightPage))
  }

  suspend fun reprocessPage(
    target: ScannedPageItem,
    newFilter: ScanFilterMode,
    newQuad: DocumentQuadModel?,
  ): Result<ScannedPageItem> =
    scheduler.runCpuTask {
      val rawBytes = runCatching { File(target.rawImagePath).readBytes() }
        .getOrElse { return@runCpuTask Result.failure(IllegalStateException("El borrador original ya no existe.")) }
      val quad = newQuad ?: target.quad
      val effectiveSide = adaptiveMaxSide(perfProfile.recommendedMaxScanSidePx)
      val processed =
        engine.processDocumentPage(
          inputBytes = rawBytes,
          quad = quad,
          filterMode = newFilter,
          maxSidePx = effectiveSide,
          jpegQuality = perfProfile.recommendedJpegQuality,
        ).getOrElse { return@runCpuTask Result.failure(it) }
      val outFile = repository.saveDraftBytes("page", "jpg", processed).getOrElse { return@runCpuTask Result.failure(it) }
      repository.deleteDraftPaths(listOf(target.processedJpegPath))
      Result.success(target.copy(processedJpegPath = outFile.absolutePath, quad = quad, filterMode = newFilter))
    }

  /**
   * Compila las páginas capturadas en bytes de un PDF multipágina A4 (o Modo Cédula) procesando
   * de una página a la vez bajo [ProcessingScheduler] con progreso en tiempo real.
   */
  suspend fun buildPdfBytesFromBatch(
    pages: List<ScannedPageItem>,
    idCardMode: Boolean,
    exportProfile: PdfExportProfile,
    onProgress: (String) -> Unit = {},
  ): Result<ByteArray> {
    if (pages.isEmpty()) {
      return Result.failure(IllegalArgumentException("Agrega al menos una página escaneada antes de generar el PDF."))
    }
    val baseMaxSide = minOf(exportProfile.maxSidePx, perfProfile.recommendedMaxScanSidePx.coerceAtLeast(1600))
    val effectiveQuality = exportProfile.jpegQuality
    val needsReencode =
      baseMaxSide != perfProfile.recommendedMaxScanSidePx ||
        effectiveQuality != perfProfile.recommendedJpegQuality

    val total = pages.size
    val jpegs = ArrayList<ByteArray>(total)
    for (idx in pages.indices) {
      val page = pages[idx]
      onProgress("Preparando página ${idx + 1} de $total (${exportProfile.label})…")
      val pageBytes =
        scheduler.runCpuTask {
          resolvePageJpeg(page, needsReencode, adaptiveMaxSide(baseMaxSide), effectiveQuality)
        }.getOrElse { return Result.failure(it) }
      jpegs.add(pageBytes)
      if (idx + 1 < total) {
        scheduler.breatheBetweenHeavySteps()
      }
    }

    onProgress(if (idCardMode) "Armando hoja A4 de cédula…" else "Compilando PDF de $total ${if (total == 1) "página" else "páginas"}…")
    return scheduler.runCpuTask {
      if (idCardMode) {
        engine.buildIdCardPdf(jpegs[0], jpegs[1])
      } else {
        engine.buildPdfFromJpegs(jpegs)
      }
    }
  }

  /**
   * Compila un lote de imágenes capturadas directamente desde archivos locales en disco hacia un
   * PDF multipágina A4 en streaming (una sola página decodificada en RAM a la vez) y lo guarda
   * atómicamente en la bóveda local.
   */
  suspend fun compileCapturedImageFilesToLocalPdf(
    imageFiles: List<File>,
    documentName: String,
    exportProfile: PdfExportProfile = PdfExportProfile.EQUILIBRADA,
    onProgress: (String) -> Unit = {},
  ): Result<PdfDocumentEntry> {
    val maxSide = adaptiveMaxSide(exportProfile.maxSidePx)
    val pdfBytes =
      if (engine.supportsNativePdfBatch) {
        val jpegs =
          scheduler.mapSequentiallyThrottled(
            items = imageFiles,
            onProgress = { cur, tot -> onProgress("Preparando página $cur de $tot…") },
          ) { _, file ->
            file.readBytes()
          }
        onProgress("Compilando PDF multipágina…")
        scheduler.runCpuTask { engine.buildPdfFromJpegs(jpegs) }
      } else {
        LocalMultiPagePdfCompiler.compileImageFilesToPdf(
          imageFiles = imageFiles,
          maxSidePx = maxSide,
          scheduler = scheduler,
          onProgress = { cur, tot -> onProgress("Compilando página $cur de $tot en PDF…") },
        )
      }.getOrElse { return Result.failure(it) }

    onProgress("Guardando PDF en almacenamiento local…")
    return repository.savePdfAtomic(documentName, pdfBytes)
  }

  suspend fun exportBatch(
    pages: List<ScannedPageItem>,
    documentName: String,
    idCardMode: Boolean,
    exportProfile: PdfExportProfile = PdfExportProfile.EQUILIBRADA,
    onProgress: (String) -> Unit = {},
  ): Result<PdfDocumentEntry> {
    val pdfBytes = buildPdfBytesFromBatch(pages, idCardMode, exportProfile, onProgress)
      .getOrElse { return Result.failure(it) }
    onProgress("Guardando PDF en almacenamiento local…")
    return repository.savePdfAtomic(documentName, pdfBytes)
  }

  private fun resolvePageJpeg(
    page: ScannedPageItem,
    needsReencode: Boolean,
    effectiveMaxSide: Int,
    effectiveQuality: Int,
  ): Result<ByteArray> {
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
        reencoded.getOrNull()?.let { return Result.success(it) }
      }
    }
    return runCatching { File(page.processedJpegPath).readBytes() }
      .recoverCatching { throw IllegalStateException("Falta un archivo temporal de página.", it) }
  }

  private fun adaptiveMaxSide(requestedSidePx: Int): Int =
    if (MemoryGuard.isHeapPressureHigh()) minOf(requestedSidePx, 1400) else requestedSidePx

  companion object {
    fun applyCapturedPages(
      state: NextScanUiState,
      added: List<ScannedPageItem>,
      isBook: Boolean,
      filter: ScanFilterMode,
    ): NextScanUiState {
      val msg =
        if (isBook) "Modo Libro: 2 páginas añadidas (${filter.label})."
        else "Página ${state.scannedPages.size + 1} procesada (${added.first().filterMode.label})."
      return state.copy(
        isBusy = false, busyMessage = "", scannedPages = state.scannedPages + added,
        opticalAdvice = added.last().adviceEs, errorMessage = null, statusMessage = msg,
      )
    }

    fun applyImportedPages(state: NextScanUiState, added: List<ScannedPageItem>): NextScanUiState {
      val unit = if (added.size == 1) "página añadida" else "páginas añadidas"
      return state.copy(
        isBusy = false, busyMessage = "", scannedPages = state.scannedPages + added,
        opticalAdvice = added.last().adviceEs, errorMessage = null, statusMessage = "${added.size} $unit al lote.",
      )
    }

    fun applyReprocessedPage(
      state: NextScanUiState,
      pageId: String,
      updated: ScannedPageItem,
      hasCustomQuad: Boolean,
    ): NextScanUiState =
      state.copy(
        isBusy = false, busyMessage = "", errorMessage = null,
        scannedPages = state.scannedPages.map { p -> if (p.id == pageId) updated else p },
        statusMessage = if (hasCustomQuad) "Recorte y filtro actualizados." else "Filtro: ${updated.filterMode.label}.",
      )

    fun applyExportedPdf(
      state: NextScanUiState,
      docs: List<PdfDocumentEntry>,
      entry: PdfDocumentEntry,
    ): NextScanUiState =
      state.copy(
        isBusy = false, busyMessage = "", scannedPages = emptyList(), opticalAdvice = "",
        documents = docs, selectedTab = com.nextscan.app.domain.model.NextScanTab.DOCUMENTOS,
        statusMessage = "PDF guardado: ${entry.displayName} (${entry.pageCount} pág.).", errorMessage = null,
      )
  }
}
