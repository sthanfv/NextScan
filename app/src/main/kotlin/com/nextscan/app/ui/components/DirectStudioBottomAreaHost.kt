package com.nextscan.app.ui.components

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextRange
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.AutoPaginationPlan
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.NextScanStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Abre el selector de galería protegiendo equipos sin selector activo. */
internal fun launchComposerGalleryPicker(
  launcher: ActivityResultLauncher<PickVisualMediaRequest>,
  onSystemPickerLaunching: () -> Unit,
  onNotice: (String, Boolean) -> Unit,
  strings: NextScanStrings,
) {
  onSystemPickerLaunching()
  runCatching { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    .onFailure { onNotice(strings.tr("No se pudo abrir la galería.", "Could not open gallery."), true) }
}

/** Calcula los límites acotados al aplicar un ajuste predefinido de ancho/alto a una capa de texto. */
internal fun computePresetLayerBounds(layer: PageComposerLayer, presetW: Float, presetH: Float): PageComposerLayer {
  val w = presetW.coerceAtMost((0.995f - layer.xNorm).coerceAtLeast(0.05f))
  val h = presetH.coerceAtMost((0.94f - layer.yNorm).coerceAtLeast(0.015f))
  return layer.withBounds(layer.xNorm, layer.yNorm, w, h)
}

/** Lanza la compilación paginada automática fuera de [DirectPageStudioDialog]. */
internal fun dispatchAutoPaginatedText(
  scope: CoroutineScope,
  page: Int,
  base: PageComposerLayer.TextBox,
  availableFonts: List<EditorFontDescriptor>,
  selectedFont: EditorFontDescriptor,
  fontCatalog: PdfFontCatalogManager,
  alignment: ComposerTextAlignment,
  isBold: Boolean,
  isItalic: Boolean,
  coverRgb: Int,
  chunks: List<String>,
  linkStyle: Boolean,
  handler: (AutoPaginatedTextBatch) -> Unit,
  firstPageErasePatches: List<PageComposerLayer.TextBox> = emptyList(),
) {
  scope.launch {
    val batch =
      DirectStudioFontActions.buildAutoPaginatedBatch(
        page, base, availableFonts, selectedFont, fontCatalog, alignment, isBold, isItalic, coverRgb, chunks, linkStyle, firstPageErasePatches,
      )
    handler(batch)
  }
}

/** Marca la guía rápida como vista y devuelve `true` para actualizar el estado local. */
internal fun dismissComposerQuickGuide(context: Context): Boolean {
  ComposerGuidePreferences.setDismissed(context, true)
  return true
}

/** Valida e inserta una imagen elegida desde galería dentro de las capas actuales. */
internal fun handlePickedComposerImage(
  scope: CoroutineScope,
  context: Context,
  uri: android.net.Uri?,
  pageBitmap: android.graphics.Bitmap?,
  currentLayerCount: Int,
  strings: NextScanStrings,
  onSuccess: (PageComposerLayer.ImageBox) -> Unit,
  onError: (String) -> Unit,
) {
  uri ?: return
  scope.launch {
    DirectStudioFontActions.loadAndValidatePickedImage(context, uri).fold(
      onSuccess = { norm ->
        val imgH = pageBitmap?.let { if (it.width > 0) (595f * it.height / it.width).coerceIn(280f, 1684f) else 842f } ?: 842f
        onSuccess(DirectStudioFontActions.createPickedImageBox(currentLayerCount, norm, imgH))
      },
      onFailure = { e -> onError(e.message ?: strings.tr("Imagen no válida.", "Invalid image.")) },
    )
  }
}

/** Valida e instala una fuente `.TTF`/`.OTF` local elegida desde el selector de archivos. */
internal fun handleImportedComposerFont(
  scope: CoroutineScope,
  context: Context,
  uri: android.net.Uri?,
  fontCatalog: PdfFontCatalogManager,
  strings: NextScanStrings,
  onSuccess: (EditorFontDescriptor) -> Unit,
  onError: (String) -> Unit,
) {
  uri ?: return
  scope.launch {
    DirectStudioFontActions.importLocalFontBytes(context, uri, fontCatalog).fold(
      onSuccess = onSuccess,
      onFailure = { e -> onError(e.message ?: strings.tr("Archivo de fuente inválido.", "Invalid font file.")) },
    )
  }
}

/** Agrupa cabecera, guía rápida no bloqueante, barra multicapa y aviso inteligente del Compositor. */
@Composable
internal fun DirectStudioTopBarsHost(
  documentName: String,
  detectedLineCount: Int,
  detectedParagraphCount: Int,
  selectionMode: PageSelectionMode,
  page: Int,
  totalPages: Int,
  canUndo: Boolean,
  canRedo: Boolean,
  applicableCount: Int,
  isBusyApplying: Boolean,
  showQuickGuideBanner: Boolean,
  multiSelectActive: Boolean,
  multiSelectedCount: Int,
  allEditableSelected: Boolean,
  smartProfile: DocumentSmartProfile?,
  activeFont: EditorFontDescriptor,
  activeFontSizePt: Float,
  missingExternalFont: String?,
  isDownloadingFont: Boolean,
  fontStatusNotice: Pair<String, Boolean>?,
  onDismiss: () -> Unit,
  onSelectMode: (PageSelectionMode) -> Unit,
  onSelectAllPageText: () -> Unit,
  onChangePage: (Int) -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  onConfirmApply: () -> Unit,
  onOpenQuickGuide: () -> Unit,
  onDismissQuickGuideBanner: () -> Unit,
  onToggleSelectAllLayers: () -> Unit,
  onDuplicateSelectedLayers: () -> Unit,
  onDeleteSelectedLayers: () -> Unit,
  onClearMultiSelect: () -> Unit,
  onDownloadMissingFont: (String) -> Unit,
  isInlineEditingText: Boolean = false,
  onDoneInlineEdit: () -> Unit = {},
  autoSaveState: AutoSaveUiState = AutoSaveUiState.Idle,
  onRetryAutoSave: (() -> Unit)? = null,
  autoFocusZoomEnabled: Boolean = true,
  onToggleAutoFocusZoom: (() -> Unit)? = null,
  showDiagnosisBanner: Boolean = true,
  detectedImageCount: Int = 0,
  onDismissDiagnosisBanner: (() -> Unit)? = null,
  onToggleDiagnosisBanner: (() -> Unit)? = null,
  layerCount: Int = 0, layersDrawerOpen: Boolean = false, onOpenLayersDrawer: (() -> Unit)? = null,
) {
  PageComposerHeaderBar(
    documentName = documentName,
    detectedLineCount = detectedLineCount,
    detectedParagraphCount = detectedParagraphCount,
    selectionMode = selectionMode,
    page = page,
    totalPages = totalPages,
    onDismiss = onDismiss,
    onSelectMode = onSelectMode,
    onSelectAllPageText = onSelectAllPageText,
    onChangePage = onChangePage,
    canUndo = canUndo,
    canRedo = canRedo,
    onUndo = onUndo,
    onRedo = onRedo,
    applicableCount = applicableCount,
    isBusyApplying = isBusyApplying,
    onConfirmApply = onConfirmApply,
    onOpenQuickGuide = onOpenQuickGuide,
    isInlineEditingText = isInlineEditingText,
    onDoneInlineEdit = onDoneInlineEdit,
    autoSaveState = autoSaveState,
    onRetryAutoSave = onRetryAutoSave,
    autoFocusZoomEnabled = autoFocusZoomEnabled,
    onToggleAutoFocusZoom = onToggleAutoFocusZoom,
    diagnosisBannerVisible =
      showDiagnosisBanner && (smartProfile != null || missingExternalFont != null || fontStatusNotice != null || detectedImageCount > 0),
    hasDiagnosisAlert = !missingExternalFont.isNullOrBlank(),
    onToggleDiagnosisBanner = onToggleDiagnosisBanner,
    layerCount = layerCount, layersDrawerOpen = layersDrawerOpen, onOpenLayersDrawer = onOpenLayersDrawer,
  )
  if (!isInlineEditingText && showQuickGuideBanner) {
    ComposerQuickGuideBanner(onOpenGuide = onOpenQuickGuide, onDismissBanner = onDismissQuickGuideBanner)
  }
  if (!isInlineEditingText && multiSelectActive) {
    ComposerMultiLayerBar(
      selectedCount = multiSelectedCount,
      allSelected = allEditableSelected,
      onToggleSelectAll = onToggleSelectAllLayers,
      onDuplicateSelected = onDuplicateSelectedLayers,
      onDeleteSelected = onDeleteSelectedLayers,
      onClearMultiSelect = onClearMultiSelect,
    )
  }
  val hasDiagnosisContent = smartProfile != null || missingExternalFont != null || fontStatusNotice != null || detectedImageCount > 0
  AnimatedVisibility(
    visible = !isInlineEditingText && showDiagnosisBanner && hasDiagnosisContent,
    enter = fadeIn(tween(180)) + expandVertically(tween(200)),
    exit = fadeOut(tween(160)) + shrinkVertically(tween(200)),
  ) {
    SmartFontDiagnosisBanner(
      smartProfile = smartProfile,
      activeFont = activeFont,
      activeFontSizePt = activeFontSizePt,
      missingExternalFont = missingExternalFont,
      isDownloadingFont = isDownloadingFont,
      fontStatusNotice = fontStatusNotice,
      onDownloadMissingFont = onDownloadMissingFont,
      detectedImageCount = detectedImageCount,
      onDismiss = onDismissDiagnosisBanner,
    )
  }
}

/**
 * Aloja la barra inferior o el panel de estilo en línea del Compositor Visual,
 * manteniendo [DirectPageStudioDialog] por debajo del límite de 400 líneas y 160 columnas.
 */
@Composable
internal fun DirectStudioBottomAreaHost(
  showVectorStyleSheet: Boolean,
  showStyleSheet: Boolean,
  selectedLayer: PageComposerLayer?,
  activeTextLayer: PageComposerLayer.TextBox?,
  availableFonts: List<EditorFontDescriptor>,
  selectedFont: EditorFontDescriptor,
  detectedInkRgb: Int,
  useSampledPaper: Boolean,
  canAddBlankPage: Boolean,
  editableLayerCount: Int,
  multiSelectActive: Boolean,
  onUpdateShape: (PageComposerLayer.ShapeBox) -> Unit,
  onUpdateStamp: (PageComposerLayer.StampBox) -> Unit,
  onDismissVectorStyle: () -> Unit,
  onSelectFontDescriptor: (EditorFontDescriptor) -> Unit,
  onUpdateTextBox: (Boolean, (PageComposerLayer.TextBox) -> PageComposerLayer.TextBox) -> Unit,
  onOpenAddFontDialog: () -> Unit,
  onToggleUseSampledPaper: (Boolean) -> Unit,
  onApplyBoxPreset: (Float, Float) -> Unit,
  onDismissStyleSheet: () -> Unit,
  onAddText: () -> Unit,
  onAddImage: () -> Unit,
  onAddSignature: () -> Unit,
  onAddShapeOrStamp: () -> Unit,
  onAddHighlight: () -> Unit,
  onAddBlankPage: () -> Unit,
  onOpenTextBubble: () -> Unit,
  onOpenStylePanel: () -> Unit,
  onToggleMultiSelect: () -> Unit,
  isInlineEditingText: Boolean = false,
  canSplitIntoPages: Boolean = false,
  onSplitIntoPages: (AutoPaginationPlan) -> Unit = {},
  onDoneInlineEdit: () -> Unit = {},
  showQuickPositionBar: Boolean = false,
  hasCopiedStyle: Boolean = false,
  onNudgeSelected: (Float, Float, Boolean) -> Unit = { _, _, _ -> },
  onBeginNudgeGesture: () -> Unit = {},
  onEndNudgeGesture: () -> Unit = {},
  onAlignSelectedOnPage: (LayerPageAlignMode) -> Unit = {},
  onUpdateHighlight: (PageComposerLayer.HighlightBox) -> Unit = {},
  onCopyStyle: () -> Unit = {},
  onPasteStyle: () -> Unit = {},
  onDismissQuickPosition: () -> Unit = {},
  detectedLines: List<com.nextscan.app.domain.model.DetectedPdfTextLine> = emptyList(),
  allPageLayers: List<PageComposerLayer> = emptyList(),
  pageHeightPt: Float = 842f,
  onSplitWithReflow: ((List<String>, List<PageComposerLayer.TextBox>) -> Unit)? = null,
  onNotice: (String, Boolean) -> Unit = { _, _ -> },
  selectionMode: PageSelectionMode = PageSelectionMode.PARAGRAPHS,
  showBottomDockInRange: Boolean = false,
  layersDrawerOpen: Boolean = false,
  onOpenLayersDrawer: (() -> Unit)? = null,
  onRotateSelectedToDeg: ((Float) -> Unit)? = null,
  onToggleSelectedImageKeepRatio: (() -> Unit)? = null,
  inlineTextSelection: TextRange = TextRange.Zero,
  floatingActions: com.nextscan.app.domain.model.ComposerFloatingActions? = null,
  onClearSelection: (() -> Unit)? = null,
  onReplaceSelected: (() -> Unit)? = null,
) {
  val isVisible = selectionMode != PageSelectionMode.RANGE || showBottomDockInRange || isInlineEditingText
  AnimatedVisibility(
    visible = isVisible,
    enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
    exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
  ) {
  when {
    isInlineEditingText && selectedLayer is PageComposerLayer.TextBox -> {
      ComposerInlineFormatBar(
        layer = selectedLayer,
        availableFonts = availableFonts,
        selectedFont = selectedFont,
        detectedInkRgb = detectedInkRgb,
        useSampledPaper = useSampledPaper,
        canSplitIntoPages = canSplitIntoPages,
        onSelectFont = onSelectFontDescriptor,
        onOpenAddFontDialog = onOpenAddFontDialog,
        onUpdateTextBox = onUpdateTextBox,
        onToggleUseSampledPaper = onToggleUseSampledPaper,
        onSplitIntoPages = onSplitIntoPages,
        onDoneEditing = onDoneInlineEdit,
        hasCopiedStyle = hasCopiedStyle,
        onAlignBoxOnPage = onAlignSelectedOnPage,
        onCopyStyle = onCopyStyle,
        onPasteStyle = onPasteStyle,
        detectedLines = detectedLines,
        allPageLayers = allPageLayers,
        pageHeightPt = pageHeightPt,
        onSplitWithReflow = onSplitWithReflow,
        onNotice = onNotice,
        inlineSelection = inlineTextSelection,
      )
    }
    showQuickPositionBar && selectedLayer != null -> {
      ComposerQuickPositionBar(
        selectedLayer = selectedLayer,
        hasCopiedStyle = hasCopiedStyle,
        onNudge = onNudgeSelected,
        onBeginNudgeGesture = onBeginNudgeGesture,
        onEndNudgeGesture = onEndNudgeGesture,
        onAlignOnPage = onAlignSelectedOnPage,
        onUpdateHighlight = onUpdateHighlight,
        onCopyStyle = onCopyStyle,
        onPasteStyle = onPasteStyle,
        onDismiss = onDismissQuickPosition,
        onRotateToDeg = onRotateSelectedToDeg,
        onToggleImageKeepRatio = onToggleSelectedImageKeepRatio,
      )
    }
    showVectorStyleSheet && (selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox) -> {
      ComposerVectorStyleSheet(
        layer = selectedLayer,
        availableFonts = availableFonts,
        onUpdateShape = onUpdateShape,
        onUpdateStamp = onUpdateStamp,
        onDismiss = onDismissVectorStyle,
      )
    }
    showStyleSheet && activeTextLayer != null -> {
      DirectStudioInlineStyleHost(
        availableFonts = availableFonts,
        selectedFont = selectedFont,
        activeTextLayer = activeTextLayer,
        detectedInkRgb = detectedInkRgb,
        useSampledPaper = useSampledPaper,
        onSelectFontDescriptor = onSelectFontDescriptor,
        onUpdateTextBox = onUpdateTextBox,
        onOpenAddFontDialog = onOpenAddFontDialog,
        onToggleUseSampledPaper = onToggleUseSampledPaper,
        onApplyBoxPreset = onApplyBoxPreset,
        onDismiss = onDismissStyleSheet,
      )
    }
    else -> {
      PageComposerUnifiedBottomDock(
        selectedTextLayer = activeTextLayer,
        selectedLayer = selectedLayer,
        canAddBlankPage = canAddBlankPage,
        onAddText = onAddText,
        onAddImage = onAddImage,
        onAddSignature = onAddSignature,
        onAddShapeOrStamp = onAddShapeOrStamp,
        onAddHighlight = onAddHighlight,
        onAddBlankPage = onAddBlankPage,
        onOpenTextBubble = onOpenTextBubble,
        onOpenStylePanel = onOpenStylePanel,
        layerCount = editableLayerCount,
        multiSelectActive = multiSelectActive,
        onToggleMultiSelect = onToggleMultiSelect,
        layersDrawerOpen = layersDrawerOpen,
        onOpenLayersDrawer = onOpenLayersDrawer,
        floatingActions = floatingActions,
        onClearSelection = onClearSelection,
        onReplaceSelected = onReplaceSelected,
      )
    }
  }
  }
}

