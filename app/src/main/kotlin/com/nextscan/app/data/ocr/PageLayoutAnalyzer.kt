package com.nextscan.app.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.core.runSuspendCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DetectedPdfTextLine
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Analizador híbrido de diseño de página para el estudio *Tap-to-Edit*:
 * 1. En PDFs digitales extrae en milisegundos las líneas, fuentes (`/BaseFont`), tamaños en `pt`,
 *    interlineado y espaciados reales desde el motor matricial Rust (`inspectPdfPageLayout`).
 * 2. En PDFs escaneados (fotos sin capa de texto), analiza el `Bitmap` renderizado con Tesseract
 *    HOCR sin conexión para devolver las coordenadas reales de cada renglón, estimando tamaño en `pt`
 *    y muestreando el color real de la tinta y del papel.
 */
/** Resultado de una sola lectura del PDF digital: líneas de texto y objetos de imagen detectados. */
data class DigitalPageElements(
  val lines: List<DetectedPdfTextLine>,
  val images: List<DetectedPdfImageObject>,
  val inspectedDigital: Boolean,
)

class PageLayoutAnalyzer(
  private val context: Context,
  private val nativeEngine: NativeScanEngine,
  private val ocrEngine: OfflineOcrEngine? = null,
  private val scheduler: ProcessingScheduler? = null,
) {

  /**
   * Lee el archivo PDF una sola vez bajo presupuesto de E/S para inspeccionar simultáneamente
   * líneas de texto digital y objetos de imagen/sellos incrustados en [page1Based].
   */
  suspend fun inspectDigitalPageOnce(filePath: String, page1Based: Int): DigitalPageElements {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, filePath)) {
      return DigitalPageElements(emptyList(), emptyList(), inspectedDigital = true)
    }
    val file = File(filePath)
    if (!file.exists() || file.length() > MAX_DIGITAL_INSPECT_BYTES) {
      return DigitalPageElements(emptyList(), emptyList(), inspectedDigital = true)
    }
    val task: suspend () -> DigitalPageElements = {
      runCancelSafeCatching {
        val bytes = file.readBytes()
        val lines = nativeEngine.inspectPdfPageLayout(bytes, page1Based).getOrDefault(emptyList())
        val images = PdfEmbeddedImageDetector.detectImagesOnPage(bytes, page1Based, null)
        DigitalPageElements(lines = lines, images = images, inspectedDigital = true)
      }.getOrDefault(DigitalPageElements(emptyList(), emptyList(), inspectedDigital = true))
    }
    return if (scheduler != null) scheduler.runIoTask(task) else withContext(Dispatchers.IO) { task() }
  }

  /** Ejecuta únicamente el respaldo HOCR local sobre [renderedPageBitmap] para páginas escaneadas. */
  suspend fun detectScannedLinesOnly(renderedPageBitmap: Bitmap?): List<DetectedPdfTextLine> {
    val bmp = renderedPageBitmap ?: return emptyList()
    val ocr = ocrEngine ?: return emptyList()
    if (ocr.ensureSpanishModelReady().isFailure) return emptyList()
    return runSuspendCatching { extractScannedLinesViaHocr(bmp) }.getOrDefault(emptyList())
  }

  /** Detecta todos los renglones tocables de la página (`1-indexada`) sobre su `Bitmap` ya cargado. */
  suspend fun detectEditableLines(
    filePath: String,
    page1Based: Int,
    renderedPageBitmap: Bitmap?,
  ): List<DetectedPdfTextLine> {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, filePath)) return emptyList()
    val file = File(filePath)
    if (!file.exists()) return emptyList()

    // 1. Intento instantáneo sobre capa digital PDF en Rust bajo presupuesto de E/S
    if (file.length() <= MAX_DIGITAL_INSPECT_BYTES) {
      val readDigital: suspend () -> List<DetectedPdfTextLine> = {
        runCancelSafeCatching {
          nativeEngine.inspectPdfPageLayout(file.readBytes(), page1Based).getOrDefault(emptyList())
        }.getOrDefault(emptyList())
      }
      val digital = if (scheduler != null) scheduler.runIoTask(readDigital) else withContext(Dispatchers.IO) { readDigital() }
      if (digital.isNotEmpty()) return digital
    }

    // 2. Respaldo para documentos escaneados: detección de cajas por renglón con Tesseract HOCR local (8-bit)
    val bmp = renderedPageBitmap ?: return emptyList()
    val ocr = ocrEngine ?: return emptyList()
    if (ocr.ensureSpanishModelReady().isFailure) return emptyList()
    return runSuspendCatching { extractScannedLinesViaHocr(bmp) }.getOrDefault(emptyList())
  }

  /** Detecta imágenes, sellos y logotipos XObject incrustados dentro de [page1Based]. */
  suspend fun detectEmbeddedImages(
    filePath: String,
    page1Based: Int,
    renderedPageBitmap: Bitmap?,
  ): List<DetectedPdfImageObject> {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, filePath)) return emptyList()
    val file = File(filePath)
    if (!file.exists() || file.length() > MAX_DIGITAL_INSPECT_BYTES) return emptyList()
    val task: suspend () -> List<DetectedPdfImageObject> = {
      runCancelSafeCatching {
        PdfEmbeddedImageDetector.detectImagesOnPage(file.readBytes(), page1Based, renderedPageBitmap)
      }.getOrDefault(emptyList())
    }
    return if (scheduler != null) scheduler.runIoTask(task) else withContext(Dispatchers.IO) { task() }
  }

  private suspend fun extractScannedLinesViaHocr(bitmap: Bitmap): List<DetectedPdfTextLine> {
    if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return emptyList()
    val ocr = ocrEngine ?: return emptyList()
    val hocr = ocr.extractHocrFromBitmap(bitmap).getOrDefault("")
    return if (hocr.isBlank()) emptyList() else parseHocrLines(hocr, bitmap)
  }

  companion object {
    private const val MAX_DIGITAL_INSPECT_BYTES = 28L * 1024 * 1024
    private const val A4_HEIGHT_PT = 841.89f
    private val HOCR_LINE_OPEN_REGEX =
      Regex(
        "<span[^>]*class=['\"](?:ocr_line|ocr_header|ocr_caption)['\"][^>]*>",
        RegexOption.IGNORE_CASE,
      )
    private val BBOX_ATTR_REGEX = Regex("bbox\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)")
    private val HTML_TAG_REGEX = Regex("<[^>]+>")

    internal fun parseHocrLines(hocr: String, bitmap: Bitmap): List<DetectedPdfTextLine> {
      val bw = bitmap.width.toFloat().coerceAtLeast(1f)
      val bh = bitmap.height.toFloat().coerceAtLeast(1f)
      val opens = HOCR_LINE_OPEN_REGEX.findAll(hocr).toList()
      if (opens.isEmpty()) return emptyList()
      val raw = ArrayList<DetectedPdfTextLine>(opens.size)
      for ((idx, openMatch) in opens.withIndex()) {
        val bbox = BBOX_ATTR_REGEX.find(openMatch.value) ?: continue
        val x0 = bbox.groupValues[1].toIntOrNull() ?: continue
        val y0 = bbox.groupValues[2].toIntOrNull() ?: continue
        val x1 = bbox.groupValues[3].toIntOrNull() ?: continue
        val y1 = bbox.groupValues[4].toIntOrNull() ?: continue
        if (x1 <= x0 + 6 || y1 <= y0 + 5) continue
        val contentStart = openMatch.range.last + 1
        val contentEnd = if (idx + 1 < opens.size) opens[idx + 1].range.first else hocr.length
        val slice = hocr.substring(contentStart, contentEnd)
        val plain =
          HTML_TAG_REGEX.replace(slice, " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (plain.isEmpty()) continue
        val xn = (x0 / bw).coerceIn(0f, 0.97f)
        val yn = (y0 / bh).coerceIn(0f, 0.97f)
        val wn = ((x1 - x0) / bw).coerceIn(0.02f, (1f - xn).coerceAtLeast(0.02f))
        val hn = ((y1 - y0) / bh).coerceIn(0.01f, (1f - yn).coerceAtLeast(0.01f))
        val estFontPt = (hn * A4_HEIGHT_PT * 0.80f).coerceIn(7.5f, 36f)
        val inkRgb = sampleDarkestInkRgb(bitmap, xn, yn, wn, hn)
        raw +=
          DetectedPdfTextLine(
            xNorm = xn,
            yNorm = yn,
            widthNorm = wn,
            heightNorm = hn,
            fontSizePt = estFontPt,
            lineSpacingPt = estFontPt * 1.24f,
            charSpacingPt = 0f,
            wordSpacingPt = 0f,
            colorRgb = inkRgb,
            fontFamily = "Arial",
            familyClass = "sans",
            isBold = false,
            isItalic = false,
            text = plain,
          )
      }
      return raw
    }

    /**
     * Muestrea el perímetro exterior de un recuadro sobre la página renderizada y devuelve el color
     * mediano del papel (`0xRRGGBB`), logrando que el corrector se funda con hojas crema o grises.
     */
    fun samplePaperBackgroundRgb(
      bitmap: Bitmap?,
      xNorm: Float,
      yNorm: Float,
      widthNorm: Float,
      heightNorm: Float,
    ): Int {
      val bmp = bitmap?.takeIf { !it.isRecycled && it.width >= 16 && it.height >= 16 } ?: return 0xFFFFFF
      val left = ((xNorm * bmp.width).toInt() - 4).coerceIn(0, bmp.width - 1)
      val right = (((xNorm + widthNorm) * bmp.width).toInt() + 4).coerceIn(0, bmp.width - 1)
      val top = ((yNorm * bmp.height).toInt() - 4).coerceIn(0, bmp.height - 1)
      val bottom = (((yNorm + heightNorm) * bmp.height).toInt() + 4).coerceIn(0, bmp.height - 1)

      val rs = ArrayList<Int>(48)
      val gs = ArrayList<Int>(48)
      val bs = ArrayList<Int>(48)
      val stepX = ((right - left) / 10).coerceAtLeast(1)
      var x = left
      while (x <= right) {
        for (yy in listOf(top, bottom)) {
          val px = bmp.getPixel(x, yy)
          val r = Color.red(px)
          val g = Color.green(px)
          val b = Color.blue(px)
          // Ignorar trazos de tinta oscura en el borde al calcular el tono del papel
          if (r + g + b >= 360) {
            rs += r
            gs += g
            bs += b
          }
        }
        x += stepX
      }
      if (rs.size < 4) return 0xFFFFFF
      rs.sort()
      gs.sort()
      bs.sort()
      val mid = rs.size / 2
      return ((rs[mid] and 0xFF) shl 16) or ((gs[mid] and 0xFF) shl 8) or (bs[mid] and 0xFF)
    }

    /** Muestrea el tono real de la tinta oscura dentro de un renglón escaneado. */
    fun sampleDarkestInkRgb(
      bitmap: Bitmap?,
      xNorm: Float,
      yNorm: Float,
      widthNorm: Float,
      heightNorm: Float,
    ): Int {
      val bmp = bitmap?.takeIf { !it.isRecycled && it.width >= 16 && it.height >= 16 } ?: return 0x111114
      val x0 = (xNorm * bmp.width).toInt().coerceIn(0, bmp.width - 1)
      val x1 = ((xNorm + widthNorm) * bmp.width).toInt().coerceIn(x0, bmp.width - 1)
      val y0 = (yNorm * bmp.height).toInt().coerceIn(0, bmp.height - 1)
      val y1 = ((yNorm + heightNorm) * bmp.height).toInt().coerceIn(y0, bmp.height - 1)
      var bestLuma = 999
      var bestRgb = 0x111114
      val stepX = ((x1 - x0) / 14).coerceAtLeast(1)
      val stepY = ((y1 - y0) / 5).coerceAtLeast(1)
      var y = y0
      while (y <= y1) {
        var x = x0
        while (x <= x1) {
          val px = bmp.getPixel(x, y)
          val r = Color.red(px)
          val g = Color.green(px)
          val b = Color.blue(px)
          val luma = (r * 77 + g * 150 + b * 29) shr 8
          if (luma < bestLuma) {
            bestLuma = luma
            bestRgb = (r shl 16) or (g shl 8) or b
          }
          x += stepX
        }
        y += stepY
      }
      return if (bestLuma <= 185) bestRgb else 0x111114
    }
  }
}
