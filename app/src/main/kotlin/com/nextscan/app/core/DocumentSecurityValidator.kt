package com.nextscan.app.core

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/**
 * Escudo estricto de validación de entradas y salidas de NextScan (esquema defensivo para PDFs,
 * imágenes, URIs entrantes e integridad en disco) con traductor de errores a español cotidiano.
 */
object DocumentSecurityValidator {

  const val MAX_PDF_BYTES = 45 * 1024 * 1024
  const val MAX_STREAM_SCAN_BYTES = 180L * 1024 * 1024
  const val MAX_IMAGE_BYTES = 45 * 1024 * 1024
  const val MAX_IMPORT_PDF_BATCH = 12
  const val MAX_IMPORT_IMAGE_BATCH = 50
  const val MAX_IMAGE_DIMENSION_PX = 12_000
  const val MAX_IMAGE_PIXELS = 64_000_000L
  private const val MIN_PDF_BYTES = 14
  private const val HEADER_SCAN_WINDOW = 1024
  private const val TRAILER_SCAN_WINDOW = 4096

  private val SCRIPT_TOKENS = setOf("JavaScript", "JS")
  private val LAUNCH_TOKENS = setOf("Launch")
  private val EXTERNAL_ACTION_TOKENS =
    setOf("SubmitForm", "ImportData", "GoToR", "GoToE", "RichMedia", "XFA")

  /** Valida esquema, autoridad y cantidad de URIs entrantes desde otras aplicaciones o almacenamiento. */
  fun validateIncomingUris(
    context: Context,
    uris: List<Uri>,
    maxCount: Int,
    allowPrivateFileScheme: Boolean = false,
  ): Result<List<Uri>> {
    val unique = uris.distinct()
    if (unique.isEmpty()) {
      return Result.failure(IllegalArgumentException("No se seleccionó ningún archivo."))
    }
    if (unique.size > maxCount) {
      return Result.failure(
        IllegalArgumentException("Puedes procesar hasta $maxCount archivos a la vez. Elige un grupo más pequeño."),
      )
    }
    val ownAuthority = "${context.packageName}.fileprovider"
    val privateRoots =
      listOf(
        context.filesDir.canonicalPath + File.separator,
        context.cacheDir.canonicalPath + File.separator,
      )
    for (uri in unique) {
      val scheme = uri.scheme?.lowercase().orEmpty()
      when (scheme) {
        "content" -> {
          if (uri.authority.equals(ownAuthority, ignoreCase = true)) {
            return Result.failure(
              SecurityException("Por tu seguridad, no se permite reimportar un enlace interno de la propia aplicación."),
            )
          }
        }
        "file" -> {
          val path = uri.path
          val isInsidePrivate =
            allowPrivateFileScheme && !path.isNullOrBlank() &&
              runCatching {
                val canonical = File(path).canonicalPath
                privateRoots.any { canonical.startsWith(it) }
              }.getOrDefault(false)
          if (!isInsidePrivate) {
            return Result.failure(
              SecurityException("El origen del archivo elegido no es seguro o no es compatible."),
            )
          }
        }
        else -> {
          return Result.failure(
            SecurityException("El origen del archivo elegido no es seguro o no es compatible."),
          )
        }
      }
    }
    return Result.success(unique)
  }

  /** Lee un flujo de entrada con tope estricto de bytes para impedir agotamiento de RAM (OOM). */
  fun readStreamBounded(
    input: InputStream,
    maxBytes: Int,
    overflowMessage: String = "El archivo supera el límite seguro de ${maxBytes / (1024 * 1024)} MB.",
  ): ByteArray =
    input.use { stream ->
      val out = ByteArrayOutputStream()
      val buf = ByteArray(16 * 1024)
      var total = 0
      while (true) {
        val read = stream.read(buf)
        if (read <= 0) break
        total += read
        if (total > maxBytes) throw IllegalArgumentException(overflowMessage)
        out.write(buf, 0, read)
      }
      out.toByteArray()
    }

  /**
   * Valida estrictamente un documento PDF antes de abrirlo, guardarlo o editarlo:
   * firma `%PDF-`, cierre `%%EOF`, cifrado `/Encrypt` y bloqueo de instrucciones activas peligrosas.
   */
  fun validatePdfBytes(bytes: ByteArray, maxBytes: Int = MAX_PDF_BYTES): Result<Unit> {
    if (bytes.isEmpty()) {
      return Result.failure(IllegalArgumentException("El archivo está vacío. Verifica que se haya descargado completo."))
    }
    if (bytes.size > maxBytes) {
      val mb = maxBytes / (1024 * 1024)
      return Result.failure(
        IllegalArgumentException("El archivo supera el límite seguro de $mb MB. Divide el documento en partes más pequeñas."),
      )
    }
    if (bytes.size < MIN_PDF_BYTES || hasLeadingNullBytes(bytes)) {
      return Result.failure(IllegalArgumentException("El archivo elegido no es un documento PDF válido."))
    }
    if (!hasValidPdfHeader(bytes)) {
      return Result.failure(IllegalArgumentException("El archivo elegido no es un documento PDF válido."))
    }
    if (!hasPdfEofMarker(bytes)) {
      return Result.failure(
        IllegalArgumentException("El archivo PDF está incompleto o dañado. Vuelve a descargarlo e inténtalo de nuevo."),
      )
    }
    val scan = PdfDictionaryTokenScanner.scanBytes(bytes)
    return evaluateTokenScanResult(scan)
  }

