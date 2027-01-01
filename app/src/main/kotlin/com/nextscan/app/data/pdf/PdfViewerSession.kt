package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.runCancelSafeCatching
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Contrato mínimo de una sesión de renderizado PDF por página para permitir tanto
 * [PdfViewerSession] real (`PdfRenderer`) como fuentes deterministas en pruebas de ciclo de vida.
 */
interface PdfViewerPageSource {
  val pageCount: Int
  suspend fun renderPage(pageIndex: Int, targetWidthPx: Int, autoCropMargins: Boolean = false): Result<Bitmap>
  suspend fun close()
}

/**
 * Sesión segura y determinista del visor PDF basada en `PdfRenderer` nativo de Android.
 * Mantiene una caché acotada de páginas y garantiza cierre total al abandonar la vista (`close()`).
 */
class PdfViewerSession private constructor(
  private val pfd: ParcelFileDescriptor,
  private val renderer: PdfRenderer,
) : PdfViewerPageSource {
  private val renderMutex = Mutex()
  private val pageCache =
    object : LruCache<Int, Bitmap>(MAX_CACHED_PAGES) {
      override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap?, newValue: Bitmap?) {
        // Permite reciclaje por GC sin riesgo de usar bitmap reciclado en Compose
      }
    }

  @Volatile private var closed = false

  override val pageCount: Int
    get() = if (closed) 0 else runCatching { renderer.pageCount }.getOrDefault(0)

  /** Renderiza la página `0-indexada` al ancho objetivo con recorte inteligente de márgenes opcional. */
  override suspend fun renderPage(
    pageIndex: Int,
    targetWidthPx: Int,
    autoCropMargins: Boolean,
  ): Result<Bitmap> =
    withContext(Dispatchers.IO) {
      renderMutex.withLock {
        if (closed) {
          return@withLock Result.failure(IllegalStateException("El visor PDF fue cerrado."))
        }
        if (pageIndex !in 0 until renderer.pageCount) {
          return@withLock Result.failure(IndexOutOfBoundsException("Página fuera de rango."))
        }
        val cacheKey = pageIndex * 2 + if (autoCropMargins) 1 else 0
        pageCache.get(cacheKey)?.let { cached ->
          if (!cached.isRecycled) return@withLock Result.success(cached)
        }
        runCancelSafeCatching {
          renderer.openPage(pageIndex).use { page ->
            val srcW = page.width.coerceAtLeast(1).toFloat()
            val srcH = page.height.coerceAtLeast(1).toFloat()
            val desiredW = targetWidthPx.coerceIn(360, MAX_RENDER_WIDTH_PX).toFloat()
            val scale = minOf(desiredW / srcW, MAX_RENDER_HEIGHT_PX.toFloat() / srcH)
            val renderW = (srcW * scale).toInt().coerceIn(64, MAX_RENDER_WIDTH_PX)
            val renderH = (srcH * scale).toInt().coerceIn(64, MAX_RENDER_HEIGHT_PX)
            val bitmap = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val finalBitmap =
              if (autoCropMargins) {
                val cropped = PdfSmartMarginCropper.cropWhiteMargins(bitmap)
                if (cropped !== bitmap) bitmap.recycle()
                cropped
              } else {
                bitmap
              }
            pageCache.put(cacheKey, finalBitmap)
            finalBitmap
          }
        }
      }
    }

  /** Libera inmediatamente el descriptor de archivo y la caché de páginas de forma segura. */
  override suspend fun close() {
    withContext(Dispatchers.IO) {
      renderMutex.withLock {
        if (closed) return@withLock
        closed = true
        pageCache.evictAll()
        runCancelSafeCatching { renderer.close() }
        runCancelSafeCatching { pfd.close() }
      }
    }
  }

  companion object {
    private const val MAX_CACHED_PAGES = 6
    private const val MAX_RENDER_WIDTH_PX = 1800
    private const val MAX_RENDER_HEIGHT_PX = 2600

    const val ENCRYPTED_PDF_MESSAGE =
      "Este documento está protegido con contraseña. Quítale la contraseña primero para abrirlo o editarlo."

    suspend fun open(pdfFile: File): Result<PdfViewerSession> =
      withContext(Dispatchers.IO) {
        runCancelSafeCatching {
          DocumentSecurityValidator.validatePdfFile(pdfFile).getOrThrow()
          val descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
          val renderer =
            try {
              PdfRenderer(descriptor)
            } catch (sec: SecurityException) {
              runCancelSafeCatching { descriptor.close() }
              throw SecurityException(ENCRYPTED_PDF_MESSAGE, sec)
            } catch (err: Throwable) {
              runCancelSafeCatching { descriptor.close() }
              throw IllegalStateException("No se pudo abrir el documento (puede estar dañado o protegido).", err)
            }
          PdfViewerSession(descriptor, renderer)
        }
      }
  }
}
