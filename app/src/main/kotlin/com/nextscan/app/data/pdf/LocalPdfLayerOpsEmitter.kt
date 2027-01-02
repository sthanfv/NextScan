package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Emisor vectorial compartido de operadores PDF 1.4 para capas del compositor (resaltados,
 * cuadros de texto con o sin `richSpans`, imágenes con matriz de rotación `cm` y firmas con
 * fecha solidaria a la rotación). Reutilizado tanto por [LocalPdfVectorWriter] como por
 * [LocalPdfStructuralOverlayComposer] para garantizar paridad exacta sin duplicar lógica.
 */
internal object LocalPdfLayerOpsEmitter {

  /** Descriptor inmutable de una fuente estándar Base-14 con codificación `WinAnsiEncoding`. */
  data class Base14FontSpec(val suffix: String, val baseFont: String)

  val BASE14_SPECS: List<Base14FontSpec> =
    listOf(
      Base14FontSpec("FReg", "Helvetica"),
      Base14FontSpec("FBold", "Helvetica-Bold"),
      Base14FontSpec("FItal", "Helvetica-Oblique"),
      Base14FontSpec("FBI", "Helvetica-BoldOblique"),
      Base14FontSpec("FSerif", "Times-Roman"),
      Base14FontSpec("FSerifB", "Times-Bold"),
      Base14FontSpec("FSerifI", "Times-Italic"),
      Base14FontSpec("FSerifBI", "Times-BoldItalic"),
      Base14FontSpec("FMono", "Courier"),
      Base14FontSpec("FMonoB", "Courier-Bold"),
      Base14FontSpec("FMonoI", "Courier-Oblique"),
      Base14FontSpec("FMonoBI", "Courier-BoldOblique"),
    )

  private val BASE14_BY_SUFFIX: Map<String, String> = BASE14_SPECS.associate { it.suffix to it.baseFont }

  /** Devuelve el nombre Base-14 correspondiente al sufijo de recurso PDF. */
  fun baseFontForSuffix(suffix: String): String = BASE14_BY_SUFFIX[suffix] ?: "Helvetica"

  /** Resuelve el sufijo de recurso Base-14 según familia, negrita y cursiva. */
  fun resolveFontResource(familyClass: String, bold: Boolean, italic: Boolean): String =
    when (familyClass.lowercase(Locale.ROOT)) {
      "serif" -> if (bold && italic) "FSerifBI" else if (bold) "FSerifB" else if (italic) "FSerifI" else "FSerif"
      "mono" -> if (bold && italic) "FMonoBI" else if (bold) "FMonoB" else if (italic) "FMonoI" else "FMono"
      else -> if (bold && italic) "FBI" else if (bold) "FBold" else if (italic) "FItal" else "FReg"
    }

  /** Emite un rectángulo de resaltado translúcido usando el `/ExtGState` indicado. */
  fun appendHighlightOps(
    ops: StringBuilder,
    hi: PageComposerLayer.HighlightBox,
    pageW: Float,
    pageH: Float,
    highlightGsName: String = "GSHi",
  ) {
    val boxW = (pageW * hi.widthNorm).coerceAtLeast(8f)
    val boxH = (pageH * hi.heightNorm).coerceAtLeast(6f)
    val x = (pageW * hi.xNorm).coerceIn(0f, (pageW - boxW).coerceAtLeast(0f))
    val y = (pageH * (1f - hi.yNorm) - boxH).coerceIn(0f, (pageH - boxH).coerceAtLeast(0f))
    val (r, g, b) = rgbFloat(hi.colorRgb)
    ops.append(fmt("q /%s gs %.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f Q\n", highlightGsName, r, g, b, x, y, boxW, boxH))
  }

  /** Emite un cuadro de texto vectorial, delegando a [LocalPdfStyledTextOps] si posee `richSpans`. */
  fun appendTextBoxOps(
    ops: StringBuilder,
    tb: PageComposerLayer.TextBox,
    pageW: Float,
    pageH: Float,
    resolveFont: (familyClass: String, bold: Boolean, italic: Boolean) -> String = ::resolveFontResource,
  ) {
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
      LocalPdfStyledTextOps.appendSpannedTextBoxOps(ops, tb, clean, boxX, boxW, topY, pageW, pageH, resolveFont)
      return
    }

    val fontPt = tb.fontSizePt.coerceIn(6f, 200f)
    val leading = (fontPt * tb.lineSpacingMult.coerceIn(0.9f, 2.5f)).coerceAtLeast(6f)
    val fontKey = resolveFont(tb.familyClass, tb.isBold, tb.isItalic)
    val usableW = (boxW - 4f).coerceAtLeast(fontPt * 1.5f)
    val lines = LocalPdfStreamBuilder.wrapText(clean.trimEnd(), usableW, fontPt)
    val (tr, tg, tbCol) = rgbFloat(tb.textRgb)

    ops.append("q\n")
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

