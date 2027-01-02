package com.nextscan.app.data.ocr

import androidx.compose.runtime.Immutable
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DetectedPdfTextLine
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Modo de toque directo sobre el texto detectado de un PDF existente en «Editar hoja». */
enum class PageSelectionMode(val labelEs: String) {
  PARAGRAPHS("Párrafos"),
  LINES("Renglones"),
  RANGE("Sección"),
  HIDDEN("Sin guías"),
}

/** Párrafo lógico reconstruido agrupando renglones contiguos y tipográficamente coherentes. */
@Immutable
data class DetectedPdfParagraph(
  val lines: List<DetectedPdfTextLine>,
  val text: String,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val fontFamily: String,
  val familyClass: String,
  val fontSizePt: Float,
  val lineSpacingMultiplier: Float,
  val charSpacingPt: Float,
  val wordSpacingPt: Float,
  val colorRgb: Int,
  val isBold: Boolean,
  val isItalic: Boolean,
  val alignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
)

/**
 * Agrupa renglones individuales detectados en una página PDF en **bloques lógicos reales**
 * (títulos centrados, subtítulos, elementos de lista y párrafos independientes), evitando fusionar
 * encabezados o párrafos distintos en una sola caja gigante.
 */
object PageParagraphGrouper {
  private val LIST_ITEM_PREFIX = Regex("^([•●▪◦\\-–—*]\\s+|(\\d+|[a-zA-Z])[.)]\\s+|(PRIMERO|SEGUNDO|TERCERO|CUARTO|QUINTO)\\b)")
  private val CONTINUATION_ENDINGS = setOf("DE", "DEL", "LA", "EL", "LOS", "LAS", "Y", "E", "O", "EN", "AL", "POR", "PARA", "CON")

  fun groupIntoParagraphs(lines: List<DetectedPdfTextLine>): List<DetectedPdfParagraph> {
    if (lines.isEmpty()) return emptyList()
    val ordered = lines.sortedWith(compareBy({ it.yNorm }, { it.xNorm }))
    val pageMinX = ordered.minOf { it.xNorm }.coerceIn(0f, 0.5f)
    val pageMaxX = ordered.maxOf { (it.xNorm + it.widthNorm).coerceAtMost(1f) }.coerceAtLeast(pageMinX + 0.1f)
    val pageSpan = (pageMaxX - pageMinX).coerceAtLeast(0.25f)
    val groups = mutableListOf<MutableList<DetectedPdfTextLine>>()

    for (line in ordered) {
      val currentGroup = groups.lastOrNull()
      if (currentGroup != null && belongsToSameParagraph(currentGroup, line, pageMinX, pageMaxX, pageSpan)) {
        currentGroup.add(line)
      } else {
        groups.add(mutableListOf(line))
      }
    }

    return groups.map { buildParagraph(it, pageMinX, pageMaxX, pageSpan) }
  }

  private fun belongsToSameParagraph(
    group: List<DetectedPdfTextLine>,
    candidate: DetectedPdfTextLine,
    pageMinX: Float,
    pageMaxX: Float,
    pageSpan: Float,
  ): Boolean {
    val prev = group.last()
    val prevBottom = prev.yNorm + prev.heightNorm
    val gapY = candidate.yNorm - prevBottom
    val refHeight = max(prev.heightNorm, candidate.heightNorm).coerceAtLeast(0.012f)

    // Un renglón en blanco visible entre bloques siempre inicia un nuevo bloque editable
    if (gapY > refHeight * 0.78f || gapY < -refHeight * 0.65f) return false

    // Cambios claros de tamaño tipográfico (ej. título vs. cuerpo) separan bloques
    if (abs(candidate.fontSizePt - prev.fontSizePt) > 2.0f) return false

    val sameLineVertically = abs(candidate.yNorm - prev.yNorm) <= refHeight * 0.45f
    if (!sameLineVertically) {
      // Un título centrado nunca debe pegarse con texto alineado a la izquierda o derecha
      val prevCentered = isLineCentered(prev, pageMinX, pageMaxX, pageSpan)
      val candCentered = isLineCentered(candidate, pageMinX, pageMaxX, pageSpan)
      if (prevCentered != candCentered) return false

      // Un título en negrita de una línea seguido de texto normal inicia un bloque separado
      if (prev.isBold && !candidate.isBold && group.size == 1 && prev.text.length <= 72) return false

      // Subtítulos cortos en MAYÚSCULAS (ej. "ANTECEDENTES", "HECHOS RELEVANTES") se aíslan como cajas propias
      val prevHeading = isShortAllCapsHeading(prev, pageSpan)
      val candHeading = isShortAllCapsHeading(candidate, pageSpan)
      if (prevHeading && !candHeading && group.size <= 2) return false
      val separatedBeforeHeading = gapY > refHeight * 0.36f || endsParagraphCleanly(prev, group, pageSpan) || candCentered
      if (!prevHeading && candHeading && separatedBeforeHeading) return false
      val headingsSeparated = gapY > refHeight * 0.48f || abs(candidate.xNorm - prev.xNorm) > 0.08f
      if (prevHeading && candHeading && headingsSeparated) return false

      // Si el renglón anterior cerró el párrafo quedando mucho más corto que el ancho del bloque, se separa
      if (endsParagraphCleanly(prev, group, pageSpan)) return false

      // Viñetas o numerales legales inician su propio bloque
      if (LIST_ITEM_PREFIX.containsMatchIn(candidate.text.trimStart())) return false
    }

    // Evita fusionar columnas paralelas separadas horizontalmente
    val groupMinX = group.minOf { it.xNorm }
    val groupMaxX = group.maxOf { it.xNorm + it.widthNorm }
    val candRight = candidate.xNorm + candidate.widthNorm
    val overlapX = min(groupMaxX, candRight) - max(groupMinX, candidate.xNorm)
    val alignedLeft = abs(candidate.xNorm - groupMinX) <= 0.14f
    return overlapX > 0f || alignedLeft
  }

