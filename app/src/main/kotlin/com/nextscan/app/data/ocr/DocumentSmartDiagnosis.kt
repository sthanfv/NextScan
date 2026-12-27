package com.nextscan.app.data.ocr

import androidx.compose.runtime.Immutable
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.util.Locale
import kotlin.math.roundToInt

/** Acción inteligente sugerida automáticamente según el contenido real del PDF abierto. */
enum class SmartDocumentAction(val labelEs: String) {
  DESCARGAR_FUENTE("Descargar fuente original"),
  COMPRIMIR_LIGERO("Reducir a < 2 MB"),
  EXTRAER_OCR("Extraer texto OCR"),
  FIRMAR_DOCUMENTO("Firmar documento"),
}

/** Perfil automático diagnosticado al abrir una página o documento en el editor (`v1.12.0`). */
@Immutable
data class DocumentSmartProfile(
  val isDigitalLayer: Boolean,
  val detectedLineCount: Int,
  val dominantFontName: String,
  val dominantFontSizePt: Float,
  val dominantIsBold: Boolean,
  val matchedFont: EditorFontDescriptor,
  val missingExternalFont: String?,
  val summaryBadgeEs: String,
  val suggestedAction: SmartDocumentAction?,
)

/**
 * Motor proactivo de diagnóstico documental: apenas se abre una página del PDF, identifica la
 * fuente dominante (ponderada por volumen de texto), el tamaño mediano de lectura en `pt`, si es
 * digital o escaneado, y sugiere la herramienta adecuada sin esperar a que el usuario busque a ciegas.
 */
object DocumentSmartDiagnosis {

  private const val LARGE_FILE_THRESHOLD_BYTES = 2_400_000L

  fun analyzePage(
    document: PdfDocumentEntry,
    lines: List<DetectedPdfTextLine>,
    isDigitalLayer: Boolean,
    fontCatalog: PdfFontCatalogManager,
  ): DocumentSmartProfile {
    if (lines.isEmpty()) {
      val action =
        if (document.sizeBytes >= LARGE_FILE_THRESHOLD_BYTES) SmartDocumentAction.COMPRIMIR_LIGERO
        else SmartDocumentAction.EXTRAER_OCR
      return DocumentSmartProfile(
        isDigitalLayer = false,
        detectedLineCount = 0,
        dominantFontName = "Arial",
        dominantFontSizePt = 11.5f,
        dominantIsBold = false,
        matchedFont = PdfFontCatalogManager.BUNDLED_ARIMO,
        missingExternalFont = null,
        summaryBadgeEs = "Hoja escaneada / imagen • Corrector y OCR listos",
        suggestedAction = action,
      )
    }

    // Pondera cada familia por cantidad de caracteres para elegir la fuente principal del cuerpo
    val weightByFamily = LinkedHashMap<String, Pair<Int, String>>()
    for (ln in lines) {
      val chars = ln.text.length.coerceAtLeast(1)
      val prev = weightByFamily[ln.fontFamily]
      weightByFamily[ln.fontFamily] = ((prev?.first ?: 0) + chars) to ln.familyClass
    }
    val dominantEntry = weightByFamily.maxByOrNull { it.value.first }
    val dominantFamily = dominantEntry?.key ?: "Arial"
    val dominantClass = dominantEntry?.value?.second ?: "sans"

    val sortedSizes = lines.map { it.fontSizePt }.sorted()
    val medianSize = sortedSizes[sortedSizes.size / 2].coerceIn(7f, 36f)
    val roundedPt = (medianSize * 2f).roundToInt() / 2f
    val boldChars = lines.filter { it.isBold }.sumOf { it.text.length }
    val totalChars = lines.sumOf { it.text.length }.coerceAtLeast(1)
    val dominantBold = boldChars * 2 > totalChars

    val (matched, missing) = fontCatalog.matchDetectedPdfFont(dominantFamily, dominantClass)
    val looksLikeContractOrRuling =
      lines.any { ln ->
        val low = ln.text.lowercase(Locale.ROOT)
        low.contains("firma") || low.contains("atentamente") || low.contains("cédula") || low.contains("notifíquese")
      }

    val suggested =
      when {
        !missing.isNullOrBlank() -> SmartDocumentAction.DESCARGAR_FUENTE
        document.sizeBytes >= LARGE_FILE_THRESHOLD_BYTES -> SmartDocumentAction.COMPRIMIR_LIGERO
        !isDigitalLayer -> SmartDocumentAction.EXTRAER_OCR
        looksLikeContractOrRuling -> SmartDocumentAction.FIRMAR_DOCUMENTO
        else -> null
      }

    val kindLabel = if (isDigitalLayer) "Texto digital" else "Escaneado OCR"
    val sizeHuman = MemoryGuard.formatSizeHuman(document.sizeBytes)
    val ptLabel = String.format(Locale.US, "%.1f", roundedPt).removeSuffix(".0")
    val badge =
      if (!missing.isNullOrBlank()) {
        "$kindLabel • Fuente original: $dominantFamily ($ptLabel pt)"
      } else {
        "$kindLabel • $dominantFamily ($ptLabel pt) • $sizeHuman"
      }

    return DocumentSmartProfile(
      isDigitalLayer = isDigitalLayer,
      detectedLineCount = lines.size,
      dominantFontName = dominantFamily,
      dominantFontSizePt = roundedPt,
      dominantIsBold = dominantBold,
      matchedFont = matched,
      missingExternalFont = missing,
      summaryBadgeEs = badge,
      suggestedAction = suggested,
    )
  }
}
