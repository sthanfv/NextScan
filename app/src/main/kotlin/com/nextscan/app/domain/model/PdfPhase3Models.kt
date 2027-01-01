package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable

/** Tipo de anotación estándar PDF de la Fase 3 (subrayado, tachado, nota adhesiva y dibujo libre). */
enum class PdfReviewMarkupType(val labelEs: String, val labelEn: String) {
  UNDERLINE("Subrayado", "Underline"),
  STRIKEOUT("Tachado", "Strikeout"),
  STICKY_NOTE("Nota adhesiva", "Sticky note"),
  FREEHAND_INK("Dibujo libre", "Freehand ink"),
}

/** Punto normalizado (`0..1` respecto al ancho y alto de la página) para trazos `/Ink`. */
@Immutable
data class PdfInkPoint(
  val xNorm: Float,
  val yNorm: Float,
)

/** Especificación validada para inyectar una anotación estándar ISO 32000-1 en una página PDF. */
@Immutable
data class PdfReviewAnnotationSpec(
  val type: PdfReviewMarkupType,
  val page1Based: Int,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float = 0.35f,
  val heightNorm: Float = 0.04f,
  val colorRgb: Triple<Float, Float, Float> = Triple(0.12f, 0.45f, 0.92f),
  val noteText: String = "",
  val inkStrokes: List<List<PdfInkPoint>> = emptyList(),
  val strokeWidthPt: Float = 2.4f,
)

/** Imagen extraída de un objeto `/Subtype /Image` incrustado dentro de un PDF. */
data class PdfExtractedImageItem(
  val index: Int,
  val objNum: Int,
  val page1Based: Int,
  val pixelWidth: Int,
  val pixelHeight: Int,
  val extension: String,
  val bytes: ByteArray,
) {
  override fun equals(other: Any?): Boolean =
    this === other || (
      other is PdfExtractedImageItem &&
        index == other.index &&
        objNum == other.objNum &&
        page1Based == other.page1Based &&
        pixelWidth == other.pixelWidth &&
        pixelHeight == other.pixelHeight &&
        extension == other.extension &&
        bytes.contentEquals(other.bytes)
      )

  override fun hashCode(): Int =
    31 * (31 * (31 * index + objNum) + page1Based) + extension.hashCode()
}

/** Tipo de campo interactivo `AcroForm` soportado (texto, casilla y lista/desplegable). */
enum class PdfAcroFieldType(val labelEs: String, val labelEn: String) {
  TEXT("Texto", "Text"),
  CHECKBOX("Casilla", "Checkbox"),
  CHOICE("Lista", "Choice"),
}

/** Campo interactivo `AcroForm` detectado dentro de un documento PDF. */
@Immutable
data class PdfAcroFormField(
  val objNum: Int,
  val fieldName: String,
  val label: String,
  val type: PdfAcroFieldType,
  val textValue: String = "",
  val isChecked: Boolean = false,
  val options: List<String> = emptyList(),
  val isReadOnly: Boolean = false,
)

/** Valores actualizados enviados por el usuario al rellenar un formulario `AcroForm`. */
@Immutable
data class PdfAcroFieldUpdate(
  val objNum: Int,
  val type: PdfAcroFieldType,
  val textValue: String = "",
  val isChecked: Boolean = false,
)

/** Datos frecuentes del usuario para autorrelleno local opcional protegido por biometría. */
@Immutable
data class FrequentUserProfile(
  val fullName: String = "",
  val idDocument: String = "",
  val email: String = "",
  val phone: String = "",
  val address: String = "",
  val company: String = "",
  val requireBiometricForAutofill: Boolean = true,
) {
  val hasAnyData: Boolean
    get() = listOf(fullName, idDocument, email, phone, address, company).any { it.isNotBlank() }
}

/** Sello o firma limpia reutilizable guardado localmente en «Mis sellos». */
@Immutable
data class SavedStampAsset(
  val id: String,
  val label: String,
  val filePath: String,
  val updatedAtMs: Long,
)
