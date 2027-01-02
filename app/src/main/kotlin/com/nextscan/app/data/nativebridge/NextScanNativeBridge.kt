package com.nextscan.app.data.nativebridge

import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.OcrWordBoxSpec
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.TextSpanStyleEngine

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

  private val vectorCapabilitiesMask: Int by lazy {
    if (loadError != null) {
      0
    } else {
      try {
        nativeGetVectorCapabilities()
      } catch (_: UnsatisfiedLinkError) {
        0
      }
    }
  }

  /** Indica si la librería nativa `libnextscan_core.so` fue cargada correctamente en memoria. */
  val isNativeLoaded: Boolean
    get() = loadError == null

  override val supportsNativePdfBatch: Boolean
    get() = isNativeLoaded

  override val supportsNativeTextAlignment: Boolean
    get() = isNativeLoaded

  override val supportsNativeSpanScaleAndRotation: Boolean
    get() =
      isNativeLoaded &&
        (vectorCapabilitiesMask and NextScanNativeBridgeHelpers.REQUIRED_VECTOR_CAPABILITIES_MASK) ==
        NextScanNativeBridgeHelpers.REQUIRED_VECTOR_CAPABILITIES_MASK

  override val supportsNativeDualFontSpans: Boolean
    get() =
      isNativeLoaded &&
        (vectorCapabilitiesMask and NextScanNativeBridgeHelpers.VECTOR_CAP_DUAL_FONT_SPANS) ==
        NextScanNativeBridgeHelpers.VECTOR_CAP_DUAL_FONT_SPANS

  private fun ensureLoaded(): Result<Unit> =
    if (loadError == null) Result.success(Unit) else Result.failure(IllegalStateException(loadError))

  override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> =
    ensureLoaded().mapCatching {
      parseOpticalDiagnosisJson(nativeInspectImageOptical(inputBytes))
    }

  override fun processDocumentPage(
    inputBytes: ByteArray,
    quad: DocumentQuadModel,
    filterMode: ScanFilterMode,
    maxSidePx: Int,
    jpegQuality: Int,
  ): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeProcessDocumentPage(inputBytes, quad.toFloatArray(), filterMode.nativeCode, maxSidePx, jpegQuality)
    }

  override fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeBuildPdfFromJpegs(jpegPages.toTypedArray()) }

  override fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeBuildIdCardPdf(frontJpeg, backJpeg) }

  override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> =
    ensureLoaded().mapCatching { nativeInspectPdfPageCount(pdfBytes) }

  override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeMergePdfs(pdfs.toTypedArray()) }

  override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val pageNumbers = IntArray(pages.size) { pages[it].sourcePage1Based }
      val rotations = IntArray(pages.size) { pages[it].extraRotationDeg }
      nativeReorderAndTransformPdf(pdfBytes, pageNumbers, rotations)
    }

  override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeSplitPdfRange(pdfBytes, fromPage1Based, toPage1Based) }

  override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeStripPdfMetadata(pdfBytes) }

  override fun stampSignatureOnPdf(
    pdfBytes: ByteArray,
    signaturePng: ByteArray,
    placement: PdfSignaturePlacement,
  ): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val label = placement.dateLabel.orEmpty()
      val rotDeg = NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(placement.rotationDeg)
      if (rotDeg != 0f) {
        nativeStampSignatureRotatedOnPdf(
          pdfBytes, signaturePng, placement.page1Based,
          placement.xNorm, placement.yNorm, placement.widthNorm, placement.heightNorm, label, rotDeg,
        )
      } else {
        nativeStampSignatureOnPdf(
          pdfBytes, signaturePng, placement.page1Based,
          placement.xNorm, placement.yNorm, placement.widthNorm, placement.heightNorm, label,
        )
      }
    }

  override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeAddTextAnnotationOnPdf(
        pdfBytes, annotation.page1Based, annotation.xNorm, annotation.yNorm,
        annotation.fontSizePt, annotation.colorRgb, annotation.coverBackground, annotation.text,
      )
    }

  override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeAddHighlightOnPdf(
        pdfBytes, highlight.page1Based, highlight.xNorm, highlight.yNorm,
        highlight.widthNorm, highlight.heightNorm, highlight.colorRgb,
      )
    }

  override fun addHighlightsBatchOnPdf(pdfBytes: ByteArray, highlights: List<PdfHighlightPlacement>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      require(highlights.isNotEmpty()) { "Agrega al menos un área de resaltado." }
      val (pages, coords, colors) = NextScanNativeBridgeHelpers.packHighlights(highlights)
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
    val coords = runCatching { nativeDetectLiveQuadLuma(lumaBytes, width, height) }.getOrNull()
    return NextScanNativeBridgeHelpers.parseLiveQuadCoords(coords)
  }

  override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> =
    ensureLoaded().mapCatching {
      val halves = nativeSplitBookSpreadJpeg(jpegBytes)
      require(halves.size == 2 && halves[0].isNotEmpty() && halves[1].isNotEmpty()) {
        "No se pudieron separar las dos páginas del libro."
      }
      halves[0] to halves[1]
    }

  internal fun parseOpticalDiagnosisJson(jsonText: String): OpticalDiagnosis =
    NextScanNativeBridgeHelpers.parseOpticalDiagnosisJson(jsonText)

  private external fun nativeGetVectorCapabilities(): Int
  private external fun nativeInspectImageOptical(inputBytes: ByteArray): String
  private external fun nativeProcessDocumentPage(inputBytes: ByteArray, quadCoords: FloatArray, filterMode: Int, maxSide: Int, jpegQuality: Int): ByteArray
  private external fun nativeBuildPdfFromJpegs(pages: Array<ByteArray>): ByteArray
  private external fun nativeBuildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): ByteArray
  private external fun nativeInspectPdfPageCount(pdfBytes: ByteArray): Int
  private external fun nativeMergePdfs(pdfs: Array<ByteArray>): ByteArray
  private external fun nativeReorderAndTransformPdf(pdfBytes: ByteArray, pageNumbers: IntArray, rotationsDeg: IntArray): ByteArray
  private external fun nativeSplitPdfRange(pdfBytes: ByteArray, fromPage: Int, toPage: Int): ByteArray
  private external fun nativeStripPdfMetadata(pdfBytes: ByteArray): ByteArray
  private external fun nativeStampSignatureOnPdf(
    pdfBytes: ByteArray, signaturePng: ByteArray, page1Based: Int,
    xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float, dateLabel: String,
  ): ByteArray
  private external fun nativeStampSignatureRotatedOnPdf(
    pdfBytes: ByteArray, signaturePng: ByteArray, page1Based: Int,
    xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float, dateLabel: String, rotationDeg: Float,
  ): ByteArray
  private external fun nativeAddTextAnnotationOnPdf(
    pdfBytes: ByteArray, page1Based: Int, xNorm: Float, yNorm: Float,
    fontSizePt: Float, colorRgb: Int, coverBackground: Boolean, text: String,
  ): ByteArray
  private external fun nativeAddHighlightOnPdf(
    pdfBytes: ByteArray, page1Based: Int, xNorm: Float, yNorm: Float,
    widthNorm: Float, heightNorm: Float, colorRgb: Int,
  ): ByteArray
  private external fun nativeAddHighlightsBatchOnPdf(pdfBytes: ByteArray, pages1Based: IntArray, coordsXywh: FloatArray, colorsRgb: IntArray): ByteArray
  private external fun nativeAddWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float): ByteArray
  private external fun nativeAddPageNumbersToPdf(pdfBytes: ByteArray): ByteArray
  private external fun nativeCompressExistingPdf(pdfBytes: ByteArray, maxImageSide: Int, jpegQuality: Int): ByteArray
  private external fun nativeDetectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): FloatArray?
  private external fun nativeSplitBookSpreadJpeg(jpegBytes: ByteArray): Array<ByteArray>
  private external fun nativeExtractPdfPageText(pdfBytes: ByteArray, page1Based: Int): String
  private external fun nativeBuildBlankA4Pdf(): ByteArray
  private external fun nativeBuildBlankPdfWithSize(widthPt: Float, heightPt: Float, pageCount: Int): ByteArray
  private external fun nativeValidateSfntFontBytes(fontBytes: ByteArray): String
  private external fun nativeInspectPdfPageLayoutJson(pdfBytes: ByteArray, page1Based: Int): String
  private external fun nativeApplyRichTextBoxOnPdf(
    pdfBytes: ByteArray, page1Based: Int, metrics8: FloatArray, textRgb: Int, coverBackground: Boolean,
    coverRgb: Int, familyClass: String, isBold: Boolean, isItalic: Boolean, customTtfBytes: ByteArray, text: String,
  ): ByteArray
  private external fun nativeStampImageOnPdf(
    pdfBytes: ByteArray, imageBytes: ByteArray, page1Based: Int, rect4: FloatArray, keepAspectRatio: Boolean,
  ): ByteArray
  private external fun nativeStampImageRotatedOnPdf(
    pdfBytes: ByteArray, imageBytes: ByteArray, page1Based: Int, rect4: FloatArray, keepAspectRatio: Boolean, rotationDeg: Float,
  ): ByteArray
  private external fun nativeStampShapeOnPdf(
    pdfBytes: ByteArray, page1Based: Int, kindCode: Int, rect4: FloatArray,
    strokeRgb: Int, strokeWidthPt: Float, filled: Boolean,
  ): ByteArray
  private external fun nativeStampShapeStyledOnPdf(
    pdfBytes: ByteArray, page1Based: Int, kindCode: Int, rect4: FloatArray,
    strokeRgb: Int, strokeWidthPt: Float, filled: Boolean, fillAlpha: Float, opacity: Float,
  ): ByteArray
  private external fun nativeStampQuickStampOnPdf(
    pdfBytes: ByteArray, page1Based: Int, rect4: FloatArray, colorRgb: Int, tilted: Boolean, label: String, dateLabel: String,
  ): ByteArray
  private external fun nativeStampQuickStampStyledOnPdf(
    pdfBytes: ByteArray, page1Based: Int, rect4: FloatArray, colorRgb: Int, tilted: Boolean,
    label: String, dateLabel: String, familyClass: String, customTtfBytes: ByteArray,
  ): ByteArray
  private external fun nativeStampQuickStampRotatedOnPdf(
    pdfBytes: ByteArray, page1Based: Int, rect4: FloatArray, colorRgb: Int, tilted: Boolean,
    label: String, dateLabel: String, familyClass: String, customTtfBytes: ByteArray, rotationDeg: Float,
  ): ByteArray
  private external fun nativeApplyRichTextBoxAlignedOnPdf(
    pdfBytes: ByteArray, page1Based: Int, metrics8: FloatArray, textRgb: Int, coverBackground: Boolean,
    coverRgb: Int, familyClass: String, isBold: Boolean, isItalic: Boolean, alignmentCode: Int,
    customTtfBytes: ByteArray, text: String,
  ): ByteArray
  private external fun nativeApplyRichTextBoxSpannedOnPdf(
    pdfBytes: ByteArray, page1Based: Int, metrics8: FloatArray, textRgb: Int, coverBackground: Boolean,
    coverRgb: Int, familyClass: String, isBold: Boolean, isItalic: Boolean, alignmentCode: Int,
    customTtfBytes: ByteArray, text: String, spansJson: String,
  ): ByteArray
  private external fun nativeApplyRichTextBoxSpannedDualFontOnPdf(
    pdfBytes: ByteArray, page1Based: Int, metrics8: FloatArray, textRgb: Int, coverBackground: Boolean,
    coverRgb: Int, familyClass: String, isBold: Boolean, isItalic: Boolean, alignmentCode: Int,
    customTtfBytes: ByteArray, customBoldTtfBytes: ByteArray, text: String, spansJson: String,
  ): ByteArray
  private external fun nativeEmbedInvisibleOcrLayerOnPdf(
    pdfBytes: ByteArray, page1Based: Int, coordsXywh: FloatArray, words: Array<String>,
  ): ByteArray
  private external fun nativeRedactRegionsDestructivelyOnPdf(
    pdfBytes: ByteArray, page1Based: Int, rectsXywh: FloatArray,
  ): ByteArray
  private external fun nativeSanitizeActivePdfContent(pdfBytes: ByteArray): ByteArray

  override fun extractPdfPageText(pdfBytes: ByteArray, page1Based: Int): Result<String> =
    ensureLoaded().mapCatching { nativeExtractPdfPageText(pdfBytes, page1Based) }

  override fun buildBlankA4Pdf(): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeBuildBlankA4Pdf() }

  override fun buildBlankPdf(widthPt: Float, heightPt: Float, pageCount: Int): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeBuildBlankPdfWithSize(widthPt, heightPt, pageCount) }

  override fun validateSfntFontBytes(fontBytes: ByteArray): Result<String> =
    ensureLoaded().mapCatching { nativeValidateSfntFontBytes(fontBytes) }

  override fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
    ensureLoaded().mapCatching { PageLayoutJsonParser.parseLines(nativeInspectPdfPageLayoutJson(pdfBytes, page1Based)) }

  override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val metrics = NextScanNativeBridgeHelpers.packRichTextMetrics(spec)
      val ttf = spec.customTtfBytes ?: ByteArray(0)
      val legacyTtf = NextScanNativeBridgeHelpers.resolveLegacySingleFontBytes(spec.isBold, spec.customTtfBytes, spec.customBoldTtfBytes)
      when {
        spec.richSpans.isNotEmpty() -> {
          val spansJson = TextSpanStyleEngine.encodeSpansCompactJson(spec.richSpans)
          val dualResult = if (NextScanNativeBridgeHelpers.shouldUseDualFontJni(supportsNativeDualFontSpans, spec.customBoldTtfBytes)) {
            try {
              nativeApplyRichTextBoxSpannedDualFontOnPdf(
                pdfBytes, spec.page1Based, metrics, spec.textRgb, spec.coverBackground, spec.coverRgb,
                spec.familyClass, spec.isBold, spec.isItalic, spec.alignment.ordinal,
                ttf, spec.customBoldTtfBytes ?: ByteArray(0), spec.text, spansJson,
              )
            } catch (_: UnsatisfiedLinkError) {
              null
            }
          } else {
            null
          }
          dualResult ?: nativeApplyRichTextBoxSpannedOnPdf(
            pdfBytes, spec.page1Based, metrics, spec.textRgb, spec.coverBackground, spec.coverRgb,
            spec.familyClass, spec.isBold, spec.isItalic, spec.alignment.ordinal, legacyTtf, spec.text, spansJson,
          )
        }
        spec.alignment == ComposerTextAlignment.LEFT -> nativeApplyRichTextBoxOnPdf(
          pdfBytes, spec.page1Based, metrics, spec.textRgb, spec.coverBackground,
          spec.coverRgb, spec.familyClass, spec.isBold, spec.isItalic, legacyTtf, spec.text,
        )
        else -> nativeApplyRichTextBoxAlignedOnPdf(
          pdfBytes, spec.page1Based, metrics, spec.textRgb, spec.coverBackground,
          spec.coverRgb, spec.familyClass, spec.isBold, spec.isItalic, spec.alignment.ordinal, legacyTtf, spec.text,
        )
      }
    }

  override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val rect = floatArrayOf(spec.xNorm, spec.yNorm, spec.widthNorm, spec.heightNorm)
      val rotDeg = NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(spec.rotationDeg)
      if (rotDeg != 0f) {
        nativeStampImageRotatedOnPdf(pdfBytes, imageBytes, spec.page1Based, rect, spec.keepAspectRatio, rotDeg)
      } else {
        nativeStampImageOnPdf(pdfBytes, imageBytes, spec.page1Based, rect, spec.keepAspectRatio)
      }
    }

  override fun stampShapeOnPdf(pdfBytes: ByteArray, page1Based: Int, shape: PageComposerLayer.ShapeBox): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val rect = floatArrayOf(shape.xNorm, shape.yNorm, shape.widthNorm, shape.heightNorm)
      try {
        nativeStampShapeStyledOnPdf(
          pdfBytes, page1Based, shape.kind.nativeCode, rect,
          shape.strokeRgb, shape.strokeWidthPt, shape.filled, shape.fillAlpha, shape.opacity,
        )
      } catch (_: UnsatisfiedLinkError) {
        nativeStampShapeOnPdf(pdfBytes, page1Based, shape.kind.nativeCode, rect, shape.strokeRgb, shape.strokeWidthPt, shape.filled)
      }
    }

  override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val rect = floatArrayOf(stamp.xNorm, stamp.yNorm, stamp.widthNorm, stamp.heightNorm)
      val ttf = stamp.customTtfBytes ?: ByteArray(0)
      val date = stamp.dateLabel.orEmpty()
      val rotDeg = NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(stamp.rotationDeg)
      if (rotDeg != 0f) {
        nativeStampQuickStampRotatedOnPdf(
          pdfBytes, page1Based, rect, stamp.colorRgb, stamp.tilted,
          stamp.label, date, stamp.familyClass, ttf, rotDeg,
        )
      } else {
        try {
          nativeStampQuickStampStyledOnPdf(
            pdfBytes, page1Based, rect, stamp.colorRgb, stamp.tilted,
            stamp.label, date, stamp.familyClass, ttf,
          )
        } catch (_: UnsatisfiedLinkError) {
          nativeStampQuickStampOnPdf(pdfBytes, page1Based, rect, stamp.colorRgb, stamp.tilted, stamp.label, date)
        }
      }
    }

  override fun embedInvisibleOcrLayerOnPdf(pdfBytes: ByteArray, page1Based: Int, words: List<OcrWordBoxSpec>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      val (coords, texts) = NextScanNativeBridgeHelpers.packOcrWords(words)
      nativeEmbedInvisibleOcrLayerOnPdf(pdfBytes, page1Based, coords, texts)
    }

  override fun redactRegionsDestructivelyOnPdf(pdfBytes: ByteArray, page1Based: Int, rects: List<PdfRedactionRect>): Result<ByteArray> =
    ensureLoaded().mapCatching {
      nativeRedactRegionsDestructivelyOnPdf(pdfBytes, page1Based, NextScanNativeBridgeHelpers.packRedactionRects(rects))
    }

  override fun sanitizeActivePdfContent(pdfBytes: ByteArray): Result<ByteArray> =
    ensureLoaded().mapCatching { nativeSanitizeActivePdfContent(pdfBytes) }
}
