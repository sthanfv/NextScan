package com.nextscan.app.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.nextscan.app.data.pdf.LocalPdfStreamBuilder
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry

/**
 * Anfitrión de hojas y diálogos secundarios del **Compositor Visual Multi-Capa**:
 * burbuja de texto, tipografía, gestor de fuentes, pad de firma, formas y sellos rápidos.
 */
@Composable
internal fun PageComposerOverlaysHost(
  document: PdfDocumentEntry,
  thumbnailLoader: PdfThumbnailLoader,
  savedSignaturePng: ByteArray?,
  availableFonts: List<EditorFontDescriptor>,
  selectedFont: EditorFontDescriptor,
  missingExternalFont: String?,
  isDownloadingFont: Boolean = false,
  downloadingFontName: String? = null,
  fontStatusNotice: Pair<String, Boolean>? = null,
  activeTextLayer: PageComposerLayer.TextBox?,
  selectedLayer: PageComposerLayer?,
  detectedInkRgb: Int,
  useSampledPaper: Boolean,
  showTextBubble: Boolean,
  showStyleSheet: Boolean,
  showAddFontDialog: Boolean,
  showSignaturePad: Boolean,
  showShapesSheet: Boolean,
  showVectorStyleSheet: Boolean,
  onDismissTextBubble: () -> Unit,
  onDismissStyleSheet: () -> Unit,
  onDismissAddFontDialog: () -> Unit,
  onDismissSignaturePad: () -> Unit,
  onDismissShapesSheet: () -> Unit,
  onDismissVectorStyleSheet: () -> Unit,
  onOpenAddFontFromStyle: () -> Unit,
  onUpdateActiveTextLayer: (recordHistory: Boolean, (PageComposerLayer.TextBox) -> PageComposerLayer.TextBox) -> Unit,
  onUpdateSelectedVectorLayer: (recordHistory: Boolean, PageComposerLayer) -> Unit,
  onSelectFontDescriptor: (EditorFontDescriptor) -> Unit,
  onToggleUseSampledPaper: (Boolean) -> Unit,
  onApplyActiveBoxPreset: (widthNorm: Float, heightNorm: Float) -> Unit,
  onImportLocalFontFile: () -> Unit,
  onDownloadFontFamily: (String) -> Unit,
  onSystemPickerLaunching: () -> Unit,
  onSignatureCreated: (PageComposerLayer.SignatureBox) -> Unit,
  onShapeInserted: (ComposerShapeKind, Int, Boolean) -> Unit,
  onStampInserted: (String, Int, Boolean, Boolean) -> Unit,
) {
  if (showTextBubble && activeTextLayer != null) {
    FloatingInlineTextEditorDialog(
      initialText = activeTextLayer.text,
      coverBackground = activeTextLayer.coverBackground,
      initialAlignment = activeTextLayer.alignment,
      initialBold = activeTextLayer.isBold,
      initialItalic = activeTextLayer.isItalic,
      onDismiss = onDismissTextBubble,
      onApplyText = { updated ->
        onUpdateActiveTextLayer(true) { autoFitTextBoxToContent(it.copy(text = updated)) }
        onDismissTextBubble()
      },
      onApplyFormatted = { updated, align, bold, italic ->
        onUpdateActiveTextLayer(true) {
          autoFitTextBoxToContent(it.copy(text = updated, alignment = align, isBold = bold, isItalic = italic))
        }
        onDismissTextBubble()
      },
    )
  }

  if (showStyleSheet && activeTextLayer != null) {
    DirectStudioStyleBottomSheet(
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
        onUpdateActiveTextLayer(true) { it.copy(fontId = desc.id, familyClass = desc.familyClass) }
      },
      onOpenAddFontDialog = onOpenAddFontFromStyle,
      onChangeFontSizePt = { pt -> onUpdateActiveTextLayer(false) { autoFitTextBoxToContent(it.copy(fontSizePt = pt)) } },
      onToggleBold = { onUpdateActiveTextLayer(true) { autoFitTextBoxToContent(it.copy(isBold = !it.isBold)) } },
      onToggleItalic = { onUpdateActiveTextLayer(true) { it.copy(isItalic = !it.isItalic) } },
      onSelectLineSpacing = { mult -> onUpdateActiveTextLayer(true) { autoFitTextBoxToContent(it.copy(lineSpacingMult = mult)) } },
      onSelectTextRgb = { rgb -> onUpdateActiveTextLayer(true) { it.copy(textRgb = rgb) } },
      onToggleCoverBackground = { enabled -> onUpdateActiveTextLayer(true) { it.copy(coverBackground = enabled) } },
      onToggleUseSampledPaper = onToggleUseSampledPaper,
      onSelectAlignment = { align -> onUpdateActiveTextLayer(true) { it.copy(alignment = align) } },
      onApplyBoxPreset = onApplyActiveBoxPreset,
      onDismiss = onDismissStyleSheet,
    )
  }

  if (showAddFontDialog) {
    AddFontChoiceDialog(
      initialQuery = missingExternalFont.orEmpty(),
      installedFontNames = availableFonts.map { it.displayName }.toSet(),
      isDownloading = isDownloadingFont,
      downloadingFamily = downloadingFontName,
      statusNotice = fontStatusNotice,
      onDismiss = onDismissAddFontDialog,
      onImportLocalFile = {
        onDismissAddFontDialog()
        onImportLocalFontFile()
      },
      onDownloadFromGoogleFonts = onDownloadFontFamily,
    )
  }

  if (showSignaturePad) {
    SignaturePadDialog(
      document = document,
      savedSignaturePng = savedSignaturePng,
      thumbnailLoader = thumbnailLoader,
      onDismiss = onDismissSignaturePad,
      onConfirmStamp = { png, placement ->
        val sigLayer =
          PageComposerLayer.SignatureBox(
            xNorm = placement.xNorm,
            yNorm = placement.yNorm,
            widthNorm = placement.widthNorm,
            heightNorm = placement.heightNorm,
            signaturePng = png,
            dateLabel = placement.dateLabel,
          )
        onSignatureCreated(sigLayer)
        onDismissSignaturePad()
      },
      onSystemPickerLaunching = onSystemPickerLaunching,
    )
  }

  if (showShapesSheet) {
    ComposerShapesAndStampsSheet(
      onInsertShape = onShapeInserted,
      onInsertStamp = onStampInserted,
      onDismiss = onDismissShapesSheet,
    )
  }

  if (showVectorStyleSheet && (selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox)) {
    ComposerVectorStyleSheet(
      layer = selectedLayer,
      onUpdateShape = { updated -> onUpdateSelectedVectorLayer(false, updated) },
      onUpdateStamp = { updated -> onUpdateSelectedVectorLayer(false, updated) },
      onDismiss = onDismissVectorStyleSheet,
    )
  }
}

