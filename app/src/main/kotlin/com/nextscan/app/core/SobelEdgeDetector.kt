package com.nextscan.app.core

import android.graphics.Bitmap
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import kotlin.math.abs

/**
 * Detector geométrico de contornos de documentos en Kotlin puro (espejo algorítmico del módulo
 * Rust `edge_detector.rs`): suavizado gaussiano 3×3 → gradientes Sobel (`|Gx| + |Gy|`) → umbral
 * adaptativo por percentil 86 → envolvente convexa (cadena monótona de Andrew) → 4 esquinas.
 */
object SobelEdgeDetector {

  private data class GridPoint(val x: Int, val y: Int) : Comparable<GridPoint> {
    override fun compareTo(other: GridPoint): Int =
      if (x != other.x) x.compareTo(other.x) else y.compareTo(other.y)
  }

  /** Detecta el cuadrilátero de un documento sobre el plano Y (luma) de la cámara en vivo. */
  fun detectQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? {
    if (width < 32 || height < 32) return null
    val total = width.toLong() * height.toLong()
    if (lumaBytes.size.toLong() < total) return null

    val stepX = (width / 140).coerceAtLeast(1)
    val stepY = (height / 105).coerceAtLeast(1)
    val gw = width / stepX
    val gh = height / stepY
    if (gw < 20 || gh < 20) return null

    val grid = IntArray(gw * gh)
    for (gy in 0 until gh) {
      val srcRow = (gy * stepY) * width
      val dstRow = gy * gw
      for (gx in 0 until gw) {
        grid[dstRow + gx] = lumaBytes[srcRow + gx * stepX].toInt() and 0xFF
      }
    }
    return detectFromGrid(grid, gw, gh)
  }

  /** Detecta el cuadrilátero de un documento sobre un [Bitmap] de captura fija. */
  fun detectQuadBitmap(bitmap: Bitmap): DocumentQuadModel? {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 64 || h < 64) return null

    val stepX = (w / 140).coerceAtLeast(1)
    val stepY = (h / 105).coerceAtLeast(1)
    val gw = w / stepX
    val gh = h / stepY
    if (gw < 20 || gh < 20) return null

