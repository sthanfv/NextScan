package com.nextscan.app.data.ocr

import androidx.compose.runtime.Immutable
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import kotlin.math.abs
import kotlin.math.roundToInt

/** Ancla exacta dentro de los renglones OCR ordenados: índice de línea e índice de carácter. */
@Immutable
data class OcrTextAnchor(
  val lineIndex: Int,
  val charIndex: Int,
)

/** Rango táctil activo entre un tirador inicial y un tirador final (puede llegar invertido antes de normalizar). */
@Immutable
data class OcrFragmentSelection(
  val start: OcrTextAnchor,
  val end: OcrTextAnchor,
)

/** Porción geométrica y textual seleccionada dentro de un renglón OCR concreto. */
@Immutable
data class OcrSelectedLineSlice(
  val lineIndex: Int,
  val line: DetectedPdfTextLine,
  val startChar: Int,
  val endChar: Int,
  val xNorm: Float,
  val widthNorm: Float,
  val sliceText: String,
) {
  val isFullLine: Boolean
    get() = startChar <= 0 && endChar >= line.text.length
}

/** Plan listo para convertir una selección táctil en una capa editable o parches de borrado limpios. */
@Immutable
data class OcrRangeEditPlan(
  val textBox: PageComposerLayer.TextBox,
  val erasePatches: List<PageComposerLayer.TextBox>,
  val selectedLineCount: Int,
  val extractedText: String,
)

/**
 * Motor puro de selección táctil por rango/fragmento sobre bloques OCR fraccionados.
 *
 * Permite seleccionar desde una porción exacta dentro de un solo renglón hasta múltiples renglones
 * y párrafos contiguos mediante dos tiradores de arrastre, normalizando tiradores invertidos y
 * coordenadas fuera de rango o no finitas sin producir excepciones.
 */
object OcrRangeSelectionEngine {
  /** Ordena los renglones detectados en orden natural de lectura (arriba-abajo, izquierda-derecha). */
  fun sortLinesInReadingOrder(lines: List<DetectedPdfTextLine>): List<DetectedPdfTextLine> =
    lines.sortedWith(compareBy({ it.yNorm }, { it.xNorm }))

  /** Crea la selección inicial al tocar un renglón: abarca esa línea completa lista para ajustar con tiradores. */
  fun createInitialSelectionForLine(
    orderedLines: List<DetectedPdfTextLine>,
    lineIndex: Int,
  ): OcrFragmentSelection? {
    if (orderedLines.isEmpty()) return null
    val safeIdx = lineIndex.coerceIn(0, orderedLines.lastIndex)
    val len = orderedLines[safeIdx].text.length
    return OcrFragmentSelection(
      start = OcrTextAnchor(lineIndex = safeIdx, charIndex = 0),
      end = OcrTextAnchor(lineIndex = safeIdx, charIndex = len),
    )
  }

  /**
   * Normaliza un rango asegurando que `start <= end` y que todos los índices estén dentro de límites
   * válidos. Devuelve `null` si no existen líneas detectadas.
   */
  fun normalizeSelection(
    selection: OcrFragmentSelection?,
    orderedLines: List<DetectedPdfTextLine>,
  ): OcrFragmentSelection? {
    if (selection == null || orderedLines.isEmpty()) return null
    val lastIdx = orderedLines.lastIndex
    val rawStartLine = selection.start.lineIndex.coerceIn(0, lastIdx)
    val rawEndLine = selection.end.lineIndex.coerceIn(0, lastIdx)
    val rawStartChar = selection.start.charIndex.coerceIn(0, orderedLines[rawStartLine].text.length)
    val rawEndChar = selection.end.charIndex.coerceIn(0, orderedLines[rawEndLine].text.length)

    val a = OcrTextAnchor(rawStartLine, rawStartChar)
    val b = OcrTextAnchor(rawEndLine, rawEndChar)
    val inverted = a.lineIndex > b.lineIndex || (a.lineIndex == b.lineIndex && a.charIndex > b.charIndex)
    val first = if (inverted) b else a
    val second = if (inverted) a else b

    if (first.lineIndex == second.lineIndex && first.charIndex == second.charIndex) {
      val lineLen = orderedLines[first.lineIndex].text.length
      if (lineLen == 0) return OcrFragmentSelection(first, second)
      val expandedEnd = (first.charIndex + 1).coerceAtMost(lineLen)
      val expandedStart = if (expandedEnd == first.charIndex) (first.charIndex - 1).coerceAtLeast(0) else first.charIndex
      return OcrFragmentSelection(
        start = OcrTextAnchor(first.lineIndex, expandedStart),
        end = OcrTextAnchor(first.lineIndex, expandedEnd),
      )
    }
    return OcrFragmentSelection(start = first, end = second)
  }