internal fun createInitialComposerTextBox(
  font: EditorFontDescriptor,
  isNewBlankDocument: Boolean,
): PageComposerLayer.TextBox =
  PageComposerLayer.TextBox(
    id = "texto_inicial",
    xNorm = 0.12f,
    yNorm = if (isNewBlankDocument) 0.12f else 0.26f,
    widthNorm = 0.72f,
    heightNorm = if (isNewBlankDocument) 0.08f else 0.032f,
    text = "",
    fontId = font.id,
    familyClass = font.familyClass,
    fontSizePt = if (isNewBlankDocument) 13f else 11.5f,
    coverBackground = !isNewBlankDocument,
  )

internal fun createAddedTextBox(
  layerCount: Int,
  font: EditorFontDescriptor,
  baseFontSizePt: Float,
  isNewBlankDocument: Boolean,
): PageComposerLayer.TextBox =
  PageComposerLayer.TextBox(
    xNorm = 0.12f,
    yNorm = (0.14f + (layerCount * 0.08f) % 0.64f).coerceAtMost(0.80f),
    widthNorm = 0.72f,
    heightNorm = 0.075f,
    text = "",
    fontId = font.id,
    familyClass = font.familyClass,
    fontSizePt = baseFontSizePt,
    coverBackground = !isNewBlankDocument,
  )

