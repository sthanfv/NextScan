package com.nextscan.app.data.pdf

import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Resultado verificado de compilar un documento redactado en PDF vectorial multipágina. */
data class CompiledRichDocument(
  val pdfBytes: ByteArray,
  val pageCount: Int,
) {
  override fun equals(other: Any?): Boolean =
    this === other || (other is CompiledRichDocument && pageCount == other.pageCount && pdfBytes.contentEquals(other.pdfBytes))

  override fun hashCode(): Int = 31 * pdfBytes.contentHashCode() + pageCount
}

/**
 * Motor puro de paginación y composición vectorial PDF 1.4 para el **Redactor Profesional de Documentos**:
 * fluye automáticamente párrafos, títulos, listas, tablas con cabeceras repetidas, recuadros
 * destacados y firmas a través de `1..N` páginas sin rasterizar.
 */
object RichDocumentPdfCompiler {

  internal const val MAX_COMPILED_PAGES = 120

  private class PageAccumulator(
    val ops: StringBuilder = StringBuilder(),
    val xObjects: LinkedHashMap<String, Int> = LinkedHashMap(),
  )

  private class CompilerSession(
    val writer: LocalPdfStreamBuilder,
    val baseClass: String,
    val leftX: Float,
    val rightX: Float,
    val contentW: Float,
    val topStartY: Float,
    val bottomLimitY: Float,
    val isEnglish: Boolean,
  ) {
    val pages = mutableListOf(PageAccumulator())
    var curPage: PageAccumulator = pages.first()
    var curY: Float = topStartY
    var sigImgCounter: Int = 1

    fun startNewPage() {
      require(pages.size < MAX_COMPILED_PAGES) {
        "El documento supera el límite seguro de $MAX_COMPILED_PAGES páginas."
      }
      curPage = PageAccumulator()
      pages.add(curPage)
      curY = topStartY
    }

    fun ensureSpace(neededPt: Float) {
      val safeNeed = if (neededPt.isFinite()) neededPt.coerceAtLeast(0f) else 24f
      if (curY - safeNeed < bottomLimitY && curY < topStartY - 8f) startNewPage()
    }
  }