  /** Emite una imagen XObject preservando relación de aspecto opcional y rotación centrada `cm`. */
  fun appendImageOps(
    ops: StringBuilder,
    resName: String,
    img: LocalPdfVectorWriter.EncodedImage,
    xNorm: Float,
    yNorm: Float,
    widthNorm: Float,
    heightNorm: Float,
    keepAspect: Boolean,
    pageW: Float,
    pageH: Float,
    rotationDeg: Float = 0f,
  ) {
    val rect = computeFittedRect(img, xNorm, yNorm, widthNorm, heightNorm, keepAspect, pageW, pageH)
    val rot = normalizeRotationDeg(rotationDeg)
    if (abs(rot) > 0.1f) {
      val rad = Math.toRadians(-rot.toDouble())
      val c = cos(rad).toFloat()
      val s = sin(rad).toFloat()
      val cx = rect.x + rect.w * 0.5f
      val cy = rect.y + rect.h * 0.5f
      ops.append(
        fmt(
          "q %.4f %.4f %.4f %.4f %.2f %.2f cm %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q\n",
          c, s, -s, c, cx, cy, rect.w, rect.h, -rect.w * 0.5f, -rect.h * 0.5f, resName,
        ),
      )
    } else {
      ops.append(fmt("q %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q\n", rect.w, rect.h, rect.x, rect.y, resName))
    }
  }

  /**
   * Emite una firma XObject y su etiqueta opcional de fecha rotando **ambas solidariamente**
   * alrededor del centro de la firma cuando `rotationDeg != 0` (paridad exacta con Compose y Rust).
   */
  fun appendSignatureOps(
    ops: StringBuilder,
    resName: String,
    img: LocalPdfVectorWriter.EncodedImage,
    sig: PageComposerLayer.SignatureBox,
    pageW: Float,
    pageH: Float,
    regularFontName: String = "FReg",
  ) {
    val rect = computeFittedRect(img, sig.xNorm, sig.yNorm, sig.widthNorm, sig.heightNorm, true, pageW, pageH)
    val rot = normalizeRotationDeg(sig.rotationDeg)
    val dateLabel = sig.dateLabel?.trim()?.takeIf { it.isNotEmpty() }
    if (abs(rot) > 0.1f) {
      val rad = Math.toRadians(-rot.toDouble())
      val c = cos(rad).toFloat()
      val s = sin(rad).toFloat()
      val cx = rect.x + rect.w * 0.5f
      val cy = rect.y + rect.h * 0.5f
      ops.append(fmt("q %.4f %.4f %.4f %.4f %.2f %.2f cm\n", c, s, -s, c, cx, cy))
      ops.append(fmt("q %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q\n", rect.w, rect.h, -rect.w * 0.5f, -rect.h * 0.5f, resName))
      if (dateLabel != null) {
        ops.append(fmt("q BT /%s 8.5 Tf 0.25 0.27 0.32 rg %.2f %.2f Td ", regularFontName, -rect.w * 0.5f, -rect.h * 0.5f - 11f))
        ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(dateLabel)).append(" Tj ET Q\n")
      }
      ops.append("Q\n")
    } else {
      ops.append(fmt("q %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q\n", rect.w, rect.h, rect.x, rect.y, resName))
      if (dateLabel != null) {
        val dateX = rect.x.coerceIn(8f, (pageW - 24f).coerceAtLeast(8f))
        val dateY = (rect.y - 11f).coerceIn(8f, (pageH - 12f).coerceAtLeast(8f))
        ops.append(fmt("q BT /%s 8.5 Tf 0.25 0.27 0.32 rg %.2f %.2f Td ", regularFontName, dateX, dateY))
        ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(dateLabel)).append(" Tj ET Q\n")
      }
    }
  }

  private fun computeFittedRect(
    img: LocalPdfVectorWriter.EncodedImage,
    xNorm: Float,
    yNorm: Float,
    widthNorm: Float,
    heightNorm: Float,
    keepAspect: Boolean,
    pageW: Float,
    pageH: Float,
  ): FittedRect {
    val boxW = (pageW * widthNorm).coerceAtLeast(16f)
    val boxH = (pageH * heightNorm).coerceAtLeast(16f)
    val dw: Float
    val dh: Float
    val dx: Float
    val dy: Float
    if (keepAspect) {
      val sc = min(boxW / img.widthPx.coerceAtLeast(1), boxH / img.heightPx.coerceAtLeast(1))
      dw = (img.widthPx * sc).coerceAtLeast(12f)
      dh = (img.heightPx * sc).coerceAtLeast(12f)
      dx = (boxW - dw) * 0.5f
      dy = (boxH - dh) * 0.5f
    } else {
      dw = boxW
      dh = boxH
      dx = 0f
      dy = 0f
    }
    val x = (pageW * xNorm + dx).coerceIn(0f, (pageW - dw).coerceAtLeast(0f))
    val y = (pageH * (1f - yNorm) - dh - dy).coerceIn(0f, (pageH - dh).coerceAtLeast(0f))
    return FittedRect(x, y, dw, dh)
  }

  private fun normalizeRotationDeg(rawDeg: Float): Float = if (rawDeg.isFinite()) rawDeg % 360f else 0f

  private fun rgbFloat(rgb: Int): Triple<Float, Float, Float> =
    Triple(((rgb shr 16) and 0xFF) / 255f, ((rgb shr 8) and 0xFF) / 255f, (rgb and 0xFF) / 255f)

  private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)

  private data class FittedRect(val x: Float, val y: Float, val w: Float, val h: Float)
}
