package com.nextscan.app.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer

/**
 * Contenedor de estado dedicado para `DirectPageStudioDialog`: centraliza historial multipágina,
 * tipografía, capas, selección múltiple y visibilidad de hojas auxiliares fuera del Composable raíz.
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
  var lockedLayerIds by mutableStateOf<Set<String>>(emptySet())
  var multiSelectActive by mutableStateOf(false)
  var multiSelectedIds by mutableStateOf<Set<String>>(emptySet())
  var guideDismissed by mutableStateOf(initialGuideDismissed)
  var showQuickGuideDialog by mutableStateOf(false)
  var selectionMode by mutableStateOf(PageSelectionMode.PARAGRAPHS)

  var showTextBubble by mutableStateOf(false)
  var showStyleSheet by mutableStateOf(false)
  var showAddFontDialog by mutableStateOf(false)
  var showSignaturePad by mutableStateOf(false)
  var showShapesSheet by mutableStateOf(false)
  var showVectorStyleSheet by mutableStateOf(false)
  var isApplying by mutableStateOf(false)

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

  fun updateSelectedLayer(
    recordHistory: Boolean = false,
    transform: (PageComposerLayer) -> PageComposerLayer,
  ) {
    val targetId = selectedLayerId ?: return
    val updated = layers.map { if (it.id == targetId) transform(it) else it }
    commitLayers(updated, targetId, recordHistory)
  }

  fun switchPage(nextPage: Int) {
    if (nextPage == page) return
    history = history.switchPage(nextPage)
    selectedLayerId = null
    lockedLayerIds = emptySet()
    multiSelectActive = false
    multiSelectedIds = emptySet()
    userManuallyPickedStyle = false
  }

  fun undoLayer() {
    val prev = history.undo() ?: return
    history = prev
    selectedLayerId = prev.layersFor(prev.currentPage).lastOrNull()?.id
  }

  fun redoLayer() {
    val next = history.redo() ?: return
    history = next
    selectedLayerId = next.layersFor(next.currentPage).lastOrNull()?.id
  }

  fun deleteSelectedLayer() {
    val id = selectedLayerId ?: return
    val (updated, nextSel) =
      DirectStudioFontActions.deleteLayerWithOriginCleanup(layers, id, effectiveCoverRgb)
    commitLayers(updated, selectId = nextSel, recordHistory = true)
  }

  fun startMultiSelect() {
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
    userManuallyPickedStyle = true
    selectionMode = PageSelectionMode.HIDDEN
    commitLayers(listOf(allBox), selectId = allBox.id, recordHistory = true)
  }

  fun toggleSelectedLock() {
    val id = selectedLayerId ?: return
    lockedLayerIds = if (id in lockedLayerIds) lockedLayerIds - id else lockedLayerIds + id
  }

  fun dismissAllOverlays() {
    showTextBubble = false
    showStyleSheet = false
    showAddFontDialog = false
    showSignaturePad = false
    showShapesSheet = false
    showVectorStyleSheet = false
  }
}

@Composable
internal fun rememberDirectStudioStateHolder(
  context: Context,
  initialPage1Based: Int,
  totalPages: Int,
  fontCatalog: PdfFontCatalogManager,
  isNewBlankDocument: Boolean,
): DirectStudioStateHolder =
  remember {
    val clampedPage = initialPage1Based.coerceIn(1, totalPages.coerceAtLeast(1))
    val fonts = fontCatalog.listAvailableFonts()
    DirectStudioStateHolder(
      initialPage = clampedPage,
      initialFonts = fonts,
      isNewBlankDocument = isNewBlankDocument,
      initialGuideDismissed = ComposerGuidePreferences.isDismissed(context),
    )
  }
