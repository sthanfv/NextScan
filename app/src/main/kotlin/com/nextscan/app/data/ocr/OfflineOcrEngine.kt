package com.nextscan.app.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.core.runSuspendCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Motor OCR 100 % sin conexión sobre Tesseract4Android (`TessBaseAPI`) endurecido para producción:
 * - Dispatcher serial dedicado (`limitedParallelism(1)`) aislado del semáforo general de CPU para evitar
 *   interbloqueos reentrantes e inanición de cámara/exportación.
 * - Ciclo de vida nativo a prueba de *Use-After-Free*: `releaseWarmResources()` señaliza `stop()` sin
 *   bloquear el hilo principal y difiere `recycle()` bajo `warmMutex`.
 * - Cancelación cooperativa inmediata mediante centinela estructurado en `Dispatchers.Default` → `session.stop()`.
 * - Entrada en escala de grises de 1 byte/píxel (`4×` menos RAM) y liberación del `Bitmap` antes de inferir.
 * - Sesión multipágina con `PdfRenderer` único y reutilización de `Bitmap` para indexación por lotes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OfflineOcrEngine internal constructor(
  private val context: Context,
  private val scheduler: ProcessingScheduler?,
  private val nativeEngine: NativeScanEngine?,
  private val isLowRamTier: Boolean,
  private val sessionFactory: (dataPath: String, language: String, lowRam: Boolean) -> OcrNativeSession,
  private val warmIdleTtlMs: Long,
) {
  constructor(
    context: Context,
    scheduler: ProcessingScheduler? = null,
    nativeEngine: NativeScanEngine? = null,
    isLowRamTier: Boolean = false,
  ) : this(
    context = context,
    scheduler = scheduler,
    nativeEngine = nativeEngine,
    isLowRamTier = isLowRamTier,
    sessionFactory = RealTesseractNativeSession::open,
    warmIdleTtlMs = WARM_IDLE_TTL_MS,
  )

  private val tessDataRoot: File
    get() = context.filesDir

  private val tessDataDir: File
    get() = File(tessDataRoot, TESSDATA_DIR_NAME).apply { mkdirs() }

  private val ocrDispatcher = Dispatchers.Default.limitedParallelism(1)
  private val warmMutex = Mutex()
  private val modelInitMutex = Mutex()
  private val evictionScope = CoroutineScope(SupervisorJob() + ocrDispatcher)
  private val releaseRequested = AtomicBoolean(false)

  @Volatile private var activeSessionRef: OcrNativeSession? = null
  private var warmSession: OcrNativeSession? = null
  private var warmLanguageSpec: String = DEFAULT_LANGUAGE
  private var idleEvictJob: Job? = null
  private val languageManager by lazy { OcrLanguageManager(context) }

  /**
   * Solicita la liberación segura de la sesión caliente de Tesseract (`0 MB` nativos en segundo plano).
   * Seguro para invocar desde el hilo principal (`onStop`, `onTrimMemory`): señaliza `stop()` sin
   * bloquear y ejecuta `recycle()` exclusivamente dentro de `warmMutex` para impedir *Use-After-Free*.
   */
  fun releaseWarmResources() {
    releaseRequested.set(true)
    idleEvictJob?.cancel()
    idleEvictJob = null
    activeSessionRef?.stop()
    evictionScope.launch {
      warmMutex.withLock {
        if (releaseRequested.get()) recycleWarmLocked()
      }
    }
  }

  /** Extrae texto HOCR estructurado desde un [Bitmap] ya renderizado, reescalando a 8-bit sin reciclar el origen. */
  suspend fun extractHocrFromBitmap(
    bitmap: Bitmap,
    maxSidePx: Int = OcrImagePreprocessor.STANDARD_MAX_SIDE_PX,
  ): Result<String> {
    if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return Result.success("")
    val targetSide = OcrImagePreprocessor.resolveTargetSidePx(maxSidePx, isLowRamTier)
    val gray =
      withContext(ocrDispatcher) {
        runCancelSafeCatching { OcrImagePreprocessor.bitmapToGrayscaleBytes(bitmap, targetSide) }
      }.getOrElse { return Result.failure(it) }
    return withWarmSession { session ->
      session.setGrayscaleImage(gray.bytes, gray.width, gray.height)
      session.extractHocrText()
    }
  }

  /** Extrae el texto de una página (`0-indexada`) de un PDF confinado en la bóveda. */
  suspend fun extractTextFromPdfPage(
    filePath: String,
    pageIndex0Based: Int,
    maxRenderSidePx: Int = OcrImagePreprocessor.STANDARD_MAX_SIDE_PX,
    skipEmbeddedTextCheck: Boolean = false,
  ): Result<String> {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, filePath)) {
      return Result.failure(SecurityException(CONFINEMENT_ERROR))
    }
    if (!skipEmbeddedTextCheck) {
      val embedded = tryExtractEmbeddedPdfText(File(filePath), pageIndex0Based)
      if (!embedded.isNullOrBlank()) return Result.success(embedded)
    }
    val modelReady = ensureSpanishModelReady()
    if (modelReady.isFailure) {
      return Result.failure(modelReady.exceptionOrNull() ?: IOException(MISSING_MODEL_MESSAGE))
    }
    val targetSide = OcrImagePreprocessor.resolveTargetSidePx(maxRenderSidePx, isLowRamTier)
    val gray =
      withContext(Dispatchers.IO) {
        runCancelSafeCatching { OcrImagePreprocessor.renderSinglePageToGrayscale(File(filePath), pageIndex0Based, targetSide) }
      }.getOrElse { return Result.failure(it) }
    return runGrayscaleUtf8(gray)
  }

  /**
   * Extrae texto de hasta [maxPages] páginas abriendo `PdfRenderer` y el archivo digital una sola vez,
   * reutilizando un único `Bitmap` mutable y liberando memoria nativa inmediata en equipos de baja RAM.
   */
  suspend fun extractDocumentPages(
    filePath: String,
    maxPages: Int,
    onPageStarting: (pageIndex0Based: Int, totalPages: Int) -> Unit = { _, _ -> },
  ): Result<Map<Int, Result<String>>> {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, filePath)) {
      return Result.failure(SecurityException(CONFINEMENT_ERROR))
    }
    if (maxPages <= 0) {
      return Result.failure(IllegalArgumentException("El documento no contiene páginas para indexar."))
    }
    val file = File(filePath)
    if (!file.exists()) return Result.failure(IOException("El archivo PDF ya no existe en el dispositivo."))

    var cachedPdfBytes: ByteArray? = loadDigitalBytesOnce(file)
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    var reusableBitmap: Bitmap? = null
    var modelVerified = false
    val results = LinkedHashMap<Int, Result<String>>(maxPages)

    try {
      for (pageIdx in 0 until maxPages) {
        currentCoroutineContext().ensureActive()
        onPageStarting(pageIdx, maxPages)

        val embedded =
          cachedPdfBytes?.let { bytes ->
            withContext(Dispatchers.Default) {
              runCancelSafeCatching { nativeEngine?.extractPdfPageText(bytes, pageIdx + 1)?.getOrNull()?.trim() }.getOrNull()
            }
          }
        if (!embedded.isNullOrBlank()) {
          results[pageIdx] = Result.success(embedded)
          breatheCooperatively()
          continue
        }
        if (cachedPdfBytes != null && MemoryGuard.isHeapPressureHigh()) cachedPdfBytes = null

        if (!modelVerified) {
          val ready = ensureSpanishModelReady()
          if (ready.isFailure) return Result.failure(ready.exceptionOrNull() ?: IOException(MISSING_MODEL_MESSAGE))
          modelVerified = true
        }
        if (renderer == null) {
          val opened = OcrImagePreprocessor.openPdfRenderer(file).getOrElse { return Result.failure(it) }
          pfd = opened.first
          renderer = opened.second
        }
        val activeRenderer = renderer
        if (pageIdx >= activeRenderer.pageCount) break

        val targetSide = OcrImagePreprocessor.resolveTargetSidePx(OcrImagePreprocessor.STANDARD_MAX_SIDE_PX, isLowRamTier)
        val grayRes =
          withContext(Dispatchers.IO) {
            runCancelSafeCatching {
              activeRenderer.openPage(pageIdx).use { page ->
                val bmp = OcrImagePreprocessor.renderPdfPageIntoBitmap(page, targetSide, reusableBitmap)
                reusableBitmap = bmp
                OcrImagePreprocessor.bitmapToGrayscaleBytes(bmp, targetSide)
              }
            }
          }
        results[pageIdx] = grayRes.fold(onSuccess = { gray -> runGrayscaleUtf8(gray) }, onFailure = { Result.failure(it) })
        breatheCooperatively()
      }
      return Result.success(results)
    } finally {
      if (reusableBitmap != null && !reusableBitmap.isRecycled) reusableBitmap.recycle()
      runCatching { renderer?.close() }
      runCatching { pfd?.close() }
      if (isLowRamTier || MemoryGuard.isHeapPressureHigh()) releaseWarmResources()
    }
  }

  /**
   * Verifica o copia atómicamente `spa.traineddata` desde `assets/tessdata/` hacia `filesDir/tessdata/`.
   * Protegido con `modelInitMutex` para evitar colisiones simultáneas sobre el archivo temporal `.tmp`.
   */
  suspend fun ensureSpanishModelReady(): Result<File> =
    withContext(Dispatchers.IO) {
      val target = File(tessDataDir, SPANISH_MODEL_FILE)
      if (target.exists() && target.length() > MIN_MODEL_BYTES) return@withContext Result.success(target)
      modelInitMutex.withLock {
        if (target.exists() && target.length() > MIN_MODEL_BYTES) return@withLock Result.success(target)
        val assetPath = "$TESSDATA_DIR_NAME/$SPANISH_MODEL_FILE"
        val tmp = File(tessDataDir, "$SPANISH_MODEL_FILE.tmp")
        runCancelSafeCatching {
          context.assets.open(assetPath).use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
          if (tmp.length() <= MIN_MODEL_BYTES) {
            tmp.delete()
            throw IOException(MISSING_MODEL_MESSAGE)
          }
          if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
          }
          target
        }.recoverCatching {
          runCancelSafeCatching { tmp.delete() }
          throw IOException(MISSING_MODEL_MESSAGE)
        }
      }
    }

  internal suspend fun <T> withWarmSession(block: (OcrNativeSession) -> T): Result<T> {
    val modelReady = ensureSpanishModelReady()
    if (modelReady.isFailure) {
      return Result.failure(modelReady.exceptionOrNull() ?: IOException(MISSING_MODEL_MESSAGE))
    }
    return withContext(ocrDispatcher) {
      currentCoroutineContext().ensureActive()
      val outcome =
        runSuspendCatching {
          warmMutex.withLock {
            currentCoroutineContext().ensureActive()
            idleEvictJob?.cancel()
            releaseRequested.set(false)
            val activeLang = runCancelSafeCatching { languageManager.getActiveTesseractLanguageSpec() }.getOrDefault(DEFAULT_LANGUAGE)
            if (warmSession != null && warmLanguageSpec != activeLang) {
              recycleWarmLocked()
            }
            val session =
              warmSession
                ?: sessionFactory(tessDataRoot.absolutePath, activeLang, isLowRamTier).also {
                  warmSession = it
                  warmLanguageSpec = activeLang
                }
            activeSessionRef = session
            try {
              runCancellableNative(session, block)
            } finally {
              activeSessionRef = null
              session.clear()
              if (releaseRequested.get() || MemoryGuard.isHeapPressureHigh()) {
                recycleWarmLocked()
              } else {
                scheduleIdleEviction()
              }
            }
          }
        }
      val err = outcome.exceptionOrNull()
      if (err is CancellationException) throw err
      outcome
    }
  }

  private suspend fun <T> runCancellableNative(session: OcrNativeSession, block: (OcrNativeSession) -> T): T =
    coroutineScope {
      val finishedNormally = AtomicBoolean(false)
      // Centinela en Dispatchers.Default (fuera de ocrDispatcher) para disparar stop() en milisegundos al cancelar
      val cancelWatcher =
        launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
          try {
            awaitCancellation()
          } finally {
            if (!finishedNormally.get()) session.stop()
          }
        }
      try {
        val result = block(session)
        finishedNormally.set(true)
        currentCoroutineContext().ensureActive()
        result
      } finally {
        finishedNormally.set(true)
        cancelWatcher.cancel()
      }
    }

  private suspend fun runGrayscaleUtf8(gray: OcrGrayscaleImage): Result<String> =
    withWarmSession { session ->
      session.setGrayscaleImage(gray.bytes, gray.width, gray.height)
      val extracted = session.extractUtf8Text().trim()
      if (extracted.isBlank()) throw IllegalStateException("No se detectó texto legible en esta página.")
      extracted
    }

  private fun recycleWarmLocked() {
    idleEvictJob?.cancel()
    idleEvictJob = null
    val stale = warmSession
    warmSession = null
    stale?.recycle()
  }

  private fun scheduleIdleEviction() {
    idleEvictJob?.cancel()
    idleEvictJob =
      evictionScope.launch {
        delay(warmIdleTtlMs)
        warmMutex.withLock { recycleWarmLocked() }
      }
  }

  private suspend fun breatheCooperatively() {
    if (scheduler != null) scheduler.breatheBetweenHeavySteps() else yield()
  }

  private suspend fun loadDigitalBytesOnce(file: File): ByteArray? {
    if (nativeEngine == null || file.length() > MAX_EMBEDDED_EXTRACT_BYTES || MemoryGuard.isHeapPressureHigh()) return null
    return withContext(Dispatchers.IO) { runCancelSafeCatching { file.readBytes() }.getOrNull() }
  }

  private suspend fun tryExtractEmbeddedPdfText(file: File, pageIndex0Based: Int): String? {
    val engine = nativeEngine ?: return null
    if (!file.exists() || file.length() > MAX_EMBEDDED_EXTRACT_BYTES || MemoryGuard.isHeapPressureHigh()) return null
    return withContext(Dispatchers.IO) {
      runCancelSafeCatching { engine.extractPdfPageText(file.readBytes(), pageIndex0Based + 1).getOrNull()?.trim() }.getOrNull()
    }
  }

  companion object {
    private const val TESSDATA_DIR_NAME = "tessdata"
    private const val SPANISH_MODEL_FILE = "spa.traineddata"
    private const val DEFAULT_LANGUAGE = "spa"
    private const val MAX_EMBEDDED_EXTRACT_BYTES = 25L * 1024 * 1024
    private const val MIN_MODEL_BYTES = 1024L
    private const val WARM_IDLE_TTL_MS = 30_000L
    private const val CONFINEMENT_ERROR =
      "Por tu seguridad, solo se pueden leer archivos guardados dentro de NextScan."

    const val MISSING_MODEL_MESSAGE =
      "El reconocimiento de texto sin conexión aún no tiene el diccionario de español incluido en esta versión."
  }
}
