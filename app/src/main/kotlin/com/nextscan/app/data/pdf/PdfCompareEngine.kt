package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.domain.model.PdfComparisonReport
import com.nextscan.app.domain.model.PdfPageComparisonResult
import com.nextscan.app.domain.model.PdfPageDiffStatus
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Comparador profesional de 2 PDFs página por página (100 % offline):
 * - Extrae diferencias textuales exactas (líneas añadidas y eliminadas).
 * - Cuando `PdfRenderer` está disponible en el dispositivo, renderiza ambas páginas en memoria
 *   acotada y resalta visualmente los píxeles modificados en coral translúcido.
 */
object PdfCompareEngine {

  private const val MAX_PREVIEW_SIDE_PX = 760
  private const val PIXEL_DIFF_THRESHOLD = 28
  private const val VISUAL_CHANGED_PERCENT_THRESHOLD = 0.08f
  private const val MAX_DIFF_LINES_PER_PAGE = 40
  internal const val MAX_VISUAL_PREVIEW_PAGES = 16
  internal const val MAX_COMPARE_FILE_BYTES = 32L * 1024 * 1024

  /** Compara dos archivos PDF locales de forma asíncrona sin saturar memoria ni bloquear UI. */
  suspend fun compareFiles(
    firstFile: File,
    firstName: String,
    secondFile: File,
    secondName: String,
    includeVisualPreviews: Boolean = true,
  ): Result<PdfComparisonReport> =
    withContext(Dispatchers.IO) {
      runCancelSafeCatching {
        require(firstFile.isFile && secondFile.isFile) { "Uno de los documentos no está disponible en disco." }
        require(firstFile.length() in 1L..MAX_COMPARE_FILE_BYTES && secondFile.length() in 1L..MAX_COMPARE_FILE_BYTES) {
          "Para proteger la memoria del teléfono, cada documento a comparar debe pesar menos de 32 MB."
        }
        val ctx = currentCoroutineContext()
        compareBytes(
          firstBytes = firstFile.readBytes(),
          firstName = firstName,
          secondBytes = secondFile.readBytes(),
          secondName = secondName,
          visualFiles = if (includeVisualPreviews) firstFile to secondFile else null,
          ensureActiveCheck = { ctx.ensureActive() },
        )
      }
    }

  /** Compara directamente dos PDFs en memoria (ideal para pruebas unitarias y motor puro). */
  fun compareBytes(
    firstBytes: ByteArray,
    firstName: String,
    secondBytes: ByteArray,
    secondName: String,
    visualFiles: Pair<File, File>? = null,
    ensureActiveCheck: () -> Unit = {},
  ): PdfComparisonReport {
    ensureActiveCheck()
    val snapA = PdfDocumentIntelligenceEngine.analyzeBytes(firstBytes)
    val snapB = PdfDocumentIntelligenceEngine.analyzeBytes(secondBytes)
    val countA = snapA.pageCount
    val countB = snapB.pageCount
    val totalPages = maxOf(countA, countB)

    val visualPair = visualFiles?.let { openVisualRenderers(it.first, it.second) }
    var visualUsed = false
    var retainedPreviews = 0
    val results = ArrayList<PdfPageComparisonResult>(totalPages)
    try {
      for (i in 0 until totalPages) {
        ensureActiveCheck()
        val inA = i < countA
        val inB = i < countB
        val linesA = if (inA) normalizeLines(snapA.textForPage(i)) else emptyList()
        val linesB = if (inB) normalizeLines(snapB.textForPage(i)) else emptyList()

        val visualOutcome =
          if (visualPair != null && inA && inB) {
            compareVisualPage(visualPair.firstRenderer, visualPair.secondRenderer, i)?.also { visualUsed = true }
          } else {
            null
          }

        val (added, removed) = computeLineDiff(linesA, linesB)
        val hasTextChange = added.isNotEmpty() || removed.isNotEmpty()
        val hasVisualChange = (visualOutcome?.diffPercent ?: 0f) >= VISUAL_CHANGED_PERCENT_THRESHOLD
        val status =
          when {
            inA && !inB -> PdfPageDiffStatus.ONLY_IN_FIRST
            !inA && inB -> PdfPageDiffStatus.ONLY_IN_SECOND
            hasTextChange || hasVisualChange -> PdfPageDiffStatus.MODIFIED
            else -> PdfPageDiffStatus.IDENTICAL
          }

        val previewBmp =
          if (status != PdfPageDiffStatus.IDENTICAL && retainedPreviews < MAX_VISUAL_PREVIEW_PAGES) {
            visualOutcome?.overlayBitmap?.also { retainedPreviews++ }
          } else {
            visualOutcome?.overlayBitmap?.let { if (!it.isRecycled) it.recycle() }
            null
          }

        results += PdfPageComparisonResult(
          page1Based = i + 1,
          status = status,
          visualDiffPercent = visualOutcome?.diffPercent,
          addedLines = added.take(MAX_DIFF_LINES_PER_PAGE),
          removedLines = removed.take(MAX_DIFF_LINES_PER_PAGE),
          diffPreviewBitmap = previewBmp,
        )
      }
    } finally {
      visualPair?.closeQuietly()
    }

    return PdfComparisonReport(
      firstDocName = firstName,
      secondDocName = secondName,
      firstPageCount = countA,
      secondPageCount = countB,
      pages = results,
      visualComparisonUsed = visualUsed,
    )
  }

