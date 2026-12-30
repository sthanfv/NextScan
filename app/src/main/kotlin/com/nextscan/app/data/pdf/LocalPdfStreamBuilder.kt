package com.nextscan.app.data.pdf

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.Deflater

/**
 * Constructor binario de objetos PDF 1.4 (`xref` exacto en bytes) y utilidades de texto
 * `WinAnsiEncoding` para soporte completo de español (`áéíóúñÑ¿¡`) en el respaldo puro Kotlin.
 */
internal class LocalPdfStreamBuilder {
  private val out = ByteArrayOutputStream()
  private val offsets = HashMap<Int, Int>()
  private var nextId = 1

  init {
    writeAscii("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
  }

  fun reserveId(): Int = nextId++

  fun putReservedObject(id: Int, body: String) {
    offsets[id] = out.size()
    writeAscii("$id 0 obj\n$body\nendobj\n")
  }

  fun addObject(body: String): Int {
    val id = nextId++
    putReservedObject(id, body)
    return id
  }

  fun addStreamObject(bytes: ByteArray): Int =
    addCustomStreamObject("<< /Length ${bytes.size} >>", bytes)

  /** Escribe un stream comprimido con `/FlateDecode` cuando reduce el tamaño respecto a los bytes crudos. */
  fun addCompressedStreamObject(bytes: ByteArray): Int {
    if (bytes.size < 64) return addStreamObject(bytes)
    val compressed = deflateBytes(bytes)
    return if (compressed != null && compressed.size + 24 < bytes.size) {
      addCustomStreamObject("<< /Filter /FlateDecode /Length ${compressed.size} >>", compressed)
    } else {
      addStreamObject(bytes)
    }
  }

  fun addCustomStreamObject(dict: String, bytes: ByteArray): Int {
    val id = nextId++
    offsets[id] = out.size()
    writeAscii("$id 0 obj\n$dict\nstream\n")
    out.write(bytes)
    writeAscii("\nendstream\nendobj\n")
    return id
  }

  fun finish(rootId: Int, infoId: Int? = null): ByteArray {
    val maxId = nextId - 1
    val fileIdHex = computeHexFileId(out.toByteArray())
    val xrefOffset = out.size()
    writeAscii("xref\n0 ${maxId + 1}\n0000000000 65535 f \n")
    for (id in 1..maxId) {
      writeAscii(String.format(Locale.US, "%010d 00000 n \n", offsets[id] ?: 0))
    }
    val infoPart = infoId?.let { "/Info $it 0 R " }.orEmpty()
    writeAscii(
      "trailer\n<< /Size ${maxId + 1} /Root $rootId 0 R $infoPart/ID [<$fileIdHex> <$fileIdHex>] >>\n" +
        "startxref\n$xrefOffset\n%%EOF\n",
    )
    return out.toByteArray()
  }

  private fun computeHexFileId(bodyBytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bodyBytes)
    val sb = StringBuilder(32)
    for (i in 0 until 16) {
      sb.append(String.format(Locale.US, "%02X", digest[i].toInt() and 0xFF))
    }
    return sb.toString()
  }

