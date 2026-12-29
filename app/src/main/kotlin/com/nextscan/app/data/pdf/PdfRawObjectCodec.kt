package com.nextscan.app.data.pdf

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.Inflater

/**
 * Codificador y analizador de objetos indirectos PDF (`N G obj ... endobj`, cadenas literales/hex,
 * flujos con `/Length`, `/XRef` streams, `/ObjStm` comprimidos, tabla `xref` y `trailer`)
 * compartido por el motor criptográfico AES-128/AES-256/RC4.
 */
internal object PdfRawObjectCodec {

  private const val MAX_OBJSTM_INFLATED_BYTES = 16 * 1024 * 1024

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

  /**
   * Analiza todos los objetos indirectos respetando `/Length` directo de los flujos binarios para evitar
   * truncamientos cuando un stream contiene los bytes literales `endobj` o `endstream`.
   */
  fun parseIndirectObjectsWithTrailer(pdfBytes: ByteArray): ParsedTrailerInfo {
    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val objects = LinkedHashMap<Int, ParsedPdfObject>()
    val objRegex = Regex("""(?:^|[\r\n\s])(\d+)\s+(\d+)\s+obj(?:\s|<<|\[|\(|/)""")
    var cursor = 0
    while (cursor < raw.length) {
      val match = objRegex.find(raw, cursor) ?: break
      val objNum = match.groupValues[1].toIntOrNull() ?: break
      val genNum = match.groupValues[2].toIntOrNull() ?: 0
      val objTokenEnd = raw.indexOf("obj", match.range.first) + 3
      val bodyStart = objTokenEnd
      val parsed = parseSingleObject(raw, pdfBytes, bodyStart, objNum, genNum) ?: break
      objects[objNum] = parsed.first
      cursor = parsed.second
    }

    val trailerSlice = extractTrailerOrXrefSlice(raw, objects.values)
    val rootRef = Regex("""/Root\s+(\d+\s+\d+\s+R)""").find(trailerSlice)?.groupValues?.get(1)
    val infoRef = Regex("""/Info\s+(\d+\s+\d+\s+R)""").find(trailerSlice)?.groupValues?.get(1)
    val encryptRef = Regex("""/Encrypt\s+(\d+\s+\d+\s+R)""").find(trailerSlice)?.groupValues?.get(1)
    val idHex = Regex("""/ID\s*\[\s*<([0-9A-Fa-f\s]+)>""").find(trailerSlice)?.groupValues?.get(1)
    val fileId = if (!idHex.isNullOrBlank()) PdfCryptoCodec.fromHexString(idHex) else ByteArray(0)
    return ParsedTrailerInfo(objects.values.toList(), rootRef, infoRef, encryptRef, fileId)
  }

  private fun parseSingleObject(
    raw: String,
    pdfBytes: ByteArray,
    bodyStart: Int,
    objNum: Int,
    genNum: Int,
  ): Pair<ParsedPdfObject, Int>? {
    var pos = skipWs(raw, bodyStart)
    val dictEnd = if (pos + 1 < raw.length && raw[pos] == '<' && raw[pos + 1] == '<') findBalancedDictEnd(raw, pos) else -1
    if (dictEnd > pos) {
      val hdr = raw.substring(pos, dictEnd).trim()
      val afterDict = skipWs(raw, dictEnd)
      if (raw.startsWith("stream", afterDict)) {
        val streamStart = advanceAfterStreamEol(raw, afterDict + 6)
        val declaredLen = extractDirectIntLength(hdr)
        val (streamEnd, afterEndStream) = locateStreamEnd(raw, pdfBytes.size, streamStart, declaredLen)
        if (streamEnd >= streamStart) {
          val slice = pdfBytes.copyOfRange(streamStart, streamEnd)
          val endObjIdx = raw.indexOf("endobj", afterEndStream)
          val nextCursor = if (endObjIdx >= 0) endObjIdx + 6 else afterEndStream
          return ParsedPdfObject(objNum, genNum, hdr, slice) to nextCursor
        }
      }
    }
    val endObjIdx = raw.indexOf("endobj", bodyStart)
    if (endObjIdx < 0) return null
    val body = raw.substring(bodyStart, endObjIdx).trim()
    return ParsedPdfObject(objNum, genNum, body, null) to (endObjIdx + 6)
  }

