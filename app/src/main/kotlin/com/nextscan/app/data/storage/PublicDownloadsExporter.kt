package com.nextscan.app.data.storage

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.core.runSuspendCatching
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Respaldo nativo directo a `Descargas/NextScan/` (`MediaStore.Downloads` en Android 10+,
 * almacenamiento privado de la app en Android 8–9) para guardar copias PDF y respaldos ZIP
 * incluso en teléfonos donde el selector del sistema (`DocumentsUI`) está deshabilitado.
 */
object PublicDownloadsExporter {

  private const val SUBDIR = "NextScan"

  /** Guarda una copia del PDF en `Descargas/NextScan/` sin depender de `DocumentsUI`. */
  suspend fun savePdfToDownloads(context: Context, entry: PdfDocumentEntry): Result<String> =
    withContext(Dispatchers.IO) {
      runSuspendCatching {
        val src = File(entry.filePath)
        DocumentSecurityValidator.validatePdfFile(src).getOrThrow()
        val fileName = "${entry.displayName}.pdf"
        writeBytesToDownloads(context, fileName, "application/pdf") { out ->
          src.inputStream().use { input -> input.copyTo(out) }
        }
        "Descargas/$SUBDIR/$fileName"
      }
    }

  /** Guarda copias visibles de varios PDFs en `Descargas/NextScan/` en lote y devuelve el total exportado. */
  suspend fun saveMultiplePdfsToDownloads(
    context: Context,
    entries: List<PdfDocumentEntry>,
  ): Result<Int> =
    withContext(Dispatchers.IO) {
      if (entries.isEmpty()) {
        return@withContext Result.failure(IllegalArgumentException("Selecciona al menos un documento para guardar."))
      }
      runSuspendCatching {
        var exported = 0
        for (entry in entries) {
          currentCoroutineContext().ensureActive()
          savePdfToDownloads(context, entry).getOrThrow()
          exported++
          yield()
        }
        exported
      }
    }

  /** Exporta todos los PDFs, carpetas e índice OCR en un archivo ZIP dentro de `Descargas/NextScan/`. */
  suspend fun exportVaultZipToDownloads(
    context: Context,
    fileName: String,
  ): Result<Pair<Int, String>> =
    withContext(Dispatchers.IO) {
      runSuspendCatching {
        val docsDir = File(context.filesDir, "documents")
        val metadataStore = VaultMetadataStore { docsDir }
        val ocrIndexStore = VaultOcrIndexStore { docsDir }
        val backupManager = VaultBackupManager(context, { docsDir }, metadataStore, ocrIndexStore)
        var exportedCount = 0
        writeBytesToDownloads(context, fileName, "application/zip") { out ->
          exportedCount = backupManager.writeVaultBackupToStream(out)
        }
        exportedCount to "Descargas/$SUBDIR/$fileName"
      }
    }

  private suspend fun writeBytesToDownloads(
    context: Context,
    fileName: String,
    mimeType: String,
    writer: suspend (java.io.OutputStream) -> Unit,
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val values =
        ContentValues().apply {
          put(MediaStore.Downloads.DISPLAY_NAME, fileName)
          put(MediaStore.Downloads.MIME_TYPE, mimeType)
          put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$SUBDIR")
          put(MediaStore.Downloads.IS_PENDING, 1)
        }
      val resolver = context.contentResolver
      val uri =
        resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
          ?: throw IOException("No se pudo crear el archivo en Descargas.")
      try {
        resolver.openOutputStream(uri)?.use { out ->
          writer(out)
          out.flush()
        } ?: throw IOException("No se pudo escribir en Descargas.")
        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
      } catch (err: Throwable) {
        runCancelSafeCatching { resolver.delete(uri, null, null) }
        throw err
      }
    } else {
      val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), SUBDIR).apply { mkdirs() }
      FileOutputStream(File(dir, fileName)).use { out ->
        writer(out)
        out.flush()
      }
    }
  }
}
