package com.nextscan.app.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.ocr.HocrWordParser
import com.nextscan.app.data.ocr.OcrImagePreprocessor
import com.nextscan.app.data.ocr.OfflineOcrEngine
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Orquestador de generación de **PDF Buscable (capa OCR invisible `3 Tr`)**:
 * ejecuta OCR sin conexión palabra por palabra (hOCR con respaldo por líneas) e incrusta el texto
 * invisible directamente sobre cada página PDF sin degradar la imagen escaneada original.
 */
class SearchablePdfComposer(
  private val context: Context,
  private val nativeEngine: NativeScanEngine,
  private val ocrEngine: OfflineOcrEngine,
  private val scheduler: ProcessingScheduler? = null,
  private val isLowRamTier: Boolean = false,
) {

  data class SearchablePdfResult(
    val pdfBytes: ByteArray,
    val extractedText: String,
    val totalWordsEmbedded: Int,
  )

  /**
   * Añade una capa de texto OCR invisible (`3 Tr`) a cada página de un PDF ya existente.
   * Si una página ya contiene texto digital seleccionable, la conserva intacta sin duplicar palabras.
   */
  suspend fun makeExistingPdfSearchable(
    pdfBytes: ByteArray,
    onProgress: (page1Based: Int, totalPages: Int) -> Unit = { _, _ -> },
  ): Result<SearchablePdfResult> =
    withContext(Dispatchers.Default) {
      runCancelSafeCatching {
        val tmpPdf = File(context.cacheDir, "searchable_src_${System.nanoTime()}.pdf")
        var currentPdf = pdfBytes
        val allText = StringBuilder()
        var embeddedWords = 0
        try {
          withContext(Dispatchers.IO) { tmpPdf.writeBytes(pdfBytes) }
          ParcelFileDescriptor.open(tmpPdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
              val total = renderer.pageCount.coerceAtLeast(1)
              val maxSide = OcrImagePreprocessor.resolveTargetSidePx(OcrImagePreprocessor.STANDARD_MAX_SIDE_PX, isLowRamTier)
              for (idx in 0 until total) {
                currentCoroutineContext().ensureActive()
                onProgress(idx + 1, total)

                val existingText = nativeEngine.extractPdfPageText(currentPdf, idx + 1).getOrDefault("").trim()
                if (existingText.length >= 16) {
                  if (allText.isNotEmpty()) allText.append("\n\n")
                  allText.append(existingText)
                  continue
                }

                val bmp =
                  withContext(Dispatchers.IO) {
                    renderer.openPage(idx).use { page ->
                      val scale = maxSide.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1).toFloat()
                      val w = (page.width * scale).toInt().coerceAtLeast(64)
                      val h = (page.height * scale).toInt().coerceAtLeast(64)
                      Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { target ->
                        Canvas(target).drawColor(Color.WHITE)
                        page.render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                      }
                    }
                  }
                try {
                  val hocr = ocrEngine.extractHocrFromBitmap(bmp, maxSide).getOrDefault("")
                  val words = HocrWordParser.parseHocrWords(hocr, bmp.width, bmp.height)
                  if (words.isNotEmpty()) {
                    currentPdf = nativeEngine.embedInvisibleOcrLayerOnPdf(currentPdf, idx + 1, words).getOrElse { currentPdf }
                    embeddedWords += words.size
                    if (allText.isNotEmpty()) allText.append("\n\n")
                    allText.append(words.joinToString(" ") { it.text })
                  }
                } finally {
                  if (!bmp.isRecycled) bmp.recycle()
                }
                if (idx + 1 < total) scheduler?.breatheBetweenHeavySteps()
              }
            }
          }
        } finally {
          runCatching { tmpPdf.delete() }
        }
        SearchablePdfResult(currentPdf, allText.toString().trim(), embeddedWords)
      }
    }

  /**
   * Añade una capa de texto OCR invisible (`3 Tr`) a un PDF recién compilado a partir de páginas
   * JPEG del escáner en lote sin necesidad de abrir `PdfRenderer`.
   */
  suspend fun enrichScannedPdfWithOcr(
    basePdfBytes: ByteArray,
    jpegPages: List<ByteArray>,
    onProgress: (page1Based: Int, totalPages: Int) -> Unit = { _, _ -> },
  ): Result<SearchablePdfResult> =
    withContext(Dispatchers.Default) {
      runCancelSafeCatching {
        val total = jpegPages.size
        var currentPdf = basePdfBytes
        val allText = StringBuilder()
        var embeddedWords = 0
        val maxSide = OcrImagePreprocessor.resolveTargetSidePx(OcrImagePreprocessor.STANDARD_MAX_SIDE_PX, isLowRamTier)

        jpegPages.forEachIndexed { idx, jpgBytes ->
          currentCoroutineContext().ensureActive()
          onProgress(idx + 1, total)
          val bmp = decodeSampledBitmap(jpgBytes, maxSide) ?: return@forEachIndexed
          try {
            val hocr = ocrEngine.extractHocrFromBitmap(bmp, maxSide).getOrDefault("")
            val words = HocrWordParser.parseHocrWords(hocr, bmp.width, bmp.height)
            if (words.isNotEmpty()) {
              currentPdf = nativeEngine.embedInvisibleOcrLayerOnPdf(currentPdf, idx + 1, words).getOrElse { currentPdf }
              embeddedWords += words.size
              if (allText.isNotEmpty()) allText.append("\n\n")
              allText.append(words.joinToString(" ") { it.text })
            }
          } finally {
            if (!bmp.isRecycled) bmp.recycle()
          }
          if (idx + 1 < total) scheduler?.breatheBetweenHeavySteps()
        }
        SearchablePdfResult(currentPdf, allText.toString().trim(), embeddedWords)
      }
    }

  private fun decodeSampledBitmap(bytes: ByteArray, maxSidePx: Int): Bitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
      inSampleSize = LocalMultiPagePdfCompiler.computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
  }
}
