package com.nextscan.app.ui.components

import androidx.compose.runtime.Composable
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer

/**
 * Conecta `DirectStudioInlineStylePanel` con las capas vivas del compositor manteniendo
 * `DirectPageStudioDialog.kt` compacto y por debajo del límite de 400 líneas.
 */
@Composable
internal fun DirectStudioInlineStyleHost(
  availableFonts: List<EditorFontDescriptor>,
  selectedFont: EditorFontDescriptor,
  activeTextLayer: PageComposerLayer.TextBox,
  detectedInkRgb: Int,
  useSampledPaper: Boolean,
  onSelectFontDescriptor: (EditorFontDescriptor) -> Unit,
  onUpdateTextBox: (recordHistory: Boolean, (PageComposerLayer.TextBox) -> PageComposerLayer.TextBox) -> Unit,
  onOpenAddFontDialog: () -> Unit,
  onToggleUseSampledPaper: (Boolean) -> Unit,
  onApplyBoxPreset: (widthNorm: Float, heightNorm: Float) -> Unit,
  onDismiss: () -> Unit,
) {
  DirectStudioInlineStylePanel(
    availableFonts = availableFonts,
    selectedFont = availableFonts.firstOrNull { it.id == activeTextLayer.fontId } ?: selectedFont,
    fontSizePt = activeTextLayer.fontSizePt,
    isBold = activeTextLayer.isBold,
    isItalic = activeTextLayer.isItalic,
    lineSpacingMult = activeTextLayer.lineSpacingMult,
    textRgb = activeTextLayer.textRgb,
    detectedInkRgb = detectedInkRgb,
    coverBackground = activeTextLayer.coverBackground,
    useSampledPaperColor = useSampledPaper,
    textAlignment = activeTextLayer.alignment,
    onSelectFont = { desc ->
      onSelectFontDescriptor(desc)
      onUpdateTextBox(true) { it.copy(fontId = desc.id, familyClass = desc.familyClass) }
    },
    onOpenAddFontDialog = onOpenAddFontDialog,
    onChangeFontSizePt = { pt -> onUpdateTextBox(false) { autoFitTextBoxToContent(it.copy(fontSizePt = pt)) } },
    onToggleBold = { onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(isBold = !it.isBold)) } },
    onToggleItalic = { onUpdateTextBox(true) { it.copy(isItalic = !it.isItalic) } },
    onSelectLineSpacing = { m -> onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(lineSpacingMult = m)) } },
    onSelectTextRgb = { rgb -> onUpdateTextBox(true) { it.copy(textRgb = rgb) } },
    onToggleCoverBackground = { on -> onUpdateTextBox(true) { it.copy(coverBackground = on) } },
    onToggleUseSampledPaper = onToggleUseSampledPaper,
    onSelectAlignment = { a -> onUpdateTextBox(true) { it.copy(alignment = a) } },
    onApplyBoxPreset = onApplyBoxPreset,
    onDismiss = onDismiss,
  )
}