  /**
   * Convierte una coordenada normalizada `(xNorm, yNorm)` del arrastre de un tirador al ancla
   * OCR más cercana (línea + carácter proporcional con ajuste suave en bordes).
   */
  fun resolveAnchorAtNormPoint(
    orderedLines: List<DetectedPdfTextLine>,
    xNorm: Float,
    yNorm: Float,
    isEndHandle: Boolean,
  ): OcrTextAnchor? {
    if (orderedLines.isEmpty()) return null
    val safeX = if (xNorm.isFinite()) xNorm.coerceIn(0f, 1f) else if (isEndHandle) 1f else 0f
    val safeY = if (yNorm.isFinite()) yNorm.coerceIn(0f, 1f) else 0f

    var bestIdx = 0
    var bestScore = Float.MAX_VALUE
    for (idx in orderedLines.indices) {
      val line = orderedLines[idx]
      val centerY = line.yNorm + line.heightNorm * 0.5f
      val dy = abs(safeY - centerY)
      val dxPenalty =
        when {
          safeX < line.xNorm -> (line.xNorm - safeX) * 0.25f
          safeX > line.xNorm + line.widthNorm -> (safeX - (line.xNorm + line.widthNorm)) * 0.25f
          else -> 0f
        }
      val score = dy + dxPenalty
      if (score < bestScore) {
        bestScore = score
        bestIdx = idx
      }
    }

    val chosen = orderedLines[bestIdx]
    val textLen = chosen.text.length
    if (textLen == 0) return OcrTextAnchor(bestIdx, 0)

    val width = chosen.widthNorm.coerceAtLeast(0.01f)
    val relX = ((safeX - chosen.xNorm) / width).coerceIn(0f, 1f)
    val snappedChar =
      when {
        relX <= 0.04f -> 0
        relX >= 0.96f -> textLen
        else -> (relX * textLen).roundToInt().coerceIn(0, textLen)
      }
    return OcrTextAnchor(lineIndex = bestIdx, charIndex = snappedChar)
  }

  /** Calcula los rectángulos y fragmentos exactos por renglón para resaltar y operar la selección. */
  fun computeSelectedSlices(
    orderedLines: List<DetectedPdfTextLine>,
    selection: OcrFragmentSelection?,
  ): List<OcrSelectedLineSlice> {
    val norm = normalizeSelection(selection, orderedLines) ?: return emptyList()
    val result = ArrayList<OcrSelectedLineSlice>(norm.end.lineIndex - norm.start.lineIndex + 1)
    for (idx in norm.start.lineIndex..norm.end.lineIndex) {
      val line = orderedLines[idx]
      val len = line.text.length
      val sChar = if (idx == norm.start.lineIndex) norm.start.charIndex.coerceIn(0, len) else 0
      val eChar = if (idx == norm.end.lineIndex) norm.end.charIndex.coerceIn(sChar, len) else len
      val startFrac = if (len > 0) sChar.toFloat() / len.toFloat() else 0f
      val endFrac = if (len > 0) eChar.toFloat() / len.toFloat() else 1f
      val sliceX = (line.xNorm + line.widthNorm * startFrac).coerceIn(0.002f, 0.992f)
      val sliceW = (line.widthNorm * (endFrac - startFrac)).coerceIn(0.012f, (0.995f - sliceX).coerceAtLeast(0.012f))
      val sliceText = if (len > 0) line.text.substring(sChar, eChar) else ""
      result.add(
        OcrSelectedLineSlice(
          lineIndex = idx,
          line = line,
          startChar = sChar,
          endChar = eChar,
          xNorm = sliceX,
          widthNorm = sliceW,
          sliceText = sliceText,
        ),
      )
    }
    return result
  }

