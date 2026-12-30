package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.RichDocBlock
import java.util.Locale
import kotlin.math.max

/**
 * Primitivas vectoriales PDF 1.4 del **Redactor Profesional de Documentos**:
 * tablas multipágina con cabecera repetida, líneas justificadas (`Tw`) con subrayado vectorial,
 * encabezados, pies de página, fuentes Type1 WinAnsi e inserción de firmas PNG con `/SMask`.
 */
internal object RichDocumentPdfPrimitives {

  private const val MAX_CELL_LINES = 24

  fun renderVectorTable(
    table: RichDocBlock.Table,
    baseClass: String,
    leftX: Float,
    contentW: Float,
    startY: Float,
    topStartY: Float,
    bottomLimitY: Float,
    currentOps: () -> StringBuilder,
    onNewPage: () -> Float,
  ): Float {
    val colCount = max(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0).coerceIn(1, 8)
    val colW = contentW / colCount.toFloat()
    val cellPadX = 5f
    val cellPadY = 5f
    val headerFontPt = 9.5f
    val cellFontPt = 9.2f
    val boldKey = resolveFontKey(baseClass, true, false)
    val regKey = resolveFontKey(baseClass, false, false)
    val maxPageSpan = (topStartY - bottomLimitY).coerceAtLeast(80f)
    var y = startY

    fun drawRow(cells: List<String>, isHeader: Boolean, rowIndex: Int) {
      val fontPt = if (isHeader) headerFontPt else cellFontPt
      val lineH = fontPt * 1.28f
      val maxSafeLines = ((maxPageSpan - cellPadY * 2f) / lineH).toInt().coerceIn(2, MAX_CELL_LINES)
      val wrapped =
        List(colCount) { c ->
          val raw = sanitizeText(cells.getOrNull(c).orEmpty())
          LocalPdfStreamBuilder.wrapText(raw, (colW - cellPadX * 2f).coerceAtLeast(24f), fontPt).take(maxSafeLines)
        }
      val maxLines = wrapped.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
      val rowH = maxLines * lineH + cellPadY * 2f
      val isAtTopOfPage = y >= topStartY - 2f
      if (y - rowH < bottomLimitY && !isAtTopOfPage) {
        y = onNewPage()
        if (!isHeader && table.headers.isNotEmpty()) {
          val hdrEstH = headerFontPt * 1.28f * 2f + cellPadY * 2f
          if (y - hdrEstH - rowH >= bottomLimitY) {
            drawRow(table.headers, isHeader = true, rowIndex = -1)
          }
        }
      }
      val botY = (y - rowH).coerceAtLeast(bottomLimitY)
      val drawH = (y - botY).coerceAtLeast(lineH + cellPadY)
      val ops = currentOps()
      if (isHeader) {
        val (ar, ag, ab) = rgbFloat(table.accentRgb)
        ops.append(fmt("q %.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f Q\n", ar, ag, ab, leftX, botY, contentW, drawH))
      } else if (table.stripedRows && rowIndex % 2 == 1) {
        ops.append(fmt("q 0.955 0.965 0.985 rg %.2f %.2f %.2f %.2f re f Q\n", leftX, botY, contentW, drawH))
      }
      // Bordes limpios de cada celda
      ops.append("q 0.78 0.81 0.87 RG 0.55 w ")
      for (c in 0 until colCount) {
        val cx = leftX + c * colW
        ops.append(fmt("%.2f %.2f %.2f %.2f re S ", cx, botY, colW, drawH))
      }
      ops.append("Q\n")
      val fontKey = if (isHeader) boldKey else regKey
      val (tr, tg, tb) = if (isHeader) Triple(1f, 1f, 1f) else Triple(0.10f, 0.12f, 0.16f)
      for (c in 0 until colCount) {
        val cx = leftX + c * colW + cellPadX
        wrapped[c].forEachIndexed { lineIdx, txt ->
          if (txt.isBlank()) return@forEachIndexed
          val baseY = y - cellPadY - fontPt * 0.85f - lineIdx * lineH
          if (baseY < botY + 1.5f) return@forEachIndexed
          ops.append(fmt("q BT /%s %.2f Tf %.3f %.3f %.3f rg %.2f %.2f Td ", fontKey, fontPt, tr, tg, tb, cx, baseY))
          ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(txt)).append(" Tj ET Q\n")
        }
      }
      y = botY
    }

