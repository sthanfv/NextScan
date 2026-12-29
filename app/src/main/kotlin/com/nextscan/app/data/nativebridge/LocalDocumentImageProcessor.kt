package com.nextscan.app.data.nativebridge

import android.graphics.Bitmap
import com.nextscan.app.core.SobelEdgeDetector
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.ScanFilterMode
import kotlin.math.roundToInt

/**
 * Procesador óptico local de respaldo para diagnóstico robusto por percentiles (`p95 - p5`),
 * normalización automática de niveles y binarización adaptativa de documentos sin oscurecer papel
 * bajo iluminación interior ni disparar picos de memoria.
 */
internal object LocalDocumentImageProcessor {

  private const val BG_GRID_SIZE = 16
  private const val ADAPTIVE_INK_MARGIN = 18

  /** Analiza brillo medio y contraste efectivo (`p95 - p5`) con histograma de 256 cubetas. */
  fun inspectOpticalBitmap(bmp: Bitmap): OpticalDiagnosis {
    val w = bmp.width
    val h = bmp.height
    val rowBuf = IntArray(w)
    val hist = IntArray(256)
    val step = (maxOf(w, h) / 64).coerceAtLeast(1)
    var sumLuma = 0L
    var samples = 0L
    var y = 0
    while (y < h) {
      bmp.getPixels(rowBuf, 0, w, 0, y, w, 1)
      var x = 0
      while (x < w) {
        val px = rowBuf[x]
        val r = (px ushr 16) and 0xFF
        val g = (px ushr 8) and 0xFF
        val b = px and 0xFF
        val luma = (r * 77 + g * 150 + b * 29) ushr 8
        hist[luma]++
        sumLuma += luma
        samples++
        x += step
      }
      y += step
    }
    val brightness = if (samples > 0L) sumLuma.toFloat() / samples.toFloat() else 128f
    val p5 = percentileFromHistogram(hist, samples, 5)
    val p95 = percentileFromHistogram(hist, samples, 95)
    val contrast = (p95 - p5).toFloat().coerceAtLeast(0f)
    val lowLight = brightness < 68f
    val hazy = contrast < 58f
    val advice =
      when {
        lowLight -> "Poca luz detectada: enciende la linterna o prueba el filtro «Realce Pro»."
        hazy -> "Imagen con poco contraste: prueba el filtro «Realce Pro»."
        else -> ""
      }
    return OpticalDiagnosis(
      suggestedQuad = SobelEdgeDetector.detectQuadBitmap(bmp) ?: DocumentQuadModel(),
      meanBrightness = brightness,
      effectiveContrast = contrast,
      sharpnessScore = contrast,
      isLowLight = lowLight,
      isHazyOrBlurry = hazy,
      adviceEs = advice,
    )
  }

  /** Aplica el filtro documental seleccionado operando por filas con bajo consumo de RAM. */
  fun applyDocumentFilter(src: Bitmap, mode: ScanFilterMode): Bitmap =
    when (mode) {
      ScanFilterMode.ORIGINAL -> src
      ScanFilterMode.MODO_LENTE_DIFICIL -> applyAutoLevelsColor(src, lowPct = 3, highPct = 96, liftPaper = 12)
      ScanFilterMode.DOCUMENTO_COLOR -> applyAutoLevelsColor(src, lowPct = 4, highPct = 95, liftPaper = 18)
      ScanFilterMode.ESCALA_GRISES -> applyAutoLevelsGrayscale(src)
      ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> applyAdaptiveBlackAndWhite(src)
    }

