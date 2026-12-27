package com.nextscan.app.data.nativebridge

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
 * Motor resiliente híbrido de NextScan: utiliza el motor nativo en Rust (`libnextscan_core.so`)
 * cuando está cargado y conmuta de forma determinista al respaldo local Android puro para
 * escaneo, recorte, filtros y compilación multipágina PDF si la librería nativa no está presente.
 */
class ResilientScanEngine(
  private val primaryRust: NativeScanEngine,
  private val fallbackAndroid: NativeScanEngine,
  private val isNativeAvailable: () -> Boolean,
) : NativeScanEngine {

  private fun activeEngine(): NativeScanEngine = if (isNativeAvailable()) primaryRust else fallbackAndroid

  override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> =
    activeEngine().inspectImageOptical(inputBytes)

  override fun processDocumentPage(
    inputBytes: ByteArray,
    quad: DocumentQuadModel,
    filterMode: ScanFilterMode,
    maxSidePx: Int,
    jpegQuality: Int,
  ): Result<ByteArray> = activeEngine().processDocumentPage(inputBytes, quad, filterMode, maxSidePx, jpegQuality)

  override fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray> =
    activeEngine().buildPdfFromJpegs(jpegPages)

  override fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray> =
    activeEngine().buildIdCardPdf(frontJpeg, backJpeg)

  override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> =
    activeEngine().inspectPdfPageCount(pdfBytes)

  override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
    activeEngine().mergePdfs(pdfs)

  override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
    activeEngine().reorderAndTransformPdf(pdfBytes, pages)

  override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
    activeEngine().splitPdfRange(pdfBytes, fromPage1Based, toPage1Based)

  override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> =
    activeEngine().stripPdfMetadata(pdfBytes)

  override fun stampSignatureOnPdf(
    pdfBytes: ByteArray,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
  ): Result<ByteArray> = activeEngine().stampSignatureOnPdf(pdfBytes, signaturePng, placement)

  override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation): Result<ByteArray> =
    activeEngine().addTextAnnotationOnPdf(pdfBytes, annotation)

  override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> =
    activeEngine().addHighlightOnPdf(pdfBytes, highlight)

  override fun addHighlightsBatchOnPdf(pdfBytes: ByteArray, highlights: List<PdfHighlightPlacement>): Result<ByteArray> =
    activeEngine().addHighlightsBatchOnPdf(pdfBytes, highlights)

  override fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float): Result<ByteArray> =
    activeEngine().addWatermarkToPdf(pdfBytes, text, opacity)

  override fun addPageNumbersToPdf(pdfBytes: ByteArray): Result<ByteArray> =
    activeEngine().addPageNumbersToPdf(pdfBytes)

  override fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int): Result<ByteArray> =
    activeEngine().compressExistingPdf(pdfBytes, maxSidePx, jpegQuality)

  override fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? =
    activeEngine().detectLiveQuadLuma(lumaBytes, width, height)

  override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> =
    activeEngine().splitBookSpreadJpeg(jpegBytes)

  override fun extractPdfPageText(pdfBytes: ByteArray, page1Based: Int): Result<String> =
    activeEngine().extractPdfPageText(pdfBytes, page1Based)

  override fun buildBlankA4Pdf(): Result<ByteArray> =
    activeEngine().buildBlankA4Pdf()

  override fun validateSfntFontBytes(fontBytes: ByteArray): Result<String> =
    activeEngine().validateSfntFontBytes(fontBytes)

  override fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
    activeEngine().inspectPdfPageLayout(pdfBytes, page1Based)

  override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
    activeEngine().applyRichTextBoxOnPdf(pdfBytes, spec)

  override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
    activeEngine().stampImageOnPdf(pdfBytes, imageBytes, spec)
}
