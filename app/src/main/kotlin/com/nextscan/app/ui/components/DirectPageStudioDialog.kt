package com.nextscan.app.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.DigitalPageElements
import com.nextscan.app.data.ocr.DocumentSmartDiagnosis
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.ocr.PageParagraphGrouper
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/** Compositor Visual Multi-Capa y Estudio Directo de Página (`v2.5.0`). */
@Composable
fun DirectPageStudioDialog(
  document: PdfDocumentEntry,
  initialPage1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  fontCatalog: PdfFontCatalogManager,
  fontGateway: SecureGoogleFontGateway,
  layoutAnalyzer: PageLayoutAnalyzer? = null,
  savedSignaturePng: ByteArray? = null,
  isNewBlankDocument: Boolean = false,
  onAddBlankPage: (() -> Unit)? = null,
  onInsertBlankPageAt: ((BlankPageInsertPosition, Int, (Result<PdfDocumentEntry>) -> Unit) -> Unit)? = null,
  onSystemPickerLaunching: () -> Unit = {},
  onNotice: (String, Boolean) -> Unit = { _, _ -> },
  onDismiss: () -> Unit,
  onConfirm: (PdfRichTextBoxSpec) -> Unit,
  onApplyComposedLayers: ((PageCompositionBatch) -> Unit)? = null,
  onApplyAutoPaginatedText: ((AutoPaginatedTextBatch) -> Unit)? = null,
  onApplyComposedLayersKeepOpen: ((PageCompositionBatch) -> Unit)? = null,
) {
  val context = LocalContext.current
  val s = nextScanStrings()
  val scope = rememberCoroutineScope()
  val state = rememberDirectStudioStateHolder(context, initialPage1Based, document.pageCount, fontCatalog, isNewBlankDocument)
  val autoSave = rememberDirectStudioAutoSave(context, scope, document, state)
  val autoSaveState by autoSave.uiState.collectAsState()
  val studioHazeState = remember { HazeState() }
  val studioSnackbarHost = remember { SnackbarHostState() }
  fun reportStudioNotice(message: String, isError: Boolean) {
    onNotice(message, isError)
    scope.launch {
      studioSnackbarHost.currentSnackbarData?.dismiss()
      studioSnackbarHost.showSnackbar(message, duration = SnackbarDuration.Short)
    }
  }
  val page = state.page
  val layers = state.layers
  val activeTextLayer = state.activeTextLayer
  val selectedLayer = state.selectedLayer
  val editableLayerIds = state.editableLayerIds
  val pageBmp by produceState<Bitmap?>(null, document.filePath, page, document.updatedAtMs) {
    value = null
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 1360)
  }
  val digitalElements by produceState(DigitalPageElements(emptyList(), emptyList(), false), document.filePath, page, document.updatedAtMs) {
    value = layoutAnalyzer?.inspectDigitalPageOnce(document.filePath, page) ?: DigitalPageElements(emptyList(), emptyList(), true)
  }
  val ocrFallbackLines by produceState<List<DetectedPdfTextLine>>(
    emptyList(), document.filePath, page, document.updatedAtMs, digitalElements.inspectedDigital, digitalElements.lines.isEmpty(), pageBmp,
  ) {
    val needOcr = digitalElements.inspectedDigital && digitalElements.lines.isEmpty() && pageBmp != null
    value = if (needOcr) layoutAnalyzer?.detectScannedLinesOnly(pageBmp).orEmpty() else emptyList()
  }
  val detectedLines = digitalElements.lines.ifEmpty { ocrFallbackLines }
  val detectedImages = remember(digitalElements.images, layers) { filterUnliftedDetectedImages(digitalElements.images, layers) }
  val detectedParagraphs = remember(detectedLines) { PageParagraphGrouper.groupIntoParagraphs(detectedLines) }
  val smartProfile = remember(document, detectedLines, state.availableFonts) {
    if (detectedLines.isEmpty()) null else DocumentSmartDiagnosis.analyzePage(document, detectedLines, true, fontCatalog)
  }
  LaunchedEffect(smartProfile) { smartProfile?.let { applySmartProfileIfAutomatic(state, it, isNewBlankDocument) } }
  LaunchedEffect(page, smartProfile, detectedImages.size, state.showDiagnosisBanner, state.isDownloadingFont, state.fontStatusNotice) {
    val hasAlert = state.isDownloadingFont || state.fontStatusNotice?.second == true
    if (state.showDiagnosisBanner && !hasAlert && (smartProfile != null || detectedImages.isNotEmpty())) {
      kotlinx.coroutines.delay(2_600L)
      state.showDiagnosisBanner = false
    }
  }
  val boxBoundsKey = activeTextLayer?.let { "${it.id}:${it.xNorm}:${it.yNorm}:${it.widthNorm}:${it.heightNorm}" }
  LaunchedEffect(pageBmp, state.useSampledPaper, boxBoundsKey) {
    activeTextLayer?.let { b ->
      state.sampledPaperRgb = PageLayoutAnalyzer.samplePaperBackgroundRgb(pageBmp, b.xNorm, b.yNorm, b.widthNorm, b.heightNorm)
      if (b.coverRgb != state.effectiveCoverRgb) {
        state.setLayersDirect(layers.map { if (it.id == b.id && it is PageComposerLayer.TextBox) it.copy(coverRgb = state.effectiveCoverRgb) else it })
      }
    }
  }
  val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
    handleStudioPickedOrReplacedImage(scope, context, uri, pageBmp, state, ::reportStudioNotice, s)
  }

  val onFontRegistered: (EditorFontDescriptor) -> Unit = { desc ->
    state.availableFonts = fontCatalog.listAvailableFonts()
    state.selectedFont = desc
    state.missingExternalFont = null
    state.userManuallyPickedStyle = true
    state.updateSelectedLayer(true) { l -> if (l is PageComposerLayer.TextBox) l.copy(fontId = desc.id, familyClass = desc.familyClass) else l }
    val ok = s.tr("Fuente «${desc.displayName}» verificada y guardada en NextScan.", "Font \"${desc.displayName}\" verified and saved in NextScan.")
    state.fontStatusNotice = ok to false
    reportStudioNotice(ok, false)
  }
  val importFontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    handleImportedComposerFont(scope, context, uri, fontCatalog, s, onSuccess = onFontRegistered) { err ->
      state.fontStatusNotice = err to true
      reportStudioNotice(err, true)
    }
  }
  val triggerFontDownload: (String) -> Unit = { fam ->
    state.isDownloadingFont = true
    state.downloadingFontName = fam
    state.fontStatusNotice = null
    scope.launch {
      fontGateway.downloadAndVerifyFontFamily(fam, state.selectedFont.familyClass).fold(
        onSuccess = onFontRegistered,
        onFailure = { e -> state.fontStatusNotice = (e.message ?: s.tr("No se pudo descargar «$fam».", "Could not download \"$fam\".")) to true },
      )
      state.isDownloadingFont = false
      state.downloadingFontName = null
    }
  }

  val estPageHeightPt = remember(pageBmp) {
    pageBmp?.let { if (it.width > 0) (595f * it.height / it.width).coerceIn(280f, 1684f) else 842f } ?: 842f
  }
  val applicableLayers = remember(layers, state.hiddenLayerIds) {
    layers.filter { l -> l.id !in state.hiddenLayerIds && (l !is PageComposerLayer.TextBox || l.text.isNotBlank() || l.coverBackground) }
  }
  val ensureActiveTextBox: () -> PageComposerLayer.TextBox = {
    activeTextLayer ?: DirectStudioFontActions.createAdaptedTextBox(layers.size, state.selectedFont, null, smartProfile, isNewBlankDocument)
      .also { state.commitLayers(layers + it, selectId = it.id, recordHistory = true) }
  }
  val floatingActions = buildDirectStudioFloatingActions(state, detectedLines, smartProfile, ensureActiveTextBox)
  val applyCurrentLayers: (Boolean, (() -> Unit)?) -> Unit = { keepOpen, afterApply ->
    executeComposerLayersCommit(
      context, scope, document.id, document.updatedAtMs, page, applicableLayers, state, fontCatalog, autoSave,
      keepOpen, onApplyComposedLayers, onApplyComposedLayersKeepOpen, onConfirm, afterApply,
    )
  }
  val selectFontInSheet: (EditorFontDescriptor) -> Unit = { desc ->
    state.userManuallyPickedStyle = true
    state.selectedFont = desc
  }
  val dismissStudio = { handleDismissStudioSafely(scope, state, autoSave, ::reportStudioNotice, onDismiss, s) }
  BackHandler(enabled = !state.isClosingStudio) {
    when {
      state.isInlineEditingText -> finishInlineEditWithAutoFit(state)
      state.multiSelectActive -> state.toggleMultiSelect()
      state.showQuickPositionBar -> state.showQuickPositionBar = false
      else -> dismissStudio()
    }
  }
  val replaceSelectedLayer: () -> Unit = { replaceSelectedStudioLayer(state, imagePickerLauncher, onSystemPickerLaunching, onNotice, s) }
  Surface(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding().testTag("superficie_estudio_hoja"), color = MaterialTheme.colorScheme.background) {
      ProvideNextScanDisplayProfile(modifier = Modifier.fillMaxSize()) {
        val display = LocalNextScanDisplay.current
        val hPad = display.compactHorizontalPadding.coerceAtLeast(4.dp)
        val vGap = display.controlSpacing.coerceIn(4.dp, 8.dp)
        CompositionLocalProvider(LocalBackdropHazeState provides studioHazeState) {
          Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = hPad, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(vGap)) {
          DirectStudioTopBarsHost(
            documentName = document.displayName, detectedLineCount = detectedLines.size, detectedParagraphCount = detectedParagraphs.size,
            selectionMode = state.selectionMode, page = page, totalPages = document.pageCount,
            canUndo = state.history.canUndo, canRedo = state.history.canRedo, applicableCount = applicableLayers.size,
            isBusyApplying = state.isDownloadingFont || state.isApplying,
            showQuickGuideBanner = !state.guideDismissed && layers.isEmpty() && !state.multiSelectActive,
            multiSelectActive = state.multiSelectActive, multiSelectedCount = state.multiSelectedIds.size,
            allEditableSelected = editableLayerIds.isNotEmpty() && state.multiSelectedIds.containsAll(editableLayerIds),
            smartProfile = smartProfile, activeFont = state.selectedFont, activeFontSizePt = activeTextLayer?.fontSizePt ?: 11.5f,
            missingExternalFont = state.missingExternalFont, isDownloadingFont = state.isDownloadingFont,
            fontStatusNotice = state.fontStatusNotice, onDismiss = dismissStudio,
            onSelectMode = { selectStudioPageMode(state, it) }, onSelectAllPageText = { state.selectAllPageText(detectedLines, smartProfile) },
            onChangePage = { nextP ->
              autoSave.flushNow()
              state.switchPage(nextP)
            },
            onUndo = state::undoLayer, onRedo = state::redoLayer, onConfirmApply = { applyCurrentLayers(false, null) },
            onOpenQuickGuide = { state.showQuickGuideDialog = true },
            onDismissQuickGuideBanner = { state.guideDismissed = dismissComposerQuickGuide(context) },
            onToggleSelectAllLayers = { state.multiSelectedIds = if (state.multiSelectedIds.containsAll(editableLayerIds)) emptySet() else editableLayerIds },
            onDuplicateSelectedLayers = { duplicateMultiSelectedLayers(state) }, onDeleteSelectedLayers = { deleteMultiSelectedLayers(state) },
            onClearMultiSelect = { state.toggleMultiSelect() }, onDownloadMissingFont = triggerFontDownload,
            isInlineEditingText = state.isInlineEditingText, onDoneInlineEdit = { finishInlineEditWithAutoFit(state) },
            autoSaveState = autoSaveState, onRetryAutoSave = { autoSave.retryLastSave() },
            autoFocusZoomEnabled = state.autoFocusZoomEnabled, onToggleAutoFocusZoom = { state.autoFocusZoomEnabled = !state.autoFocusZoomEnabled },
            showDiagnosisBanner = state.showDiagnosisBanner, detectedImageCount = detectedImages.size, layerCount = editableLayerIds.size,
            onDismissDiagnosisBanner = { state.showDiagnosisBanner = false }, layersDrawerOpen = state.showLayersDrawer,
            onToggleDiagnosisBanner = { state.showDiagnosisBanner = !state.showDiagnosisBanner },
            onOpenLayersDrawer = { state.showLayersDrawer = !state.showLayersDrawer },
          )
          val resolveTextFontFamily: (PageComposerLayer.TextBox) -> androidx.compose.ui.text.font.FontFamily = { tb ->
            fontCatalog.loadComposeFontFamily(state.availableFonts.firstOrNull { it.id == tb.fontId } ?: state.selectedFont, tb.isBold)
          }
          Box(modifier = Modifier.weight(1f)) {
            DirectPageInteractiveCanvas(
              pageNumber = page, pageBmp = pageBmp, detectedLines = detectedLines,
              showLineGuides = state.selectionMode != PageSelectionMode.HIDDEN,
              layers = layers, selectedLayerId = state.selectedLayerId, pageHeightPt = estPageHeightPt,
              resolveTextFont = resolveTextFontFamily,
              resolveStampFont = { sb ->
                fontCatalog.loadComposeFontFamily(state.availableFonts.firstOrNull { it.id == sb.fontId } ?: state.selectedFont, true)
              },
              selectionMode = state.selectionMode, detectedParagraphs = detectedParagraphs,
              onSelectDetectedParagraph = { p ->
                insertDetectedPdfTextLayer(state, fontCatalog, p.fontFamily, p.familyClass, p.colorRgb) {
                  DirectStudioFontActions.buildParagraphTextLayer(p, it, state.effectiveCoverRgb)
                }
              },
              onSelectDetectedLine = { ln ->
                insertDetectedPdfTextLayer(state, fontCatalog, ln.fontFamily, ln.familyClass, ln.colorRgb) {
                  buildDetectedLineTextBox(null, ln, it, state.effectiveCoverRgb)
                }
              },
              onSelectLayer = { id ->
                if (id != state.editingTextLayerId) finishInlineEditWithAutoFit(state)
                if (id == null) state.showQuickPositionBar = false
                if (state.multiSelectActive && id != null) {
                  state.multiSelectedIds = if (id in state.multiSelectedIds) state.multiSelectedIds - id else state.multiSelectedIds + id
                  state.selectedLayerId = id
                } else {
                  state.selectedLayerId = id
                  (layers.firstOrNull { it.id == id } as? PageComposerLayer.TextBox)?.let { t ->
                    state.availableFonts.firstOrNull { it.id == t.fontId }?.let { state.selectedFont = it }
                  }
                }
              },
              onTapSelectedLayer = { l ->
                when {
                  state.multiSelectActive ->
                    state.multiSelectedIds = if (l.id in state.multiSelectedIds) state.multiSelectedIds - l.id else state.multiSelectedIds + l.id
                  l is PageComposerLayer.TextBox -> state.startInlineTextEdit(l.id)
                  l is PageComposerLayer.HighlightBox -> state.showQuickPositionBar = true
                  l is PageComposerLayer.ShapeBox || l is PageComposerLayer.StampBox -> state.showVectorStyleSheet = true
                }
              },
              floatingActions = floatingActions, multiSelectedIds = state.multiSelectedIds,
              onTransformSelectedLayer = { z, rot -> state.updateSelectedLayer(false) { applyTwoFingerTransformToLayer(it, z, rot) } },
              onMoveSelectedNorm = { dxN, dyN ->
                if (state.multiSelectActive && state.multiSelectedIds.size >= 2) {
                  state.commitLayers(moveLayersGroupNorm(layers, state.multiSelectedIds, dxN, dyN), state.selectedLayerId, false)
                } else state.updateSelectedLayer(false) { moveComposerLayerNorm(it, dxN, dyN) }
              },
              onResizeSelectedNorm = { dwN, dhN -> state.updateSelectedLayer(false) { resizeComposerLayerNorm(it, dwN, dhN) } },
              onSetSelectedBoundsNorm = { nx, ny, nw, nh -> state.updateSelectedLayer(false) { it.withBounds(nx, ny, nw, nh) } },
              onLongPressPageNorm = { nx, ny ->
                if (!tryStartRangeSelectionAtNormPoint(state, detectedLines, nx, ny)) {
                  createTextBoxAtNormPoint(state, nx, ny, smartProfile, isNewBlankDocument)
                }
              },
              activeRangeSelection = state.activeRangeSelection, onRangeSelectionChange = { state.activeRangeSelection = it },
              onEditRangeSelection = { sel -> applyOcrRangeEdit(state, fontCatalog, detectedLines, sel) },
              onReplaceRangeSelection = { sel -> applyOcrRangeReplaceFromClipboard(context, state, fontCatalog, detectedLines, sel, ::reportStudioNotice, s) },
              onEraseRangeSelection = { sel -> applyOcrRangeErase(state, detectedLines, sel) },
              onCopyRangeSelection = { sel -> copyOcrRangeText(context, detectedLines, layers, sel, ::reportStudioNotice, s) },
              onQuickBoldRangeSelection = { sel -> applyOcrRangeQuickStyle(state, fontCatalog, detectedLines, sel, forceBold = true) },
              onQuickColorRangeSelection = { sel, rgb -> applyOcrRangeQuickStyle(state, fontCatalog, detectedLines, sel, forceTextRgb = rgb) },
              onExpandRangeToParagraph = { sel -> expandRangeSelectionToParagraph(state, detectedLines, detectedParagraphs, sel) },
              onSelectAllRange = { selectAllLinesInRangeMode(state, detectedLines) },
              onExitRangeMode = { selectStudioPageMode(state, PageSelectionMode.PARAGRAPHS) },
              onRevealBottomDock = { state.showBottomDockInRange = true },
              detectedImages = detectedImages, hiddenLayerIds = state.hiddenLayerIds, onSelectDetectedImage = { state.pendingDetectedImage = it },
              onRotateLayerToDeg = { deg -> state.updateSelectedLayer(false) { rotateLayerToDegrees(it, deg) } },
              onBeginRotate = state::beginHistoryGesture, onEndRotate = state::commitHistoryGesture,
              pageHazeState = studioHazeState, modifier = Modifier.fillMaxSize(),
            )
            if (state.isInlineEditingText && selectedLayer is PageComposerLayer.TextBox) {
              ComposerFocusedTextCard(
                layer = selectedLayer, resolveTextFont = resolveTextFontFamily, inlineSelection = state.inlineTextSelection,
                onTextChange = { next -> updateInlineLayerText(state, selectedLayer.id, next) },
                onSelectionChange = { sel -> state.inlineTextSelection = sel },
                onExtractSelectionToBox = {
                  val msg = s.tr("Texto separado en una caja independiente.", "Text split into an independent box.")
                  if (extractInlineSelectionToNewTextBox(state)) reportStudioNotice(msg, false)
                },
                onDoneEditing = { finishInlineEditWithAutoFit(state) },
                onUpdateLayerStyle = { fn -> state.updateSelectedLayer(true) { l -> if (l is PageComposerLayer.TextBox) fn(l) else l } },
              )
            }
          }
          DirectStudioBottomAreaHost(
            showVectorStyleSheet = state.showVectorStyleSheet, showStyleSheet = state.showStyleSheet,
            selectedLayer = selectedLayer, activeTextLayer = activeTextLayer,
            availableFonts = state.availableFonts, selectedFont = state.selectedFont,
            detectedInkRgb = state.detectedInkRgb, useSampledPaper = state.useSampledPaper,
            canAddBlankPage = onInsertBlankPageAt != null || onAddBlankPage != null,
            editableLayerCount = editableLayerIds.size, multiSelectActive = state.multiSelectActive,
            onUpdateShape = { u -> state.commitLayers(layers.map { if (it.id == u.id) u else it }, u.id, false) },
            onUpdateStamp = { u -> state.commitLayers(layers.map { if (it.id == u.id) u else it }, u.id, false) },
            onDismissVectorStyle = { state.showVectorStyleSheet = false },
            onSelectFontDescriptor = selectFontInSheet,
            onUpdateTextBox = { r, fn ->
              state.userManuallyPickedStyle = true
              state.updateSelectedLayer(r) { l -> if (l is PageComposerLayer.TextBox) fn(l) else l }
            },
            onOpenAddFontDialog = {
              state.showStyleSheet = false
              state.showAddFontDialog = true
            },
            onToggleUseSampledPaper = { on ->
              state.useSampledPaper = on
              state.updateSelectedLayer(true) { l -> if (l is PageComposerLayer.TextBox) l.copy(coverRgb = state.effectiveCoverRgb) else l }
            },
            onApplyBoxPreset = { pw, ph -> state.updateSelectedLayer(true) { computePresetLayerBounds(it, pw, ph) } },
            onDismissStyleSheet = { state.showStyleSheet = false },
            onAddText = { addAdaptedTextLayerToStudio(state, smartProfile, isNewBlankDocument) },
            onAddImage = { launchComposerGalleryPicker(imagePickerLauncher, onSystemPickerLaunching, onNotice, s) },
            onAddSignature = { state.showSignaturePad = true }, onAddShapeOrStamp = { state.showShapesSheet = true },
            onAddHighlight = { addHighlightLayerToStudio(state) }, onAddBlankPage = { state.showInsertPageDialog = true },
            onOpenTextBubble = floatingActions.onEditText, onOpenStylePanel = floatingActions.onOpenStyle,
            onToggleMultiSelect = state::toggleMultiSelect, isInlineEditingText = state.isInlineEditingText,
            canSplitIntoPages = onApplyAutoPaginatedText != null,
            onSplitIntoPages = { plan -> dispatchInlineAutoSplit(scope, state, page, fontCatalog, plan.chunks, onApplyAutoPaginatedText) },
            onDoneInlineEdit = { finishInlineEditWithAutoFit(state) }, showQuickPositionBar = state.showQuickPositionBar,
            hasCopiedStyle = state.copiedTextStyle != null, onNudgeSelected = { dx, dy, rec -> nudgeSelectedLayer(state, dx, dy, rec) },
            onBeginNudgeGesture = state::beginHistoryGesture, onEndNudgeGesture = state::commitHistoryGesture,
            onAlignSelectedOnPage = { alignSelectedLayerOnPage(state, it) },
            onUpdateHighlight = { hi -> state.commitLayers(layers.map { if (it.id == hi.id) hi else it }, hi.id, true) },
            onCopyStyle = { if (state.copyActiveTextStyle()) reportStudioNotice(s.tr("Estilo copiado.", "Style copied."), false) },
            onPasteStyle = { if (state.pasteStyleToSelectedText()) reportStudioNotice(s.tr("Estilo pegado.", "Style pasted."), false) },
            onDismissQuickPosition = { state.showQuickPositionBar = false },
            detectedLines = detectedLines, allPageLayers = layers, pageHeightPt = estPageHeightPt,
            onSplitWithReflow = { ch, p -> dispatchInlineAutoSplit(scope, state, page, fontCatalog, ch, onApplyAutoPaginatedText, p) },
            onNotice = ::reportStudioNotice, selectionMode = state.selectionMode,
            showBottomDockInRange = state.showBottomDockInRange, layersDrawerOpen = state.showLayersDrawer,
            onOpenLayersDrawer = { state.showLayersDrawer = !state.showLayersDrawer },
            onRotateSelectedToDeg = { deg -> state.updateSelectedLayer(true) { rotateLayerToDegrees(it, deg) } },
            onToggleSelectedImageKeepRatio = { state.updateSelectedLayer(true) { toggleImageKeepAspectRatio(it) } },
            inlineTextSelection = state.inlineTextSelection, floatingActions = floatingActions,
            onClearSelection = { state.selectedLayerId = null }, onReplaceSelected = replaceSelectedLayer,
          )
        }
        val dockHiddenInRange = state.selectionMode == PageSelectionMode.RANGE && !state.showBottomDockInRange && !state.isInlineEditingText
        val snackbarBottom = if (dockHiddenInRange) 16.dp else if (state.isInlineEditingText) 78.dp else 68.dp
        DirectStudioSideOverlaysHost(
          state, pageBmp, detectedLines.size, detectedImages, document.pageCount, autoSave, studioSnackbarHost,
          imagePickerLauncher, onInsertBlankPageAt, onAddBlankPage, onSystemPickerLaunching, ::reportStudioNotice,
          scope, s, Modifier.align(Alignment.CenterEnd).padding(top = 66.dp, bottom = 74.dp),
        )
        AutoSaveSavedToastHost(autoSaveState, Modifier.align(Alignment.TopCenter).padding(top = 58.dp))
        SnackbarHost(studioSnackbarHost, Modifier.align(Alignment.BottomCenter).padding(bottom = snackbarBottom).testTag("snackbar_compositor_visual"))
          }
        }
      }
  }
  if (state.showQuickGuideDialog) {
    ComposerQuickGuideDialog {
      state.showQuickGuideDialog = false
      state.guideDismissed = dismissComposerQuickGuide(context)
    }
  }
  DirectStudioOverlaysBridge(
    document, page, state, thumbnailLoader, fontCatalog, savedSignaturePng, smartProfile, imagePickerLauncher,
    importFontLauncher, triggerFontDownload, onSystemPickerLaunching, onNotice, onApplyAutoPaginatedText, scope, s,
  )
}