  /** Extrae el texto plano exacto del rango seleccionado respetando saltos entre renglones. */
  fun extractSelectedText(
    orderedLines: List<DetectedPdfTextLine>,
    selection: OcrFragmentSelection?,
  ): String = computeSelectedSlices(orderedLines, selection).joinToString("\n") { it.sliceText }.trimEnd()

  /**
   * Genera parches limpiadores (`isErasePatch = true`) con tono del papel exactamente sobre cada
   * renglón o fragmento incluido en la selección, sin afectar el texto adyacente fuera del rango.
   */
  fun buildRangeErasePatches(
    orderedLines: List<DetectedPdfTextLine>,
    selection: OcrFragmentSelection?,
    coverRgb: Int,
  ): List<PageComposerLayer.TextBox> {
    val slices = computeSelectedSlices(orderedLines, selection)
    return slices.map { slice ->
      val padX = if (slice.isFullLine) 0.004f else 0.0015f
      val padY = 0.003f
      val px = (slice.xNorm - padX).coerceAtLeast(0.002f)
      val py = (slice.line.yNorm - padY).coerceAtLeast(0.002f)
      val pw = (slice.widthNorm + padX * 2f).coerceIn(0.014f, (0.995f - px).coerceAtLeast(0.014f))
      val ph = (slice.line.heightNorm + padY * 2f).coerceIn(0.012f, (0.985f - py).coerceAtLeast(0.012f))
      PageComposerLayer.TextBox(
        xNorm = px,
        yNorm = py,
        widthNorm = pw,
        heightNorm = ph,
        text = "",
        coverBackground = true,
        coverRgb = coverRgb,
        isErasePatch = true,
      )
    }
  }

  /**
   * Construye un único cuadro de texto editable para el rango seleccionado conservando la tipografía
   * dominante del fragmento (fuente, tamaño, interlineado y tinta) sin distorsionar su estética.
   */
  fun buildRangeEditPlan(
    orderedLines: List<DetectedPdfTextLine>,
    selection: OcrFragmentSelection?,
    matchedFont: EditorFontDescriptor,
    coverRgb: Int,
  ): OcrRangeEditPlan? {
    val slices = computeSelectedSlices(orderedLines, selection)
    if (slices.isEmpty()) return null
    val extracted = slices.joinToString("\n") { it.sliceText }.trimEnd()
    val dominant = slices.maxByOrNull { it.sliceText.length }?.line ?: slices.first().line
    val avgSpacing = slices.map { it.line.lineSpacingMultiplier }.average().toFloat().coerceIn(1.0f, 2.0f)

    val allFullLines = slices.all { it.isFullLine }
    val minX = (slices.minOf { it.xNorm } - if (allFullLines) 0.004f else 0.0015f).coerceIn(0.003f, 0.94f)
    val minY = (slices.minOf { it.line.yNorm } - 0.003f).coerceIn(0.003f, 0.94f)
    val maxX = (slices.maxOf { it.xNorm + it.widthNorm } + if (allFullLines) 0.008f else 0.003f).coerceAtMost(0.995f)
    val maxY = (slices.maxOf { it.line.yNorm + it.line.heightNorm } + 0.006f).coerceAtMost(0.975f)
    val bw = (maxX - minX).coerceIn(0.04f, (0.995f - minX).coerceAtLeast(0.04f))
    val bh = (maxY - minY).coerceIn(0.018f, (0.96f - minY).coerceAtLeast(0.018f))

    val partialPatches = if (allFullLines) emptyList() else buildRangeErasePatches(orderedLines, selection, coverRgb)
    val textBox =
      PageComposerLayer.TextBox(
        xNorm = minX,
        yNorm = minY,
        widthNorm = bw,
        heightNorm = bh,
        text = extracted,
        fontId = matchedFont.id,
        familyClass = matchedFont.familyClass,
        fontSizePt = dominant.fontSizePt,
        lineSpacingMult = avgSpacing,
        charSpacingPt = dominant.charSpacingPt,
        wordSpacingPt = dominant.wordSpacingPt,
        textRgb = dominant.colorRgb,
        coverBackground = allFullLines,
        coverRgb = coverRgb,
        isBold = slices.all { it.line.isBold },
        isItalic = slices.all { it.line.isItalic },
        originBounds = if (allFullLines) PdfOriginRect(minX, minY, bw, bh) else null,
      )
    return OcrRangeEditPlan(
      textBox = textBox,
      erasePatches = partialPatches,
      selectedLineCount = slices.size,
      extractedText = extracted,
    )
  }

