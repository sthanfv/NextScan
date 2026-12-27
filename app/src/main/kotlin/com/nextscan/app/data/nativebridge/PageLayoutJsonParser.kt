package com.nextscan.app.data.nativebridge

import com.nextscan.app.domain.model.DetectedPdfTextLine
import org.json.JSONArray

/** Decodificador del JSON tipográfico devuelto por `nativeInspectPdfPageLayoutJson` en Rust. */
internal object PageLayoutJsonParser {

  fun parseLines(jsonText: String): List<DetectedPdfTextLine> {
    if (jsonText.isBlank()) return emptyList()
    val arr = JSONArray(jsonText)
    return buildList(arr.length()) {
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val text = o.optString("text", "").trim()
        if (text.isEmpty()) continue
        add(
          DetectedPdfTextLine(
            xNorm = o.optDouble("x", 0.08).toFloat().coerceIn(0f, 0.98f),
            yNorm = o.optDouble("y", 0.10).toFloat().coerceIn(0f, 0.98f),
            widthNorm = o.optDouble("w", 0.40).toFloat().coerceIn(0.02f, 0.99f),
            heightNorm = o.optDouble("h", 0.022).toFloat().coerceIn(0.009f, 0.85f),
            fontSizePt = o.optDouble("fs", 11.5).toFloat().coerceIn(6f, 72f),
            lineSpacingPt = o.optDouble("ls", 14.0).toFloat().coerceIn(6f, 140f),
            charSpacingPt = o.optDouble("cs", 0.0).toFloat().coerceIn(-1.5f, 8f),
            wordSpacingPt = o.optDouble("ws", 0.0).toFloat().coerceIn(-1.5f, 16f),
            colorRgb = o.optInt("rgb", 0x111114) and 0xFFFFFF,
            fontFamily = o.optString("font", "Arial").ifBlank { "Arial" },
            familyClass = o.optString("cls", "sans").ifBlank { "sans" },
            isBold = o.optBoolean("bold", false),
            isItalic = o.optBoolean("italic", false),
            text = text,
          ),
        )
      }
    }
  }
}
