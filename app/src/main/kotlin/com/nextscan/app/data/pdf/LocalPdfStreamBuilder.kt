package com.nextscan.app.data.pdf

import java.io.ByteArrayOutputStream
import java.util.Locale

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

  fun addCustomStreamObject(dict: String, bytes: ByteArray): Int {
    val id = nextId++
    offsets[id] = out.size()
    writeAscii("$id 0 obj\n$dict\nstream\n")
    out.write(bytes)
    writeAscii("\nendstream\nendobj\n")
    return id
  }

  fun finish(rootId: Int): ByteArray {
    val maxId = nextId - 1
    val xrefOffset = out.size()
    writeAscii("xref\n0 ${maxId + 1}\n0000000000 65535 f \n")
    for (id in 1..maxId) {
      writeAscii(String.format(Locale.US, "%010d 00000 n \n", offsets[id] ?: 0))
    }
    writeAscii("trailer\n<< /Size ${maxId + 1} /Root $rootId 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
    return out.toByteArray()
  }

  private fun writeAscii(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))

  companion object {
    /** Codifica texto UTF-8 español a literal PDF `WinAnsiEncoding` (`Windows-1252`) seguro. */
    fun pdfWinAnsiLiteral(text: String): String {
      val sb = StringBuilder("(")
      for (ch in text) {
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

    /**
     * Ajusta líneas de texto en español dentro de un ancho máximo expresado en puntos PDF.
     * Si una palabra indivisible (radicado, URL o correo) excede el ancho útil, la divide
     * por caracteres para que jamás desborde celdas de tablas ni márgenes de página.
     */
    fun wrapText(text: String, maxWidthPt: Float, fontPt: Float): List<String> {
      val safeMaxW = if (maxWidthPt.isFinite()) maxWidthPt.coerceAtLeast(fontPt * 1.4f) else 200f
      val safeFontPt = if (fontPt.isFinite()) fontPt.coerceIn(5f, 72f) else 11f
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
  }
}
