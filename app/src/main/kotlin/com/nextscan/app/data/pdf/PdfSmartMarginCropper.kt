package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect

/**
 * Motor de recorte inteligente de márgenes blancos para el Visor PDF Élite.
 * Analiza la luminancia real de la página con paso adaptativo `O(W·H / 16)`, conserva un respiro
 * uniforme alrededor del contenido y evita recortes destructivos en hojas vacías o ya aprovechadas.
 */
object PdfSmartMarginCropper {

  private const val MIN_SIDE_PX = 64
  private const val INK_LUMA_THRESHOLD = 240
  private const val MARGIN_BREATHER_FRACTION = 0.025f
  private const val MIN_SAVED_AREA_RATIO = 0.90f

  /**
   * Calcula el rectángulo útil de contenido de [bitmap] dentro de sus píxeles reales.
   * Devuelve `null` si la página está en blanco o si ya ocupa más del 90 % de la superficie.
   */
  fun detectContentBounds(bitmap: Bitmap): Rect? {
    if (bitmap.isRecycled || bitmap.width < MIN_SIDE_PX || bitmap.height < MIN_SIDE_PX) return null
    val width = bitmap.width
    val height = bitmap.height
    val stepX = (width / 180).coerceIn(2, 8)
    val stepY = (height / 240).coerceIn(2, 8)

    var minX = width
    var maxX = -1
    var minY = height
    var maxY = -1

    var y = 0
    while (y < height) {
      var x = 0
      while (x < width) {
        val px = bitmap.getPixel(x, y)
        val luma = (Color.red(px) * 77 + Color.green(px) * 150 + Color.blue(px) * 29) shr 8
        if (luma < INK_LUMA_THRESHOLD) {
          if (x < minX) minX = x
          if (x > maxX) maxX = x
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
        x += stepX
      }
      y += stepY
    }

    if (maxX <= minX || maxY <= minY) return null

    val padX = (width * MARGIN_BREATHER_FRACTION).toInt().coerceAtLeast(stepX * 2)
    val padY = (height * MARGIN_BREATHER_FRACTION).toInt().coerceAtLeast(stepY * 2)
    val left = (minX - padX).coerceAtLeast(0)
    val top = (minY - padY).coerceAtLeast(0)
    val right = (maxX + padX + 1).coerceAtMost(width)
    val bottom = (maxY + padY + 1).coerceAtMost(height)

    val cropW = right - left
    val cropH = bottom - top
    if (cropW < MIN_SIDE_PX || cropH < MIN_SIDE_PX) return null
    val areaRatio = (cropW.toLong() * cropH.toLong()).toFloat() / (width.toLong() * height.toLong()).toFloat()
    if (areaRatio >= MIN_SAVED_AREA_RATIO) return null
    return Rect(left, top, right, bottom)
  }

  /** Devuelve un nuevo [Bitmap] recortado a sus márgenes útiles o el [bitmap] original si no hace falta recortar. */
  fun cropWhiteMargins(bitmap: Bitmap): Bitmap {
    val rect = detectContentBounds(bitmap) ?: return bitmap
    return runCatching {
      Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width(), rect.height())
    }.getOrDefault(bitmap)
  }
}
