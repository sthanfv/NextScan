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
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Utilidades nativas de Android (cero librerías externas) para exportar páginas PDF a imágenes JPG
 * en la Galería (`MediaStore`) e imprimir cualquier PDF mediante el servicio oficial `PrintManager`.
 */
object PdfExportAndPrintHelper {

  private const val EXPORT_TARGET_WIDTH_PX = 1600
  private const val EXPORT_JPEG_QUALITY = 92

  /**
   * Exporta una página (`singlePage0Based != null`) o todas las páginas del PDF como imágenes JPG
   * de alta nitidez en `Pictures/NextScan/` (Android 10+) o en el directorio interno de imágenes.
   */
  suspend fun exportPdfPagesToGallery(
    context: Context,
    doc: PdfDocumentEntry,
    singlePage0Based: Int? = null,
  ): Result<Int> =
    withContext(Dispatchers.IO) {
      runCatching {
        val file = File(doc.filePath)
        require(file.exists() && file.length() > 0L) { "No se encontró el archivo PDF para exportar." }
        var exportedCount = 0
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            val indices =
              if (singlePage0Based != null) {
                listOf(singlePage0Based.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0)))
              } else {
                (0 until renderer.pageCount).toList()
              }
            for (idx in indices) {
              renderer.openPage(idx).use { page ->
                val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val targetW = EXPORT_TARGET_WIDTH_PX
                val targetH = (targetW * ratio).toInt().coerceIn(400, 3200)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                try {
                  Canvas(bmp).drawColor(Color.WHITE)
                  page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                  saveBitmapToGallery(context, bmp, "${doc.displayName}_p${idx + 1}.jpg")
                  exportedCount++
                } finally {
                  bmp.recycle()
                }
              }
            }
          }
        }
        exportedCount
      }
    }

  private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, fileName: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val values =
        ContentValues().apply {
          put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
          put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
          put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NextScan")
          put(MediaStore.Images.Media.IS_PENDING, 1)
        }
      val uri =
        context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
          ?: error("No se pudo crear la imagen en la Galería.")
      context.contentResolver.openOutputStream(uri)?.use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, EXPORT_JPEG_QUALITY, out)
      } ?: error("No se pudo escribir la imagen exportada.")
      val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
      context.contentResolver.update(uri, done, null, null)
    } else {
      val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "NextScan").apply { mkdirs() }
      FileOutputStream(File(dir, fileName)).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, EXPORT_JPEG_QUALITY, out)
      }
    }
  }

  /** Abre el diálogo nativo de impresión de Android para el documento PDF indicado. */
  fun printPdfDocument(context: Context, doc: PdfDocumentEntry): Result<Unit> =
    runCatching {
      val file = File(doc.filePath)
      require(file.exists() && file.length() > 0L) { "El archivo PDF no existe para imprimir." }
      val printManager =
        context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
          ?: error("El servicio de impresión no está disponible en este dispositivo.")
      val adapter = LocalPdfPrintAdapter(file, doc.displayName)
      printManager.print("NextScan - ${doc.displayName}", adapter, PrintAttributes.Builder().build())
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
