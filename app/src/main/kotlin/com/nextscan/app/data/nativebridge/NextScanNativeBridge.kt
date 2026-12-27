package com.nextscan.app.data.nativebridge

import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import org.json.JSONObject

/**
 * Contrato puro del motor de procesamiento óptico y edición PDF.
 * Permite ejecutar el motor nativo Rust en producción e inyectar implementaciones verificables en pruebas.
 */
interface NativeScanEngine {
  /** Indica si el motor nativo Rust está cargado en memoria para compilación directa de lotes JPEG. */
  val supportsNativePdfBatch: Boolean get() = false

  fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis>
  fun processDocumentPage(
    inputBytes: ByteArray,
    quad: DocumentQuadModel,
    filterMode: ScanFilterMode,
    maxSidePx: Int,
    jpegQuality: Int,
  ): Result<ByteArray>
  fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray>
  fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray>
  fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int>
  fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray>
  fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray>
  fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray>
  fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray>
  fun stampSignatureOnPdf(
    pdfBytes: ByteArray,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
  ): Result<ByteArray>
  fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation): Result<ByteArray>
  fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray>
  fun addHighlightsBatchOnPdf(pdfBytes: ByteArray, highlights: List<PdfHighlightPlacement>): Result<ByteArray> {
    if (highlights.isEmpty()) return Result.failure(IllegalArgumentException("Agrega al menos un área de resaltado."))
    var current = pdfBytes
    for (hi in highlights) {
      current = addHighlightOnPdf(current, hi).getOrElse { return Result.failure(it) }
    }
    return Result.success(current)
  }
  fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float = 0.20f): Result<ByteArray>
  fun addPageNumbersToPdf(pdfBytes: ByteArray): Result<ByteArray>
  fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int): Result<ByteArray>
  fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel?
  fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>>
  fun extractPdfPageText(pdfBytes: ByteArray, page1Based: Int): Result<String> = Result.success("")
  fun buildBlankA4Pdf(): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Página en blanco no disponible en este motor."))
}

/**
 * Puente JNI directo hacia `libnextscan_core.so` (Rust).
 * Nunca silencia fallos: si la librería nativa no cargó o Rust devuelve error, retorna `Result.failure` en español.
 */
object NextScanNativeBridge : NativeScanEngine {

  private val loadError: String? =
    try {
      System.loadLibrary("nextscan_core")
      null
    } catch (_: UnsatisfiedLinkError) {
      "El módulo de procesamiento avanzado no está disponible en este dispositivo."
    } catch (_: Throwable) {
      "No se pudo iniciar el módulo de procesamiento avanzado en este dispositivo."
    }

  /** Indica si la librería nativa `libnextscan_core.so` fue cargada correctamente en memoria. */
  val isNativeLoaded: Boolean
    get() = loadError == null

  override val supportsNativePdfBatch: Boolean
    get() = isNativeLoaded

  private fun ensureLoaded(): Result<Unit> =
    if (loadError == null) Result.success(Unit) else Result.failure(IllegalStateException(loadError))

  override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> =
    ensureLoaded().mapCatching {
      val jsonText = nativeInspectImageOptical(inputBytes)
      parseOpticalDiagnosisJson(jsonText)
    }

