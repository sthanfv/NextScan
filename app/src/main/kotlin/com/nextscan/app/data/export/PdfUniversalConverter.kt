package com.nextscan.app.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.core.runSuspendCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Formatos profesionales de conversión local 100 % offline disponibles en NextScan (`v1.12.0`). */
enum class ExportConversionFormat(
  val titleEs: String,
  val subtitleEs: String,
  val extension: String,
  val mimeType: String,
) {
  WORD_DOCX(
    titleEs = "Word editable (.DOCX)",
    subtitleEs = "Conserva párrafos, fuentes, negritas y OCR en español para Word o Google Docs",
    extension = "docx",
    mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  ),
  PRESENTACION_PPTX(
    titleEs = "Presentación (.PPTX)",
    subtitleEs = "Convierte cada página en una diapositiva panorámica HD para PowerPoint o Canva",
    extension = "pptx",
    mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  ),
  PNG_300DPI_ZIP(
    titleEs = "Imágenes PNG 300 DPI (.ZIP)",
    subtitleEs = "Máxima nitidez sin pérdida (2480 px por hoja) empaquetadas en un archivo ZIP",
    extension = "zip",
    mimeType = "application/zip",
  ),
  MARKDOWN_MD(
    titleEs = "Texto estructurado (.MD)",
    subtitleEs = "Extrae todo el contenido del documento limpio por páginas en Markdown / texto",
    extension = "md",
    mimeType = "text/markdown",
  ),
}

/**
 * Convertidor universal 100 % local (cero nube, cero librerías pesadas) de documentos PDF hacia
 * Word (`.docx`), Presentaciones (`.pptx`), paquete de imágenes PNG `300 DPI` sin pérdida y Markdown.
 */
