package com.nextscan.app.ui.components

import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import kotlinx.coroutines.launch

/**
 * Construye las acciones de la barra flotante de selección para `DirectPageStudioDialog`,
 * evitando inflar el Composable raíz por encima del límite de 400 líneas.
 */
internal fun buildDirectStudioFloatingActions(
  state: DirectStudioStateHolder,
  detectedLines: List<DetectedPdfTextLine>,
  smartProfile: DocumentSmartProfile?,
  ensureActiveTextBox: () -> PageComposerLayer.TextBox,
): ComposerFloatingActions {
  val layers = state.layers
  val selectedLayer = state.selectedLayer
  return ComposerFloatingActions(
    isLocked = state.selectedLayerId in state.lockedLayerIds,
    canBringForward = state.canBringForward,
    canSendBackward = state.canSendBackward,
    onEditText = {
      state.startInlineTextEdit(ensureActiveTextBox().id)
    },
    onOpenStyle = {
      if (selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox) {
        state.showVectorStyleSheet = true
      } else {
        state.selectedLayerId = ensureActiveTextBox().id
        state.showStyleSheet = true
      }
    },
    onSelectMode = { state.selectionMode = it },
    onSelectAllPageText = { state.selectAllPageText(detectedLines, smartProfile) },
    onDuplicate = {
      selectedLayer?.let {
        val copy = duplicateComposerLayer(it)
        state.commitLayers(layers + copy, copy.id, true)
      }
    },
    onDelete = { state.deleteSelectedLayer() },
    onToggleLock = { state.toggleSelectedLock() },
    onBringForward = {
      state.selectedLayerId?.let { id ->
        state.commitLayers(bringComposerLayerForward(layers, id), id, true)
      }
    },
    onSendBackward = {
      state.selectedLayerId?.let { id ->
        state.commitLayers(sendComposerLayerBackward(layers, id), id, true)
      }
    },
    onStartMultiSelect = { state.startMultiSelect() },
    onOpenPosition = {
      state.showQuickPositionBar = !state.showQuickPositionBar
      if (state.showQuickPositionBar) {
        state.showStyleSheet = false
        state.showVectorStyleSheet = false
      }
    },
  )
}

/** Aplica el perfil detectado por `DocumentSmartDiagnosis` al primer cuadro de texto libre. */
internal fun applySmartProfileIfAutomatic(
  state: DirectStudioStateHolder,
  prof: DocumentSmartProfile,
  isNewBlankDocument: Boolean,
) {
  if (state.userManuallyPickedStyle || isNewBlankDocument) return
  state.selectedFont = prof.matchedFont
  state.missingExternalFont = prof.missingExternalFont
  state.detectedInkRgb = prof.dominantInkRgb
  val firstTxt = state.activeTextLayer ?: return
  val updated =
    state.layers.map {
      if (it.id == firstTxt.id && it is PageComposerLayer.TextBox) {
        DirectStudioFontActions.applySmartProfileToTextBox(it, prof)
      } else {
        it
      }
    }
  state.setLayersDirect(updated)
}

/** Resuelve y aplica un párrafo o línea detectada sobre el lienzo del compositor. */
internal fun insertDetectedPdfTextLayer(
  state: DirectStudioStateHolder,
  fontCatalog: PdfFontCatalogManager,
  fontFamily: String,
  familyClass: String,
  colorRgb: Int,
  buildLayer: (com.nextscan.app.domain.model.EditorFontDescriptor) -> PageComposerLayer.TextBox,
) {
  state.userManuallyPickedStyle = true
  val (matched, missing) = fontCatalog.matchDetectedPdfFont(fontFamily, familyClass)
  state.selectedFont = matched
  state.missingExternalFont = missing
  state.detectedInkRgb = colorRgb
  val box = buildLayer(matched)
  state.commitLayers(state.layers + box, box.id, true)
}

/**
 * Actualiza directamente el texto de la capa editada en línea sobre la hoja,
 * conservando el historial de deshacer cuando inicia una edición o borrado significativo.
 */
