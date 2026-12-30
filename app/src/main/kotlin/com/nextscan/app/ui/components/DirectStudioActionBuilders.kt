package com.nextscan.app.ui.components

import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer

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
      state.selectedLayerId = ensureActiveTextBox().id
      state.showTextBubble = true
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