  /** Compila el borrador estructurado en un archivo PDF 1.4 vectorial válido y universal (ISO 32000-1). */
  fun compile(
    draft: RichDocumentDraft,
    compressStreams: Boolean = false,
    isEnglish: Boolean = false,
  ): Result<CompiledRichDocument> =
    runCatching {
      require(draft.blocks.isNotEmpty() && hasVisibleContent(draft.blocks)) {
        if (isEnglish) "Add at least one text, table, or signature block before creating the PDF."
        else "Agrega al menos un bloque con texto, tabla o firma antes de crear el PDF."
      }
      val pageW = if (draft.pageWidthPt.isFinite()) draft.pageWidthPt.coerceIn(280f, 1684f) else 612f
      val pageH = if (draft.pageHeightPt.isFinite()) draft.pageHeightPt.coerceIn(280f, 2384f) else 792f
      val m = draft.marginPreset
      val leftX = m.leftPt.coerceIn(28f, pageW * 0.25f)
      val rightX = (pageW - m.rightPt).coerceIn(pageW * 0.72f, pageW - 28f)
      val contentW = (rightX - leftX).coerceAtLeast(140f)
      val topStartY = pageH - m.topPt - if (draft.headerText.isNotBlank()) 18f else 0f
      val bottomLimitY = m.bottomPt + if (draft.footerText.isNotBlank() || draft.showPageNumbers) 18f else 0f

      val w = LocalPdfStreamBuilder()
      val catalogId = w.reserveId()
      val pagesId = w.reserveId()
      val fontDict = RichDocumentPdfPrimitives.registerBaseFonts(w)
      val gsFill = w.addObject("<< /Type /ExtGState /ca 0.12 /CA 0.12 >>")
      val gsDict = "/GSCallout $gsFill 0 R"

      val session = CompilerSession(w, draft.fontFamily.familyClass, leftX, rightX, contentW, topStartY, bottomLimitY, isEnglish)
      for (block in draft.blocks) {
        emitBlock(session, block)
      }

      val totalPages = session.pages.size
      val pageIds = ArrayList<Int>(totalPages)
      val regKey = RichDocumentPdfPrimitives.resolveFontKey(session.baseClass, bold = false, italic = false)
      session.pages.forEachIndexed { idx, acc ->
        RichDocumentPdfPrimitives.appendHeaderAndFooter(
          ops = acc.ops, headerText = draft.headerText, footerText = draft.footerText,
          showPageNumbers = draft.showPageNumbers, page1Based = idx + 1, totalPages = totalPages,
          pageW = pageW, pageH = pageH, leftX = leftX, rightX = rightX,
          topMargin = m.topPt, bottomMargin = m.bottomPt, fontKey = regKey, isEnglish = isEnglish,
        )
        val rawOps = acc.ops.toString().toByteArray(Charsets.ISO_8859_1)
        val contentId = if (compressStreams) w.addCompressedStreamObject(rawOps) else w.addStreamObject(rawOps)
        val xObjPart =
          if (acc.xObjects.isEmpty()) ""
          else "/XObject << ${acc.xObjects.entries.joinToString(" ") { "/${it.key} ${it.value} 0 R" }} >> "
        val wStr = RichDocumentPdfPrimitives.fmt("%.2f", pageW)
        val hStr = RichDocumentPdfPrimitives.fmt("%.2f", pageH)
        val pageDict =
          "<< /Type /Page /Parent $pagesId 0 R /MediaBox [0 0 $wStr $hStr] /CropBox [0 0 $wStr $hStr] " +
            "/Resources << /Font << $fontDict >> /ExtGState << $gsDict >> $xObjPart>> /Contents $contentId 0 R >>"
        pageIds.add(w.addObject(pageDict))
      }

      val safeDocTitle = RichDocumentPdfPrimitives.sanitizeText(draft.title.trim().ifBlank { "NextScan Document" }).take(120)
      val utcFmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
      val pdfDate = "D:${utcFmt.format(Date())}Z"
      val infoId =
        w.addObject(
          "<< /Title ${LocalPdfStreamBuilder.pdfWinAnsiLiteral(safeDocTitle)} " +
            "/Creator (NextScan) /Producer (NextScan Offline PDF Engine) /CreationDate ($pdfDate) >>",
        )
      w.putReservedObject(catalogId, "<< /Type /Catalog /Pages $pagesId 0 R >>")
      w.putReservedObject(pagesId, "<< /Type /Pages /Kids [ ${pageIds.joinToString(" ") { "$it 0 R" }} ] /Count ${pageIds.size} >>")
      val finalBytes = w.finish(catalogId, infoId)
      DocumentSecurityValidator.validatePdfBytes(finalBytes).getOrThrow()
      CompiledRichDocument(pdfBytes = finalBytes, pageCount = totalPages)
    }

  private fun emitBlock(s: CompilerSession, block: RichDocBlock) {
    when (block) {
      is RichDocBlock.PageBreak -> if (s.curY < s.topStartY - 4f) s.startNewPage()
      is RichDocBlock.Divider -> {
        s.ensureSpace(16f)
        s.curY -= 6f
        s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q 0.78 0.81 0.86 RG 0.8 w %.2f %.2f m %.2f %.2f l S Q\n", s.leftX, s.curY, s.rightX, s.curY))
        s.curY -= 10f
      }
      is RichDocBlock.Heading -> emitHeading(s, block)
      is RichDocBlock.Paragraph -> emitParagraph(s, block)
      is RichDocBlock.BulletList -> emitBulletList(s, block)
      is RichDocBlock.Callout -> emitCallout(s, block)
      is RichDocBlock.Table -> {
        s.curY = RichDocumentPdfPrimitives.renderVectorTable(
          table = block, baseClass = s.baseClass, leftX = s.leftX, contentW = s.contentW,
          startY = s.curY, topStartY = s.topStartY, bottomLimitY = s.bottomLimitY,
          currentOps = { s.curPage.ops },
          onNewPage = {
            s.startNewPage()
            s.curY
          },
        ) - 8f
      }
      is RichDocBlock.SignatureBlock -> emitSignature(s, block)
    }
  }

