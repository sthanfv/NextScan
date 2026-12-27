package com.nextscan.app.data.nativebridge

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.LocalPdfFallbackOperations
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Motor de respaldo 100 % local en Android puro (sin dependencias externas) para garantizar que
 * la creación de PDFs en blanco, composición multi-capa, escaneo, recorte, filtros y edición PDF
 * completa funcionen siempre, incluso si el paquete nativo Rust (`libnextscan_core.so`) no está presente.
 */
class AndroidLocalFallbackEngine(
  private val cacheDir: File,
) : NativeScanEngine {

  private val pdfOps = LocalPdfFallbackOperations(cacheDir)

  override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> =
    runCatching {
      val bmp = decodeSampled(inputBytes, maxSidePx = 320)
        ?: throw IllegalArgumentException("La imagen está dañada o tiene un formato no compatible.")
      try {
        var sumLuma = 0L
        var minLuma = 255
        var maxLuma = 0
        var samples = 0L
        val step = (maxOf(bmp.width, bmp.height) / 48).coerceAtLeast(1)
        var y = 0
        while (y < bmp.height) {
          var x = 0
          while (x < bmp.width) {
            val px = bmp.getPixel(x, y)
            val luma = ((Color.red(px) * 77 + Color.green(px) * 150 + Color.blue(px) * 29) shr 8)
            sumLuma += luma
            if (luma < minLuma) minLuma = luma
            if (luma > maxLuma) maxLuma = luma
            samples++
            x += step
          }
          y += step
        }
        val brightness = if (samples > 0L) sumLuma.toFloat() / samples.toFloat() else 128f
        val contrast = (maxLuma - minLuma).toFloat().coerceAtLeast(0f)
        val lowLight = brightness < 65f
        val hazy = contrast < 55f
        val advice =
          when {
            lowLight -> "Poca luz detectada: enciende la linterna o prueba el filtro «Realce Pro»."
            hazy -> "Imagen con poco contraste: prueba el filtro «Realce Pro»."
            else -> ""
          }
        OpticalDiagnosis(
          suggestedQuad = DocumentQuadModel(),
          meanBrightness = brightness,
          effectiveContrast = contrast,
          sharpnessScore = contrast,
          isLowLight = lowLight,
          isHazyOrBlurry = hazy,
          adviceEs = advice,
        )
      } finally {
        bmp.recycle()
      }
    }

  override fun processDocumentPage(
    inputBytes: ByteArray,
    quad: DocumentQuadModel,
    filterMode: ScanFilterMode,
    maxSidePx: Int,
    jpegQuality: Int,
  ): Result<ByteArray> =
    runCatching {
      val src = decodeSampled(inputBytes, maxSidePx = maxSidePx.coerceIn(640, 2600))
        ?: throw IllegalArgumentException("No se pudo decodificar la imagen capturada.")
      try {
        val warped = warpWithPolyToPoly(src, quad, maxSidePx.coerceIn(640, 2600))
        try {
          val out = ByteArrayOutputStream()
          val filtered = applyFilterBitmap(warped, filterMode)
          try {
            filtered.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(45, 95), out)
          } finally {
            if (filtered !== warped) filtered.recycle()
          }
          out.toByteArray()
        } finally {
          warped.recycle()
        }
      } finally {
        src.recycle()
      }
    }

  override fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray> =
    LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(jpegPages)

  override fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray> =
    LocalMultiPagePdfCompiler.compileIdCardPdfSync(frontJpeg, backJpeg)

  override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> =
    runCatching {
      val headerOk = pdfBytes.size >= 5 && String(pdfBytes.copyOfRange(0, minOf(1024, pdfBytes.size))).contains("%PDF-")
      require(headerOk) { "El documento no tiene una cabecera PDF válida." }
      val rendererCount =
        runCatching {
          val tmp = File(cacheDir, "inspect_${System.nanoTime()}.pdf")
          try {
            tmp.writeBytes(pdfBytes)
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
              PdfRenderer(pfd).use { it.pageCount }
            }
          } finally {
            runCatching { tmp.delete() }
          }
        }.getOrDefault(0)
      if (rendererCount > 0) return@runCatching rendererCount
      val structuralCount = Regex("/Type\\s*/Page\\b(?!s)").findAll(String(pdfBytes, Charsets.ISO_8859_1)).count()
      require(structuralCount > 0) { "No se encontraron páginas válidas dentro del PDF." }
      structuralCount
    }

  override fun buildBlankA4Pdf(): Result<ByteArray> =
    pdfOps.buildBlankPdf(widthPt = 595f, heightPt = 842f, pageCount = 1)

  override fun buildBlankPdf(widthPt: Float, heightPt: Float, pageCount: Int): Result<ByteArray> =
    pdfOps.buildBlankPdf(widthPt, heightPt, pageCount)

  override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
    pdfOps.composePageLayers(pdfBytes, batch)

  override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
    pdfOps.applyRichTextBox(pdfBytes, spec)

  override fun stampImageOnPdf(
    pdfBytes: ByteArray,
    imageBytes: ByteArray,
    spec: PdfImageOverlaySpec,
  ): Result<ByteArray> = pdfOps.stampImage(pdfBytes, imageBytes, spec)

  override fun stampShapeOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    shape: com.nextscan.app.domain.model.PageComposerLayer.ShapeBox,
  ): Result<ByteArray> = pdfOps.composePageLayers(pdfBytes, PageCompositionBatch(page1Based, listOf(shape)))

  override fun stampQuickStampOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    stamp: com.nextscan.app.domain.model.PageComposerLayer.StampBox,
  ): Result<ByteArray> = pdfOps.composePageLayers(pdfBytes, PageCompositionBatch(page1Based, listOf(stamp)))

  override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
    pdfOps.mergePdfs(pdfs)

  override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
    pdfOps.reorderAndTransformPdf(pdfBytes, pages)

  override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
    pdfOps.splitPdfRange(pdfBytes, fromPage1Based, toPage1Based)

  override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> =
    pdfOps.stripPdfMetadata(pdfBytes)

  override fun stampSignatureOnPdf(
    pdfBytes: ByteArray,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
  ): Result<ByteArray> = pdfOps.stampSignature(pdfBytes, signaturePng, placement)

  override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation): Result<ByteArray> =
    pdfOps.addTextAnnotation(pdfBytes, annotation)

  override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> =
    pdfOps.addHighlightsBatch(pdfBytes, listOf(highlight))

  override fun addHighlightsBatchOnPdf(pdfBytes: ByteArray, highlights: List<PdfHighlightPlacement>): Result<ByteArray> =
    pdfOps.addHighlightsBatch(pdfBytes, highlights)

  override fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float): Result<ByteArray> =
    pdfOps.addWatermark(pdfBytes, text, opacity)

  override fun addPageNumbersToPdf(pdfBytes: ByteArray): Result<ByteArray> =
    pdfOps.addPageNumbers(pdfBytes)

  override fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int): Result<ByteArray> =
    pdfOps.compressExistingPdf(pdfBytes, maxSidePx, jpegQuality)

  override fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? {
    if (width < 32 || height < 32 || lumaBytes.size < width * height) return null
    val stepX = (width / 80).coerceAtLeast(1)
    val stepY = (height / 60).coerceAtLeast(1)
    val sw = width / stepX
    val sh = height / stepY
    if (sw < 16 || sh < 16) return null

    var sum = 0L
    var count = 0
    for (gy in 0 until sh) {
      val rowOffset = (gy * stepY) * width
      for (gx in 0 until sw) {
        sum += (lumaBytes[rowOffset + gx * stepX].toInt() and 0xFF)
        count++
      }
    }
    if (count == 0) return null
    val mean = (sum / count).toInt()
    val threshold = (mean + 18).coerceIn(115, 220)

    var minX = sw
    var minY = sh
    var maxX = 0
    var maxY = 0
    var bright = 0
    for (gy in 1 until sh - 1) {
      val rowOffset = (gy * stepY) * width
      for (gx in 1 until sw - 1) {
        val v = lumaBytes[rowOffset + gx * stepX].toInt() and 0xFF
        if (v >= threshold) {
          bright++
          if (gx < minX) minX = gx
          if (gx > maxX) maxX = gx
          if (gy < minY) minY = gy
          if (gy > maxY) maxY = gy
        }
      }
    }
    val areaRatio = bright.toFloat() / (sw * sh).toFloat()
    if (areaRatio < 0.14f || areaRatio > 0.90f || maxX <= minX + 4 || maxY <= minY + 4) return null

    val lx = (minX.toFloat() / sw.toFloat()).coerceIn(0.03f, 0.45f)
    val rx = (maxX.toFloat() / sw.toFloat()).coerceIn(0.55f, 0.97f)
    val ty = (minY.toFloat() / sh.toFloat()).coerceIn(0.03f, 0.45f)
    val by = (maxY.toFloat() / sh.toFloat()).coerceIn(0.55f, 0.97f)
    if ((rx - lx) * (by - ty) < 0.15f) return null
    return DocumentQuadModel(
      topLeft = NormalizedCorner(lx, ty),
      topRight = NormalizedCorner(rx, ty),
      bottomRight = NormalizedCorner(rx, by),
      bottomLeft = NormalizedCorner(lx, by),
    )
  }

  override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> =
    runCatching {
      val src = decodeSampled(jpegBytes, maxSidePx = 2400)
        ?: throw IllegalArgumentException("No se pudo decodificar la captura de libro.")
      try {
        val mid = src.width / 2
        val rightW = src.width - mid
        require(mid >= 32 && rightW >= 32 && src.height >= 32) {
          "La imagen es demasiado estrecha para dividirla en dos páginas de libro."
        }
        val leftBmp = Bitmap.createBitmap(src, 0, 0, mid, src.height)
        val rightBmp = Bitmap.createBitmap(src, mid, 0, rightW, src.height)
        try {
          val leftOut = ByteArrayOutputStream()
          val rightOut = ByteArrayOutputStream()
          leftBmp.compress(Bitmap.CompressFormat.JPEG, 88, leftOut)
          rightBmp.compress(Bitmap.CompressFormat.JPEG, 88, rightOut)
          leftOut.toByteArray() to rightOut.toByteArray()
        } finally {
          leftBmp.recycle()
          rightBmp.recycle()
        }
      } finally {
        src.recycle()
      }
    }

  private fun decodeSampled(bytes: ByteArray, maxSidePx: Int): Bitmap? {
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

  private fun warpWithPolyToPoly(src: Bitmap, quad: DocumentQuadModel, maxSidePx: Int): Bitmap {
    val sw = (src.width - 1).coerceAtLeast(1).toFloat()
    val sh = (src.height - 1).coerceAtLeast(1).toFloat()
    val srcPts = floatArrayOf(
      quad.topLeft.x * sw, quad.topLeft.y * sh,
      quad.topRight.x * sw, quad.topRight.y * sh,
      quad.bottomRight.x * sw, quad.bottomRight.y * sh,
      quad.bottomLeft.x * sw, quad.bottomLeft.y * sh,
    )
    val wTop = hypot((srcPts[2] - srcPts[0]).toDouble(), (srcPts[3] - srcPts[1]).toDouble())
    val wBot = hypot((srcPts[4] - srcPts[6]).toDouble(), (srcPts[5] - srcPts[7]).toDouble())
    val hLeft = hypot((srcPts[6] - srcPts[0]).toDouble(), (srcPts[7] - srcPts[1]).toDouble())
    val hRight = hypot((srcPts[4] - srcPts[2]).toDouble(), (srcPts[5] - srcPts[3]).toDouble())

    var outW = maxOf(wTop, wBot).roundToInt().coerceAtLeast(32)
    var outH = maxOf(hLeft, hRight).roundToInt().coerceAtLeast(32)
    val longest = maxOf(outW, outH)
    if (longest > maxSidePx) {
      val scale = maxSidePx.toFloat() / longest.toFloat()
      outW = (outW * scale).roundToInt().coerceAtLeast(32)
      outH = (outH * scale).roundToInt().coerceAtLeast(32)
    }

    val dstPts = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
    val matrix = Matrix()
    val mapped = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (mapped) {
      canvas.drawBitmap(src, matrix, paint)
    } else {
      val fallbackScale = minOf(outW.toFloat() / src.width, outH.toFloat() / src.height)
      val m = Matrix().apply { postScale(fallbackScale, fallbackScale) }
      canvas.drawBitmap(src, m, paint)
    }
    return out
  }

  private fun applyFilterBitmap(src: Bitmap, mode: ScanFilterMode): Bitmap {
    if (mode == ScanFilterMode.ORIGINAL) return src
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val cm =
      when (mode) {
        ScanFilterMode.MODO_LENTE_DIFICIL -> contrastColorMatrix(contrast = 1.38f, brightness = -18f)
        ScanFilterMode.DOCUMENTO_COLOR -> contrastColorMatrix(contrast = 1.22f, brightness = -8f)
        ScanFilterMode.ESCALA_GRISES ->
          ColorMatrix().apply {
            setSaturation(0f)
            postConcat(contrastColorMatrix(contrast = 1.20f, brightness = -6f))
          }
        ScanFilterMode.DOCUMENTO_BLANCO_NEGRO ->
          ColorMatrix().apply {
            setSaturation(0f)
            postConcat(contrastColorMatrix(contrast = 2.4f, brightness = -110f))
          }
        ScanFilterMode.ORIGINAL -> ColorMatrix()
      }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) }
    Canvas(out).drawBitmap(src, 0f, 0f, paint)
    return out
  }

  private fun contrastColorMatrix(contrast: Float, brightness: Float): ColorMatrix {
    val t = (-.5f * contrast + .5f) * 255f + brightness
    return ColorMatrix(
      floatArrayOf(
        contrast, 0f, 0f, 0f, t,
        0f, contrast, 0f, 0f, t,
        0f, 0f, contrast, 0f, t,
        0f, 0f, 0f, 1f, 0f,
      ),
    )
  }
}