  private fun locateStreamEnd(raw: String, totalBytes: Int, streamStart: Int, declaredLen: Int?): Pair<Int, Int> {
    if (declaredLen != null && declaredLen >= 0 && streamStart + declaredLen <= totalBytes) {
      val candidateEnd = streamStart + declaredLen
      val afterEol = skipWs(raw, candidateEnd)
      if (raw.startsWith("endstream", afterEol)) {
        return candidateEnd to (afterEol + 9)
      }
    }
    val endStreamIdx = raw.indexOf("endstream", streamStart)
    if (endStreamIdx < 0) return -1 to streamStart
    var dataEnd = endStreamIdx
    if (dataEnd > streamStart && raw[dataEnd - 1] == '\n') dataEnd--
    if (dataEnd > streamStart && raw[dataEnd - 1] == '\r') dataEnd--
    return dataEnd to (endStreamIdx + 9)
  }

  private fun extractDirectIntLength(header: String): Int? {
    val m = Regex("""/Length\s+(\d+)(?!\s+\d+\s+R)""").find(header) ?: return null
    return m.groupValues[1].toIntOrNull()
  }

  private fun extractTrailerOrXrefSlice(raw: String, objects: Collection<ParsedPdfObject>): String {
    val trailerIdx = raw.lastIndexOf("trailer")
    val classic = if (trailerIdx >= 0) raw.substring(trailerIdx) else ""
    if (classic.contains("/Root")) return classic
    // Fallback PDF 1.5+: diccionario de un objeto /Type /XRef (del más reciente al más antiguo)
    val xrefHeaders =
      objects
        .filter { Regex("""/Type\s*/XRef\b""").containsMatchIn(it.headerPart) }
        .map { it.headerPart }
        .reversed()
    return if (xrefHeaders.isNotEmpty()) xrefHeaders.joinToString("\n") + "\n" + classic else raw
  }

  /**
   * Desempaqueta objetos comprimidos dentro de `/Type /ObjStm` (PDF 1.5+) y omite contenedores
   * `/ObjStm` y `/XRef` para emitir una tabla `xref` estándar compatible con todos los visores.
   */
  fun unpackObjectStreams(objects: List<ParsedPdfObject>): List<ParsedPdfObject> {
    val result = LinkedHashMap<Int, ParsedPdfObject>()
    for (obj in objects) {
      if (Regex("""/Type\s*/XRef\b""").containsMatchIn(obj.headerPart)) continue
      if (Regex("""/Type\s*/ObjStm\b""").containsMatchIn(obj.headerPart)) {
        val unpacked = parseObjStm(obj)
        if (unpacked.isNotEmpty()) {
          for (u in unpacked) {
            if (!result.containsKey(u.objNum)) result[u.objNum] = u
          }
          continue
        }
      }
      result[obj.objNum] = obj
    }
    return result.values.toList()
  }

