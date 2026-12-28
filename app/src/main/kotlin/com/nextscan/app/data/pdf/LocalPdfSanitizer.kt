package com.nextscan.app.data.pdf

import com.nextscan.app.core.PdfDictionaryTokenScanner
import java.io.ByteArrayOutputStream

/**
 * Saneador endurecido de contenido activo PDF en Kotlin puro para el Modo Lectura Segura:
 * - Neutraliza claves `/JavaScript`, `/JS`, `/AA`, `/OpenAction`, `/XFA`, `/RichMedia`, `/Launch`,
 *   `/SubmitForm` e `/ImportData` preservando intactos los desplazamientos `xref` del documento.
 * - Respeta comentarios `%...`, cadenas literales `(...)` y cierres reales `>>` antes de `stream`
 *   para impedir bypasses por `% stream\n` o `>` dentro de literales.
 */
internal object LocalPdfSanitizer {

  private val ACTIVE_KEYS =
    setOf("JavaScript", "JS", "AA", "OpenAction", "XFA", "RichMedia", "Launch", "SubmitForm", "ImportData")

  fun sanitizeActivePdfContent(pdfBytes: ByteArray): Result<ByteArray> =
    runCatching {
      require(pdfBytes.size >= 14 && String(pdfBytes.copyOfRange(0, minOf(1024, pdfBytes.size))).contains("%PDF-")) {
        "El archivo elegido no es un documento PDF válido."
      }
      val out = ByteArrayOutputStream(pdfBytes.size)
      var i = 0
      val n = pdfBytes.size
      while (i < n) {
        val ch = pdfBytes[i].toInt().toChar()
        if (ch == '%') {
          val start = i
          while (i < n && pdfBytes[i] != '\n'.code.toByte() && pdfBytes[i] != '\r'.code.toByte()) i++
          out.write(pdfBytes, start, i - start)
          continue
        }
        if (ch == '(') {
          val end = PdfDictionaryTokenScanner.skipBalancedLiteral(pdfBytes, i)
          out.write(pdfBytes, i, end - i)
          i = end
          continue
        }
        if (PdfDictionaryTokenScanner.matchesAscii(pdfBytes, i, "stream") &&
          PdfDictionaryTokenScanner.precedesDictClose(pdfBytes, i)
        ) {
          val after = i + 6
          if (after < n && (pdfBytes[after] == '\n'.code.toByte() || pdfBytes[after] == '\r'.code.toByte())) {
            val endIdx = PdfDictionaryTokenScanner.indexOfAscii(pdfBytes, "endstream", after, n)
            val copyEnd = if (endIdx >= 0) endIdx + 9 else n
            out.write(pdfBytes, i, copyEnd - i)
            i = copyEnd
            continue
          }
        }
        if (ch == '/') {
          val (name, afterName) = PdfDictionaryTokenScanner.readPdfNameToken(pdfBytes, i + 1)
          if (name in ACTIVE_KEYS) {
            val valueEnd = skipPdfValue(pdfBytes, afterName)
            repeat(valueEnd - i) { out.write(' '.code) }
            i = valueEnd
            continue
          }
        }
        out.write(pdfBytes[i].toInt())
        i++
      }
      val sanitized = out.toByteArray()
      val postScan = PdfDictionaryTokenScanner.scanBytes(sanitized)
      require(!postScan.hasUninspectableObjStm && postScan.tokens.none { it in ACTIVE_KEYS }) {
        "No se pudo neutralizar todo el contenido activo de este PDF de forma segura."
      }
      sanitized
    }

  private fun skipPdfValue(bytes: ByteArray, start: Int): Int {
    var pos = skipSpaces(bytes, start)
    val n = bytes.size
    if (pos >= n) return pos
    val c = bytes[pos].toInt().toChar()
    return when {
      c == '<' && pos + 1 < n && bytes[pos + 1] == '<'.code.toByte() -> skipBalancedDict(bytes, pos)
      c == '[' -> skipBalancedArray(bytes, pos)
      c == '(' -> PdfDictionaryTokenScanner.skipBalancedLiteral(bytes, pos)
      c == '<' -> (pos + 1 until n).firstOrNull { bytes[it] == '>'.code.toByte() }?.plus(1) ?: n
      else -> {
        var p = pos
        while (p < n && !PdfDictionaryTokenScanner.isPdfDelimiter(bytes[p])) p++
        val afterFirst = skipSpaces(bytes, p)
        if (afterFirst < n && bytes[afterFirst].toInt().toChar().isDigit()) {
          var p2 = afterFirst
          while (p2 < n && bytes[p2].toInt().toChar().isDigit()) p2++
          val afterSecond = skipSpaces(bytes, p2)
          if (afterSecond < n && bytes[afterSecond] == 'R'.code.toByte()) return afterSecond + 1
        }
        p
      }
    }
  }

  /** Salta un diccionario `<< ... >>` respetando cadenas `(...)` anidadas para que `>` dentro de scripts no corte antes. */
  private fun skipBalancedDict(bytes: ByteArray, start: Int): Int {
    var depth = 0
    var pos = start
    val n = bytes.size
    while (pos < n) {
      val ch = bytes[pos].toInt().toChar()
      if (ch == '(') {
        pos = PdfDictionaryTokenScanner.skipBalancedLiteral(bytes, pos)
        continue
      }
      if (ch == '<' && pos + 1 < n && bytes[pos + 1] == '<'.code.toByte()) {
        depth++
        pos += 2
        continue
      }
      if (ch == '>' && pos + 1 < n && bytes[pos + 1] == '>'.code.toByte()) {
        depth--
        pos += 2
        if (depth <= 0) return pos
        continue
      }
      pos++
    }
    return n
  }

  /** Salta un arreglo `[ ... ]` respetando cadenas `(...)` anidadas. */
  private fun skipBalancedArray(bytes: ByteArray, start: Int): Int {
    var depth = 0
    var pos = start
    val n = bytes.size
    while (pos < n) {
      val ch = bytes[pos].toInt().toChar()
      if (ch == '(') {
        pos = PdfDictionaryTokenScanner.skipBalancedLiteral(bytes, pos)
        continue
      }
      if (ch == '[') depth++
      else if (ch == ']') {
        depth--
        if (depth <= 0) return pos + 1
      }
      pos++
    }
    return n
  }

  private fun skipSpaces(bytes: ByteArray, start: Int): Int {
    var p = start
    while (p < bytes.size && bytes[p].toInt().toChar().isWhitespace()) p++
    return p
  }
}
