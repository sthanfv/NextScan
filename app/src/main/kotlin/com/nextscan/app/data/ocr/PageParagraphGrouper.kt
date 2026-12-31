package com.nextscan.app.data.ocr

import androidx.compose.runtime.Immutable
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
)

/**
 * Agrupa renglones individuales detectados en una página PDF en **párrafos lógicos reales**,
 * permitiendo al usuario tocar un párrafo completo para moverlo, editarlo, cambiar su estilo o
 * borrarlo sin tener que elegir entre una sola línea o toda la hoja.
 */
object PageParagraphGrouper {
  fun groupIntoParagraphs(lines: List<DetectedPdfTextLine>): List<DetectedPdfParagraph> {
    if (lines.isEmpty()) return emptyList()
    val ordered = lines.sortedWith(compareBy({ it.yNorm }, { it.xNorm }))
    val groups = mutableListOf<MutableList<DetectedPdfTextLine>>()

    for (line in ordered) {
      val currentGroup = groups.lastOrNull()
      if (currentGroup != null && belongsToSameParagraph(currentGroup, line)) {
        currentGroup.add(line)
      } else {
        groups.add(mutableListOf(line))
      }
    }

    return groups.map { buildParagraph(it) }
  }

  private fun belongsToSameParagraph(
    group: List<DetectedPdfTextLine>,
    candidate: DetectedPdfTextLine,
  ): Boolean {
    val prev = group.last()
    val prevBottom = prev.yNorm + prev.heightNorm
    val gapY = candidate.yNorm - prevBottom
    val refHeight = max(prev.heightNorm, candidate.heightNorm).coerceAtLeast(0.012f)
    // Si hay espacio en blanco claro entre bloques, inicia un nuevo párrafo
    if (gapY > refHeight * 1.45f || gapY < -refHeight * 0.65f) return false

    // Cambios notorios de tamaño tipográfico (ej. título vs. cuerpo) separan párrafos
    if (abs(candidate.fontSizePt - prev.fontSizePt) > 2.2f) return false

    // Un título en negrita seguido de cuerpo normal suele iniciar un bloque distinto
    val sameLineVertically = abs(candidate.yNorm - prev.yNorm) <= refHeight * 0.45f
    val isBoldHeading = prev.isBold && !candidate.isBold
    val isSingleShortLine = group.size == 1 && prev.text.length <= 72
    if (!sameLineVertically && isBoldHeading && isSingleShortLine) {
      return false
    }

    // Evita fusionar columnas paralelas separadas horizontalmente
    val groupMinX = group.minOf { it.xNorm }
    val groupMaxX = group.maxOf { it.xNorm + it.widthNorm }
    val candRight = candidate.xNorm + candidate.widthNorm
    val overlapX = min(groupMaxX, candRight) - max(groupMinX, candidate.xNorm)
    val alignedLeft = abs(candidate.xNorm - groupMinX) <= 0.14f
    return overlapX > 0f || alignedLeft
  }

  private fun buildParagraph(group: List<DetectedPdfTextLine>): DetectedPdfParagraph {
    val minX = group.minOf { it.xNorm }.coerceIn(0.005f, 0.96f)
    val minY = group.minOf { it.yNorm }.coerceIn(0.005f, 0.95f)
    val maxX = group.maxOf { (it.xNorm + it.widthNorm).coerceAtMost(0.995f) }
    val maxY = group.maxOf { (it.yNorm + it.heightNorm).coerceAtMost(0.985f) }
    val dominant = group.maxByOrNull { it.text.length } ?: group.first()
    val avgSpacing = group.map { it.lineSpacingMultiplier }.average().toFloat().coerceIn(1.0f, 2.0f)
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
    )
  }
}
