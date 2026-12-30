package com.nextscan.app.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.Inflater

/**
 * Resultado del escaneo estructural endurecido de tokens PDF:
 * incluye nombres decodificados (con escapes `#XX`), detección contextual de `/URI` disparado
 * automáticamente por `/OpenAction`/`/AA` y alerta si existe un flujo `/ObjStm` no inspeccionable.
 */
internal data class PdfTokenScanResult(
  val tokens: Set<String>,
  val hasUninspectableObjStm: Boolean,
  val hasAutoTriggeredUri: Boolean = false,
)

/**
 * Escáner léxico endurecido de diccionarios PDF (tiempo lineal `O(n)` sin ReDoS):
 * - Respeta comentarios `%...` y cadenas literales `(...)` para impedir evasión por `% stream\n` o `(stream\n)`.
 * - Rastrea anidamiento `<< ... >>` para no perder `/ObjStm` cuando el diccionario incluye subdiccionarios.
 * - Verifica contextualmente si `/OpenAction` o `/AA` invocan un `/URI` (en línea o indirecto) sin bloquear
 *   enlaces clicables normales combinados con un destino de apertura inocuo (`/OpenAction [3 0 R /Fit]`).
 * - Descomprime e inspecciona de forma acotada (máx. 16 MB, anti-zip-bomb) flujos `/ObjStm` PDF 1.5+.
 */
internal object PdfDictionaryTokenScanner {

  private const val MAX_OBJSTM_INFLATED_BYTES = 16 * 1024 * 1024
  private const val STREAM_CHUNK_BYTES = 256 * 1024
  private const val STREAM_OVERLAP_BYTES = 64

  private class ScanState {
    val found = HashSet<String>()
    val autoTargetRefs = HashSet<Int>()
    var uninspectableObjStm = false
    var autoTriggeredUri = false
  }

  fun scanBytes(bytes: ByteArray): PdfTokenScanResult {
    val st = ScanState()
    val dictStarts = IntArray(64)
    var dictDepth = 0
    var lastClosedDictStart = -1
    var i = 0
    val n = bytes.size

    while (i < n) {
      val ch = bytes[i].toInt().toChar()
      when {
        ch == '%' -> {
          while (i < n && bytes[i] != '\n'.code.toByte() && bytes[i] != '\r'.code.toByte()) i++
        }
        ch == '(' -> i = skipBalancedLiteral(bytes, i)
        ch == '<' && i + 1 < n && bytes[i + 1] == '<'.code.toByte() -> {
          if (dictDepth < dictStarts.size) dictStarts[dictDepth] = i
          dictDepth++
          i += 2
        }
        ch == '>' && i + 1 < n && bytes[i + 1] == '>'.code.toByte() -> {
          if (dictDepth > 0 && --dictDepth == 0) lastClosedDictStart = dictStarts[0]
          i += 2
        }
        ch == 's' && matchesAscii(bytes, i, "stream") && precedesDictClose(bytes, i) -> {
          val headerStart = if (lastClosedDictStart >= 0) lastClosedDictStart else dictStarts[0]
          val nextPos = processStreamAt(bytes, i, headerStart, st)
          if (nextPos >= 0) {
            lastClosedDictStart = -1
            i = nextPos
          } else {
            i++
          }
        }
        ch == '/' -> i = processSlashToken(bytes, i + 1, st)
        else -> i++
      }
    }

    if (!st.autoTriggeredUri && st.autoTargetRefs.isNotEmpty() && "URI" in st.found) {
      st.autoTriggeredUri = anyReferencedObjectContainsUri(bytes, st.autoTargetRefs)
    }
    return PdfTokenScanResult(st.found, st.uninspectableObjStm, st.autoTriggeredUri)
  }

  private fun processSlashToken(bytes: ByteArray, start: Int, st: ScanState): Int {
    val (token, nextPos) = readPdfNameToken(bytes, start)
    if (token.isNotEmpty()) {
      st.found.add(token)
      if ((token == "OpenAction" || token == "AA") && inspectAutoTriggerTarget(bytes, nextPos, st.autoTargetRefs)) {
        st.autoTriggeredUri = true
      }
    }
    return nextPos
  }

