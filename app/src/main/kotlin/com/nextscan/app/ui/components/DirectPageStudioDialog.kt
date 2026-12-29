package com.nextscan.app.ui.components
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.DocumentSmartDiagnosis
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.ocr.PageParagraphGrouper
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import kotlinx.coroutines.launch
/** Compositor Visual Multi-Capa y Estudio Directo de Página (`v2.3.3`). */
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
  onAddBlankPage: (() -> Unit)? = null, onSystemPickerLaunching: () -> Unit = {},
  onNotice: (String, Boolean) -> Unit = { _, _ -> }, onDismiss: () -> Unit,
  onConfirm: (PdfRichTextBoxSpec) -> Unit, onApplyComposedLayers: ((PageCompositionBatch) -> Unit)? = null,
  onApplyAutoPaginatedText: ((AutoPaginatedTextBatch) -> Unit)? = null,
  onApplyComposedLayersKeepOpen: ((PageCompositionBatch) -> Unit)? = null,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var page by remember { mutableIntStateOf(initialPage1Based.coerceIn(1, document.pageCount.coerceAtLeast(1))) }
  var availableFonts by remember { mutableStateOf(fontCatalog.listAvailableFonts()) }; var selectedFont by remember { mutableStateOf(availableFonts.first()) }
  var missingExternalFont by remember { mutableStateOf<String?>(null) }; var isDownloadingFont by remember { mutableStateOf(false) }
  var downloadingFontName by remember { mutableStateOf<String?>(null) }; var fontStatusNotice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
  val studioSnackbarHost = remember { SnackbarHostState() }; var userManuallyPickedStyle by remember(page) { mutableStateOf(false) }
  fun reportStudioNotice(message: String, isError: Boolean) {
    onNotice(message, isError)
    scope.launch { studioSnackbarHost.currentSnackbarData?.dismiss(); studioSnackbarHost.showSnackbar(message, duration = SnackbarDuration.Short) }
  }
  var useSampledPaper by remember { mutableStateOf(!isNewBlankDocument) }; var sampledPaperRgb by remember { mutableIntStateOf(0xFFFFFF) }
  var detectedInkRgb by remember { mutableIntStateOf(0x111114) }
  // Hoja limpia al abrir o cambiar de página: no crea un corrector fantasma automático
  var layers by remember(page) { mutableStateOf<List<PageComposerLayer>>(emptyList()) }; var selectedLayerId by remember(page) { mutableStateOf<String?>(null) }
  var lockedLayerIds by remember(page) { mutableStateOf<Set<String>>(emptySet()) }
  var selectionMode by remember { mutableStateOf(PageSelectionMode.PARAGRAPHS) }
  var undoStack by remember(page) { mutableStateOf<List<List<PageComposerLayer>>>(emptyList()) }
  var redoStack by remember(page) { mutableStateOf<List<List<PageComposerLayer>>>(emptyList()) }
  var showTextBubble by remember { mutableStateOf(false) }; var showStyleSheet by remember { mutableStateOf(false) }
  var showAddFontDialog by remember { mutableStateOf(false) }; var showSignaturePad by remember { mutableStateOf(false) }
  var showShapesSheet by remember { mutableStateOf(false) }; var showVectorStyleSheet by remember { mutableStateOf(false) }
  var pendingTargetPage by remember { mutableStateOf<Int?>(null) }; var isApplying by remember { mutableStateOf(false) }
  fun commitLayers(updated: List<PageComposerLayer>, selectId: String? = selectedLayerId, recordHistory: Boolean = true) {
    if (recordHistory) { undoStack = (undoStack + listOf(layers)).takeLast(20); redoStack = emptyList() }
    layers = updated; selectedLayerId = selectId
  }
  fun updateSelectedLayer(recordHistory: Boolean = false, transform: (PageComposerLayer) -> PageComposerLayer) {
    selectedLayerId?.let { id -> commitLayers(layers.map { if (it.id == id) transform(it) else it }, id, recordHistory) }
  }
  val selectedLayerIdx = remember(layers, selectedLayerId) { layers.indexOfFirst { it.id == selectedLayerId } }
  val selectedLayer = layers.getOrNull(selectedLayerIdx)
  val activeTextLayer = remember(selectedLayer, layers) {
    (selectedLayer as? PageComposerLayer.TextBox) ?: layers.filterIsInstance<PageComposerLayer.TextBox>().lastOrNull()
  }
  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, page, document.updatedAtMs) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 1360)
  }
  val detectedLines by produceState<List<DetectedPdfTextLine>>(emptyList(), document.filePath, page, pageBmp) {
    value = layoutAnalyzer?.detectEditableLines(document.filePath, page, pageBmp).orEmpty()
  }
  val detectedParagraphs = remember(detectedLines) { PageParagraphGrouper.groupIntoParagraphs(detectedLines) }
  val smartProfile = remember(document, detectedLines, availableFonts) {
    if (detectedLines.isEmpty()) null else DocumentSmartDiagnosis.analyzePage(document, detectedLines, true, fontCatalog)
  }
  LaunchedEffect(smartProfile) {
    val prof = smartProfile ?: return@LaunchedEffect
    if (!userManuallyPickedStyle && !isNewBlankDocument) {
      selectedFont = prof.matchedFont; missingExternalFont = prof.missingExternalFont; detectedInkRgb = prof.dominantInkRgb
      val firstTxt = activeTextLayer ?: return@LaunchedEffect
      layers = layers.map { if (it.id == firstTxt.id && it is PageComposerLayer.TextBox) DirectStudioFontActions.applySmartProfileToTextBox(it, prof) else it }
    }
  }
  val boxBoundsKey = activeTextLayer?.let { "${it.id}:${it.xNorm}:${it.yNorm}:${it.widthNorm}:${it.heightNorm}" }
  LaunchedEffect(pageBmp, useSampledPaper, boxBoundsKey) {
    activeTextLayer?.let { b ->
      sampledPaperRgb = PageLayoutAnalyzer.samplePaperBackgroundRgb(pageBmp, b.xNorm, b.yNorm, b.widthNorm, b.heightNorm)
      val rgb = if (useSampledPaper) sampledPaperRgb else 0xFFFFFF
      if (b.coverRgb != rgb) layers = layers.map { if (it.id == b.id && it is PageComposerLayer.TextBox) it.copy(coverRgb = rgb) else it }
    }
  }
  val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
    uri?.let { u ->
      scope.launch {
        DirectStudioFontActions.loadAndValidatePickedImage(context, u).fold(
          onSuccess = { norm ->
            val img = DirectStudioFontActions.createPickedImageBox(layers.size, norm)
            commitLayers(layers + img, selectId = img.id, recordHistory = true)
          },
          onFailure = { e -> reportStudioNotice(e.message ?: "Imagen no válida.", true) },
        )
      }
    }
  }
  val onFontRegistered: (EditorFontDescriptor) -> Unit = { desc ->
    availableFonts = fontCatalog.listAvailableFonts(); selectedFont = desc; missingExternalFont = null; userManuallyPickedStyle = true
    updateSelectedLayer(true) { l -> if (l is PageComposerLayer.TextBox) l.copy(fontId = desc.id, familyClass = desc.familyClass) else l }
    val ok = "Fuente «${desc.displayName}» verificada y guardada en tu biblioteca privada de NextScan."
    fontStatusNotice = ok to false; reportStudioNotice(ok, false)
  }
  val importFontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    uri?.let { u ->
      scope.launch {
        DirectStudioFontActions.importLocalFontBytes(context, u, fontCatalog).fold(
          onSuccess = onFontRegistered,
          onFailure = { e -> val err = e.message ?: "Archivo de fuente inválido."; fontStatusNotice = err to true; reportStudioNotice(err, true) },
        )
      }
    }
  }
  val triggerFontDownload: (String) -> Unit = { fam ->
    isDownloadingFont = true; downloadingFontName = fam; fontStatusNotice = null
    scope.launch {
      fontGateway.downloadAndVerifyFontFamily(fam, selectedFont.familyClass).fold(
        onSuccess = onFontRegistered,
        onFailure = { e -> fontStatusNotice = (e.message ?: "No se pudo descargar la fuente «$fam».") to true },
      )
      isDownloadingFont = false; downloadingFontName = null
    }
  }
  val effectiveCoverRgb = if (useSampledPaper) sampledPaperRgb else 0xFFFFFF
  val estPageHeightPt = remember(pageBmp) { pageBmp?.let { if (it.width > 0) (595f * it.height / it.width).coerceIn(280f, 1684f) else 842f } ?: 842f }
  val applicableLayers = remember(layers) {
    layers.filter { l -> l !is PageComposerLayer.TextBox || l.text.isNotBlank() || l.coverBackground }
  }
  val ensureActiveTextBox: () -> PageComposerLayer.TextBox = {
    activeTextLayer ?: DirectStudioFontActions.createAdaptedTextBox(layers.size, selectedFont, null, smartProfile, isNewBlankDocument)
      .also { commitLayers(layers + it, selectId = it.id, recordHistory = true) }
  }
  val deleteSelectedLayer: () -> Unit = {
    selectedLayerId?.let { id ->
      val (u, nextSel) = DirectStudioFontActions.deleteLayerWithOriginCleanup(layers, id, effectiveCoverRgb)
      commitLayers(u, selectId = nextSel, recordHistory = true)
    }
  }
  val undoLayer: () -> Unit = {
    undoStack.lastOrNull()?.let { p ->
      redoStack = (redoStack + listOf(layers)).takeLast(20); undoStack = undoStack.dropLast(1); layers = p; selectedLayerId = p.lastOrNull()?.id
    }
  }
  val redoLayer: () -> Unit = {
    redoStack.lastOrNull()?.let { n ->
      undoStack = (undoStack + listOf(layers)).takeLast(20); redoStack = redoStack.dropLast(1); layers = n; selectedLayerId = n.lastOrNull()?.id
    }
  }
  val selectAllPageText: () -> Unit = {
    DirectStudioFontActions.buildSelectAllTextLayer(detectedLines, selectedFont, smartProfile, effectiveCoverRgb)?.let { allBox ->
      userManuallyPickedStyle = true; selectionMode = PageSelectionMode.HIDDEN
      commitLayers(listOf(allBox), selectId = allBox.id, recordHistory = true)
    }
  }
  val visibleLayerCount = remember(layers) { layers.count { !(it is PageComposerLayer.TextBox && it.isErasePatch) } }
  val canBringForward = selectedLayerIdx in 0 until layers.lastIndex
  val canSendBackward = selectedLayerIdx > 0
  val floatingActions =
    ComposerFloatingActions(
      isLocked = selectedLayerId in lockedLayerIds, canBringForward = canBringForward, canSendBackward = canSendBackward,
      onEditText = { selectedLayerId = ensureActiveTextBox().id; showTextBubble = true },
      onOpenStyle = {
        if (selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox) showVectorStyleSheet = true
        else { selectedLayerId = ensureActiveTextBox().id; showStyleSheet = true }
      },
      onSelectMode = { selectionMode = it }, onSelectAllPageText = selectAllPageText,
      onDuplicate = { selectedLayer?.let { val c = duplicateComposerLayer(it); commitLayers(layers + c, c.id, true) } },
      onDelete = deleteSelectedLayer,
      onToggleLock = { selectedLayerId?.let { id -> lockedLayerIds = if (id in lockedLayerIds) lockedLayerIds - id else lockedLayerIds + id } },
      onBringForward = { selectedLayerId?.let { id -> commitLayers(bringComposerLayerForward(layers, id), id, true) } },
      onSendBackward = { selectedLayerId?.let { id -> commitLayers(sendComposerLayerBackward(layers, id), id, true) } },
    )
  val hasUnappliedPageWork = undoStack.isNotEmpty() || layers.isNotEmpty()
  val applyCurrentLayers: (Boolean, (() -> Unit)?) -> Unit = { keepOpen, afterApply ->
    if (!isApplying) {
      isApplying = true
      scope.launch {
        try {
          val cb = if (keepOpen && onApplyComposedLayersKeepOpen != null) onApplyComposedLayersKeepOpen else onApplyComposedLayers
          DirectStudioFontActions.enrichAndApplyLayers(page, applicableLayers, availableFonts, selectedFont, fontCatalog, cb, onConfirm)
          afterApply?.invoke()
        } finally { isApplying = false }
      }
    }
  }
  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(), color = MaterialTheme.colorScheme.background) {
      Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          PageComposerHeaderBar(
            documentName = document.displayName, detectedLineCount = detectedLines.size,
            detectedParagraphCount = detectedParagraphs.size, selectionMode = selectionMode,
            page = page, totalPages = document.pageCount, onDismiss = onDismiss,
            onSelectMode = { selectionMode = it }, onSelectAllPageText = selectAllPageText,
            onChangePage = { next -> if (next != page && hasUnappliedPageWork) pendingTargetPage = next else page = next },
          )
          SmartFontDiagnosisBanner(
            smartProfile = smartProfile, activeFont = selectedFont, activeFontSizePt = activeTextLayer?.fontSizePt ?: 11.5f,
            missingExternalFont = missingExternalFont, isDownloadingFont = isDownloadingFont,
            fontStatusNotice = fontStatusNotice, onDownloadMissingFont = triggerFontDownload,
          )
          PageComposerLayerActionStrip(
            layerCount = visibleLayerCount, selectedLayer = selectedLayer,
            selectedLayerPosition1Based = if (selectedLayerIdx >= 0) selectedLayerIdx + 1 else 0,
            canUndoLayer = undoStack.isNotEmpty(), canRedoLayer = redoStack.isNotEmpty(), canAddBlankPage = onAddBlankPage != null,
            canBringForward = canBringForward, canSendBackward = canSendBackward,
            onAddText = {
              val b = DirectStudioFontActions.createAdaptedTextBox(layers.size, selectedFont, activeTextLayer, smartProfile, isNewBlankDocument)
              commitLayers(layers + b, selectId = b.id, recordHistory = true); showTextBubble = true
            },
            onAddImage = {
              onSystemPickerLaunching()
              runCatching { imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                .onFailure { onNotice("No se pudo abrir la galería.", true) }
            },
            onAddSignature = { showSignaturePad = true }, onAddShapeOrStamp = { showShapesSheet = true },
            onAddHighlight = {
              val y = (0.20f + (layers.size * 0.06f) % 0.58f).coerceAtMost(0.84f)
              val hi = PageComposerLayer.HighlightBox(xNorm = 0.12f, yNorm = y, widthNorm = 0.56f, heightNorm = 0.036f)
              commitLayers(layers + hi, selectId = hi.id, recordHistory = true)
            },
            onAddBlankPage = { onAddBlankPage?.invoke() },
            onBringForward = floatingActions.onBringForward, onSendBackward = floatingActions.onSendBackward,
            onDuplicateSelected = floatingActions.onDuplicate, onDeleteSelected = deleteSelectedLayer,
            onUndoLayer = undoLayer, onRedoLayer = redoLayer,
          )
          DirectPageInteractiveCanvas(
            pageNumber = page, pageBmp = pageBmp, detectedLines = detectedLines, showLineGuides = selectionMode != PageSelectionMode.HIDDEN,
            layers = layers, selectedLayerId = selectedLayerId, pageHeightPt = estPageHeightPt,
            resolveTextFont = { tb -> fontCatalog.loadComposeFontFamily(availableFonts.firstOrNull { it.id == tb.fontId } ?: selectedFont, tb.isBold) },
            resolveStampFont = { sb -> fontCatalog.loadComposeFontFamily(availableFonts.firstOrNull { it.id == sb.fontId } ?: selectedFont, true) },
            selectionMode = selectionMode, detectedParagraphs = detectedParagraphs,
            onSelectDetectedParagraph = { p ->
              userManuallyPickedStyle = true; val (m, miss) = fontCatalog.matchDetectedPdfFont(p.fontFamily, p.familyClass)
              selectedFont = m; missingExternalFont = miss; detectedInkRgb = p.colorRgb
              val b = DirectStudioFontActions.buildParagraphTextLayer(p, m, effectiveCoverRgb); commitLayers(layers + b, b.id, true)
            },
            onSelectDetectedLine = { ln ->
              userManuallyPickedStyle = true; val (m, miss) = fontCatalog.matchDetectedPdfFont(ln.fontFamily, ln.familyClass)
              selectedFont = m; missingExternalFont = miss; detectedInkRgb = ln.colorRgb
              val b = buildDetectedLineTextBox(null, ln, m, effectiveCoverRgb); commitLayers(layers + b, b.id, true)
            },
            onSelectLayer = { id ->
              selectedLayerId = id
              val tb = layers.firstOrNull { it.id == id } as? PageComposerLayer.TextBox
              tb?.let { t -> availableFonts.firstOrNull { it.id == t.fontId }?.let { selectedFont = it } }
            },
            onTapSelectedLayer = { l ->
              if (l is PageComposerLayer.TextBox) showTextBubble = true
              else if (l is PageComposerLayer.ShapeBox || l is PageComposerLayer.StampBox) showVectorStyleSheet = true
            },
            floatingActions = floatingActions,
            onMoveSelectedNorm = { dxN, dyN -> updateSelectedLayer(false) { moveComposerLayerNorm(it, dxN, dyN) } },
            onResizeSelectedNorm = { dwN, dhN -> updateSelectedLayer(false) { resizeComposerLayerNorm(it, dwN, dhN) } },
            onSetSelectedBoundsNorm = { nx, ny, nw, nh -> updateSelectedLayer(false) { it.withBounds(nx, ny, nw, nh) } },
            modifier = Modifier.weight(1f),
          )
          if (showVectorStyleSheet && (selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox)) {
            ComposerVectorStyleSheet(
              layer = selectedLayer, availableFonts = availableFonts,
              onUpdateShape = { u -> commitLayers(layers.map { if (it.id == u.id) u else it }, u.id, false) },
              onUpdateStamp = { u -> commitLayers(layers.map { if (it.id == u.id) u else it }, u.id, false) },
              onDismiss = { showVectorStyleSheet = false },
            )
          } else if (showStyleSheet && activeTextLayer != null) {
            DirectStudioInlineStyleHost(
              availableFonts = availableFonts, selectedFont = selectedFont, activeTextLayer = activeTextLayer,
              detectedInkRgb = detectedInkRgb, useSampledPaper = useSampledPaper,
              onSelectFontDescriptor = { desc -> userManuallyPickedStyle = true; selectedFont = desc },
              onUpdateTextBox = { r, fn ->
                userManuallyPickedStyle = true; updateSelectedLayer(r) { l -> if (l is PageComposerLayer.TextBox) fn(l) else l }
              },
              onOpenAddFontDialog = { showStyleSheet = false; showAddFontDialog = true },
              onToggleUseSampledPaper = { on ->
                useSampledPaper = on; val rgb = if (on) sampledPaperRgb else 0xFFFFFF
                updateSelectedLayer(true) { l -> if (l is PageComposerLayer.TextBox) l.copy(coverRgb = rgb) else l }
              },
              onApplyBoxPreset = { pw, ph ->
                val w = pw.coerceAtMost((0.995f - activeTextLayer.xNorm).coerceAtLeast(0.05f))
                val h = ph.coerceAtMost((0.94f - activeTextLayer.yNorm).coerceAtLeast(0.015f))
                updateSelectedLayer(true) { l -> l.withBounds(l.xNorm, l.yNorm, w, h) }
              },
              onDismiss = { showStyleSheet = false },
            )
          } else {
            PageComposerBottomBar(
              selectedTextLayer = activeTextLayer, selectedLayer = selectedLayer, applicableLayerCount = applicableLayers.size,
              fontSizePt = activeTextLayer?.fontSizePt ?: 11.5f, isDownloadingFont = isDownloadingFont || isApplying,
              onOpenTextBubble = floatingActions.onEditText, onOpenStyleSheet = floatingActions.onOpenStyle,
              onOpenVectorStyleSheet = { showVectorStyleSheet = true }, onConfirmApply = { applyCurrentLayers(false, null) },
            )
          }
        }
        SnackbarHost(studioSnackbarHost, Modifier.align(Alignment.BottomCenter).padding(bottom = 68.dp).testTag("snackbar_compositor_visual"))
      }
    }
  }
  pendingTargetPage?.let { t ->
    UnsavedComposerPageSwitchDialog(
      currentPage = page, targetPage = t, onApplyAndSwitch = { pendingTargetPage = null; applyCurrentLayers(true) { page = t } },
      onDiscardAndSwitch = { pendingTargetPage = null; page = t }, onCancel = { pendingTargetPage = null },
    )
  }
  val onDismissOverlay: () -> Unit = {
    showTextBubble = false; showStyleSheet = false; showAddFontDialog = false
    showSignaturePad = false; showShapesSheet = false; showVectorStyleSheet = false
  }
  PageComposerOverlaysHost(
    document = document, thumbnailLoader = thumbnailLoader, savedSignaturePng = savedSignaturePng,
    availableFonts = availableFonts, selectedFont = selectedFont, missingExternalFont = missingExternalFont,
    isDownloadingFont = isDownloadingFont, downloadingFontName = downloadingFontName, fontStatusNotice = fontStatusNotice,
    activeTextLayer = activeTextLayer, selectedLayer = selectedLayer, detectedInkRgb = detectedInkRgb,
    useSampledPaper = useSampledPaper, showTextBubble = showTextBubble, showStyleSheet = showStyleSheet,
    showAddFontDialog = showAddFontDialog, showSignaturePad = showSignaturePad,
    showShapesSheet = showShapesSheet, showVectorStyleSheet = showVectorStyleSheet,
    onDismissTextBubble = onDismissOverlay, onDismissStyleSheet = onDismissOverlay,
    onDismissAddFontDialog = onDismissOverlay, onDismissSignaturePad = onDismissOverlay,
    onDismissShapesSheet = onDismissOverlay, onDismissVectorStyleSheet = onDismissOverlay,
    onOpenAddFontFromStyle = { showStyleSheet = false; showAddFontDialog = true },
    onUpdateActiveTextLayer = { rec, fn ->
      activeTextLayer?.let { t ->
        userManuallyPickedStyle = true
        commitLayers(layers.map { if (it.id == t.id && it is PageComposerLayer.TextBox) fn(it) else it }, t.id, rec)
      }
    },
    onUpdateSelectedVectorLayer = { r, u -> commitLayers(layers.map { if (it.id == u.id) u else it }, u.id, r) },
    onSelectFontDescriptor = { desc -> userManuallyPickedStyle = true; selectedFont = desc }, onToggleUseSampledPaper = { useSampledPaper = it },
    onApplyActiveBoxPreset = { pw, ph ->
      activeTextLayer?.let { t ->
        val w = pw.coerceAtMost((0.995f - t.xNorm).coerceAtLeast(0.05f)); val h = ph.coerceAtMost((0.94f - t.yNorm).coerceAtLeast(0.015f))
        commitLayers(layers.map { if (it.id == t.id) it.withBounds(it.xNorm, it.yNorm, w, h) else it }, t.id)
      }
    },
    onImportLocalFontFile = {
      onSystemPickerLaunching(); runCatching { importFontLauncher.launch(arrayOf("font/*", "*/*")) }.onFailure { onNotice("No se pudo abrir archivos.", true) }
    },
    onDownloadFontFamily = triggerFontDownload, onSystemPickerLaunching = onSystemPickerLaunching,
    onSignatureCreated = { sig -> commitLayers(layers + sig, selectId = sig.id, recordHistory = true) },
    onShapeInserted = { k, r, f -> val s = createAddedShapeLayer(layers.size, k, r, f); commitLayers(layers + s, s.id, true) },
    onStampInserted = { l, r, d, t -> val s = createAddedStampLayer(layers.size, l, r, d, t); commitLayers(layers + s, s.id, true) },
    onImportStampImage = {
      onSystemPickerLaunching()
      runCatching { imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        .onFailure { onNotice("No se pudo abrir la galería.", true) }
    },
    onApplyAutoPaginatedText = onApplyAutoPaginatedText?.let { h ->
      { p, a, b, i, lk ->
        activeTextLayer?.let { base ->
          scope.launch {
            h(DirectStudioFontActions.buildAutoPaginatedBatch(page, base, availableFonts, selectedFont, fontCatalog, a, b, i, effectiveCoverRgb, p.chunks, lk))
          }
        }
      }
    },
  )
}
