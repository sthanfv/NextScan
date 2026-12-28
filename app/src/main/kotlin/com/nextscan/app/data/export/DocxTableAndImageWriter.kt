package com.nextscan.app.data.export

import com.nextscan.app.domain.model.DetectedPdfTextLine
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

/** Imagen de respaldo de una página escaneada para incrustar en Word (`word/media/pageN.jpg`). */
internal data class DocxFallbackImage(
  val jpegBytes: ByteArray,
  val widthPx: Int,
  val heightPx: Int,
)

/** Contenido estructurado de una página `.docx`: bloques (párrafos y tablas `<w:tbl>`) + imagen opcional. */
internal data class DocxPageContent(
  val blocks: List<DocxBlock>,
  val fallbackImage: DocxFallbackImage? = null,
)

/** Bloque de contenido WordprocessingML: párrafo normal o tabla real `<w:tbl>`. */
internal sealed interface DocxBlock {
  data class Paragraph(val spec: DocxParagraphSpec) : DocxBlock
  data class Table(val rows: List<List<String>>) : DocxBlock
}

/**
 * Generador modular OOXML v2.0.0 para:
 * - Detección heurística de filas tabulares en páginas PDF y serialización Word `<w:tbl>`.
 * - Incrustación de imágenes de respaldo `<w:drawing>` en `.docx` para páginas escaneadas.
 * - Serialización de notas del orador (`ppt/notesSlides/notesSlideN.xml`) en `.pptx`.
 */
internal object DocxTableAndImageWriter {

  private const val MAX_DOCX_IMG_W_EMU = 5_715_000L // ~15.8 cm (ancho útil A4 con márgenes de 2 cm)
  private const val MAX_DOCX_IMG_H_EMU = 7_620_000L

  /**
   * Agrupa líneas detectadas en bloques Word combinando párrafos naturales con tablas `<w:tbl>`
   * cuando detecta `>= 2` filas consecutivas con múltiples columnas alineadas en `X`.
   */
  fun groupLinesIntoDocxBlocks(lines: List<DetectedPdfTextLine>): List<DocxBlock> {
    if (lines.isEmpty()) return emptyList()
    // Agrupamos fragmentos que comparten la misma banda vertical Y (`<= 0.015`)
    val sorted = lines.sortedWith(compareBy<DetectedPdfTextLine>({ it.yNorm }, { it.xNorm }))
    val visualRows = ArrayList<MutableList<DetectedPdfTextLine>>()
    for (line in sorted) {
      val lastRow = visualRows.lastOrNull()
      if (lastRow != null && abs(lastRow[0].yNorm - line.yNorm) <= 0.014f) {
        lastRow.add(line)
      } else {
        visualRows.add(mutableListOf(line))
      }
    }

    val blocks = ArrayList<DocxBlock>()
    val pendingParagraphLines = ArrayList<DetectedPdfTextLine>()
    val pendingTableRows = ArrayList<List<String>>()

    fun flushParagraphs() {
      if (pendingParagraphLines.isNotEmpty()) {
        OoxmlPackageWriters.groupLinesIntoDocxParagraphs(pendingParagraphLines).forEach {
          blocks += DocxBlock.Paragraph(it)
        }
        pendingParagraphLines.clear()
      }
    }

    fun flushTable() {
      if (pendingTableRows.size >= 2) {
        val cols = pendingTableRows.maxOf { it.size }.coerceIn(2, 8)
        val normalized = pendingTableRows.map { row -> List(cols) { idx -> row.getOrElse(idx) { "" } } }
        blocks += DocxBlock.Table(normalized)
      } else {
        pendingTableRows.forEach { row ->
          blocks +=
            DocxBlock.Paragraph(
              DocxParagraphSpec(
                text = row.joinToString("  "),
                fontName = "Calibri",
                halfPoints = 22,
                isBold = false,
                isItalic = false,
                hexColor = "111114",
                alignCenter = false,
              ),
            )
        }
      }
      pendingTableRows.clear()
    }

    for (row in visualRows) {
      val ordered = row.sortedBy { it.xNorm }
      val isMultiColumnRow = ordered.size >= 2 && hasClearColumnSeparation(ordered)
      if (isMultiColumnRow) {
        flushParagraphs()
        pendingTableRows += ordered.map { it.text.trim() }
      } else {
        flushTable()
        pendingParagraphLines.addAll(ordered)
      }
    }
    flushTable()
    flushParagraphs()
    return blocks
  }

  private fun hasClearColumnSeparation(row: List<DetectedPdfTextLine>): Boolean {
    for (i in 0 until row.lastIndex) {
      val leftEnd = row[i].xNorm + row[i].widthNorm
      val gap = row[i + 1].xNorm - leftEnd
      if (gap >= 0.03f) return true
    }
    return false
  }

