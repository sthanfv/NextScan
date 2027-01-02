package com.nextscan.app.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DetectedPdfImageObject
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.TextSpanStyle

/** Instantánea tipográfica copiada desde una capa de texto para pegarla en otro bloque en 1 toque. */
internal data class CopiedTextStyle(
  val fontId: String,
  val familyClass: String,
  val fontSizePt: Float,
  val lineSpacingMult: Float,
  val charSpacingPt: Float,
  val textRgb: Int,
  val coverBackground: Boolean,
  val coverRgb: Int,
  val isBold: Boolean,
  val isItalic: Boolean,
  val alignment: ComposerTextAlignment,
)

/**
 * Contenedor de estado dedicado para `DirectPageStudioDialog`: centraliza historial multipágina,
 * tipografía, capas, visibilidad/bloqueo por página y gestos con registro único en Undo.
 */
internal class DirectStudioStateHolder(
  initialPage: Int,
  initialFonts: List<EditorFontDescriptor>,
  isNewBlankDocument: Boolean,
  initialGuideDismissed: Boolean,
) {
  var history by mutableStateOf(MultiPageComposerHistory(currentPage = initialPage))
  val page: Int
    get() = history.currentPage
  val layers: List<PageComposerLayer>
    get() = history.layersFor(page)

  var availableFonts by mutableStateOf(initialFonts)
  var selectedFont by mutableStateOf(initialFonts.first())
  var missingExternalFont by mutableStateOf<String?>(null)
  var isDownloadingFont by mutableStateOf(false)
  var downloadingFontName by mutableStateOf<String?>(null)
  var fontStatusNotice by mutableStateOf<Pair<String, Boolean>?>(null)

  var userManuallyPickedStyle by mutableStateOf(false)
  var useSampledPaper by mutableStateOf(!isNewBlankDocument)
  var sampledPaperRgb by mutableIntStateOf(0xFFFFFF)
  var detectedInkRgb by mutableIntStateOf(0x111114)

  var selectedLayerId by mutableStateOf<String?>(null)
  private var lockedLayerIdsByPage by mutableStateOf<Map<Int, Set<String>>>(emptyMap())
  private var hiddenLayerIdsByPage by mutableStateOf<Map<Int, Set<String>>>(emptyMap())
  var lockedLayerIds: Set<String>
    get() = lockedLayerIdsByPage[page].orEmpty()
    set(value) {
      lockedLayerIdsByPage = if (value.isEmpty()) lockedLayerIdsByPage - page else lockedLayerIdsByPage + (page to value)
    }
  var hiddenLayerIds: Set<String>
    get() = hiddenLayerIdsByPage[page].orEmpty()
    set(value) {
      hiddenLayerIdsByPage = if (value.isEmpty()) hiddenLayerIdsByPage - page else hiddenLayerIdsByPage + (page to value)
    }

  var showLayersDrawer by mutableStateOf(false)
  var showDiagnosisBanner by mutableStateOf(true)
  var showInsertPageDialog by mutableStateOf(false)
  var pendingDetectedImage by mutableStateOf<DetectedPdfImageObject?>(null)
  var replacingLayerId by mutableStateOf<String?>(null)
  var pendingStructuralInsert by mutableStateOf(false)
  var pendingInsertAt1Based by mutableIntStateOf(0)
  var isClosingStudio by mutableStateOf(false)
  var multiSelectActive by mutableStateOf(false)
  var multiSelectedIds by mutableStateOf<Set<String>>(emptySet())
  var guideDismissed by mutableStateOf(initialGuideDismissed)
  var showQuickGuideDialog by mutableStateOf(false)
  var selectionMode by mutableStateOf(PageSelectionMode.PARAGRAPHS)
  var activeRangeSelection by mutableStateOf<OcrFragmentSelection?>(null)
  var showBottomDockInRange by mutableStateOf(false)

  var showTextBubble by mutableStateOf(false)
  var editingTextLayerId by mutableStateOf<String?>(null)
  var inlineEditOriginalText by mutableStateOf<String?>(null)
  var inlineEditOriginalSpans by mutableStateOf<List<TextSpanStyle>>(emptyList())
  var inlineTextSelection by mutableStateOf(TextRange.Zero)
  var copiedTextStyle by mutableStateOf<CopiedTextStyle?>(null)
  var showStyleSheet by mutableStateOf(false)
  var showAddFontDialog by mutableStateOf(false)
  var showSignaturePad by mutableStateOf(false)
  var showShapesSheet by mutableStateOf(false)
  var showVectorStyleSheet by mutableStateOf(false)
  var showQuickPositionBar by mutableStateOf(false)
  var autoFocusZoomEnabled by mutableStateOf(true)
  var isApplying by mutableStateOf(false)
  private var gestureBeforeLayers: Map<Int, List<PageComposerLayer>>? = null

  val effectiveCoverRgb: Int
    get() = if (useSampledPaper) sampledPaperRgb else 0xFFFFFF

  val editableLayerIds: Set<String>
    get() =
      layers
        .filterNot { it is PageComposerLayer.TextBox && it.isErasePatch }
        .mapTo(LinkedHashSet()) { it.id }

  val selectedLayerIdx: Int
    get() = layers.indexOfFirst { it.id == selectedLayerId }

  val selectedLayer: PageComposerLayer?
    get() = layers.getOrNull(selectedLayerIdx)

  val activeTextLayer: PageComposerLayer.TextBox?
    get() =
      (selectedLayer as? PageComposerLayer.TextBox)
        ?: layers.filterIsInstance<PageComposerLayer.TextBox>().lastOrNull()

  val isInlineEditingText: Boolean
    get() =
      editingTextLayerId != null &&
        selectedLayer?.id == editingTextLayerId &&
        selectedLayer is PageComposerLayer.TextBox

  val canBringForward: Boolean
    get() = selectedLayerIdx in 0 until layers.lastIndex

  val canSendBackward: Boolean
    get() = selectedLayerIdx > 0

  fun commitLayers(
    updated: List<PageComposerLayer>,
    selectId: String? = selectedLayerId,
    recordHistory: Boolean = true,
  ) {
    history = history.commitPageLayers(page, updated, recordHistory)
    selectedLayerId = selectId
  }

  fun setLayersDirect(updated: List<PageComposerLayer>) {
    history = history.commitPageLayers(page, updated, recordHistory = false)
  }

  /** Captura el estado previo al comenzar un gesto continuo (giro o pulsación mantenida de flecha). */
  fun beginHistoryGesture() {
    if (gestureBeforeLayers == null) {
      gestureBeforeLayers = history.pagesLayers
    }
  }

  /** Consolida un gesto continuo como un único paso de Deshacer si hubo cambio real. */
  fun commitHistoryGesture() {
    val before = gestureBeforeLayers ?: return
    gestureBeforeLayers = null
    if (before == history.pagesLayers) return
    val entry = MultiPageHistoryEntry(page = page, beforeLayers = before, afterLayers = history.pagesLayers)
    history =
      history.copy(
        undoStack = (history.undoStack + entry).takeLast(MultiPageComposerHistory.MAX_HISTORY_STEPS),
        redoStack = emptyList(),
      )
  }

  fun restoreDraftPages(restored: Map<Int, List<PageComposerLayer>>) {
    if (restored.isEmpty() || history.pagesLayers.isNotEmpty()) return
    history = history.copy(pagesLayers = restored)
  }

  fun updateSelectedLayer(
    recordHistory: Boolean = false,
    transform: (PageComposerLayer) -> PageComposerLayer,
  ) {
    val targetId = selectedLayerId ?: return
    val updated = layers.map { if (it.id == targetId) transform(it) else it }
    commitLayers(updated, targetId, recordHistory)
  }

  fun startInlineTextEdit(layerId: String) {
    if (layerId in lockedLayerIds) return
    val target = layers.firstOrNull { it.id == layerId } as? PageComposerLayer.TextBox ?: return
    selectedLayerId = layerId
    editingTextLayerId = layerId
    inlineEditOriginalText = target.text
    inlineEditOriginalSpans = target.richSpans
    inlineTextSelection = TextRange(target.text.length)
    showTextBubble = false
    showStyleSheet = false
    showVectorStyleSheet = false
    showQuickPositionBar = false
    activeRangeSelection = null
    showBottomDockInRange = false
    multiSelectActive = false
    multiSelectedIds = emptySet()
  }

  fun finishInlineTextEdit() {
    editingTextLayerId = null
    inlineEditOriginalText = null
    inlineEditOriginalSpans = emptyList()
    inlineTextSelection = TextRange.Zero
  }

  fun copyActiveTextStyle(): Boolean {
    val src = activeTextLayer ?: return false
    copiedTextStyle =
      CopiedTextStyle(
        src.fontId, src.familyClass, src.fontSizePt, src.lineSpacingMult, src.charSpacingPt,
        src.textRgb, src.coverBackground, src.coverRgb, src.isBold, src.isItalic, src.alignment,
      )
    return true
  }

  fun pasteStyleToSelectedText(): Boolean {
    val style = copiedTextStyle ?: return false
    val target = selectedLayer as? PageComposerLayer.TextBox ?: return false
    userManuallyPickedStyle = true
    availableFonts.firstOrNull { it.id == style.fontId }?.let { selectedFont = it }
    updateSelectedLayer(recordHistory = true) { l ->
      if (l is PageComposerLayer.TextBox && l.id == target.id) {
        autoFitTextBoxToContent(
          l.copy(
            fontId = style.fontId, familyClass = style.familyClass, fontSizePt = style.fontSizePt,
            lineSpacingMult = style.lineSpacingMult, charSpacingPt = style.charSpacingPt,
            textRgb = style.textRgb, coverBackground = style.coverBackground, coverRgb = style.coverRgb,
            isBold = style.isBold, isItalic = style.isItalic, alignment = style.alignment,
          ),
        )
      } else {
        l
      }
    }
    return true
  }

  fun switchPage(nextPage: Int) {
    if (nextPage == page) return
    commitHistoryGesture()
    history = history.switchPage(nextPage)
    selectedLayerId = null
    finishInlineTextEdit()
    showQuickPositionBar = false
    activeRangeSelection = null
    showLayersDrawer = false
    showDiagnosisBanner = false
    multiSelectActive = false
    multiSelectedIds = emptySet()
    userManuallyPickedStyle = false
  }

  fun remapAfterInsert(insertAt1Based: Int, jumpToPage: Int?) {
    commitHistoryGesture()
    fun shiftSetMap(src: Map<Int, Set<String>>): Map<Int, Set<String>> =
      buildMap { src.forEach { (p, ids) -> put(if (p >= insertAt1Based) p + 1 else p, ids) } }
    lockedLayerIdsByPage = shiftSetMap(lockedLayerIdsByPage)
    hiddenLayerIdsByPage = shiftSetMap(hiddenLayerIdsByPage)
    history = history.remapPagesAfterInsert(insertAt1Based, jumpToPage)
    if (jumpToPage != null && jumpToPage != page) {
      selectedLayerId = null
      finishInlineTextEdit()
      showQuickPositionBar = false
      activeRangeSelection = null
      showLayersDrawer = false
      showDiagnosisBanner = true
    }
  }

  fun undoLayer() {
    commitHistoryGesture()
    val activeInlineId = editingTextLayerId
    val prev = history.undo() ?: return
    history = prev
    val restoredLayers = prev.layersFor(prev.currentPage)
    val keepInline = activeInlineId != null && restoredLayers.any { it.id == activeInlineId && it is PageComposerLayer.TextBox }
    if (keepInline) {
      selectedLayerId = activeInlineId
    } else {
      finishInlineTextEdit()
      selectedLayerId = restoredLayers.lastOrNull()?.id
    }
  }

  fun redoLayer() {
    commitHistoryGesture()
    val activeInlineId = editingTextLayerId
    val next = history.redo() ?: return
    history = next
    val restoredLayers = next.layersFor(next.currentPage)
    val keepInline = activeInlineId != null && restoredLayers.any { it.id == activeInlineId && it is PageComposerLayer.TextBox }
    if (keepInline) {
      selectedLayerId = activeInlineId
    } else {
      finishInlineTextEdit()
      selectedLayerId = restoredLayers.lastOrNull()?.id
    }
  }

  fun deleteSelectedLayer() {
    val id = selectedLayerId ?: return
    if (id in lockedLayerIds) return
    finishInlineTextEdit()
    val (updated, nextSel) =
      DirectStudioFontActions.deleteLayerWithOriginCleanup(layers, id, effectiveCoverRgb)
    hiddenLayerIds = hiddenLayerIds - id
    lockedLayerIds = lockedLayerIds - id
    commitLayers(updated, selectId = nextSel, recordHistory = true)
  }

  fun startMultiSelect() {
    editingTextLayerId = null
    inlineEditOriginalText = null
    multiSelectActive = true
    multiSelectedIds = selectedLayerId?.let { setOf(it) } ?: editableLayerIds.take(1).toSet()
  }

  fun toggleMultiSelect() {
    if (multiSelectActive) {
      multiSelectActive = false
      multiSelectedIds = emptySet()
    } else {
      startMultiSelect()
    }
  }

  fun selectAllPageText(
    detectedLines: List<DetectedPdfTextLine>,
    smartProfile: DocumentSmartProfile?,
  ) {
    val allBox =
      DirectStudioFontActions.buildSelectAllTextLayer(
        detectedLines = detectedLines,
        fallbackFont = selectedFont,
        smartProfile = smartProfile,
        coverRgb = effectiveCoverRgb,
      ) ?: return
    editingTextLayerId = null
    inlineEditOriginalText = null
    userManuallyPickedStyle = true
    selectionMode = PageSelectionMode.HIDDEN
    commitLayers(listOf(allBox), selectId = allBox.id, recordHistory = true)
  }

  fun toggleSelectedLock() {
    val id = selectedLayerId ?: return
    toggleLayerLock(id)
  }

  fun toggleLayerLock(id: String) {
    val nextLocked = if (id in lockedLayerIds) lockedLayerIds - id else lockedLayerIds + id
    lockedLayerIds = nextLocked
    if (id in nextLocked && editingTextLayerId == id) finishInlineTextEdit()
  }

  fun toggleLayerVisibility(id: String) {
    hiddenLayerIds = if (id in hiddenLayerIds) hiddenLayerIds - id else hiddenLayerIds + id
  }

  fun dismissAllOverlays() {
    showTextBubble = false
    finishInlineTextEdit()
    showStyleSheet = false
    showAddFontDialog = false
    showSignaturePad = false
    showShapesSheet = false
    showVectorStyleSheet = false
    showQuickPositionBar = false
    showLayersDrawer = false
    pendingDetectedImage = null
    showInsertPageDialog = false
    activeRangeSelection = null
  }
}

@Composable
internal fun rememberDirectStudioStateHolder(
  context: Context, initialPage1Based: Int, totalPages: Int,
  fontCatalog: PdfFontCatalogManager, isNewBlankDocument: Boolean,
): DirectStudioStateHolder =
  remember {
    DirectStudioStateHolder(
      initialPage = initialPage1Based.coerceIn(1, totalPages.coerceAtLeast(1)),
      initialFonts = fontCatalog.listAvailableFonts(),
      isNewBlankDocument = isNewBlankDocument,
      initialGuideDismissed = ComposerGuidePreferences.isDismissed(context),
    )
  }
