package com.nextscan.app.data.storage

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.runSuspendCatching
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Helper de exportación y compartición **segura** para una hoja escaneada individual:
 * - Verifica confinamiento estricto dentro de `cacheDir` o `filesDir` (anti *path traversal*).
 * - Valida magic bytes reales y dimensiones seguras vía [DocumentSecurityValidator].
 * - Elimina automáticamente metadatos EXIF/GPS/modelo de cámara al re-codificar el `Bitmap`.
 * - Aísla las copias compartidas en `cacheDir/shared_docs/` (mismo directorio purgado al borrar).
 */
object ScannedPageShareHelper {

  private const val SHARED_DIR_NAME = "shared_docs"
  private const val MAX_IMAGE_BYTES = 16L * 1024L * 1024L
  private const val MAX_DECODE_SIDE_PX = 2400
  private const val JPEG_QUALITY_CLEAN = 92

  /** Valida que [imagePath] resida dentro del sandbox privado de la app y devuelve sus bytes verificados. */
  fun readValidatedPageBytes(context: Context, imagePath: String): ByteArray {
    require(imagePath.isNotBlank()) { "Ruta de hoja escaneada vacía." }
    val target = File(imagePath).canonicalFile
    val cacheRoot = context.cacheDir.canonicalPath + File.separator
    val filesRoot = context.filesDir.canonicalPath + File.separator
    if (!target.path.startsWith(cacheRoot) && !target.path.startsWith(filesRoot)) {
      throw SecurityException("Ruta fuera del almacenamiento privado de NextScan.")
    }
    if (!target.isFile || target.length() <= 0L) {
      throw IOException("No se encontró la imagen procesada de esta hoja.")
    }
    if (target.length() > MAX_IMAGE_BYTES) {
      throw SecurityException("La imagen excede el límite seguro permitido (16 MB).")
    }
    val bytes = target.readBytes()
    DocumentSecurityValidator.validateImageBytes(bytes).getOrElse { err ->
      throw SecurityException(err.message ?: "Imagen escaneada inválida.")
    }
    return bytes
  }

