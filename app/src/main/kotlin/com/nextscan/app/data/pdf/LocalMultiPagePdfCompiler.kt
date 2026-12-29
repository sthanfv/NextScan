package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Compilador nativo PDF 1.4 multipágina A4 en *streaming* con incrustación directa `/DCTDecode`:
 * procesa **una sola imagen en memoria a la vez**, recicla cada bitmap en `finally`, genera PDFs
 * compactos (sin inflar a RGBA como `PdfDocument`) y dosifica CPU mediante [ProcessingScheduler].
 */
object LocalMultiPagePdfCompiler {

  private const val A4_WIDTH_PT = 595f
  private const val A4_HEIGHT_PT = 842f
  private const val PAGE_MARGIN_PT = 18f
  private const val MAX_PAGES_SAFE = 80
  private const val ID_BOX_W_PT = 420f
  private const val ID_BOX_H_PT = 270f
  private const val DEFAULT_JPEG_QUALITY = 84

  private data class EncodedPageImage(
    val jpegBytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
  )

  /** Compila archivos de imagen capturados a un PDF multipágina A4 en *streaming* (una página a la vez). */
  suspend fun compileImageFilesToPdf(
    imageFiles: List<File>,
    maxSidePx: Int,
    jpegQuality: Int = DEFAULT_JPEG_QUALITY,
    scheduler: ProcessingScheduler? = null,
    onProgress: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> },
  ): Result<ByteArray> {
    if (imageFiles.isEmpty()) {
      return Result.failure(IllegalArgumentException("Agrega al menos una página escaneada antes de generar el PDF."))
    }
    if (imageFiles.size > MAX_PAGES_SAFE) {
      return Result.failure(IllegalArgumentException("El límite seguro es de $MAX_PAGES_SAFE páginas por documento PDF."))
    }
    val work: suspend () -> Result<ByteArray> = {
      runCancelSafeCatching {
        val prepared = ArrayList<EncodedPageImage>(imageFiles.size)
        imageFiles.forEachIndexed { idx, file ->
          currentCoroutineContext().ensureActive()
          onProgress(idx + 1, imageFiles.size)
          prepared.add(
            encodeFileToBoundedJpeg(file, maxSidePx, jpegQuality)
              ?: throw IllegalArgumentException("La página ${idx + 1} no se pudo leer o está dañada."),
          )
          if (idx + 1 < imageFiles.size) {
            scheduler?.breatheBetweenHeavySteps()
          }
        }
        assembleMultiPageA4Pdf(prepared)
      }
    }
    return if (scheduler != null) scheduler.runCpuTask { work() } else work()
  }

  /** Compila páginas JPEG/PNG en memoria a un PDF multipágina A4 estándar. */
  fun compileImageBytesToPdfSync(
    imageBytesList: List<ByteArray>,
    maxSidePx: Int = 2000,
    jpegQuality: Int = DEFAULT_JPEG_QUALITY,
  ): Result<ByteArray> {
    if (imageBytesList.isEmpty()) {
      return Result.failure(IllegalArgumentException("Agrega al menos una página escaneada antes de generar el PDF."))
    }
    if (imageBytesList.size > MAX_PAGES_SAFE) {
      return Result.failure(IllegalArgumentException("El límite seguro es de $MAX_PAGES_SAFE páginas por documento PDF."))
    }
    return runCatching {
      val prepared =
        imageBytesList.mapIndexed { idx, bytes ->
          encodeBytesToBoundedJpeg(bytes, maxSidePx, jpegQuality)
            ?: throw IllegalArgumentException("La página ${idx + 1} no tiene una imagen válida.")
        }
      assembleMultiPageA4Pdf(prepared)
    }
  }

  /** Compila frente y reverso en una sola hoja A4 (Modo Cédula) con `/DCTDecode`. */
  fun compileIdCardPdfSync(
    frontBytes: ByteArray,
    backBytes: ByteArray,
    maxSidePx: Int = 1800,
    jpegQuality: Int = DEFAULT_JPEG_QUALITY,
  ): Result<ByteArray> =
    runCatching {
      val front = encodeBytesToBoundedJpeg(frontBytes, maxSidePx, jpegQuality)
        ?: throw IllegalArgumentException("La imagen del frente de la cédula está dañada.")
      val back = encodeBytesToBoundedJpeg(backBytes, maxSidePx, jpegQuality)
        ?: throw IllegalArgumentException("La imagen del reverso de la cédula está dañada.")
      assembleIdCardA4Pdf(front, back)
    }

  private fun assembleMultiPageA4Pdf(pages: List<EncodedPageImage>): ByteArray {
    val writer = PdfStreamWriter()
    val pageIds = ArrayList<Int>(pages.size)
    // Reservamos IDs 1 (Catalog) y 2 (Pages); cada página usa 3 objetos: img, content, page.
    for (i in pages.indices) {
      pageIds.add(3 + i * 3 + 2)
    }
    writer.writeObject(1, "<< /Type /Catalog /Pages 2 0 R >>")
    val kids = pageIds.joinToString(" ") { "$it 0 R" }
    writer.writeObject(2, "<< /Type /Pages /Kids [ $kids ] /Count ${pages.size} >>")

    val maxW = A4_WIDTH_PT - PAGE_MARGIN_PT * 2f
    val maxH = A4_HEIGHT_PT - PAGE_MARGIN_PT * 2f
    pages.forEachIndexed { i, img ->
      val imgId = 3 + i * 3
      val contentId = imgId + 1
      val pageId = imgId + 2

      writer.writeImageObject(imgId, img)

      val scale = min(maxW / img.widthPx.coerceAtLeast(1), maxH / img.heightPx.coerceAtLeast(1))
      val drawW = img.widthPx * scale
      val drawH = img.heightPx * scale
      val left = (A4_WIDTH_PT - drawW) * 0.5f
      val bottom = (A4_HEIGHT_PT - drawH) * 0.5f
      val cmd = String.format(Locale.US, "q %.2f 0 0 %.2f %.2f %.2f cm /Im1 Do Q\n", drawW, drawH, left, bottom)
      writer.writeStreamObject(contentId, cmd.toByteArray(Charsets.US_ASCII))

      val pageDict =
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
          "/Resources << /XObject << /Im1 $imgId 0 R >> >> /Contents $contentId 0 R >>"
      writer.writeObject(pageId, pageDict)
    }
    return writer.finish(rootObjectId = 1)
  }

  /**
   * Compila una imagen individual a una página PDF A4 permitiendo controlar el tamaño/encuadre
   * en la hoja (`scaleFraction` entre `0.35` y `1.00`) y conservar su resolución JPEG original
   * sin recodificar ni perder nitidez hasta `4096 px`.
   */
  fun compileCustomFramedImagePageSync(
    imageBytes: ByteArray,
    scaleFraction: Float = 0.94f,
    preserveOriginalResolution: Boolean = true,
  ): Result<ByteArray> =
    runCatching {
      val maxSide = if (preserveOriginalResolution) 4096 else 2000
      val quality = if (preserveOriginalResolution) 95 else DEFAULT_JPEG_QUALITY
      val encoded =
        encodeBytesToBoundedJpeg(imageBytes, maxSide, quality)
          ?: throw IllegalArgumentException("La imagen seleccionada no es válida o está dañada.")
      val clampedScale = scaleFraction.coerceIn(0.35f, 1.00f)
      val boxW = A4_WIDTH_PT * clampedScale
      val boxH = A4_HEIGHT_PT * clampedScale
      val scale = min(boxW / encoded.widthPx.coerceAtLeast(1), boxH / encoded.heightPx.coerceAtLeast(1))
      val drawW = encoded.widthPx * scale
      val drawH = encoded.heightPx * scale
      val left = (A4_WIDTH_PT - drawW) * 0.5f
      val bottom = (A4_HEIGHT_PT - drawH) * 0.5f

      val writer = PdfStreamWriter()
      writer.writeObject(1, "<< /Type /Catalog /Pages 2 0 R >>")
      writer.writeObject(2, "<< /Type /Pages /Kids [ 5 0 R ] /Count 1 >>")
      writer.writeImageObject(3, encoded)
      val cmd = String.format(Locale.US, "q %.2f 0 0 %.2f %.2f %.2f cm /Im1 Do Q\n", drawW, drawH, left, bottom)
      writer.writeStreamObject(4, cmd.toByteArray(Charsets.US_ASCII))
      writer.writeObject(
        5,
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
          "/Resources << /XObject << /Im1 3 0 R >> >> /Contents 4 0 R >>",
      )
      writer.finish(rootObjectId = 1)
    }

  private fun assembleIdCardA4Pdf(front: EncodedPageImage, back: EncodedPageImage): ByteArray {
    val writer = PdfStreamWriter()
    writer.writeObject(1, "<< /Type /Catalog /Pages 2 0 R >>")
    writer.writeObject(2, "<< /Type /Pages /Kids [ 6 0 R ] /Count 1 >>")
    writer.writeImageObject(3, front)
    writer.writeImageObject(4, back)

    val frontCmd = cardDrawCommand("/Im1", front, centerY = A4_HEIGHT_PT * 0.72f)
    val backCmd = cardDrawCommand("/Im2", back, centerY = A4_HEIGHT_PT * 0.32f)
    writer.writeStreamObject(5, (frontCmd + backCmd).toByteArray(Charsets.US_ASCII))
    writer.writeObject(
      6,
      "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
        "/Resources << /XObject << /Im1 3 0 R /Im2 4 0 R >> >> /Contents 5 0 R >>",
    )
    return writer.finish(rootObjectId = 1)
  }

  private fun cardDrawCommand(name: String, img: EncodedPageImage, centerY: Float): String {
    val scale = min(ID_BOX_W_PT / img.widthPx.coerceAtLeast(1), ID_BOX_H_PT / img.heightPx.coerceAtLeast(1))
    val drawW = img.widthPx * scale
    val drawH = img.heightPx * scale
    val left = (A4_WIDTH_PT - drawW) * 0.5f
    val bottom = centerY - drawH * 0.5f
    return String.format(Locale.US, "q %.2f 0 0 %.2f %.2f %.2f cm %s Do Q\n", drawW, drawH, left, bottom, name)
  }

  private fun encodeFileToBoundedJpeg(file: File, maxSidePx: Int, jpegQuality: Int): EncodedPageImage? {
    if (!file.exists() || file.length() == 0L) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= maxSidePx && isJpegFile(file)) {
      val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
      return EncodedPageImage(raw, bounds.outWidth, bounds.outHeight)
    }
    val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
    val opts = BitmapFactory.Options().apply {
      inSampleSize = sample
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    return scaleCompressAndRecycle(bmp, maxSidePx, jpegQuality)
  }

  private fun encodeBytesToBoundedJpeg(bytes: ByteArray, maxSidePx: Int, jpegQuality: Int): EncodedPageImage? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= maxSidePx && isJpegBytes(bytes)) {
      return EncodedPageImage(bytes, bounds.outWidth, bounds.outHeight)
    }
    val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
    val opts = BitmapFactory.Options().apply {
      inSampleSize = sample
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    return scaleCompressAndRecycle(bmp, maxSidePx, jpegQuality)
  }

  private fun scaleCompressAndRecycle(bmp: Bitmap, maxSidePx: Int, jpegQuality: Int): EncodedPageImage {
    var working = bmp
    try {
      val longest = maxOf(working.width, working.height)
      if (longest > maxSidePx && maxSidePx > 0) {
        val ratio = maxSidePx.toFloat() / longest.toFloat()
        val targetW = (working.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (working.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(working, targetW, targetH, true)
        if (scaled !== working) {
          working.recycle()
          working = scaled
        }
      }
      val out = ByteArrayOutputStream()
      working.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(50, 95), out)
      return EncodedPageImage(out.toByteArray(), working.width.coerceAtLeast(1), working.height.coerceAtLeast(1))
    } finally {
      if (!working.isRecycled) working.recycle()
    }
  }

  private fun isJpegFile(file: File): Boolean =
    runCatching {
      file.inputStream().use { s ->
        val header = ByteArray(2)
        s.read(header) == 2 && isJpegBytes(header)
      }
    }.getOrDefault(false)

  private fun isJpegBytes(bytes: ByteArray): Boolean =
    bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()

  internal fun computeSampleSize(width: Int, height: Int, maxSidePx: Int): Int {
    val target = maxSidePx.coerceIn(640, 4096)
    val longest = maxOf(width, height).coerceAtLeast(1)
    var sample = 1
    while (longest / (sample * 2) >= target) {
      sample *= 2
    }
    return sample
  }

  /** Escritor mínimo conforme a PDF 1.4 con tabla de referencias cruzadas (`xref`) exacta en bytes. */
  private class PdfStreamWriter {
    private val out = ByteArrayOutputStream()
    private val offsets = HashMap<Int, Int>()

    init {
      writeAscii("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
    }

    fun writeObject(id: Int, body: String) {
      offsets[id] = out.size()
      writeAscii("$id 0 obj\n$body\nendobj\n")
    }

    fun writeStreamObject(id: Int, streamBytes: ByteArray) {
      offsets[id] = out.size()
      writeAscii("$id 0 obj\n<< /Length ${streamBytes.size} >>\nstream\n")
      out.write(streamBytes)
      writeAscii("\nendstream\nendobj\n")
    }

    fun writeImageObject(id: Int, img: EncodedPageImage) {
      offsets[id] = out.size()
      val colorSpace = LocalPdfStreamBuilder.detectJpegColorSpace(img.jpegBytes)
      val dict =
        "<< /Type /XObject /Subtype /Image /Width ${img.widthPx} /Height ${img.heightPx} " +
          "/ColorSpace /$colorSpace /BitsPerComponent 8 /Filter /DCTDecode /Length ${img.jpegBytes.size} >>"
      writeAscii("$id 0 obj\n$dict\nstream\n")
      out.write(img.jpegBytes)
      writeAscii("\nendstream\nendobj\n")
    }

    fun finish(rootObjectId: Int): ByteArray {
      val maxId = offsets.keys.maxOrNull() ?: 0
      val xrefOffset = out.size()
      writeAscii("xref\n0 ${maxId + 1}\n")
      writeAscii("0000000000 65535 f \n")
      for (id in 1..maxId) {
        val off = offsets[id] ?: 0
        writeAscii(String.format(Locale.US, "%010d 00000 n \n", off))
      }
      writeAscii("trailer\n<< /Size ${maxId + 1} /Root $rootObjectId 0 R >>\n")
      writeAscii("startxref\n$xrefOffset\n%%EOF\n")
      return out.toByteArray()
    }

    private fun writeAscii(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))
  }
}