  private fun processStreamAt(bytes: ByteArray, streamPos: Int, headerStart: Int, st: ScanState): Int {
    val n = bytes.size
    val after = streamPos + 6
    val dataStart =
      when {
        after + 1 < n && bytes[after] == '\r'.code.toByte() && bytes[after + 1] == '\n'.code.toByte() -> after + 2
        after < n && (bytes[after] == '\n'.code.toByte() || bytes[after] == '\r'.code.toByte()) -> after + 1
        else -> return -1
      }
    val endIdx = indexOfAscii(bytes, "endstream", dataStart, n)
    val dataEnd = if (endIdx >= 0) endIdx else n
    if (isObjStmDictionary(bytes, headerStart, streamPos)) {
      val innerRes = inspectObjStmStream(bytes, dataStart, dataEnd, headerStart, streamPos, st.found)
      if (innerRes == null) st.uninspectableObjStm = true else if (innerRes) st.autoTriggeredUri = true
    }
    return if (endIdx >= 0) endIdx + 9 else n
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
      val pendingAutoRefs = HashSet<Int>()
      var hasObjStm = false
      var hasAutoUri = false
      val buf = ByteArray(STREAM_CHUNK_BYTES + STREAM_OVERLAP_BYTES)
      var carry = 0
      FileInputStream(file).use { input ->
        while (true) {
          val read = input.read(buf, carry, STREAM_CHUNK_BYTES)
          if (read <= 0) break
          val total = carry + read
          val slice = if (total == buf.size) buf else buf.copyOf(total)
          val chunkRes = scanTokensChunkSimple(slice, pendingAutoRefs)
          tokens.addAll(chunkRes.tokens)
          if (chunkRes.hasUninspectableObjStm) hasObjStm = true
          if (chunkRes.hasAutoTriggeredUri) hasAutoUri = true
          carry = minOf(STREAM_OVERLAP_BYTES, total)
          System.arraycopy(buf, total - carry, buf, 0, carry)
        }
      }
      // Regla fail-closed en streaming: si hubo /OpenAction o /AA por referencia indirecta y existe /URI
      if (!hasAutoUri && pendingAutoRefs.isNotEmpty() && "URI" in tokens) {
        hasAutoUri = true
      }
      PdfTokenScanResult(tokens, hasObjStm, hasAutoUri)
    }

  private fun scanTokensChunkSimple(bytes: ByteArray, outAutoRefs: MutableSet<Int>): PdfTokenScanResult {
    val found = HashSet<String>()
    var sawObjStm = false
    var autoUri = false
    var i = 0
    val n = bytes.size
    while (i < n) {
      val ch = bytes[i].toInt().toChar()
      when {
        ch == '%' -> while (i < n && bytes[i] != '\n'.code.toByte() && bytes[i] != '\r'.code.toByte()) i++
        ch == '(' -> i = skipBalancedLiteral(bytes, i)
        ch == '/' -> {
          val (token, nextPos) = readPdfNameToken(bytes, i + 1)
          if (token.isNotEmpty()) {
            found.add(token)
            if (token == "ObjStm") sawObjStm = true
            if ((token == "OpenAction" || token == "AA") && inspectAutoTriggerTarget(bytes, nextPos, outAutoRefs)) {
              autoUri = true
            }
          }
          i = nextPos
        }
        else -> i++
      }
    }
    return PdfTokenScanResult(found, sawObjStm, autoUri)
  }

  /** Inspecciona el valor tras `/OpenAction` o `/AA`: retorna `true` si hay `/URI` en diccionario directo. */
  private fun inspectAutoTriggerTarget(bytes: ByteArray, start: Int, outRefs: MutableSet<Int>): Boolean {
    var p = skipWsAndComments(bytes, start)
    val n = bytes.size
    if (p >= n) return false
    if (p + 1 < n && bytes[p] == '<'.code.toByte() && bytes[p + 1] == '<'.code.toByte()) {
      return inlineDictContainsUri(bytes, p)
    }
    // Referencia indirecta "N G R": diferir verificación de ese objeto específico
    val refNum = parseIndirectRefObjectNumber(bytes, p)
    if (refNum != null) outRefs.add(refNum)
    return false
  }

  private fun inlineDictContainsUri(bytes: ByteArray, openDictIdx: Int): Boolean {
    var depth = 0
    var p = openDictIdx
    val n = bytes.size
    while (p < n) {
      val ch = bytes[p].toInt().toChar()
      when {
        ch == '%' -> while (p < n && bytes[p] != '\n'.code.toByte() && bytes[p] != '\r'.code.toByte()) p++
        ch == '(' -> p = skipBalancedLiteral(bytes, p)
        ch == '<' && p + 1 < n && bytes[p + 1] == '<'.code.toByte() -> {
          depth++
          p += 2
        }
        ch == '>' && p + 1 < n && bytes[p + 1] == '>'.code.toByte() -> {
          depth--
          p += 2
          if (depth <= 0) return false
        }
        ch == '/' -> {
          val (tok, nextPos) = readPdfNameToken(bytes, p + 1)
          if (tok == "URI") return true
          p = nextPos
        }
        else -> p++
      }
    }
    return false
  }

