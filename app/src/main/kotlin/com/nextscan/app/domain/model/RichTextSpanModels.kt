package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Tramo de estilo parcial aplicado a un intervalo [start, end) dentro de un [PageComposerLayer.TextBox].
 *
 * Permite aplicar negrita, cursiva, color o escala relativa (`fontScale`) a un subconjunto de
 * caracteres sin crear resaltadores de fondo ni dividir el párrafo en múltiples cajas.
 */
@Immutable
data class TextSpanStyle(
    val start: Int,
    val end: Int,
    val isBold: Boolean? = null,
    val isItalic: Boolean? = null,
    val textRgb: Int? = null,
    val fontScale: Float? = null,
)

/**
 * Segmento contiguo de texto con estilo ya resuelto respecto al estilo base del cuadro.
 */
@Immutable
data class StyledTextRun(
    val text: String,
    val isBold: Boolean,
    val isItalic: Boolean,
    val textRgb: Int,
    val fontScale: Float = 1.0f,
)

/**
 * Motor puro y determinista para gestionar estilos parciales por rango en párrafos editables.
 *
 * Garantiza intervalos ordenados, disjuntos, acotados a [0, text.length] y sincronizados al
 * editar texto, renderizar en Compose o exportar vectores PDF (Kotlin y Rust).
 */
object TextSpanStyleEngine {
    const val MAX_SPANS_PER_BOX = 512
    const val MIN_FONT_SCALE = 0.65f
    const val MAX_FONT_SCALE = 2.20f

    private data class ResolvedStyle(
        val isBold: Boolean,
        val isItalic: Boolean,
        val textRgb: Int,
        val fontScale: Float,
    )

    /** Normaliza una escala parcial (`null` si es inválida o prácticamente `1.0×`). */
    fun sanitizeFontScale(scale: Float?): Float? {
        if (scale == null || !scale.isFinite()) return null
        val clamped = scale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
        return if (abs(clamped - 1.0f) < 0.02f) null else (clamped * 100f).roundToInt() / 100f
    }

