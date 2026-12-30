package com.nextscan.app.data.pdf

import java.io.ByteArrayOutputStream

/**
 * Utilidades puras de análisis y transformación de diccionarios, cadenas literales/hexadecimales
 * y campos `/Length` para [PdfRawObjectCodec], separadas para mantener legibilidad y modularidad.
 */
internal object PdfRawObjectParserHelpers {

  fun findBalancedDictEnd(s: String, openIdx: Int): Int {
    if (openIdx + 1 >= s.length || s[openIdx] != '<' || s[openIdx + 1] != '<') return -1
    var depth = 0
    var i = openIdx
    while (i < s.length) {
      val ch = s[i]
      when {
        ch == '(' -> {
          val parsed = parsePdfLiteralString(s, i)
          i = parsed?.second ?: (i + 1)
        }
        ch == '<' && i + 1 < s.length && s[i + 1] == '<' -> {
          depth++
          i += 2
        }
        ch == '>' && i + 1 < s.length && s[i + 1] == '>' -> {
          depth--
          i += 2
          if (depth == 0) return i
        }
        else -> i++
      }
    }
    return -1
  }

  fun skipWs(s: String, start: Int): Int {
    var i = start
    while (i < s.length && s[i] in " \t\r\n") i++
    return i
  }

  fun advanceAfterStreamEol(s: String, start: Int): Int {
    var i = start
    if (i < s.length && s[i] == '\r') i++
    if (i < s.length && s[i] == '\n') i++
    return i
  }

  fun extractIntField(dict: String, key: String): Int? =
    Regex("""/$key\s+(-?\d+)""").find(dict)?.groupValues?.get(1)?.toIntOrNull()

  fun extractNameField(dict: String, key: String): String? =
    Regex("""/$key\s*/([A-Za-z0-9_.-]+)""").find(dict)?.groupValues?.get(1)

  fun extractBinaryField(dict: String, key: String): ByteArray? {
    Regex("""/$key\s*<([0-9A-Fa-f\s]+)>""").find(dict)?.let {
      return PdfCryptoCodec.fromHexString(it.groupValues[1])
    }
    val keyIdx = dict.indexOf("/$key")
    if (keyIdx < 0) return null
    val parenIdx = dict.indexOf('(', keyIdx + key.length + 1)
    if (parenIdx < 0) return null
    return parsePdfLiteralString(dict, parenIdx)?.first
  }

  fun transformStringsInDictionary(dict: String, transform: (ByteArray) -> ByteArray): String {
    val out = StringBuilder(dict.length + 32)
    var i = 0
    while (i < dict.length) {
      val ch = dict[i]
      when {
        ch == '<' && i + 1 < dict.length && dict[i + 1] == '<' -> {
          out.append("<<")
          i += 2
        }
        ch == '>' && i + 1 < dict.length && dict[i + 1] == '>' -> {
          out.append(">>")
          i += 2
        }
        ch == '(' -> {
          val parsed = parsePdfLiteralString(dict, i)
          if (parsed != null) {
            out.append('<').append(PdfCryptoCodec.toHexString(transform(parsed.first))).append('>')
            i = parsed.second
          } else {
            out.append(ch)
            i++
          }
        }
        ch == '<' -> {
          val end = dict.indexOf('>', i + 1)
          if (end > i) {
            val res = transform(PdfCryptoCodec.fromHexString(dict.substring(i + 1, end)))
            out.append('<').append(PdfCryptoCodec.toHexString(res)).append('>')
            i = end + 1
          } else {
            out.append(ch)
            i++
          }
        }
        else -> {
          out.append(ch)
          i++
        }
      }
    }
    return out.toString()
  }

  fun parsePdfLiteralString(s: String, openParenIdx: Int): Pair<ByteArray, Int>? {
    val buf = ByteArrayOutputStream()
    var depth = 0
    var i = openParenIdx
    while (i < s.length) {
      val c = s[i]
      if (c == '\\' && i + 1 < s.length) {
        val (decoded, step) = decodeEscapedByte(s, i)
        buf.write(decoded)
        i += step
      } else if (c == '(') {
        if (depth > 0) buf.write(c.code)
        depth++
        i++
      } else if (c == ')') {
        depth--
        i++
        if (depth == 0) return buf.toByteArray() to i
        buf.write(c.code)
      } else {
        buf.write(c.code and 0xFF)
        i++
      }
    }
    return null
  }

  private fun decodeEscapedByte(s: String, slashIdx: Int): Pair<Int, Int> {
    val nxt = s[slashIdx + 1]
    return when (nxt) {
      'n' -> '\n'.code to 2
      'r' -> '\r'.code to 2
      't' -> '\t'.code to 2
      'b' -> '\b'.code to 2
      'f' -> 0x0C to 2
      '(', ')', '\\' -> nxt.code to 2
      in '0'..'7' -> {
        var oct = nxt - '0'
        var step = 2
        while (step <= 3 && slashIdx + step < s.length && s[slashIdx + step] in '0'..'7') {
          oct = (oct shl 3) + (s[slashIdx + step] - '0')
          step++
        }
        (oct and 0xFF) to step
      }
      else -> nxt.code to 2
    }
  }

  fun replaceStreamLength(header: String, newLen: Int): String {
    val lengthRegex = Regex("""/Length\s+\d+(\s+\d+\s+R)?""")
    return when {
      lengthRegex.containsMatchIn(header) -> lengthRegex.replaceFirst(header, "/Length $newLen")
      header.endsWith(">>") -> header.dropLast(2) + " /Length $newLen >>"
      else -> header
    }
  }
}