internal fun updateInlineLayerText(
  state: DirectStudioStateHolder,
  layerId: String,
  nextText: String,
) {
  val current = state.layers.firstOrNull { it.id == layerId } as? PageComposerLayer.TextBox ?: return
  if (current.text == nextText) return
  val updated = state.layers.map { if (it.id == layerId && it is PageComposerLayer.TextBox) it.copy(text = nextText) else it }
  val recordMilestone = current.text.isEmpty() || nextText.isEmpty() || kotlin.math.abs(nextText.length - current.text.length) >= 12
  state.commitLayers(updated, layerId, recordMilestone)
}

/**
 * Finaliza la edición en línea autoajustando el alto del cuadro al contenido final
 * y registrando un único paso de Deshacer si el texto realmente cambió.
 */
internal fun finishInlineEditWithAutoFit(state: DirectStudioStateHolder) {
  val editId = state.editingTextLayerId
  val originalText = state.inlineEditOriginalText
  if (editId != null) {
    val current = state.layers.firstOrNull { it.id == editId } as? PageComposerLayer.TextBox
    if (current != null && originalText != null && current.text != originalText) {
      val fitted = if (current.text.isNotBlank()) autoFitTextBoxToContent(current) else current
      val updated = state.layers.map { if (it.id == editId) fitted else it }
      state.commitLayers(updated, editId, recordHistory = true)
    }
  }
  state.finishInlineTextEdit()
}

/** Modos de alineación instantánea de una capa respecto a los márgenes estándar de la hoja. */
internal enum class LayerPageAlignMode { LEFT_MARGIN, CENTER_H, RIGHT_MARGIN, FULL_WIDTH }

/**
 * Crea un cuadro de texto directamente en el punto `(xNorm, yNorm)` tocado sobre la hoja y
 * activa el cursor en vivo en esa posición exacta.
 */
internal fun createTextBoxAtNormPoint(
  state: DirectStudioStateHolder,
  xNorm: Float,
  yNorm: Float,
  smartProfile: DocumentSmartProfile?,
  isNewBlankDocument: Boolean,
) {
  val base =
    DirectStudioFontActions.createAdaptedTextBox(
      state.layers.size,
      state.selectedFont,
      state.activeTextLayer,
      smartProfile,
      isNewBlankDocument,
    )
  val startX = xNorm.coerceIn(0.05f, 0.72f)
  val startY = (yNorm - 0.014f).coerceIn(0.03f, 0.88f)
  val boxW = (0.92f - startX).coerceIn(0.24f, 0.84f)
  val boxH = base.heightNorm.coerceIn(0.045f, (0.94f - startY).coerceAtLeast(0.045f))
  val positioned = base.copy(xNorm = startX, yNorm = startY, widthNorm = boxW, heightNorm = boxH)
  state.commitLayers(state.layers + positioned, selectId = positioned.id, recordHistory = true)
  state.startInlineTextEdit(positioned.id)
}

/** Desplaza la capa seleccionada con precisión milimétrica respetando bloqueo y bordes de hoja. */
internal fun nudgeSelectedLayer(
  state: DirectStudioStateHolder,
  dxNorm: Float,
  dyNorm: Float,
) {
  val id = state.selectedLayerId ?: return
  if (id in state.lockedLayerIds) return
  state.updateSelectedLayer(recordHistory = true) { layer ->
    moveComposerLayerNorm(layer, dxNorm, dyNorm)
  }
}

/** Alinea en un toque la capa seleccionada respecto a los márgenes estándar de la hoja (`0.08..0.92`). */
internal fun alignSelectedLayerOnPage(
  state: DirectStudioStateHolder,
  mode: LayerPageAlignMode,
) {
  val id = state.selectedLayerId ?: return
  if (id in state.lockedLayerIds) return
  state.updateSelectedLayer(recordHistory = true) { layer ->
    when (mode) {
      LayerPageAlignMode.LEFT_MARGIN -> layer.withBounds(0.08f, layer.yNorm, layer.widthNorm.coerceAtMost(0.84f), layer.heightNorm)
      LayerPageAlignMode.CENTER_H -> {
        val cx = ((1f - layer.widthNorm) * 0.5f).coerceIn(0.02f, (0.98f - layer.widthNorm).coerceAtLeast(0.02f))
        layer.withBounds(cx, layer.yNorm, layer.widthNorm, layer.heightNorm)
      }
      LayerPageAlignMode.RIGHT_MARGIN -> {
        val rx = (0.92f - layer.widthNorm).coerceIn(0.04f, 0.90f)
        layer.withBounds(rx, layer.yNorm, layer.widthNorm, layer.heightNorm)
      }
      LayerPageAlignMode.FULL_WIDTH -> {
        val next = layer.withBounds(0.08f, layer.yNorm, 0.84f, layer.heightNorm)
        if (next is PageComposerLayer.TextBox && next.text.isNotBlank()) autoFitTextBoxToContent(next) else next
      }
    }
  }
}

