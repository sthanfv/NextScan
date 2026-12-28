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
}
