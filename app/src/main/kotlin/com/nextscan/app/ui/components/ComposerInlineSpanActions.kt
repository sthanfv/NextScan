package com.nextscan.app.ui.components

import androidx.compose.ui.text.TextRange
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.TextSpanStyleEngine
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Utilidades puras para aplicar negrita, cursiva y color en la barra de formato inline:
 * - Si [selection] tiene un tramo activo (`!collapsed`), modifica únicamente ese rango en `richSpans`.
 * - Si el cursor está colapsado, actualiza el estilo base completo de la caja.
 */
internal object ComposerInlineSpanActions {
  /** Indica si la selección actual cubre al menos un carácter dentro del texto de [layer]. */
  fun hasActiveRange(layer: PageComposerLayer.TextBox, selection: TextRange): Boolean {
    if (selection.collapsed || layer.text.isEmpty()) return false
    val s = selection.min.coerceIn(0, layer.text.length)
    val e = selection.max.coerceIn(0, layer.text.length)
    return e > s
  }

  /** Cantidad de caracteres seleccionados en [selection] acotados al texto actual. */
  fun selectedCharCount(layer: PageComposerLayer.TextBox, selection: TextRange): Int {
    if (!hasActiveRange(layer, selection)) return 0
    return selection.max.coerceIn(0, layer.text.length) - selection.min.coerceIn(0, layer.text.length)
  }

  /** Estado visual efectivo de negrita para el rango activo o la caja completa. */
  fun isEffectiveBold(layer: PageComposerLayer.TextBox, selection: TextRange): Boolean =
    if (hasActiveRange(layer, selection)) {
      TextSpanStyleEngine.isRangeBold(
        layer.text, layer.richSpans, selection.min, selection.max, layer.isBold, layer.isItalic, layer.textRgb,
      )
    } else {
      layer.isBold
    }

  /** Estado visual efectivo de cursiva para el rango activo o la caja completa. */
  fun isEffectiveItalic(layer: PageComposerLayer.TextBox, selection: TextRange): Boolean =
    if (hasActiveRange(layer, selection)) {
      TextSpanStyleEngine.isRangeItalic(
        layer.text, layer.richSpans, selection.min, selection.max, layer.isBold, layer.isItalic, layer.textRgb,
      )
    } else {
      layer.isItalic
    }

  /** Color RGB efectivo al inicio del rango activo o del cuadro completo. */
  fun effectiveRgb(layer: PageComposerLayer.TextBox, selection: TextRange): Int =
    if (hasActiveRange(layer, selection)) {
      TextSpanStyleEngine.effectiveRangeRgb(
        layer.text, layer.richSpans, selection.min, selection.max, layer.isBold, layer.isItalic, layer.textRgb,
      )
    } else {
      layer.textRgb
    }

  /** Alterna negrita solo en el rango seleccionado o en toda la caja si el cursor está colapsado. */
  fun toggleBold(layer: PageComposerLayer.TextBox, selection: TextRange): PageComposerLayer.TextBox {
    if (!hasActiveRange(layer, selection)) {
      val nextBold = !layer.isBold
      val norm = TextSpanStyleEngine.normalizeSpans(layer.text.length, layer.richSpans, nextBold, layer.isItalic, layer.textRgb)
      return autoFitTextBoxToContent(layer.copy(isBold = nextBold, richSpans = norm))
    }
    val nextBold = !isEffectiveBold(layer, selection)
    val nextSpans =
      TextSpanStyleEngine.applyStyleToRange(
        textLength = layer.text.length,
        currentSpans = layer.richSpans,
        rangeStart = selection.min,
        rangeEnd = selection.max,
        baseBold = layer.isBold,
        baseItalic = layer.isItalic,
        baseRgb = layer.textRgb,
        setBold = nextBold,
      )
    return autoFitTextBoxToContent(layer.copy(richSpans = nextSpans))
  }

  /** Alterna cursiva solo en el rango seleccionado o en toda la caja si el cursor está colapsado. */
  fun toggleItalic(layer: PageComposerLayer.TextBox, selection: TextRange): PageComposerLayer.TextBox {
    if (!hasActiveRange(layer, selection)) {
      val nextItalic = !layer.isItalic
      val norm = TextSpanStyleEngine.normalizeSpans(layer.text.length, layer.richSpans, layer.isBold, nextItalic, layer.textRgb)
      return layer.copy(isItalic = nextItalic, richSpans = norm)
    }
    val nextItalic = !isEffectiveItalic(layer, selection)
    val nextSpans =
      TextSpanStyleEngine.applyStyleToRange(
        textLength = layer.text.length,
        currentSpans = layer.richSpans,
        rangeStart = selection.min,
        rangeEnd = selection.max,
        baseBold = layer.isBold,
        baseItalic = layer.isItalic,
        baseRgb = layer.textRgb,
        setItalic = nextItalic,
      )
    return layer.copy(richSpans = nextSpans)
  }

  /** Aplica color RGB solo al rango seleccionado o a toda la caja si el cursor está colapsado. */
  fun applyTextRgb(layer: PageComposerLayer.TextBox, selection: TextRange, rgb: Int): PageComposerLayer.TextBox {
    val safeRgb = rgb and 0xFFFFFF
    if (!hasActiveRange(layer, selection)) {
      val norm = TextSpanStyleEngine.normalizeSpans(layer.text.length, layer.richSpans, layer.isBold, layer.isItalic, safeRgb)
      return layer.copy(textRgb = safeRgb, richSpans = norm)
    }
    val nextSpans =
      TextSpanStyleEngine.applyStyleToRange(
        textLength = layer.text.length,
        currentSpans = layer.richSpans,
        rangeStart = selection.min,
        rangeEnd = selection.max,
        baseBold = layer.isBold,
        baseItalic = layer.isItalic,
        baseRgb = layer.textRgb,
        setRgb = safeRgb,
      )
    return layer.copy(richSpans = nextSpans)
  }

