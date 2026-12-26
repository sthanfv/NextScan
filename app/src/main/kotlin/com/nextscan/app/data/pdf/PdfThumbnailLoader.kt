package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.nextscan.app.core.ProcessingScheduler
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Cargador ligero de miniaturas PDF (`PdfRenderer` a 260 px en `ARGB_8888` sobre fondo blanco)
 * e imágenes submuestreadas, con caché LRU acotada de 24 elementos, cancelación cooperativa
 * y programación de E/S controlada por [ProcessingScheduler].
 */
class PdfThumbnailLoader(
  private val scheduler: ProcessingScheduler? = null,
) {

  private val renderMutex = Mutex()
  private val pdfThumbCache =
    object : LruCache<String, Bitmap>(MAX_CACHED_THUMBNAILS) {
      override fun entryRemoved(evicted: Boolean, key: String, oldValue: Bitmap?, newValue: Bitmap?) {
        // Permite recolección por GC sin riesgo de dibujar bitmaps reciclados en Compose
      }
    }

  private suspend fun <T> runBoundedIo(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runIoTask(block) else withContext(Dispatchers.IO) { block() }

  /**
   * Renderiza la página `pageIndex` (`0-indexada`) del PDF en `ARGB_8888` (obligatorio para
   * `PdfRenderer.Page.render` en Android real) a `260 px` bajo presupuesto acotado de E/S.
   */
  suspend fun loadPdfPageThumbnail(
    filePath: String,
    pageIndex: Int,
    versionTag: Long,
    targetWidthPx: Int = DEFAULT_THUMB_WIDTH_PX,
  ): Bitmap? {
    val widthClamped = targetWidthPx.coerceIn(140, MAX_THUMB_WIDTH_PX)
    val cacheKey = "$filePath#$versionTag#$pageIndex#$widthClamped"
    pdfThumbCache.get(cacheKey)?.let { cached ->
      if (!cached.isRecycled) return cached
    }
    currentCoroutineContext().ensureActive()
    return runBoundedIo {
      renderMutex.withLock {
        currentCoroutineContext().ensureActive()
        pdfThumbCache.get(cacheKey)?.let { cached ->
          if (!cached.isRecycled) return@withLock cached
        }
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) return@withLock null
        try {
          ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
              if (pageIndex !in 0 until renderer.pageCount) return@use null
              renderer.openPage(pageIndex).use { page ->
                val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val targetHeight = (widthClamped * ratio).toInt().coerceIn(140, MAX_THUMB_HEIGHT_PX)
                val bitmap = Bitmap.createBitmap(widthClamped, targetHeight, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                pdfThumbCache.put(cacheKey, bitmap)
                bitmap
              }
            }
          }
        } catch (_: SecurityException) {
          // PDF protegido con contraseña: la miniatura se omite y el visor muestra el aviso explícito.
          null
        } catch (_: Throwable) {
          null
        }
      }
    }
  }

  /** Verifica de forma explícita si un archivo PDF está protegido con contraseña devolviendo mensaje en español. */
  suspend fun verifyPdfReadable(filePath: String): Result<Unit> =
    runBoundedIo {
      val file = File(filePath)
      if (!file.exists() || file.length() == 0L) {
        return@runBoundedIo Result.failure(IllegalArgumentException("El archivo PDF no existe o está vacío."))
      }
      try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { Unit }
        }
        Result.success(Unit)
      } catch (sec: SecurityException) {
        Result.failure(SecurityException(PdfViewerSession.ENCRYPTED_PDF_MESSAGE, sec))
      } catch (err: Throwable) {
        Result.failure(IllegalStateException("No se pudo leer el archivo PDF.", err))
      }
    }

  /**
   * Decodifica una imagen de disco en baja memoria usando `BitmapFactory.Options.inSampleSize`
   * para miniaturas del lote escaneado o vista previa de recorte.
   */
  suspend fun loadSampledImage(filePath: String, sampleSize: Int = 4): Bitmap? =
    runBoundedIo {
      val file = File(filePath)
      if (!file.exists() || file.length() == 0L) return@runBoundedIo null
      runCatching {
        val opts = BitmapFactory.Options().apply {
          inSampleSize = sampleSize.coerceAtLeast(1)
          inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
      }.getOrNull()
    }

  /** Decodifica una imagen de disco ajustando dinámicamente `inSampleSize` al lado máximo deseado. */
  suspend fun loadImageBounded(filePath: String, maxSidePx: Int = 1280): Bitmap? =
    runBoundedIo {
      val file = File(filePath)
      if (!file.exists() || file.length() == 0L) return@runBoundedIo null
      runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (longest / (sample * 2) >= maxSidePx) {
          sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
          inSampleSize = sample
          inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
      }.getOrNull()
    }

  /** Vacía la caché en memoria ante alertas de RAM del sistema (`onTrimMemory`). */
  fun clearCache() {
    pdfThumbCache.evictAll()
  }

  companion object {
    private const val MAX_CACHED_THUMBNAILS = 24
    private const val DEFAULT_THUMB_WIDTH_PX = 260
    private const val MAX_THUMB_WIDTH_PX = 520
    private const val MAX_THUMB_HEIGHT_PX = 760
  }
}
