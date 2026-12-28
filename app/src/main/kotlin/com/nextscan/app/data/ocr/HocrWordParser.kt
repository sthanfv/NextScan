package com.nextscan.app.data.ocr

import com.nextscan.app.domain.model.OcrWordBoxSpec

/**
 * Analizador de salidas hOCR de Tesseract (`ocrx_word` + `bbox x0 y0 x1 y1`) hacia cajas
 * normalizadas `[0..1]` listas para incrustarse como capa de texto invisible `3 Tr` en PDF.
 */
object HocrWordParser {

  private val WORD_SPAN_REGEX =
    Regex(
      """<span[^>]*class=['"][^'"]*ocrx_word[^'"]*['"][^>]*title=['"][^'"]*bbox\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)[^'"]*['"][^>]*>(.*?)</span>""",
      setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

  private val HTML_TAG_REGEX = Regex("<[^>]+>")

  /**
   * Extrae palabras con sus coordenadas normalizadas desde una cadena hOCR HTML.
   * Filtra tokens vacíos o cajas degeneradas para mantener la capa PDF limpia y compacta.
   */
  fun parseHocrWords(hocrHtml: String, imageWidthPx: Int, imageHeightPx: Int): List<OcrWordBoxSpec> {
    if (hocrHtml.isBlank() || imageWidthPx <= 0 || imageHeightPx <= 0) return emptyList()
    val w = imageWidthPx.toFloat()
    val h = imageHeightPx.toFloat()
    val out = ArrayList<OcrWordBoxSpec>(64)

    for (match in WORD_SPAN_REGEX.findAll(hocrHtml)) {
      val x0 = match.groupValues[1].toIntOrNull() ?: continue
      val y0 = match.groupValues[2].toIntOrNull() ?: continue
      val x1 = match.groupValues[3].toIntOrNull() ?: continue
      val y1 = match.groupValues[4].toIntOrNull() ?: continue
      val rawInner = match.groupValues[5]
      val decoded = decodeHtmlEntities(HTML_TAG_REGEX.replace(rawInner, "")).trim()
      if (decoded.isEmpty() || x1 <= x0 || y1 <= y0) continue

      val xNorm = (x0 / w).coerceIn(0f, 0.99f)
      val yNorm = (y0 / h).coerceIn(0f, 0.99f)
      val widthNorm = ((x1 - x0) / w).coerceIn(0.005f, 1f - xNorm)
      val heightNorm = ((y1 - y0) / h).coerceIn(0.005f, 1f - yNorm)
      out.add(
        OcrWordBoxSpec(
          xNorm = xNorm,
          yNorm = yNorm,
          widthNorm = widthNorm,
          heightNorm = heightNorm,
          text = decoded,
        ),
      )
    }
    return out
  }

  /**
   * Respaldo determinista cuando solo se dispone de texto plano OCR (sin hOCR): distribuye
   * las palabras línea por línea dentro de márgenes seguros para conservar la búsqueda en el PDF.
   */
  fun buildFallbackWordBoxesFromPlainText(plainText: String): List<OcrWordBoxSpec> {
    val lines = plainText.replace("\r\n", "\n").split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return emptyList()
    val maxLines = lines.size.coerceAtMost(70)
    val lineStep = (0.86f / maxLines.coerceAtLeast(1)).coerceIn(0.014f, 0.032f)
    val out = ArrayList<OcrWordBoxSpec>(lines.size * 6)

    for (lineIdx in 0 until maxLines) {
      val words = lines[lineIdx].split(Regex("\\s+")).filter { it.isNotEmpty() }
      if (words.isEmpty()) continue
      val y = (0.06f + lineIdx * lineStep).coerceAtMost(0.95f)
      val totalChars = words.sumOf { it.length + 1 }.coerceAtLeast(1).toFloat()
      var cursorX = 0.06f
      for (word in words) {
        val wNorm = ((word.length / totalChars) * 0.86f).coerceIn(0.015f, 0.40f)
        if (cursorX + wNorm > 0.96f) break
        out.add(
          OcrWordBoxSpec(
            xNorm = cursorX,
            yNorm = y,
            widthNorm = wNorm,
            heightNorm = (lineStep * 0.78f).coerceIn(0.010f, 0.028f),
            text = word,
          ),
        )
        cursorX += wNorm + 0.012f
      }
    }
    return out
  }

  private fun decodeHtmlEntities(input: String): String =
    input
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&apos;", "'")
      .replace("&nbsp;", " ")
}
