package com.nextscan.app.data.pdf

import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.PdfSearchHit
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * Extractor de texto digital y buscador multi-página sobre flujos de contenido PDF (`/Contents`).
 * Soporta flujos comprimidos `/FlateDecode` con tope defensivo anti-bomba, cadenas literales `(...)`,
 * hexadecimales `<...>`, arreglos `TJ` y saltos de línea `Td`/`TD`/`T*`.
 */
object PdfTextSearchExtractor {

  private const val MAX_INFLATE_STREAM_BYTES = 8 * 1024 * 1024
  private const val MAX_PAGE_TEXT_CHARS = 120_000
  private const val MAX_SEARCH_HITS = 250
  private const val SNIPPET_RADIUS = 38
  private val CONTENTS_SINGLE_REF = Regex("""/Contents\s+(\d+)\s+\d+\s+R""")
  private val ANY_REF = Regex("""(\d+)\s+\d+\s+R""")

  /** Extrae el texto digital por página (`0..N-1`) a partir de los objetos PDF ya analizados. */
  internal fun extractPagesText(
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    orderedPages: List<PdfRawObjectCodec.ParsedPdfObject>,
  ): List<String> =
    orderedPages.map { pageObj ->
      val streamRefs = resolveContentStreamRefs(pageObj.headerPart, byNum)
      val pageBuilder = StringBuilder()
      for (refNum in streamRefs) {
        val streamObj = byNum[refNum] ?: continue
        val rawBytes = streamObj.streamBytes ?: continue
        val decodedBytes =
          if (streamObj.headerPart.contains("/FlateDecode")) {
            inflateBounded(rawBytes) ?: continue
          } else {
            rawBytes
          }
        val text = extractTextFromContentStream(String(decodedBytes, Charsets.ISO_8859_1))
        if (text.isNotBlank()) {
          if (pageBuilder.isNotEmpty()) pageBuilder.append('\n')
          pageBuilder.append(text)
        }
        if (pageBuilder.length >= MAX_PAGE_TEXT_CHARS) break
      }
      pageBuilder.toString().take(MAX_PAGE_TEXT_CHARS).trim()
    }

  /** Busca [rawQuery] ignorando tildes y mayúsculas sobre [pagesText] devolviendo coincidencias con extracto. */
  fun searchPages(pagesText: List<String>, rawQuery: String): List<PdfSearchHit> {
    val normalizedQuery = VaultOcrIndexStore.normalizeForSearch(rawQuery.trim())
    if (normalizedQuery.isEmpty()) return emptyList()
    val hits = ArrayList<PdfSearchHit>()
    for ((pageIdx, rawPageText) in pagesText.withIndex()) {
      if (rawPageText.isBlank()) continue
      val normalizedPage = VaultOcrIndexStore.normalizeForSearch(rawPageText)
      var count = 0
      var firstPos = -1
      var cursor = 0
      while (cursor < normalizedPage.length) {
        val found = normalizedPage.indexOf(normalizedQuery, cursor)
        if (found < 0) break
        if (firstPos < 0) firstPos = found
        count++
        cursor = found + normalizedQuery.length.coerceAtLeast(1)
      }
      if (count > 0) {
        val snippet = buildContextSnippet(rawPageText, firstPos, normalizedQuery.length)
        hits.add(PdfSearchHit(page0Based = pageIdx, snippet = snippet, matchCountOnPage = count))
        if (hits.size >= MAX_SEARCH_HITS) break
      }
    }
    return hits
  }

  /** Extrae texto legible de un stream de operadores PDF (`Tj`, `TJ`, `'`, `"`, `Td`, `TD`, `T*`, `ET`). */
  fun extractTextFromContentStream(stream: String): String {
    val out = StringBuilder()
    var i = 0
    val len = stream.length
    var insideText = false
    while (i < len && out.length < MAX_PAGE_TEXT_CHARS) {
      val ch = stream[i]
      when {
        ch == '%' -> {
          while (i < len && stream[i] != '\n' && stream[i] != '\r') i++
        }
        ch == '(' -> {
          val parsed = PdfRawObjectCodec.parsePdfLiteralString(stream, i)
          if (parsed != null) {
            if (insideText) appendDecodedPdfText(out, parsed.first)
            i = parsed.second
          } else {
            i++
          }
        }
        ch == '<' && (i + 1 >= len || stream[i + 1] != '<') -> {
          val end = stream.indexOf('>', i + 1)
          if (end > i) {
            if (insideText) {
              val hex = stream.substring(i + 1, end)
              val decoded = PdfCryptoCodec.fromHexString(hex)
              if (decoded.isNotEmpty()) appendDecodedPdfText(out, decoded)
            }
            i = end + 1
          } else {
            i++
          }
        }
        ch == '[' -> {
          if (insideText) {
            val arrayEnd = findArrayEnd(stream, i)
            if (arrayEnd > i) {
              extractTjArray(stream.substring(i + 1, arrayEnd), out)
              i = arrayEnd + 1
            } else {
              i++
            }
          } else {
            i++
          }
        }
        ch.isLetter() || ch == '\'' || ch == '"' -> {
          val start = i
          while (i < len && isPdfOperatorChar(stream[i])) i++
          when (stream.substring(start, i)) {
            "BT" -> insideText = true
            "ET" -> {
              insideText = false
              appendLineBreakIfNeeded(out)
            }
            "T*", "Td", "TD", "'", "\"" -> if (insideText) appendLineBreakIfNeeded(out)
          }
        }
        else -> i++
      }
    }
    return out.toString()
      .replace(Regex("""[ \t]{2,}"""), " ")
      .replace(Regex("""\n{3,}"""), "\n\n")
      .trim()
  }