  /** Devuelve un rango que abarca todos los renglones OCR detectados en la hoja actual. */
  fun selectAllLinesRange(orderedLines: List<DetectedPdfTextLine>): OcrFragmentSelection? {
    if (orderedLines.isEmpty()) return null
    val lastIdx = orderedLines.lastIndex
    return OcrFragmentSelection(
      start = OcrTextAnchor(lineIndex = 0, charIndex = 0),
      end = OcrTextAnchor(lineIndex = lastIdx, charIndex = orderedLines[lastIdx].text.length),
    )
  }

  /**
   * Expande la selección actual al párrafo contiguo más cercano usando la agrupación de
   * `DetectedPdfParagraph`; si no hay coincidencia exacta, une renglones con salto vertical suave.
   */
  fun expandSelectionToParagraph(
    orderedLines: List<DetectedPdfTextLine>,
    paragraphs: List<DetectedPdfParagraph>,
    selection: OcrFragmentSelection?,
  ): OcrFragmentSelection? {
    val norm = normalizeSelection(selection, orderedLines) ?: return null
    val midIdx = ((norm.start.lineIndex + norm.end.lineIndex) / 2).coerceIn(0, orderedLines.lastIndex)
    val anchorLine = orderedLines[midIdx]
    val matchingPara = paragraphs.firstOrNull { p ->
      val centerY = anchorLine.yNorm + anchorLine.heightNorm * 0.5f
      centerY in (p.yNorm - 0.008f)..(p.yNorm + p.heightNorm + 0.008f)
    }
    if (matchingPara != null) {
      val indices = orderedLines.indices.filter { idx ->
        val ln = orderedLines[idx]
        val cy = ln.yNorm + ln.heightNorm * 0.5f
        cy in (matchingPara.yNorm - 0.008f)..(matchingPara.yNorm + matchingPara.heightNorm + 0.008f)
      }
      if (indices.isNotEmpty()) {
        val first = indices.first()
        val last = indices.last()
        return OcrFragmentSelection(
          start = OcrTextAnchor(first, 0),
          end = OcrTextAnchor(last, orderedLines[last].text.length),
        )
      }
    }
    var startIdx = norm.start.lineIndex
    while (startIdx > 0) {
      val gap = orderedLines[startIdx].yNorm - (orderedLines[startIdx - 1].yNorm + orderedLines[startIdx - 1].heightNorm)
      if (gap <= orderedLines[startIdx].heightNorm * 1.4f) startIdx-- else break
    }
    var endIdx = norm.end.lineIndex
    while (endIdx < orderedLines.lastIndex) {
      val gap = orderedLines[endIdx + 1].yNorm - (orderedLines[endIdx].yNorm + orderedLines[endIdx].heightNorm)
      if (gap <= orderedLines[endIdx].heightNorm * 1.4f) endIdx++ else break
    }
    return OcrFragmentSelection(
      start = OcrTextAnchor(startIdx, 0),
      end = OcrTextAnchor(endIdx, orderedLines[endIdx].text.length),
    )
  }

  /** Ajusta una posición de carácter al límite de palabra más cercano para selección rápida en móvil. */
  fun snapAnchorToWordBoundary(
    line: DetectedPdfTextLine,
    charIndex: Int,
    isEndHandle: Boolean,
  ): Int {
    val text = line.text
    if (text.isEmpty()) return 0
    val clamped = charIndex.coerceIn(0, text.length)
    if (clamped == 0 || clamped == text.length) return clamped
    if (text[clamped].isWhitespace()) return clamped
    if (isEndHandle) {
      var idx = clamped
      while (idx < text.length && !text[idx].isWhitespace()) idx++
      return idx
    }
    var idx = clamped
    while (idx > 0 && !text[idx - 1].isWhitespace()) idx--
    return idx
  }
}
