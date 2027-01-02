package com.nextscan.app.ui.components

import androidx.compose.ui.text.TextRange
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.TextSpanStyleEngine

/** Resultado de separar una palabra o frase seleccionada en su propia caja independiente. */
internal data class ExtractedTextSplitResult(
  val updatedOriginal: PageComposerLayer.TextBox,
  val extractedBox: PageComposerLayer.TextBox,
)

/** Indica si la selección actual puede extraerse como caja independiente dejando texto útil atrás. */
internal fun canExtractSelectionToTextBox(
  layer: PageComposerLayer.TextBox,
  selection: TextRange,
): Boolean {
  if (selection.collapsed || layer.text.isEmpty()) return false
  val s = selection.min.coerceIn(0, layer.text.length)
  val e = selection.max.coerceIn(0, layer.text.length)
  if (e <= s) return false
  val selected = layer.text.substring(s, e).trim()
  if (selected.isEmpty()) return false
  val remaining = (layer.text.substring(0, s) + layer.text.substring(e)).trim()
  return remaining.isNotEmpty()
}

/**
 * Extrae el fragmento seleccionado dentro de [layer] a un nuevo [PageComposerLayer.TextBox] móvil
 * e independiente, preservando fuente, tamaño, alineación, estilos parciales (`richSpans`) y su
 * posición vertical estimada dentro de la hoja.
 */
internal fun extractSelectionToIndependentTextBox(
  layer: PageComposerLayer.TextBox,
  selection: TextRange,
): ExtractedTextSplitResult? {
  if (!canExtractSelectionToTextBox(layer, selection)) return null
  val rawStart = selection.min.coerceIn(0, layer.text.length)
  val rawEnd = selection.max.coerceIn(0, layer.text.length)

  var trimStart = rawStart
  while (trimStart < rawEnd && layer.text[trimStart].isWhitespace()) trimStart++
  var trimEnd = rawEnd
  while (trimEnd > trimStart && layer.text[trimEnd - 1].isWhitespace()) trimEnd--
  if (trimEnd <= trimStart) return null

  val extractedText = layer.text.substring(trimStart, trimEnd)
  val extractedSpans =
    TextSpanStyleEngine.normalizeSpans(
      textLength = extractedText.length,
      spans =
        layer.richSpans.mapNotNull { span ->
          val s = (span.start - trimStart).coerceIn(0, extractedText.length)
          val e = (span.end - trimStart).coerceIn(0, extractedText.length)
          if (e > s) span.copy(start = s, end = e) else null
        },
      baseBold = layer.isBold,
      baseItalic = layer.isItalic,
      baseRgb = layer.textRgb,
    )

  val rawRemaining = buildRemainingTextAfterCut(layer.text, rawStart, rawEnd)
  val remainingSpans =
    TextSpanStyleEngine.adjustSpansForTextEdit(
      oldText = layer.text,
      newText = rawRemaining,
      spans = layer.richSpans,
      baseBold = layer.isBold,
      baseItalic = layer.isItalic,
      baseRgb = layer.textRgb,
    )

  val totalLines = layer.text.count { it == '\n' } + 1
  val lineIndex = layer.text.substring(0, trimStart).count { it == '\n' }
  val verticalFrac = (lineIndex.toFloat() / totalLines.coerceAtLeast(1).toFloat()).coerceIn(0f, 0.92f)
  val estY = (layer.yNorm + layer.heightNorm * verticalFrac).coerceIn(0.02f, 0.88f)
  val isSingleLineExtract = !extractedText.contains('\n')
  val estWidth =
    if (isSingleLineExtract) {
      (extractedText.length * layer.fontSizePt * 0.00145f + 0.08f).coerceIn(0.18f, layer.widthNorm.coerceAtLeast(0.18f))
    } else {
      layer.widthNorm
    }
  val estX =
    if (layer.alignment == ComposerTextAlignment.CENTER) {
      (layer.xNorm + (layer.widthNorm - estWidth) * 0.5f).coerceIn(0.02f, (0.98f - estWidth).coerceAtLeast(0.02f))
    } else {
      layer.xNorm.coerceIn(0.02f, (0.98f - estWidth).coerceAtLeast(0.02f))
    }

  val updatedOriginal = autoFitTextBoxToContent(layer.copy(text = rawRemaining, richSpans = remainingSpans))
  val extractedBox =
    autoFitTextBoxToContent(
      PageComposerLayer.TextBox(
        xNorm = estX,
        yNorm = estY,
        widthNorm = estWidth,
        heightNorm = 0.045f,
        text = extractedText,
        fontId = layer.fontId,
        familyClass = layer.familyClass,
        fontSizePt = layer.fontSizePt,
        lineSpacingMult = layer.lineSpacingMult,
        charSpacingPt = layer.charSpacingPt,
        wordSpacingPt = layer.wordSpacingPt,
        textRgb = layer.textRgb,
        coverBackground = layer.coverBackground,
        coverRgb = layer.coverRgb,
        alignment = layer.alignment,
        isBold = layer.isBold,
        isItalic = layer.isItalic,
        richSpans = extractedSpans,
        originBounds = null,
      ),
    )
  return ExtractedTextSplitResult(updatedOriginal = updatedOriginal, extractedBox = extractedBox)
}

private fun buildRemainingTextAfterCut(text: String, rawStart: Int, rawEnd: Int): String {
  val before = text.substring(0, rawStart)
  val after = text.substring(rawEnd)
  val joined =
    when {
      before.endsWith(" ") && after.startsWith(" ") -> before + after.drop(1)
      before.endsWith("\n") && after.startsWith("\n") -> before + after.drop(1)
      else -> before + after
    }
  return joined.trim('\n')
}