internal fun createAddedShapeLayer(
  layerCount: Int,
  kind: ComposerShapeKind,
  colorRgb: Int,
  filled: Boolean,
): PageComposerLayer.ShapeBox {
  val offsetY = (0.20f + (layerCount * 0.06f) % 0.56f).coerceAtMost(0.82f - kind.defaultHeightNorm)
  val offsetX = ((1f - kind.defaultWidthNorm) * 0.5f).coerceIn(0.06f, 0.80f)
  return PageComposerLayer.ShapeBox(
    xNorm = offsetX,
    yNorm = offsetY.coerceAtLeast(0.08f),
    widthNorm = kind.defaultWidthNorm,
    heightNorm = kind.defaultHeightNorm,
    kind = kind,
    strokeRgb = colorRgb,
    strokeWidthPt = if (kind == ComposerShapeKind.CHECK_MARK || kind == ComposerShapeKind.CROSS_MARK) 3.0f else 2.5f,
    filled = filled && kind.supportsFill,
  )
}

internal fun createAddedStampLayer(
  layerCount: Int,
  label: String,
  colorRgb: Int,
  includeDate: Boolean,
  tilted: Boolean,
): PageComposerLayer.StampBox {
  val offsetY = (0.14f + (layerCount * 0.07f) % 0.58f).coerceAtMost(0.80f)
  return PageComposerLayer.StampBox(
    xNorm = 0.48f,
    yNorm = offsetY,
    widthNorm = 0.38f,
    heightNorm = if (includeDate) 0.095f else 0.078f,
    label = label.trim().uppercase().ifBlank { "APROBADO" },
    colorRgb = colorRgb,
    dateLabel = if (includeDate) formatTodayStampDate() else null,
    tilted = tilted,
  )
}

internal fun bringComposerLayerForward(layers: List<PageComposerLayer>, id: String): List<PageComposerLayer> {
  val idx = layers.indexOfFirst { it.id == id }
  if (idx < 0 || idx >= layers.lastIndex) return layers
  val mutable = layers.toMutableList()
  val item = mutable.removeAt(idx)
  mutable.add(idx + 1, item)
  return mutable
}

internal fun sendComposerLayerBackward(layers: List<PageComposerLayer>, id: String): List<PageComposerLayer> {
  val idx = layers.indexOfFirst { it.id == id }
  if (idx <= 0) return layers
  val mutable = layers.toMutableList()
  val item = mutable.removeAt(idx)
  mutable.add(idx - 1, item)
  return mutable
}

internal fun duplicateComposerLayer(sel: PageComposerLayer): PageComposerLayer {
  val nx = (sel.xNorm + 0.03f).coerceAtMost((0.95f - sel.widthNorm).coerceAtLeast(0.01f))
  val ny = (sel.yNorm + 0.03f).coerceAtMost((0.95f - sel.heightNorm).coerceAtLeast(0.01f))
  val newId = java.util.UUID.randomUUID().toString()
  return when (sel) {
    is PageComposerLayer.TextBox -> sel.copy(id = newId, xNorm = nx, yNorm = ny)
    is PageComposerLayer.ImageBox -> sel.copy(id = newId, xNorm = nx, yNorm = ny)
    is PageComposerLayer.SignatureBox -> sel.copy(id = newId, xNorm = nx, yNorm = ny)
    is PageComposerLayer.HighlightBox -> sel.copy(id = newId, xNorm = nx, yNorm = ny)
    is PageComposerLayer.ShapeBox -> sel.copy(id = newId, xNorm = nx, yNorm = ny)
    is PageComposerLayer.StampBox -> sel.copy(id = newId, xNorm = nx, yNorm = ny)
  }
}

internal fun buildDetectedLineTextBox(
  targetId: String?,
  ln: com.nextscan.app.domain.model.DetectedPdfTextLine,
  matched: EditorFontDescriptor,
  effectiveCoverRgb: Int,
): PageComposerLayer.TextBox =
  PageComposerLayer.TextBox(
    id = targetId ?: java.util.UUID.randomUUID().toString(),
    xNorm = (ln.xNorm - 0.002f).coerceAtLeast(0.003f),
    yNorm = (ln.yNorm - 0.002f).coerceAtLeast(0.003f),
    widthNorm = (ln.widthNorm + 0.006f).coerceIn(0.04f, (0.995f - ln.xNorm).coerceAtLeast(0.04f)),
    heightNorm = (ln.heightNorm + 0.004f).coerceIn(0.014f, (0.94f - ln.yNorm).coerceAtLeast(0.014f)),
    text = ln.text,
    fontId = matched.id,
    familyClass = matched.familyClass,
    fontSizePt = ln.fontSizePt,
    lineSpacingMult = ln.lineSpacingMultiplier,
    charSpacingPt = ln.charSpacingPt,
    wordSpacingPt = ln.wordSpacingPt,
    textRgb = ln.colorRgb,
    coverBackground = true,
    coverRgb = effectiveCoverRgb,
    isBold = ln.isBold,
    isItalic = ln.isItalic,
  )