  /** Valida un PDF ya almacenado en disco leyendo en memoria o en *streaming* acotado antes de entregarlo al visor. */
  fun validatePdfFile(file: File, maxBytes: Int = MAX_PDF_BYTES): Result<Unit> {
    if (!file.exists() || !file.isFile || file.length() <= 0L) {
      return Result.failure(IllegalArgumentException("El documento no existe o está vacío."))
    }
    if (file.length() > maxBytes.toLong()) {
      return validatePdfHeadAndTail(file).mapCatching {
        val scan = PdfDictionaryTokenScanner.scanFileStreaming(file, MAX_STREAM_SCAN_BYTES).getOrThrow()
        evaluateTokenScanResult(scan).getOrThrow()
      }
    }
    return runCatching { file.readBytes() }.fold(
      onSuccess = { validatePdfBytes(it, maxBytes) },
      onFailure = { err -> Result.failure(IOException(toFriendlyMessage(err, "No se pudo leer el documento."), err)) },
    )
  }

  private fun evaluateTokenScanResult(scan: PdfTokenScanResult): Result<Unit> {
    val tokens = scan.tokens
    if ("Encrypt" in tokens) {
      return Result.failure(
        SecurityException("Este documento está protegido con contraseña. Quítale la contraseña primero para abrirlo o editarlo."),
      )
    }
    if (tokens.any { it in SCRIPT_TOKENS }) {
      return Result.failure(
        SecurityException("Por tu seguridad, este archivo fue bloqueado porque contiene código activo no permitido."),
      )
    }
    if (tokens.any { it in LAUNCH_TOKENS }) {
      return Result.failure(
        SecurityException("Por tu seguridad, este archivo fue bloqueado porque intenta abrir programas externos en tu equipo."),
      )
    }
    if (tokens.any { it in EXTERNAL_ACTION_TOKENS }) {
      return Result.failure(
        SecurityException("Por tu seguridad, este archivo fue bloqueado porque contiene acciones externas o formularios no seguros."),
      )
    }
    if (scan.hasAutoTriggeredUri) {
      return Result.failure(
        SecurityException("Por tu seguridad, este archivo fue bloqueado porque intenta abrir enlaces externos automáticamente."),
      )
    }
    if (scan.hasUninspectableObjStm) {
      return Result.failure(
        SecurityException("Por tu seguridad, este PDF contiene bloques comprimidos que no pudieron verificarse."),
      )
    }
    return Result.success(Unit)
  }

  /** Verifica integridad post-escritura de un archivo PDF guardado o exportado (tamaño, cabecera y cierre). */
  fun validateOutputPdfFile(file: File, expectedSizeBytes: Long): Result<Unit> {
    if (!file.exists() || !file.isFile || file.length() != expectedSizeBytes || expectedSizeBytes < MIN_PDF_BYTES) {
      return Result.failure(IOException("No se pudo verificar que el documento se haya guardado completo."))
    }
    return validatePdfHeadAndTail(file)
  }

  /** Valida firma mágica real y dimensiones sin asignar píxeles en RAM (bloquea archivos falsos o bombas de píxeles). */
  fun validateImageBytes(bytes: ByteArray, maxBytes: Int = MAX_IMAGE_BYTES): Result<Unit> {
    if (bytes.isEmpty()) {
      return Result.failure(IllegalArgumentException("La imagen seleccionada está vacía."))
    }
    if (bytes.size > maxBytes) {
      val mb = maxBytes / (1024 * 1024)
      return Result.failure(IllegalArgumentException("La imagen supera el límite seguro de $mb MB."))
    }
    if (!hasSupportedImageSignature(bytes)) {
      return Result.failure(
        IllegalArgumentException("El archivo elegido no es una imagen válida. Solo se admiten fotos JPG, PNG, WEBP o HEIC."),
      )
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val decodedOk = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }.isSuccess
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (!decodedOk || w <= 0 || h <= 0) {
      return Result.failure(IllegalArgumentException("La imagen está dañada o no se puede leer."))
    }
    if (w > MAX_IMAGE_DIMENSION_PX || h > MAX_IMAGE_DIMENSION_PX || w.toLong() * h.toLong() > MAX_IMAGE_PIXELS) {
      return Result.failure(
        IllegalArgumentException("La imagen tiene dimensiones excesivas para procesarla de forma segura."),
      )
    }
    return Result.success(Unit)
  }

