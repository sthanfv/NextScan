package com.nextscan.app.data.nativebridge

import com.nextscan.app.data.fonts.SfntFontValidator
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode

/**
 * Contrato puro del motor de procesamiento óptico, tipográfico y de edición estructural PDF.
 * Permite ejecutar el motor nativo Rust en producción e inyectar implementaciones verificables en pruebas.
 */
@Suppress("TooManyFunctions")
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
  fun validateSfntFontBytes(fontBytes: ByteArray): Result<String> =
    SfntFontValidator.validateStructure(fontBytes)
  fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
    Result.success(emptyList())
  fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Edición tipográfica directa requiere motor nativo."))
  fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Estampado libre de imagen requiere motor nativo."))
}
