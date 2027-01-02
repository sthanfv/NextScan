package com.nextscan.app.data.nativebridge

import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.TextSpanStyleEngine

/**
 * Motor resiliente híbrido de NextScan: utiliza el motor nativo en Rust (`libnextscan_core.so`)
 * cuando está cargado y conmuta de forma determinista al respaldo local Android puro para
 * creación, escaneo, recorte, filtros, composición y edición completa de PDF si no está la librería nativa.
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
  ): Result<ByteArray> {
    if (NextScanNativeBridgeHelpers.hasEffectiveRotation(placement.rotationDeg) && !primaryRust.supportsNativeSpanScaleAndRotation) {
      return fallbackAndroid.stampSignatureOnPdf(pdfBytes, signaturePng, placement)
    }
    return runWithNativeFallback(
      primary = { primaryRust.stampSignatureOnPdf(pdfBytes, signaturePng, placement) },
      fallback = { fallbackAndroid.stampSignatureOnPdf(pdfBytes, signaturePng, placement) },
    )
  }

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

  override fun buildBlankPdf(widthPt: Float, heightPt: Float, pageCount: Int): Result<ByteArray> =
    activeEngine().buildBlankPdf(widthPt, heightPt, pageCount)

  override fun validateSfntFontBytes(fontBytes: ByteArray): Result<String> =
    activeEngine().validateSfntFontBytes(fontBytes)

  override fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
    activeEngine().inspectPdfPageLayout(pdfBytes, page1Based)

  override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
    val needsAlign =
      spec.alignment != com.nextscan.app.domain.model.ComposerTextAlignment.LEFT && !primaryRust.supportsNativeTextAlignment
    val needsScale =
      spec.richSpans.any { TextSpanStyleEngine.sanitizeFontScale(it.fontScale) != null } &&
        !primaryRust.supportsNativeSpanScaleAndRotation
    if (needsAlign || needsScale) {
      return fallbackAndroid.applyRichTextBoxOnPdf(pdfBytes, spec)
    }
    return runWithNativeFallback(
      primary = { primaryRust.applyRichTextBoxOnPdf(pdfBytes, spec) },
      fallback = { fallbackAndroid.applyRichTextBoxOnPdf(pdfBytes, spec) },
    )
  }

  override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> {
    if (NextScanNativeBridgeHelpers.hasEffectiveRotation(spec.rotationDeg) && !primaryRust.supportsNativeSpanScaleAndRotation) {
      return fallbackAndroid.stampImageOnPdf(pdfBytes, imageBytes, spec)
    }
    return runWithNativeFallback(
      primary = { primaryRust.stampImageOnPdf(pdfBytes, imageBytes, spec) },
      fallback = { fallbackAndroid.stampImageOnPdf(pdfBytes, imageBytes, spec) },
    )
  }

  override fun stampShapeOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    shape: com.nextscan.app.domain.model.PageComposerLayer.ShapeBox,
  ): Result<ByteArray> =
    runWithNativeFallback(
      primary = { primaryRust.stampShapeOnPdf(pdfBytes, page1Based, shape) },
      fallback = { fallbackAndroid.stampShapeOnPdf(pdfBytes, page1Based, shape) },
    )

  override fun stampQuickStampOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    stamp: com.nextscan.app.domain.model.PageComposerLayer.StampBox,
  ): Result<ByteArray> {
    if (NextScanNativeBridgeHelpers.hasEffectiveRotation(stamp.rotationDeg) && !primaryRust.supportsNativeSpanScaleAndRotation) {
      return fallbackAndroid.stampQuickStampOnPdf(pdfBytes, page1Based, stamp)
    }
    return runWithNativeFallback(
      primary = { primaryRust.stampQuickStampOnPdf(pdfBytes, page1Based, stamp) },
      fallback = { fallbackAndroid.stampQuickStampOnPdf(pdfBytes, page1Based, stamp) },
    )
  }

  override fun embedInvisibleOcrLayerOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    words: List<com.nextscan.app.domain.model.OcrWordBoxSpec>,
  ): Result<ByteArray> =
    runWithNativeFallback(
      primary = { primaryRust.embedInvisibleOcrLayerOnPdf(pdfBytes, page1Based, words) },
      fallback = { fallbackAndroid.embedInvisibleOcrLayerOnPdf(pdfBytes, page1Based, words) },
    )

  override fun redactRegionsDestructivelyOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    rects: List<com.nextscan.app.domain.model.PdfRedactionRect>,
  ): Result<ByteArray> =
    runWithNativeFallback(
      primary = { primaryRust.redactRegionsDestructivelyOnPdf(pdfBytes, page1Based, rects) },
      fallback = { fallbackAndroid.redactRegionsDestructivelyOnPdf(pdfBytes, page1Based, rects) },
    )

  override fun sanitizeActivePdfContent(pdfBytes: ByteArray): Result<ByteArray> =
    runWithNativeFallback(
      primary = { primaryRust.sanitizeActivePdfContent(pdfBytes) },
      fallback = { fallbackAndroid.sanitizeActivePdfContent(pdfBytes) },
    )

  override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> {
    val hasNonLeft =
      batch.layers.any {
        it is com.nextscan.app.domain.model.PageComposerLayer.TextBox &&
          it.alignment != com.nextscan.app.domain.model.ComposerTextAlignment.LEFT
      }
    val hasRichSpans =
      batch.layers.any {
        it is com.nextscan.app.domain.model.PageComposerLayer.TextBox && it.richSpans.isNotEmpty()
      }
    val hasScaledSpans =
      batch.layers.any {
        it is com.nextscan.app.domain.model.PageComposerLayer.TextBox &&
          it.richSpans.any { sp -> TextSpanStyleEngine.sanitizeFontScale(sp.fontScale) != null }
      }
    val hasCustomRotation =
      batch.layers.any {
        when (it) {
          is com.nextscan.app.domain.model.PageComposerLayer.ImageBox ->
            NextScanNativeBridgeHelpers.hasEffectiveRotation(it.rotationDeg)
          is com.nextscan.app.domain.model.PageComposerLayer.SignatureBox ->
            NextScanNativeBridgeHelpers.hasEffectiveRotation(it.rotationDeg)
          is com.nextscan.app.domain.model.PageComposerLayer.StampBox ->
            NextScanNativeBridgeHelpers.hasEffectiveRotation(it.rotationDeg)
          else -> false
        }
      }
    val needsTextFallback = (hasNonLeft || hasRichSpans) && !primaryRust.supportsNativeTextAlignment
    val needsScaleOrRotationFallback =
      (hasCustomRotation || hasScaledSpans) && !primaryRust.supportsNativeSpanScaleAndRotation
    if (needsTextFallback || needsScaleOrRotationFallback) {
      return fallbackAndroid.composePageLayersOnPdf(pdfBytes, batch)
    }
    return runWithNativeFallback(
      primary = { primaryRust.composePageLayersOnPdf(pdfBytes, batch) },
      fallback = { fallbackAndroid.composePageLayersOnPdf(pdfBytes, batch) },
    )
  }

  private inline fun runWithNativeFallback(
    primary: () -> Result<ByteArray>,
    fallback: () -> Result<ByteArray>,
  ): Result<ByteArray> {
    if (!isNativeAvailable()) return fallback()
    val res =
      try {
        primary()
      } catch (_: UnsatisfiedLinkError) {
        return fallback()
      } catch (_: UnsupportedOperationException) {
        return fallback()
      }
    val err = res.exceptionOrNull()
    return if (err is UnsatisfiedLinkError || err is UnsupportedOperationException) fallback() else res
  }
}
