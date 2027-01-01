package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Escritor vectorial PDF 1.4 puro en Kotlin (`xref` exacto en bytes, sin dependencias externas):
 * genera páginas en blanco de cualquier tamaño (A4/Carta/Oficio), incrusta imágenes `/DCTDecode`,
 * firmas/imágenes con transparencia `/SMask`, texto multilínea en `WinAnsiEncoding` (español
 * completo `áéíóúñÑ¿¡`), resaltados translúcidos `/ExtGState`, marcas de agua y numeración.
 */
internal object LocalPdfVectorWriter {

  data class VectorPageSpec(
    val widthPt: Float = 595f,
    val heightPt: Float = 842f,
    val backgroundJpeg: EncodedImage? = null,
    val layers: List<PageComposerLayer> = emptyList(),
    val watermarkText: String? = null,
    val watermarkOpacity: Float = 0.20f,
    val pageNumberLabel: String? = null,
  )

  data class EncodedImage(
    val bytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
    val isJpeg: Boolean,
    val alphaMask: ByteArray? = null,
  )

  /** Crea un PDF 1.4 en blanco de `pageCount` hojas (`1..80`) con dimensiones exactas en puntos. */
  fun buildBlankPdf(widthPt: Float, heightPt: Float, pageCount: Int = 1): ByteArray {
    val safeW = widthPt.coerceIn(144f, 1684f)
    val safeH = heightPt.coerceIn(144f, 2384f)
    val count = pageCount.coerceIn(1, 80)
    val pages = List(count) { VectorPageSpec(widthPt = safeW, heightPt = safeH) }
    return assemblePages(pages)
  }

