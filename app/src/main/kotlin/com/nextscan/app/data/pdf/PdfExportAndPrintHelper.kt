package com.nextscan.app.data.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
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
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Utilidades nativas de Android (cero librerías externas) para exportar páginas PDF a imágenes JPG
 * en la Galería (`MediaStore`) e imprimir cualquier PDF mediante el servicio oficial `PrintManager`.
 */
object PdfExportAndPrintHelper {

  private const val EXPORT_TARGET_WIDTH_JPG_PX = 1800
  private const val EXPORT_TARGET_WIDTH_PNG_300DPI_PX = 2480
  private const val EXPORT_JPEG_QUALITY = 92

  /**
   * Exporta una página (`singlePage0Based != null`) o todas las páginas del PDF como imágenes
   * **JPG de alta nitidez** o **PNG sin pérdida a 300 DPI** en `Pictures/NextScan/`.
   */
  suspend fun exportPdfPagesToGallery(
    context: Context,
    doc: PdfDocumentEntry,
    singlePage0Based: Int? = null,
    scheduler: ProcessingScheduler? = null,
    losslessPng300Dpi: Boolean = false,
  ): Result<Int> {
    val work: suspend () -> Result<Int> = {
      runCatching {
        val file = requireConfinedVaultFile(context, doc.filePath)
        require(file.exists() && file.length() > 0L) { "No se encontró el archivo PDF para exportar." }
        var exportedCount = 0
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          val renderer =
            try {
              PdfRenderer(pfd)
            } catch (sec: SecurityException) {
              throw SecurityException(PdfViewerSession.ENCRYPTED_PDF_MESSAGE, sec)
            }
          renderer.use { pdfRenderer ->
            val indices =
              if (singlePage0Based != null) {
                listOf(singlePage0Based.coerceIn(0, (pdfRenderer.pageCount - 1).coerceAtLeast(0)))
              } else {
                (0 until pdfRenderer.pageCount).toList()
              }
            for ((pos, idx) in indices.withIndex()) {
              currentCoroutineContext().ensureActive()
              pdfRenderer.openPage(idx).use { page ->
                val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val targetW = if (losslessPng300Dpi) EXPORT_TARGET_WIDTH_PNG_300DPI_PX else EXPORT_TARGET_WIDTH_JPG_PX
                val targetH = (targetW * ratio).toInt().coerceIn(400, 3600)
                val ext = if (losslessPng300Dpi) "png" else "jpg"
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                try {
                  Canvas(bmp).drawColor(Color.WHITE)
                  page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                  saveBitmapToGallery(context, bmp, "${doc.displayName}_p${idx + 1}.$ext", losslessPng300Dpi)
                  exportedCount++
                } finally {
                  bmp.recycle()
                }
              }
              if (pos + 1 < indices.size) {
                scheduler?.breatheBetweenHeavySteps()
              }
            }
          }
        }
        exportedCount
      }
    }
    return if (scheduler != null) scheduler.runIoTask(work) else withContext(Dispatchers.IO) { work() }
  }

  private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, fileName: String, losslessPng: Boolean) {
    val mime = if (losslessPng) "image/png" else "image/jpeg"
    val fmt = if (losslessPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    val qual = if (losslessPng) 100 else EXPORT_JPEG_QUALITY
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
          ?: error("No se pudo crear la imagen en la Galería.")
      try {
        val written =
          context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(fmt, qual, out)
          } ?: error("No se pudo escribir la imagen exportada.")
        if (!written) error("No se pudo comprimir la imagen exportada.")
        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        context.contentResolver.update(uri, done, null, null)
      } catch (err: Throwable) {
        runCatching { context.contentResolver.delete(uri, null, null) }
        throw err
      }
    } else {
      val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "NextScan").apply { mkdirs() }
      FileOutputStream(File(dir, fileName)).use { out ->
        bitmap.compress(fmt, qual, out)
      }
    }
  }

  /** Abre el diálogo nativo de impresión de Android para el documento PDF indicado. */
  fun printPdfDocument(context: Context, doc: PdfDocumentEntry): Result<Unit> =
    runCatching {
      val file = requireConfinedVaultFile(context, doc.filePath)
      require(file.exists() && file.length() > 0L) { "El archivo PDF no existe para imprimir." }
      val printManager =
        context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
          ?: error("El servicio de impresión no está disponible en este dispositivo.")
      val adapter = LocalPdfPrintAdapter(file, doc.displayName)
      printManager.print("NextScan - ${doc.displayName}", adapter, PrintAttributes.Builder().build())
    }

  private fun requireConfinedVaultFile(context: Context, filePath: String): File {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, filePath)) {
      throw SecurityException("Ruta fuera de la biblioteca privada de NextScan.")
    }
    return File(filePath)
  }

  private class LocalPdfPrintAdapter(
    private val file: File,
    private val documentName: String,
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
        PrintDocumentInfo.Builder("$documentName.pdf")
          .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
          .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
          .build()
      callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
      pages: Array<out PageRange>,
      destination: ParcelFileDescriptor,
      cancellationSignal: CancellationSignal?,
      callback: WriteResultCallback,
    ) {
      runCatching {
        FileInputStream(file).use { input ->
          FileOutputStream(destination.fileDescriptor).use { output ->
            input.copyTo(output)
          }
        }
      }.fold(
        onSuccess = { callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) },
        onFailure = { err -> callback.onWriteFailed(err.message ?: "Error al enviar el PDF a la impresora.") },
      )
    }
  }
}