internal fun moveComposerLayerNorm(layer: PageComposerLayer, dxN: Float, dyN: Float): PageComposerLayer {
  val nx = (layer.xNorm + dxN).coerceIn(0.003f, (0.995f - layer.widthNorm).coerceAtLeast(0.003f))
  val ny = (layer.yNorm + dyN).coerceIn(0.003f, (0.995f - layer.heightNorm).coerceAtLeast(0.003f))
  return layer.withBounds(nx, ny, layer.widthNorm, layer.heightNorm)
}

internal fun resizeComposerLayerNorm(layer: PageComposerLayer, dwN: Float, dhN: Float): PageComposerLayer {
  val nw = (layer.widthNorm + dwN).coerceIn(0.03f, (0.995f - layer.xNorm).coerceAtLeast(0.03f))
  val nh = (layer.heightNorm + dhN).coerceIn(0.012f, (0.94f - layer.yNorm).coerceAtLeast(0.012f))
  return layer.withBounds(layer.xNorm, layer.yNorm, nw, nh)
}

/**
 * Expande automáticamente la caja de texto si el contenido pegado/editado excede la altura actual,
 * evitando recortes tanto en el lienzo como en la exportación PDF.
 */
internal fun autoFitTextBoxToContent(box: PageComposerLayer.TextBox): PageComposerLayer.TextBox {
  val clean = box.text.replace("\r\n", "\n").filter { it == '\n' || !it.isISOControl() }.trimEnd()
  if (clean.isBlank()) return box
  val fontPt = box.fontSizePt.coerceIn(6f, 72f)
  val leading = (fontPt * box.lineSpacingMult.coerceIn(0.9f, 2.5f)).coerceAtLeast(6f)
  val boldFactor = if (box.isBold) 0.88f else 0.92f
  var targetX = box.xNorm
  var targetW = box.widthNorm.coerceIn(0.12f, (0.96f - targetX).coerceAtLeast(0.12f))
  val initialLines = LocalPdfStreamBuilder.wrapText(clean, ((595f * targetW) - 6f).coerceAtLeast(fontPt * 1.5f) * boldFactor, fontPt)
  if (initialLines.size >= 4 && targetW < 0.80f) {
    if (targetX > 0.14f) targetX = 0.065f
    targetW = maxOf(targetW, minOf(0.87f, 0.935f - targetX))
  }
  val finalLines = LocalPdfStreamBuilder.wrapText(clean, ((595f * targetW) - 6f).coerceAtLeast(fontPt * 1.5f) * boldFactor, fontPt)
  val neededHeightPt = (finalLines.size.coerceAtLeast(1) + 0.35f) * leading + 8f
  val maxAllowedH = (0.96f - box.yNorm).coerceAtLeast(0.05f)
  val neededHeightNorm = (neededHeightPt / 842f).coerceIn(0.036f, maxAllowedH)
  return box.copy(
    xNorm = targetX,
    widthNorm = targetW,
    heightNorm = maxOf(box.heightNorm, neededHeightNorm).coerceAtMost(maxAllowedH),
  )
}

/** Diálogo de protección que impide perder capas sin aplicar al cambiar de página en el Compositor. */
@Composable
internal fun UnsavedComposerPageSwitchDialog(
  currentPage: Int,
  targetPage: Int,
  onApplyAndSwitch: () -> Unit,
  onDiscardAndSwitch: () -> Unit,
  onCancel: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onCancel,
    title = { Text("Cambios sin aplicar en pág. $currentPage", fontWeight = FontWeight.Bold) },
    text = {
      Text("Tienes textos, firmas o elementos sin aplicar en esta hoja. ¿Quieres aplicarlos antes de pasar a la página $targetPage?")
    },
    confirmButton = {
      TextButton(onClick = onApplyAndSwitch, modifier = Modifier.testTag("btn_aplicar_y_cambiar_hoja")) {
        Text("Aplicar y cambiar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDiscardAndSwitch, modifier = Modifier.testTag("btn_descartar_y_cambiar_hoja")) {
        Text("Descartar")
      }
    },
  )
}


