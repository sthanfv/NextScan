package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable

/**
 * Línea o bloque de texto detectado directamente sobre una página PDF (vía motor matricial Rust
 * en PDFs digitales o vía OCR posicional en hojas escaneadas).
 */
@Immutable
data class DetectedPdfTextLine(
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val fontSizePt: Float,
  val lineSpacingPt: Float,
  val charSpacingPt: Float,
  val wordSpacingPt: Float,
  val colorRgb: Int,
  val fontFamily: String,
  val familyClass: String,
  val isBold: Boolean,
  val isItalic: Boolean,
  val text: String,
) {
  /** Multiplicador de interlineado efectivo respecto al tamaño de fuente (`1.0× .. 2.2×`). */
  val lineSpacingMultiplier: Float
    get() = (lineSpacingPt / fontSizePt.coerceAtLeast(6f)).coerceIn(1.0f, 2.2f)
}

/**
 * Especificación completa para aplicar una caja elástica de corrector y/o texto tipográfico
 * multilínea directamente sobre una página PDF.
 */
@Immutable
data class PdfRichTextBoxSpec(
  val page1Based: Int,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val fontSizePt: Float,
  val lineSpacingMult: Float = 1.22f,
  val charSpacingPt: Float = 0f,
  val wordSpacingPt: Float = 0f,
  val textRgb: Int = 0x111114,
  val coverBackground: Boolean = true,
  val coverRgb: Int = 0xFFFFFF,
  val familyClass: String = "sans",
  val isBold: Boolean = false,
  val isItalic: Boolean = false,
  val alignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
  val customTtfBytes: ByteArray? = null,
  val customBoldTtfBytes: ByteArray? = null,
  val text: String = "",
  val richSpans: List<TextSpanStyle> = emptyList(),
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is PdfRichTextBoxSpec) return false
    return page1Based == other.page1Based &&
      xNorm == other.xNorm &&
      yNorm == other.yNorm &&
      widthNorm == other.widthNorm &&
      heightNorm == other.heightNorm &&
      fontSizePt == other.fontSizePt &&
      lineSpacingMult == other.lineSpacingMult &&
      charSpacingPt == other.charSpacingPt &&
      wordSpacingPt == other.wordSpacingPt &&
      textRgb == other.textRgb &&
      coverBackground == other.coverBackground &&
      coverRgb == other.coverRgb &&
      familyClass == other.familyClass &&
      isBold == other.isBold &&
      isItalic == other.isItalic &&
      alignment == other.alignment &&
      text == other.text &&
      richSpans == other.richSpans &&
      customTtfBytes.contentEqualsNullable(other.customTtfBytes) &&
      customBoldTtfBytes.contentEqualsNullable(other.customBoldTtfBytes)
  }

  override fun hashCode(): Int {
    var result = page1Based
    result = 31 * result + xNorm.hashCode()
    result = 31 * result + yNorm.hashCode()
    result = 31 * result + widthNorm.hashCode()
    result = 31 * result + heightNorm.hashCode()
    result = 31 * result + fontSizePt.hashCode()
    result = 31 * result + alignment.hashCode()
    result = 31 * result + text.hashCode()
    result = 31 * result + richSpans.hashCode()
    result = 31 * result + (customTtfBytes?.contentHashCode() ?: 0)
    result = 31 * result + (customBoldTtfBytes?.contentHashCode() ?: 0)
    return result
  }
}

internal fun ByteArray?.contentEqualsNullable(other: ByteArray?): Boolean =
  (this == null && other == null) || (this != null && other != null && this.contentEquals(other))

/** Especificación para estampar y redimensionar libremente una imagen sobre una página PDF. */
@Immutable
data class PdfImageOverlaySpec(
  val page1Based: Int,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val keepAspectRatio: Boolean = true,
  val rotationDeg: Float = 0f,
)

/** Descriptor de una familia tipográfica disponible en el editor (de fábrica o instalada). */
@Immutable
data class EditorFontDescriptor(
  val id: String,
  val displayName: String,
  val metricEquivalentEs: String,
  val familyClass: String,
  val isBundled: Boolean,
  val regularAssetPath: String? = null,
  val boldAssetPath: String? = null,
  val regularFilePath: String? = null,
  val boldFilePath: String? = null,
)
