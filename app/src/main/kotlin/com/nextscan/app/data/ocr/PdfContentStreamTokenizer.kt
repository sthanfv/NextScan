package com.nextscan.app.data.ocr

/** Token léxico mínimo de un stream de contenido PDF (`ISO 32000-1`), ignorando cadenas y comentarios. */
internal sealed interface PdfContentToken {
  data class Name(val value: String) : PdfContentToken
  data class Number(val value: Double) : PdfContentToken
  data class Operator(val value: String) : PdfContentToken
}

/**
 * Tokenizador ligero de streams de contenido PDF que descarta literales `(...)` (con escapes y
 * paréntesis anidados), cadenas hexadecimales `<...>` y comentarios `%...\n` para impedir falsos
 * positivos como `(q cm Do)` dentro de texto visible al rastrear `q`, `Q`, `cm` y `Do`.
 */
internal object PdfContentStreamTokenizer {

  private const val MAX_TOKENS = 250_000

  fun tokenize(stream: String): List<PdfContentToken> {
    val tokens = ArrayList<PdfContentToken>(minOf(stream.length / 4 + 16, 4096))
    var i = 0
    val n = stream.length
    while (i < n && tokens.size < MAX_TOKENS) {
      val ch = stream[i]
      val next =
        when {
          ch <= ' ' -> i + 1
          ch == '%' -> skipComment(stream, i)
          ch == '(' -> skipLiteralString(stream, i)
          ch == '<' -> if (i + 1 < n && stream[i + 1] == '<') i + 2 else skipHexString(stream, i)
          ch == '>' -> i + if (i + 1 < n && stream[i + 1] == '>') 2 else 1
          ch == '[' || ch == ']' || ch == '{' || ch == '}' || ch == ')' -> i + 1
          ch == '/' -> readName(stream, i, tokens)
          ch == '-' || ch == '+' || ch == '.' || ch in '0'..'9' -> readNumber(stream, i, tokens)
          else -> readOperator(stream, i, tokens)
        }
      i = next.coerceAtLeast(i + 1)
    }
    return tokens
  }

  private fun skipComment(s: String, start: Int): Int {
    var i = start
    while (i < s.length && s[i] != '\n' && s[i] != '\r') i++
    return i
  }

  private fun readName(s: String, slashIdx: Int, out: MutableList<PdfContentToken>): Int {
    var i = slashIdx + 1
    while (i < s.length && isRegularChar(s[i])) i++
    if (i > slashIdx + 1) out += PdfContentToken.Name(s.substring(slashIdx + 1, i))
    return i
  }

  private fun readNumber(s: String, start: Int, out: MutableList<PdfContentToken>): Int {
    var i = start + 1
    while (i < s.length && (s[i] in '0'..'9' || s[i] == '.')) i++
    val raw = s.substring(start, i)
    val num = raw.toDoubleOrNull()
    if (num != null && num.isFinite()) out += PdfContentToken.Number(num)
    else if (raw.isNotEmpty()) out += PdfContentToken.Operator(raw)
    return i
  }

  private fun readOperator(s: String, start: Int, out: MutableList<PdfContentToken>): Int {
    var i = start
    while (i < s.length && isRegularChar(s[i])) i++
    if (i > start) out += PdfContentToken.Operator(s.substring(start, i))
    return i
  }

  private fun skipLiteralString(s: String, openIdx: Int): Int {
    var i = openIdx + 1
    var depth = 1
    val n = s.length
    while (i < n && depth > 0) {
      val c = s[i]
      if (c == '\\') {
        i += 2
        continue
      }
      if (c == '(') depth++
      else if (c == ')') depth--
      i++
    }
    return i
  }

  private fun skipHexString(s: String, openIdx: Int): Int {
    var i = openIdx + 1
    val n = s.length
    while (i < n && s[i] != '>') i++
    return if (i < n) i + 1 else n
  }

  private fun isRegularChar(c: Char): Boolean =
    c > ' ' &&
      c != '(' && c != ')' &&
      c != '<' && c != '>' &&
      c != '[' && c != ']' &&
      c != '{' && c != '}' &&
      c != '/' && c != '%'
}
