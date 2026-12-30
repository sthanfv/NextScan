package com.nextscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.unit.IntSize
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Procesador gráfico de firmas manuscritas de alta definición:
 * 1. Suavizado caligráfico mediante curvas de Bézier cuadráticas por punto medio (`quadraticTo`).
 * 2. Recorte automático al contorno real de la tinta (*auto-trim*) a resolución HD (`1400 px`).
 * 3. Extracción de firma transparente a partir de una foto en papel blanco (plan B si falla el táctil).
 */
internal object SignatureInkProcessor {

  private const val TARGET_HD_WIDTH_PX = 1400
  private const val MAX_PHOTO_DECODE_SIDE = 1600

  /** Construye un `Path` suavizado de Compose usando puntos medios como anclas de Bézier cuadráticas. */
  fun buildSmoothComposePath(pts: List<Offset>): ComposePath =
    ComposePath().apply {
      if (pts.isEmpty()) return@apply
      moveTo(pts.first().x, pts.first().y)
      if (pts.size == 1) {
        lineTo(pts.first().x + 0.5f, pts.first().y + 0.5f)
      } else if (pts.size == 2) {
        lineTo(pts[1].x, pts[1].y)
      } else {
        for (i in 1 until pts.lastIndex) {
          val prev = pts[i]
          val next = pts[i + 1]
          val midX = (prev.x + next.x) * 0.5f
          val midY = (prev.y + next.y) * 0.5f
          quadraticTo(prev.x, prev.y, midX, midY)
        }
        val penult = pts[pts.lastIndex - 1]
        val last = pts.last()
        quadraticTo(penult.x, penult.y, last.x, last.y)
      }
    }

  /** Rasteriza trazos vectoriales a un PNG transparente HD recortado al contorno exacto de la firma. */
  fun renderStrokesToHdPng(
    strokes: List<List<Offset>>,
    sourceSize: IntSize,
    inkColorArgb: Int,
  ): ByteArray? {
    val validStrokes = strokes.filter { it.isNotEmpty() }
    if (validStrokes.isEmpty() || sourceSize.width <= 0 || sourceSize.height <= 0) return null

    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    validStrokes.flatten().forEach { pt ->
      minX = min(minX, pt.x)
      minY = min(minY, pt.y)
      maxX = max(maxX, pt.x)
      maxY = max(maxY, pt.y)
    }

    val padSrc = max(sourceSize.width, sourceSize.height) * 0.035f + 8f
    val cropLeft = (minX - padSrc).coerceAtLeast(0f)
    val cropTop = (minY - padSrc).coerceAtLeast(0f)
    val cropW = (maxX - minX + padSrc * 2f).coerceAtLeast(48f)
    val cropH = (maxY - minY + padSrc * 2f).coerceAtLeast(32f)

    val scale = (TARGET_HD_WIDTH_PX.toFloat() / cropW).coerceIn(1.2f, 4.5f)
    val outW = (cropW * scale).roundToInt().coerceIn(240, 1800)
    val outH = (cropH * scale).roundToInt().coerceIn(100, 1100)

    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val strokePx = (4.6f * scale).coerceIn(7f, 18f)
    val paint =
      Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        color = inkColorArgb
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
      }

