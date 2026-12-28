package com.nextscan.app.data.nativebridge

import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OpticalDiagnosis
import org.json.JSONObject

/**
 * Utilidades de serialización/deserialización auxiliares del puente JNI nativo.
 */
internal object NextScanNativeBridgeHelpers {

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
}
