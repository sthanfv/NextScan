package com.nextscan.app.data.pdf

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Codificador y analizador de objetos indirectos PDF (`N G obj ... endobj`, cadenas literales/hex,
 * tabla `xref` y `trailer`) compartido por el motor criptográfico AES-128/RC4.
 */
internal object PdfRawObjectCodec {

  data class ParsedPdfObject(
    val objNum: Int,
    val genNum: Int,
    val headerPart: String,
    val streamBytes: ByteArray?,
  )

  data class ParsedTrailerInfo(
    val objects: List<ParsedPdfObject>,
    val rootRef: String?,
    val infoRef: String?,
    val encryptRef: String?,
    val fileId: ByteArray,
  )

  fun parseIndirectObjectsWithTrailer(pdfBytes: ByteArray): ParsedTrailerInfo {
    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val objects = LinkedHashMap<Int, ParsedPdfObject>()
    val objRegex = Regex("""(\d+)\s+(\d+)\s+obj\b""")
    var cursor = 0
    while (cursor < raw.length) {
      val match = objRegex.find(raw, cursor) ?: break
      val objNum = match.groupValues[1].toIntOrNull() ?: break
      val genNum = match.groupValues[2].toIntOrNull() ?: 0
      val bodyStart = match.range.last + 1
      val endObjIdx = raw.indexOf("endobj", bodyStart)
      if (endObjIdx < 0) break
      val bodyRaw = raw.substring(bodyStart, endObjIdx)
      val streamMarker = Regex("""\bstream\r?\n""").find(bodyRaw)
      if (streamMarker != null) {
        val hdr = bodyRaw.substring(0, streamMarker.range.first).trim()
        val dataStartAbs = bodyStart + streamMarker.range.last + 1
        val endStreamRel = bodyRaw.lastIndexOf("endstream")
        if (endStreamRel > streamMarker.range.last) {
          var dataEndAbs = bodyStart + endStreamRel
          if (dataEndAbs > dataStartAbs && pdfBytes[dataEndAbs - 1] == '\n'.code.toByte()) dataEndAbs--
          if (dataEndAbs > dataStartAbs && pdfBytes[dataEndAbs - 1] == '\r'.code.toByte()) dataEndAbs--
          val streamSlice = pdfBytes.copyOfRange(dataStartAbs, dataEndAbs.coerceAtLeast(dataStartAbs))
          objects[objNum] = ParsedPdfObject(objNum, genNum, hdr, streamSlice)
        } else {
          objects[objNum] = ParsedPdfObject(objNum, genNum, bodyRaw.trim(), null)
        }
      } else {
        objects[objNum] = ParsedPdfObject(objNum, genNum, bodyRaw.trim(), null)
      }
      cursor = endObjIdx + 6
    }

    val trailerIdx = raw.lastIndexOf("trailer")
    val trailerSlice = if (trailerIdx >= 0) raw.substring(trailerIdx) else raw
    val rootRef = Regex("""/Root\s+(\d+\s+\d+\s+R)""").find(trailerSlice)?.groupValues?.get(1)
    val infoRef = Regex("""/Info\s+(\d+\s+\d+\s+R)""").find(trailerSlice)?.groupValues?.get(1)
    val encryptRef = Regex("""/Encrypt\s+(\d+\s+\d+\s+R)""").find(trailerSlice)?.groupValues?.get(1)
    val idHex = Regex("""/ID\s*\[\s*<([0-9A-Fa-f]+)>""").find(trailerSlice)?.groupValues?.get(1)
    val fileId = if (!idHex.isNullOrBlank()) PdfCryptoCodec.fromHexString(idHex) else ByteArray(0)
    return ParsedTrailerInfo(objects.values.toList(), rootRef, infoRef, encryptRef, fileId)
  }

  fun extractInlineEncryptDict(pdfBytes: ByteArray): String? {
    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val idx = raw.lastIndexOf("/Encrypt")
    if (idx < 0) return null
    val open = raw.indexOf("<<", idx)
    val close = raw.indexOf(">>", open.coerceAtLeast(0))
    return if (open >= 0 && close > open) raw.substring(open, close + 2) else null
  }

