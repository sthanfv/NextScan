package com.nextscan.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.ui.components.CleanEditablePageTile
import com.nextscan.app.ui.components.EditorBatchFloatingBar
import com.nextscan.app.ui.components.EditorFloatingActionBar
import com.nextscan.app.ui.components.EditorMinimalHeader
import com.nextscan.app.ui.components.EditorMultiSelectHeader
import com.nextscan.app.ui.components.PdfEditorDialogVisibility
import com.nextscan.app.ui.components.PdfEditorDialogsHost
import com.nextscan.app.ui.components.editorGridDragReorder
import com.nextscan.app.ui.components.rememberEditorGridDragState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassCard
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Editor estructural y directo de PDFs (*Content-First*, `v1.15.0`): cuadrícula interactiva con
 * reordenamiento por pulsación larga y arrastre (*drag-and-drop*), selección múltiple con acciones
 * por lote (Rotar, Duplicar, Extraer no contiguas y Borrar) y Compositor Visual vectorial.
 */
@Composable
fun PdfEditorScreen(
  document: PdfDocumentEntry?,
  pages: List<EditablePdfPage>,
  isBusy: Boolean,
  hasScannedBatch: Boolean,
  savedSignaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
  onGoToLibrary: () -> Unit,
  onOpenPageInViewer: (Int, Int) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRotatePage: (String) -> Unit,
  onDuplicatePage: (String) -> Unit,
  onRemovePage: (String) -> Unit,
  onSaveEdited: () -> Unit,
  onExtractRange: (Int, Int) -> Unit,
  onAppendExternalPdf: () -> Unit,
  onAppendScanBatch: () -> Unit,
  onAppendBlankPage: () -> Unit = {},
  onInsertBlankPageAt: ((BlankPageInsertPosition, Int, (Result<PdfDocumentEntry>) -> Unit) -> Unit)? = null,
  onAppendImageWithConfig: (Float, Boolean) -> Unit = { _, _ -> },
  onStampSignature: (ByteArray, PdfSignaturePlacement) -> Unit,
  onAddTextAnnotation: (PdfTextAnnotation) -> Unit,
  onApplyRichTextBox: ((PdfRichTextBoxSpec) -> Unit)? = null,
  onStampImageOverlay: (Uri, PdfImageOverlaySpec) -> Unit = { _, _ -> },
  onAddHighlightsBatch: (List<PdfHighlightPlacement>) -> Unit,
  onAddWatermark: (String) -> Unit,
  onAddPageNumbers: () -> Unit,
  onExportImages: (PdfDocumentEntry) -> Unit,
  onPrintPdf: (PdfDocumentEntry) -> Unit,
  onStripMetadata: () -> Unit,
  canUndo: Boolean = false,
  canRedo: Boolean = false,
  onUndo: () -> Unit = {},
  onRedo: () -> Unit = {},
  onCompressPdf: () -> Unit = {},
  onExtractOcr: (Int) -> Unit = {},
  onSystemPickerLaunching: () -> Unit = {},
  fontCatalog: PdfFontCatalogManager? = null,
  fontGateway: SecureGoogleFontGateway? = null,
  layoutAnalyzer: PageLayoutAnalyzer? = null,
  onReportNotice: (String, Boolean) -> Unit = { _, _ -> },
  useWorkingDraftSheet: Boolean = false,
  isNewDocument: Boolean = false,
  hasPendingChanges: Boolean = false,
  autoOpenPageComposer: Boolean = false,
  onConsumeAutoOpenComposer: () -> Unit = {},
  onApplyPageComposition: ((PageCompositionBatch) -> Unit)? = null,
  onApplyAutoPaginatedText: ((AutoPaginatedTextBatch) -> Unit)? = null,
  onCommitDraftOverwrite: () -> Unit = onSaveEdited,
  onCommitDraftAsCopy: (String) -> Unit = { onSaveEdited() },
  onDiscardSession: () -> Unit = onGoToLibrary,
  onShareCurrentPdf: (PdfDocumentEntry) -> Unit = {},
  onOpenUniversalConverter: (PdfDocumentEntry) -> Unit = {},
  onReorderPage: (Int, Int) -> Unit = { _, _ -> },
  onRotatePagesBatch: (Set<String>) -> Unit = {},
  onDuplicatePagesBatch: (Set<String>) -> Unit = {},
  onRemovePagesBatch: (Set<String>) -> Unit = {},
  onExtractSelectedPages: (Set<String>) -> Unit = {},
  onMakeSearchableOcr: () -> Unit = {},
  onRequestDestructiveRedaction: (Int) -> Unit = {}, onProtectPdfWithPassword: (PdfDocumentEntry) -> Unit = {},
  onOpenAdvancedTools: () -> Unit = {}, modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val context = LocalContext.current
  val effectiveFontCatalog = remember(fontCatalog, context) { fontCatalog ?: PdfFontCatalogManager(context) }
  val effectiveFontGateway = remember(fontGateway, effectiveFontCatalog) { fontGateway ?: SecureGoogleFontGateway(effectiveFontCatalog) }

  var selectedUid by remember(document?.id) { mutableStateOf(pages.firstOrNull()?.uid) }
  var isMultiSelectMode by remember(document?.id) { mutableStateOf(false) }
  var selectedMultiOrder by remember(document?.id) { mutableStateOf<List<String>>(emptyList()) }
  var dialogs by remember { mutableStateOf(PdfEditorDialogVisibility()) }

  val pickOverlayImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) dialogs = dialogs.copy(overlayImageUri = uri)
  }
  val pickOverlayImageFallback = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) dialogs = dialogs.copy(overlayImageUri = uri)
  }
  val launchOverlayImagePicker: () -> Unit = {
    onSystemPickerLaunching()
    runCatching { pickOverlayImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
      .recoverCatching { pickOverlayImageFallback.launch("image/*") }
      .onFailure { onReportNotice(s.tr("No se pudo abrir la galería de imágenes.", "Could not open image gallery."), true) }
  }

  LaunchedEffect(autoOpenPageComposer, document?.id) {
    if (autoOpenPageComposer && document != null) {
      dialogs = dialogs.copy(showDirectStudio = true)
      onConsumeAutoOpenComposer()
    }
  }
  LaunchedEffect(pages) {
    val validUids = pages.map { it.uid }.toSet()
    if (selectedUid == null || selectedUid !in validUids) selectedUid = pages.firstOrNull()?.uid
    val pruned = selectedMultiOrder.filter { it in validUids }
    if (pruned.size != selectedMultiOrder.size) selectedMultiOrder = pruned
    if (pages.size <= 1 && isMultiSelectMode) {
      isMultiSelectMode = false
      selectedMultiOrder = emptyList()
    }
  }

  val exitMultiSelect: () -> Unit = {
    isMultiSelectMode = false
    selectedMultiOrder = emptyList()
  }
  val requestNavigateBack: () -> Unit = {
    when {
      isMultiSelectMode -> exitMultiSelect()
      document != null && hasPendingChanges -> dialogs = dialogs.copy(showExitGuardDialog = true)
      else -> onGoToLibrary()
    }
  }

  BackHandler(enabled = !dialogs.showDirectStudio && isMultiSelectMode) { exitMultiSelect() }
  BackHandler(enabled = !dialogs.showDirectStudio && !isMultiSelectMode && document != null && hasPendingChanges) {
    dialogs = dialogs.copy(showExitGuardDialog = true)
  }

  if (document == null) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(s.tr("Elige un PDF para editar", "Choose a PDF to edit"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(
            text = s.tr("Abre cualquier documento desde «Documentos» y elige «Editar PDF».", "Open any document from \"Documents\" and select \"Edit PDF\"."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(onClick = onGoToLibrary) { Text(s.tr("Ir a Documentos", "Go to Documents")) }
        }
      }
    }
    return
  }

  val gridState = rememberLazyGridState()
  val dragState = rememberEditorGridDragState(gridState = gridState, onCommitReorder = onReorderPage)
  val displayedPages = dragState.displayedPages(pages)

  val selectedIdx = pages.indexOfFirst { it.uid == selectedUid }.takeIf { it >= 0 } ?: 0
  val selectedPage = pages.getOrNull(selectedIdx)
  val glassTier = LocalGlassTier.current
  val editorHazeState = rememberHazeState(blurEnabled = glassTier == GlassTier.REAL)
  val activeEditorHaze = if (glassTier == GlassTier.REAL) editorHazeState else null
  var headerHeightPx by remember { mutableIntStateOf(0) }
  val headerTopPadding = with(LocalDensity.current) { headerHeightPx.toDp() }.coerceAtLeast(66.dp) + 8.dp

  val isDirectStudioOpen = dialogs.showDirectStudio && (onApplyRichTextBox != null || onApplyPageComposition != null)
  LaunchedEffect(glassTier) { editorHazeState.blurEnabled = (glassTier == GlassTier.REAL) }

  if (!isDirectStudioOpen) Box(modifier = modifier.fillMaxSize()) {
    LazyVerticalGrid(
      state = gridState,
      columns = if (isWideLayout) GridCells.Adaptive(minSize = 172.dp) else GridCells.Fixed(2),
      modifier =
        Modifier
          .fillMaxSize()
          .then(if (glassTier == GlassTier.REAL) Modifier.hazeSource(state = editorHazeState) else Modifier)
          .editorGridDragReorder(dragState = dragState, pages = pages, enabled = !isMultiSelectMode && !isBusy && pages.size > 1)
          .padding(horizontal = 16.dp)
          .testTag("editor_pages_grid"),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      contentPadding = PaddingValues(top = headerTopPadding, bottom = 96.dp),
    ) {
      itemsIndexed(displayedPages, key = { _, p -> p.uid }) { idx, page ->
        val isBeingDragged = dragState.draggedUid == page.uid
        val selOrderIdx = selectedMultiOrder.indexOf(page.uid)
        CleanEditablePageTile(
          document = document,
          index = idx,
          page = page,
          isSelected = page.uid == selectedPage?.uid,
          thumbnailLoader = thumbnailLoader,
          onSelect = {
            if (isMultiSelectMode) {
              selectedMultiOrder =
                if (page.uid in selectedMultiOrder) selectedMultiOrder - page.uid
                else selectedMultiOrder + page.uid
            } else {
              selectedUid = page.uid
            }
          },
          onOpenInViewer = { onOpenPageInViewer(page.sourcePage1Based - 1, page.extraRotationDeg) },
          isMultiSelectMode = isMultiSelectMode,
          selectionNumber = if (selOrderIdx >= 0) selOrderIdx + 1 else null,
          isDragging = isBeingDragged,
          dragOffset = if (isBeingDragged) dragState.dragOffset else Offset.Zero,
          modifier = if (isBeingDragged) Modifier else Modifier.animateItem(),
        )
      }
    }

    if (isMultiSelectMode) {
      EditorMultiSelectHeader(
        selectedCount = selectedMultiOrder.size,
        totalCount = pages.size,
        isBusy = isBusy,
        onExitMultiSelect = exitMultiSelect,
        onToggleSelectAll = {
          selectedMultiOrder = if (selectedMultiOrder.size >= pages.size) emptyList() else pages.map { it.uid }
        },
        hazeState = activeEditorHaze,
        modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { headerHeightPx = it.height },
      )
      EditorBatchFloatingBar(
        selectedCount = selectedMultiOrder.size,
        totalCount = pages.size,
        isBusy = isBusy,
        onRotateBatch = { onRotatePagesBatch(selectedMultiOrder.toSet()) },
        onDuplicateBatch = {
          val target = selectedMultiOrder.toSet()
          exitMultiSelect()
          onDuplicatePagesBatch(target)
        },
        onExtractSelected = {
          val target = selectedMultiOrder.toSet()
          exitMultiSelect()
          onExtractSelectedPages(target)
        },
        onDeleteBatch = {
          val target = selectedMultiOrder.toSet()
          exitMultiSelect()
          onRemovePagesBatch(target)
        },
        hazeState = activeEditorHaze,
        modifier = Modifier.align(Alignment.BottomCenter),
      )
    } else {
      EditorMinimalHeader(
        document = document,
        activePageCount = pages.size,
        isBusy = isBusy,
        onBack = requestNavigateBack,
        onSaveEdited = { if (useWorkingDraftSheet) dialogs = dialogs.copy(showSaveOrExportSheet = true) else onSaveEdited() },
        onOpenRange = { dialogs = dialogs.copy(showRangeDialog = true) },
        onOpenAppend = { dialogs = dialogs.copy(showAppendDialog = true) },
        onOpenSignature = { dialogs = dialogs.copy(showSignatureDialog = true) },
        onOpenTextAnnotate = { dialogs = dialogs.copy(showDirectStudio = true) },
        onOpenHighlight = { dialogs = dialogs.copy(showHighlightDialog = true) },
        onOpenWatermark = { dialogs = dialogs.copy(showWatermarkDialog = true) },
        onAddPageNumbers = onAddPageNumbers,
        onExportImages = { onExportImages(document) },
        onPrintPdf = { onPrintPdf(document) },
        onStripMetadata = onStripMetadata,
        canUndo = canUndo,
        canRedo = canRedo,
        onUndo = onUndo,
        onRedo = onRedo,
        onCompressPdf = onCompressPdf,
        onExtractOcr = { onExtractOcr((selectedPage?.sourcePage1Based ?: 1) - 1) },
        onOpenImageOverlay = launchOverlayImagePicker,
        onOpenUniversalConverter = { onOpenUniversalConverter(document) },
        onMakeSearchableOcr = onMakeSearchableOcr,
        onOpenDestructiveRedaction = { onRequestDestructiveRedaction(selectedPage?.sourcePage1Based ?: 1) },
        onOpenProtectPdfPassword = { onProtectPdfWithPassword(document) },
        onToggleMultiSelect = {
          isMultiSelectMode = true
          selectedMultiOrder = listOfNotNull(selectedPage?.uid)
        },
        onOpenAdvancedTools = onOpenAdvancedTools,
        hazeState = activeEditorHaze,
        modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { headerHeightPx = it.height },
      )

      if (selectedPage != null) {
        EditorFloatingActionBar(
          canMoveUp = selectedIdx > 0,
          canMoveDown = selectedIdx < pages.size - 1,
          canDelete = pages.size > 1,
          onOpenDirectStudio = { dialogs = dialogs.copy(showDirectStudio = true) },
          onOpenViewer = { onOpenPageInViewer(selectedPage.sourcePage1Based - 1, selectedPage.extraRotationDeg) },
          onMoveUp = { onMovePage(selectedIdx, -1) },
          onMoveDown = { onMovePage(selectedIdx, 1) },
          onRotate = { onRotatePage(selectedPage.uid) },
          onDuplicate = { onDuplicatePage(selectedPage.uid) },
          onDelete = { onRemovePage(selectedPage.uid) },
          onExtractOcr = { onExtractOcr(selectedPage.sourcePage1Based - 1) },
          hazeState = activeEditorHaze,
          modifier = Modifier.align(Alignment.BottomCenter),
        )
      }
    }
  }

  PdfEditorDialogsHost(
    document = document, initialPage1Based = selectedPage?.sourcePage1Based ?: 1, hasScannedBatch = hasScannedBatch,
    savedSignaturePng = savedSignaturePng, thumbnailLoader = thumbnailLoader, fontCatalog = effectiveFontCatalog,
    fontGateway = effectiveFontGateway, layoutAnalyzer = layoutAnalyzer, useWorkingDraftSheet = useWorkingDraftSheet,
    isNewDocument = isNewDocument, visibility = dialogs, onVisibilityChange = { dialogs = it },
    onSystemPickerLaunching = onSystemPickerLaunching, onLaunchOverlayImagePicker = launchOverlayImagePicker,
    onReportNotice = onReportNotice, onExtractRange = onExtractRange, onAppendImageWithConfig = onAppendImageWithConfig,
    onAppendExternalPdf = onAppendExternalPdf, onAppendBlankPage = onAppendBlankPage,
    onInsertBlankPageAt = onInsertBlankPageAt, onAppendScanBatch = onAppendScanBatch,
    onStampSignature = onStampSignature, onAddTextAnnotation = onAddTextAnnotation,
    onApplyRichTextBox = onApplyRichTextBox, onApplyPageComposition = onApplyPageComposition,
    onApplyAutoPaginatedText = onApplyAutoPaginatedText, onStampImageOverlay = onStampImageOverlay,
    onAddHighlightsBatch = onAddHighlightsBatch, onAddWatermark = onAddWatermark, onSaveEdited = onSaveEdited,
    onCommitDraftOverwrite = onCommitDraftOverwrite, onCommitDraftAsCopy = onCommitDraftAsCopy,
    onDiscardSession = onDiscardSession, onGoToLibrary = onGoToLibrary,
    onShareCurrentPdf = onShareCurrentPdf, onOpenUniversalConverter = onOpenUniversalConverter,
  )
}
