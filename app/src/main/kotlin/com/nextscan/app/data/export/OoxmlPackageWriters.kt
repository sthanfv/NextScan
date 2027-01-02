package com.nextscan.app.data.export

import com.nextscan.app.domain.model.DetectedPdfTextLine
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/** Párrafo estructurado listo para serializarse en WordprocessingML (`word/document.xml`). */
internal data class DocxParagraphSpec(
  val text: String,
  val fontName: String,
  val halfPoints: Int,
  val isBold: Boolean,
  val isItalic: Boolean,
  val hexColor: String,
  val alignCenter: Boolean,
)

/** Diapositiva renderizada lista para empaquetarse en PresentationML (`ppt/slides/slideN.xml`). */
internal data class PptxSlideAsset(
  val jpegBytes: ByteArray,
  val widthPx: Int,
  val heightPx: Int,
  val titleHint: String,
  val speakerNotes: String = "",
)

/**
 * Escritores nativos ISO/IEC 29500 (Open Packaging Conventions) en Kotlin puro sin librerías pesadas:
 * genera paquetes `.docx` (Word / Google Docs / LibreOffice) y `.pptx` (PowerPoint / Google Slides / Impress)
 * 100 % válidos, con jerarquía completa de relaciones, estilos, maestro y tema.
 */
internal object OoxmlPackageWriters {

  private const val SLIDE_W_EMU = 12_192_000L // 16:9 panorámico estándar (13.333 in)
  private const val SLIDE_H_EMU = 6_858_000L  // 7.5 in
  private val SAFE_HEX_COLOR_REGEX = Regex("^[0-9A-Fa-f]{6}$")

  /** Construye un `.docx` editable (compatibilidad) delegando a [writeRichDocxPackage]. */
  fun writeDocxPackage(outStream: OutputStream, pagesParagraphs: List<List<DocxParagraphSpec>>) {
    val pages = pagesParagraphs.map { list -> DocxPageContent(list.map { DocxBlock.Paragraph(it) }) }
    writeRichDocxPackage(outStream, pages)
  }

  /** Construye un `.docx` enriquecido con párrafos, tablas reales `<w:tbl>` e imágenes de respaldo. */
  fun writeRichDocxPackage(outStream: OutputStream, pages: List<DocxPageContent>) {
    ZipOutputStream(outStream).use { zos ->
      val hasImages = pages.any { it.fallbackImage != null }
      val jpegType = if (hasImages) """  <Default Extension="jpg" ContentType="image/jpeg"/>""" + "\n" else ""
      putXml(
        zos,
        "[Content_Types].xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
$jpegType  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>""",
      )
      putXml(
        zos,
        "_rels/.rels",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""",
      )
      val relNs = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
      val docRels = StringBuilder("""  <Relationship Id="rId1" Type="$relNs/styles" Target="styles.xml"/>""" + "\n")
      val imgRelByPage = HashMap<Int, String>()
      var nextRel = 2
      pages.forEachIndexed { idx, page ->
        page.fallbackImage?.let { img ->
          val rId = "rId${nextRel++}"
          val mediaName = "page${idx + 1}.jpg"
          imgRelByPage[idx] = rId
          docRels.append("""  <Relationship Id="$rId" Type="$relNs/image" Target="media/$mediaName"/>""" + "\n")
          zos.putNextEntry(ZipEntry("word/media/$mediaName"))
          zos.write(img.jpegBytes)
          zos.closeEntry()
        }
      }
      putXml(
        zos,
        "word/_rels/document.xml.rels",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
$docRels</Relationships>""",
      )
      putXml(
        zos,
        "word/styles.xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault><w:rPr><w:lang w:val="es-ES"/></w:rPr></w:rPrDefault>
    <w:pPrDefault><w:pPr><w:spacing w:after="120" w:line="276" w:lineRule="auto"/></w:pPr></w:pPrDefault>
  </w:docDefaults>
</w:styles>""",
      )

      val body = StringBuilder(8_192)
      body.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
      body.append(
        """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
          """xmlns:r="$relNs"><w:body>""",
      )
      pages.forEachIndexed { pageIdx, page ->
        if (pageIdx > 0) body.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        if (page.blocks.isEmpty() && page.fallbackImage == null) {
          body.append("""<w:p><w:r><w:t> </w:t></w:r></w:p>""")
        } else {
          for (block in page.blocks) {
            when (block) {
              is DocxBlock.Paragraph -> appendParagraphXml(body, block.spec)
              is DocxBlock.Table -> DocxTableAndImageWriter.appendWordTableXml(body, block.rows, ::escapeXml)
            }
          }
          val img = page.fallbackImage
          val relId = imgRelByPage[pageIdx]
          if (img != null && relId != null) {
            DocxTableAndImageWriter.appendWordImageDrawingXml(body, relId, pageIdx + 1, img)
          }
        }
      }
      body.append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/>""")
      body.append("""<w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr></w:body></w:document>""")
      putXml(zos, "word/document.xml", body.toString())
    }
  }

