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
)

/**
 * Escritores nativos ISO/IEC 29500 (Open Packaging Conventions) en Kotlin puro sin librerías pesadas:
 * genera paquetes `.docx` (Word / Google Docs / LibreOffice) y `.pptx` (PowerPoint / Google Slides / Canva)
 * 100 % válidos, con jerarquía completa de relaciones, estilos, maestro y tema.
 */
internal object OoxmlPackageWriters {

  private const val SLIDE_W_EMU = 12_192_000L // 16:9 panorámico estándar (13.333 in)
  private const val SLIDE_H_EMU = 6_858_000L  // 7.5 in

  /** Construye un documento `.docx` editable agrupando renglones en párrafos reales por página. */
  fun writeDocxPackage(
    outStream: OutputStream,
    pagesParagraphs: List<List<DocxParagraphSpec>>,
  ) {
    ZipOutputStream(outStream).use { zos ->
      putXml(
        zos,
        "[Content_Types].xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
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
      putXml(
        zos,
        "word/_rels/document.xml.rels",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>""",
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
      body.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")

      pagesParagraphs.forEachIndexed { pageIdx, paragraphs ->
        if (pageIdx > 0) {
          body.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        }
        if (paragraphs.isEmpty()) {
          body.append("""<w:p><w:r><w:t> </w:t></w:r></w:p>""")
        } else {
          for (p in paragraphs) {
            body.append("<w:p><w:pPr>")
            if (p.alignCenter) body.append("""<w:jc w:val="center"/>""")
            body.append("""<w:spacing w:after="110" w:line="276" w:lineRule="auto"/></w:pPr><w:r><w:rPr>""")
            val safeFont = escapeXml(mapToStandardWordFont(p.fontName))
            body.append("""<w:rFonts w:ascii="$safeFont" w:hAnsi="$safeFont" w:cs="$safeFont"/>""")
            if (p.isBold) body.append("<w:b/>")
            if (p.isItalic) body.append("<w:i/>")
            body.append("""<w:color w:val="${p.hexColor}"/>""")
            body.append("""<w:sz w:val="${p.halfPoints}"/><w:szCs w:val="${p.halfPoints}"/>""")
            body.append("""</w:rPr><w:t xml:space="preserve">${escapeXml(p.text)}</w:t></w:r></w:p>""")
          }
        }
      }

      // Configuración de página A4 estándar con márgenes limpios de 2 cm
      body.append(
        """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>""",
      )
      body.append("</w:body></w:document>")
      putXml(zos, "word/document.xml", body.toString())
    }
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
      slides.indices.forEach { idx ->
        val n = idx + 1
        overrides.append(
          """  <Override PartName="/ppt/slides/slide$n.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""" + "\n",
        )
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
      writeMasterLayoutAndTheme(zos)

      slides.forEachIndexed { idx, slide ->
        val n = idx + 1
        zos.putNextEntry(ZipEntry("ppt/media/slide$n.jpg"))
        zos.write(slide.jpegBytes)
        zos.closeEntry()

        putXml(
          zos,
          "ppt/slides/_rels/slide$n.xml.rels",
          """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/slide$n.jpg"/>
</Relationships>""",
        )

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

  private fun writeMasterLayoutAndTheme(zos: ZipOutputStream) {
    putXml(
      zos,
      "ppt/slideMasters/_rels/slideMaster1.xml.rels",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
</Relationships>""",
    )
    putXml(
      zos,
      "ppt/slideMasters/slideMaster1.xml",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
</p:sldMaster>""",
    )
    putXml(
      zos,
      "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>""",
    )
    putXml(
      zos,
      "ppt/slideLayouts/slideLayout1.xml",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank">
  <p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
</p:sldLayout>""",
    )
    putXml(
      zos,
      "ppt/theme/theme1.xml",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="NextScan">
  <a:themeElements>
    <a:clrScheme name="NextScan">
      <a:dk1><a:srgbClr val="0F172A"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
      <a:dk2><a:srgbClr val="1E293B"/></a:dk2><a:lt2><a:srgbClr val="F1F5F9"/></a:lt2>
      <a:accent1><a:srgbClr val="2563EB"/></a:accent1><a:accent2><a:srgbClr val="0D9488"/></a:accent2>
      <a:accent3><a:srgbClr val="3B82F6"/></a:accent3><a:accent4><a:srgbClr val="6366F1"/></a:accent4>
      <a:accent5><a:srgbClr val="0EA5E9"/></a:accent5><a:accent6><a:srgbClr val="10B981"/></a:accent6>
      <a:hlink><a:srgbClr val="2563EB"/></a:hlink><a:folHlink><a:srgbClr val="7C3AED"/></a:folHlink>
    </a:clrScheme>
    <a:fontScheme name="NextScan">
      <a:majorFont><a:latin typeface="Calibri"/></a:majorFont>
      <a:minorFont><a:latin typeface="Calibri"/></a:minorFont>
    </a:fontScheme>
    <a:fmtScheme name="NextScan">
      <a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
      <a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
      <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
      <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst>
    </a:fmtScheme>
  </a:themeElements>
</a:theme>""",
    )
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
      for (ch in raw) {
        when (ch) {
          '&' -> append("&amp;")
          '<' -> append("&lt;")
          '>' -> append("&gt;")
          '"' -> append("&quot;")
          '\'' -> append("&apos;")
          else -> if (ch == '\t' || ch == '\n' || ch >= ' ') append(ch)
        }
      }
    }
}