  /** Decodifica la imagen de forma acotada y la re-codifica sin metadatos EXIF ni ubicación GPS. */
  fun encodeCleanImageBytes(rawBytes: ByteArray, asPng: Boolean): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
    var sampleSize = 1
    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxDim / sampleSize > MAX_DECODE_SIDE_PX) {
      sampleSize *= 2
    }
    val decodeOpts =
      BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
    val bitmap =
      BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
        ?: throw IOException("No se pudo decodificar la hoja escaneada.")
    try {
      return ByteArrayOutputStream().use { out ->
        val fmt = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (asPng) 100 else JPEG_QUALITY_CLEAN
        if (!bitmap.compress(fmt, quality, out)) {
          throw IOException("No se pudo codificar la imagen limpia.")
        }
        out.toByteArray()
      }
    } finally {
      bitmap.recycle()
    }
  }

  /** Genera un PDF válido de 1 página A4 con incrustación directa `/DCTDecode` y sin metadatos EXIF. */
  fun buildSinglePagePdfBytes(rawImageBytes: ByteArray): ByteArray {
    val cleanJpg = encodeCleanImageBytes(rawImageBytes, asPng = false)
    val pdfBytes =
      LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(
        imageBytesList = listOf(cleanJpg),
        maxSidePx = MAX_DECODE_SIDE_PX,
        jpegQuality = JPEG_QUALITY_CLEAN,
      ).getOrElse { err ->
        throw IOException(err.message ?: "No se pudo generar el PDF de esta hoja.", err)
      }
    DocumentSecurityValidator.validatePdfBytes(pdfBytes).getOrElse { err ->
      throw SecurityException(err.message ?: "El PDF generado no superó la validación de seguridad.")
    }
    return pdfBytes
  }

  /** Escribe de forma atómica una copia efímera aislada en `cacheDir/shared_docs/`. */
  fun stageBytesInSharedDir(context: Context, bytes: ByteArray, baseName: String, extension: String): File {
    val sharedDir = File(context.cacheDir, SHARED_DIR_NAME).apply { mkdirs() }
    val safeExt = extension.lowercase().filter { it in 'a'..'z' }.ifBlank { "bin" }
    val safeBase =
      baseName
        .trim()
        .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_\\- ]"), "_")
        .replace(Regex("\\s+"), "_")
        .take(32)
        .ifBlank { "nextscan_hoja" }
    val suffix = UUID.randomUUID().toString().replace("-", "").take(8)
    val target = File(sharedDir, "${safeBase}_$suffix.$safeExt")
    val tmp = File(sharedDir, "${target.name}.tmp")
    val canonicalRoot = sharedDir.canonicalPath + File.separator
    if (!target.canonicalPath.startsWith(canonicalRoot) || !tmp.canonicalPath.startsWith(canonicalRoot)) {
      throw SecurityException("Ruta temporal fuera del directorio seguro de compartición.")
    }
    try {
      FileOutputStream(tmp).use { out ->
        out.write(bytes)
        out.flush()
      }
      if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
      }
      return target
    } catch (err: Throwable) {
      runCatching { tmp.delete() }
      runCatching { target.delete() }
      throw err
    }
  }

  /** Prepara un `Intent` seguro de compartición (`ACTION_SEND` + `FLAG_GRANT_READ_URI_PERMISSION` + `ClipData`). */
  suspend fun createSafeShareIntent(
    context: Context,
    imagePath: String,
    pageNumber1Based: Int,
    asPdf: Boolean,
  ): Result<Intent> =
    withContext(Dispatchers.IO) {
      runSuspendCatching {
        val raw = readValidatedPageBytes(context, imagePath)
        val payload = if (asPdf) buildSinglePagePdfBytes(raw) else encodeCleanImageBytes(raw, asPng = false)
        val ext = if (asPdf) "pdf" else "jpg"
        val mime = if (asPdf) "application/pdf" else "image/jpeg"
        val staged = stageBytesInSharedDir(context, payload, "hoja_$pageNumber1Based", ext)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", staged)
        val send =
          Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "NextScan · Página $pageNumber1Based")
            clipData = ClipData.newUri(context.contentResolver, "NextScan", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        Intent.createChooser(send, if (asPdf) "Compartir hoja PDF segura" else "Compartir imagen sin metadatos")
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    }

  /** Exporta la hoja escaneada limpia (sin EXIF) a `Pictures/NextScan/` en JPG o PNG. */
  suspend fun saveCleanPageToGallery(
    context: Context,
    imagePath: String,
    pageNumber1Based: Int,
    asPng: Boolean,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runSuspendCatching {
        val raw = readValidatedPageBytes(context, imagePath)
        val clean = encodeCleanImageBytes(raw, asPng = asPng)
        val ext = if (asPng) "png" else "jpg"
        val mime = if (asPng) "image/png" else "image/jpeg"
        val fileName = "NextScan_hoja_${pageNumber1Based}_${System.currentTimeMillis()}.$ext"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val values =
            ContentValues().apply {
              put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
              put(MediaStore.Images.Media.MIME_TYPE, mime)
              put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NextScan")
              put(MediaStore.Images.Media.IS_PENDING, 1)
            }
          val uri =
            context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
              ?: throw IOException("No se pudo crear la imagen en la Galería.")
          try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              out.write(clean)
              out.flush()
            } ?: throw IOException("No se pudo escribir la imagen limpia.")
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, done, null, null)
          } catch (err: Throwable) {
            runSuspendCatching { context.contentResolver.delete(uri, null, null) }
            throw err
          }
        } else {
          val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "NextScan").apply { mkdirs() }
          FileOutputStream(File(dir, fileName)).use { out -> out.write(clean) }
        }
        fileName
      }
    }

  /** Envía una hoja escaneada validada al servicio nativo de impresión de Android como PDF seguro. */
  suspend fun printSingleScannedPage(
    context: Context,
    imagePath: String,
    pageNumber1Based: Int,
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      runSuspendCatching {
        val raw = readValidatedPageBytes(context, imagePath)
        val pdfBytes = buildSinglePagePdfBytes(raw)
        withContext(Dispatchers.Main) {
          val pm =
            context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
              ?: error("El servicio de impresión no está disponible en este equipo.")
          val docName = "NextScan_pagina_$pageNumber1Based"
          pm.print(docName, SingleBytesPrintAdapter(docName, pdfBytes), PrintAttributes.Builder().build())
          Unit
        }
      }
    }

  private class SingleBytesPrintAdapter(
    private val docName: String,
    private val pdfBytes: ByteArray,
  ) : PrintDocumentAdapter() {
    override fun onLayout(
      oldAttributes: PrintAttributes?,
      newAttributes: PrintAttributes,
      cancellationSignal: CancellationSignal?,
      callback: LayoutResultCallback,
      extras: Bundle?,
    ) {
      if (cancellationSignal?.isCanceled == true) {
        callback.onLayoutCancelled()
        return
      }
      val info =
        PrintDocumentInfo.Builder("$docName.pdf")
          .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
          .setPageCount(1)
          .build()
      callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
      pages: Array<out PageRange>,
      destination: ParcelFileDescriptor,
      cancellationSignal: CancellationSignal?,
      callback: WriteResultCallback,
    ) {
      if (cancellationSignal?.isCanceled == true) {
        callback.onWriteCancelled()
        return
      }
      runCatching {
        FileOutputStream(destination.fileDescriptor).use { it.write(pdfBytes) }
        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
      }.onFailure { err ->
        callback.onWriteFailed(err.message ?: "Error al imprimir la hoja.")
      }
    }
  }
}