  /** Serializa una tabla Word `<w:tbl>` con bordes finos y encabezado sombreado. */
  fun appendWordTableXml(body: StringBuilder, rows: List<List<String>>, escapeXml: (String) -> String) {
    if (rows.isEmpty()) return
    val colCount = rows.first().size.coerceAtLeast(1)
    val colWidthTwips = (9638 / colCount).coerceAtLeast(1200)
    body.append(
      """<w:tbl><w:tblPr><w:tblW w:w="9638" w:type="dxa"/>""" +
        """<w:tblBorders><w:top w:val="single" w:sz="4" w:color="CBD5E1"/><w:left w:val="single" w:sz="4" w:color="CBD5E1"/>""" +
        """<w:bottom w:val="single" w:sz="4" w:color="CBD5E1"/><w:right w:val="single" w:sz="4" w:color="CBD5E1"/>""" +
        """<w:insideH w:val="single" w:sz="4" w:color="E2E8F0"/><w:insideV w:val="single" w:sz="4" w:color="E2E8F0"/></w:tblBorders></w:tblPr>""",
    )
    rows.forEachIndexed { rowIdx, cells ->
      body.append("<w:tr>")
      for (cell in cells) {
        val shading = if (rowIdx == 0) """<w:shd w:val="clear" w:fill="F1F5F9"/>""" else ""
        val boldTag = if (rowIdx == 0) "<w:b/>" else ""
        body.append(
          """<w:tc><w:tcPr><w:tcW w:w="$colWidthTwips" w:type="dxa"/>$shading</w:tcPr>""" +
            """<w:p><w:r><w:rPr>$boldTag<w:sz w:val="20"/></w:rPr><w:t xml:space="preserve">${escapeXml(cell)}</w:t></w:r></w:p></w:tc>""",
        )
      }
      body.append("</w:tr>")
    }
    body.append("</w:tbl><w:p/>")
  }

  /** Serializa una imagen incrustada `<w:drawing>` en `word/document.xml` enlazada a [relId]. */
  fun appendWordImageDrawingXml(body: StringBuilder, relId: String, docPrId: Int, img: DocxFallbackImage) {
    val wPx = img.widthPx.coerceAtLeast(1).toDouble()
    val hPx = img.heightPx.coerceAtLeast(1).toDouble()
    val scale = minOf(MAX_DOCX_IMG_W_EMU.toDouble() / wPx, MAX_DOCX_IMG_H_EMU.toDouble() / hPx)
    val cx = (wPx * scale).toLong().coerceIn(500_000L, MAX_DOCX_IMG_W_EMU)
    val cy = (hPx * scale).toLong().coerceIn(500_000L, MAX_DOCX_IMG_H_EMU)
    body.append(
      """<w:p><w:r><w:drawing><wp:inline xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">""" +
        """<wp:extent cx="$cx" cy="$cy"/><wp:docPr id="$docPrId" name="Page$docPrId"/>""" +
        """<a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">""" +
        """<a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
        """<pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
        """<pic:nvPicPr><pic:cNvPr id="$docPrId" name="Page$docPrId.jpg"/><pic:cNvPicPr/></pic:nvPicPr>""" +
        """<pic:blipFill><a:blip r:embed="$relId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
        """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""" +
        """</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>""",
    )
  }

  /** Escribe el paquete de notas del orador `notesSlideN.xml` + relación para una diapositiva `.pptx`. */
  fun writePptxNotesSlide(
    zos: ZipOutputStream,
    slideNumber: Int,
    notesText: String,
    escapeXml: (String) -> String,
  ) {
    val cleanNotes = notesText.trim().take(6000)
    val relsXml =
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="../slides/slide$slideNumber.xml"/>
</Relationships>"""
    zos.putNextEntry(ZipEntry("ppt/notesSlides/_rels/notesSlide$slideNumber.xml.rels"))
    zos.write(relsXml.toByteArray(Charsets.UTF_8))
    zos.closeEntry()

    val notesXml =
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:notes xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree>
    <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
    <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
    <p:sp>
      <p:nvSpPr><p:cNvPr id="2" name="Notes"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr>
      <p:spPr/>
      <p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="es-ES"/><a:t>${escapeXml(cleanNotes)}</a:t></a:r></a:p></p:txBody>
    </p:sp>
  </p:spTree></p:cSld>
</p:notes>"""
    zos.putNextEntry(ZipEntry("ppt/notesSlides/notesSlide$slideNumber.xml"))
    zos.write(notesXml.toByteArray(Charsets.UTF_8))
    zos.closeEntry()
  }
}