  private fun isLineCentered(
    line: DetectedPdfTextLine,
    pageMinX: Float,
    pageMaxX: Float,
    pageSpan: Float,
  ): Boolean {
    if (pageSpan < 0.45f) return false
    if (line.widthNorm > pageSpan * 0.72f) return false
    val leftMargin = line.xNorm - pageMinX
    val rightMargin = pageMaxX - (line.xNorm + line.widthNorm)
    if (leftMargin < 0.07f || rightMargin < 0.07f) return false
    val lineCenter = line.xNorm + line.widthNorm * 0.5f
    val pageCenter = (pageMinX + pageMaxX) * 0.5f
    return abs(lineCenter - pageCenter) <= 0.10f || abs(lineCenter - 0.5f) <= 0.10f
  }

  private fun isShortAllCapsHeading(
    line: DetectedPdfTextLine,
    pageSpan: Float,
  ): Boolean {
    val trimmed = line.text.trim()
    if (trimmed.length !in 3..54) return false
    if (trimmed.endsWith(",") || trimmed.endsWith(";")) return false
    if (pageSpan >= 0.45f && line.widthNorm > pageSpan * 0.64f) return false
    val letters = trimmed.filter { it.isLetter() }
    if (letters.length < 3) return false
    val upperRatio = letters.count { it.isUpperCase() }.toFloat() / letters.length.toFloat()
    if (upperRatio < 0.85f) return false
    val lastWord = trimmed.trimEnd('.', ':').substringAfterLast(' ').uppercase()
    return lastWord !in CONTINUATION_ENDINGS
  }

  private fun endsParagraphCleanly(
    prev: DetectedPdfTextLine,
    group: List<DetectedPdfTextLine>,
    pageSpan: Float,
  ): Boolean {
    val groupMaxX = group.maxOf { it.xNorm + it.widthNorm }
    val groupMinX = group.minOf { it.xNorm }
    val refWidth = max(groupMaxX - groupMinX, pageSpan * 0.82f)
    if (refWidth < 0.42f) return false
    val prevRight = prev.xNorm + prev.widthNorm
    val trimmed = prev.text.trimEnd()
    val hasTerminalPunct = trimmed.endsWith(".") || trimmed.endsWith(":") || trimmed.endsWith("?") || trimmed.endsWith("!")
    if (hasTerminalPunct && prevRight < groupMaxX - refWidth * 0.14f) return true
    return group.size >= 2 && prev.widthNorm < refWidth * 0.62f && prevRight < groupMaxX - refWidth * 0.25f
  }

  private fun buildParagraph(
    group: List<DetectedPdfTextLine>,
    pageMinX: Float,
    pageMaxX: Float,
    pageSpan: Float,
  ): DetectedPdfParagraph {
    val minX = group.minOf { it.xNorm }.coerceIn(0.005f, 0.96f)
    val minY = group.minOf { it.yNorm }.coerceIn(0.005f, 0.95f)
    val maxX = group.maxOf { (it.xNorm + it.widthNorm).coerceAtMost(0.995f) }
    val maxY = group.maxOf { (it.yNorm + it.heightNorm).coerceAtMost(0.985f) }
    val dominant = group.maxByOrNull { it.text.length } ?: group.first()
    val avgSpacing = group.map { it.lineSpacingMultiplier }.average().toFloat().coerceIn(1.0f, 2.0f)
    val detectedAlignment =
      when {
        group.all { isLineCentered(it, pageMinX, pageMaxX, pageSpan) } -> ComposerTextAlignment.CENTER
        pageSpan >= 0.45f && group.all {
          val rightGap = abs(pageMaxX - (it.xNorm + it.widthNorm))
          it.widthNorm < pageSpan * 0.65f && it.xNorm > pageMinX + pageSpan * 0.30f && rightGap <= 0.06f
        } -> ComposerTextAlignment.RIGHT
        else -> ComposerTextAlignment.LEFT
      }
    return DetectedPdfParagraph(
      lines = group,
      text = group.joinToString("\n") { it.text },
      xNorm = minX,
      yNorm = minY,
      widthNorm = (maxX - minX).coerceAtLeast(0.04f),
      heightNorm = (maxY - minY).coerceAtLeast(0.016f),
      fontFamily = dominant.fontFamily,
      familyClass = dominant.familyClass,
      fontSizePt = dominant.fontSizePt,
      lineSpacingMultiplier = avgSpacing,
      charSpacingPt = dominant.charSpacingPt,
      wordSpacingPt = dominant.wordSpacingPt,
      colorRgb = dominant.colorRgb,
      isBold = group.all { it.isBold },
      isItalic = group.all { it.isItalic },
      alignment = detectedAlignment,
    )
  }
}