  private fun appendParagraphXml(body: StringBuilder, p: DocxParagraphSpec) {
    body.append("<w:p><w:pPr>")
    if (p.alignCenter) body.append("""<w:jc w:val="center"/>""")
    body.append("""<w:spacing w:after="110" w:line="276" w:lineRule="auto"/></w:pPr><w:r><w:rPr>""")
    val safeFont = escapeXml(mapToStandardWordFont(p.fontName))
    body.append("""<w:rFonts w:ascii="$safeFont" w:hAnsi="$safeFont" w:cs="$safeFont"/>""")
    if (p.isBold) body.append("<w:b/>")
    if (p.isItalic) body.append("<w:i/>")
    val safeColor = p.hexColor.trim().takeIf { SAFE_HEX_COLOR_REGEX.matches(it) } ?: "111114"
    val safeHalfPoints = p.halfPoints.coerceIn(10, 144)
    body.append("""<w:color w:val="$safeColor"/><w:sz w:val="$safeHalfPoints"/><w:szCs w:val="$safeHalfPoints"/>""")
    body.append("""</w:rPr><w:t xml:space="preserve">${escapeXml(p.text)}</w:t></w:r></w:p>""")
  }

  /** Agrupa líneas detectadas en párrafos naturales respetando títulos centrados y saltos verticales. */
  fun groupLinesIntoDocxParagraphs(lines: List<DetectedPdfTextLine>): List<DocxParagraphSpec> {
    if (lines.isEmpty()) return emptyList()
    val result = ArrayList<DocxParagraphSpec>()
    var accText = StringBuilder(lines[0].text)
    var anchor = lines[0]
    var prevBottom = lines[0].yNorm + lines[0].heightNorm
    var prevLine = lines[0]

    fun flush() {
      val clean = accText.toString().trim()
      if (clean.isNotEmpty()) {
        val center = anchor.xNorm > 0.18f && (anchor.xNorm + anchor.widthNorm) < 0.84f && clean.length < 90
        val rgbHex = String.format(Locale.US, "%06X", anchor.colorRgb and 0xFFFFFF)
        result +=
          DocxParagraphSpec(
            text = clean,
            fontName = anchor.fontFamily,
            halfPoints = (anchor.fontSizePt * 2f).roundToInt().coerceIn(14, 96),
            isBold = anchor.isBold,
            isItalic = anchor.isItalic,
            hexColor = rgbHex,
            alignCenter = center,
          )
      }
    }

    for (i in 1 until lines.size) {
      val curr = lines[i]
      val verticalGap = curr.yNorm - prevBottom
      val sameStyle =
        abs(curr.fontSizePt - anchor.fontSizePt) <= 1.1f &&
          curr.isBold == anchor.isBold &&
          abs(curr.xNorm - anchor.xNorm) <= 0.07f
      val prevLooksComplete = prevLine.text.endsWith(".") || prevLine.text.endsWith(":") || prevLine.widthNorm < 0.48f
      if (sameStyle && !prevLooksComplete && verticalGap in -0.006f..(prevLine.heightNorm * 0.85f)) {
        if (accText.endsWith("-") && accText.length > 2) {
          accText.setLength(accText.length - 1)
          accText.append(curr.text)
        } else {
          accText.append(' ').append(curr.text)
        }
      } else {
        flush()
        accText = StringBuilder(curr.text)
        anchor = curr
      }
      prevBottom = curr.yNorm + curr.heightNorm
      prevLine = curr
    }
    flush()
    return result
  }