  /** Traduce errores técnicos del sistema a mensajes claros y comprensibles en español sin jerga interna. */
  fun toFriendlyMessage(error: Throwable?, fallback: String): String {
    if (error == null) return fallback
    val raw = error.message?.trim().orEmpty()
    val lower = raw.lowercase()
    return when {
      error is OutOfMemoryError ->
        "La memoria disponible del teléfono está muy llena. Cierra otras aplicaciones e inténtalo de nuevo."
      error is FileNotFoundException || lower.contains("enoent") ->
        "El archivo ya no se encuentra disponible en tu teléfono."
      lower.contains("enospc") || lower.contains("no space left") ->
        "No hay suficiente espacio libre en tu teléfono para guardar el archivo."
      lower.contains("eacces") || lower.contains("permission denied") ->
        "El sistema no concedió permiso para acceder al archivo o carpeta seleccionada."
      raw.isBlank() || looksTechnical(raw) -> fallback
      else -> raw
    }
  }

  private fun validatePdfHeadAndTail(file: File): Result<Unit> =
    runCatching {
      RandomAccessFile(file, "r").use { raf ->
        val len = raf.length()
        val headSize = minOf(len, HEADER_SCAN_WINDOW.toLong()).toInt()
        val head = ByteArray(headSize)
        raf.readFully(head)
        if (!hasValidPdfHeader(head)) {
          throw IllegalArgumentException("El archivo elegido no es un documento PDF válido.")
        }
        val tailSize = minOf(len, TRAILER_SCAN_WINDOW.toLong()).toInt()
        val tail = ByteArray(tailSize)
        raf.seek(len - tailSize)
        raf.readFully(tail)
        if (!hasPdfEofMarker(tail)) {
          throw IllegalArgumentException("El archivo PDF está incompleto o dañado.")
        }
      }
    }

  private fun hasLeadingNullBytes(bytes: ByteArray): Boolean {
    val limit = minOf(bytes.size, 8)
    for (i in 0 until limit) {
      if (bytes[i] == 0.toByte()) return true
    }
    return false
  }

  private fun hasValidPdfHeader(bytes: ByteArray): Boolean {
    val limit = minOf(bytes.size, HEADER_SCAN_WINDOW)
    val idx = PdfDictionaryTokenScanner.indexOfAscii(bytes, "%PDF-", 0, limit)
    if (idx < 0 || idx + 7 >= bytes.size) return false
    val major = bytes[idx + 5].toInt().toChar()
    val dot = bytes[idx + 6].toInt().toChar()
    val minor = bytes[idx + 7].toInt().toChar()
    return (major == '1' || major == '2') && dot == '.' && minor in '0'..'9'
  }

  private fun hasPdfEofMarker(bytes: ByteArray): Boolean {
    val start = (bytes.size - TRAILER_SCAN_WINDOW).coerceAtLeast(0)
    return PdfDictionaryTokenScanner.indexOfAscii(bytes, "%%EOF", start, bytes.size) >= 0
  }

  private fun hasSupportedImageSignature(b: ByteArray): Boolean {
    if (b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()) return true
    val isPng =
      b.size >= 8 && b[0] == 0x89.toByte() && b[1] == 0x50.toByte() && b[2] == 0x4E.toByte() &&
        b[3] == 0x47.toByte() && b[4] == 0x0D.toByte() && b[5] == 0x0A.toByte() &&
        b[6] == 0x1A.toByte() && b[7] == 0x0A.toByte()
    if (isPng) return true
    val isWebp =
      b.size >= 12 &&
        b[0] == 'R'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte() && b[3] == 'F'.code.toByte() &&
        b[8] == 'W'.code.toByte() && b[9] == 'E'.code.toByte() && b[10] == 'B'.code.toByte() && b[11] == 'P'.code.toByte()
    if (isWebp) return true
    return b.size >= 12 &&
      b[4] == 'f'.code.toByte() && b[5] == 't'.code.toByte() && b[6] == 'y'.code.toByte() && b[7] == 'p'.code.toByte()
  }

  private fun looksTechnical(msg: String): Boolean =
    msg.contains("Exception") ||
      msg.contains("java.") ||
      msg.contains("kotlin.") ||
      msg.contains("android.") ||
      msg.contains("NullPointer") ||
      msg.contains("FileProvider") ||
      msg.contains("cargo ndk")
}
