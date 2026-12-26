package com.nextscan.app.data.storage

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Repositorio de documentos locales de NextScan con escrituras atómicas (`.tmp` → `rename`),
 * validación estricta de tamaño/cabeceras y exportación/compartición segura vía SAF y FileProvider.
 */
class DocumentVaultRepository(
  private val context: Context,
  private val engine: NativeScanEngine,
) {

  private val docsDir: File
    get() = File(context.filesDir, "documents").apply { mkdirs() }

  private val draftDir: File
    get() = File(context.cacheDir, "scan_drafts").apply { mkdirs() }

  /** Lista todos los PDFs guardados en la biblioteca local ordenados por más reciente. */
  suspend fun listSavedDocuments(): List<PdfDocumentEntry> =
    withContext(Dispatchers.IO) {
      val files = docsDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }
        ?.sortedByDescending { it.lastModified() }
        .orEmpty()
      files.mapNotNull { file ->
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@mapNotNull null
        val pages = engine.inspectPdfPageCount(bytes).getOrDefault(0)
        if (pages <= 0) return@mapNotNull null
        PdfDocumentEntry(
          id = file.name,
          displayName = file.nameWithoutExtension,
          filePath = file.absolutePath,
          pageCount = pages,
          sizeBytes = file.length(),
          updatedAtMs = file.lastModified(),
        )
      }
    }

  /** Guarda un PDF de forma atómica verificando antes que tenga al menos 1 página válida. */
  suspend fun savePdfAtomic(suggestedName: String, pdfBytes: ByteArray): Result<PdfDocumentEntry> =
    withContext(Dispatchers.IO) {
      val pageCount = engine.inspectPdfPageCount(pdfBytes).getOrElse { return@withContext Result.failure(it) }
      if (pageCount <= 0) {
        return@withContext Result.failure(IllegalArgumentException("El documento no contiene páginas válidas."))
      }
      val safeBase = sanitizeFileName(suggestedName).ifBlank { "Documento_${System.currentTimeMillis() / 1000}" }
      val target = uniquePdfFile(safeBase)
      val tmp = File(docsDir, "${target.name}.tmp")
      runCatching {
        tmp.writeBytes(pdfBytes)
        if (!tmp.renameTo(target)) {
          target.writeBytes(pdfBytes)
          tmp.delete()
        }
        PdfDocumentEntry(
          id = target.name,
          displayName = target.nameWithoutExtension,
          filePath = target.absolutePath,
          pageCount = pageCount,
          sizeBytes = target.length(),
          updatedAtMs = target.lastModified(),
        )
      }.onFailure {
        runCatching { tmp.delete() }
      }
    }

  /** Guarda una imagen temporal del lote de escaneo en `cacheDir/scan_drafts/`. */
  suspend fun saveDraftBytes(prefix: String, ext: String, bytes: ByteArray): Result<File> =
    withContext(Dispatchers.IO) {
      runCatching {
        val file = File(draftDir, "${prefix}_${UUID.randomUUID()}.$ext")
        file.writeBytes(bytes)
        file
      }
    }

  /** Limpia todos los borradores temporales de escaneo al finalizar o cancelar. */
  suspend fun clearDrafts() =
    withContext(Dispatchers.IO) {
      runCatching {
        draftDir.listFiles()?.forEach { it.delete() }
      }
    }

  /** Elimina un PDF guardado de la biblioteca local. */
  suspend fun deleteDocument(entry: PdfDocumentEntry): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val file = File(entry.filePath)
        val canonicalRoot = docsDir.canonicalPath + File.separator
        if (!file.canonicalPath.startsWith(canonicalRoot)) {
          throw SecurityException("Ruta fuera de la biblioteca de NextScan.")
        }
        if (file.exists() && !file.delete()) {
          throw IOException("No se pudo eliminar el documento del almacenamiento.")
        }
      }
    }

  /** Lee de forma acotada los bytes de una URI compartida o elegida por el usuario (máx. 45 MB). */
  suspend fun readUriBytesBounded(uri: Uri, maxBytes: Int = MAX_URI_BYTES): Result<Pair<String, ByteArray>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val name = queryDisplayName(uri) ?: "archivo_${System.currentTimeMillis() / 1000}"
        val input = context.contentResolver.openInputStream(uri)
          ?: throw IOException("Android no permitió abrir el archivo seleccionado.")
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
        if (bytes.isEmpty()) throw IOException("El archivo seleccionado está vacío.")
        name to bytes
      }
    }

  /** Exporta un PDF guardado hacia un destino elegido por el usuario vía SAF (`CreateDocument`). */
  suspend fun exportPdfToSafUri(sourcePath: String, destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val src = File(sourcePath)
        if (!src.exists()) throw IOException("El documento original ya no existe.")
        val out = context.contentResolver.openOutputStream(destUri)
          ?: throw IOException("No se pudo abrir el destino seleccionado para guardar el PDF.")
        out.use { stream ->
          src.inputStream().use { input -> input.copyTo(stream) }
          stream.flush()
        }
      }
    }

  /** Construye un Intent seguro con `FileProvider` y `FLAG_GRANT_READ_URI_PERMISSION` para compartir un PDF. */
  fun createSharePdfIntent(entry: PdfDocumentEntry): Result<Intent> =
    runCatching {
      val file = File(entry.filePath)
      val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, contentUri)
        putExtra(Intent.EXTRA_SUBJECT, entry.displayName)
        clipData = ClipData.newRawUri(entry.displayName, contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      Intent.createChooser(send, "Compartir PDF").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }

  private fun queryDisplayName(uri: Uri): String? =
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      }
    }.getOrNull()

  private fun uniquePdfFile(baseName: String): File {
    var candidate = File(docsDir, "$baseName.pdf")
    var suffix = 2
    while (candidate.exists() && suffix < 1000) {
      candidate = File(docsDir, "${baseName}_$suffix.pdf")
      suffix++
    }
    return candidate
  }

  private fun sanitizeFileName(raw: String): String =
    raw.trim()
      .removeSuffix(".pdf")
      .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_\\- ]"), "_")
      .replace(Regex("\\s+"), " ")
      .take(48)

  companion object {
    const val MAX_URI_BYTES = 45 * 1024 * 1024
  }
}