    /** Normaliza, recorta, divide y fusiona tramos de estilo para que sean disjuntos y mínimos. */
    fun normalizeSpans(
        textLength: Int,
        spans: List<TextSpanStyle>,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): List<TextSpanStyle> {
        if (textLength <= 0 || spans.isEmpty()) return emptyList()
        val safeBaseRgb = baseRgb and 0xFFFFFF
        val boundaries = sortedSetOf(0, textLength)
        val valid = spans.take(MAX_SPANS_PER_BOX).mapNotNull { span ->
            val s = span.start.coerceIn(0, textLength)
            val e = span.end.coerceIn(0, textLength)
            if (e <= s) {
                null
            } else {
                boundaries += s
                boundaries += e
                span.copy(
                    start = s,
                    end = e,
                    textRgb = span.textRgb?.and(0xFFFFFF),
                    fontScale = span.fontScale?.let { if (it.isFinite()) it.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE) else null },
                )
            }
        }
        if (valid.isEmpty()) return emptyList()
        val pts = boundaries.toList()
        val merged = mutableListOf<TextSpanStyle>()
        for (i in 0 until pts.size - 1) {
            val segStart = pts[i]
            val segEnd = pts[i + 1]
            if (segEnd <= segStart) continue
            var bold = baseBold
            var italic = baseItalic
            var rgb = safeBaseRgb
            var scale = 1.0f
            for (span in valid) {
                if (span.start <= segStart && span.end >= segEnd) {
                    span.isBold?.let { bold = it }
                    span.isItalic?.let { italic = it }
                    span.textRgb?.let { rgb = it }
                    span.fontScale?.let { scale = it }
                }
            }
            val diffBold = bold.takeIf { it != baseBold }
            val diffItalic = italic.takeIf { it != baseItalic }
            val diffRgb = rgb.takeIf { it != safeBaseRgb }
            val diffScale = sanitizeFontScale(scale)
            if (diffBold == null && diffItalic == null && diffRgb == null && diffScale == null) continue
            val prev = merged.lastOrNull()
            val sameScale = (prev?.fontScale == null && diffScale == null) ||
                (prev?.fontScale != null && diffScale != null && abs(prev.fontScale - diffScale) < 0.01f)
            val sameStyle = prev != null && prev.isBold == diffBold && prev.isItalic == diffItalic && prev.textRgb == diffRgb && sameScale
            if (sameStyle && prev.end == segStart) {
                merged[merged.lastIndex] = merged.last().copy(end = segEnd)
            } else if (merged.size < MAX_SPANS_PER_BOX) {
                merged += TextSpanStyle(segStart, segEnd, diffBold, diffItalic, diffRgb, diffScale)
            }
        }
        return merged
    }

    /** Aplica un cambio parcial de estilo sobre [rangeStart, rangeEnd) preservando el resto del texto. */
    fun applyStyleToRange(
        textLength: Int,
        currentSpans: List<TextSpanStyle>,
        rangeStart: Int,
        rangeEnd: Int,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
        setBold: Boolean? = null,
        setItalic: Boolean? = null,
        setRgb: Int? = null,
        setFontScale: Float? = null,
    ): List<TextSpanStyle> {
        if (textLength <= 0) return emptyList()
        val s = minOf(rangeStart, rangeEnd).coerceIn(0, textLength)
        val e = maxOf(rangeStart, rangeEnd).coerceIn(0, textLength)
        if (e <= s) return normalizeSpans(textLength, currentSpans, baseBold, baseItalic, baseRgb)
        val safeScale = setFontScale?.let { if (it.isFinite()) it.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE) else null }
        val combined = currentSpans + TextSpanStyle(
            start = s,
            end = e,
            isBold = setBold,
            isItalic = setItalic,
            textRgb = setRgb?.and(0xFFFFFF),
            fontScale = safeScale,
        )
        return normalizeSpans(textLength, combined, baseBold, baseItalic, baseRgb)
    }

    /** Indica si todos los caracteres no vacíos del rango [rangeStart, rangeEnd) están en negrita. */
    fun isRangeBold(
        text: String,
        spans: List<TextSpanStyle>,
        rangeStart: Int,
        rangeEnd: Int,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): Boolean {
        val slice = resolveRangeStyles(text, spans, rangeStart, rangeEnd, baseBold, baseItalic, baseRgb)
        return slice.isNotEmpty() && slice.all { it.isBold }
    }

    /** Indica si todos los caracteres del rango [rangeStart, rangeEnd) están en cursiva. */
    fun isRangeItalic(
        text: String,
        spans: List<TextSpanStyle>,
        rangeStart: Int,
        rangeEnd: Int,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): Boolean {
        val slice = resolveRangeStyles(text, spans, rangeStart, rangeEnd, baseBold, baseItalic, baseRgb)
        return slice.isNotEmpty() && slice.all { it.isItalic }
    }

    /** Devuelve el color RGB predominante al inicio del rango [rangeStart, rangeEnd). */
    fun effectiveRangeRgb(
        text: String,
        spans: List<TextSpanStyle>,
        rangeStart: Int,
        rangeEnd: Int,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): Int {
        val slice = resolveRangeStyles(text, spans, rangeStart, rangeEnd, baseBold, baseItalic, baseRgb)
        return slice.firstOrNull()?.textRgb ?: (baseRgb and 0xFFFFFF)
    }

    /** Devuelve la escala tipográfica efectiva al inicio del rango [rangeStart, rangeEnd). */
    fun effectiveRangeFontScale(
        text: String,
        spans: List<TextSpanStyle>,
        rangeStart: Int,
        rangeEnd: Int,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): Float {
        val slice = resolveRangeStyles(text, spans, rangeStart, rangeEnd, baseBold, baseItalic, baseRgb)
        return slice.firstOrNull()?.fontScale ?: 1.0f
    }

    /** Ajusta los índices de los tramos tras una inserción, eliminación o reemplazo en el texto. */
    fun adjustSpansForTextEdit(
        oldText: String,
        newText: String,
        spans: List<TextSpanStyle>,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): List<TextSpanStyle> {
        if (spans.isEmpty() || newText.isEmpty()) return emptyList()
        if (oldText == newText) return normalizeSpans(newText.length, spans, baseBold, baseItalic, baseRgb)
        var prefix = 0
        val minLen = minOf(oldText.length, newText.length)
        while (prefix < minLen && oldText[prefix] == newText[prefix]) prefix++
        var oldSuffix = oldText.length
        var newSuffix = newText.length
        while (oldSuffix > prefix && newSuffix > prefix && oldText[oldSuffix - 1] == newText[newSuffix - 1]) {
            oldSuffix--
            newSuffix--
        }
        val delta = newSuffix - oldSuffix
        val adjusted = spans.mapNotNull { span ->
            val newStart = when {
                span.start <= prefix -> span.start
                span.start >= oldSuffix -> span.start + delta
                else -> prefix
            }
            val newEnd = when {
                span.end < prefix -> span.end
                span.end == prefix && oldSuffix == prefix && delta > 0 -> span.end + delta
                span.end <= oldSuffix -> prefix
                else -> span.end + delta
            }
            val clampedStart = newStart.coerceIn(0, newText.length)
            val clampedEnd = newEnd.coerceIn(0, newText.length)
            if (clampedEnd > clampedStart) span.copy(start = clampedStart, end = clampedEnd) else null
        }
        return normalizeSpans(newText.length, adjusted, baseBold, baseItalic, baseRgb)
    }

    /**
     * Construye el [AnnotatedString] de Compose con estilos por rango para vista previa y edición.
     * Cuando se provee [baseFontSp], aplica proporcionalmente `fontScale` sobre cada tramo.
     */
    fun toAnnotatedString(
        text: String,
        spans: List<TextSpanStyle>,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
        baseFontSp: Float? = null,
    ): AnnotatedString {
        if (text.isEmpty()) return AnnotatedString("")
        val normalized = normalizeSpans(text.length, spans, baseBold, baseItalic, baseRgb)
        if (normalized.isEmpty()) return AnnotatedString(text)
        return buildAnnotatedString {
            append(text)
            normalized.forEach { span ->
                val scaledSize =
                    if (span.fontScale != null && baseFontSp != null && baseFontSp > 0f) {
                        (baseFontSp * span.fontScale).coerceIn(5f, 180f).sp
                    } else {
                        TextUnit.Unspecified
                    }
                addStyle(
                    style = SpanStyle(
                        fontWeight = span.isBold?.let { if (it) FontWeight.Bold else FontWeight.Normal },
                        fontStyle = span.isItalic?.let { if (it) FontStyle.Italic else FontStyle.Normal },
                        color = span.textRgb?.let { Color(0xFF000000.toInt() or (it and 0xFFFFFF)) } ?: Color.Unspecified,
                        fontSize = scaledSize,
                    ),
                    start = span.start,
                    end = span.end,
                )
            }
        }
    }

    /** Divide el texto completo en segmentos contiguos con su estilo final completamente resuelto. */
    fun resolveStyledRuns(
        text: String,
        spans: List<TextSpanStyle>,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): List<StyledTextRun> {
        if (text.isEmpty()) return emptyList()
        val safeBaseRgb = baseRgb and 0xFFFFFF
        val normalized = normalizeSpans(text.length, spans, baseBold, baseItalic, safeBaseRgb)
        if (normalized.isEmpty()) {
            return listOf(StyledTextRun(text, baseBold, baseItalic, safeBaseRgb, 1.0f))
        }
        val runs = mutableListOf<StyledTextRun>()
        var cursor = 0
        for (span in normalized) {
            if (span.start > cursor) {
                runs += StyledTextRun(text.substring(cursor, span.start), baseBold, baseItalic, safeBaseRgb, 1.0f)
            }
            runs += StyledTextRun(
                text = text.substring(span.start, span.end),
                isBold = span.isBold ?: baseBold,
                isItalic = span.isItalic ?: baseItalic,
                textRgb = span.textRgb ?: safeBaseRgb,
                fontScale = span.fontScale ?: 1.0f,
            )
            cursor = span.end
        }
        if (cursor < text.length) {
            runs += StyledTextRun(text.substring(cursor), baseBold, baseItalic, safeBaseRgb, 1.0f)
        }
        return runs
    }

    /** Envuelve el texto estilizado respetando saltos explícitos y ancho máximo medido. */
    fun wrapStyledLines(
        text: String,
        spans: List<TextSpanStyle>,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
        maxWidthPt: Float,
        measureToken: (text: String, isBold: Boolean, isItalic: Boolean) -> Float,
    ): List<List<StyledTextRun>> =
        RichTextSpanLayoutEngine.wrapStyledRuns(
            runs = resolveStyledRuns(text, spans, baseBold, baseItalic, baseRgb),
            maxWidthPt = maxWidthPt,
            measureToken = { seg, bold, italic, _ -> measureToken(seg, bold, italic) },
        )

    /** Envuelve el texto estilizado midiendo cada segmento con su escala relativa (`fontScale`). */
    fun wrapStyledLinesScaled(
        text: String,
        spans: List<TextSpanStyle>,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
        maxWidthPt: Float,
        measureToken: (text: String, isBold: Boolean, isItalic: Boolean, fontScale: Float) -> Float,
    ): List<List<StyledTextRun>> =
        RichTextSpanLayoutEngine.wrapStyledRuns(
            runs = resolveStyledRuns(text, spans, baseBold, baseItalic, baseRgb),
            maxWidthPt = maxWidthPt,
            measureToken = measureToken,
        )

    /** Serializa los tramos a JSON compacto para interop JNI con el núcleo Rust. */
    fun encodeSpansCompactJson(spans: List<TextSpanStyle>): String =
        RichTextSpanLayoutEngine.encodeCompactJson(spans, MAX_SPANS_PER_BOX)

    private fun resolveRangeStyles(
        text: String,
        spans: List<TextSpanStyle>,
        rangeStart: Int,
        rangeEnd: Int,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseRgb: Int,
    ): List<ResolvedStyle> {
        if (text.isEmpty()) return emptyList()
        val s = minOf(rangeStart, rangeEnd).coerceIn(0, text.length)
        val e = maxOf(rangeStart, rangeEnd).coerceIn(0, text.length)
        if (e <= s) return emptyList()
        val runs = resolveStyledRuns(text, spans, baseBold, baseItalic, baseRgb)
        val styles = mutableListOf<ResolvedStyle>()
        var pos = 0
        for (run in runs) {
            val runEnd = pos + run.text.length
            if (runEnd > s && pos < e) styles += ResolvedStyle(run.isBold, run.isItalic, run.textRgb, run.fontScale)
            pos = runEnd
        }
        return styles
    }
}