  private fun applyAutoLevelsColor(src: Bitmap, lowPct: Int, highPct: Int, liftPaper: Int): Bitmap {
    val (pLow, pHigh) = sampleLumaPercentiles(src, lowPct, highPct)
    val span = (pHigh - pLow).coerceAtLeast(24).toFloat()
    val lut =
      IntArray(256) { v ->
        val norm = ((v - pLow).toFloat() / span).coerceIn(0f, 1f)
        val lifted = (norm * 255f + norm * norm * liftPaper).roundToInt().coerceIn(0, 255)
        lifted
      }
    val w = src.width
    val h = src.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val row = IntArray(w)
    for (y in 0 until h) {
      src.getPixels(row, 0, w, 0, y, w, 1)
      for (x in 0 until w) {
        val px = row[x]
        val r = lut[(px ushr 16) and 0xFF]
        val g = lut[(px ushr 8) and 0xFF]
        val b = lut[px and 0xFF]
        row[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
      }
      out.setPixels(row, 0, w, 0, y, w, 1)
    }
    return out
  }

  private fun applyAutoLevelsGrayscale(src: Bitmap): Bitmap {
    val (pLow, pHigh) = sampleLumaPercentiles(src, lowPct = 4, highPct = 95)
    val span = (pHigh - pLow).coerceAtLeast(24).toFloat()
    val lut = IntArray(256) { v -> (((v - pLow).toFloat() / span) * 255f).roundToInt().coerceIn(0, 255) }
    val w = src.width
    val h = src.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val row = IntArray(w)
    for (y in 0 until h) {
      src.getPixels(row, 0, w, 0, y, w, 1)
      for (x in 0 until w) {
        val px = row[x]
        val luma = (((px ushr 16) and 0xFF) * 77 + ((px ushr 8) and 0xFF) * 150 + (px and 0xFF) * 29) ushr 8
        val v = lut[luma]
        row[x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
      }
      out.setPixels(row, 0, w, 0, y, w, 1)
    }
    return out
  }

  /**
   * Binarización adaptativa resistente a sombras e iluminación desigual: estima la iluminación
   * local del papel en una malla 16×16 (percentil 80 local) y clasifica tinta vs papel por
   * diferencia relativa en lugar de un umbral global rígido.
   */
  private fun applyAdaptiveBlackAndWhite(src: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    val bgGrid = estimateLocalPaperGrid(src)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val row = IntArray(w)
    val maxGx = (BG_GRID_SIZE - 1).toFloat()
    val denomX = (w - 1).coerceAtLeast(1).toFloat()
    val denomY = (h - 1).coerceAtLeast(1).toFloat()

    for (y in 0 until h) {
      src.getPixels(row, 0, w, 0, y, w, 1)
      val fy = (y.toFloat() / denomY) * maxGx
      val gy0 = fy.toInt().coerceIn(0, BG_GRID_SIZE - 1)
      val gy1 = (gy0 + 1).coerceAtMost(BG_GRID_SIZE - 1)
      val wy = fy - gy0
      val row0 = gy0 * BG_GRID_SIZE
      val row1 = gy1 * BG_GRID_SIZE
      for (x in 0 until w) {
        val px = row[x]
        val luma = (((px ushr 16) and 0xFF) * 77 + ((px ushr 8) and 0xFF) * 150 + (px and 0xFF) * 29) ushr 8
        val fx = (x.toFloat() / denomX) * maxGx
        val gx0 = fx.toInt().coerceIn(0, BG_GRID_SIZE - 1)
        val gx1 = (gx0 + 1).coerceAtMost(BG_GRID_SIZE - 1)
        val wx = fx - gx0
        val top = bgGrid[row0 + gx0] * (1f - wx) + bgGrid[row0 + gx1] * wx
        val bot = bgGrid[row1 + gx0] * (1f - wx) + bgGrid[row1 + gx1] * wx
        val localPaper = (top * (1f - wy) + bot * wy).coerceAtLeast(48f)
        val threshold = localPaper - ADAPTIVE_INK_MARGIN
        val bw =
          when {
            luma < threshold - 12f -> 12
            luma >= threshold + 6f -> 255
            else -> (((luma - (threshold - 12f)) / 18f) * 243f + 12f).roundToInt().coerceIn(12, 255)
          }
        row[x] = (0xFF shl 24) or (bw shl 16) or (bw shl 8) or bw
      }
      out.setPixels(row, 0, w, 0, y, w, 1)
    }
    return out
  }

  private fun estimateLocalPaperGrid(src: Bitmap): FloatArray {
    val w = src.width
    val h = src.height
    val grid = FloatArray(BG_GRID_SIZE * BG_GRID_SIZE)
    val cellW = (w / BG_GRID_SIZE).coerceAtLeast(1)
    val cellH = (h / BG_GRID_SIZE).coerceAtLeast(1)
    val rowBuf = IntArray(w)
    val cellHist = IntArray(256)
    val stepX = (cellW / 8).coerceAtLeast(1)
    val stepY = (cellH / 8).coerceAtLeast(1)

    for (gy in 0 until BG_GRID_SIZE) {
      val y0 = (gy * h) / BG_GRID_SIZE
      val y1 = (((gy + 1) * h) / BG_GRID_SIZE).coerceAtLeast(y0 + 1).coerceAtMost(h)
      for (gx in 0 until BG_GRID_SIZE) {
        val x0 = (gx * w) / BG_GRID_SIZE
        val x1 = (((gx + 1) * w) / BG_GRID_SIZE).coerceAtLeast(x0 + 1).coerceAtMost(w)
        cellHist.fill(0)
        var count = 0L
        var y = y0
        while (y < y1) {
          src.getPixels(rowBuf, x0, w, x0, y, x1 - x0, 1)
          var x = x0
          while (x < x1) {
            val px = rowBuf[x]
            val luma = (((px ushr 16) and 0xFF) * 77 + ((px ushr 8) and 0xFF) * 150 + (px and 0xFF) * 29) ushr 8
            cellHist[luma]++
            count++
            x += stepX
          }
          y += stepY
        }
        grid[gy * BG_GRID_SIZE + gx] = percentileFromHistogram(cellHist, count, 80).toFloat()
      }
    }
    val globalFloor = sampleLumaPercentiles(src, lowPct = 10, highPct = 88).second.toFloat() * 0.55f
    val dilated = FloatArray(grid.size)
    for (gy in 0 until BG_GRID_SIZE) {
      for (gx in 0 until BG_GRID_SIZE) {
        var best = globalFloor
        for (dy in -1..1) {
          val ny = (gy + dy).coerceIn(0, BG_GRID_SIZE - 1)
          for (dx in -1..1) {
            val nx = (gx + dx).coerceIn(0, BG_GRID_SIZE - 1)
            val v = grid[ny * BG_GRID_SIZE + nx]
            if (v > best) best = v
          }
        }
        dilated[gy * BG_GRID_SIZE + gx] = best
      }
    }
    return dilated
  }

  private fun sampleLumaPercentiles(src: Bitmap, lowPct: Int, highPct: Int): Pair<Int, Int> {
    val w = src.width
    val h = src.height
    val rowBuf = IntArray(w)
    val hist = IntArray(256)
    val step = (maxOf(w, h) / 96).coerceAtLeast(1)
    var total = 0L
    var y = 0
    while (y < h) {
      src.getPixels(rowBuf, 0, w, 0, y, w, 1)
      var x = 0
      while (x < w) {
        val px = rowBuf[x]
        val luma = (((px ushr 16) and 0xFF) * 77 + ((px ushr 8) and 0xFF) * 150 + (px and 0xFF) * 29) ushr 8
        hist[luma]++
        total++
        x += step
      }
      y += step
    }
    val pLow = percentileFromHistogram(hist, total, lowPct)
    val pHigh = percentileFromHistogram(hist, total, highPct)
    return pLow to pHigh.coerceAtLeast(pLow + 24)
  }

  private fun percentileFromHistogram(hist: IntArray, total: Long, percentile: Int): Int {
    if (total <= 0L) return if (percentile >= 50) 200 else 32
    val target = (total * percentile.toLong() / 100L).coerceAtLeast(1L)
    var acc = 0L
    for (i in 0..255) {
      acc += hist[i]
      if (acc >= target) return i
    }
    return 255
  }
}