  private fun hasVisibleContent(blocks: List<RichDocBlock>): Boolean =
    blocks.any { b ->
      when (b) {
        is RichDocBlock.Heading -> b.text.isNotBlank()
        is RichDocBlock.Paragraph -> b.text.isNotBlank()
        is RichDocBlock.BulletList -> b.items.any { it.isNotBlank() }
        is RichDocBlock.Table -> b.headers.any { it.isNotBlank() } || b.rows.any { r -> r.any { it.isNotBlank() } }
        is RichDocBlock.Callout -> b.title.isNotBlank() || b.body.isNotBlank()
        is RichDocBlock.SignatureBlock -> b.signerName.isNotBlank() || b.signerRole.isNotBlank() || b.signaturePng != null
        is RichDocBlock.Divider -> true
        is RichDocBlock.PageBreak -> false
      }
    }

  private fun emitHeading(s: CompilerSession, block: RichDocBlock.Heading) {
    val fontPt =
      when (block.level) {
        1 -> 17f
        2 -> 13.5f
        else -> 12f
      }
    val leading = fontPt * 1.30f
    val lines = LocalPdfStreamBuilder.wrapText(RichDocumentPdfPrimitives.sanitizeText(block.text), s.contentW, fontPt)
    if (lines.isEmpty()) return
    // Protección anti-huérfanos: reserva espacio para el título + al menos 2 líneas posteriores
    s.ensureSpace(lines.size * leading + 36f)
    if (s.curY < s.topStartY - 2f) s.curY -= if (block.level == 1) 8f else 5f
    RichDocumentPdfPrimitives.drawLines(
      ops = s.curPage.ops, lines = lines, xStart = s.leftX, maxWidth = s.contentW, startY = s.curY,
      fontKey = RichDocumentPdfPrimitives.resolveFontKey(s.baseClass, bold = true, italic = false),
      fontPt = fontPt, leading = leading, alignment = block.alignment, colorRgb = block.colorRgb,
      underline = false, firstLineIndent = 0f,
      onNeedNextPage = {
        s.startNewPage()
        s.curPage.ops to s.curY
      },
      onUpdateY = { s.curY = it }, bottomLimitY = s.bottomLimitY,
    )
    s.curY -= if (block.level == 1) 8f else 5f
  }

  private fun emitParagraph(s: CompilerSession, block: RichDocBlock.Paragraph) {
    val clean = RichDocumentPdfPrimitives.sanitizeText(block.text)
    if (clean.isBlank()) {
      s.curY -= 8f
      return
    }
    val fontPt = if (block.fontSizePt.isFinite()) block.fontSizePt.coerceIn(8f, 28f) else 11.5f
    val mult = if (block.lineSpacingMult.isFinite()) block.lineSpacingMult.coerceIn(1.05f, 2.2f) else 1.35f
    val leading = fontPt * mult
    val fontKey = RichDocumentPdfPrimitives.resolveFontKey(s.baseClass, block.isBold, block.isItalic)
    val indent = if (block.firstLineIndentPt.isFinite()) block.firstLineIndentPt.coerceIn(0f, 36f) else 0f
    clean.split("\n").forEach { para ->
      if (para.isBlank()) {
        s.curY -= leading * 0.6f
      } else {
        val lines = LocalPdfStreamBuilder.wrapText(para, (s.contentW - indent * 0.4f).coerceAtLeast(80f), fontPt)
        RichDocumentPdfPrimitives.drawLines(
          ops = s.curPage.ops, lines = lines, xStart = s.leftX, maxWidth = s.contentW, startY = s.curY,
          fontKey = fontKey, fontPt = fontPt, leading = leading, alignment = block.alignment,
          colorRgb = block.colorRgb, underline = block.isUnderline, firstLineIndent = indent,
          onNeedNextPage = {
            s.startNewPage()
            s.curPage.ops to s.curY
          },
          onUpdateY = { s.curY = it }, bottomLimitY = s.bottomLimitY,
        )
      }
    }
    s.curY -= 6f
  }

