package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.StyledTextRun
import com.nextscan.app.domain.model.TextSpanStyleEngine
import java.util.Locale

/**
 * Escritor PDF vectorial de segmentos con estilo parcial (`richSpans`) para [LocalPdfVectorWriter].
 *
 * Emite cambios reales de fuente Base-14 (`/FReg` ↔ `/FBold` / `/FItal` / `/FBI`, Serif o Mono)
 * y color RGB (`r g b rg`) en la misma línea respetando ajuste de ancho real y alineación.
 */
internal object LocalPdfStyledTextOps {
  /** Genera los operadores PDF de un [PageComposerLayer.TextBox] con tramos de estilo mixto. */
  fun appendSpannedTextBoxOps(
    ops: StringBuilder,
    tb: PageComposerLayer.TextBox,
    cleanText: String,
    boxX: Float,
    boxW: Float,
    topY: Float,
    pageW: Float,
    pageH: Float,
    resolveFontResource: (familyClass: String, bold: Boolean, italic: Boolean) -> String,
  ) {
    val fontPt = tb.fontSizePt.coerceIn(6f, 200f)
    val lineMult = tb.lineSpacingMult.coerceIn(0.9f, 2.5f)
    val baseLeading = (fontPt * lineMult).coerceAtLeast(6f)
    val usableW = (boxW - 4f).coerceAtLeast(fontPt * 1.5f)
    val trimmed = cleanText.trimEnd()
    val lines =
      TextSpanStyleEngine.wrapStyledLinesScaled(
        text = trimmed,
        spans = tb.richSpans,
        baseBold = tb.isBold,
        baseItalic = tb.isItalic,
        baseRgb = tb.textRgb,
        maxWidthPt = usableW,
      ) { segment, bold, _, scale ->
        measureStyledSegmentWidthPt(segment, (fontPt * scale).coerceIn(5f, 220f), bold)
      }

    ops.append("q\n")
    var currentTopY = topY
    for (idx in lines.indices) {
      val runs = lines[idx]
      if (runs.isEmpty()) {
        currentTopY -= baseLeading
        continue
      }
      val lineMaxScale = runs.maxOfOrNull { it.fontScale }?.coerceIn(0.65f, 2.20f) ?: 1.0f
      val lineFontPt = (fontPt * lineMaxScale).coerceIn(5f, 220f)
      val rawBaseY = currentTopY - lineFontPt * 0.86f
      if (rawBaseY < 4f) break
      val baseY = rawBaseY.coerceAtMost(pageH - 4f)
      val lineWidth =
        runs.sumOf { run ->
          measureStyledSegmentWidthPt(run.text, (fontPt * run.fontScale).coerceIn(5f, 220f), run.isBold).toDouble()
        }.toFloat()
      val isLastOfPara = idx == lines.lastIndex || lines.getOrNull(idx + 1).isNullOrEmpty()
      val spaces = runs.sumOf { run -> run.text.count { it == ' ' } }
      val wordSpaceTw =
        if (tb.alignment == ComposerTextAlignment.JUSTIFY && !isLastOfPara && spaces > 0 && lineWidth < usableW) {
          ((usableW - lineWidth) / spaces).coerceIn(0f, lineFontPt * 0.9f)
        } else {
          0f
        }
      var cursorX =
        when (tb.alignment) {
          ComposerTextAlignment.LEFT, ComposerTextAlignment.JUSTIFY -> boxX + 2f
          ComposerTextAlignment.CENTER -> boxX + ((boxW - lineWidth) * 0.5f).coerceAtLeast(2f)
          ComposerTextAlignment.RIGHT -> boxX + (boxW - lineWidth - 2f).coerceAtLeast(2f)
        }.coerceIn(2f, (pageW - 8f).coerceAtLeast(2f))

      ops.append("BT\n")
      if (wordSpaceTw > 0.001f) {
        ops.append(fmt("%.3f Tw\n", wordSpaceTw))
      }
      for (run in runs) {
        if (run.text.isEmpty()) continue
        val runPt = (fontPt * run.fontScale).coerceIn(5f, 220f)
        appendSingleStyledRun(ops, run, tb.familyClass, runPt, cursorX, baseY, resolveFontResource)
        val runSpaces = run.text.count { it == ' ' }
        cursorX += measureStyledSegmentWidthPt(run.text, runPt, run.isBold) + runSpaces * wordSpaceTw
      }
      if (wordSpaceTw > 0.001f) {
        ops.append("0 Tw\n")
      }
      ops.append("ET\n")
      currentTopY -= (lineFontPt * lineMult).coerceAtLeast(baseLeading)
    }
    ops.append("Q\n")
  }

  private fun appendSingleStyledRun(
    ops: StringBuilder,
    run: StyledTextRun,
    familyClass: String,
    fontPt: Float,
    x: Float,
    y: Float,
    resolveFontResource: (familyClass: String, bold: Boolean, italic: Boolean) -> String,
  ) {
    val fontKey = resolveFontResource(familyClass, run.isBold, run.isItalic)
    val r = ((run.textRgb shr 16) and 0xFF) / 255f
    val g = ((run.textRgb shr 8) and 0xFF) / 255f
    val b = (run.textRgb and 0xFF) / 255f
    ops.append(fmt("/%s %.2f Tf %.3f %.3f %.3f rg 1 0 0 1 %.2f %.2f Tm ", fontKey, fontPt, r, g, b, x, y))
    ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(run.text)).append(" Tj\n")
  }

  private fun measureStyledSegmentWidthPt(text: String, fontPt: Float, isBold: Boolean): Float {
    val base = LocalPdfStreamBuilder.estimateLineWidthPt(text, fontPt)
    return if (isBold) base * 1.06f else base
  }

  private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)
}