  override fun processDocumentPage(
    inputBytes: ByteArray,
    quad: DocumentQuadModel,
    filterMode: ScanFilterMode,
    maxSidePx: Int,
    jpegQuality: Int,
  ): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeProcessDocumentPage(
        inputBytes,
        quad.toFloatArray(),
        filterMode.nativeCode,
        maxSidePx,
        jpegQuality,
      )
    }

  override fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeBuildPdfFromJpegs(jpegPages.toTypedArray())
    }

  override fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeBuildIdCardPdf(frontJpeg, backJpeg)
    }

  override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> =
    ensureLoaded().mapCatching {
      nativeInspectPdfPageCount(pdfBytes)
    }

  override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeMergePdfs(pdfs.toTypedArray())
    }

  override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val pageNumbers = IntArray(pages.size) { pages[it].sourcePage1Based }
      val rotations = IntArray(pages.size) { pages[it].extraRotationDeg }
      nativeReorderAndTransformPdf(pdfBytes, pageNumbers, rotations)
    }

  override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeSplitPdfRange(pdfBytes, fromPage1Based, toPage1Based)
    }

  override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeStripPdfMetadata(pdfBytes)
    }

  override fun stampSignatureOnPdf(
    pdfBytes: ByteArray,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
  ): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeStampSignatureOnPdf(
        pdfBytes,
        signaturePng,
        placement.page1Based,
        placement.xNorm,
        placement.yNorm,
        placement.widthNorm,
        placement.heightNorm,
        placement.dateLabel.orEmpty(),
      )
    }

  override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeAddTextAnnotationOnPdf(
        pdfBytes,
        annotation.page1Based,
        annotation.xNorm,
        annotation.yNorm,
        annotation.fontSizePt,
        annotation.colorRgb,
        annotation.coverBackground,
        annotation.text,
      )
    }

  override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeAddHighlightOnPdf(
        pdfBytes,
        highlight.page1Based,
        highlight.xNorm,
        highlight.yNorm,
        highlight.widthNorm,
        highlight.heightNorm,
        highlight.colorRgb,
      )
    }

  override fun addHighlightsBatchOnPdf(pdfBytes: ByteArray, highlights: List<PdfHighlightPlacement>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      require(highlights.isNotEmpty()) { "Agrega al menos un área de resaltado." }
      val pages = IntArray(highlights.size) { highlights[it].page1Based }
      val coords = FloatArray(highlights.size * 4)
      val colors = IntArray(highlights.size) { highlights[it].colorRgb }
      highlights.forEachIndexed { idx, hi ->
        val b = idx * 4
        coords[b] = hi.xNorm
        coords[b + 1] = hi.yNorm
        coords[b + 2] = hi.widthNorm
        coords[b + 3] = hi.heightNorm
      }
      nativeAddHighlightsBatchOnPdf(pdfBytes, pages, coords, colors)
    }

  override fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeAddWatermarkToPdf(pdfBytes, text, opacity) }

  override fun addPageNumbersToPdf(pdfBytes: ByteArray): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeAddPageNumbersToPdf(pdfBytes) }

  override fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeCompressExistingPdf(pdfBytes, maxSidePx, jpegQuality) }

  override fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? {
    if (!isNativeLoaded || lumaBytes.isEmpty() || width <= 0 || height <= 0) return null
    val coords = runCatching { nativeDetectLiveQuadLuma(lumaBytes, width, height) }.getOrNull() ?: return null
    if (coords.size < 8) return null
    return DocumentQuadModel(
      topLeft = NormalizedCorner(coords[0].coerceIn(0.01f, 0.99f), coords[1].coerceIn(0.01f, 0.99f)),
      topRight = NormalizedCorner(coords[2].coerceIn(0.01f, 0.99f), coords[3].coerceIn(0.01f, 0.99f)),
      bottomRight = NormalizedCorner(coords[4].coerceIn(0.01f, 0.99f), coords[5].coerceIn(0.01f, 0.99f)),
      bottomLeft = NormalizedCorner(coords[6].coerceIn(0.01f, 0.99f), coords[7].coerceIn(0.01f, 0.99f)),
    )
  }

  override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> =
    ensureLoaded().mapCatching {
      val halves = nativeSplitBookSpreadJpeg(jpegBytes)
      require(halves.size == 2 && halves[0].isNotEmpty() && halves[1].isNotEmpty()) {
        "No se pudieron separar las dos páginas del libro."
      }
      halves[0] to halves[1]
    }

  internal fun parseOpticalDiagnosisJson(jsonText: String): OpticalDiagnosis {
    val obj = JSONObject(jsonText)
    return OpticalDiagnosis(
      suggestedQuad =
        DocumentQuadModel(
          topLeft = NormalizedCorner(obj.optDouble("tlx", 0.06).toFloat(), obj.optDouble("tly", 0.06).toFloat()),
          topRight = NormalizedCorner(obj.optDouble("trx", 0.94).toFloat(), obj.optDouble("try", 0.06).toFloat()),
          bottomRight = NormalizedCorner(obj.optDouble("brx", 0.94).toFloat(), obj.optDouble("bry", 0.94).toFloat()),
          bottomLeft = NormalizedCorner(obj.optDouble("blx", 0.06).toFloat(), obj.optDouble("bly", 0.94).toFloat()),
        ),
      meanBrightness = obj.optDouble("brightness", 128.0).toFloat(),
      effectiveContrast = obj.optDouble("contrast", 100.0).toFloat(),
      sharpnessScore = obj.optDouble("sharpness", 100.0).toFloat(),
      isLowLight = obj.optBoolean("lowLight", false),
      isHazyOrBlurry = obj.optBoolean("hazy", false),
      adviceEs = obj.optString("advice", ""),
    )
  }

  private external fun nativeInspectImageOptical(inputBytes: ByteArray): String
  private external fun nativeProcessDocumentPage(
    inputBytes: ByteArray,
    quadCoords: FloatArray,
    filterMode: Int,
    maxSide: Int,
    jpegQuality: Int,
  ): ByteArray
  private external fun nativeBuildPdfFromJpegs(pages: Array<ByteArray>): ByteArray
  private external fun nativeBuildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): ByteArray
  private external fun nativeInspectPdfPageCount(pdfBytes: ByteArray): Int
  private external fun nativeMergePdfs(pdfs: Array<ByteArray>): ByteArray
  private external fun nativeReorderAndTransformPdf(
    pdfBytes: ByteArray,
    pageNumbers: IntArray,
    rotationsDeg: IntArray,
  ): ByteArray
  private external fun nativeSplitPdfRange(pdfBytes: ByteArray, fromPage: Int, toPage: Int): ByteArray
  private external fun nativeStripPdfMetadata(pdfBytes: ByteArray): ByteArray
  private external fun nativeStampSignatureOnPdf(
    pdfBytes: ByteArray,
    signaturePng: ByteArray,
    page1Based: Int,
    xNorm: Float,
    yNorm: Float,
    widthNorm: Float,
    heightNorm: Float,
    dateLabel: String,
  ): ByteArray
  private external fun nativeAddTextAnnotationOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    xNorm: Float,
    yNorm: Float,
    fontSizePt: Float,
    colorRgb: Int,
    coverBackground: Boolean,
    text: String,
  ): ByteArray
  private external fun nativeAddHighlightOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    xNorm: Float,
    yNorm: Float,
    widthNorm: Float,
    heightNorm: Float,
    colorRgb: Int,
  ): ByteArray
  private external fun nativeAddHighlightsBatchOnPdf(
    pdfBytes: ByteArray,
    pages1Based: IntArray,
    coordsXywh: FloatArray,
    colorsRgb: IntArray,
  ): ByteArray
  private external fun nativeAddWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float): ByteArray
  private external fun nativeAddPageNumbersToPdf(pdfBytes: ByteArray): ByteArray
  private external fun nativeCompressExistingPdf(pdfBytes: ByteArray, maxImageSide: Int, jpegQuality: Int): ByteArray
  private external fun nativeDetectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): FloatArray?
  private external fun nativeSplitBookSpreadJpeg(jpegBytes: ByteArray): Array<ByteArray>
  private external fun nativeExtractPdfPageText(pdfBytes: ByteArray, page1Based: Int): String
  private external fun nativeBuildBlankA4Pdf(): ByteArray

  override fun extractPdfPageText(pdfBytes: ByteArray, page1Based: Int): Result<String> =
    ensureLoaded().mapCatching { nativeExtractPdfPageText(pdfBytes, page1Based) }

  override fun buildBlankA4Pdf(): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeBuildBlankA4Pdf() }
}
