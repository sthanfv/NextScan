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
import com.nextscan.app.core.runSuspendCatching
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Utilidades nativas de Android (cero librerías externas) para exportar páginas PDF a imágenes JPG/PNG
 * en la Galería (`MediaStore`) e imprimir PDFs en segundo plano con soporte real de `PageRange` y cancelación.
 */
object PdfExportAndPrintHelper {

  private const val EXPORT_TARGET_WIDTH_JPG_PX = 1800
  private const val EXPORT_TARGET_WIDTH_PNG_300DPI_PX = 2480
  private const val EXPORT_MAX_HEIGHT_PX = 3600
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
      runSuspendCatching {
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
                val srcW = page.width.coerceAtLeast(1).toFloat()
                val srcH = page.height.coerceAtLeast(1).toFloat()
                val maxW = (if (losslessPng300Dpi) EXPORT_TARGET_WIDTH_PNG_300DPI_PX else EXPORT_TARGET_WIDTH_JPG_PX).toFloat()
                val scale = minOf(maxW / srcW, EXPORT_MAX_HEIGHT_PX.toFloat() / srcH)
                val targetW = (srcW * scale).toInt().coerceIn(64, maxW.toInt())
                val targetH = (srcH * scale).toInt().coerceIn(64, EXPORT_MAX_HEIGHT_PX)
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
      val adapter = LocalPdfPrintAdapter(file, doc.displayName, doc.pageCount, context.applicationContext.cacheDir)
      printManager.print("NextScan - ${doc.displayName}", adapter, PrintAttributes.Builder().build())
    }

  private fun requireConfinedVaultFile(context: Context, filePath: String): File {
    if (!DocumentVaultRepository.isPathAllowedForViewer(context, filePath)) {
      throw SecurityException("Ruta fuera de la biblioteca privada de NextScan.")
    }
    return File(filePath)
  }

  private class LocalPdfPrintAdapter(
    private val file: File,
    private val documentName: String,
    private val knownPageCount: Int,
    private val cacheDir: File,
  ) : PrintDocumentAdapter() {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var resolvedPageCount: Int = knownPageCount.coerceAtLeast(0)
    private var activeJob: Job? = null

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
      activeJob?.cancel()
      val job =
        ioScope.launch {
          val count =
            runCatching {
              ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
              }
            }.getOrDefault(knownPageCount).coerceAtLeast(0)
          resolvedPageCount = count
          if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return@launch
          }
          val info =
            PrintDocumentInfo.Builder("$documentName.pdf")
              .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
              .setPageCount(if (count > 0) count else PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
              .build()
          callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }
      activeJob = job
      cancellationSignal?.setOnCancelListener {
        job.cancel()
        callback.onLayoutCancelled()
      }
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
      activeJob?.cancel()
      val job =
        ioScope.launch {
          try {
            val selected1Based = expandSelectedPages1Based(pages, resolvedPageCount)
            val isAllPages =
              pages.any { it == PageRange.ALL_PAGES } ||
                selected1Based.isEmpty() ||
                (resolvedPageCount > 0 && selected1Based.size == resolvedPageCount)

            if (isAllPages) {
              copyFileCancelable(file, destination, cancellationSignal)
              if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
              } else {
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
              }
            } else {
              val rawBytes = file.readBytes()
              ensureActive()
              val specs = selected1Based.mapIndexed { idx, p1 -> EditablePdfPage(uid = "pr_$idx", sourcePage1Based = p1) }
              val subsetBytes = LocalPdfFallbackOperations(cacheDir).reorderAndTransformPdf(rawBytes, specs).getOrElse { rawBytes }
              ensureActive()
              if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return@launch
              }
              FileOutputStream(destination.fileDescriptor).use { it.write(subsetBytes) }
              val writtenRanges =
                if (subsetBytes === rawBytes) arrayOf(PageRange.ALL_PAGES)
                else pages.map { PageRange(it.start, it.end) }.toTypedArray()
              callback.onWriteFinished(writtenRanges)
            }
          } catch (_: CancellationException) {
            callback.onWriteCancelled()
          } catch (err: Throwable) {
            callback.onWriteFailed(err.message ?: "Error al enviar el PDF a la impresora.")
          }
        }
      activeJob = job
      cancellationSignal?.setOnCancelListener {
        job.cancel()
        callback.onWriteCancelled()
      }
    }

    override fun onFinish() {
      activeJob?.cancel()
      ioScope.cancel()
      super.onFinish()
    }

    private fun copyFileCancelable(src: File, destination: ParcelFileDescriptor, signal: CancellationSignal?) {
      FileInputStream(src).use { input ->
        FileOutputStream(destination.fileDescriptor).use { output ->
          val buffer = ByteArray(16_384)
          while (true) {
            if (signal?.isCanceled == true) throw CancellationException("Impresión cancelada.")
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
          }
        }
      }
    }

    private fun expandSelectedPages1Based(ranges: Array<out PageRange>, totalPages: Int): List<Int> {
      if (totalPages <= 0 || ranges.isEmpty()) return emptyList()
      val selected = LinkedHashSet<Int>()
      for (range in ranges) {
        if (range == PageRange.ALL_PAGES) return (1..totalPages).toList()
        val start = range.start.coerceIn(0, totalPages - 1)
        val end = range.end.coerceIn(start, totalPages - 1)
        for (p0 in start..end) selected.add(p0 + 1)
      }
      return selected.toList()
    }
  }
}
