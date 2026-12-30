package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import java.io.File
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Cargador ligero de miniaturas PDF (`PdfRenderer` en `ARGB_8888` sobre fondo blanco)
 * e imágenes submuestreadas, con caché LRU acotada de 24 elementos, reutilización acotada de
 * sesiones `PdfRenderer` abiertas (máx. 2 archivos), escalado proporcional real y cancelación cooperativa.
 */
class PdfThumbnailLoader(
  private val scheduler: ProcessingScheduler? = null,
) {

  private class OpenPdfHandle(
    val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer,
  ) {
    fun closeQuietly() {
      runCatching { renderer.close() }
      runCatching { pfd.close() }
    }
  }

  private val renderMutex = Mutex()
  private val openHandles = LinkedHashMap<String, OpenPdfHandle>(4, 0.75f, true)
  private val pdfThumbCache =
    object : LruCache<String, Bitmap>(MAX_CACHED_THUMBNAILS) {
      override fun entryRemoved(evicted: Boolean, key: String, oldValue: Bitmap?, newValue: Bitmap?) {
        // Permite recolección por GC sin riesgo de dibujar bitmaps reciclados en Compose
      }
    }

  private suspend fun <T> runBoundedIo(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runIoTask(block) else withContext(Dispatchers.IO) { block() }

  /**
   * Renderiza la página `pageIndex` (`0-indexada`) del PDF en `ARGB_8888` conservando la
   * relación de aspecto exacta y reutilizando el `PdfRenderer` abierto bajo `renderMutex`.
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
        val handleKey = "$filePath#$versionTag#${file.length()}"
        try {
          val handle = obtainRendererLocked(handleKey, file) ?: return@withLock null
          if (pageIndex !in 0 until handle.renderer.pageCount) return@withLock null
          handle.renderer.openPage(pageIndex).use { page ->
            val srcW = page.width.coerceAtLeast(1).toFloat()
            val srcH = page.height.coerceAtLeast(1).toFloat()
            val scale = minOf(widthClamped.toFloat() / srcW, MAX_THUMB_HEIGHT_PX.toFloat() / srcH)
            val renderW = (srcW * scale).toInt().coerceIn(48, MAX_THUMB_WIDTH_PX)
            val renderH = (srcH * scale).toInt().coerceIn(48, MAX_THUMB_HEIGHT_PX)
            val bitmap = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            pdfThumbCache.put(cacheKey, bitmap)
            bitmap
          }
        } catch (_: SecurityException) {
          // PDF protegido con contraseña: la miniatura se omite y el visor muestra el aviso explícito.
          evictHandleLocked(handleKey)
          null
        } catch (_: Throwable) {
          evictHandleLocked(handleKey)
          null
        }
      }
    }
  }

  private fun obtainRendererLocked(handleKey: String, file: File): OpenPdfHandle? {
    openHandles[handleKey]?.let { return it }
    // Cierra versiones previas del mismo archivo si cambió versionTag/longitud
    val prefix = "${file.absolutePath}#"
    val staleKeys = openHandles.keys.filter { it.startsWith(prefix) }
    for (stale in staleKeys) evictHandleLocked(stale)
    while (openHandles.size >= MAX_OPEN_RENDERERS) {
      val oldestKey = openHandles.keys.firstOrNull() ?: break
      evictHandleLocked(oldestKey)
    }
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer =
      try {
        PdfRenderer(pfd)
      } catch (err: Throwable) {
        runCatching { pfd.close() }
        throw err
      }
    return OpenPdfHandle(pfd, renderer).also { openHandles[handleKey] = it }
  }

  private fun evictHandleLocked(key: String) {
    openHandles.remove(key)?.closeQuietly()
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
      runCancelSafeCatching {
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
      runCancelSafeCatching {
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

  /** Vacía la caché en memoria y cierra descriptores abiertos ante alertas de RAM (`onTrimMemory`). */
  fun clearCache() {
    pdfThumbCache.evictAll()
    if (renderMutex.tryLock()) {
      try {
        openHandles.values.forEach { it.closeQuietly() }
        openHandles.clear()
      } finally {
        renderMutex.unlock()
      }
    }
  }

  companion object {
    private const val MAX_CACHED_THUMBNAILS = 24
    private const val MAX_OPEN_RENDERERS = 2
    private const val DEFAULT_THUMB_WIDTH_PX = 260
    private const val MAX_THUMB_WIDTH_PX = 1440
    private const val MAX_THUMB_HEIGHT_PX = 2048
  }
}
