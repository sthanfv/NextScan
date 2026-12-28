package com.nextscan.app.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.Inflater

/**
 * Resultado del escaneo estructural endurecido de tokens PDF:
 * incluye nombres decodificados (con escapes `#XX`) y alerta si existe un flujo `/ObjStm`
 * comprimido que no pudo inspeccionarse de forma acotada (*fail-closed*).
 */
internal data class PdfTokenScanResult(
  val tokens: Set<String>,
  val hasUninspectableObjStm: Boolean,
)

/**
 * Escáner léxico endurecido de diccionarios PDF (tiempo lineal `O(n)` sin ReDoS):
 * - Respeta comentarios `%...` y cadenas literales `(...)` para impedir evasión por `% stream\n` o `(stream\n)`.
 * - Solo omite bloques `stream...endstream` cuando realmente suceden a un cierre de diccionario `>>`.
 * - Descomprime e inspecciona de forma acotada (máx. 16 MB, anti-zip-bomb) flujos de objetos PDF 1.5+ (`/ObjStm`).
 * - Soporta lectura en *streaming* para archivos grandes (`> 45 MB`) sin cargar todo el archivo en RAM.
 */
internal object PdfDictionaryTokenScanner {

  private const val MAX_OBJSTM_INFLATED_BYTES = 16 * 1024 * 1024
  private const val STREAM_CHUNK_BYTES = 256 * 1024
  private const val STREAM_OVERLAP_BYTES = 64

  fun scanBytes(bytes: ByteArray): PdfTokenScanResult {
    val found = HashSet<String>()
    var uninspectableObjStm = false
    var i = 0
    val n = bytes.size
    var lastDictHeaderStart = -1

    while (i < n) {
      val b = bytes[i]
      val ch = b.toInt().toChar()

      // 1) Comentario PDF: omitir hasta fin de línea para bloquear spoofing "% stream\n"
      if (ch == '%') {
        while (i < n && bytes[i] != '\n'.code.toByte() && bytes[i] != '\r'.code.toByte()) i++
        continue
      }

      // 2) Cadena literal balanceada: omitir para bloquear spoofing "(stream\n)"
      if (ch == '(') {
        i = skipBalancedLiteral(bytes, i)
        continue
      }

      // Rastrear inicio de diccionario para saber si el stream siguiente es un /ObjStm
      if (ch == '<' && i + 1 < n && bytes[i + 1] == '<'.code.toByte()) {
        lastDictHeaderStart = i
        i += 2
        continue
      }

      // 3) Solo saltar stream...endstream si realmente sigue a un cierre de diccionario '>>'
      if (matchesAscii(bytes, i, "stream") && precedesDictClose(bytes, i)) {
        val after = i + 6
        val streamDataStart =
          when {
            after + 1 < n && bytes[after] == '\r'.code.toByte() && bytes[after + 1] == '\n'.code.toByte() -> after + 2
            after < n && (bytes[after] == '\n'.code.toByte() || bytes[after] == '\r'.code.toByte()) -> after + 1
            else -> -1
          }
        if (streamDataStart >= 0) {
          val endIdx = indexOfAscii(bytes, "endstream", streamDataStart, n)
          val dataEnd = if (endIdx >= 0) endIdx else n
          if (isObjStmDictionary(bytes, lastDictHeaderStart, i)) {
            val inspected = inspectObjStmStream(bytes, streamDataStart, dataEnd, lastDictHeaderStart, i, found)
            if (!inspected) uninspectableObjStm = true
          }
          lastDictHeaderStart = -1
          i = if (endIdx >= 0) endIdx + 9 else n
          continue
        }
      }

      // 4) Token de nombre PDF con decodificación estricta de escapes hexadecimales #XX
      if (ch == '/') {
        val (token, nextPos) = readPdfNameToken(bytes, i + 1)
        if (token.isNotEmpty()) found.add(token)
        i = nextPos
      } else {
        i++
      }
    }
    return PdfTokenScanResult(found, uninspectableObjStm)
  }

  /**
   * Escanea tokens en *streaming* por bloques con solapamiento para archivos grandes (`> 45 MB`)
   * evitando omitir la inspección de contenido activo sin provocar picos de memoria.
   */
  fun scanFileStreaming(file: File, maxFileBytes: Long): Result<PdfTokenScanResult> =
    runCatching {
      require(file.length() <= maxFileBytes) {
        "El archivo supera el límite máximo seguro permitido (${maxFileBytes / (1024 * 1024)} MB)."
      }
      val tokens = HashSet<String>()
      var hasObjStm = false
      val buf = ByteArray(STREAM_CHUNK_BYTES + STREAM_OVERLAP_BYTES)
      var carry = 0
      FileInputStream(file).use { input ->
        while (true) {
          val read = input.read(buf, carry, STREAM_CHUNK_BYTES)
          if (read <= 0) break
          val total = carry + read
          val slice = if (total == buf.size) buf else buf.copyOf(total)
          val chunkRes = scanTokensChunkSimple(slice)
          tokens.addAll(chunkRes.tokens)
          if (chunkRes.hasUninspectableObjStm) hasObjStm = true
          carry = minOf(STREAM_OVERLAP_BYTES, total)
          System.arraycopy(buf, total - carry, buf, 0, carry)
        }
      }
      PdfTokenScanResult(tokens, hasObjStm)
    }

  private fun scanTokensChunkSimple(bytes: ByteArray): PdfTokenScanResult {
    val found = HashSet<String>()
    var sawObjStm = false
    var i = 0
    val n = bytes.size
    while (i < n) {
      val ch = bytes[i].toInt().toChar()
      if (ch == '%') {
        while (i < n && bytes[i] != '\n'.code.toByte() && bytes[i] != '\r'.code.toByte()) i++
        continue
      }
      if (ch == '/') {
        val (token, nextPos) = readPdfNameToken(bytes, i + 1)
        if (token.isNotEmpty()) {
          found.add(token)
          if (token == "ObjStm") sawObjStm = true
        }
        i = nextPos
      } else {
        i++
      }
    }
    return PdfTokenScanResult(found, sawObjStm)
  }