  private fun extractTjArray(inner: String, out: StringBuilder) {
    var i = 0
    val len = inner.length
    while (i < len && out.length < MAX_PAGE_TEXT_CHARS) {
      when (inner[i]) {
        '(' -> {
          val parsed = PdfRawObjectCodec.parsePdfLiteralString(inner, i)
          if (parsed != null) {
            appendDecodedPdfText(out, parsed.first)
            i = parsed.second
          } else {
            i++
          }
        }
        '<' -> {
          val end = inner.indexOf('>', i + 1)
          if (end > i) {
            val decoded = PdfCryptoCodec.fromHexString(inner.substring(i + 1, end))
            if (decoded.isNotEmpty()) appendDecodedPdfText(out, decoded)
            i = end + 1
          } else {
            i++
          }
        }
        '-', in '0'..'9' -> {
          val start = i
          if (inner[i] == '-') i++
          while (i < len && (inner[i].isDigit() || inner[i] == '.')) i++
          val kern = inner.substring(start, i).toFloatOrNull() ?: 0f
          if (kern <= -140f && out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
        }
        else -> i++
      }
    }
  }

  private fun findArrayEnd(stream: String, openIdx: Int): Int {
    var i = openIdx + 1
    var depth = 1
    while (i < stream.length) {
      when (stream[i]) {
        '(' -> {
          val p = PdfRawObjectCodec.parsePdfLiteralString(stream, i)
          i = p?.second ?: (i + 1)
        }
        '[' -> {
          depth++
          i++
        }
        ']' -> {
          depth--
          if (depth == 0) return i
          i++
        }
        else -> i++
      }
    }
    return -1
  }

  /** Decodifica cadenas PDF en UTF-16BE (`FE FF`), UTF-8 válido o WinAnsi / PDFDocEncoding. */
  fun decodePdfStringBytes(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFE && (bytes[1].toInt() and 0xFF) == 0xFF) {
      return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    }
    return buildString(bytes.size) {
      for (b in bytes) {
        val code = b.toInt() and 0xFF
        val mapped =
          when (code) {
            0x80 -> '\u20AC'
            0x85 -> '\u2026'
            0x91 -> '\u2018'
            0x92 -> '\u2019'
            0x93 -> '\u201C'
            0x94 -> '\u201D'
            0x95 -> '\u2022'
            0x96 -> '\u2013'
            0x97 -> '\u2014'
            else -> code.toChar()
          }
        if (mapped >= ' ' || mapped == '\n' || mapped == '\t') append(mapped)
      }
    }
  }

  private fun appendDecodedPdfText(out: StringBuilder, bytes: ByteArray) {
    val decoded = decodePdfStringBytes(bytes)
    if (decoded.isEmpty()) return
    if (out.isNotEmpty() && !out.last().isWhitespace() && !decoded.first().isWhitespace()) {
      val prev = out.last()
      val next = decoded.first()
      if (prev in ".,;:" && next.isLetterOrDigit()) {
        out.append(' ')
      }
    }
    out.append(decoded)
  }

  private fun isPdfOperatorChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch in "*'\""

  private fun appendLineBreakIfNeeded(out: StringBuilder) {
    if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
  }

  private fun resolveContentStreamRefs(
    pageHeader: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): List<Int> {
    val single = CONTENTS_SINGLE_REF.find(pageHeader)?.groupValues?.get(1)?.toIntOrNull()
    if (single != null) {
      val target = byNum[single]
      if (target != null && target.streamBytes == null && target.headerPart.trimStart().startsWith("[")) {
        return ANY_REF.findAll(target.headerPart).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
      }
      return listOf(single)
    }
    val arrSlice = PdfPageTreeNavigator.extractArraySlice(pageHeader, "Contents") ?: return emptyList()
    return ANY_REF.findAll(arrSlice).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
  }

  private fun buildContextSnippet(rawText: String, normalizedPos: Int, queryLen: Int): String {
    val singleLine = rawText.replace(Regex("""\s+"""), " ").trim()
    if (singleLine.isEmpty()) return ""
    val safeCenter = normalizedPos.coerceIn(0, (singleLine.length - 1).coerceAtLeast(0))
    val start = (safeCenter - SNIPPET_RADIUS).coerceAtLeast(0)
    val end = (safeCenter + queryLen + SNIPPET_RADIUS).coerceAtMost(singleLine.length)
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < singleLine.length) "…" else ""
    return "$prefix${singleLine.substring(start, end).trim()}$suffix"
  }

  private fun inflateBounded(compressed: ByteArray): ByteArray? =
    runCatching {
      val inflater = Inflater()
      try {
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream((compressed.size * 2).coerceAtMost(65_536))
        val buf = ByteArray(4096)
        while (!inflater.finished()) {
          val n = inflater.inflate(buf)
          if (n == 0) {
            if (inflater.needsInput() || inflater.needsDictionary()) break
          } else {
            if (out.size() + n > MAX_INFLATE_STREAM_BYTES) return null
            out.write(buf, 0, n)
          }
        }
        out.toByteArray()
      } finally {
        inflater.end()
      }
    }.getOrNull()
}
