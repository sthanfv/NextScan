package com.nextscan.app.ui.components

import android.content.Context
import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Helpers de carga, verificación de imágenes/fuentes y preparación de lotes de composición
 * para mantener `DirectPageStudioDialog.kt` modular y legible (`≤ 320` líneas).
 */
internal object DirectStudioFontActions {
  suspend fun loadAndValidatePickedImage(context: Context, uri: Uri): Result<ByteArray> =
    runCancelSafeCatching {
      val raw =
        withContext(Dispatchers.IO) {
          context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } ?: throw IllegalStateException("No se pudo leer la imagen elegida.")
      DocumentSecurityValidator.validateImageBytes(raw).getOrThrow()
      withContext(Dispatchers.Default) { ExifNormalizer.normalizeIfNeeded(raw) }
    }

  suspend fun importLocalFontBytes(
    context: Context,
    uri: Uri,
    fontCatalog: PdfFontCatalogManager,
  ): Result<EditorFontDescriptor> =
    runCancelSafeCatching {
      val bytes =
        withContext(Dispatchers.IO) {
          context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } ?: throw IllegalStateException("No se pudo leer el archivo de fuente.")
      fontCatalog.registerVerifiedFont(bytes).getOrThrow()
    }

  suspend fun enrichAndApplyLayers(
    page: Int,
    applicableLayers: List<PageComposerLayer>,
    availableFonts: List<EditorFontDescriptor>,
    selectedFont: EditorFontDescriptor,
    fontCatalog: PdfFontCatalogManager,
    onApplyComposedLayers: ((PageCompositionBatch) -> Unit)?,
    onConfirmSingle: (PdfRichTextBoxSpec) -> Unit,
  ) {
    val enriched =
      withContext(Dispatchers.IO) {
        applicableLayers.map { l ->
          if (l is PageComposerLayer.TextBox && l.text.isNotBlank()) {
            val d = availableFonts.firstOrNull { it.id == l.fontId } ?: selectedFont
            l.copy(customTtfBytes = fontCatalog.loadFontBytesForPdf(d, l.isBold), familyClass = d.familyClass)
          } else {
            l
          }
        }
      }
    if (onApplyComposedLayers != null) {
      onApplyComposedLayers(PageCompositionBatch(page1Based = page, layers = enriched))
    } else {
      enriched.filterIsInstance<PageComposerLayer.TextBox>().firstOrNull()?.let { onConfirmSingle(it.toRichTextBoxSpec(page)) }
    }
  }

  suspend fun buildAutoPaginatedBatch(
    page: Int,
    base: PageComposerLayer.TextBox,
    availableFonts: List<EditorFontDescriptor>,
    selectedFont: EditorFontDescriptor,
    fontCatalog: PdfFontCatalogManager,
    alignment: com.nextscan.app.domain.model.ComposerTextAlignment,
    isBold: Boolean,
    isItalic: Boolean,
    coverRgb: Int,
    chunks: List<String>,
    linkStyle: Boolean,
  ): com.nextscan.app.domain.model.AutoPaginatedTextBatch {
    val desc = availableFonts.firstOrNull { it.id == base.fontId } ?: selectedFont
    val ttf = withContext(Dispatchers.IO) { fontCatalog.loadFontBytesForPdf(desc, isBold) }
    val tpl =
      base.copy(
        alignment = alignment,
        isBold = isBold,
        isItalic = isItalic,
        coverRgb = coverRgb,
        customTtfBytes = ttf,
        familyClass = desc.familyClass,
      )
    return com.nextscan.app.domain.model.AutoPaginatedTextBatch(page, tpl, chunks, linkStyle)
  }

  fun applySmartProfileToTextBox(
    box: PageComposerLayer.TextBox,
    prof: com.nextscan.app.data.ocr.DocumentSmartProfile,
  ): PageComposerLayer.TextBox =
    box.copy(
      fontId = prof.matchedFont.id,
      familyClass = prof.matchedFont.familyClass,
      fontSizePt = prof.dominantFontSizePt,
      lineSpacingMult = prof.dominantLineSpacingMult,
      charSpacingPt = prof.dominantCharSpacingPt,
      textRgb = prof.dominantInkRgb,
    )

  /**
   * Construye un único bloque de texto editable que abarca **todos** los renglones detectados de
   * la hoja en orden de lectura, heredando el perfil editorial de la página para mover, editar o
   * cambiar fuente/tamaño en bloque.
   */
  fun buildSelectAllTextLayer(
    detectedLines: List<com.nextscan.app.domain.model.DetectedPdfTextLine>,
    fallbackFont: EditorFontDescriptor,
    smartProfile: com.nextscan.app.data.ocr.DocumentSmartProfile?,
    coverRgb: Int,
  ): PageComposerLayer.TextBox? {
    if (detectedLines.isEmpty()) return null
    val ordered = detectedLines.sortedWith(compareBy({ it.yNorm }, { it.xNorm }))
    val minX = ordered.minOf { it.xNorm }.coerceIn(0.02f, 0.85f)
    val minY = ordered.minOf { it.yNorm }.coerceIn(0.02f, 0.85f)
    val maxX = ordered.maxOf { (it.xNorm + it.widthNorm).coerceAtMost(0.98f) }
    val maxY = ordered.maxOf { (it.yNorm + it.heightNorm).coerceAtMost(0.96f) }
    val font = smartProfile?.matchedFont ?: fallbackFont
    return PageComposerLayer.TextBox(
      xNorm = minX,
      yNorm = minY,
      widthNorm = (maxX - minX).coerceIn(0.18f, (0.98f - minX).coerceAtLeast(0.18f)),
      heightNorm = (maxY - minY).coerceIn(0.06f, (0.95f - minY).coerceAtLeast(0.06f)),
      text = ordered.joinToString("\n") { it.text },
      fontId = font.id,
      familyClass = font.familyClass,
      fontSizePt = smartProfile?.dominantFontSizePt ?: ordered.first().fontSizePt,
      lineSpacingMult = smartProfile?.dominantLineSpacingMult ?: 1.25f,
      charSpacingPt = smartProfile?.dominantCharSpacingPt ?: 0f,
      textRgb = smartProfile?.dominantInkRgb ?: ordered.first().colorRgb,
      coverBackground = true,
      coverRgb = coverRgb,
      isBold = smartProfile?.dominantIsBold ?: false,
    )
  }

  /** Crea un nuevo cuadro de texto adaptado al perfil del PDF existente o limpio en documento nuevo. */
  fun createAdaptedTextBox(
    layerCount: Int,
    selectedFont: EditorFontDescriptor,
    activeTextLayer: PageComposerLayer.TextBox?,
    smartProfile: com.nextscan.app.data.ocr.DocumentSmartProfile?,
    isNewBlankDocument: Boolean,
  ): PageComposerLayer.TextBox {
    val sp = if (isNewBlankDocument) 1.25f else (activeTextLayer?.lineSpacingMult ?: smartProfile?.dominantLineSpacingMult ?: 1.25f)
    val ink = if (isNewBlankDocument) 0x111114 else (activeTextLayer?.textRgb ?: smartProfile?.dominantInkRgb ?: 0x111114)
    val pt = if (isNewBlankDocument) 12f else (activeTextLayer?.fontSizePt ?: smartProfile?.dominantFontSizePt ?: 11.5f)
    return createAddedTextBox(layerCount, selectedFont, pt, isNewBlankDocument, sp, ink)
  }
}