/** Inserta un nuevo cuadro de texto adaptado a la página y activa de inmediato su cursor en vivo. */
internal fun addAdaptedTextLayerToStudio(
  state: DirectStudioStateHolder,
  smartProfile: DocumentSmartProfile?,
  isNewBlankDocument: Boolean,
) {
  val box =
    DirectStudioFontActions.createAdaptedTextBox(
      state.layers.size, state.selectedFont, state.activeTextLayer, smartProfile, isNewBlankDocument,
    )
  state.commitLayers(state.layers + box, selectId = box.id, recordHistory = true)
  state.startInlineTextEdit(box.id)
}

/** Inserta un bloque de resaltado translúcido y abre su barra rápida de color y posición. */
internal fun addHighlightLayerToStudio(state: DirectStudioStateHolder) {
  val y = (0.20f + (state.layers.size * 0.06f) % 0.58f).coerceAtMost(0.84f)
  val hi = PageComposerLayer.HighlightBox(xNorm = 0.12f, yNorm = y, widthNorm = 0.56f, heightNorm = 0.036f)
  state.commitLayers(state.layers + hi, selectId = hi.id, recordHistory = true)
  state.showQuickPositionBar = true
}

/** Duplica en bloque todas las capas activas dentro de la selección múltiple. */
internal fun duplicateMultiSelectedLayers(state: DirectStudioStateHolder) {
  val (updated, copies) = duplicateLayersGroup(state.layers, state.multiSelectedIds)
  state.commitLayers(updated, copies.lastOrNull(), true)
  state.multiSelectedIds = copies
}

/** Elimina en bloque todas las capas seleccionadas en modo multicapa. */
internal fun deleteMultiSelectedLayers(state: DirectStudioStateHolder) {
  state.commitLayers(deleteLayersGroup(state.layers, state.multiSelectedIds, state.effectiveCoverRgb), null, true)
  state.multiSelectedIds = emptySet()
  state.multiSelectActive = false
}

/**
 * Reúne todos los parches limpiadores necesarios en la hoja inicial antes de estampar el bloque
 * paginado: parches `isErasePatch` previos de la página (incluidos fragmentos parciales OCR),
 * limpieza de `originBounds` si la caja fue movida/achicada y los parches de texto inferior desplazado.
 */
internal fun collectFirstPageErasePatches(
  pageLayers: List<PageComposerLayer>,
  activeBox: PageComposerLayer.TextBox,
  extraErasePatches: List<PageComposerLayer.TextBox>,
): List<PageComposerLayer.TextBox> {
  val existing = pageLayers.filterIsInstance<PageComposerLayer.TextBox>().filter { it.isErasePatch }
  val originPatches =
    DirectStudioFontActions.expandOriginEraseLayers(listOf(activeBox))
      .filterIsInstance<PageComposerLayer.TextBox>()
      .filter { it.isErasePatch }
  val seen = HashSet<String>()
  return (existing + originPatches + extraErasePatches).filter { patch ->
    val key = "${patch.xNorm}:${patch.yNorm}:${patch.widthNorm}:${patch.heightNorm}:${patch.coverRgb}"
    seen.add(key)
  }
}

