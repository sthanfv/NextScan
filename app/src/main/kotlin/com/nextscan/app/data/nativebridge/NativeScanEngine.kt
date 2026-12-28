package com.nextscan.app.data.nativebridge

import com.nextscan.app.data.fonts.SfntFontValidator
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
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

  /** Indica si la implementación soporta alineación vectorial CENTER/RIGHT/JUSTIFY de forma nativa. */
  val supportsNativeTextAlignment: Boolean get() = false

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
  fun buildBlankA4Pdf(): Result<ByteArray> = buildBlankPdf(widthPt = 595f, heightPt = 842f, pageCount = 1)
  fun buildBlankPdf(widthPt: Float, heightPt: Float, pageCount: Int = 1): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Creación de PDF en blanco no disponible en este motor."))
  fun validateSfntFontBytes(fontBytes: ByteArray): Result<String> =
    SfntFontValidator.validateStructure(fontBytes)
  fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
    Result.success(emptyList())
  fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Edición tipográfica directa requiere motor nativo."))
  fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Estampado libre de imagen requiere motor nativo."))
  fun stampShapeOnPdf(pdfBytes: ByteArray, page1Based: Int, shape: PageComposerLayer.ShapeBox): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Estampado vectorial de formas no disponible en este motor."))
  fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Estampado vectorial de sellos no disponible en este motor."))
  fun embedInvisibleOcrLayerOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    words: List<com.nextscan.app.domain.model.OcrWordBoxSpec>,
  ): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Capa OCR invisible no disponible en este motor."))
  fun redactRegionsDestructivelyOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    rects: List<com.nextscan.app.domain.model.PdfRedactionRect>,
  ): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Censura irreversible no disponible en este motor."))
  fun sanitizeActivePdfContent(pdfBytes: ByteArray): Result<ByteArray> =
    Result.failure(UnsupportedOperationException("Saneamiento en modo seguro no disponible en este motor."))

  /**
   * Compone un lote ordenado de capas (resaltados, textos, formas, sellos, imágenes y firmas) sobre una página.
   * Por defecto aplica cada capa de forma secuencial usando los métodos vectoriales del motor activo.
   */
  fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> {
    if (batch.layers.isEmpty()) {
      return Result.failure(IllegalArgumentException("Agrega al menos un elemento a la página."))
    }
    var current = pdfBytes
    for (layer in batch.layers) {
      current =
        when (layer) {
          is PageComposerLayer.HighlightBox ->
            addHighlightOnPdf(
              current,
              PdfHighlightPlacement(
                page1Based = batch.page1Based,
                xNorm = layer.xNorm,
                yNorm = layer.yNorm,
                widthNorm = layer.widthNorm,
                heightNorm = layer.heightNorm,
                colorRgb = layer.colorRgb,
              ),
            )
          is PageComposerLayer.TextBox ->
            applyRichTextBoxOnPdf(current, layer.toRichTextBoxSpec(batch.page1Based))
          is PageComposerLayer.ShapeBox ->
            stampShapeOnPdf(current, batch.page1Based, layer)
          is PageComposerLayer.StampBox ->
            stampQuickStampOnPdf(current, batch.page1Based, layer)
          is PageComposerLayer.ImageBox ->
            stampImageOnPdf(
              current,
              layer.imageBytes,
              PdfImageOverlaySpec(
                page1Based = batch.page1Based,
                xNorm = layer.xNorm,
                yNorm = layer.yNorm,
                widthNorm = layer.widthNorm,
                heightNorm = layer.heightNorm,
                keepAspectRatio = layer.keepAspectRatio,
              ),
            )
          is PageComposerLayer.SignatureBox ->
            stampSignatureOnPdf(
              current,
              layer.signaturePng,
              PdfSignaturePlacement(
                page1Based = batch.page1Based,
                xNorm = layer.xNorm,
                yNorm = layer.yNorm,
                widthNorm = layer.widthNorm,
                heightNorm = layer.heightNorm,
                dateLabel = layer.dateLabel,
              ),
            )
        }.getOrElse { return Result.failure(it) }
    }
    return Result.success(current)
  }
}