  /** Escribe una presentación `.pptx` panorámica 16:9 con maestro, diseño, tema e imágenes HD centradas. */
  fun writePptxPackage(outStream: OutputStream, slides: List<PptxSlideAsset>) {
    require(slides.isNotEmpty()) { "La presentación requiere al menos una diapositiva." }
    ZipOutputStream(outStream).use { zos ->
      val overrides = StringBuilder()
      val pptMime = "application/vnd.openxmlformats-officedocument.presentationml"
      slides.forEachIndexed { idx, slide ->
        val n = idx + 1
        overrides.append("""  <Override PartName="/ppt/slides/slide$n.xml" ContentType="$pptMime.slide+xml"/>""" + "\n")
        if (slide.speakerNotes.isNotBlank()) {
          overrides.append("""  <Override PartName="/ppt/notesSlides/notesSlide$n.xml" ContentType="$pptMime.notesSlide+xml"/>""" + "\n")
        }
      }
      putXml(
        zos,
        "[Content_Types].xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  <Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>
  <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
  <Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>
$overrides</Types>""",
      )
      putXml(
        zos,
        "_rels/.rels",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>""",
      )

      val presRels = StringBuilder()
      val sldIds = StringBuilder()
      slides.indices.forEach { idx ->
        val n = idx + 1
        val rId = "rId${n + 2}"
        presRels.append(
          """  <Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$n.xml"/>""" + "\n",
        )
        sldIds.append("""    <p:sldId id="${256 + idx}" r:id="$rId"/>""" + "\n")
      }
      putXml(
        zos,
        "ppt/_rels/presentation.xml.rels",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>
$presRels</Relationships>""",
      )
      putXml(
        zos,
        "ppt/presentation.xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>
  <p:sldIdLst>
$sldIds  </p:sldIdLst>
  <p:sldSz cx="$SLIDE_W_EMU" cy="$SLIDE_H_EMU"/>
  <p:notesSz cx="$SLIDE_H_EMU" cy="$SLIDE_W_EMU"/>
</p:presentation>""",
      )
      PptxThemeTemplateWriter.writeMasterLayoutAndTheme(zos)

      slides.forEachIndexed { idx, slide ->
        val n = idx + 1
        zos.putNextEntry(ZipEntry("ppt/media/slide$n.jpg"))
        zos.write(slide.jpegBytes)
        zos.closeEntry()

        val hasNotes = slide.speakerNotes.isNotBlank()
        val notesRelType = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide"
        val notesRel =
          if (hasNotes) """  <Relationship Id="rId3" Type="$notesRelType" Target="../notesSlides/notesSlide$n.xml"/>""" + "\n"
          else ""
        putXml(
          zos,
          "ppt/slides/_rels/slide$n.xml.rels",
          """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/slide$n.jpg"/>
$notesRel</Relationships>""",
        )
        if (hasNotes) {
          DocxTableAndImageWriter.writePptxNotesSlide(zos, n, slide.speakerNotes, ::escapeXml)
        }

        val imgW = slide.widthPx.coerceAtLeast(1).toDouble()
        val imgH = slide.heightPx.coerceAtLeast(1).toDouble()
        val scale = minOf(SLIDE_W_EMU.toDouble() / imgW, SLIDE_H_EMU.toDouble() / imgH)
        val cx = (imgW * scale).toLong().coerceIn(100_000L, SLIDE_W_EMU)
        val cy = (imgH * scale).toLong().coerceIn(100_000L, SLIDE_H_EMU)
        val offX = ((SLIDE_W_EMU - cx) / 2L).coerceAtLeast(0L)
        val offY = ((SLIDE_H_EMU - cy) / 2L).coerceAtLeast(0L)

        putXml(
          zos,
          "ppt/slides/slide$n.xml",
          """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="0F172A"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
      <p:pic>
        <p:nvPicPr><p:cNvPr id="2" name="${escapeXml(slide.titleHint)}"/><p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>
        <p:blipFill><a:blip r:embed="rId2"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>
        <p:spPr><a:xfrm><a:off x="$offX" y="$offY"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
      </p:pic>
    </p:spTree>
  </p:cSld>
  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
</p:sld>""",
        )
      }
    }
  }

  private fun mapToStandardWordFont(detected: String): String {
    val low = detected.lowercase(Locale.ROOT)
    return when {
      low.contains("tinos") || low.contains("times") -> "Times New Roman"
      low.contains("carlito") || low.contains("calibri") -> "Calibri"
      low.contains("cousine") || low.contains("courier") -> "Courier New"
      low.contains("arimo") || low.contains("arial") || low.contains("helvetica") -> "Arial"
      else -> detected.ifBlank { "Calibri" }
    }
  }

  private fun putXml(zos: ZipOutputStream, entryPath: String, xml: String) {
    zos.putNextEntry(ZipEntry(entryPath))
    zos.write(xml.toByteArray(Charsets.UTF_8))
    zos.closeEntry()
  }

  private fun escapeXml(raw: String): String =
    buildString(raw.length) {
      var i = 0
      while (i < raw.length) {
        val cp = raw.codePointAt(i)
        val step = Character.charCount(cp)
        when (cp) {
          '&'.code -> append("&amp;")
          '<'.code -> append("&lt;")
          '>'.code -> append("&gt;")
          '"'.code -> append("&quot;")
          '\''.code -> append("&apos;")
          else -> {
            val isXml10Valid =
              cp == 0x09 || cp == 0x0A || cp == 0x0D ||
                (cp in 0x20..0x7E) || (cp in 0x80..0xD7FF) ||
                (cp in 0xE000..0xFFFD) || (cp in 0x10000..0x10FFFF)
            if (isXml10Valid) appendCodePoint(cp)
          }
        }
        i += step
      }
    }
}
