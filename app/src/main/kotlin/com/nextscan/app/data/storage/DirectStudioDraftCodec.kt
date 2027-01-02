package com.nextscan.app.data.storage

import android.util.Base64
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.domain.model.TextSpanStyle
import com.nextscan.app.domain.model.TextSpanStyleEngine
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Codificador/decodificador endurecido de capas del compositor para `DirectStudioDraftStore`. */
internal object DirectStudioDraftCodec {
  const val MAX_LAYERS_PER_PAGE = 80
  const val MAX_BINARY_LAYER_BYTES = 320_000

  fun encodeLayers(layers: List<PageComposerLayer>): Pair<JSONArray, Int> {
    val arr = JSONArray()
    var skippedBinary = 0
    layers.forEach { l ->
      val o =
        JSONObject()
          .put("id", sanitizeSingleLine(l.id, 64))
          .put("x", safeDouble(l.xNorm, 0f, 0.98f, 0.08f))
          .put("y", safeDouble(l.yNorm, 0f, 0.98f, 0.10f))
          .put("w", safeDouble(l.widthNorm, 0.02f, 1f, 0.50f))
          .put("h", safeDouble(l.heightNorm, 0.01f, 1f, 0.08f))
      when (l) {
        is PageComposerLayer.TextBox -> {
          o.put("type", "text")
            .put("text", sanitizeMultiLine(l.text, 60_000))
            .put("fontId", sanitizeSingleLine(l.fontId, 80))
            .put("familyClass", sanitizeSingleLine(l.familyClass, 40))
            .put("sizePt", safeDouble(l.fontSizePt, 6f, 72f, 12f))
            .put("lineSpacing", safeDouble(l.lineSpacingMult, 0.9f, 3.0f, 1.25f))
            .put("charSpacing", safeDouble(l.charSpacingPt, -1f, 8f, 0f))
            .put("wordSpacing", safeDouble(l.wordSpacingPt, -2f, 12f, 0f))
            .put("textRgb", l.textRgb and 0xFFFFFF)
            .put("coverBg", l.coverBackground)
            .put("coverRgb", l.coverRgb and 0xFFFFFF)
            .put("bold", l.isBold)
            .put("italic", l.isItalic)
            .put("align", l.alignment.name)
            .put("erase", l.isErasePatch)
          l.originBounds?.let { r ->
            o.put("ox", safeDouble(r.xNorm, 0f, 1f, l.xNorm))
              .put("oy", safeDouble(r.yNorm, 0f, 1f, l.yNorm))
              .put("ow", safeDouble(r.widthNorm, 0.01f, 1f, l.widthNorm))
              .put("oh", safeDouble(r.heightNorm, 0.01f, 1f, l.heightNorm))
          }
          if (l.richSpans.isNotEmpty()) {
            o.put("spans", encodeSpans(l.richSpans, l.text.length))
          }
          arr.put(o)
        }
        is PageComposerLayer.HighlightBox -> {
          o.put("type", "highlight")
            .put("colorRgb", l.colorRgb and 0xFFFFFF)
            .put("alpha", safeDouble(l.alpha, 0.05f, 0.95f, 0.35f))
          arr.put(o)
        }
        is PageComposerLayer.ShapeBox -> {
          o.put("type", "shape")
            .put("kind", l.kind.name)
            .put("strokeRgb", l.strokeRgb and 0xFFFFFF)
            .put("strokeWidth", safeDouble(l.strokeWidthPt, 0.5f, 14f, 2.5f))
            .put("filled", l.filled)
            .put("fillAlpha", safeDouble(l.fillAlpha, 0f, 1f, 0.16f))
            .put("opacity", safeDouble(l.opacity, 0.05f, 1f, 1f))
          arr.put(o)
        }
        is PageComposerLayer.StampBox -> {
          o.put("type", "stamp")
            .put("label", sanitizeSingleLine(l.label, 64))
            .put("colorRgb", l.colorRgb and 0xFFFFFF)
            .put("tilted", l.tilted)
            .put("familyClass", sanitizeSingleLine(l.familyClass, 40))
            .put("rot", safeDouble(l.rotationDeg, -180f, 180f, 0f))
          l.dateLabel?.let { o.put("dateLabel", sanitizeSingleLine(it, 64)) }
          l.fontId?.let { o.put("fontId", sanitizeSingleLine(it, 80)) }
          arr.put(o)
        }
        is PageComposerLayer.ImageBox -> {
          if (l.imageBytes.size in 1..MAX_BINARY_LAYER_BYTES) {
            o.put("type", "image")
              .put("img", Base64.encodeToString(l.imageBytes, Base64.NO_WRAP))
              .put("keepRatio", l.keepAspectRatio)
              .put("rot", safeDouble(l.rotationDeg, -180f, 180f, 0f))
            arr.put(o)
          } else {
            skippedBinary += 1
          }
        }
        is PageComposerLayer.SignatureBox -> {
          if (l.signaturePng.size in 1..MAX_BINARY_LAYER_BYTES) {
            o.put("type", "signature")
              .put("png", Base64.encodeToString(l.signaturePng, Base64.NO_WRAP))
              .put("rot", safeDouble(l.rotationDeg, -180f, 180f, 0f))
            l.dateLabel?.let { o.put("dateLabel", sanitizeSingleLine(it, 64)) }
            arr.put(o)
          } else {
            skippedBinary += 1
          }
        }
      }
    }
    return arr to skippedBinary
  }

