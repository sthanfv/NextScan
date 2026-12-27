package com.nextscan.app.data.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import com.nextscan.app.core.MemoryGuard

/**
 * Imagen en escala de grises de 8 bits (`1 byte/píxel`) lista para `TessBaseAPI.setImage`.
 * Reduce `4×` la huella en RAM y tráfico JNI frente a `ARGB_8888`, evitando copias duplicadas.
 */
data class OcrGrayscaleImage(
  val bytes: ByteArray,
  val width: Int,
  val height: Int,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is OcrGrayscaleImage) return false
    return width == other.width && height == other.height && bytes.contentEquals(other.bytes)
  }

  override fun hashCode(): Int {
    var result = bytes.contentHashCode()
    result = 31 * result + width
    result = 31 * result + height
    return result
  }
}

/**
 * Preprocesador de imágenes para OCR con presupuesto estricto de memoria:
 * - Adapta la resolución objetivo al perfil de hardware (`isLowRamTier`) y presión actual de heap.
 * - Convierte `Bitmap` a luminancia Rec.601 fila por fila (`IntArray(width)` en vez de `IntArray(w * h)`),
 *   evitando picos de heap de 8–30 MB en teléfonos modestos.
 * - Permite reutilizar un único `Bitmap` mutable al barrer múltiples páginas con `PdfRenderer`.
 */
object OcrImagePreprocessor {

  const val MIN_SIDE_PX = 320
  const val LOW_RAM_MAX_SIDE_PX = 1100
  const val STANDARD_MAX_SIDE_PX = 1400

  /** Calcula el lado máximo seguro según hardware, presión de heap y límite solicitado. */
  fun resolveTargetSidePx(
    requestedMaxSidePx: Int,
    isLowRamTier: Boolean,
    isHeapPressureHigh: Boolean = MemoryGuard.isHeapPressureHigh(),
  ): Int {
    val tierCap = if (isLowRamTier || isHeapPressureHigh) LOW_RAM_MAX_SIDE_PX else STANDARD_MAX_SIDE_PX
    return requestedMaxSidePx.coerceIn(MIN_SIDE_PX, tierCap)
  }

  /**
   * Convierte un [Bitmap] a escala de grises de `1 byte/píxel`, reduciendo escala si excede [maxSidePx].
   * Nunca recicla [source] (es propiedad del llamador); recicla de inmediato cualquier copia escalada.
   */
  fun bitmapToGrayscaleBytes(source: Bitmap, maxSidePx: Int): OcrGrayscaleImage {
    require(!source.isRecycled && source.width > 0 && source.height > 0) {
      "La imagen de entrada para OCR está vacía o reciclada."
    }
    val safeMax = maxSidePx.coerceAtLeast(MIN_SIDE_PX)
    val longest = maxOf(source.width, source.height)
    val scaled: Bitmap? =
      if (longest > safeMax) {
        val factor = safeMax.toFloat() / longest.toFloat()
        val dstW = (source.width * factor).toInt().coerceAtLeast(1)
        val dstH = (source.height * factor).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(source, dstW, dstH, true)
      } else {
        null
      }
    val working = scaled ?: source
    try {
      val w = working.width
      val h = working.height
      val rowPixels = IntArray(w)
      val gray = ByteArray(w * h)
      var offset = 0
      for (y in 0 until h) {
        working.getPixels(rowPixels, 0, w, 0, y, w, 1)
        for (x in 0 until w) {
          val px = rowPixels[x]
          val r = (px ushr 16) and 0xFF
          val g = (px ushr 8) and 0xFF
          val b = px and 0xFF
          gray[offset + x] = ((r * 77 + g * 150 + b * 29) ushr 8).toByte()
        }
        offset += w
      }
      return OcrGrayscaleImage(bytes = gray, width = w, height = h)
    } finally {
      if (scaled != null && scaled !== source && !scaled.isRecycled) {
        scaled.recycle()
      }
    }
  }

  /**
   * Renderiza una página abierta de [PdfRenderer.Page] reutilizando [reusableBitmap] si conserva las
   * mismas dimensiones, o reciclando el anterior y reservando uno ajustado a [targetMaxSidePx].
   */
  fun renderPdfPageIntoBitmap(
    page: PdfRenderer.Page,
    targetMaxSidePx: Int,
    reusableBitmap: Bitmap?,
  ): Bitmap {
    val baseW = page.width.coerceAtLeast(1)
    val baseH = page.height.coerceAtLeast(1)
    val safeMax = targetMaxSidePx.coerceAtLeast(MIN_SIDE_PX)
    val scale = safeMax.toFloat() / maxOf(baseW, baseH).toFloat()
    val outW = (baseW * scale).toInt().coerceIn(MIN_SIDE_PX, safeMax)
    val outH = (baseH * scale).toInt().coerceIn(MIN_SIDE_PX, safeMax)

    val target =
      if (isReusableFor(reusableBitmap, outW, outH) && reusableBitmap != null) {
        reusableBitmap
      } else {
        if (reusableBitmap != null && !reusableBitmap.isRecycled) reusableBitmap.recycle()
        Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
      }
    Canvas(target).drawColor(Color.WHITE)
    page.render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
    return target
  }

  /** Abre `ParcelFileDescriptor` + `PdfRenderer` validando cifrado y páginas > 0 con cierre seguro ante fallos. */
  fun openPdfRenderer(file: java.io.File): Result<Pair<android.os.ParcelFileDescriptor, PdfRenderer>> =
    runCatching {
      val pfd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
      try {
        val renderer =
          try {
            PdfRenderer(pfd)
          } catch (sec: SecurityException) {
            throw SecurityException(com.nextscan.app.data.pdf.PdfViewerSession.ENCRYPTED_PDF_MESSAGE, sec)
          }
        if (renderer.pageCount <= 0) {
          renderer.close()
          throw IllegalArgumentException("El documento PDF no contiene páginas.")
        }
        pfd to renderer
      } catch (err: Throwable) {
        runCatching { pfd.close() }
        throw err
      }
    }

  /** Renderiza una sola página PDF a luminancia 8-bit y recicla el `Bitmap` antes de ejecutar Tesseract. */
  fun renderSinglePageToGrayscale(
    file: java.io.File,
    pageIndex0Based: Int,
    targetMaxSidePx: Int,
  ): OcrGrayscaleImage {
    if (!file.exists()) throw java.io.IOException("El archivo PDF ya no existe en el dispositivo.")
    val (pfd, renderer) = openPdfRenderer(file).getOrThrow()
    return pfd.use {
      renderer.use { pdf ->
        val safeIdx = pageIndex0Based.coerceIn(0, pdf.pageCount - 1)
        pdf.openPage(safeIdx).use { page ->
          val bmp = renderPdfPageIntoBitmap(page, targetMaxSidePx, reusableBitmap = null)
          try {
            bitmapToGrayscaleBytes(bmp, targetMaxSidePx)
          } finally {
            if (!bmp.isRecycled) bmp.recycle()
          }
        }
      }
    }
  }

  private fun isReusableFor(bmp: Bitmap?, outW: Int, outH: Int): Boolean {
    if (bmp == null || bmp.isRecycled || !bmp.isMutable) return false
    return bmp.width == outW && bmp.height == outH && bmp.config == Bitmap.Config.ARGB_8888
  }
}
