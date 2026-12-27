package com.nextscan.app.ui.screens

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.ui.components.AppendPagesDialog
import com.nextscan.app.ui.components.CleanEditablePageTile
import com.nextscan.app.ui.components.EditorFloatingActionBar
import com.nextscan.app.ui.components.EditorMinimalHeader
import com.nextscan.app.ui.components.PdfHighlightDialog
import com.nextscan.app.ui.components.PdfRangeDialog
import com.nextscan.app.ui.components.PdfTextAnnotateDialog
import com.nextscan.app.ui.components.PdfWatermarkDialog
import com.nextscan.app.ui.components.SignaturePadDialog
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassCard
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Editor estructural de PDFs (*Content-First*): cabecera limpia con botón único Guardar + menú de
 * herramientas, cuadrícula de hojas sin controles repetidos y una sola barra contextual flotante
 * en cristal sutil abajo para operar sobre la hoja seleccionada.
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
  modifier: Modifier = Modifier,
) {
  var selectedUid by remember(document?.id) { mutableStateOf(pages.firstOrNull()?.uid) }
  var showRangeDialog by remember { mutableStateOf(false) }
  var showAppendDialog by remember { mutableStateOf(false) }
  var showSignatureDialog by remember { mutableStateOf(false) }
  var showTextDialog by remember { mutableStateOf(false) }
  var showHighlightDialog by remember { mutableStateOf(false) }
  var showWatermarkDialog by remember { mutableStateOf(false) }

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

  LaunchedEffect(glassTier) {
    editorHazeState.blurEnabled = (glassTier == GlassTier.REAL)
  }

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
        val isSelected = page.uid == selectedPage?.uid
        CleanEditablePageTile(
          document = document,
          index = idx,
          page = page,
          isSelected = isSelected,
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
      onSaveEdited = onSaveEdited,
      onOpenRange = { showRangeDialog = true },
      onOpenAppend = { showAppendDialog = true },
      onOpenSignature = { showSignatureDialog = true },
      onOpenTextAnnotate = { showTextDialog = true },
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
      hazeState = activeEditorHaze,
      modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { headerHeightPx = it.height },
    )

    if (selectedPage != null) {
      EditorFloatingActionBar(
        canMoveUp = selectedIdx > 0,
        canMoveDown = selectedIdx < pages.size - 1,
        canDelete = pages.size > 1,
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
    PdfRangeDialog(
      totalPages = document.pageCount,
      onDismiss = { showRangeDialog = false },
      onConfirmRange = { from, to ->
        showRangeDialog = false
        onExtractRange(from, to)
      },
    )
  }

  if (showAppendDialog) {
    AppendPagesDialog(
      hasScannedBatch = hasScannedBatch,
      onDismiss = { showAppendDialog = false },
      onAppendImageWithConfig = { scale, keepOrig ->
        showAppendDialog = false
        onAppendImageWithConfig(scale, keepOrig)
      },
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
      onConfirmStamp = { pngBytes, placement ->
        showSignatureDialog = false
        onStampSignature(pngBytes, placement)
      },
    )
  }

  if (showTextDialog) {
    PdfTextAnnotateDialog(
      document = document,
      initialPage1Based = selectedPage?.sourcePage1Based ?: 1,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { showTextDialog = false },
      onConfirm = { ann ->
        showTextDialog = false
        onAddTextAnnotation(ann)
      },
    )
  }

  if (showHighlightDialog) {
    PdfHighlightDialog(
      document = document,
      initialPage1Based = selectedPage?.sourcePage1Based ?: 1,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { showHighlightDialog = false },
      onConfirmBatch = { list ->
        showHighlightDialog = false
        onAddHighlightsBatch(list)
      },
    )
  }

  if (showWatermarkDialog) {
    PdfWatermarkDialog(
      onDismiss = { showWatermarkDialog = false },
      onConfirm = { label ->
        showWatermarkDialog = false
        onAddWatermark(label)
      },
    )
  }
}
