package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable
import java.util.UUID

/** Formatos estándar de hoja para crear documentos PDF desde cero (en puntos PDF `1/72"`). */
enum class PdfPageFormat(
  val label: String,
  val detailEs: String,
  val widthPt: Float,
  val heightPt: Float,
) {
  A4("A4", "210 × 297 mm", 595f, 842f),
  CARTA("Carta", "216 × 279 mm", 612f, 792f),
  OFICIO("Oficio", "216 × 356 mm", 612f, 1008f),
}

/** Posición elegida al insertar una hoja en blanco heredando el tamaño de la página de referencia. */
enum class BlankPageInsertPosition {
  BEFORE_CURRENT,
  AFTER_CURRENT,
  AT_END,
}

/** Especificación inicial para crear un documento PDF nuevo en blanco desde cero. */
@Immutable
data class BlankPdfCreationSpec(
  val title: String = "Nuevo documento",
  val format: PdfPageFormat = PdfPageFormat.A4,
  val landscape: Boolean = false,
  val initialPages: Int = 1,
  val folder: String = "",
) {
  val pageWidthPt: Float
    get() = if (landscape) format.heightPt else format.widthPt

  val pageHeightPt: Float
    get() = if (landscape) format.widthPt else format.heightPt
}

/** Alineación horizontal de los bloques de texto en el Compositor Visual y Redactor de Documentos. */
enum class ComposerTextAlignment(val labelEs: String, val labelEn: String) {
  LEFT("Izquierda", "Left"),
  CENTER("Centro", "Center"),
  RIGHT("Derecha", "Right"),
  JUSTIFY("Justificado", "Justify"),
}

/**
 * Región normalizada (`0..1`) que ocupa un texto original dentro del PDF antes de moverlo o
 * eliminarlo, permitiendo cubrir automáticamente su ubicación vieja sin duplicarlo.
 */
@Immutable
data class PdfOriginRect(
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
)

/** Estado y acciones contextuales de la cápsula flotante del Compositor Visual. */
@Immutable
data class ComposerFloatingActions(
  val isLocked: Boolean = false,
  val canBringForward: Boolean = false,
  val canSendBackward: Boolean = false,
  val onEditText: () -> Unit = {},
  val onOpenStyle: () -> Unit = {},
  val onSelectMode: (com.nextscan.app.data.ocr.PageSelectionMode) -> Unit = {},
  val onSelectAllPageText: () -> Unit = {},
  val onDuplicate: () -> Unit = {},
  val onDelete: () -> Unit = {},
  val onToggleLock: () -> Unit = {},
  val onBringForward: () -> Unit = {},
  val onSendBackward: () -> Unit = {},
  val onStartMultiSelect: () -> Unit = {},
  val onOpenPosition: (() -> Unit)? = null,
)

/**
 * Capa manipulable dentro del **Compositor Visual Multi-Capa de Página** (`v1.13.0`):
 * permite combinar libremente varios textos, correctores, imágenes, firmas y resaltados sobre
 * la misma hoja antes de aplicarlos al PDF.
 */
@Immutable
sealed interface PageComposerLayer {
  val id: String
  val xNorm: Float
  val yNorm: Float
  val widthNorm: Float
  val heightNorm: Float

  /** Devuelve una copia inmutable de la capa con nuevas coordenadas y tamaño normalizados. */
  fun withBounds(xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float): PageComposerLayer

