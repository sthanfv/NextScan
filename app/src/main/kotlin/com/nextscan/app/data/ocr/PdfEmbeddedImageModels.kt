package com.nextscan.app.data.ocr

import androidx.compose.runtime.Immutable

/** Clasificación semántica de un objeto gráfico incrustado dentro de una página PDF. */
enum class PdfEmbeddedObjectKind(val labelEs: String, val labelEn: String) {
  SEAL_OR_LOGO("Sello / Logo", "Seal / Logo"),
  IMAGE("Imagen", "Image"),
  GRAPHIC_BAND("Gráfico", "Graphic"),
}

/** Elemento gráfico (imagen, sello, escudo o firma raster) detectado dentro de un PDF. */
@Immutable
data class DetectedPdfImageObject(
  val id: String,
  val resourceName: String,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val pixelWidth: Int,
  val pixelHeight: Int,
  val formatLabel: String,
  val kind: PdfEmbeddedObjectKind,
  val hasAlphaMask: Boolean,
  val safeToRescale: Boolean,
  val maxSafeZoom: Float,
  val extractedBytes: ByteArray? = null,
) {
  val rescaleHintEs: String
    get() =
      if (safeToRescale) "Alta calidad (${pixelWidth}×${pixelHeight} px) · Reescalable"
      else "Resolución moderada (${pixelWidth}×${pixelHeight} px) · Evitar > ${maxSafeZoom}×"

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is DetectedPdfImageObject) return false
    return id == other.id &&
      resourceName == other.resourceName &&
      xNorm == other.xNorm &&
      yNorm == other.yNorm &&
      widthNorm == other.widthNorm &&
      heightNorm == other.heightNorm &&
      pixelWidth == other.pixelWidth &&
      pixelHeight == other.pixelHeight &&
      formatLabel == other.formatLabel &&
      kind == other.kind &&
      hasAlphaMask == other.hasAlphaMask &&
      safeToRescale == other.safeToRescale &&
      maxSafeZoom == other.maxSafeZoom &&
      ((extractedBytes == null && other.extractedBytes == null) ||
        (extractedBytes != null && other.extractedBytes != null && extractedBytes.contentEquals(other.extractedBytes)))
  }

  override fun hashCode(): Int {
    var r = id.hashCode()
    r = 31 * r + resourceName.hashCode()
    r = 31 * r + xNorm.hashCode()
    r = 31 * r + yNorm.hashCode()
    r = 31 * r + widthNorm.hashCode()
    r = 31 * r + heightNorm.hashCode()
    r = 31 * r + pixelWidth
    r = 31 * r + pixelHeight
    r = 31 * r + formatLabel.hashCode()
    r = 31 * r + kind.hashCode()
    r = 31 * r + hasAlphaMask.hashCode()
    r = 31 * r + safeToRescale.hashCode()
    r = 31 * r + maxSafeZoom.hashCode()
    r = 31 * r + (extractedBytes?.contentHashCode() ?: 0)
    return r
  }
}

/** Identifica el formato real del stream `/Filter` de una imagen PDF e indica si es JPEG directo. */
internal fun classifyPdfImageFilterFormat(filter: String): Pair<String, Boolean> =
  when {
    filter.contains("DCT", ignoreCase = true) -> "JPEG" to true
    filter.contains("JPX", ignoreCase = true) -> "JPEG2000" to false
    filter.contains("Flate", ignoreCase = true) -> "PNG / Flate" to false
    filter.contains("CCITT", ignoreCase = true) -> "TIFF / Fax" to false
    filter.contains("JBIG", ignoreCase = true) -> "JBIG2" to false
    filter.isBlank() -> "Mapa bits" to false
    else -> filter.take(12) to false
  }