  /** Escala tipográfica efectiva del rango seleccionado (`1.0f` cuando no hay escala personalizada). */
  fun effectiveFontScale(layer: PageComposerLayer.TextBox, selection: TextRange): Float =
    if (hasActiveRange(layer, selection)) {
      TextSpanStyleEngine.effectiveRangeFontScale(
        layer.text, layer.richSpans, selection.min, selection.max, layer.isBold, layer.isItalic, layer.textRgb,
      )
    } else {
      1.0f
    }

  /**
   * Ajusta la escala relativa únicamente sobre el fragmento seleccionado en pasos limpios (`±10 %`)
   * dentro de `70 % .. 200 %`, reajustando automáticamente el alto de la caja si crece el texto.
   */
  fun stepFontScale(
    layer: PageComposerLayer.TextBox,
    selection: TextRange,
    delta: Float,
  ): PageComposerLayer.TextBox {
    if (!hasActiveRange(layer, selection)) return layer
    val current = effectiveFontScale(layer, selection)
    val nextRaw = (((current + delta) * 10f).roundToInt() / 10f).coerceIn(MIN_QUICK_SCALE, MAX_QUICK_SCALE)
    val nextSpans =
      TextSpanStyleEngine.applyStyleToRange(
        textLength = layer.text.length,
        currentSpans = layer.richSpans,
        rangeStart = selection.min,
        rangeEnd = selection.max,
        baseBold = layer.isBold,
        baseItalic = layer.isItalic,
        baseRgb = layer.textRgb,
        setFontScale = nextRaw,
      )
    return autoFitTextBoxToContent(layer.copy(richSpans = nextSpans))
  }

  /** Restablece la escala del fragmento seleccionado al tamaño normal (`100 %`). */
  fun resetFontScale(layer: PageComposerLayer.TextBox, selection: TextRange): PageComposerLayer.TextBox {
    if (!hasActiveRange(layer, selection)) return layer
    val nextSpans =
      TextSpanStyleEngine.applyStyleToRange(
        textLength = layer.text.length,
        currentSpans = layer.richSpans,
        rangeStart = selection.min,
        rangeEnd = selection.max,
        baseBold = layer.isBold,
        baseItalic = layer.isItalic,
        baseRgb = layer.textRgb,
        setFontScale = 1.0f,
      )
    return autoFitTextBoxToContent(layer.copy(richSpans = nextSpans))
  }

  /**
   * Rota mayúsculas/minúsculas (`MAYÚSCULAS → minúsculas → Tipo Título → MAYÚSCULAS`) únicamente
   * sobre el fragmento seleccionado (o en toda la caja si el cursor está colapsado), preservando
   * los tramos `richSpans` y devolviendo el rango seleccionado actualizado.
   */
  fun cycleCase(layer: PageComposerLayer.TextBox, selection: TextRange): Pair<PageComposerLayer.TextBox, TextRange> {
    if (layer.text.isEmpty()) return layer to selection
    if (!hasActiveRange(layer, selection)) {
      val nextText = cycleSpanishCase(layer.text)
      val nextSpans =
        if (nextText.length == layer.text.length) {
          layer.richSpans
        } else {
          TextSpanStyleEngine.adjustSpansForTextEdit(
            layer.text, nextText, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb,
          )
        }
      return autoFitTextBoxToContent(layer.copy(text = nextText, richSpans = nextSpans)) to selection
    }
    val s = selection.min.coerceIn(0, layer.text.length)
    val e = selection.max.coerceIn(0, layer.text.length)
    val sub = layer.text.substring(s, e)
    val transformed = cycleSpanishCase(sub)
    val nextText = layer.text.substring(0, s) + transformed + layer.text.substring(e)
    val nextSpans =
      if (transformed.length == sub.length) {
        layer.richSpans
      } else {
        TextSpanStyleEngine.adjustSpansForTextEdit(
          layer.text, nextText, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb,
        )
      }
    val nextSel = TextRange(s, (s + transformed.length).coerceIn(0, nextText.length))
    return autoFitTextBoxToContent(layer.copy(text = nextText, richSpans = nextSpans)) to nextSel
  }

  private fun cycleSpanishCase(input: String): String {
    if (input.isBlank()) return input
    val es = Locale.forLanguageTag("es-ES")
    val upper = input.uppercase(es)
    val lower = input.lowercase(es)
    return when {
      input == upper -> lower
      input == lower -> toSpanishTitleCase(lower, es)
      else -> upper
    }
  }

  private fun toSpanishTitleCase(lowerText: String, locale: Locale): String {
    val sb = StringBuilder(lowerText.length)
    var capNext = true
    for (ch in lowerText) {
      if (ch.isLetterOrDigit()) {
        sb.append(if (capNext) ch.titlecaseChar() else ch)
        capNext = false
      } else {
        sb.append(ch)
        capNext = ch.isWhitespace() || ch in "-_/(\"«¿¡"
      }
    }
    return sb.toString().ifEmpty { lowerText.uppercase(locale) }
  }

  const val MIN_QUICK_SCALE = 0.70f
  const val MAX_QUICK_SCALE = 2.00f
  const val QUICK_SCALE_STEP = 0.10f
}