  /** Bloque de texto tipográfico multilínea y/o parche corrector del tono del papel. */
  @Immutable
  data class TextBox(
    override val id: String = UUID.randomUUID().toString(),
    override val xNorm: Float = 0.10f,
    override val yNorm: Float = 0.12f,
    override val widthNorm: Float = 0.80f,
    override val heightNorm: Float = 0.08f,
    val text: String = "",
    val fontId: String = "arimo",
    val familyClass: String = "sans",
    val fontSizePt: Float = 12f,
    val lineSpacingMult: Float = 1.25f,
    val charSpacingPt: Float = 0f,
    val wordSpacingPt: Float = 0f,
    val textRgb: Int = 0x111114,
    val coverBackground: Boolean = false,
    val coverRgb: Int = 0xFFFFFF,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val alignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
    val customTtfBytes: ByteArray? = null,
    val originBounds: PdfOriginRect? = null,
    val isErasePatch: Boolean = false,
    val richSpans: List<TextSpanStyle> = emptyList(),
  ) : PageComposerLayer {
    override fun withBounds(xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float): TextBox =
      copy(xNorm = xNorm, yNorm = yNorm, widthNorm = widthNorm, heightNorm = heightNorm)

    fun toRichTextBoxSpec(page1Based: Int): PdfRichTextBoxSpec =
      PdfRichTextBoxSpec(
        page1Based = page1Based,
        xNorm = xNorm,
        yNorm = yNorm,
        widthNorm = widthNorm,
        heightNorm = heightNorm,
        fontSizePt = fontSizePt,
        lineSpacingMult = lineSpacingMult,
        charSpacingPt = charSpacingPt,
        wordSpacingPt = wordSpacingPt,
        textRgb = textRgb,
        coverBackground = coverBackground,
        coverRgb = coverRgb,
        familyClass = familyClass,
        isBold = isBold,
        isItalic = isItalic,
        alignment = alignment,
        customTtfBytes = customTtfBytes,
        text = text,
        richSpans = richSpans,
      )

    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is TextBox) return false
      return id == other.id &&
        xNorm == other.xNorm &&
        yNorm == other.yNorm &&
        widthNorm == other.widthNorm &&
        heightNorm == other.heightNorm &&
        text == other.text &&
        fontId == other.fontId &&
        familyClass == other.familyClass &&
        fontSizePt == other.fontSizePt &&
        lineSpacingMult == other.lineSpacingMult &&
        charSpacingPt == other.charSpacingPt &&
        wordSpacingPt == other.wordSpacingPt &&
        textRgb == other.textRgb &&
        coverBackground == other.coverBackground &&
        coverRgb == other.coverRgb &&
        isBold == other.isBold &&
        isItalic == other.isItalic &&
        alignment == other.alignment &&
        originBounds == other.originBounds &&
        isErasePatch == other.isErasePatch &&
        richSpans == other.richSpans &&
        ((customTtfBytes == null && other.customTtfBytes == null) ||
          (customTtfBytes != null && other.customTtfBytes != null && customTtfBytes.contentEquals(other.customTtfBytes)))
    }

    override fun hashCode(): Int {
      var res = id.hashCode()
      res = 31 * res + xNorm.hashCode()
      res = 31 * res + yNorm.hashCode()
      res = 31 * res + text.hashCode()
      res = 31 * res + fontSizePt.hashCode()
      res = 31 * res + charSpacingPt.hashCode()
      res = 31 * res + wordSpacingPt.hashCode()
      res = 31 * res + richSpans.hashCode()
      res = 31 * res + (customTtfBytes?.contentHashCode() ?: 0)
      return res
    }
  }

  /** Capa de imagen o fotografía libremente posicionable y redimensionable sobre la hoja. */
  @Immutable
  data class ImageBox(
    override val id: String = UUID.randomUUID().toString(),
    override val xNorm: Float = 0.18f,
    override val yNorm: Float = 0.28f,
    override val widthNorm: Float = 0.56f,
    override val heightNorm: Float = 0.30f,
    val imageBytes: ByteArray,
    val keepAspectRatio: Boolean = true,
    val rotationDeg: Float = 0f,
  ) : PageComposerLayer {
    override fun withBounds(xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float): ImageBox =
      copy(xNorm = xNorm, yNorm = yNorm, widthNorm = widthNorm, heightNorm = heightNorm)

    fun toOverlaySpec(page1Based: Int): PdfImageOverlaySpec =
      PdfImageOverlaySpec(page1Based, xNorm, yNorm, widthNorm, heightNorm, keepAspectRatio, rotationDeg)

    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is ImageBox) return false
      return id == other.id &&
        xNorm == other.xNorm &&
        yNorm == other.yNorm &&
        widthNorm == other.widthNorm &&
        heightNorm == other.heightNorm &&
        keepAspectRatio == other.keepAspectRatio &&
        rotationDeg == other.rotationDeg &&
        imageBytes.contentEquals(other.imageBytes)
    }

    override fun hashCode(): Int {
      var res = id.hashCode()
      res = 31 * res + xNorm.hashCode()
      res = 31 * res + yNorm.hashCode()
      res = 31 * res + rotationDeg.hashCode()
      res = 31 * res + imageBytes.contentHashCode()
      return res
    }
  }

  /** Capa de firma manuscrita PNG transparente con sello opcional de fecha. */
  @Immutable
  data class SignatureBox(
    override val id: String = UUID.randomUUID().toString(),
    override val xNorm: Float = 0.56f,
    override val yNorm: Float = 0.76f,
    override val widthNorm: Float = 0.32f,
    override val heightNorm: Float = 0.11f,
    val signaturePng: ByteArray,
    val dateLabel: String? = null,
    val rotationDeg: Float = 0f,
  ) : PageComposerLayer {
    override fun withBounds(xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float): SignatureBox =
      copy(xNorm = xNorm, yNorm = yNorm, widthNorm = widthNorm, heightNorm = heightNorm)

    fun toPlacement(page1Based: Int): PdfSignaturePlacement =
      PdfSignaturePlacement(page1Based, xNorm, yNorm, widthNorm, heightNorm, dateLabel, rotationDeg)

    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is SignatureBox) return false
      return id == other.id &&
        xNorm == other.xNorm &&
        yNorm == other.yNorm &&
        widthNorm == other.widthNorm &&
        heightNorm == other.heightNorm &&
        dateLabel == other.dateLabel &&
        rotationDeg == other.rotationDeg &&
        signaturePng.contentEquals(other.signaturePng)
    }

    override fun hashCode(): Int {
      var res = id.hashCode()
      res = 31 * res + xNorm.hashCode()
      res = 31 * res + rotationDeg.hashCode()
      res = 31 * res + signaturePng.contentHashCode()
      return res
    }
  }

  /** Capa de resaltado translúcido sobre una zona de la página. */
  @Immutable
  data class HighlightBox(
    override val id: String = UUID.randomUUID().toString(),
    override val xNorm: Float = 0.12f,
    override val yNorm: Float = 0.24f,
    override val widthNorm: Float = 0.54f,
    override val heightNorm: Float = 0.024f,
    val colorRgb: Int = 0xFFE600,
    val alpha: Float = 0.35f,
  ) : PageComposerLayer {
    override fun withBounds(xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float): HighlightBox =
      copy(xNorm = xNorm, yNorm = yNorm, widthNorm = widthNorm, heightNorm = heightNorm)

    fun toPlacement(page1Based: Int): PdfHighlightPlacement =
      PdfHighlightPlacement(page1Based, xNorm, yNorm, widthNorm, heightNorm, colorRgb)
  }

  /** Capa vectorial de forma geométrica, flecha o casilla de verificación sobre la hoja. */
  @Immutable
  data class ShapeBox(
    override val id: String = UUID.randomUUID().toString(),
    override val xNorm: Float = 0.20f,
    override val yNorm: Float = 0.26f,
    override val widthNorm: Float = 0.32f,
    override val heightNorm: Float = 0.12f,
    val kind: ComposerShapeKind = ComposerShapeKind.RECTANGLE,
    val strokeRgb: Int = 0x0A84FF,
    val strokeWidthPt: Float = 2.5f,
    val filled: Boolean = false,
    val fillAlpha: Float = 0.16f,
    val opacity: Float = 1.0f,
  ) : PageComposerLayer {
    override fun withBounds(xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float): ShapeBox =
      copy(xNorm = xNorm, yNorm = yNorm, widthNorm = widthNorm, heightNorm = heightNorm)
  }

  /** Capa vectorial de sello rápido profesional con marco doble, inclinación opcional y fecha. */
  @Immutable
  data class StampBox(
    override val id: String = UUID.randomUUID().toString(),
    override val xNorm: Float = 0.50f,
    override val yNorm: Float = 0.14f,
    override val widthNorm: Float = 0.36f,
    override val heightNorm: Float = 0.085f,
    val label: String = QuickStampPreset.APROBADO.labelEs,
    val colorRgb: Int = QuickStampPreset.APROBADO.defaultRgb,
    val dateLabel: String? = null,
    val tilted: Boolean = true,
    val fontId: String? = null,
    val familyClass: String = "sans",
    val customTtfBytes: ByteArray? = null,
    val rotationDeg: Float = 0f,
  ) : PageComposerLayer {
    override fun withBounds(xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float): StampBox =
      copy(xNorm = xNorm, yNorm = yNorm, widthNorm = widthNorm, heightNorm = heightNorm)

    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is StampBox) return false
      return id == other.id &&
        xNorm == other.xNorm &&
        yNorm == other.yNorm &&
        widthNorm == other.widthNorm &&
        heightNorm == other.heightNorm &&
        label == other.label &&
        colorRgb == other.colorRgb &&
        dateLabel == other.dateLabel &&
        tilted == other.tilted &&
        rotationDeg == other.rotationDeg &&
        fontId == other.fontId &&
        familyClass == other.familyClass &&
        ((customTtfBytes == null && other.customTtfBytes == null) ||
          (customTtfBytes != null && other.customTtfBytes != null && customTtfBytes.contentEquals(other.customTtfBytes)))
    }

    override fun hashCode(): Int {
      var res = id.hashCode()
      res = 31 * res + label.hashCode()
      res = 31 * res + colorRgb
      res = 31 * res + rotationDeg.hashCode()
      res = 31 * res + (fontId?.hashCode() ?: 0)
      res = 31 * res + familyClass.hashCode()
      res = 31 * res + (customTtfBytes?.contentHashCode() ?: 0)
      return res
    }
  }
}