  private fun writeAscii(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))

  companion object {
    /** Codifica texto UTF-8 español/inglés a literal PDF `WinAnsiEncoding` (`Windows-1252`) seguro. */
    fun pdfWinAnsiLiteral(text: String): String {
      val normalized = normalizeForWinAnsi(text)
      val sb = StringBuilder("(")
      for (ch in normalized) {
        val code = when (ch) {
          '\u20AC' -> 0x80
          '\u201C' -> 0x93
          '\u201D' -> 0x94
          '\u2018' -> 0x91
          '\u2019' -> 0x92
          '\u2013' -> 0x96
          '\u2014' -> 0x97
          '\u2022' -> 0x95
          '\u2026' -> 0x85
          '\u2030' -> 0x89
          '\u2039' -> 0x8B
          '\u203A' -> 0x9B
          '\u2122' -> 0x99
          else -> if (ch.code in 0x20..0xFF) ch.code else '?'.code
        }
        when (code) {
          '('.code, ')'.code, '\\'.code -> sb.append('\\').append(code.toChar())
          in 0x20..0x7E -> sb.append(code.toChar())
          else -> sb.append(String.format(Locale.US, "\\%03o", code))
        }
      }
      return sb.append(')').toString()
    }

    /** Normaliza símbolos Unicode comunes fuera de WinAnsi para evitar cajas o signos `?` en lectores externos. */
    fun normalizeForWinAnsi(text: String): String {
      val out = StringBuilder(text.length)
      for (ch in text) {
        when (ch) {
          '\t' -> out.append("    ")
          '\u00A0' -> out.append(' ')
          '\u200B', '\uFEFF', '\u00AD' -> Unit
          '\u2713', '\u2714' -> out.append("[OK]")
          '\u2717', '\u2718' -> out.append("[X]")
          '\u2264' -> out.append("<=")
          '\u2265' -> out.append(">=")
          '\u2260' -> out.append("!=")
          '\u2192' -> out.append("->")
          '\u2190' -> out.append("<-")
          '\u2194' -> out.append("<->")
          '\u2212' -> out.append('-')
          '\uFB01' -> out.append("fi")
          '\uFB02' -> out.append("fl")
          '\u25AA', '\u25CF', '\u25E6' -> out.append('\u2022')
          else -> out.append(ch)
        }
      }
      return out.toString()
    }

    /**
     * Ajusta líneas de texto en español dentro de un ancho máximo expresado en puntos PDF.
     * Si una palabra indivisible (radicado, URL o correo) excede el ancho útil, la divide
     * por caracteres para que jamás desborde celdas de tablas ni márgenes de página.
     */
    fun wrapText(text: String, maxWidthPt: Float, fontPt: Float): List<String> {
      val safeMaxW = if (maxWidthPt.isFinite()) maxWidthPt.coerceAtLeast(fontPt * 1.4f) else 200f
      val safeFontPt = if (fontPt.isFinite()) fontPt.coerceIn(5f, 200f) else 11f
      val out = mutableListOf<String>()
      for (paragraph in text.split('\n')) {
        if (paragraph.isBlank()) {
          out.add("")
          continue
        }
        var current = StringBuilder()
        for (rawWord in paragraph.split(' ')) {
          if (rawWord.isEmpty()) continue
          val chunks = splitOverlongToken(rawWord, safeMaxW, safeFontPt)
          for (word in chunks) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (current.isNotEmpty() && estimateLineWidthPt(candidate, safeFontPt) > safeMaxW) {
              out.add(current.toString())
              current = StringBuilder(word)
            } else {
              current = StringBuilder(candidate)
            }
          }
        }
        if (current.isNotEmpty()) out.add(current.toString())
      }
      return out
    }

    private fun splitOverlongToken(token: String, maxWidthPt: Float, fontPt: Float): List<String> {
      if (estimateLineWidthPt(token, fontPt) <= maxWidthPt || token.length <= 1) return listOf(token)
      val parts = mutableListOf<String>()
      val buf = StringBuilder()
      for (ch in token) {
        if (buf.isNotEmpty() && estimateLineWidthPt(buf.toString() + ch, fontPt) > maxWidthPt) {
          parts.add(buf.toString())
          buf.clear()
        }
        buf.append(ch)
      }
      if (buf.isNotEmpty()) parts.add(buf.toString())
      return parts
    }

    /** Estima el ancho tipográfico en puntos PDF para centrar, alinear a derecha y ajustar líneas. */
    fun estimateLineWidthPt(line: String, fontPt: Float): Float {
      var units = 0f
      for (ch in line) {
        units += when {
          ch == ' ' -> 0.28f
          ch in "ilI.,;:|!'`" -> 0.28f
          ch in "mwMW@" -> 0.78f
          ch.isUpperCase() -> 0.62f
          else -> 0.52f
        }
      }
      return units * fontPt
    }

    /** Comprime bytes con zlib/FlateDecode estándar ISO 32000. */
    fun deflateBytes(raw: ByteArray): ByteArray? {
      val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
      return try {
        deflater.setInput(raw)
        deflater.finish()
        val bos = ByteArrayOutputStream(raw.size)
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
          val n = deflater.deflate(buf)
          if (n <= 0) break
          bos.write(buf, 0, n)
        }
        bos.toByteArray()
      } catch (_: Throwable) {
        null
      } finally {
        deflater.end()
      }
    }

    /** Detecta el espacio de color real (`/DeviceGray`, `/DeviceCMYK` o `/DeviceRGB`) leyendo el marcador SOF del JPEG. */
    fun detectJpegColorSpace(bytes: ByteArray): String {
      if (bytes.size < 4 || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return "DeviceRGB"
      var i = 2
      while (i + 3 < bytes.size) {
        if (bytes[i] != 0xFF.toByte()) {
          i++
          continue
        }
        while (i < bytes.size && bytes[i] == 0xFF.toByte()) i++
        if (i >= bytes.size) break
        val marker = bytes[i].toInt() and 0xFF
        i++
        if (marker == 0xD9 || marker == 0xDA) break
        if (marker in 0xD0..0xD7 || marker == 0x01) continue
        if (i + 1 >= bytes.size) break
        val segLen = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
        if (segLen < 2 || i + segLen > bytes.size) break
        val isSof = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
        if (isSof && segLen >= 8) {
          return when (bytes[i + 7].toInt() and 0xFF) {
            1 -> "DeviceGray"
            4 -> "DeviceCMYK"
            else -> "DeviceRGB"
          }
        }
        i += segLen
      }
      return "DeviceRGB"
    }
  }
}