  fun extractIntField(dict: String, key: String): Int? =
    Regex("""/$key\s+(-?\d+)""").find(dict)?.groupValues?.get(1)?.toIntOrNull()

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
            val (rawBytes, nextIdx) = parsed
            out.append('<').append(PdfCryptoCodec.toHexString(transform(rawBytes))).append('>')
            i = nextIdx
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
        val nxt = s[i + 1]
        when (nxt) {
          'n' -> { buf.write('\n'.code); i += 2 }
          'r' -> { buf.write('\r'.code); i += 2 }
          't' -> { buf.write('\t'.code); i += 2 }
          'b' -> { buf.write('\b'.code); i += 2 }
          'f' -> { buf.write(0x0C); i += 2 }
          '(', ')', '\\' -> { buf.write(nxt.code); i += 2 }
          in '0'..'7' -> {
            var oct = nxt - '0'
            var step = 2
            while (step <= 3 && i + step < s.length && s[i + step] in '0'..'7') {
              oct = (oct shl 3) + (s[i + step] - '0')
              step++
            }
            buf.write(oct and 0xFF)
            i += step
          }
          else -> { buf.write(nxt.code); i += 2 }
        }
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

  fun replaceStreamLength(header: String, newLen: Int): String =
    if (Regex("""/Length\s+\d+""").containsMatchIn(header)) {
      Regex("""/Length\s+\d+""").replaceFirst(header, "/Length $newLen")
    } else if (header.endsWith(">>")) {
      header.dropLast(2) + " /Length $newLen >>"
    } else {
      header
    }

  fun writePdfDocument(
    objects: List<ParsedPdfObject>,
    rootRef: String,
    infoRef: String?,
    encryptRef: String?,
    fileIdHex: String?,
    pdfVersion: String,
  ): ByteArray {
    val out = ByteArrayOutputStream(65_536)
    out.write("%PDF-$pdfVersion\n%\u00E2\u00E3\u00CF\u00D3\n".toByteArray(Charsets.ISO_8859_1))

    val maxId = objects.maxOf { it.objNum }
    val offsets = LongArray(maxId + 1) { -1L }
    for (obj in objects.sortedBy { it.objNum }) {
      offsets[obj.objNum] = out.size().toLong()
      out.write("${obj.objNum} ${obj.genNum} obj\n".toByteArray(Charsets.ISO_8859_1))
      out.write(obj.headerPart.toByteArray(Charsets.ISO_8859_1))
      if (obj.streamBytes != null) {
        out.write("\nstream\n".toByteArray(Charsets.ISO_8859_1))
        out.write(obj.streamBytes)
        out.write("\nendstream\n".toByteArray(Charsets.ISO_8859_1))
      } else {
        out.write("\n".toByteArray(Charsets.ISO_8859_1))
      }
      out.write("endobj\n".toByteArray(Charsets.ISO_8859_1))
    }

    val xrefOffset = out.size()
    val xref = StringBuilder()
    xref.append("xref\n0 ${maxId + 1}\n0000000000 65535 f \n")
    for (id in 1..maxId) {
      val off = offsets[id]
      if (off >= 0L) xref.append(String.format(Locale.US, "%010d 00000 n \n", off))
      else xref.append("0000000000 65535 f \n")
    }
    xref.append("trailer\n<< /Size ${maxId + 1} /Root $rootRef")
    if (!infoRef.isNullOrBlank()) xref.append(" /Info $infoRef")
    if (!encryptRef.isNullOrBlank()) xref.append(" /Encrypt $encryptRef")
    if (!fileIdHex.isNullOrBlank()) xref.append(" /ID [<$fileIdHex> <$fileIdHex>]")
    xref.append(" >>\nstartxref\n$xrefOffset\n%%EOF\n")
    out.write(xref.toString().toByteArray(Charsets.ISO_8859_1))
    return out.toByteArray()
  }
}