    validStrokes.forEach { pts ->
      if (pts.size == 1) {
        val cx = (pts[0].x - cropLeft) * scale
        val cy = (pts[0].y - cropTop) * scale
        val dotPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColorArgb
            style = Paint.Style.FILL
          }
        canvas.drawCircle(cx, cy, strokePx * 0.55f, dotPaint)
      } else {
        val path =
          AndroidPath().apply {
            val sx = (pts[0].x - cropLeft) * scale
            val sy = (pts[0].y - cropTop) * scale
            moveTo(sx, sy)
            if (pts.size == 2) {
              lineTo((pts[1].x - cropLeft) * scale, (pts[1].y - cropTop) * scale)
            } else {
              for (i in 1 until pts.lastIndex) {
                val px = (pts[i].x - cropLeft) * scale
                val py = (pts[i].y - cropTop) * scale
                val nx = (pts[i + 1].x - cropLeft) * scale
                val ny = (pts[i + 1].y - cropTop) * scale
                quadTo(px, py, (px + nx) * 0.5f, (py + ny) * 0.5f)
              }
              val lx = (pts.last().x - cropLeft) * scale
              val ly = (pts.last().y - cropTop) * scale
              val px = (pts[pts.lastIndex - 1].x - cropLeft) * scale
              val py = (pts[pts.lastIndex - 1].y - cropTop) * scale
              quadTo(px, py, lx, ly)
            }
          }
        canvas.drawPath(path, paint)
      }
    }

    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  /**
   * Convierte una foto o imagen de firma sobre papel claro en un PNG transparente limpio y recortado,
   * permitiendo firmar incluso si la pantalla táctil del teléfono tiene fallas.
   */
  fun extractSignaturePngFromPhoto(rawBytes: ByteArray, tintArgb: Int?): Result<ByteArray> =
    runCatching {
      DocumentSecurityValidator.validateImageBytes(rawBytes).getOrThrow()
      val normalized = ExifNormalizer.normalizeIfNeeded(rawBytes)
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(normalized, 0, normalized.size, bounds)
      var sample = 1
      val longest = max(bounds.outWidth, bounds.outHeight)
      while (longest / (sample * 2) >= MAX_PHOTO_DECODE_SIDE) sample *= 2

      val src =
        BitmapFactory.decodeByteArray(
          normalized,
          0,
          normalized.size,
          BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
          },
        ) ?: throw IllegalArgumentException("No se pudo abrir la imagen de la firma.")

      try {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // Estimar el brillo del papel mediante histograma de luminancia (percentil 80)
        val hist = IntArray(256)
        for (px in pixels) {
          val a = (px ushr 24) and 0xFF
          if (a < 32) continue
          val r = (px ushr 16) and 0xFF
          val g = (px ushr 8) and 0xFF
          val b = px and 0xFF
          val luma = (r * 77 + g * 150 + b * 29) ushr 8
          hist[luma]++
        }
        val targetRank = (w * h * 0.78f).toInt()
        var acc = 0
        var paperLuma = 215
        for (l in 0..255) {
          acc += hist[l]
          if (acc >= targetRank) {
            paperLuma = l.coerceIn(135, 248)
            break
          }
        }

        val cutHigh = (paperLuma - 22).coerceAtLeast(85)
        val cutLow = (paperLuma - 72).coerceAtLeast(35)
        val span = (cutHigh - cutLow).coerceAtLeast(12)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        val outPixels = IntArray(w * h)

        val tintR = tintArgb?.let { (it ushr 16) and 0xFF }
        val tintG = tintArgb?.let { (it ushr 8) and 0xFF }
        val tintB = tintArgb?.let { it and 0xFF }

        for (y in 0 until h) {
          val rowBase = y * w
          for (x in 0 until w) {
            val idx = rowBase + x
            val px = pixels[idx]
            val srcA = (px ushr 24) and 0xFF
            if (srcA < 25) {
              outPixels[idx] = 0
              continue
            }
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val luma = (r * 77 + g * 150 + b * 29) ushr 8
            val inkAlpha =
              when {
                srcA < 245 && luma < 240 -> srcA
                luma >= cutHigh -> 0
                luma <= cutLow -> 255
                else -> (((cutHigh - luma) * 255) / span).coerceIn(0, 255)
              }
            if (inkAlpha >= 28) {
              if (x < minX) minX = x
              if (x > maxX) maxX = x
              if (y < minY) minY = y
              if (y > maxY) maxY = y
              val outR = tintR ?: (r * 7 / 10)
              val outG = tintG ?: (g * 7 / 10)
              val outB = tintB ?: (b * 7 / 10)
              outPixels[idx] = (inkAlpha shl 24) or (outR shl 16) or (outG shl 8) or outB
            } else {
              outPixels[idx] = 0
            }
          }
        }

        require(maxX >= minX && maxY >= minY) {
          "No se detectaron trazos oscuros en la imagen. Usa una firma escrita sobre papel blanco."
        }

        val pad = 12
        val cl = (minX - pad).coerceAtLeast(0)
        val ct = (minY - pad).coerceAtLeast(0)
        val cr = (maxX + pad).coerceAtMost(w - 1)
        val cb = (maxY + pad).coerceAtMost(h - 1)
        val cw = (cr - cl + 1).coerceAtLeast(1)
        val ch = (cb - ct + 1).coerceAtLeast(1)

        val croppedPixels = IntArray(cw * ch)
        for (row in 0 until ch) {
          System.arraycopy(outPixels, (ct + row) * w + cl, croppedPixels, row * cw, cw)
        }
        val cropped = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        cropped.setPixels(croppedPixels, 0, cw, 0, 0, cw, ch)

        val baos = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.PNG, 100, baos)
        cropped.recycle()
        baos.toByteArray()
      } finally {
        src.recycle()
      }
    }
}
