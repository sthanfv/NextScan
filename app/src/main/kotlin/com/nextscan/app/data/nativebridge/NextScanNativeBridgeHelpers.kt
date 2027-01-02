package com.nextscan.app.data.nativebridge

import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OcrWordBoxSpec
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import kotlin.math.abs
import org.json.JSONObject

/**
 * Utilidades de serialización/deserialización y empaquetado de arreglos auxiliares del puente JNI nativo.
 */
internal object NextScanNativeBridgeHelpers {

  /** Máscara de capacidades vectoriales F-1 exigida al binario nativo (`fontScale` + rotación imagen/firma/sello). */
  const val REQUIRED_VECTOR_CAPABILITIES_MASK: Int = 0x0F

  /** Bit 4: soporte de doble fuente TrueType (Regular + Bold) en tramos enriquecidos (`F-2`). */
  const val VECTOR_CAP_DUAL_FONT_SPANS: Int = 1 shl 4

  /** Máscara completa combinada (`F-1 + F-2 = 0x1F`). */
  const val FULL_VECTOR_CAPABILITIES_MASK: Int = REQUIRED_VECTOR_CAPABILITIES_MASK or VECTOR_CAP_DUAL_FONT_SPANS

  /** Indica si corresponde despachar al símbolo JNI dual de doble fuente TrueType. */
  fun shouldUseDualFontJni(supportsDualFont: Boolean, customBoldTtfBytes: ByteArray?): Boolean =
    supportsDualFont && customBoldTtfBytes != null && customBoldTtfBytes.isNotEmpty()

  /** Selecciona el único `.ttf` seguro para el método JNI clásico si el binario no expone el bit `0x10`. */
  fun resolveLegacySingleFontBytes(
    isBold: Boolean,
    customTtfBytes: ByteArray?,
    customBoldTtfBytes: ByteArray?,
  ): ByteArray =
    when {
      isBold && customBoldTtfBytes != null && customBoldTtfBytes.isNotEmpty() -> customBoldTtfBytes
      customTtfBytes != null -> customTtfBytes
      else -> ByteArray(0)
    }

  /** Normaliza un ángulo de rotación a un valor finito en `(-360f, 360f)` con paridad exacta respecto a Rust. */
  fun normalizeOverlayRotationDeg(rawDeg: Float): Float =
    if (rawDeg.isFinite()) {
      val mod = rawDeg % 360f
      if (abs(mod) <= 0.1f || abs(abs(mod) - 360f) <= 0.1f) 0f else mod
    } else {
      0f
    }

  /** Indica si la rotación exige aplicar matriz vectorial `cm` (descarta `0°`, `±360°`, `NaN` e infinitos). */
  fun hasEffectiveRotation(rawDeg: Float): Boolean = abs(normalizeOverlayRotationDeg(rawDeg)) > 0.1f

  fun parseOpticalDiagnosisJson(jsonText: String): OpticalDiagnosis {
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

  fun parseLiveQuadCoords(coords: FloatArray?): DocumentQuadModel? {
    if (coords == null || coords.size < 8) return null
    return DocumentQuadModel(
      topLeft = NormalizedCorner(coords[0].coerceIn(0.01f, 0.99f), coords[1].coerceIn(0.01f, 0.99f)),
      topRight = NormalizedCorner(coords[2].coerceIn(0.01f, 0.99f), coords[3].coerceIn(0.01f, 0.99f)),
      bottomRight = NormalizedCorner(coords[4].coerceIn(0.01f, 0.99f), coords[5].coerceIn(0.01f, 0.99f)),
      bottomLeft = NormalizedCorner(coords[6].coerceIn(0.01f, 0.99f), coords[7].coerceIn(0.01f, 0.99f)),
    )
  }

  fun packHighlights(highlights: List<PdfHighlightPlacement>): Triple<IntArray, FloatArray, IntArray> {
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
    return Triple(pages, coords, colors)
  }

  fun packRichTextMetrics(spec: PdfRichTextBoxSpec): FloatArray =
    floatArrayOf(
      spec.xNorm,
      spec.yNorm,
      spec.widthNorm,
      spec.heightNorm,
      spec.fontSizePt,
      spec.lineSpacingMult,
      spec.charSpacingPt,
      spec.wordSpacingPt,
    )

  fun packOcrWords(words: List<OcrWordBoxSpec>): Pair<FloatArray, Array<String>> {
    val coords = FloatArray(words.size * 4)
    val texts =
      Array(words.size) { i ->
        val w = words[i]
        coords[i * 4] = w.xNorm
        coords[i * 4 + 1] = w.yNorm
        coords[i * 4 + 2] = w.widthNorm
        coords[i * 4 + 3] = w.heightNorm
        w.text
      }
    return coords to texts
  }

  fun packRedactionRects(rects: List<PdfRedactionRect>): FloatArray {
    val coords = FloatArray(rects.size * 4)
    rects.forEachIndexed { i, r ->
      coords[i * 4] = r.xNorm
      coords[i * 4 + 1] = r.yNorm
      coords[i * 4 + 2] = r.widthNorm
      coords[i * 4 + 3] = r.heightNorm
    }
    return coords
  }
}
