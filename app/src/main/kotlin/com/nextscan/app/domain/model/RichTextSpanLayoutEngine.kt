package com.nextscan.app.domain.model

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Motor puro de ajuste de líneas (word-wrap) y serialización compacta JNI para texto multi-estilo.
 * Separado de [RichTextSpanModels] para mantener cohesión y tamaño reducido por archivo.
 */
internal object RichTextSpanLayoutEngine {

  /** Envuelve segmentos estilizados respetando saltos explícitos y el ancho máximo medido en puntos. */
  fun wrapStyledRuns(
    runs: List<StyledTextRun>,
    maxWidthPt: Float,
    measureToken: (text: String, isBold: Boolean, isItalic: Boolean, fontScale: Float) -> Float,
  ): List<List<StyledTextRun>> {
    if (runs.isEmpty()) return listOf(emptyList())
    val paragraphs = splitRunsByNewline(runs)
    val result = mutableListOf<List<StyledTextRun>>()
    val safeMaxW = maxWidthPt.coerceAtLeast(16f)
    for (paragraph in paragraphs) {
      if (paragraph.isEmpty()) {
        result += emptyList<StyledTextRun>()
        continue
      }
      val words = tokenizeParagraphRuns(paragraph)
      var currentLine = mutableListOf<StyledTextRun>()
      var currentW = 0f
      for (word in words) {
        val wordW = word.sumOf { measureToken(it.text, it.isBold, it.isItalic, it.fontScale).toDouble() }.toFloat()
        val isSpaceOnly = word.all { it.text.isBlank() }
        if (currentLine.isEmpty()) {
          if (!isSpaceOnly) {
            currentLine.addAll(word)
            currentW = wordW
          }
        } else if (currentW + wordW <= safeMaxW || isSpaceOnly) {
          currentLine.addAll(word)
          currentW += wordW
        } else {
          result += trimTrailingSpaceRuns(mergeAdjacentRuns(currentLine))
          currentLine = mutableListOf()
          currentW = 0f
          if (!isSpaceOnly) {
            currentLine.addAll(word)
            currentW = wordW
          }
        }
      }
      if (currentLine.isNotEmpty()) {
        result += trimTrailingSpaceRuns(mergeAdjacentRuns(currentLine))
      }
    }
    return result.ifEmpty { listOf(emptyList()) }
  }

  /** Serializa los tramos a JSON compacto para interop JNI con el núcleo Rust. */
  fun encodeCompactJson(spans: List<TextSpanStyle>, maxSpans: Int): String {
    if (spans.isEmpty()) return "[]"
    val arr = JSONArray()
    spans.take(maxSpans).forEach { span ->
      val obj = JSONObject().put("s", span.start).put("e", span.end)
      span.isBold?.let { obj.put("b", it) }
      span.isItalic?.let { obj.put("i", it) }
      span.textRgb?.let { obj.put("c", it and 0xFFFFFF) }
      TextSpanStyleEngine.sanitizeFontScale(span.fontScale)?.let { safeScale ->
        obj.put("sc", kotlin.math.round(safeScale * 100.0) / 100.0)
      }
      arr.put(obj)
    }
    return arr.toString()
  }

  private fun splitRunsByNewline(runs: List<StyledTextRun>): List<List<StyledTextRun>> {
    val paragraphs = mutableListOf<MutableList<StyledTextRun>>()
    var current = mutableListOf<StyledTextRun>()
    for (run in runs) {
      val normalized = run.text.replace("\r\n", "\n").replace('\r', '\n')
      val parts = normalized.split('\n')
      parts.forEachIndexed { idx, part ->
        if (part.isNotEmpty()) current += run.copy(text = part)
        if (idx < parts.lastIndex) {
          paragraphs += current
          current = mutableListOf()
        }
      }
    }
    paragraphs += current
    return paragraphs
  }

  private fun tokenizeParagraphRuns(paragraph: List<StyledTextRun>): List<List<StyledTextRun>> {
    val tokens = mutableListOf<List<StyledTextRun>>()
    var currentWord = mutableListOf<StyledTextRun>()
    var currentBlank: Boolean? = null
    for (run in paragraph) {
      var idx = 0
      while (idx < run.text.length) {
        val isSpace = run.text[idx] == ' ' || run.text[idx] == '\t'
        var end = idx + 1
        while (end < run.text.length && (run.text[end] == ' ' || run.text[end] == '\t') == isSpace) {
          end++
        }
        val chunk = run.copy(text = run.text.substring(idx, end).replace('\t', ' '))
        if (currentBlank != null && currentBlank != isSpace && currentWord.isNotEmpty()) {
          tokens += currentWord
          currentWord = mutableListOf()
        }
        currentBlank = isSpace
        currentWord += chunk
        idx = end
      }
    }
    if (currentWord.isNotEmpty()) tokens += currentWord
    return tokens
  }

  private fun mergeAdjacentRuns(runs: List<StyledTextRun>): List<StyledTextRun> {
    val out = mutableListOf<StyledTextRun>()
    for (run in runs) {
      if (run.text.isEmpty()) continue
      val prev = out.lastOrNull()
      val sameStyle =
        prev != null &&
          prev.isBold == run.isBold &&
          prev.isItalic == run.isItalic &&
          prev.textRgb == run.textRgb &&
          abs(prev.fontScale - run.fontScale) < 0.01f
      if (sameStyle) {
        out[out.lastIndex] = prev.copy(text = prev.text + run.text)
      } else {
        out += run
      }
    }
    return out
  }

  private fun trimTrailingSpaceRuns(runs: List<StyledTextRun>): List<StyledTextRun> {
    val out = runs.toMutableList()
    while (out.isNotEmpty()) {
      val last = out.last()
      val trimmed = last.text.trimEnd(' ')
      if (trimmed.isEmpty()) {
        out.removeAt(out.lastIndex)
      } else {
        if (trimmed.length != last.text.length) out[out.lastIndex] = last.copy(text = trimmed)
        break
      }
    }
    return out
  }
}