  private fun isObjStmDictionary(bytes: ByteArray, dictStart: Int, streamKeywordIdx: Int): Boolean {
    if (dictStart < 0 || dictStart >= streamKeywordIdx) return false
    val header = String(bytes, dictStart, (streamKeywordIdx - dictStart).coerceAtMost(2048), Charsets.ISO_8859_1)
    return header.contains("/ObjStm")
  }

  private fun inspectObjStmStream(
    bytes: ByteArray,
    dataStart: Int,
    dataEnd: Int,
    dictStart: Int,
    streamKeywordIdx: Int,
    targetTokens: MutableSet<String>,
  ): Boolean {
    val header =
      if (dictStart in 0 until streamKeywordIdx) {
        String(bytes, dictStart, (streamKeywordIdx - dictStart).coerceAtMost(2048), Charsets.ISO_8859_1)
      } else {
        ""
      }
    var trimmedEnd = dataEnd
    if (trimmedEnd > dataStart && bytes[trimmedEnd - 1] == '\n'.code.toByte()) trimmedEnd--
    if (trimmedEnd > dataStart && bytes[trimmedEnd - 1] == '\r'.code.toByte()) trimmedEnd--
    if (trimmedEnd <= dataStart) return true

    val rawSlice = bytes.copyOfRange(dataStart, trimmedEnd)
    val plainBytes =
      when {
        !header.contains("/Filter") -> rawSlice
        header.contains("/FlateDecode") -> inflateBounded(rawSlice, MAX_OBJSTM_INFLATED_BYTES) ?: return false
        else -> return false
      }
    val inner = scanBytes(plainBytes)
    targetTokens.addAll(inner.tokens)
    return !inner.hasUninspectableObjStm
  }

  fun inflateBounded(compressed: ByteArray, maxBytes: Int): ByteArray? {
    if (compressed.isEmpty()) return ByteArray(0)
    val inflater = Inflater()
    return try {
      inflater.setInput(compressed)
      val out = ByteArrayOutputStream(minOf(compressed.size * 2, 65_536))
      val chunk = ByteArray(8192)
      var total = 0
      while (!inflater.finished()) {
        val count = inflater.inflate(chunk)
        if (count <= 0) break
        total += count
        if (total > maxBytes) return null
        out.write(chunk, 0, count)
      }
      if (total == 0 && !inflater.finished()) null else out.toByteArray()
    } catch (_: Throwable) {
      null
    } finally {
      inflater.end()
    }
  }

  fun precedesDictClose(bytes: ByteArray, pos: Int): Boolean {
    var p = pos - 1
    while (p >= 0 && isWhitespace(bytes[p])) p--
    return p >= 1 && bytes[p] == '>'.code.toByte() && bytes[p - 1] == '>'.code.toByte()
  }

  fun skipBalancedLiteral(bytes: ByteArray, openIdx: Int): Int {
    var depth = 0
    var p = openIdx
    val n = bytes.size
    while (p < n) {
      val ch = bytes[p].toInt().toChar()
      if (ch == '\\') {
        p += 2
        continue
      }
      if (ch == '(') depth++
      else if (ch == ')') {
        depth--
        if (depth <= 0) return p + 1
      }
      p++
    }
    return n
  }

  fun readPdfNameToken(bytes: ByteArray, start: Int): Pair<String, Int> {
    val sb = StringBuilder(24)
    var pos = start
    val n = bytes.size
    while (pos < n && !isPdfDelimiter(bytes[pos]) && sb.length < 32) {
      val ch = bytes[pos].toInt() and 0xFF
      if (ch == '#'.code && pos + 2 < n) {
        val hi = hexDigit(bytes[pos + 1])
        val lo = hexDigit(bytes[pos + 2])
        if (hi >= 0 && lo >= 0) {
          sb.append(((hi shl 4) or lo).toChar())
          pos += 3
          continue
        }
      }
      sb.append(ch.toChar())
      pos++
    }
    return sb.toString() to pos
  }

  fun isPdfDelimiter(b: Byte): Boolean =
    when (b.toInt().toChar()) {
      ' ', '\t', '\r', '\n', '\u000C', '\u0000',
      '(', ')', '<', '>', '[', ']', '{', '}', '/', '%',
      -> true
      else -> false
    }

  private fun isWhitespace(b: Byte): Boolean =
    when (b.toInt().toChar()) {
      ' ', '\t', '\r', '\n', '\u000C', '\u0000' -> true
      else -> false
    }

  private fun hexDigit(byte: Byte): Int =
    when (val c = byte.toInt().toChar()) {
      in '0'..'9' -> c - '0'
      in 'a'..'f' -> c - 'a' + 10
      in 'A'..'F' -> c - 'A' + 10
      else -> -1
    }

  fun matchesAscii(bytes: ByteArray, offset: Int, word: String): Boolean {
    if (offset + word.length > bytes.size) return false
    for (j in word.indices) {
      if (bytes[offset + j] != word[j].code.toByte()) return false
    }
    return true
  }

  fun indexOfAscii(bytes: ByteArray, needle: String, from: Int, toExclusive: Int): Int {
    val m = needle.length
    val maxStart = toExclusive - m
    if (maxStart < from) return -1
    val first = needle[0].code.toByte()
    var i = from
    while (i <= maxStart) {
      if (bytes[i] == first && matchesAscii(bytes, i, needle)) return i
      i++
    }
    return -1
  }
}