    if (table.headers.isNotEmpty()) drawRow(table.headers, isHeader = true, rowIndex = -1)
    table.rows.take(200).forEachIndexed { idx, row -> drawRow(row, isHeader = false, rowIndex = idx) }
    return y
  }

  fun drawLines(
    ops: StringBuilder,
    lines: List<String>,
    xStart: Float,
    maxWidth: Float,
    startY: Float,
    fontKey: String,
    fontPt: Float,
    leading: Float,
    alignment: ComposerTextAlignment,
    colorRgb: Int,
    underline: Boolean,
    firstLineIndent: Float,
    onNeedNextPage: () -> Pair<StringBuilder, Float>,
    onUpdateY: (Float) -> Unit,
    bottomLimitY: Float,
  ) {
    val safeFontPt = if (fontPt.isFinite()) fontPt.coerceIn(7f, 36f) else 11.5f
    val safeLeading = if (leading.isFinite()) leading.coerceIn(safeFontPt * 1.02f, safeFontPt * 2.4f) else safeFontPt * 1.35f
    val safeIndent = if (firstLineIndent.isFinite()) firstLineIndent.coerceIn(0f, 36f) else 0f
    var activeOps = ops
    var y = if (startY.isFinite()) startY else bottomLimitY + safeLeading
    val (r, g, b) = rgbFloat(colorRgb)

    lines.forEachIndexed { idx, line ->
      if (y - safeLeading < bottomLimitY) {
        val (nextOps, nextY) = onNeedNextPage()
        activeOps = nextOps
        y = nextY
      }
      val indent =
        if (idx == 0 && alignment != ComposerTextAlignment.CENTER && alignment != ComposerTextAlignment.RIGHT) safeIndent
        else 0f
      val usableW = (maxWidth - indent).coerceAtLeast(40f)
      val baseY = y - safeFontPt * 0.85f
      val estW = LocalPdfStreamBuilder.estimateLineWidthPt(line, safeFontPt)
      val isLast = idx == lines.lastIndex
      val spaces = line.count { it == ' ' }
      val rawTw =
        if (alignment == ComposerTextAlignment.JUSTIFY && !isLast && spaces > 0 && estW < usableW) {
          ((usableW - estW) / spaces).coerceIn(0f, safeFontPt * 0.85f)
        } else {
          0f
        }
      val tw = if (rawTw.isFinite()) rawTw else 0f
      val drawX =
        when (alignment) {
          ComposerTextAlignment.LEFT, ComposerTextAlignment.JUSTIFY -> xStart + indent
          ComposerTextAlignment.CENTER -> xStart + ((maxWidth - estW) * 0.5f).coerceAtLeast(0f)
          ComposerTextAlignment.RIGHT -> xStart + (maxWidth - estW).coerceAtLeast(0f)
        }
      if (line.isNotBlank()) {
        activeOps.append(fmt("q BT /%s %.2f Tf %.3f Tw %.3f %.3f %.3f rg %.2f %.2f Td ", fontKey, safeFontPt, tw, r, g, b, drawX, baseY))
        activeOps.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(line)).append(" Tj 0 Tw ET ")
        if (underline) {
          val ulWidth = if (tw > 0f) usableW else estW
          val ulY = baseY - 1.8f
          activeOps.append(fmt("%.3f %.3f %.3f RG 0.65 w %.2f %.2f m %.2f %.2f l S ", r, g, b, drawX, ulY, drawX + ulWidth, ulY))
        }
        activeOps.append("Q\n")
      }
      y -= safeLeading
    }
    onUpdateY(y)
  }

  fun appendHeaderAndFooter(
    ops: StringBuilder,
    headerText: String,
    footerText: String,
    showPageNumbers: Boolean,
    page1Based: Int,
    totalPages: Int,
    pageW: Float,
    pageH: Float,
    leftX: Float,
    rightX: Float,
    topMargin: Float,
    bottomMargin: Float,
    fontKey: String,
    isEnglish: Boolean = false,
  ) {
    val cleanHeader = sanitizeText(headerText).take(90)
    if (cleanHeader.isNotBlank()) {
      val hy = pageH - (topMargin * 0.58f).coerceAtLeast(20f)
      ops.append(fmt("q BT /%s 8.5 Tf 0.42 0.45 0.52 rg %.2f %.2f Td ", fontKey, leftX, hy))
      ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(cleanHeader)).append(" Tj ET ")
      ops.append(fmt("0.85 0.87 0.91 RG 0.5 w %.2f %.2f m %.2f %.2f l S Q\n", leftX, hy - 4f, rightX, hy - 4f))
    }
    val cleanFooter = sanitizeText(footerText).take(80)
    val fy = (bottomMargin * 0.45f).coerceAtLeast(18f)
    if (cleanFooter.isNotBlank() || showPageNumbers) {
      ops.append(fmt("q 0.85 0.87 0.91 RG 0.5 w %.2f %.2f m %.2f %.2f l S ", leftX, fy + 10f, rightX, fy + 10f))
      if (cleanFooter.isNotBlank()) {
        ops.append(fmt("BT /%s 8.5 Tf 0.42 0.45 0.52 rg %.2f %.2f Td ", fontKey, leftX, fy))
        ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(cleanFooter)).append(" Tj ET ")
      }
      if (showPageNumbers) {
        val label = if (isEnglish) "Page $page1Based of $totalPages" else "Página $page1Based de $totalPages"
        val lw = LocalPdfStreamBuilder.estimateLineWidthPt(label, 8.5f)
        val px = if (cleanFooter.isBlank()) (pageW - lw) * 0.5f else (rightX - lw).coerceAtLeast(leftX)
        ops.append(fmt("BT /%s 8.5 Tf 0.36 0.40 0.47 rg %.2f %.2f Td ", fontKey, px, fy))
        ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(label)).append(" Tj ET ")
      }
      ops.append("Q\n")
    }
  }

  fun registerBaseFonts(w: LocalPdfStreamBuilder): String {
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
    return "/FReg $fReg 0 R /FBold $fBold 0 R /FItal $fItal 0 R /FBI $fBI 0 R " +
      "/FSerif $fSerif 0 R /FSerifB $fSerifB 0 R /FSerifI $fSerifI 0 R /FSerifBI $fSerifBI 0 R " +
      "/FMono $fMono 0 R /FMonoB $fMonoB 0 R"
  }

  fun resolveFontKey(familyClass: String, bold: Boolean, italic: Boolean): String =
    when (familyClass) {
      "serif" -> when {
        bold && italic -> "FSerifBI"
        bold -> "FSerifB"
        italic -> "FSerifI"
        else -> "FSerif"
      }
      "mono" -> if (bold) "FMonoB" else "FMono"
      else -> when {
        bold && italic -> "FBI"
        bold -> "FBold"
        italic -> "FItal"
        else -> "FReg"
      }
    }

  fun writeEncodedImageObject(w: LocalPdfStreamBuilder, img: LocalPdfVectorWriter.EncodedImage): Int {
    if (img.isJpeg) {
      val colorSpace = LocalPdfStreamBuilder.detectJpegColorSpace(img.bytes)
      val dict =
        "<< /Type /XObject /Subtype /Image /Width ${img.widthPx} /Height ${img.heightPx} " +
          "/ColorSpace /$colorSpace /BitsPerComponent 8 /Filter /DCTDecode /Length ${img.bytes.size} >>"
      return w.addCustomStreamObject(dict, img.bytes)
    }
    val smaskPart =
      img.alphaMask?.let { mask ->
        val compressedMask = LocalPdfStreamBuilder.deflateBytes(mask)?.takeIf { it.size + 24 < mask.size }
        val (maskFilter, maskPayload) = if (compressedMask != null) "/Filter /FlateDecode " to compressedMask else "" to mask
        val maskDict =
          "<< /Type /XObject /Subtype /Image /Width ${img.widthPx} /Height ${img.heightPx} " +
            "/ColorSpace /DeviceGray /BitsPerComponent 8 $maskFilter/Length ${maskPayload.size} >>"
        val smaskId = w.addCustomStreamObject(maskDict, maskPayload)
        "/SMask $smaskId 0 R "
      }.orEmpty()
    val compressedRgb = LocalPdfStreamBuilder.deflateBytes(img.bytes)?.takeIf { it.size + 24 < img.bytes.size }
    val (rgbFilter, rgbPayload) = if (compressedRgb != null) "/Filter /FlateDecode " to compressedRgb else "" to img.bytes
    val dict =
      "<< /Type /XObject /Subtype /Image /Width ${img.widthPx} /Height ${img.heightPx} " +
        "/ColorSpace /DeviceRGB /BitsPerComponent 8 $smaskPart$rgbFilter/Length ${rgbPayload.size} >>"
    return w.addCustomStreamObject(dict, rgbPayload)
  }

  fun sanitizeText(raw: String): String =
    raw
      .replace("\r\n", "\n")
      .replace('\r', '\n')
      .replace("\t", "    ")
      .replace("\u200B", "")
      .replace("\uFEFF", "")
      .filter { it == '\n' || !it.isISOControl() }

  fun rgbFloat(rgb: Int): Triple<Float, Float, Float> =
    Triple(((rgb shr 16) and 0xFF) / 255f, ((rgb shr 8) and 0xFF) / 255f, (rgb and 0xFF) / 255f)

  fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)
}