  /** Ensambla un PDF 1.4 completo con capas vectoriales, imágenes y fondos opcionales. */
  fun assemblePages(pages: List<VectorPageSpec>): ByteArray {
    require(pages.isNotEmpty()) { "El documento debe contener al menos una página." }
    val w = LocalPdfStreamBuilder()
    val catalogId = w.reserveId()
    val pagesId = w.reserveId()

    // Fuentes Base-14 estándar con codificación WinAnsiEncoding para español completo
    val fReg = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
    val fBold = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
    val fItal = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Oblique /Encoding /WinAnsiEncoding >>")
    val fBI = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-BoldOblique /Encoding /WinAnsiEncoding >>")
    val fSerif = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Times-Roman /Encoding /WinAnsiEncoding >>")
    val fSerifB = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Times-Bold /Encoding /WinAnsiEncoding >>")
    val fSerifI = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Times-Italic /Encoding /WinAnsiEncoding >>")
    val fSerifBI = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Times-BoldItalic /Encoding /WinAnsiEncoding >>")
    val fMono = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>")
    val fMonoB = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Courier-Bold /Encoding /WinAnsiEncoding >>")
    val fMonoI = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Courier-Oblique /Encoding /WinAnsiEncoding >>")
    val fMonoBI = w.addObject("<< /Type /Font /Subtype /Type1 /BaseFont /Courier-BoldOblique /Encoding /WinAnsiEncoding >>")

    val gsHighlight = w.addObject("<< /Type /ExtGState /ca 0.35 /CA 0.35 >>")
    val gsFill = w.addObject("<< /Type /ExtGState /ca 0.16 /CA 0.16 >>")
    val dynGsCache = HashMap<Int, Pair<String, Int>>()

    fun getAlphaGsName(alpha: Float): String {
      val key = (alpha.coerceIn(0.02f, 1.0f) * 100f).roundToInt().coerceIn(2, 100)
      return dynGsCache.getOrPut(key) {
        val a = key / 100f
        val name = "GSA$key"
        name to w.addObject(fmt("<< /Type /ExtGState /ca %.2f /CA %.2f >>", a, a))
      }.first
    }

    val fontDict =
      "/FReg $fReg 0 R /FBold $fBold 0 R /FItal $fItal 0 R /FBI $fBI 0 R " +
        "/FSerif $fSerif 0 R /FSerifB $fSerifB 0 R /FSerifI $fSerifI 0 R /FSerifBI $fSerifBI 0 R " +
        "/FMono $fMono 0 R /FMonoB $fMonoB 0 R /FMonoI $fMonoI 0 R /FMonoBI $fMonoBI 0 R"

    val pageIds = ArrayList<Int>(pages.size)
    for (spec in pages) {
      val pageW = spec.widthPt.coerceIn(144f, 1684f)
      val pageH = spec.heightPt.coerceIn(144f, 2384f)
      val xObjects = LinkedHashMap<String, Int>()
      val ops = StringBuilder()

      spec.backgroundJpeg?.let { bg ->
        val bgId = writeImageXObject(w, bg)
        xObjects["ImBg"] = bgId
        ops.append(fmt("q %.2f 0 0 %.2f 0 0 cm /ImBg Do Q\n", pageW, pageH))
      }

      var imgIdx = 1
      for (layer in spec.layers) {
        when (layer) {
          is PageComposerLayer.HighlightBox -> appendHighlightOps(ops, layer, pageW, pageH)
          is PageComposerLayer.TextBox -> appendTextBoxOps(ops, layer, pageW, pageH)
          is PageComposerLayer.ShapeBox -> {
            val opq = layer.opacity.coerceIn(0.05f, 1f)
            val strokeGs = if (opq < 0.99f) getAlphaGsName(opq) else null
            val effFill = (layer.fillAlpha.coerceIn(0.02f, 1f) * opq).coerceIn(0.02f, 1f)
            val fillGs = if (layer.filled) getAlphaGsName(effFill) else "GSFill"
            LocalPdfShapeOps.appendShapeOps(ops, layer, pageW, pageH, strokeGs, fillGs)
          }
          is PageComposerLayer.StampBox -> LocalPdfShapeOps.appendStampOps(ops, layer, pageW, pageH)
          is PageComposerLayer.ImageBox -> {
            encodeOverlayImage(layer.imageBytes, maxSidePx = 2200, preferAlpha = true)?.let { enc ->
              val name = "ImL${imgIdx++}"
              xObjects[name] = writeImageXObject(w, enc)
              appendImageOps(
                ops, name, enc, layer.xNorm, layer.yNorm, layer.widthNorm, layer.heightNorm,
                layer.keepAspectRatio, pageW, pageH, layer.rotationDeg,
              )
            }
          }
          is PageComposerLayer.SignatureBox -> {
            encodeOverlayImage(layer.signaturePng, maxSidePx = 1400, preferAlpha = true)?.let { enc ->
              val name = "ImS${imgIdx++}"
              xObjects[name] = writeImageXObject(w, enc)
              appendImageOps(ops, name, enc, layer.xNorm, layer.yNorm, layer.widthNorm, layer.heightNorm, true, pageW, pageH, layer.rotationDeg)
              if (!layer.dateLabel.isNullOrBlank()) {
                val dateX = (pageW * layer.xNorm).coerceIn(8f, pageW - 24f)
                val dateY = (pageH * (1f - layer.yNorm - layer.heightNorm) - 11f).coerceIn(8f, pageH - 12f)
                ops.append(fmt("q BT /FReg 8.5 Tf 0.25 0.27 0.32 rg %.2f %.2f Td ", dateX, dateY))
                ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(layer.dateLabel)).append(" Tj ET Q\n")
              }
            }
          }
        }
      }

      if (!spec.watermarkText.isNullOrBlank()) {
        val wmGs = getAlphaGsName(spec.watermarkOpacity.coerceIn(0.05f, 0.70f))
        appendWatermarkOps(ops, spec.watermarkText, wmGs, pageW, pageH)
      }
      if (!spec.pageNumberLabel.isNullOrBlank()) {
        appendPageNumberOps(ops, spec.pageNumberLabel, pageW)
      }

      val contentId = w.addStreamObject(ops.toString().toByteArray(Charsets.ISO_8859_1))
      val xObjPart =
        if (xObjects.isEmpty()) ""
        else "/XObject << ${xObjects.entries.joinToString(" ") { "/${it.key} ${it.value} 0 R" }} >> "
      val extraGs = dynGsCache.values.joinToString(" ") { "/${it.first} ${it.second} 0 R" }
      val gsDict = "/GSHi $gsHighlight 0 R /GSFill $gsFill 0 R $extraGs".trim()
      val pageDict =
        "<< /Type /Page /Parent $pagesId 0 R /MediaBox [0 0 ${fmt("%.2f", pageW)} ${fmt("%.2f", pageH)}] " +
          "/Resources << /Font << $fontDict >> /ExtGState << $gsDict >> $xObjPart>> /Contents $contentId 0 R >>"
      pageIds.add(w.addObject(pageDict))
    }

