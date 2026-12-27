package com.nextscan.app.ui.screens

import android.net.Uri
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
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.ui.components.AppendPagesDialog
import com.nextscan.app.ui.components.CleanEditablePageTile
import com.nextscan.app.ui.components.DirectPageStudioDialog
import com.nextscan.app.ui.components.EditorFloatingActionBar
import com.nextscan.app.ui.components.EditorMinimalHeader
import com.nextscan.app.ui.components.PdfHighlightDialog
import com.nextscan.app.ui.components.PdfImageOverlayDialog
import com.nextscan.app.ui.components.PdfRangeDialog
import com.nextscan.app.ui.components.PdfTextAnnotateDialog
import com.nextscan.app.ui.components.PdfWatermarkDialog
import com.nextscan.app.ui.components.SaveOrExportDraftBottomSheet
import com.nextscan.app.ui.components.SignaturePadDialog
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassCard
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Editor estructural y directo de PDFs (*Content-First*, `v1.11.0`): cuadrícula limpia, barra
 * contextual con acceso en 1 toque al **Estudio Directo sobre la Página (*Tap-to-Edit* + Corrector
 * elástico)** y estampado libre de imágenes redimensionables.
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
  onCommitDraftOverwrite: () -> Unit = onSaveEdited,
  onCommitDraftAsCopy: (String) -> Unit = { onSaveEdited() },
  onShareCurrentPdf: (PdfDocumentEntry) -> Unit = {},
  onOpenUniversalConverter: (PdfDocumentEntry) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val effectiveFontCatalog = remember(fontCatalog, context) { fontCatalog ?: PdfFontCatalogManager(context) }
  val effectiveFontGateway = remember(fontGateway, effectiveFontCatalog) { fontGateway ?: SecureGoogleFontGateway(effectiveFontCatalog) }

  var selectedUid by remember(document?.id) { mutableStateOf(pages.firstOrNull()?.uid) }
  var showRangeDialog by remember { mutableStateOf(false) }
  var showAppendDialog by remember { mutableStateOf(false) }
  var showSignatureDialog by remember { mutableStateOf(false) }
  var showDirectStudio by remember { mutableStateOf(false) }
  var showHighlightDialog by remember { mutableStateOf(false) }
  var showWatermarkDialog by remember { mutableStateOf(false) }
  var showSaveOrExportSheet by remember { mutableStateOf(false) }
  var overlayImageUri by remember { mutableStateOf<Uri?>(null) }

  val pickOverlayImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) overlayImageUri = uri
  }
  val pickOverlayImageFallback = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) overlayImageUri = uri
  }
  val launchOverlayImagePicker: () -> Unit = {
    onSystemPickerLaunching()
    runCatching { pickOverlayImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
      .recoverCatching { pickOverlayImageFallback.launch("image/*") }
      .onFailure { onReportNotice("No se pudo abrir la galería de imágenes.", true) }
  }

  LaunchedEffect(pages) {
    if (selectedUid == null || pages.none { it.uid == selectedUid }) {
      selectedUid = pages.firstOrNull()?.uid
    }
  }

  if (document == null) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Elige un PDF para editar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(
            text = "Abre cualquier documento desde «Documentos» y elige «Editar PDF».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(onClick = onGoToLibrary) { Text("Ir a Documentos") }
        }
      }
    }
    return
  }

  val selectedIdx = pages.indexOfFirst { it.uid == selectedUid }.takeIf { it >= 0 } ?: 0
  val selectedPage = pages.getOrNull(selectedIdx)
  val glassTier = LocalGlassTier.current
  val editorHazeState = rememberHazeState(blurEnabled = glassTier == GlassTier.REAL)
  val activeEditorHaze = if (glassTier == GlassTier.REAL) editorHazeState else null
  var headerHeightPx by remember { mutableIntStateOf(0) }
  val headerTopPadding = with(LocalDensity.current) { headerHeightPx.toDp() }.coerceAtLeast(66.dp) + 8.dp

  LaunchedEffect(glassTier) { editorHazeState.blurEnabled = (glassTier == GlassTier.REAL) }

  Box(modifier = modifier.fillMaxSize()) {
    LazyVerticalGrid(
      columns = if (isWideLayout) GridCells.Adaptive(minSize = 172.dp) else GridCells.Fixed(2),
      modifier =
        Modifier
          .fillMaxSize()
          .then(if (glassTier == GlassTier.REAL) Modifier.hazeSource(state = editorHazeState) else Modifier)
          .padding(horizontal = 16.dp)
          .testTag("editor_pages_grid"),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      contentPadding = PaddingValues(top = headerTopPadding, bottom = 96.dp),
    ) {
      itemsIndexed(pages, key = { _, p -> p.uid }) { idx, page ->
        CleanEditablePageTile(
          document = document,
          index = idx,
          page = page,
          isSelected = page.uid == selectedPage?.uid,
          thumbnailLoader = thumbnailLoader,
          onSelect = { selectedUid = page.uid },
          onOpenInViewer = { onOpenPageInViewer(page.sourcePage1Based - 1, page.extraRotationDeg) },
          modifier = Modifier.animateItem(),
        )
      }
    }

    EditorMinimalHeader(
      document = document,
      activePageCount = pages.size,
      isBusy = isBusy,
      onBack = onGoToLibrary,
      onSaveEdited = {
        if (useWorkingDraftSheet) showSaveOrExportSheet = true else onSaveEdited()
      },
      onOpenRange = { showRangeDialog = true },
      onOpenAppend = { showAppendDialog = true },
      onOpenSignature = { showSignatureDialog = true },
      onOpenTextAnnotate = { showDirectStudio = true },
      onOpenHighlight = { showHighlightDialog = true },
      onOpenWatermark = { showWatermarkDialog = true },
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
      hazeState = activeEditorHaze,
      modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { headerHeightPx = it.height },
    )

    if (selectedPage != null) {
      EditorFloatingActionBar(
        canMoveUp = selectedIdx > 0,
        canMoveDown = selectedIdx < pages.size - 1,
        canDelete = pages.size > 1,
        onOpenDirectStudio = { showDirectStudio = true },
        onOpenViewer = { onOpenPageInViewer(selectedPage.sourcePage1Based - 1, selectedPage.extraRotationDeg) },
        onMoveUp = { onMovePage(selectedIdx, -1) },
        onMoveDown = { onMovePage(selectedIdx, 1) },
        onRotate = { onRotatePage(selectedPage.uid) },
        onDuplicate = { onDuplicatePage(selectedPage.uid) },
        onDelete = { onRemovePage(selectedPage.uid) },
        hazeState = activeEditorHaze,
        modifier = Modifier.align(Alignment.BottomCenter),
      )
    }
  }

  if (showRangeDialog) {
    PdfRangeDialog(document.pageCount, onDismiss = { showRangeDialog = false }) { from, to ->
      showRangeDialog = false; onExtractRange(from, to)
    }
  }
  if (showAppendDialog) {
    AppendPagesDialog(
      hasScannedBatch = hasScannedBatch,
      onDismiss = { showAppendDialog = false },
      onAppendImageWithConfig = { scale, keepOrig -> showAppendDialog = false; onAppendImageWithConfig(scale, keepOrig) },
      onAppendExternalPdf = { showAppendDialog = false; onAppendExternalPdf() },
      onAppendBlankPage = { showAppendDialog = false; onAppendBlankPage() },
      onAppendScanBatch = { showAppendDialog = false; onAppendScanBatch() },
    )
  }
  if (showSignatureDialog) {
    SignaturePadDialog(
      document = document,
      savedSignaturePng = savedSignaturePng,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { showSignatureDialog = false },
      onSystemPickerLaunching = onSystemPickerLaunching,
      onConfirmStamp = { pngBytes, placement -> showSignatureDialog = false; onStampSignature(pngBytes, placement) },
    )
  }
  if (showDirectStudio) {
    if (onApplyRichTextBox != null) {
      DirectPageStudioDialog(
        document = document,
        initialPage1Based = selectedPage?.sourcePage1Based ?: 1,
        thumbnailLoader = thumbnailLoader,
        fontCatalog = effectiveFontCatalog,
        fontGateway = effectiveFontGateway,
        layoutAnalyzer = layoutAnalyzer,
        onSystemPickerLaunching = onSystemPickerLaunching,
        onNotice = onReportNotice,
        onDismiss = { showDirectStudio = false },
        onConfirm = { spec -> showDirectStudio = false; onApplyRichTextBox(spec) },
      )
    } else {
      PdfTextAnnotateDialog(
        document = document,
        initialPage1Based = selectedPage?.sourcePage1Based ?: 1,
        thumbnailLoader = thumbnailLoader,
        onDismiss = { showDirectStudio = false },
        onConfirm = { ann -> showDirectStudio = false; onAddTextAnnotation(ann) },
      )
    }
  }
  overlayImageUri?.let { activeUri ->
    PdfImageOverlayDialog(
      document = document,
      imageUri = activeUri,
      initialPage1Based = selectedPage?.sourcePage1Based ?: 1,
      thumbnailLoader = thumbnailLoader,
      onPickAnotherImage = launchOverlayImagePicker,
      onDismiss = { overlayImageUri = null },
      onConfirm = { uri, spec -> overlayImageUri = null; onStampImageOverlay(uri, spec) },
    )
  }
  if (showHighlightDialog) {
    PdfHighlightDialog(
      document = document,
      initialPage1Based = selectedPage?.sourcePage1Based ?: 1,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { showHighlightDialog = false },
      onConfirmBatch = { list -> showHighlightDialog = false; onAddHighlightsBatch(list) },
    )
  }
  if (showWatermarkDialog) {
    PdfWatermarkDialog(onDismiss = { showWatermarkDialog = false }) { label ->
      showWatermarkDialog = false; onAddWatermark(label)
    }
  }
  if (showSaveOrExportSheet) {
    SaveOrExportDraftBottomSheet(
      documentDisplayName = document.displayName,
      onDismiss = { showSaveOrExportSheet = false },
      onOverwriteOriginal = onCommitDraftOverwrite,
      onSaveAsNewCopy = onCommitDraftAsCopy,
      onShareCurrentPdf = { onShareCurrentPdf(document) },
      onOpenConverter = { onOpenUniversalConverter(document) },
    )
  }
}