/** Dispara el paginado automático al tocar el chip de división o el asistente de desbordamiento. */
internal fun dispatchInlineAutoSplit(
  scope: kotlinx.coroutines.CoroutineScope,
  state: DirectStudioStateHolder,
  page: Int,
  fontCatalog: PdfFontCatalogManager,
  chunks: List<String>,
  handler: ((com.nextscan.app.domain.model.AutoPaginatedTextBatch) -> Unit)?,
  firstPageErasePatches: List<PageComposerLayer.TextBox> = emptyList(),
) {
  if (state.isApplying) return
  val base = state.activeTextLayer ?: return
  val cb = handler ?: return
  state.isApplying = true
  finishInlineEditWithAutoFit(state)
  val mergedPatches = collectFirstPageErasePatches(state.layers, base, firstPageErasePatches)
  scope.launch {
    try {
      val batch =
        DirectStudioFontActions.buildAutoPaginatedBatch(
          page, base, state.availableFonts, state.selectedFont, fontCatalog,
          base.alignment, base.isBold, base.isItalic, state.effectiveCoverRgb, chunks, true, mergedPatches,
        )
      cb(batch)
    } finally {
      state.isApplying = false
    }
  }
}

/** Convierte una selección táctil por rango OCR en un cuadro editable y abre el cursor en vivo. */
internal fun applyOcrRangeEdit(
  state: DirectStudioStateHolder,
  fontCatalog: PdfFontCatalogManager,
  detectedLines: List<DetectedPdfTextLine>,
  selection: com.nextscan.app.data.ocr.OcrFragmentSelection,
) {
  val ordered =
    com.nextscan.app.data.ocr.OcrRangeSelectionEngine.sortLinesInReadingOrder(
      detectedLines.filterNot { ln ->
        DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, state.layers)
      },
    )
  val slices = com.nextscan.app.data.ocr.OcrRangeSelectionEngine.computeSelectedSlices(ordered, selection)
  val dom = slices.maxByOrNull { it.sliceText.length }?.line ?: return
  state.userManuallyPickedStyle = true
  val (matched, missing) = fontCatalog.matchDetectedPdfFont(dom.fontFamily, dom.familyClass)
  state.selectedFont = matched
  state.missingExternalFont = missing
  state.detectedInkRgb = dom.colorRgb
  val plan =
    com.nextscan.app.data.ocr.OcrRangeSelectionEngine.buildRangeEditPlan(
      orderedLines = ordered,
      selection = selection,
      matchedFont = matched,
      coverRgb = state.effectiveCoverRgb,
    ) ?: return
  state.activeRangeSelection = null
  state.commitLayers(state.layers + plan.erasePatches + plan.textBox, selectId = plan.textBox.id, recordHistory = true)
  state.startInlineTextEdit(plan.textBox.id)
}

/** Borra únicamente los renglones o fragmentos del rango OCR seleccionado usando parches tono papel. */
internal fun applyOcrRangeErase(
  state: DirectStudioStateHolder,
  detectedLines: List<DetectedPdfTextLine>,
  selection: com.nextscan.app.data.ocr.OcrFragmentSelection,
) {
  val ordered =
    com.nextscan.app.data.ocr.OcrRangeSelectionEngine.sortLinesInReadingOrder(
      detectedLines.filterNot { ln ->
        DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, state.layers)
      },
    )
  val patches =
    com.nextscan.app.data.ocr.OcrRangeSelectionEngine.buildRangeErasePatches(
      orderedLines = ordered,
      selection = selection,
      coverRgb = state.effectiveCoverRgb,
    )
  if (patches.isEmpty()) return
  state.activeRangeSelection = null
  state.commitLayers(state.layers + patches, selectId = null, recordHistory = true)
}

/** Copia al portapapeles el texto exacto del rango OCR seleccionado. */
internal fun copyOcrRangeText(
  context: android.content.Context,
  detectedLines: List<DetectedPdfTextLine>,
  layers: List<PageComposerLayer>,
  selection: com.nextscan.app.data.ocr.OcrFragmentSelection,
  onNotice: (String, Boolean) -> Unit,
  strings: com.nextscan.app.ui.theme.NextScanStrings,
) {
  val ordered =
    com.nextscan.app.data.ocr.OcrRangeSelectionEngine.sortLinesInReadingOrder(
      detectedLines.filterNot { ln ->
        DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, layers)
      },
    )
  val text = com.nextscan.app.data.ocr.OcrRangeSelectionEngine.extractSelectedText(ordered, selection)
  if (text.isBlank()) return
  writePlainTextToClipboard(context, text)
  onNotice(strings.tr("Sección copiada al portapapeles.", "Selection copied to clipboard."), false)
}

