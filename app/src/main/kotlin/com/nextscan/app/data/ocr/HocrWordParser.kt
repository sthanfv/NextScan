package com.nextscan.app.data.ocr

import com.nextscan.app.domain.model.OcrWordBoxSpec

/**
 * Analizador de salidas hOCR de Tesseract (`ocrx_word` + `bbox x0 y0 x1 y1`) hacia cajas
 * normalizadas `[0..1]` listas para incrustarse como capa de texto invisible `3 Tr` en PDF.
 */
object HocrWordParser {

  private const val MAX_HOCR_CHARS = 2_000_000
  private const val MAX_PARSED_WORDS = 50_000

  private val CLASS_WORD_REGEX = Regex("""class\s*=\s*['"][^'"]*ocrx_word[^'"]*['"]""", RegexOption.IGNORE_CASE)
  private val BBOX_REGEX = Regex("""title\s*=\s*['"][^'"]*bbox\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)[^'"]*['"]""", RegexOption.IGNORE_CASE)
  private val HTML_TAG_REGEX = Regex("<[^>]+>")
  private val ENTITY_REGEX = Regex("""&(?:#x([0-9A-Fa-f]{1,6})|#(\d{1,7})|([A-Za-z]{2,8}));""")

  /**
   * Extrae palabras con sus coordenadas normalizadas desde una cadena hOCR HTML en tiempo lineal `O(n)`.
   * Acota tamaño de entrada/salida y decodifica entidades HTML en una única pasada sin doble desescape.
   */
  fun parseHocrWords(hocrHtml: String, imageWidthPx: Int, imageHeightPx: Int): List<OcrWordBoxSpec> {
    if (hocrHtml.isBlank() || imageWidthPx <= 0 || imageHeightPx <= 0) return emptyList()
    val bounded = if (hocrHtml.length > MAX_HOCR_CHARS) hocrHtml.substring(0, MAX_HOCR_CHARS) else hocrHtml
    val w = imageWidthPx.toFloat()
    val h = imageHeightPx.toFloat()
    val out = ArrayList<OcrWordBoxSpec>(64)

    var cursor = 0
    while (cursor < bounded.length && out.size < MAX_PARSED_WORDS) {
      val openStart = bounded.indexOf("<span", cursor, ignoreCase = true)
      if (openStart < 0) break
      val openEnd = bounded.indexOf('>', openStart + 5)
      if (openEnd < 0) break
      val closeStart = bounded.indexOf("</span>", openEnd + 1, ignoreCase = true)
      if (closeStart < 0) break
      cursor = closeStart + 7

      val openTag = bounded.substring(openStart, openEnd + 1)
      if (!CLASS_WORD_REGEX.containsMatchIn(openTag)) continue
      val bboxMatch = BBOX_REGEX.find(openTag) ?: continue
      val x0 = bboxMatch.groupValues[1].toIntOrNull() ?: continue
      val y0 = bboxMatch.groupValues[2].toIntOrNull() ?: continue
      val x1 = bboxMatch.groupValues[3].toIntOrNull() ?: continue
      val y1 = bboxMatch.groupValues[4].toIntOrNull() ?: continue
      val rawInner = bounded.substring(openEnd + 1, closeStart)
      val decoded = decodeHtmlEntities(HTML_TAG_REGEX.replace(rawInner, "")).trim()
      if (decoded.isEmpty() || x1 <= x0 || y1 <= y0) continue

      val xNorm = (x0 / w).coerceIn(0f, 0.99f)
      val yNorm = (y0 / h).coerceIn(0f, 0.99f)
      val widthNorm = ((x1 - x0) / w).coerceIn(0.005f, 1f - xNorm)
      val heightNorm = ((y1 - y0) / h).coerceIn(0.005f, 1f - yNorm)
      out.add(OcrWordBoxSpec(xNorm = xNorm, yNorm = yNorm, widthNorm = widthNorm, heightNorm = heightNorm, text = decoded))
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

  internal fun decodeHtmlEntities(input: String): String =
    ENTITY_REGEX.replace(input) { match ->
      val hex = match.groupValues[1]
      val dec = match.groupValues[2]
      val named = match.groupValues[3]
      when {
        hex.isNotEmpty() -> codePointToSafeString(hex.toIntOrNull(16)) ?: match.value
        dec.isNotEmpty() -> codePointToSafeString(dec.toIntOrNull()) ?: match.value
        else ->
          when (named.lowercase()) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> " "
            else -> match.value
          }
      }
    }

  private fun codePointToSafeString(cp: Int?): String? {
    if (cp == null || cp < 0x20 || cp == 0x7F || cp > Character.MAX_CODE_POINT) return null
    if (cp in 0xD800..0xDFFF) return null
    return String(Character.toChars(cp))
  }
}
