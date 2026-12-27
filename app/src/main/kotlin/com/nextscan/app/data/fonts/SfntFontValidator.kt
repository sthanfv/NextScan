package com.nextscan.app.data.fonts

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Validador estructural defensivo de archivos tipográficos SFNT (`.ttf` / `.otf`) en Kotlin puro.
 * Actúa como primera barrera antes de pasar bytes a Rust o `Typeface`, bloqueando respuestas HTML,
 * ejecutables, archivos truncados, desbordamientos de tablas o fuentes sin tablas esenciales.
 */
object SfntFontValidator {

  const val MAX_FONT_BYTES: Int = 2 * 1024 * 1024
  private const val MIN_FONT_BYTES: Int = 256
  private val REQUIRED_TABLES = setOf("head", "hhea", "maxp", "cmap", "name")

  /**
   * Verifica firma mágica SFNT, conteo de tablas, límites de punteros sin solapamientos fuera de
   * rango y presencia de tablas tipográficas obligatorias. Devuelve etiqueta limpia o falla en español.
   */
  fun validateStructure(bytes: ByteArray, fallbackName: String = "Fuente"): Result<String> {
    if (bytes.size < MIN_FONT_BYTES) {
      return Result.failure(IllegalArgumentException("El archivo de fuente está vacío o incompleto."))
    }
    if (bytes.size > MAX_FONT_BYTES) {
      return Result.failure(IllegalArgumentException("El archivo de fuente supera el límite seguro de 2 MB."))
    }
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
    val sfntVersion = buf.int
    val isTrueType = sfntVersion == 0x00010000 || sfntVersion == 0x74727565 // 'true'
    val isOpenType = sfntVersion == 0x4F54544F // 'OTTO'
    if (!isTrueType && !isOpenType) {
      return Result.failure(
        IllegalArgumentException("El archivo recibido no es una fuente TrueType u OpenType válida."),
      )
    }

    val numTables = buf.short.toInt() and 0xFFFF
    if (numTables !in 5..96) {
      return Result.failure(IllegalArgumentException("Directorio de tablas tipográficas fuera de rango seguro."))
    }
    // Saltar searchRange, entrySelector y rangeShift (6 bytes)
    buf.position(12)
    val directoryEnd = 12 + numTables * 16
    if (bytes.size < directoryEnd) {
      return Result.failure(IllegalArgumentException("El encabezado de la fuente está truncado."))
    }

    val presentTables = HashSet<String>(numTables)
    var nameTableOffset = -1
    var nameTableLength = 0

    repeat(numTables) {
      val tagBytes = ByteArray(4)
      buf.get(tagBytes)
      val tag = String(tagBytes, Charsets.US_ASCII)
      buf.int // checkSum
      val offset = buf.int.toLong() and 0xFFFFFFFFL
      val length = buf.int.toLong() and 0xFFFFFFFFL

      if (offset < directoryEnd || length <= 0L || offset + length > bytes.size.toLong()) {
        return Result.failure(
          IllegalArgumentException("La tabla «$tag» de la fuente apunta fuera de los límites del archivo."),
        )
      }
      presentTables += tag
      if (tag == "name") {
        nameTableOffset = offset.toInt()
        nameTableLength = length.toInt()
      }
    }

    val missing = REQUIRED_TABLES - presentTables
    if (missing.isNotEmpty()) {
      return Result.failure(
        IllegalArgumentException("La fuente no incluye tablas tipográficas obligatorias (${missing.joinToString()})."),
      )
    }

    val parsedFamily =
      if (nameTableOffset > 0 && nameTableLength >= 18) {
        extractAsciiFamilyFromNameTable(bytes, nameTableOffset, nameTableLength)
      } else {
        null
      }
    val clean = sanitizeFontFamilyLabel(parsedFamily ?: fallbackName)
    return Result.success(clean.ifBlank { "Fuente verificada" })
  }

  /** Limpia un nombre de familia dejando solo caracteres alfanuméricos, espacios y guiones seguros. */
  fun sanitizeFontFamilyLabel(raw: String): String =
    raw
      .replace(Regex("[^A-Za-z0-9ÁÉÍÓÚáéíóúÑñ _-]"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
      .take(44)

  private fun extractAsciiFamilyFromNameTable(bytes: ByteArray, offset: Int, length: Int): String? =
    runCatching {
      val buf = ByteBuffer.wrap(bytes, offset, length).order(ByteOrder.BIG_ENDIAN)
      buf.short // format
      val count = (buf.short.toInt() and 0xFFFF).coerceAtMost(128)
      val stringOffset = buf.short.toInt() and 0xFFFF
      for (i in 0 until count) {
        if (buf.remaining() < 12) break
        val platformId = buf.short.toInt() and 0xFFFF
        buf.short // encodingId
        buf.short // languageId
        val nameId = buf.short.toInt() and 0xFFFF
        val strLen = buf.short.toInt() and 0xFFFF
        val strRel = buf.short.toInt() and 0xFFFF
        if ((nameId == 16 || nameId == 1) && strLen in 2..96) {
          val absStart = offset + stringOffset + strRel
          if (absStart >= offset && absStart + strLen <= offset + length) {
            val rawStr =
              if (platformId == 3 || platformId == 0) {
                String(bytes, absStart, strLen, Charsets.UTF_16BE)
              } else {
                String(bytes, absStart, strLen, Charsets.ISO_8859_1)
              }
            val clean = sanitizeFontFamilyLabel(rawStr)
            if (clean.length >= 2) return@runCatching clean
          }
        }
      }
      null
    }.getOrNull()
}