    w.putReservedObject(catalogId, "<< /Type /Catalog /Pages $pagesId 0 R >>")
    val kids = pageIds.joinToString(" ") { "$it 0 R" }
    w.putReservedObject(pagesId, "<< /Type /Pages /Kids [ $kids ] /Count ${pageIds.size} >>")
    return w.finish(catalogId)
  }

  /** Codifica una imagen JPEG/PNG/WebP preservando canal alfa en `/SMask` si existe transparencia. */
  fun encodeOverlayImage(rawBytes: ByteArray, maxSidePx: Int = 2000, preferAlpha: Boolean = true): EncodedImage? {
    if (rawBytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val isJpg = rawBytes.size >= 2 && rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xD8.toByte()
    if (isJpg && maxOf(bounds.outWidth, bounds.outHeight) <= maxSidePx) {
      return EncodedImage(rawBytes, bounds.outWidth, bounds.outHeight, isJpeg = true)
    }
    val opts = BitmapFactory.Options().apply {
      inSampleSize = LocalMultiPagePdfCompiler.computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = runCatching { BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) }.getOrNull() ?: return null
    var bmp = decoded
    try {
      val longest = maxOf(bmp.width, bmp.height)
      if (longest > maxSidePx) {
        val ratio = maxSidePx.toFloat() / longest.toFloat()
        val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).roundToInt().coerceAtLeast(1), (bmp.height * ratio).roundToInt().coerceAtLeast(1), true)
        if (scaled !== bmp) {
          bmp.recycle()
          bmp = scaled
        }
      }
      val hasAlpha =
        preferAlpha && (bmp.hasAlpha() || bmp.config == Bitmap.Config.ARGB_8888) && hasNonOpaquePixel(bmp)
      if (hasAlpha) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val rgb = ByteArray(w * h * 3)
        val alpha = ByteArray(w * h)
        for (i in pixels.indices) {
          val p = pixels[i]
          rgb[i * 3] = Color.red(p).toByte()
          rgb[i * 3 + 1] = Color.green(p).toByte()
          rgb[i * 3 + 2] = Color.blue(p).toByte()
          alpha[i] = Color.alpha(p).toByte()
        }
        return EncodedImage(rgb, w, h, isJpeg = false, alphaMask = alpha)
      }
      val out = ByteArrayOutputStream()
      bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
      return EncodedImage(out.toByteArray(), bmp.width, bmp.height, isJpeg = true)
    } finally {
      if (!bmp.isRecycled) bmp.recycle()
    }
  }

  private fun hasNonOpaquePixel(bmp: Bitmap): Boolean {
    val stepX = (bmp.width / 24).coerceAtLeast(1)
    val stepY = (bmp.height / 24).coerceAtLeast(1)
    var y = 0
    while (y < bmp.height) {
      var x = 0
      while (x < bmp.width) {
        if (Color.alpha(bmp.getPixel(x, y)) < 250) return true
        x += stepX
      }
      y += stepY
    }
    return false
  }

  private fun writeImageXObject(w: LocalPdfStreamBuilder, img: EncodedImage): Int {
    if (img.isJpeg) {
      val colorSpace = LocalPdfStreamBuilder.detectJpegColorSpace(img.bytes)
      val dict =
        "<< /Type /XObject /Subtype /Image /Width ${img.widthPx} /Height ${img.heightPx} " +
          "/ColorSpace /$colorSpace /BitsPerComponent 8 /Filter /DCTDecode /Length ${img.bytes.size} >>"
      return w.addCustomStreamObject(dict, img.bytes)
    }
    val smaskPart =
      img.alphaMask?.let { mask ->
        val cMask = LocalPdfStreamBuilder.deflateBytes(mask)?.takeIf { it.size < mask.size }
        val maskBytes = cMask ?: mask
        val filterPart = if (cMask != null) "/Filter /FlateDecode " else ""
        val maskDict =
          "<< /Type /XObject /Subtype /Image /Width ${img.widthPx} /Height ${img.heightPx} " +
            "/ColorSpace /DeviceGray /BitsPerComponent 8 $filterPart/Length ${maskBytes.size} >>"
        val smaskId = w.addCustomStreamObject(maskDict, maskBytes)
        "/SMask $smaskId 0 R "
      }.orEmpty()
    val cRgb = LocalPdfStreamBuilder.deflateBytes(img.bytes)?.takeIf { it.size < img.bytes.size }
    val rgbBytes = cRgb ?: img.bytes
    val rgbFilter = if (cRgb != null) "/Filter /FlateDecode " else ""
    val dict =
      "<< /Type /XObject /Subtype /Image /Width ${img.widthPx} /Height ${img.heightPx} " +
        "/ColorSpace /DeviceRGB /BitsPerComponent 8 $rgbFilter$smaskPart/Length ${rgbBytes.size} >>"
    return w.addCustomStreamObject(dict, rgbBytes)
  }

  private fun appendHighlightOps(ops: StringBuilder, hi: PageComposerLayer.HighlightBox, pageW: Float, pageH: Float) {
    val boxW = (pageW * hi.widthNorm).coerceAtLeast(8f)
    val boxH = (pageH * hi.heightNorm).coerceAtLeast(6f)
    val x = (pageW * hi.xNorm).coerceIn(0f, (pageW - boxW).coerceAtLeast(0f))
    val y = (pageH * (1f - hi.yNorm) - boxH).coerceIn(0f, (pageH - boxH).coerceAtLeast(0f))
    val (r, g, b) = rgbFloat(hi.colorRgb)
    ops.append(fmt("q /GSHi gs %.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f Q\n", r, g, b, x, y, boxW, boxH))
  }

  private fun appendTextBoxOps(ops: StringBuilder, tb: PageComposerLayer.TextBox, pageW: Float, pageH: Float) {
    val boxW = (pageW * tb.widthNorm).coerceAtLeast(16f)
    val boxH = (pageH * tb.heightNorm).coerceAtLeast(10f)
    val boxX = (pageW * tb.xNorm).coerceIn(0f, (pageW - boxW).coerceAtLeast(0f))
    val topY = (pageH * (1f - tb.yNorm)).coerceIn(boxH, pageH)
    val botY = (topY - boxH).coerceAtLeast(0f)

    if (tb.coverBackground) {
      val (cr, cg, cb) = rgbFloat(tb.coverRgb)
      ops.append(fmt("q %.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f Q\n", cr, cg, cb, boxX, botY, boxW, boxH))
    }
    val clean = tb.text.replace("\r\n", "\n").filter { it == '\n' || !it.isISOControl() }.take(60_000)
    if (clean.isBlank()) return
    if (tb.richSpans.isNotEmpty()) {
      LocalPdfStyledTextOps.appendSpannedTextBoxOps(ops, tb, clean, boxX, boxW, topY, pageW, pageH, ::resolveFontResource)
      return
    }

    val fontPt = tb.fontSizePt.coerceIn(6f, 200f)
    val leading = (fontPt * tb.lineSpacingMult.coerceIn(0.9f, 2.5f)).coerceAtLeast(6f)
    val fontKey = resolveFontResource(tb.familyClass, tb.isBold, tb.isItalic)
    val lines = LocalPdfStreamBuilder.wrapText(clean.trimEnd(), (boxW - 4f).coerceAtLeast(fontPt * 1.5f), fontPt)
    val (tr, tg, tbCol) = rgbFloat(tb.textRgb)

    ops.append("q\n")
    val usableW = (boxW - 4f).coerceAtLeast(fontPt * 1.5f)
    for (idx in lines.indices) {
      val line = lines[idx]
      if (line.isEmpty()) continue
      val rawBaseY = topY - fontPt * 0.86f - idx * leading
      if (rawBaseY < 4f) break
      val baseY = rawBaseY.coerceAtMost(pageH - 4f)
      val estWidth = LocalPdfStreamBuilder.estimateLineWidthPt(line, fontPt)
      val isLastLineOfParagraph = idx == lines.lastIndex || lines.getOrNull(idx + 1).isNullOrEmpty()
      val spaces = line.count { it == ' ' }
      val wordSpaceTw =
        if (tb.alignment == ComposerTextAlignment.JUSTIFY && !isLastLineOfParagraph && spaces > 0 && estWidth < usableW) {
          ((usableW - estWidth) / spaces).coerceIn(0f, fontPt * 0.9f)
        } else {
          0f
        }
      val drawX =
        when (tb.alignment) {
          ComposerTextAlignment.LEFT, ComposerTextAlignment.JUSTIFY -> boxX + 2f
          ComposerTextAlignment.CENTER -> boxX + ((boxW - estWidth) * 0.5f).coerceAtLeast(2f)
          ComposerTextAlignment.RIGHT -> boxX + (boxW - estWidth - 2f).coerceAtLeast(2f)
        }.coerceIn(2f, (pageW - 8f).coerceAtLeast(2f))
      ops.append(fmt("BT /%s %.2f Tf %.3f Tw %.3f %.3f %.3f rg %.2f %.2f Td ", fontKey, fontPt, wordSpaceTw, tr, tg, tbCol, drawX, baseY))
      ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(line)).append(" Tj 0 Tw ET\n")
    }
    ops.append("Q\n")
  }

  private fun appendImageOps(
    ops: StringBuilder, resName: String, img: EncodedImage,
    xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float,
    keepAspect: Boolean, pageW: Float, pageH: Float, rotationDeg: Float = 0f,
  ) {
    val boxW = (pageW * widthNorm).coerceAtLeast(16f)
    val boxH = (pageH * heightNorm).coerceAtLeast(16f)
    val (dw, dh, dx, dy) =
      if (keepAspect) {
        val sc = min(boxW / img.widthPx.coerceAtLeast(1), boxH / img.heightPx.coerceAtLeast(1))
        val w = (img.widthPx * sc).coerceAtLeast(12f)
        val h = (img.heightPx * sc).coerceAtLeast(12f)
        Quad(w, h, (boxW - w) * 0.5f, (boxH - h) * 0.5f)
      } else Quad(boxW, boxH, 0f, 0f)
    val x = (pageW * xNorm + dx).coerceIn(0f, (pageW - dw).coerceAtLeast(0f))
    val y = (pageH * (1f - yNorm) - dh - dy).coerceIn(0f, (pageH - dh).coerceAtLeast(0f))
    if (kotlin.math.abs(rotationDeg) > 0.1f) {
      val rad = Math.toRadians(-rotationDeg.toDouble())
      val c = cos(rad).toFloat()
      val s = sin(rad).toFloat()
      val cx = x + dw * 0.5f
      val cy = y + dh * 0.5f
      ops.append(fmt("q %.4f %.4f %.4f %.4f %.2f %.2f cm %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q\n", c, s, -s, c, cx, cy, dw, dh, -dw * 0.5f, -dh * 0.5f, resName))
    } else {
      ops.append(fmt("q %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q\n", dw, dh, x, y, resName))
    }
  }

  private fun appendWatermarkOps(ops: StringBuilder, label: String, gsName: String, pageW: Float, pageH: Float) {
    val clean = label.trim().take(60)
    if (clean.isEmpty()) return
    val angle = Math.toRadians(38.0)
    val c = cos(angle).toFloat()
    val s = sin(angle).toFloat()
    val fontSize = (pageW * 0.085f).coerceIn(28f, 56f)
    val estW = LocalPdfStreamBuilder.estimateLineWidthPt(clean, fontSize)
    val cx = (pageW * 0.5f - estW * 0.35f).coerceAtLeast(36f)
    val cy = pageH * 0.42f
    ops.append(fmt("q /%s gs 0.42 0.46 0.54 rg BT /FBold %.1f Tf %.3f %.3f %.3f %.3f %.2f %.2f Tm ", gsName, fontSize, c, s, -s, c, cx, cy))
    ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(clean)).append(" Tj ET Q\n")
  }

  private fun appendPageNumberOps(ops: StringBuilder, label: String, pageW: Float) {
    val estW = LocalPdfStreamBuilder.estimateLineWidthPt(label, 9.5f)
    val x = ((pageW - estW) * 0.5f).coerceAtLeast(12f)
    ops.append(fmt("q 0.32 0.35 0.42 rg BT /FReg 9.5 Tf %.2f 18.00 Td ", x))
    ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(label)).append(" Tj ET Q\n")
  }

  private fun resolveFontResource(familyClass: String, bold: Boolean, italic: Boolean): String =
    when (familyClass.lowercase(Locale.ROOT)) {
      "serif" -> if (bold && italic) "FSerifBI" else if (bold) "FSerifB" else if (italic) "FSerifI" else "FSerif"
      "mono" -> if (bold && italic) "FMonoBI" else if (bold) "FMonoB" else if (italic) "FMonoI" else "FMono"
      else -> if (bold && italic) "FBI" else if (bold) "FBold" else if (italic) "FItal" else "FReg"
    }

  private fun rgbFloat(rgb: Int): Triple<Float, Float, Float> =
    Triple(((rgb shr 16) and 0xFF) / 255f, ((rgb shr 8) and 0xFF) / 255f, (rgb and 0xFF) / 255f)

  private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)

  private data class Quad(val a: Float, val b: Float, val c: Float, val d: Float)
}
