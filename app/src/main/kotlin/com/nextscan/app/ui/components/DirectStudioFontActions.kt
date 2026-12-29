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
}