class PdfUniversalConverter(
  private val context: Context,
  private val nativeEngine: NativeScanEngine,
  private val ocrEngine: OfflineOcrEngine? = null,
  private val scheduler: ProcessingScheduler? = null,
  private val isLowRamTier: Boolean = false,
) {

  /** Convierte un documento confinado hacia el `Uri` elegido por el usuario en el selector SAF. */
  suspend fun convertToSafUri(
    doc: PdfDocumentEntry,
    format: ExportConversionFormat,
    destUri: Uri,
    onProgress: (String) -> Unit = {},
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      val tmpOut = File(context.cacheDir, "conv_${System.nanoTime()}.${format.extension}")
      try {
        convertToFile(doc, format, tmpOut, onProgress).getOrElse { return@withContext Result.failure(it) }
        val written =
          runCancelSafeCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
              tmpOut.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("No se pudo abrir el archivo de destino elegido.")
          }
        written.map { Unit }
      } finally {
        runCatching { tmpOut.delete() }
      }
    }

  /** Convierte un documento confinado hacia un archivo local verificando que no quede vacío. */
  suspend fun convertToFile(
    doc: PdfDocumentEntry,
    format: ExportConversionFormat,
    targetFile: File,
    onProgress: (String) -> Unit = {},
  ): Result<File> {
    val task: suspend () -> Result<File> = {
      runSuspendCatching {
        if (!DocumentVaultRepository.isPathConfinedToVault(context, doc.filePath)) {
          throw SecurityException("Ruta fuera de la biblioteca privada de NextScan.")
        }
        val pdfFile = File(doc.filePath)
        require(pdfFile.exists() && pdfFile.length() > 0L) { "No se encontró el archivo PDF a convertir." }

        targetFile.outputStream().buffered().use { out ->
          when (format) {
            ExportConversionFormat.WORD_DOCX -> buildWordDocx(doc, pdfFile, out, onProgress)
            ExportConversionFormat.PRESENTACION_PPTX -> buildPresentationPptx(doc, pdfFile, out, onProgress)
            ExportConversionFormat.PNG_300DPI_ZIP -> buildLosslessPngZip(doc, pdfFile, out, onProgress)
            ExportConversionFormat.MARKDOWN_MD -> buildMarkdownText(doc, pdfFile, out, onProgress)
          }
        }
        require(targetFile.exists() && targetFile.length() > 32L) {
          "El archivo convertido resultó vacío."
        }
        targetFile
      }
    }
    return if (scheduler != null) scheduler.runCpuTask(task) else withContext(Dispatchers.Default) { task() }
  }

  private suspend fun buildWordDocx(
    doc: PdfDocumentEntry,
    pdfFile: File,
    out: OutputStream,
    onProgress: (String) -> Unit,
  ) {
    val canReadFullPdf =
      pdfFile.length() <= 4L * 1024 * 1024 ||
        (pdfFile.length() <= 28L * 1024 * 1024 && !MemoryGuard.isHeapPressureHigh())
    val pdfBytes = if (canReadFullPdf) pdfFile.readBytes() else null
    val total = doc.pageCount.coerceAtLeast(1)
    val pagesContent = ArrayList<DocxPageContent>(total)

    for (page0 in 0 until total) {
      currentCoroutineContext().ensureActive()
      onProgress("Convirtiendo a Word página ${page0 + 1} de $total…")
      val digitalLines =
        if (pdfBytes != null) nativeEngine.inspectPdfPageLayout(pdfBytes, page0 + 1).getOrDefault(emptyList())
        else emptyList()
      if (digitalLines.isNotEmpty()) {
        pagesContent += DocxPageContent(DocxTableAndImageWriter.groupLinesIntoDocxBlocks(digitalLines))
      } else {
        val ocrText = ocrEngine?.extractTextFromPdfPage(doc.filePath, page0, skipEmbeddedTextCheck = true)?.getOrNull().orEmpty()
        val ocrBlocks =
          ocrText
            .split(Regex("\\n\\s*\\n|\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line ->
              DocxBlock.Paragraph(
                DocxParagraphSpec(line, "Calibri", 22, isBold = false, isItalic = false, hexColor = "111114", alignCenter = false),
              )
            }
        val fallbackImg = renderFallbackDocxImage(pdfFile, page0)
        pagesContent += DocxPageContent(ocrBlocks, fallbackImg)
      }
      if (page0 + 1 < total) scheduler?.breatheBetweenHeavySteps()
    }
    OoxmlPackageWriters.writeRichDocxPackage(out, pagesContent)
  }

  private fun renderFallbackDocxImage(pdfFile: File, page0: Int): DocxFallbackImage? =
    runCatching {
      ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { pdf ->
          if (page0 !in 0 until pdf.pageCount) return null
          pdf.openPage(page0).use { page ->
            val maxSide = if (isLowRamTier) 960 else 1280
            val srcW = page.width.coerceAtLeast(1).toFloat()
            val srcH = page.height.coerceAtLeast(1).toFloat()
            val scale = maxSide.toFloat() / maxOf(srcW, srcH)
            val w = (srcW * scale).toInt().coerceIn(64, maxSide)
            val h = (srcH * scale).toInt().coerceIn(64, maxSide)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
              Canvas(bmp).drawColor(Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
              DocxFallbackImage(jpg, w, h)
            } finally {
              bmp.recycle()
            }
          }
        }
      }
    }.getOrNull()

  private suspend fun buildPresentationPptx(
    doc: PdfDocumentEntry,
    pdfFile: File,
    out: OutputStream,
    onProgress: (String) -> Unit,
  ) {
    val maxSlideSide = if (isLowRamTier || MemoryGuard.isHeapPressureHigh()) 1360 else 1920
    val pdfBytes = if (pdfFile.length() <= 20L * 1024 * 1024) runCancelSafeCatching { pdfFile.readBytes() }.getOrNull() else null
    val slides = ArrayList<PptxSlideAsset>()
    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
      val renderer =
        try {
          PdfRenderer(pfd)
        } catch (sec: SecurityException) {
          throw SecurityException(PdfViewerSession.ENCRYPTED_PDF_MESSAGE, sec)
        }
      renderer.use { pdf ->
        val total = pdf.pageCount.coerceAtLeast(1)
        for (idx in 0 until total) {
          currentCoroutineContext().ensureActive()
          onProgress("Generando diapositiva HD ${idx + 1} de $total…")
          val notesText =
            pdfBytes?.let { nativeEngine.extractPdfPageText(it, idx + 1).getOrNull()?.trim() }.orEmpty().ifBlank {
              ocrEngine?.extractTextFromPdfPage(doc.filePath, idx, skipEmbeddedTextCheck = true)?.getOrNull()?.trim().orEmpty()
            }
          pdf.openPage(idx).use { page ->
            val srcW = page.width.coerceAtLeast(1).toFloat()
            val srcH = page.height.coerceAtLeast(1).toFloat()
            val scale = maxSlideSide.toFloat() / maxOf(srcW, srcH)
            val w = (srcW * scale).toInt().coerceIn(64, maxSlideSide)
            val h = (srcH * scale).toInt().coerceIn(64, maxSlideSide)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val jpgBytes =
              try {
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
              } finally {
                bmp.recycle()
              }
            slides += PptxSlideAsset(jpgBytes, w, h, "${doc.displayName} - Pág. ${idx + 1}", speakerNotes = notesText)
          }
          if (idx + 1 < total) scheduler?.breatheBetweenHeavySteps()
        }
      }
    }
    OoxmlPackageWriters.writePptxPackage(out, slides)
  }

  private suspend fun buildLosslessPngZip(
    doc: PdfDocumentEntry,
    pdfFile: File,
    out: OutputStream,
    onProgress: (String) -> Unit,
  ) {
    // 2480 px equivale a 300 DPI reales en ancho A4 (8.27 pulgadas × 300 = 2481 px)
    val targetWidth = if (isLowRamTier || MemoryGuard.isHeapPressureHigh()) 1754 else 2480
    val safeBase = doc.displayName.replace(Regex("[^A-Za-z0-9ÁÉÍÓÚáéíóúÑñ_-]"), "_").ifBlank { "Documento" }
    ZipOutputStream(out).use { zos ->
      ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        val renderer =
          try {
            PdfRenderer(pfd)
          } catch (sec: SecurityException) {
            throw SecurityException(PdfViewerSession.ENCRYPTED_PDF_MESSAGE, sec)
          }
        renderer.use { pdf ->
          val total = pdf.pageCount.coerceAtLeast(1)
          for (idx in 0 until total) {
            currentCoroutineContext().ensureActive()
            onProgress("Renderizando PNG 300 DPI sin pérdida (${idx + 1}/$total)…")
            pdf.openPage(idx).use { page ->
              val srcW = page.width.coerceAtLeast(1).toFloat()
              val srcH = page.height.coerceAtLeast(1).toFloat()
              val scale = minOf(targetWidth.toFloat() / srcW, 3600f / srcH)
              val w = (srcW * scale).toInt().coerceIn(64, targetWidth)
              val h = (srcH * scale).toInt().coerceIn(64, 3600)
              val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
              try {
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                zos.putNextEntry(ZipEntry("${safeBase}_p${String.format(Locale.US, "%02d", idx + 1)}_300dpi.png"))
                bmp.compress(Bitmap.CompressFormat.PNG, 100, zos)
                zos.closeEntry()
              } finally {
                bmp.recycle()
              }
            }
            if (idx + 1 < total) scheduler?.breatheBetweenHeavySteps()
          }
        }
      }
    }
  }

  private suspend fun buildMarkdownText(
    doc: PdfDocumentEntry,
    pdfFile: File,
    out: OutputStream,
    onProgress: (String) -> Unit,
  ) {
    val pdfBytes = if (pdfFile.length() <= 25L * 1024 * 1024) pdfFile.readBytes() else null
    val total = doc.pageCount.coerceAtLeast(1)
    val sb = StringBuilder("# ${sanitizeMarkdownHeading(doc.displayName)}\n\n")
    for (page0 in 0 until total) {
      currentCoroutineContext().ensureActive()
      onProgress("Extrayendo texto de página ${page0 + 1} de $total…")
      val digital = pdfBytes?.let { nativeEngine.extractPdfPageText(it, page0 + 1).getOrNull() }?.trim().orEmpty()
      val text =
        if (digital.isNotEmpty()) digital
        else ocrEngine?.extractTextFromPdfPage(doc.filePath, page0, skipEmbeddedTextCheck = true)?.getOrNull()?.trim().orEmpty()
      sb.append("## Página ${page0 + 1}\n\n")
      val safeText = sanitizeMarkdownBody(text)
      sb.append(safeText.ifEmpty { "_Sin texto detectable en esta página._" })
      sb.append("\n\n")
      if (page0 + 1 < total) scheduler?.breatheBetweenHeavySteps()
    }
    out.write(sb.toString().toByteArray(Charsets.UTF_8))
  }

  companion object {
    private val DANGEROUS_URI_SCHEME_REGEX =
      Regex("""(?i)\b(?:javascript\s*:|vbscript\s*:|data\s*:\s*(?:text/html|image/svg\+xml))""")

    /** Neutraliza saltos de línea, encabezados inyectados, HTML crudo y controles BiDi en títulos Markdown. */
    internal fun sanitizeMarkdownHeading(raw: String): String =
      sanitizeMarkdownBody(raw)
        .replace('\n', ' ')
        .trimStart('#', ' ')
        .trim()
        .ifEmpty { "Documento" }

    /**
     * Neutraliza vectores XSS / inyección HTML y spoofing BiDi al exportar texto extraído a `.md`:
     * escapa `<` y `>`, elimina `NUL`/`\r` y controles direccionales Unicode, y bloquea URIs ejecutables.
     */
    internal fun sanitizeMarkdownBody(raw: String): String {
      if (raw.isEmpty()) return ""
      val cleaned = StringBuilder(raw.length)
      for (ch in raw) {
        val code = ch.code
        val isBidiOrCtl =
          code == 0 ||
            ch == '\r' ||
            code in 0x202A..0x202E ||
            code in 0x2066..0x2069 ||
            code == 0x200E ||
            code == 0x200F
        if (!isBidiOrCtl) {
          when (ch) {
            '<' -> cleaned.append("&lt;")
            '>' -> cleaned.append("&gt;")
            else -> cleaned.append(ch)
          }
        }
      }
      return DANGEROUS_URI_SCHEME_REGEX.replace(cleaned.toString(), "blocked:")
    }
  }
}
