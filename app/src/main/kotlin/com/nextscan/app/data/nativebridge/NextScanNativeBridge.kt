package com.nextscan.app.data.nativebridge

import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.ScanFilterMode
import org.json.JSONObject

/**
 * Contrato puro del motor de procesamiento óptico y edición PDF.
 * Permite ejecutar el motor nativo Rust en producción e inyectar implementaciones verificables en pruebas.
 */
interface NativeScanEngine {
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
    } catch (err: UnsatisfiedLinkError) {
      "No se pudo cargar el motor nativo Rust (${err.message ?: "arquitectura no compatible"})."
    } catch (err: Throwable) {
      "Error inicializando el motor nativo Rust: ${err.message ?: "desconocido"}."
    }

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
}