/** Formas geométricas, flechas y marcadores vectoriales disponibles en el Compositor Visual. */
enum class ComposerShapeKind(
  val nativeCode: Int,
  val labelEs: String,
  val labelEn: String,
  val defaultWidthNorm: Float,
  val defaultHeightNorm: Float,
  val supportsFill: Boolean,
) {
  RECTANGLE(0, "Rectángulo", "Rectangle", 0.34f, 0.12f, true),
  ELLIPSE(1, "Círculo / Óvalo", "Circle / Oval", 0.24f, 0.16f, true),
  LINE(2, "Línea recta", "Straight line", 0.42f, 0.04f, false),
  ARROW(3, "Flecha", "Arrow", 0.36f, 0.07f, false),
  CHECK_MARK(4, "Palomita ✓", "Check ✓", 0.09f, 0.065f, false),
  CROSS_MARK(5, "Tache ✗", "Cross ✗", 0.09f, 0.065f, false),
  CHECKBOX_CHECKED(6, "Casilla ☑", "Checkbox ☑", 0.10f, 0.072f, true),
}

/** Plantillas de sellos rápidos profesionales en español e inglés con color calibrado. */
enum class QuickStampPreset(
  val labelEs: String,
  val labelEn: String,
  val defaultRgb: Int,
) {
  APROBADO("APROBADO", "APPROVED", 0x15803D),
  CONFIDENCIAL("CONFIDENCIAL", "CONFIDENTIAL", 0xDC2626),
  PAGADO("PAGADO", "PAID", 0x0A84FF),
  REVISADO("REVISADO", "REVIEWED", 0xB45309),
  BORRADOR("BORRADOR", "DRAFT", 0x475569),
}

/** Lote atómico de capas a estampar sobre una página concreta (`1-indexada`) del documento PDF. */
@Immutable
data class PageCompositionBatch(
  val page1Based: Int,
  val layers: List<PageComposerLayer>,
)