  /** Calcula las líneas añadidas y eliminadas preservando el orden y duplicados reales. */
  internal fun computeLineDiff(linesA: List<String>, linesB: List<String>): Pair<List<String>, List<String>> {
    val freqA = LinkedHashMap<String, Int>()
    for (line in linesA) freqA[line] = (freqA[line] ?: 0) + 1
    val freqB = LinkedHashMap<String, Int>()
    for (line in linesB) freqB[line] = (freqB[line] ?: 0) + 1

    val remB = HashMap(freqB)
    val removed = mutableListOf<String>()
    for (line in linesA) {
      val left = remB[line] ?: 0
      if (left > 0) remB[line] = left - 1 else removed += line
    }

    val remA = HashMap(freqA)
    val added = mutableListOf<String>()
    for (line in linesB) {
      val left = remA[line] ?: 0
      if (left > 0) remA[line] = left - 1 else added += line
    }
    return added to removed
  }

  private fun normalizeLines(text: String): List<String> =
    text.split('\n').map { it.replace(Regex("""\s+"""), " ").trim() }.filter { it.isNotEmpty() }

  private data class VisualDiffOutcome(val diffPercent: Float, val overlayBitmap: Bitmap?)

  private class VisualRendererPair(
    val pfdA: ParcelFileDescriptor,
    val firstRenderer: PdfRenderer,
    val pfdB: ParcelFileDescriptor,
    val secondRenderer: PdfRenderer,
  ) {
    fun closeQuietly() {
      runCatching { firstRenderer.close() }
      runCatching { secondRenderer.close() }
      runCatching { pfdA.close() }
      runCatching { pfdB.close() }
    }
  }

  private fun openVisualRenderers(fileA: File, fileB: File): VisualRendererPair? =
    runCatching {
      val pfdA = ParcelFileDescriptor.open(fileA, ParcelFileDescriptor.MODE_READ_ONLY)
      val pfdB =
        try {
          ParcelFileDescriptor.open(fileB, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (t: Throwable) {
          runCatching { pfdA.close() }
          throw t
        }
      var rA: PdfRenderer? = null
      try {
        rA = PdfRenderer(pfdA)
        val rB = PdfRenderer(pfdB)
        VisualRendererPair(pfdA, rA, pfdB, rB)
      } catch (t: Throwable) {
        runCatching { rA?.close() }
        runCatching { pfdA.close() }
        runCatching { pfdB.close() }
        throw t
      }
    }.getOrNull()

  private fun compareVisualPage(rA: PdfRenderer, rB: PdfRenderer, pageIndex: Int): VisualDiffOutcome? {
    if (pageIndex !in 0 until rA.pageCount || pageIndex !in 0 until rB.pageCount) return null
    return runCatching {
      val bmpA = renderBounded(rA, pageIndex)
      val bmpB = renderBounded(rB, pageIndex)
      var scaledA: Bitmap? = null
      var scaledB: Bitmap? = null
      try {
        val w = maxOf(bmpA.width, bmpB.width)
        val h = maxOf(bmpA.height, bmpB.height)
        scaledA = if (bmpA.width == w && bmpA.height == h) bmpA else Bitmap.createScaledBitmap(bmpA, w, h, true)
        scaledB = if (bmpB.width == w && bmpB.height == h) bmpB else Bitmap.createScaledBitmap(bmpB, w, h, true)
        val pxA = IntArray(w * h)
        val pxB = IntArray(w * h)
        val pxOut = IntArray(w * h)
        scaledA.getPixels(pxA, 0, w, 0, 0, w, h)
        scaledB.getPixels(pxB, 0, w, 0, 0, w, h)
        var changed = 0
        for (idx in pxA.indices) {
          val a = pxA[idx]
          val b = pxB[idx]
          val diff = abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))
          if (diff > PIXEL_DIFF_THRESHOLD) {
            changed++
            val gray = ((Color.red(b) * 3 + Color.green(b) * 6 + Color.blue(b)) / 10).coerceIn(0, 255)
            val tint = (gray * 0.45f).roundToInt()
            pxOut[idx] = Color.rgb((tint + 140).coerceAtMost(255), (tint + 24).coerceAtMost(255), (tint + 32).coerceAtMost(255))
          } else {
            val luma = ((Color.red(b) * 3 + Color.green(b) * 6 + Color.blue(b)) / 10).coerceIn(0, 255)
            val faded = ((luma * 0.55f) + 114f).roundToInt().coerceIn(0, 255)
            pxOut[idx] = Color.rgb(faded, faded, faded)
          }
        }
        val pct = (changed * 100f) / pxA.size.coerceAtLeast(1)
        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(pxOut, 0, w, 0, 0, w, h)
        VisualDiffOutcome(pct, outBmp)
      } finally {
        if (scaledA != null && scaledA !== bmpA) scaledA.recycle()
        if (scaledB != null && scaledB !== bmpB) scaledB.recycle()
        bmpA.recycle()
        bmpB.recycle()
      }
    }.getOrNull()
  }

  private fun renderBounded(renderer: PdfRenderer, pageIndex: Int): Bitmap =
    renderer.openPage(pageIndex).use { page ->
      val maxSide = maxOf(page.width, page.height).coerceAtLeast(1)
      val scale = (MAX_PREVIEW_SIDE_PX.toFloat() / maxSide).coerceAtMost(1.8f)
      val w = (page.width * scale).roundToInt().coerceAtLeast(32)
      val h = (page.height * scale).roundToInt().coerceAtLeast(32)
      val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      Canvas(bmp).drawColor(Color.WHITE)
      page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
      bmp
    }
}
