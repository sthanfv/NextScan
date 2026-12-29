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
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import kotlinx.coroutines.launch
/**
 * Compositor Visual Multi-Capa y Estudio Directo de Página (`v1.13.0`):
 * permite diseñar una hoja PDF desde cero o editar cualquier página existente combinando múltiples
 * textos, imágenes, firmas y resaltados, con diagnóstico automático de fuentes y Deshacer/Rehacer.
 */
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
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var page by remember { mutableIntStateOf(initialPage1Based.coerceIn(1, document.pageCount.coerceAtLeast(1))) }
  var availableFonts by remember { mutableStateOf(fontCatalog.listAvailableFonts()) }
  var selectedFont by remember { mutableStateOf(availableFonts.first()) }
  var missingExternalFont by remember { mutableStateOf<String?>(null) }
  var isDownloadingFont by remember { mutableStateOf(false) }
  var downloadingFontName by remember { mutableStateOf<String?>(null) }
  var fontStatusNotice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
  val studioSnackbarHost = remember { SnackbarHostState() }
  var userManuallyPickedStyle by remember(page) { mutableStateOf(false) }
  fun reportStudioNotice(message: String, isError: Boolean) {
    onNotice(message, isError)
    scope.launch {
      studioSnackbarHost.currentSnackbarData?.dismiss()
      studioSnackbarHost.showSnackbar(message, duration = SnackbarDuration.Short)
    }
  }
  var useSampledPaper by remember { mutableStateOf(!isNewBlankDocument) }
  var sampledPaperRgb by remember { mutableIntStateOf(0xFFFFFF) }
  var detectedInkRgb by remember { mutableIntStateOf(0x111114) }
  // Hoja limpia al abrir o cambiar de página: no crea un corrector fantasma automático
  var layers by remember(page) { mutableStateOf<List<PageComposerLayer>>(emptyList()) }
  var selectedLayerId by remember(page) { mutableStateOf<String?>(null) }
  var undoStack by remember(page) { mutableStateOf<List<List<PageComposerLayer>>>(emptyList()) }
  var redoStack by remember(page) { mutableStateOf<List<List<PageComposerLayer>>>(emptyList()) }
  var selectionMode by remember { mutableStateOf(PageSelectionMode.PARAGRAPHS) }
  var showTextBubble by remember { mutableStateOf(false) }; var showStyleSheet by remember { mutableStateOf(false) }
  var showAddFontDialog by remember { mutableStateOf(false) }; var showSignaturePad by remember { mutableStateOf(false) }
  var showShapesSheet by remember { mutableStateOf(false) }; var showVectorStyleSheet by remember { mutableStateOf(false) }
  var pendingTargetPage by remember { mutableStateOf<Int?>(null) }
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
      layers = layers.map {
        if (it.id == firstTxt.id && it is PageComposerLayer.TextBox) {
          DirectStudioFontActions.applySmartProfileToTextBox(it, prof)
        } else it
      }
    }
  }
  LaunchedEffect(pageBmp, activeTextLayer?.xNorm, activeTextLayer?.yNorm, activeTextLayer?.widthNorm, activeTextLayer?.heightNorm) {
    val box = activeTextLayer ?: return@LaunchedEffect
    sampledPaperRgb = PageLayoutAnalyzer.samplePaperBackgroundRgb(pageBmp, box.xNorm, box.yNorm, box.widthNorm, box.heightNorm)
  }
  val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
    if (uri != null) {
      scope.launch {
        DirectStudioFontActions.loadAndValidatePickedImage(context, uri).fold(
          onSuccess = { normalized ->
            val y = (0.16f + (layers.size * 0.05f) % 0.45f).coerceAtMost(0.62f)
            val newImg = PageComposerLayer.ImageBox(xNorm = 0.18f, yNorm = y, widthNorm = 0.48f, heightNorm = 0.28f, imageBytes = normalized)
            commitLayers(layers + newImg, selectId = newImg.id, recordHistory = true)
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
    if (uri != null) {
      scope.launch {
        DirectStudioFontActions.importLocalFontBytes(context, uri, fontCatalog).fold(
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
  val applicableLayers = remember(layers, effectiveCoverRgb) {
    layers.mapNotNull { l ->
      if (l !is PageComposerLayer.TextBox) l
      else if (l.text.isNotBlank() || l.coverBackground) l.copy(coverRgb = effectiveCoverRgb)
      else null
    }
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
  val hasUnappliedPageWork = undoStack.isNotEmpty() || layers.isNotEmpty()
  val applyCurrentLayers: ((() -> Unit)?) -> Unit = { afterApply ->
    scope.launch {
      DirectStudioFontActions.enrichAndApplyLayers(page, applicableLayers, availableFonts, selectedFont, fontCatalog, onApplyComposedLayers, onConfirm)
      afterApply?.invoke()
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
            onSelectMode = { selectionMode = it },
            onSelectAllPageText = {
              DirectStudioFontActions.buildSelectAllTextLayer(detectedLines, selectedFont, smartProfile, effectiveCoverRgb)?.let { allBox ->
                userManuallyPickedStyle = true; selectionMode = PageSelectionMode.HIDDEN
                commitLayers(listOf(allBox), selectId = allBox.id, recordHistory = true)
              }
            },
            onChangePage = { next -> if (next != page && hasUnappliedPageWork) pendingTargetPage = next else page = next },
          )
          SmartFontDiagnosisBanner(
            smartProfile = smartProfile, activeFont = selectedFont, activeFontSizePt = activeTextLayer?.fontSizePt ?: 11.5f,
            missingExternalFont = missingExternalFont, isDownloadingFont = isDownloadingFont,
            fontStatusNotice = fontStatusNotice, onDownloadMissingFont = triggerFontDownload,
          )
          PageComposerLayerActionStrip(
            layerCount = layers.size, selectedLayer = selectedLayer,
            selectedLayerPosition1Based = if (selectedLayerIdx >= 0) selectedLayerIdx + 1 else 0,
            canUndoLayer = undoStack.isNotEmpty(), canRedoLayer = redoStack.isNotEmpty(), canAddBlankPage = onAddBlankPage != null,
            canBringForward = selectedLayerIdx in 0 until layers.lastIndex, canSendBackward = selectedLayerIdx > 0,
            onAddText = {
              val b = DirectStudioFontActions.createAdaptedTextBox(layers.size, selectedFont, activeTextLayer, smartProfile, isNewBlankDocument)
              commitLayers(layers + b, selectId = b.id, recordHistory = true); showTextBubble = true
            },
            onAddImage = {
              onSystemPickerLaunching()
              runCatching { imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                .onFailure { onNotice("No se pudo abrir la galería de imágenes.", true) }
            },
            onAddSignature = { showSignaturePad = true },
            onAddShapeOrStamp = { showShapesSheet = true },
            onAddHighlight = {
              val offsetY = (0.20f + (layers.size * 0.06f) % 0.58f).coerceAtMost(0.84f)
              val hi = PageComposerLayer.HighlightBox(xNorm = 0.12f, yNorm = offsetY, widthNorm = 0.56f, heightNorm = 0.036f)
              commitLayers(layers + hi, selectId = hi.id, recordHistory = true)
            },
            onAddBlankPage = { onAddBlankPage?.invoke() },
            onBringForward = { selectedLayerId?.let { id -> commitLayers(bringComposerLayerForward(layers, id), id, true) } },
            onSendBackward = { selectedLayerId?.let { id -> commitLayers(sendComposerLayerBackward(layers, id), id, true) } },
            onDuplicateSelected = { selectedLayer?.let { val c = duplicateComposerLayer(it); commitLayers(layers + c, c.id, true) } },
            onDeleteSelected = deleteSelectedLayer, onUndoLayer = undoLayer, onRedoLayer = redoLayer,
          )
          DirectPageInteractiveCanvas(
            pageNumber = page, pageBmp = pageBmp, detectedLines = detectedLines, showLineGuides = selectionMode != PageSelectionMode.HIDDEN,
            layers = layers.map { if (it is PageComposerLayer.TextBox) it.copy(coverRgb = effectiveCoverRgb) else it },
            selectedLayerId = selectedLayerId,
            resolveTextFont = { tb -> fontCatalog.loadComposeFontFamily(availableFonts.firstOrNull { it.id == tb.fontId } ?: selectedFont, tb.isBold) },
            resolveStampFont = { sb -> fontCatalog.loadComposeFontFamily(availableFonts.firstOrNull { it.id == sb.fontId } ?: selectedFont, true) },
            selectionMode = selectionMode, detectedParagraphs = detectedParagraphs,
            onSelectDetectedParagraph = { para ->
              userManuallyPickedStyle = true
              val (matched, missing) = fontCatalog.matchDetectedPdfFont(para.fontFamily, para.familyClass)
              selectedFont = matched; missingExternalFont = missing; detectedInkRgb = para.colorRgb
              val box = DirectStudioFontActions.buildParagraphTextLayer(para, matched, effectiveCoverRgb)
              commitLayers(layers + box, selectId = box.id, recordHistory = true)
            },
            onSelectDetectedLine = { ln ->
              userManuallyPickedStyle = true
              val (matched, missing) = fontCatalog.matchDetectedPdfFont(ln.fontFamily, ln.familyClass)
              selectedFont = matched; missingExternalFont = missing; detectedInkRgb = ln.colorRgb
              val box = buildDetectedLineTextBox(null, ln, matched, effectiveCoverRgb)
              commitLayers(layers + box, selectId = box.id, recordHistory = true)
            },
            onSelectLayer = { id ->
              selectedLayerId = id
              (layers.firstOrNull { it.id == id } as? PageComposerLayer.TextBox)?.let { tb ->
                availableFonts.firstOrNull { it.id == tb.fontId }?.let { selectedFont = it }
              }
            },
            onTapSelectedLayer = { layer ->
              if (layer is PageComposerLayer.TextBox) showTextBubble = true
              else if (layer is PageComposerLayer.ShapeBox || layer is PageComposerLayer.StampBox) showVectorStyleSheet = true
            },
            onDeleteSelectedLayer = deleteSelectedLayer,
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
              onUpdateTextBox = { rec, fn ->
                userManuallyPickedStyle = true
                updateSelectedLayer(rec) { l -> if (l is PageComposerLayer.TextBox) fn(l) else l }
              },
              onOpenAddFontDialog = { showStyleSheet = false; showAddFontDialog = true },
              onToggleUseSampledPaper = { useSampledPaper = it },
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
              fontSizePt = activeTextLayer?.fontSizePt ?: 11.5f, isDownloadingFont = isDownloadingFont,
              onOpenTextBubble = { selectedLayerId = ensureActiveTextBox().id; showTextBubble = true },
              onOpenStyleSheet = { selectedLayerId = ensureActiveTextBox().id; showStyleSheet = true },
              onOpenVectorStyleSheet = { showVectorStyleSheet = true },
              onConfirmApply = { applyCurrentLayers(null) },
            )
          }
        }
        SnackbarHost(
          hostState = studioSnackbarHost,
          modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 68.dp).testTag("snackbar_compositor_visual"),
        )
      }
    }
  }
  pendingTargetPage?.let { target ->
    UnsavedComposerPageSwitchDialog(
      currentPage = page, targetPage = target,
      onApplyAndSwitch = { pendingTargetPage = null; applyCurrentLayers { page = target } },
      onDiscardAndSwitch = { pendingTargetPage = null; page = target },
      onCancel = { pendingTargetPage = null },
    )
  }
  PageComposerOverlaysHost(
    document = document, thumbnailLoader = thumbnailLoader, savedSignaturePng = savedSignaturePng,
    availableFonts = availableFonts, selectedFont = selectedFont, missingExternalFont = missingExternalFont,
    isDownloadingFont = isDownloadingFont, downloadingFontName = downloadingFontName, fontStatusNotice = fontStatusNotice,
    activeTextLayer = activeTextLayer, selectedLayer = selectedLayer, detectedInkRgb = detectedInkRgb,
    useSampledPaper = useSampledPaper, showTextBubble = showTextBubble, showStyleSheet = showStyleSheet,
    showAddFontDialog = showAddFontDialog, showSignaturePad = showSignaturePad,
    showShapesSheet = showShapesSheet, showVectorStyleSheet = showVectorStyleSheet,
    onDismissTextBubble = { showTextBubble = false }, onDismissStyleSheet = { showStyleSheet = false },
    onDismissAddFontDialog = { showAddFontDialog = false }, onDismissSignaturePad = { showSignaturePad = false },
    onDismissShapesSheet = { showShapesSheet = false }, onDismissVectorStyleSheet = { showVectorStyleSheet = false },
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
