package com.nextscan.app.data.storage

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
      runCatching {
        val src = File(entry.filePath)
        DocumentSecurityValidator.validatePdfFile(src).getOrThrow()
        val fileName = "${entry.displayName}.pdf"
        writeBytesToDownloads(context, fileName, "application/pdf") { out ->
          src.inputStream().use { input -> input.copyTo(out) }
        }
        "Descargas/$SUBDIR/$fileName"
      }
    }

  /** Exporta todos los PDFs de la biblioteca en un archivo ZIP dentro de `Descargas/NextScan/`. */
  suspend fun exportVaultZipToDownloads(
    context: Context,
    fileName: String,
  ): Result<Pair<Int, String>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val docsDir = File(context.filesDir, "documents")
        val pdfs =
          docsDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        if (pdfs.isEmpty()) throw IllegalStateException("No hay documentos PDF para respaldar todavía.")
        writeBytesToDownloads(context, fileName, "application/zip") { out ->
          val buffer = ByteArray(32 * 1024)
          ZipOutputStream(out).use { zip ->
            for (file in pdfs) {
              zip.putNextEntry(ZipEntry(file.name))
              file.inputStream().use { input ->
                while (true) {
                  val n = input.read(buffer)
                  if (n <= 0) break
                  zip.write(buffer, 0, n)
                }
              }
              zip.closeEntry()
            }
            zip.finish()
          }
        }
        pdfs.size to "Descargas/$SUBDIR/$fileName"
      }
    }

  private fun writeBytesToDownloads(
    context: Context,
    fileName: String,
    mimeType: String,
    writer: (java.io.OutputStream) -> Unit,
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
        runCatching { resolver.delete(uri, null, null) }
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