  private fun parseIndirectRefObjectNumber(bytes: ByteArray, start: Int): Int? {
    var p = start
    val n = bytes.size
    val numStart = p
    while (p < n && bytes[p] in '0'.code.toByte()..'9'.code.toByte()) p++
    if (p == numStart || p - numStart > 9) return null
    val objNum = String(bytes, numStart, p - numStart, Charsets.ISO_8859_1).toIntOrNull() ?: return null
    p = skipWsAndComments(bytes, p)
    val genStart = p
    while (p < n && bytes[p] in '0'.code.toByte()..'9'.code.toByte()) p++
    if (p == genStart) return null
    p = skipWsAndComments(bytes, p)
    return if (p < n && bytes[p] == 'R'.code.toByte() && (p + 1 >= n || isPdfDelimiter(bytes[p + 1]))) objNum else null
  }

  private fun anyReferencedObjectContainsUri(bytes: ByteArray, targetObjs: Set<Int>): Boolean {
    val raw = String(bytes, Charsets.ISO_8859_1)
    for (id in targetObjs) {
      val m = Regex("""(?m)(?:^|\s)$id\s+\d+\s+obj\b""").find(raw) ?: continue
      val dictStart = skipWsAndComments(bytes, m.range.last + 1)
      if (dictStart + 1 < bytes.size && bytes[dictStart] == '<'.code.toByte() && bytes[dictStart + 1] == '<'.code.toByte()) {
        if (inlineDictContainsUri(bytes, dictStart)) return true
      }
    }
    return false
  }

  private fun skipWsAndComments(bytes: ByteArray, start: Int): Int {
    var p = start
    val n = bytes.size
    while (p < n) {
      if (isWhitespace(bytes[p])) {
        p++
        continue
      }
      if (bytes[p] == '%'.code.toByte()) {
        while (p < n && bytes[p] != '\n'.code.toByte() && bytes[p] != '\r'.code.toByte()) p++
        continue
      }
      break
    }
    return p
  }

  private fun isObjStmDictionary(bytes: ByteArray, dictStart: Int, streamKeywordIdx: Int): Boolean {
    if (dictStart < 0 || dictStart >= streamKeywordIdx) return false
    val header = String(bytes, dictStart, (streamKeywordIdx - dictStart).coerceAtMost(2048), Charsets.ISO_8859_1)
    return header.contains("/ObjStm")
  }

  /** Retorna `null` si no pudo inspeccionarse, `true` si contiene auto-URI, `false` si se inspeccionó sin auto-URI. */
  private fun inspectObjStmStream(
    bytes: ByteArray,
    dataStart: Int,
    dataEnd: Int,
    dictStart: Int,
    streamKeywordIdx: Int,
    targetTokens: MutableSet<String>,
  ): Boolean? {
    val header =
      if (dictStart in 0 until streamKeywordIdx) {
        String(bytes, dictStart, (streamKeywordIdx - dictStart).coerceAtMost(2048), Charsets.ISO_8859_1)
      } else {
        ""
      }
    var trimmedEnd = dataEnd
    if (trimmedEnd > dataStart && bytes[trimmedEnd - 1] == '\n'.code.toByte()) trimmedEnd--
    if (trimmedEnd > dataStart && bytes[trimmedEnd - 1] == '\r'.code.toByte()) trimmedEnd--
    if (trimmedEnd <= dataStart) return false

    val rawSlice = bytes.copyOfRange(dataStart, trimmedEnd)
    val plainBytes =
      when {
        !header.contains("/Filter") -> rawSlice
        header.contains("/FlateDecode") -> inflateBounded(rawSlice, MAX_OBJSTM_INFLATED_BYTES) ?: return null
        else -> return null
      }
    val inner = scanBytes(plainBytes)
    targetTokens.addAll(inner.tokens)
    return if (inner.hasUninspectableObjStm) null else inner.hasAutoTriggeredUri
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
      if (ch == '(') depth++ else if (ch == ')' && --depth <= 0) return p + 1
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

  fun isPdfDelimiter(b: Byte): Boolean = b.toInt().toChar() in " \t\r\n\u000C\u0000()<>[]{}/%"

  private fun isWhitespace(b: Byte): Boolean = b.toInt().toChar() in " \t\r\n\u000C\u0000"

  private fun hexDigit(byte: Byte): Int =
    when (val c = byte.toInt().toChar()) {
      in '0'..'9' -> c - '0'
      in 'a'..'f' -> c - 'a' + 10
      in 'A'..'F' -> c - 'A' + 10
      else -> -1
    }

  fun matchesAscii(bytes: ByteArray, offset: Int, word: String): Boolean {
    if (offset + word.length > bytes.size) return false
    for (j in word.indices) if (bytes[offset + j] != word[j].code.toByte()) return false
    return true
  }

  fun indexOfAscii(bytes: ByteArray, needle: String, from: Int, toExclusive: Int): Int {
    val maxStart = toExclusive - needle.length
    if (maxStart < from) return -1
    val first = needle[0].code.toByte()
    for (i in from..maxStart) if (bytes[i] == first && matchesAscii(bytes, i, needle)) return i
    return -1
  }
}