  fun decodeLayers(arr: JSONArray?): List<PageComposerLayer> {
    if (arr == null) return emptyList()
    val count = arr.length().coerceAtMost(MAX_LAYERS_PER_PAGE)
    return buildList {
      for (i in 0 until count) {
        val o = arr.optJSONObject(i) ?: continue
        val id = sanitizeSingleLine(o.optString("id"), 64).ifBlank { UUID.randomUUID().toString() }
        val x = finiteRange(o.optDouble("x", 0.08).toFloat(), 0f, 0.98f, 0.08f)
        val y = finiteRange(o.optDouble("y", 0.10).toFloat(), 0f, 0.98f, 0.10f)
        val w = finiteRange(o.optDouble("w", 0.50).toFloat(), 0.02f, 1f, 0.50f)
        val h = finiteRange(o.optDouble("h", 0.08).toFloat(), 0.01f, 1f, 0.08f)
        decodeSingleLayer(o, id, x, y, w, h)?.let(::add)
      }
    }
  }

  private fun decodeSingleLayer(o: JSONObject, id: String, x: Float, y: Float, w: Float, h: Float): PageComposerLayer? =
    when (o.optString("type")) {
      "text" -> {
        val origin =
          if (o.has("ox") && o.has("oy") && o.has("ow") && o.has("oh")) {
            PdfOriginRect(
              xNorm = finiteRange(o.optDouble("ox").toFloat(), 0f, 1f, x),
              yNorm = finiteRange(o.optDouble("oy").toFloat(), 0f, 1f, y),
              widthNorm = finiteRange(o.optDouble("ow").toFloat(), 0.01f, 1f, w),
              heightNorm = finiteRange(o.optDouble("oh").toFloat(), 0.01f, 1f, h),
            )
          } else {
            null
          }
        val align = ComposerTextAlignment.entries.firstOrNull { it.name == o.optString("align") } ?: ComposerTextAlignment.LEFT
        val decodedText = sanitizeMultiLine(o.optString("text"), 60_000)
        val decodedBold = o.optBoolean("bold", false)
        val decodedItalic = o.optBoolean("italic", false)
        val decodedRgb = o.optInt("textRgb", 0x111114) and 0xFFFFFF
        val decodedSpans =
          decodeSpans(
            arr = o.optJSONArray("spans"),
            textLength = decodedText.length,
            baseBold = decodedBold,
            baseItalic = decodedItalic,
            baseRgb = decodedRgb,
          )
        PageComposerLayer.TextBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          text = decodedText,
          fontId = sanitizeSingleLine(o.optString("fontId", "arimo"), 80).ifBlank { "arimo" },
          familyClass = sanitizeSingleLine(o.optString("familyClass", "sans"), 40).ifBlank { "sans" },
          fontSizePt = finiteRange(o.optDouble("sizePt", 12.0).toFloat(), 6f, 72f, 12f),
          lineSpacingMult = finiteRange(o.optDouble("lineSpacing", 1.25).toFloat(), 0.9f, 3.0f, 1.25f),
          charSpacingPt = finiteRange(o.optDouble("charSpacing", 0.0).toFloat(), -1f, 8f, 0f),
          wordSpacingPt = finiteRange(o.optDouble("wordSpacing", 0.0).toFloat(), -2f, 12f, 0f),
          textRgb = decodedRgb,
          coverBackground = o.optBoolean("coverBg", false),
          coverRgb = o.optInt("coverRgb", 0xFFFFFF) and 0xFFFFFF,
          isBold = decodedBold,
          isItalic = decodedItalic,
          alignment = align,
          isErasePatch = o.optBoolean("erase", false),
          originBounds = origin,
          richSpans = decodedSpans,
        )
      }
      "highlight" ->
        PageComposerLayer.HighlightBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          colorRgb = o.optInt("colorRgb", 0xFFE600) and 0xFFFFFF,
          alpha = finiteRange(o.optDouble("alpha", 0.35).toFloat(), 0.05f, 0.95f, 0.35f),
        )
      "shape" -> {
        val kind = ComposerShapeKind.entries.firstOrNull { it.name == o.optString("kind") } ?: ComposerShapeKind.RECTANGLE
        PageComposerLayer.ShapeBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          kind = kind,
          strokeRgb = o.optInt("strokeRgb", 0x0A84FF) and 0xFFFFFF,
          strokeWidthPt = finiteRange(o.optDouble("strokeWidth", 2.5).toFloat(), 0.5f, 14f, 2.5f),
          filled = o.optBoolean("filled", false),
          fillAlpha = finiteRange(o.optDouble("fillAlpha", 0.16).toFloat(), 0f, 1f, 0.16f),
          opacity = finiteRange(o.optDouble("opacity", 1.0).toFloat(), 0.05f, 1f, 1f),
        )
      }
      "stamp" ->
        PageComposerLayer.StampBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          label = sanitizeSingleLine(o.optString("label"), 64),
          colorRgb = o.optInt("colorRgb", 0x16A34A) and 0xFFFFFF,
          dateLabel = if (o.has("dateLabel")) sanitizeSingleLine(o.optString("dateLabel"), 64) else null,
          tilted = o.optBoolean("tilted", true),
          fontId = if (o.has("fontId")) sanitizeSingleLine(o.optString("fontId"), 80).ifBlank { null } else null,
          familyClass = sanitizeSingleLine(o.optString("familyClass", "sans"), 40).ifBlank { "sans" },
          rotationDeg = finiteRange(o.optDouble("rot", 0.0).toFloat(), -180f, 180f, 0f),
        )
      "image" -> decodeBinaryLayer(o.optString("img"))?.let { bytes ->
        PageComposerLayer.ImageBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          imageBytes = bytes,
          keepAspectRatio = o.optBoolean("keepRatio", true),
          rotationDeg = finiteRange(o.optDouble("rot", 0.0).toFloat(), -180f, 180f, 0f),
        )
      }
      "signature" -> decodeBinaryLayer(o.optString("png"))?.let { bytes ->
        PageComposerLayer.SignatureBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          signaturePng = bytes,
          dateLabel = if (o.has("dateLabel")) sanitizeSingleLine(o.optString("dateLabel"), 64) else null,
          rotationDeg = finiteRange(o.optDouble("rot", 0.0).toFloat(), -180f, 180f, 0f),
        )
      }
      else -> null
    }

  private fun encodeSpans(spans: List<TextSpanStyle>, textLength: Int): JSONArray {
    val out = JSONArray()
    spans.take(TextSpanStyleEngine.MAX_SPANS_PER_BOX).forEach { s ->
      val start = s.start.coerceIn(0, textLength)
      val end = s.end.coerceIn(0, textLength)
      if (end > start) {
        val item = JSONObject().put("s", start).put("e", end)
        s.isBold?.let { item.put("b", it) }
        s.isItalic?.let { item.put("i", it) }
        s.textRgb?.let { item.put("c", it and 0xFFFFFF) }
        TextSpanStyleEngine.sanitizeFontScale(s.fontScale)?.let { item.put("sc", it.toDouble()) }
        out.put(item)
      }
    }
    return out
  }

  private fun decodeSpans(
    arr: JSONArray?,
    textLength: Int,
    baseBold: Boolean,
    baseItalic: Boolean,
    baseRgb: Int,
  ): List<TextSpanStyle> {
    if (arr == null || textLength <= 0) return emptyList()
    val count = arr.length().coerceAtMost(TextSpanStyleEngine.MAX_SPANS_PER_BOX)
    val raw =
      buildList {
        for (idx in 0 until count) {
          val item = arr.optJSONObject(idx) ?: continue
          val s = item.optInt("s", -1).coerceIn(0, textLength)
          val e = item.optInt("e", -1).coerceIn(0, textLength)
          if (e > s) {
            val rawScale = if (item.has("sc")) item.optDouble("sc", Double.NaN).toFloat() else null
            add(
              TextSpanStyle(
                start = s,
                end = e,
                isBold = if (item.has("b")) item.optBoolean("b") else null,
                isItalic = if (item.has("i")) item.optBoolean("i") else null,
                textRgb = if (item.has("c")) item.optInt("c") and 0xFFFFFF else null,
                fontScale = TextSpanStyleEngine.sanitizeFontScale(rawScale),
              )
            )
          }
        }
      }
    return TextSpanStyleEngine.normalizeSpans(textLength, raw, baseBold, baseItalic, baseRgb)
  }

  private fun decodeBinaryLayer(encoded: String): ByteArray? {
    if (encoded.isEmpty() || encoded.length > MAX_BINARY_LAYER_BYTES * 2) return null
    val bytes = runCatching { Base64.decode(encoded, Base64.NO_WRAP) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
    return bytes.takeIf { DocumentSecurityValidator.validateImageBytes(it, maxBytes = MAX_BINARY_LAYER_BYTES).isSuccess }
  }

  private fun isDangerousBidiOrControl(ch: Char): Boolean {
    val code = ch.code
    return ch.isISOControl() || code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F
  }

  fun sanitizeSingleLine(raw: String, maxLen: Int): String =
    raw.filter { !isDangerousBidiOrControl(it) }.trim().take(maxLen)

  fun sanitizeMultiLine(raw: String, maxLen: Int): String =
    raw.replace("\r\n", "\n").filter { it == '\n' || !isDangerousBidiOrControl(it) }.take(maxLen)

  private fun safeDouble(v: Float, min: Float, max: Float, fallback: Float): Double =
    finiteRange(v, min, max, fallback).toDouble()

  private fun finiteRange(v: Float, min: Float, max: Float, fallback: Float): Float =
    if (v.isFinite()) v.coerceIn(min, max) else fallback
}