  private fun emitBulletList(s: CompilerSession, block: RichDocBlock.BulletList) {
    val fontPt = if (block.fontSizePt.isFinite()) block.fontSizePt.coerceIn(8.5f, 22f) else 11.5f
    val leading = fontPt * 1.35f
    val fontKey = RichDocumentPdfPrimitives.resolveFontKey(s.baseClass, bold = false, italic = false)
    val markerW = if (block.ordered) 22f else 14f
    block.items.filter { it.isNotBlank() }.forEachIndexed { idx, rawItem ->
      val itemLines = LocalPdfStreamBuilder.wrapText(RichDocumentPdfPrimitives.sanitizeText(rawItem), (s.contentW - markerW).coerceAtLeast(80f), fontPt)
      if (itemLines.isEmpty()) return@forEachIndexed
      s.ensureSpace(leading + 4f)
      val marker = if (block.ordered) "${idx + 1}." else "-"
      val markerY = s.curY - fontPt * 0.85f
      s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q BT /%s %.2f Tf 0.15 0.18 0.25 rg %.2f %.2f Td ", fontKey, fontPt, s.leftX + 2f, markerY))
      s.curPage.ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(marker)).append(" Tj ET Q\n")
      RichDocumentPdfPrimitives.drawLines(
        ops = s.curPage.ops, lines = itemLines, xStart = s.leftX + markerW, maxWidth = (s.contentW - markerW).coerceAtLeast(80f),
        startY = s.curY, fontKey = fontKey, fontPt = fontPt, leading = leading, alignment = block.alignment,
        colorRgb = 0x111114, underline = false, firstLineIndent = 0f,
        onNeedNextPage = {
          s.startNewPage()
          s.curPage.ops to s.curY
        },
        onUpdateY = { s.curY = it }, bottomLimitY = s.bottomLimitY,
      )
      s.curY -= 3f
    }
    s.curY -= 4f
  }

  private fun emitCallout(s: CompilerSession, block: RichDocBlock.Callout) {
    val titleLines = LocalPdfStreamBuilder.wrapText(RichDocumentPdfPrimitives.sanitizeText(block.title), s.contentW - 22f, 11.5f).take(6)
    val allBodyLines = LocalPdfStreamBuilder.wrapText(RichDocumentPdfPrimitives.sanitizeText(block.body), s.contentW - 22f, 10.5f)
    val (ar, ag, ab) = RichDocumentPdfPrimitives.rgbFloat(block.accentRgb)
    val maxPageH = (s.topStartY - s.bottomLimitY - 12f).coerceAtLeast(80f)
    var bodyOffset = 0
    var showTitle = titleLines.isNotEmpty()
    while (showTitle || bodyOffset < allBodyLines.size) {
      val availNow = (s.curY - s.bottomLimitY).coerceAtLeast(0f)
      if (availNow < 54f && s.curY < s.topStartY - 8f) s.startNewPage()
      val span = (s.curY - s.bottomLimitY).coerceIn(54f, maxPageH)
      val titleChunk = if (showTitle) titleLines else emptyList()
      val titleH = titleChunk.size * 15f
      val maxBodyHere = ((span - titleH - 18f) / 14f).toInt().coerceAtLeast(1)
      val bodyChunk = allBodyLines.subList(bodyOffset, (bodyOffset + maxBodyHere).coerceAtMost(allBodyLines.size))
      val boxH = (titleH + bodyChunk.size * 14f + 16f).coerceIn(36f, span)
      val botY = (s.curY - boxH).coerceAtLeast(s.bottomLimitY)
      val bgOp =
        RichDocumentPdfPrimitives.fmt(
          "q /GSCallout gs %.3f %.3f %.3f rg %.2f %.2f %.2f %.2f re f Q\n",
          ar, ag, ab, s.leftX, botY, s.contentW, boxH,
        )
      s.curPage.ops.append(bgOp)
      s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q %.3f %.3f %.3f rg %.2f %.2f 3.50 %.2f re f Q\n", ar, ag, ab, s.leftX, botY, boxH))
      var innerY = s.curY - 8f
      val safeBotY = (botY - 2f).coerceAtLeast(s.bottomLimitY)
      if (titleChunk.isNotEmpty()) {
        RichDocumentPdfPrimitives.drawLines(
          ops = s.curPage.ops, lines = titleChunk, xStart = s.leftX + 12f, maxWidth = s.contentW - 22f, startY = innerY,
          fontKey = RichDocumentPdfPrimitives.resolveFontKey(s.baseClass, true, false), fontPt = 11.5f, leading = 15f,
          alignment = ComposerTextAlignment.LEFT, colorRgb = block.accentRgb, underline = false, firstLineIndent = 0f,
          onNeedNextPage = {
            s.startNewPage()
            s.curPage.ops to s.curY
          },
          onUpdateY = { innerY = it }, bottomLimitY = safeBotY,
        )
      }
      if (bodyChunk.isNotEmpty()) {
        RichDocumentPdfPrimitives.drawLines(
          ops = s.curPage.ops, lines = bodyChunk, xStart = s.leftX + 12f, maxWidth = s.contentW - 22f, startY = innerY,
          fontKey = RichDocumentPdfPrimitives.resolveFontKey(s.baseClass, false, false), fontPt = 10.5f, leading = 14f,
          alignment = ComposerTextAlignment.JUSTIFY, colorRgb = 0x1E293B, underline = false, firstLineIndent = 0f,
          onNeedNextPage = {
            s.startNewPage()
            s.curPage.ops to s.curY
          },
          onUpdateY = { innerY = it }, bottomLimitY = safeBotY,
        )
      }
      s.curY = (botY - 8f).coerceAtLeast(s.bottomLimitY)
      showTitle = false
      bodyOffset += bodyChunk.size
      if (bodyOffset < allBodyLines.size) s.startNewPage()
    }
  }

  private fun emitSignature(s: CompilerSession, block: RichDocBlock.SignatureBlock) {
    val sigH = if (block.signaturePng != null) 88f else 56f
    s.ensureSpace(sigH + 10f)
    val blockW = (s.contentW * 0.46f).coerceIn(150f, 240f)
    val sigX =
      when (block.alignment) {
        ComposerTextAlignment.CENTER -> s.leftX + (s.contentW - blockW) * 0.5f
        ComposerTextAlignment.RIGHT -> s.rightX - blockW
        else -> s.leftX
      }
    var yCursor = s.curY - 4f
    if (block.signaturePng != null) {
      LocalPdfVectorWriter.encodeOverlayImage(block.signaturePng, maxSidePx = 1200, preferAlpha = true)?.let { enc ->
        val imgName = "ImSig${s.sigImgCounter++}"
        s.curPage.xObjects[imgName] = RichDocumentPdfPrimitives.writeEncodedImageObject(s.writer, enc)
        val imgH = 34f
        val imgW = (imgH * (enc.widthPx.toFloat() / enc.heightPx.coerceAtLeast(1))).coerceAtMost(blockW - 8f)
        s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q\n", imgW, imgH, sigX + 4f, yCursor - imgH, imgName))
        yCursor -= imgH + 4f
      }
    } else {
      yCursor -= 22f
    }
    s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q 0.25 0.28 0.34 RG 0.8 w %.2f %.2f m %.2f %.2f l S Q\n", sigX, yCursor, sigX + blockW, yCursor))
    yCursor -= 13f
    val boldKey = RichDocumentPdfPrimitives.resolveFontKey(s.baseClass, true, false)
    val regKey = RichDocumentPdfPrimitives.resolveFontKey(s.baseClass, false, false)
    if (block.signerName.isNotBlank()) {
      s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q BT /%s 10.5 Tf 0.08 0.09 0.12 rg %.2f %.2f Td ", boldKey, sigX, yCursor))
      s.curPage.ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(RichDocumentPdfPrimitives.sanitizeText(block.signerName))).append(" Tj ET Q\n")
      yCursor -= 13f
    }
    if (block.signerRole.isNotBlank()) {
      s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q BT /%s 9.5 Tf 0.30 0.34 0.40 rg %.2f %.2f Td ", regKey, sigX, yCursor))
      s.curPage.ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(RichDocumentPdfPrimitives.sanitizeText(block.signerRole))).append(" Tj ET Q\n")
      yCursor -= 12f
    }
    if (block.includeDate) {
      val fmtPattern = if (s.isEnglish) "yyyy-MM-dd" else "dd/MM/yyyy"
      val today = SimpleDateFormat(fmtPattern, Locale.US).format(Date())
      val dateLabel = if (s.isEnglish) "Date: $today" else "Fecha: $today"
      s.curPage.ops.append(RichDocumentPdfPrimitives.fmt("q BT /%s 8.5 Tf 0.40 0.44 0.50 rg %.2f %.2f Td ", regKey, sigX, yCursor))
      s.curPage.ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(dateLabel)).append(" Tj ET Q\n")
      yCursor -= 10f
    }
    s.curY = yCursor - 8f
  }
}
