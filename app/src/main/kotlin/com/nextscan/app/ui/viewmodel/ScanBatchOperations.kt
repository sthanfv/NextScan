package com.nextscan.app.ui.viewmodel

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Operaciones del lote de escaneo óptico y compilación controlada a PDF multipágina A4 / Modo Cédula
 * con perfiles de compresión (`< 2 MB`), rotación rápida, filtro masivo y programación acotada.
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
    currentBatchSize: Int = 0,
    onProgress: (String) -> Unit = {},
  ): Result<List<ScannedPageItem>> {
    if (uris.size > DocumentSecurityValidator.MAX_IMPORT_IMAGE_BATCH) {
      return Result.failure(
        IllegalArgumentException("Puedes importar hasta ${DocumentSecurityValidator.MAX_IMPORT_IMAGE_BATCH} fotos a la vez."),
      )
    }
    if (currentBatchSize + uris.size > MAX_BATCH_PAGES) {
      return Result.failure(
        IllegalArgumentException("El lote admite hasta $MAX_BATCH_PAGES páginas para cuidar la memoria del equipo."),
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
      val rawBytes = runCancelSafeCatching { File(target.rawImagePath).readBytes() }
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

  /** Rota 90° en sentido horario una página del lote (borrador crudo y procesado) liberando memoria. */
  suspend fun rotatePage90(target: ScannedPageItem): Result<ScannedPageItem> =
    scheduler.runCpuTask {
      val rotatedProcessed = rotateJpegFile90(File(target.processedJpegPath), perfProfile.recommendedJpegQuality)
        .getOrElse { return@runCpuTask Result.failure(it) }
      val newProcFile = repository.saveDraftBytes("page", "jpg", rotatedProcessed).getOrElse { return@runCpuTask Result.failure(it) }
      val rawFile = File(target.rawImagePath)
      val rotatedRaw = if (rawFile.exists()) rotateJpegFile90(rawFile, 92).getOrNull() else null
      val newRawPath =
        if (rotatedRaw != null) {
          repository.saveDraftBytes("raw", "img", rotatedRaw).getOrNull()?.absolutePath ?: target.rawImagePath
        } else {
          target.rawImagePath
        }
      val toDelete = buildList {
        add(target.processedJpegPath)
        if (newRawPath != target.rawImagePath) add(target.rawImagePath)
      }
      repository.deleteDraftPaths(toDelete)
      Result.success(
        target.copy(
          rawImagePath = newRawPath,
          processedJpegPath = newProcFile.absolutePath,
          quad = com.nextscan.app.ui.components.QuadStabilityTracker.rotateNormalizedQuad(target.quad, 90),
        ),
      )
    }

  /** Aplica el mismo filtro óptico a todas las páginas del lote de forma secuencial y segura en RAM. */
  suspend fun reprocessAllPagesFilter(
    pages: List<ScannedPageItem>,
    newFilter: ScanFilterMode,
    onProgress: (String) -> Unit = {},
  ): Result<List<ScannedPageItem>> {
    if (pages.isEmpty()) return Result.success(emptyList())
    val updated = ArrayList<ScannedPageItem>(pages.size)
    for ((idx, page) in pages.withIndex()) {
      onProgress("Aplicando ${newFilter.label} (${idx + 1} de ${pages.size})…")
      if (page.filterMode == newFilter) {
        updated.add(page)
      } else {
        val next = reprocessPage(page, newFilter, newQuad = null).getOrElse { return Result.failure(it) }
        updated.add(next)
        if (idx + 1 < pages.size) scheduler.breatheBetweenHeavySteps()
      }
    }
    return Result.success(updated)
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
    if (idCardMode && pages.size != 2) {
      return Result.failure(IllegalArgumentException("Modo Cédula requiere exactamente 2 páginas (frente y reverso)."))
    }
    val baseMaxSide = minOf(exportProfile.maxSidePx, perfProfile.recommendedMaxScanSidePx.coerceAtLeast(1600))
    val effectiveQuality = exportProfile.jpegQuality
    val needsHigherDetail = baseMaxSide > perfProfile.recommendedMaxScanSidePx
    val needsDownscaleOrCompress =
      baseMaxSide < perfProfile.recommendedMaxScanSidePx || effectiveQuality < perfProfile.recommendedJpegQuality

    val total = pages.size
    val jpegs = ArrayList<ByteArray>(total)
    for (idx in pages.indices) {
      val page = pages[idx]
      onProgress("Preparando página ${idx + 1} de $total (${exportProfile.label})…")
      val pageBytes =
        scheduler.runCpuTask {
          resolvePageJpeg(page, needsHigherDetail, needsDownscaleOrCompress, adaptiveMaxSide(baseMaxSide), effectiveQuality)
        }.getOrElse { return Result.failure(it) }
      jpegs.add(pageBytes)
      if (idx + 1 < total) scheduler.breatheBetweenHeavySteps()
    }

    onProgress(if (idCardMode) "Armando hoja A4 de cédula…" else "Compilando PDF de $total ${if (total == 1) "página" else "páginas"}…")
    return scheduler.runCpuTask {
      if (idCardMode) engine.buildIdCardPdf(jpegs[0], jpegs[1]) else engine.buildPdfFromJpegs(jpegs)
    }
  }

  /** Compila un lote de imágenes capturadas directamente desde archivos locales en disco hacia un PDF A4. */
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
          ) { _, file -> file.readBytes() }
        onProgress("Compilando PDF multipágina…")
        scheduler.runCpuTask { engine.buildPdfFromJpegs(jpegs) }
      } else {
        LocalMultiPagePdfCompiler.compileImageFilesToPdf(
          imageFiles = imageFiles, maxSidePx = maxSide, scheduler = scheduler,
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
    targetFolder: String = "",
    onProgress: (String) -> Unit = {},
  ): Result<PdfDocumentEntry> {
    val pdfBytes = buildPdfBytesFromBatch(pages, idCardMode, exportProfile, onProgress)
      .getOrElse { return Result.failure(it) }
    onProgress("Guardando PDF en almacenamiento local…")
    val saved = repository.savePdfAtomic(documentName, pdfBytes).getOrElse { return Result.failure(it) }
    if (targetFolder.isNotBlank()) {
      repository.setDocumentFolder(saved.id, targetFolder)
      return Result.success(saved.copy(folder = targetFolder))
    }
    return Result.success(saved)
  }

  private fun resolvePageJpeg(
    page: ScannedPageItem,
    needsHigherDetail: Boolean,
    needsDownscaleOrCompress: Boolean,
    effectiveMaxSide: Int,
    effectiveQuality: Int,
  ): Result<ByteArray> {
    val procFile = File(page.processedJpegPath)
    if (needsDownscaleOrCompress && !needsHigherDetail && procFile.exists()) {
      downscaleJpegFast(procFile, effectiveMaxSide, effectiveQuality)?.let { return Result.success(it) }
    }
    val rawFile = File(page.rawImagePath)
    if ((needsHigherDetail || needsDownscaleOrCompress) && rawFile.exists()) {
      val rawBytes = runCatching { rawFile.readBytes() }.getOrNull()
      if (rawBytes != null && rawBytes.isNotEmpty()) {
        engine.processDocumentPage(rawBytes, page.quad, page.filterMode, effectiveMaxSide, effectiveQuality)
          .getOrNull()?.let { return Result.success(it) }
      }
    }
    return runCatching { procFile.readBytes() }
      .recoverCatching { throw IllegalStateException("Falta un archivo temporal de página.", it) }
  }

  private fun downscaleJpegFast(file: File, maxSidePx: Int, jpegQuality: Int): ByteArray? =
    runCatching {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
      val opts = BitmapFactory.Options().apply {
        inSampleSize = LocalMultiPagePdfCompiler.computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
      var working = bmp
      try {
        val longest = maxOf(working.width, working.height)
        if (longest > maxSidePx && maxSidePx > 0) {
          val scale = maxSidePx.toFloat() / longest.toFloat()
          val dstW = (working.width * scale).toInt().coerceAtLeast(1)
          val dstH = (working.height * scale).toInt().coerceAtLeast(1)
          val scaled = Bitmap.createScaledBitmap(working, dstW, dstH, true)
          if (scaled !== working) {
            working.recycle()
            working = scaled
          }
        }
        ByteArrayOutputStream().also { working.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(50, 95), it) }.toByteArray()
      } finally {
        if (!working.isRecycled) working.recycle()
      }
    }.getOrNull()

  private fun rotateJpegFile90(file: File, jpegQuality: Int): Result<ByteArray> =
    runCatching {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, bounds)
      val maxSide = adaptiveMaxSide(MAX_ROTATE_SIDE_PX)
      val opts =
        BitmapFactory.Options().apply {
          inSampleSize =
            if (bounds.outWidth > 0 && bounds.outHeight > 0) LocalMultiPagePdfCompiler.computeSampleSize(bounds.outWidth, bounds.outHeight, maxSide)
            else 1
          inPreferredConfig = Bitmap.Config.ARGB_8888
        }
      val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: throw IllegalStateException("No se pudo abrir la imagen para rotarla.")
      try {
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(90f) }, true)
        try {
          ByteArrayOutputStream().also { rotated.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(55, 95), it) }.toByteArray()
        } finally {
          if (rotated !== bmp) rotated.recycle()
        }
      } finally {
        bmp.recycle()
      }
    }

  private fun adaptiveMaxSide(requestedSidePx: Int): Int =
    if (MemoryGuard.isHeapPressureHigh()) minOf(requestedSidePx, 1400) else requestedSidePx

  companion object {
    const val MAX_BATCH_PAGES = 50
    private const val MAX_ROTATE_SIDE_PX = 2800

    fun applyCapturedPages(
      state: NextScanUiState, added: List<ScannedPageItem>, isBook: Boolean, filter: ScanFilterMode, replacePageId: String? = null,
    ): NextScanUiState {
      val idx = if (replacePageId != null) state.scannedPages.indexOfFirst { it.id == replacePageId } else -1
      val nextPages =
        if (idx >= 0 && added.isNotEmpty()) state.scannedPages.toMutableList().apply { this[idx] = added.first() }
        else state.scannedPages + added
      val msg =
        when {
          replacePageId != null -> "Página retomada y actualizada (${added.first().filterMode.label})."
          isBook -> "Modo Libro: 2 páginas añadidas (${filter.label})."
          else -> "Página ${nextPages.size} lista en el lote (${added.first().filterMode.label})."
        }
      return state.copy(
        scannedPages = nextPages, retakingPageId = if (replacePageId != null) null else state.retakingPageId,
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

    fun applyReprocessedPage(state: NextScanUiState, pageId: String, updated: ScannedPageItem, hasCustomQuad: Boolean): NextScanUiState =
      state.copy(
        isBusy = false, busyMessage = "", errorMessage = null,
        scannedPages = state.scannedPages.map { p -> if (p.id == pageId) updated else p },
        statusMessage = if (hasCustomQuad) "Recorte y filtro actualizados." else "Filtro: ${updated.filterMode.label}.",
      )

    fun applyExportedPdf(state: NextScanUiState, docs: List<PdfDocumentEntry>, entry: PdfDocumentEntry): NextScanUiState =
      state.copy(
        isBusy = false, busyMessage = "", scannedPages = emptyList(), opticalAdvice = "",
        pendingBatchCaptures = 0, retakingPageId = null, batchDocumentName = "", batchTargetFolder = "",
        documents = docs, selectedTab = com.nextscan.app.domain.model.NextScanTab.DOCUMENTOS,
        statusMessage = "PDF guardado: ${entry.displayName} (${entry.pageCount} pág.).", errorMessage = null,
      )
  }
}
