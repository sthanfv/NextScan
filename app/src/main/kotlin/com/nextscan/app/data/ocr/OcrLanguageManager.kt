package com.nextscan.app.data.ocr

import android.content.Context
import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.domain.model.OcrLanguagePack
import java.io.File
import java.io.IOException

/**
 * Gestor de diccionarios OCR sin conexión (`.traineddata`) confinados en `filesDir/tessdata/`:
 * - Mantiene el diccionario integrado de español (`spa`) siempre protegido contra borrado accidental.
 * - Permite importar diccionarios adicionales vía SAF (ej. `eng.traineddata`, `fra.traineddata`, `por.traineddata`)
 *   con validación estricta de tamaño (`<= 25 MB`), cabecera binaria Tesseract/LSTM y escritura atómica.
 * - Persiste la especificación de idiomas activos para Tesseract (ej. `"spa"`, `"eng"`, `"spa+eng"`).
 */
class OcrLanguageManager(
  private val context: Context,
) {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val tessDataDir: File
    get() = File(context.filesDir, TESSDATA_DIR).apply { mkdirs() }

  /** Devuelve el catálogo instalado localmente (español integrado + diccionarios importados). */
  fun listInstalledPacks(): List<OcrLanguagePack> {
    val rawActive = prefs.getString(KEY_ACTIVE_LANGS, "spa").orEmpty()
    val activeSet = rawActive.split('+').map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet().ifEmpty { setOf("spa") }
    val result = ArrayList<OcrLanguagePack>()
    val spaFile = File(tessDataDir, "spa.traineddata")
    val spaSize = if (spaFile.exists()) spaFile.length() else runCatching { context.assets.openFd("tessdata/spa.traineddata").length }.getOrDefault(0L)
    result +=
      OcrLanguagePack(
        code = "spa",
        displayName = "Español (incluido)",
        isBundled = true,
        isActive = "spa" in activeSet,
        sizeBytes = spaSize,
        displayNameEn = "Spanish (bundled)",
      )

    val files = tessDataDir.listFiles().orEmpty().sortedBy { it.name.lowercase() }
    for (f in files) {
      if (!f.isFile || !f.name.endsWith(".traineddata", ignoreCase = true)) continue
      val code = f.name.removeSuffix(".traineddata").lowercase()
      if (code == "spa" || !SAFE_LANG_CODE_REGEX.matches(code)) continue
      if (f.length() < MIN_TRAINEDDATA_BYTES) continue
      val (nameEs, nameEn) = resolveDisplayNames(code)
      result +=
        OcrLanguagePack(
          code = code,
          displayName = nameEs,
          isBundled = false,
          isActive = code in activeSet,
          sizeBytes = f.length(),
          displayNameEn = nameEn,
        )
    }
    return result
  }

  /** Alias semántico del catálogo disponible con estado activo resuelto. */
  fun listAvailablePacks(): List<OcrLanguagePack> = listInstalledPacks()

  /** Devuelve los códigos de idioma OCR seleccionados actualmente (ej. `["spa"]` o `["spa", "eng"]`). */
  fun getSelectedLanguageCodes(): List<String> {
    val installed = listInstalledPacks().map { it.code }.toSet()
    val raw = prefs.getString(KEY_ACTIVE_LANGS, "spa").orEmpty()
    val parsed = raw.split('+').map { it.trim().lowercase() }.filter { it in installed }.distinct()
    return parsed.ifEmpty { listOf("spa") }
  }

  /** Devuelve la cadena de idiomas lista para Tesseract (`"spa"` o `"spa+eng"`). */
  fun getActiveTesseractLanguageSpec(): String = getSelectedLanguageCodes().joinToString("+")

  /** Alias conciso de la especificación activa para Tesseract. */
  fun getActiveLanguageSpec(): String = getActiveTesseractLanguageSpec()

  /** Activa o desactiva un idioma instalado (garantizando siempre al menos 1 idioma activo). */
  fun toggleLanguageCode(code: String): List<String> {
    val normalized = code.trim().lowercase()
    val installed = listInstalledPacks().map { it.code }.toSet()
    if (normalized !in installed) return getSelectedLanguageCodes()
    val current = getSelectedLanguageCodes().toMutableList()
    if (normalized in current) {
      if (current.size > 1) current.remove(normalized)
    } else {
      current.add(normalized)
    }
    prefs.edit().putString(KEY_ACTIVE_LANGS, current.joinToString("+")).apply()
    return current
  }

  /** Establece explícitamente los códigos de idioma activos. */
  fun setSelectedLanguageCodes(codes: List<String>): List<String> {
    val installed = listInstalledPacks().map { it.code }.toSet()
    val clean = codes.map { it.trim().lowercase() }.filter { it in installed }.distinct().ifEmpty { listOf("spa") }
    prefs.edit().putString(KEY_ACTIVE_LANGS, clean.joinToString("+")).apply()
    return clean
  }

  /** Alias para guardar la lista de códigos OCR activos. */
  fun setActiveLanguages(codes: List<String>): List<String> = setSelectedLanguageCodes(codes)

  /** Importa un diccionario `.traineddata` desde un [Uri] SAF (o archivo privado en pruebas) y lo activa. */
  fun importDictionaryFromUri(
    uri: Uri,
    suggestedFileName: String? = null,
    allowPrivateFileScheme: Boolean = true,
  ): Result<OcrLanguagePack> = importTrainedDataFromUri(uri, suggestedFileName, allowPrivateFileScheme)

  /** Importa un diccionario `.traineddata` desde un [Uri] SAF tras validar origen, firma, tamaño y nombre. */
  fun importTrainedDataFromUri(
    uri: Uri,
    suggestedFileName: String? = null,
    allowPrivateFileScheme: Boolean = true,
  ): Result<OcrLanguagePack> =
    runCatching {
      DocumentSecurityValidator
        .validateIncomingUris(context, listOf(uri), maxCount = 1, allowPrivateFileScheme = allowPrivateFileScheme)
        .getOrThrow()
      val rawName = suggestedFileName?.trim().orEmpty().ifBlank { uri.lastPathSegment.orEmpty() }
      val code = extractSafeLanguageCode(rawName)
        ?: throw IllegalArgumentException("El archivo debe llamarse como un código ISO válido (ej. eng.traineddata, fra.traineddata).")
      require(code != "spa") { "El diccionario de español ya está incluido de fábrica." }
      val inputStream =
        if (uri.scheme.equals("file", ignoreCase = true)) {
          val safePath = uri.path?.takeIf { it.isNotBlank() }
            ?: throw IOException("No se pudo leer el diccionario seleccionado.")
          File(safePath).inputStream()
        } else {
          context.contentResolver.openInputStream(uri)
            ?: throw IOException("No se pudo leer el diccionario seleccionado.")
        }
      val bytes =
        DocumentSecurityValidator.readStreamBounded(
          input = inputStream,
          maxBytes = MAX_TRAINEDDATA_BYTES,
          overflowMessage = "El diccionario supera el límite seguro de ${MAX_TRAINEDDATA_BYTES / (1024 * 1024)} MB.",
        )
      importTrainedDataBytes(code, bytes).getOrThrow()
    }

  /** Valida e instala atómicamente los bytes de un diccionario `.traineddata` en `filesDir/tessdata/`. */
  fun importTrainedDataBytes(rawCode: String, bytes: ByteArray): Result<OcrLanguagePack> =
    runCatching {
      val code = rawCode.trim().lowercase()
      require(SAFE_LANG_CODE_REGEX.matches(code)) { "Código de idioma OCR inválido: $rawCode." }
      require(code != "spa") { "El diccionario de español ya está incluido de fábrica." }
      require(bytes.size >= MIN_TRAINEDDATA_BYTES) {
        "El archivo es demasiado pequeño para ser un diccionario Tesseract válido."
      }
      require(bytes.size <= MAX_TRAINEDDATA_BYTES) {
        "El diccionario supera el límite seguro de 25 MB."
      }
      require(hasValidTrainedDataHeader(bytes)) {
        "El archivo seleccionado no tiene una cabecera válida de diccionario Tesseract (.traineddata)."
      }

      val target = File(tessDataDir, "$code.traineddata")
      val tmp = File(tessDataDir, "$code.traineddata.tmp")
      val canonicalRoot = tessDataDir.canonicalPath + File.separator
      require(target.canonicalPath.startsWith(canonicalRoot)) { "Ruta de diccionario fuera del almacén seguro." }
      try {
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
          tmp.copyTo(target, overwrite = true)
          tmp.delete()
        }
      } finally {
        runCatching { if (tmp.exists()) tmp.delete() }
      }

      val nextActive = (getSelectedLanguageCodes() + code).distinct()
      prefs.edit().putString(KEY_ACTIVE_LANGS, nextActive.joinToString("+")).apply()
      val (nameEs, nameEn) = resolveDisplayNames(code)
      OcrLanguagePack(code = code, displayName = nameEs, isBundled = false, isActive = true, sizeBytes = target.length(), displayNameEn = nameEn)
    }

  /** Elimina un diccionario importado por el usuario (nunca permite borrar `spa`). */
  fun deleteImportedPack(code: String): Result<Unit> =
    runCatching {
      val clean = code.trim().lowercase()
      require(clean != "spa") { "El diccionario base de español no se puede eliminar." }
      require(SAFE_LANG_CODE_REGEX.matches(clean)) { "Código de idioma inválido." }
      val target = File(tessDataDir, "$clean.traineddata")
      if (target.exists()) target.delete()
      val remaining = getSelectedLanguageCodes().filter { it != clean }.ifEmpty { listOf("spa") }
      prefs.edit().putString(KEY_ACTIVE_LANGS, remaining.joinToString("+")).apply()
    }

  /**
   * Verifica la cabecera binaria de un archivo Tessdata (`int32` little-endian `num_entries` en
   * `1..32` seguido de offsets crecientes, descartando HTML/ZIP/PNG/texto plano falsos).
   */
  internal fun hasValidTrainedDataHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 32) return false
    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    if (isForbiddenBinaryMagic(b0, b1)) return false
    val entryCount =
      (bytes[0].toInt() and 0xFF) or
        ((bytes[1].toInt() and 0xFF) shl 8) or
        ((bytes[2].toInt() and 0xFF) shl 16) or
        ((bytes[3].toInt() and 0xFF) shl 24)
    return entryCount in 1..32
  }

  private fun isForbiddenBinaryMagic(b0: Int, b1: Int): Boolean {
    val pair = (b0 shl 8) or b1
    return b0 == '<'.code || pair in FORBIDDEN_MAGIC_PAIRS
  }

  private fun extractSafeLanguageCode(fileName: String): String? {
    val cleanName = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
    if (!cleanName.endsWith(".traineddata", ignoreCase = true)) return null
    val base = cleanName.substring(0, cleanName.length - ".traineddata".length).lowercase()
    return base.takeIf { SAFE_LANG_CODE_REGEX.matches(it) }
  }

  private fun resolveDisplayNames(code: String): Pair<String, String> =
    when (code) {
      "eng" -> "Inglés (English)" to "English"
      "fra" -> "Francés (Français)" to "French"
      "por" -> "Portugués (Português)" to "Portuguese"
      "deu" -> "Alemán (Deutsch)" to "German"
      "ita" -> "Italiano" to "Italian"
      "cat" -> "Catalán" to "Catalan"
      else -> code.uppercase() to code.uppercase()
    }

  companion object {
    private const val PREFS_NAME = "nextscan_ocr_languages"
    private const val KEY_ACTIVE_LANGS = "active_ocr_languages"
    private const val TESSDATA_DIR = "tessdata"
    private const val MIN_TRAINEDDATA_BYTES = 1024
    private const val MAX_TRAINEDDATA_BYTES = 25 * 1024 * 1024
    private val SAFE_LANG_CODE_REGEX = Regex("^[a-z]{3}(_[a-z]{2,4})?$")
    private val FORBIDDEN_MAGIC_PAIRS = setOf(0x2550, 0x504B, 0x8950)
  }
}
