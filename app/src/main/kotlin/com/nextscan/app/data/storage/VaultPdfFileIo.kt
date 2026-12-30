package com.nextscan.app.data.storage

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Utilidades de E/S confinadas para la bóveda PDF de NextScan:
 * conteo ligero de páginas, sanitización de nombres, verificación canónica de rutas y lectura/escritura SAF.
 */
internal object VaultPdfFileIo {
  fun countPdfPagesLightweight(file: File, engine: NativeScanEngine): Int {
    val viaRenderer =
      runCancelSafeCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { it.pageCount }
        }
      }.getOrDefault(0)
    if (viaRenderer > 0) return viaRenderer
    if (file.length() > DocumentVaultRepository.MAX_SAFE_LOW_RAM_PDF_BYTES) return 0
    val bytes = runCancelSafeCatching { file.readBytes() }.getOrNull() ?: return 0
    return engine.inspectPdfPageCount(bytes).getOrDefault(0)
  }

  fun requireConfinedDocumentFile(docsDir: File, filePath: String): File {
    val file = File(filePath)
    val canonicalRoot = docsDir.canonicalPath + File.separator
    if (!file.canonicalPath.startsWith(canonicalRoot)) {
      throw SecurityException("Por tu seguridad, solo se pueden abrir archivos guardados dentro de NextScan.")
    }
    return file
  }

  fun queryDisplayName(context: Context, uri: Uri): String? =
    runCancelSafeCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      }
    }.getOrNull()

  fun uniquePdfFile(docsDir: File, baseName: String): File {
    var candidate = File(docsDir, "$baseName.pdf")
    var suffix = 2
    while (candidate.exists() && suffix < 1000) {
      candidate = File(docsDir, "${baseName}_$suffix.pdf")
      suffix++
    }
    return if (candidate.exists()) File(docsDir, "${baseName}_${UUID.randomUUID().toString().take(8)}.pdf") else candidate
  }

  fun sanitizeFileName(raw: String): String =
    raw.trim()
      .removeSuffix(".pdf")
      .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_\\- ]"), "_")
      .replace(Regex("\\s+"), " ")
      .take(48)

  fun readUriBytesBounded(context: Context, uri: Uri, maxBytes: Int): Result<Pair<String, ByteArray>> =
    runCancelSafeCatching {
      DocumentSecurityValidator.validateIncomingUris(context, listOf(uri), maxCount = 1, allowPrivateFileScheme = true).getOrThrow()
      val name = queryDisplayName(context, uri) ?: "archivo_${System.currentTimeMillis() / 1000}"
      val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("No fue posible leer el archivo elegido. Verifica que siga disponible en tu teléfono.")
      val out = ByteArrayOutputStream()
      val buf = ByteArray(32 * 1024)
      var total = 0
      input.use { stream ->
        while (true) {
          val read = stream.read(buf)
          if (read <= 0) break
          total += read
          if (total > maxBytes) {
            throw IllegalArgumentException("El archivo supera el límite seguro de ${maxBytes / (1024 * 1024)} MB.")
          }
          out.write(buf, 0, read)
        }
      }
      val bytes = out.toByteArray()
      if (bytes.isEmpty()) throw IOException("El archivo elegido está vacío.")
      name to bytes
    }

  fun exportPdfToSafUri(context: Context, docsDir: File, sourcePath: String, destUri: Uri): Result<Unit> =
    runCancelSafeCatching {
      val src = requireConfinedDocumentFile(docsDir, sourcePath)
      DocumentSecurityValidator.validatePdfFile(src).getOrThrow()
      val out = context.contentResolver.openOutputStream(destUri)
        ?: throw IOException("No se pudo guardar en la carpeta elegida. Prueba con otra ubicación.")
      val copied =
        out.use { stream ->
          val n = src.inputStream().use { input -> input.copyTo(stream) }
          stream.flush()
          n
        }
      if (copied != src.length()) throw IOException("La copia no se guardó completa. Verifica el espacio libre.")
    }

  fun writeBytesToSafUri(context: Context, bytes: ByteArray, destUri: Uri): Result<Unit> =
    runCancelSafeCatching {
      val out = context.contentResolver.openOutputStream(destUri)
        ?: throw IOException("No se pudo guardar en la carpeta elegida.")
      out.use {
        it.write(bytes)
        it.flush()
      }
    }
}