    val grid = IntArray(gw * gh)
    val rowBuf = IntArray(w)
    for (gy in 0 until gh) {
      val sy = gy * stepY
      bitmap.getPixels(rowBuf, 0, w, 0, sy, w, 1)
      val rowOff = gy * gw
      for (gx in 0 until gw) {
        val px = rowBuf[gx * stepX]
        grid[rowOff + gx] = (((px ushr 16) and 0xFF) * 77 + ((px ushr 8) and 0xFF) * 150 + (px and 0xFF) * 29) ushr 8
      }
    }
    return detectFromGrid(grid, gw, gh)
  }

  private fun detectFromGrid(grid: IntArray, gw: Int, gh: Int): DocumentQuadModel? {
    val smoothed = gaussianBlur3x3(grid, gw, gh)
    val mags = sobelMagnitude(smoothed, gw, gh)
    val threshold = adaptivePercentileThreshold(mags, 86).coerceAtLeast(52)

    val edgePts = ArrayList<GridPoint>(gw * 4)
    for (y in 2 until (gh - 2)) {
      val row = y * gw
      for (x in 2 until (gw - 2)) {
        if (mags[row + x] >= threshold) {
          edgePts.add(GridPoint(x, y))
        }
      }
    }
    quadFromPoints(edgePts, gw, gh)?.let { return it }
    detectLightSurfaceQuad(smoothed, gw, gh)?.let { return it }
    return contrastFallback(smoothed, gw, gh)
  }

  /**
   * Segundo pase específico para mesas claras o de bajo contraste (`borderBg >= 135`):
   * estira el rango `p5..p95` a `0..255`, aplica Sobel suave y filtra píxeles aislados exigiendo
   * continuidad de al menos 2 vecinos 8-conectados antes de extraer la envolvente convexa.
   */
  private fun detectLightSurfaceQuad(smoothed: IntArray, gw: Int, gh: Int): DocumentQuadModel? {
    val (borderBg, _) = computeBorderStats(smoothed, gw, gh)
    if (borderBg < 135) return null
    val stretched = stretchContrastP5P95(smoothed)
    val mags = sobelMagnitude(stretched, gw, gh)
    val threshold = adaptivePercentileThreshold(mags, 88).coerceAtLeast(30)
    val continuousPts = ArrayList<GridPoint>(gw * 3)
    for (y in 2 until (gh - 2)) {
      val row = y * gw
      for (x in 2 until (gw - 2)) {
        if (mags[row + x] >= threshold && countEdgeNeighbors8(mags, gw, x, y, threshold) >= 2) {
          continuousPts.add(GridPoint(x, y))
        }
      }
    }
    return quadFromPoints(continuousPts, gw, gh)
  }

  private fun stretchContrastP5P95(src: IntArray): IntArray {
    val hist = IntArray(256)
    for (v in src) hist[v.coerceIn(0, 255)]++
    val total = src.size.coerceAtLeast(1)
    val p5Target = (total * 5L) / 100L
    val p95Target = (total * 95L) / 100L
    var acc = 0L
    var p5 = 0
    var p95 = 255
    var foundP5 = false
    for (i in 0..255) {
      acc += hist[i]
      if (!foundP5 && acc >= p5Target) {
        p5 = i
        foundP5 = true
      }
      if (acc >= p95Target) {
        p95 = i
        break
      }
    }
    val span = (p95 - p5)
    if (span < 10) return src
    return IntArray(src.size) { idx -> (((src[idx] - p5) * 255) / span).coerceIn(0, 255) }
  }

  private fun countEdgeNeighbors8(mags: IntArray, gw: Int, x: Int, y: Int, threshold: Int): Int {
    var count = 0
    for (dy in -1..1) {
      val row = (y + dy) * gw
      for (dx in -1..1) {
        if ((dx != 0 || dy != 0) && mags[row + x + dx] >= threshold) count++
      }
    }
    return count
  }

  private fun computeBorderStats(grid: IntArray, gw: Int, gh: Int): Pair<Int, Int> {
    var borderSum = 0L
    var borderCnt = 0L
    for (x in 0 until gw) {
      borderSum += grid[x] + grid[(gh - 1) * gw + x]
      borderCnt += 2
    }
    for (y in 0 until gh) {
      borderSum += grid[y * gw] + grid[y * gw + (gw - 1)]
      borderCnt += 2
    }
    if (borderCnt == 0L) return 0 to 0
    val bg = (borderSum / borderCnt).toInt()
    var madSum = 0L
    for (x in 0 until gw) {
      madSum += abs(grid[x] - bg) + abs(grid[(gh - 1) * gw + x] - bg)
    }
    for (y in 0 until gh) {
      madSum += abs(grid[y * gw] - bg) + abs(grid[y * gw + (gw - 1)] - bg)
    }
    return bg to (madSum / borderCnt).toInt()
  }

  private fun gaussianBlur3x3(src: IntArray, w: Int, h: Int): IntArray {
    val out = src.copyOf()
    for (y in 1 until (h - 1)) {
      val r0 = (y - 1) * w
      val r1 = y * w
      val r2 = (y + 1) * w
      for (x in 1 until (w - 1)) {
        val sum =
          src[r0 + x - 1] + src[r0 + x] * 2 + src[r0 + x + 1] +
            src[r1 + x - 1] * 2 + src[r1 + x] * 4 + src[r1 + x + 1] * 2 +
            src[r2 + x - 1] + src[r2 + x] * 2 + src[r2 + x + 1]
        out[r1 + x] = sum shr 4
      }
    }
    return out
  }

  private fun sobelMagnitude(src: IntArray, w: Int, h: Int): IntArray {
    val mag = IntArray(w * h)
    for (y in 1 until (h - 1)) {
      val r0 = (y - 1) * w
      val r1 = y * w
      val r2 = (y + 1) * w
      for (x in 1 until (w - 1)) {
        val tl = src[r0 + x - 1]
        val tc = src[r0 + x]
        val tr = src[r0 + x + 1]
        val ml = src[r1 + x - 1]
        val mr = src[r1 + x + 1]
        val bl = src[r2 + x - 1]
        val bc = src[r2 + x]
        val br = src[r2 + x + 1]
        val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
        val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
        mag[r1 + x] = abs(gx) + abs(gy)
      }
    }
    return mag
  }

  private fun adaptivePercentileThreshold(mags: IntArray, percentile: Int): Int {
    val hist = IntArray(256)
    var nonZero = 0
    for (m in mags) {
      if (m > 0) {
        hist[(m / 4).coerceAtMost(255)]++
        nonZero++
      }
    }
    if (nonZero < 24) return 60
    val target = (nonZero.toLong() * percentile.toLong() / 100L).toInt()
    var acc = 0
    for (bin in hist.indices) {
      acc += hist[bin]
      if (acc >= target) return bin * 4
    }
    return 60
  }

  private fun quadFromPoints(points: List<GridPoint>, gw: Int, gh: Int): DocumentQuadModel? {
    if (points.size < 16) return null
    val hull = convexHull(points)
    if (hull.size < 4) return null

    var tl = hull[0]
    var tr = hull[0]
    var br = hull[0]
    var bl = hull[0]
    for (p in hull) {
      if (p.x + p.y < tl.x + tl.y) tl = p
      if (p.x + p.y > br.x + br.y) br = p
      if (p.x - p.y > tr.x - tr.y) tr = p
      if (p.x - p.y < bl.x - bl.y) bl = p
    }

    val invW = 1f / (gw - 1).coerceAtLeast(1).toFloat()
    val invH = 1f / (gh - 1).coerceAtLeast(1).toFloat()
    val quad =
      DocumentQuadModel(
        topLeft = NormalizedCorner((tl.x * invW).coerceIn(0.02f, 0.98f), (tl.y * invH).coerceIn(0.02f, 0.98f)),
        topRight = NormalizedCorner((tr.x * invW).coerceIn(0.02f, 0.98f), (tr.y * invH).coerceIn(0.02f, 0.98f)),
        bottomRight = NormalizedCorner((br.x * invW).coerceIn(0.02f, 0.98f), (br.y * invH).coerceIn(0.02f, 0.98f)),
        bottomLeft = NormalizedCorner((bl.x * invW).coerceIn(0.02f, 0.98f), (bl.y * invH).coerceIn(0.02f, 0.98f)),
      )
    val area = polygonArea(quad)
    return if (area in 0.08..0.95 && isStrictlyConvexQuad(quad)) quad else null
  }

  /** Verifica que las 4 esquinas formen un cuadrilátero estrictamente convexo sin aristas cruzadas. */
  internal fun isStrictlyConvexQuad(q: DocumentQuadModel): Boolean {
    val pts = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
    var expectedSign = 0
    for (i in 0 until 4) {
      val a = pts[i]
      val b = pts[(i + 1) % 4]
      val c = pts[(i + 2) % 4]
      val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
      if (abs(cross) < 1e-4f) return false
      val sign = if (cross > 0f) 1 else -1
      if (expectedSign == 0) expectedSign = sign else if (expectedSign != sign) return false
    }
    return true
  }

  private fun convexHull(points: List<GridPoint>): List<GridPoint> {
    val sorted = points.distinct().sorted()
    if (sorted.size <= 3) return sorted

    fun cross(o: GridPoint, a: GridPoint, b: GridPoint): Long =
      (a.x - o.x).toLong() * (b.y - o.y).toLong() - (a.y - o.y).toLong() * (b.x - o.x).toLong()

    val lower = ArrayList<GridPoint>(sorted.size)
    for (p in sorted) {
      while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0L) {
        lower.removeAt(lower.lastIndex)
      }
      lower.add(p)
    }
    val upper = ArrayList<GridPoint>(sorted.size)
    for (i in sorted.lastIndex downTo 0) {
      val p = sorted[i]
      while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0L) {
        upper.removeAt(upper.lastIndex)
      }
      upper.add(p)
    }
    lower.removeAt(lower.lastIndex)
    upper.removeAt(upper.lastIndex)
    lower.addAll(upper)
    return lower
  }

  private fun contrastFallback(grid: IntArray, gw: Int, gh: Int): DocumentQuadModel? {
    val (bg, mad) = computeBorderStats(grid, gw, gh)
    if (gw <= 0 || gh <= 0) return null
    val minDiff = if (bg >= 145) (mad * 2 + 10).coerceIn(14, 26) else 28
    val fg = ArrayList<GridPoint>()
    for (y in 2 until (gh - 2)) {
      val row = y * gw
      for (x in 2 until (gw - 2)) {
        if (abs(grid[row + x] - bg) > minDiff) fg.add(GridPoint(x, y))
      }
    }
    val total = (gw * gh).coerceAtLeast(1)
    if (fg.size < (total / 14).coerceAtLeast(20) || fg.size > (total * 92) / 100) return null
    return quadFromPoints(fg, gw, gh)
  }

  private fun polygonArea(q: DocumentQuadModel): Double {
    val pts = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
    var area2 = 0.0
    for (i in 0 until 4) {
      val a = pts[i]
      val b = pts[(i + 1) % 4]
      area2 += a.x.toDouble() * b.y.toDouble() - b.x.toDouble() * a.y.toDouble()
    }
    return abs(area2) * 0.5
  }
}