  private fun parseObjStm(obj: ParsedPdfObject): List<ParsedPdfObject> {
    val rawStream = obj.streamBytes ?: return emptyList()
    val count = extractIntField(obj.headerPart, "N") ?: return emptyList()
    val first = extractIntField(obj.headerPart, "First") ?: return emptyList()
    if (count <= 0 || first < 0) return emptyList()
    val data =
      if (obj.headerPart.contains("/FlateDecode")) {
        inflateBounded(rawStream) ?: return emptyList()
      } else {
        rawStream
      }
    if (first > data.size) return emptyList()
    val headerStr = String(data, 0, first, Charsets.ISO_8859_1)
    val nums = Regex("""\d+""").findAll(headerStr).mapNotNull { it.value.toIntOrNull() }.toList()
    if (nums.size < count * 2) return emptyList()
    val entries = ArrayList<Pair<Int, Int>>(count)
    for (i in 0 until count) {
      entries.add(nums[i * 2] to nums[i * 2 + 1])
    }
    val out = ArrayList<ParsedPdfObject>(count)
    for (i in entries.indices) {
      val (id, relOff) = entries[i]
      val start = (first + relOff).coerceIn(first, data.size)
      val end = if (i + 1 < entries.size) (first + entries[i + 1].second).coerceIn(start, data.size) else data.size
      val body = String(data, start, end - start, Charsets.ISO_8859_1).trim()
      if (body.isNotEmpty()) {
        out.add(ParsedPdfObject(objNum = id, genNum = 0, headerPart = body, streamBytes = null))
      }
    }
    return out
  }

  private fun inflateBounded(compressed: ByteArray): ByteArray? =
    runCatching {
      val inflater = Inflater()
      try {
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream(compressed.size * 2)
        val buf = ByteArray(4096)
        while (!inflater.finished()) {
          val n = inflater.inflate(buf)
          if (n == 0) {
            if (inflater.needsInput() || inflater.needsDictionary()) break
          } else {
            if (out.size() + n > MAX_OBJSTM_INFLATED_BYTES) return null
            out.write(buf, 0, n)
          }
        }
        out.toByteArray()
      } finally {
        inflater.end()
      }
    }.getOrNull()

  /** Extrae un diccionario `/Encrypt << ... >>` en línea soportando subdiccionarios anidados (`/CF << ... >>`). */
  fun extractInlineEncryptDict(pdfBytes: ByteArray): String? {
    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val idx = raw.lastIndexOf("/Encrypt")
    if (idx < 0) return null
    val open = raw.indexOf("<<", idx)
    if (open < 0) return null
    val end = findBalancedDictEnd(raw, open)
    return if (end > open) raw.substring(open, end) else null
  }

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

  private fun skipWs(s: String, start: Int): Int {
    var i = start
    while (i < s.length && s[i] in " \t\r\n") i++
    return i
  }

  private fun advanceAfterStreamEol(s: String, start: Int): Int {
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
          out.append("<<"); i += 2
        }
        ch == '>' && i + 1 < dict.length && dict[i + 1] == '>' -> {
          out.append(">>"); i += 2
        }
        ch == '(' -> {
          val parsed = parsePdfLiteralString(dict, i)
          if (parsed != null) {
            out.append('<').append(PdfCryptoCodec.toHexString(transform(parsed.first))).append('>')
            i = parsed.second
          } else {
            out.append(ch); i++
          }
        }
        ch == '<' -> {
          val end = dict.indexOf('>', i + 1)
          if (end > i) {
            val res = transform(PdfCryptoCodec.fromHexString(dict.substring(i + 1, end)))
            out.append('<').append(PdfCryptoCodec.toHexString(res)).append('>')
            i = end + 1
          } else {
            out.append(ch); i++
          }
        }
        else -> {
          out.append(ch); i++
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
              oct = (oct shl 3) + (s[i + step] - '0'); step++
            }
            buf.write(oct and 0xFF); i += step
          }
          else -> { buf.write(nxt.code); i += 2 }
        }
      } else if (c == '(') {
        if (depth > 0) buf.write(c.code)
        depth++; i++
      } else if (c == ')') {
        depth--; i++
        if (depth == 0) return buf.toByteArray() to i
        buf.write(c.code)
      } else {
        buf.write(c.code and 0xFF); i++
      }
    }
    return null
  }

  fun replaceStreamLength(header: String, newLen: Int): String =
    if (Regex("""/Length\s+\d+(\s+\d+\s+R)?""").containsMatchIn(header)) {
      Regex("""/Length\s+\d+(\s+\d+\s+R)?""").replaceFirst(header, "/Length $newLen")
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
