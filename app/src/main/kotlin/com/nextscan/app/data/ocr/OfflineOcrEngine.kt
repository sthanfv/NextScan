package com.nextscan.app.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.googlecode.tesseract.android.TessBaseAPI
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.data.storage.DocumentVaultRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Motor OCR 100 % sin conexión impulsado por Tesseract4Android (`TessBaseAPI`).
 * Copia el modelo `spa.traineddata` desde `assets/tessdata/` al almacenamiento privado si está
 * empaquetado, renderiza la página PDF en RAM acotada y libera siempre los recursos nativos.
 */
class OfflineOcrEngine(
  private val context: Context,
  private val scheduler: ProcessingScheduler? = null,
  private val nativeEngine: NativeScanEngine? = null,
) {

  private val tessDataRoot: File
    get() = context.filesDir

  private val tessDataDir: File
    get() = File(tessDataRoot, TESSDATA_DIR_NAME).apply { mkdirs() }

  private val warmMutex = Mutex()
  private val evictionScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var warmTess: TessBaseAPI? = null
  private var idleEvictJob: Job? = null

  /**
   * Libera inmediatamente la instancia caliente de Tesseract (`0 MB` nativos en segundo plano).
   * Se invoca automáticamente tras `30 s` sin uso, al pasar la app a `onStop` o en `onTrimMemory`.
   */
  fun releaseWarmResources() {
    idleEvictJob?.cancel()
    idleEvictJob = null
    val instance = warmTess
    warmTess = null
    runCatching { instance?.recycle() }
  }

  /** Ejecuta una operación sobre la sesión caliente de Tesseract con autoliberación a los 30 s. */
  suspend fun <T> withWarmTesseract(block: (TessBaseAPI) -> T): Result<T> {
    val modelReady = ensureSpanishModelReady()
    if (modelReady.isFailure) {
      return Result.failure(modelReady.exceptionOrNull() ?: IOException(MISSING_MODEL_MESSAGE))
    }
    return warmMutex.withLock {
      idleEvictJob?.cancel()
      runCatching {
        val api =
          warmTess ?: TessBaseAPI().also { fresh ->
            if (!fresh.init(tessDataRoot.absolutePath, DEFAULT_LANGUAGE)) {
              runCatching { fresh.recycle() }
              throw IllegalStateException("No se pudo iniciar el reconocimiento de texto en español.")
            }
            warmTess = fresh
          }
        try {
          block(api)
        } finally {
          api.clear()
          scheduleIdleEviction()
        }
      }
    }
  }

  private fun scheduleIdleEviction() {
    idleEvictJob?.cancel()
    idleEvictJob =
      evictionScope.launch {
        delay(WARM_IDLE_TTL_MS)
        warmMutex.withLock {
          val stale = warmTess
          warmTess = null
          runCatching { stale?.recycle() }
        }
      }
  }

  /** Extrae el texto de una página específica (índice 0-based) de un PDF confinado en la bóveda. */
  suspend fun extractTextFromPdfPage(
    filePath: String,
    pageIndex0Based: Int,
    maxRenderSidePx: Int = DEFAULT_OCR_SIDE_PX,
  ): Result<String> {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, filePath)) {
      return Result.failure(SecurityException("Por tu seguridad, solo se pueden leer archivos guardados dentro de NextScan."))
    }
    // 1. Si el PDF tiene texto digital embebido (Word/PC), extraerlo en Rust sin OCR en milisegundos
    val embeddedText = tryExtractEmbeddedPdfText(File(filePath), pageIndex0Based)
    if (!embeddedText.isNullOrBlank()) {
      return Result.success(embeddedText)
    }

    // 2. Si la página es escaneada (solo imagen), ejecutar Tesseract 4.9 offline en español
    val modelReady = ensureSpanishModelReady()
    if (modelReady.isFailure) {
      return Result.failure(modelReady.exceptionOrNull() ?: IOException(MISSING_MODEL_MESSAGE))
    }

    val executeBlock: suspend () -> Result<String> = {
      runCatching {
        val bitmap = renderPdfPageToBitmap(File(filePath), pageIndex0Based, maxRenderSidePx)
        try {
          runTesseractOnBitmap(bitmap)
        } finally {
          bitmap.recycle()
        }
      }
    }

    return if (scheduler != null) {
      scheduler.runCpuTask { executeBlock() }
    } else {
      withContext(Dispatchers.Default) { executeBlock() }
    }
  }

  private suspend fun tryExtractEmbeddedPdfText(file: File, pageIndex0Based: Int): String? {
    val engine = nativeEngine ?: return null
    if (!file.exists() || file.length() > MAX_EMBEDDED_EXTRACT_BYTES) return null
    return withContext(Dispatchers.IO) {
      runCatching {
        val bytes = file.readBytes()
        engine.extractPdfPageText(bytes, pageIndex0Based + 1).getOrNull()?.trim()
      }.getOrNull()
    }
  }

  /** Verifica o copia el archivo `spa.traineddata` desde `assets/tessdata/` hacia `filesDir/tessdata/`. */
  suspend fun ensureSpanishModelReady(): Result<File> =
    withContext(Dispatchers.IO) {
      val target = File(tessDataDir, SPANISH_MODEL_FILE)
      if (target.exists() && target.length() > MIN_MODEL_BYTES) {
        return@withContext Result.success(target)
      }
      val assetPath = "$TESSDATA_DIR_NAME/$SPANISH_MODEL_FILE"
      val tmp = File(tessDataDir, "$SPANISH_MODEL_FILE.tmp")
      runCatching {
        context.assets.open(assetPath).use { input ->
          tmp.outputStream().use { out -> input.copyTo(out) }
        }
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
        runCatching { tmp.delete() }
        throw IOException(MISSING_MODEL_MESSAGE)
      }
    }

  private fun renderPdfPageToBitmap(file: File, pageIndex0Based: Int, maxSidePx: Int): Bitmap {
    if (!file.exists()) throw IOException("El archivo PDF ya no existe en el dispositivo.")
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    return pfd.use { descriptor ->
      val renderer =
        try {
          PdfRenderer(descriptor)
        } catch (sec: SecurityException) {
          throw SecurityException(PdfViewerSession.ENCRYPTED_PDF_MESSAGE, sec)
        }
      renderer.use { pdf ->
        if (pdf.pageCount <= 0) throw IllegalArgumentException("El documento PDF no contiene páginas.")
        val safeIdx = pageIndex0Based.coerceIn(0, pdf.pageCount - 1)
        pdf.openPage(safeIdx).use { page ->
          val baseW = page.width.coerceAtLeast(1)
          val baseH = page.height.coerceAtLeast(1)
          val scale = maxSidePx.toFloat() / maxOf(baseW, baseH).toFloat()
          val outW = (baseW * scale).toInt().coerceIn(320, maxSidePx)
          val outH = (baseH * scale).toInt().coerceIn(320, maxSidePx)
          val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
          Canvas(bmp).drawColor(Color.WHITE)
          page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
          bmp
        }
      }
    }
  }

  private suspend fun runTesseractOnBitmap(bitmap: Bitmap): String =
    withWarmTesseract { tess ->
      tess.setImage(bitmap)
      val extracted = tess.utF8Text?.trim().orEmpty()
      if (extracted.isBlank()) {
        throw IllegalStateException("No se detectó texto legible en esta página.")
      }
      extracted
    }.getOrThrow()

  companion object {
    private const val TESSDATA_DIR_NAME = "tessdata"
    private const val SPANISH_MODEL_FILE = "spa.traineddata"
    private const val DEFAULT_LANGUAGE = "spa"
    private const val DEFAULT_OCR_SIDE_PX = 1400
    private const val MAX_EMBEDDED_EXTRACT_BYTES = 25L * 1024 * 1024
    private const val MIN_MODEL_BYTES = 1024L
    private const val WARM_IDLE_TTL_MS = 30_000L

    const val MISSING_MODEL_MESSAGE =
      "El reconocimiento de texto sin conexión aún no tiene el diccionario de español incluido en esta versión."
  }
}
