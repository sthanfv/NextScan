package com.nextscan.app.ui.components

import android.content.Context
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DetectedPdfParagraph
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.NextScanStrings

/**
 * Cambia de modo de selección OCR limpiando cualquier estado competidor al entrar en `RANGE`
 * (edición inline activa, capa seleccionada, paneles de estilo y barra inferior de herramientas).
 */
internal fun selectStudioPageMode(
  state: DirectStudioStateHolder,
  mode: PageSelectionMode,
) {
  if (mode == PageSelectionMode.RANGE) {
    if (state.isInlineEditingText) finishInlineEditWithAutoFit(state)
    state.selectedLayerId = null
    state.showStyleSheet = false
    state.showVectorStyleSheet = false
    state.showQuickPositionBar = false
    state.multiSelectActive = false
    state.multiSelectedIds = emptySet()
    state.showBottomDockInRange = false
  } else {
    state.activeRangeSelection = null
    state.showBottomDockInRange = false
  }
  state.selectionMode = mode
}

/**
 * Devuelve los renglones OCR en orden de lectura. En modo `RANGE` se conservan también los
 * renglones cubiertos por capas previas para que el usuario nunca "pierda" líneas al seleccionar.
 */
internal fun resolveSelectableRangeLines(
  detectedLines: List<DetectedPdfTextLine>,
  layers: List<PageComposerLayer>,
  includeCoveredLines: Boolean = true,
): List<DetectedPdfTextLine> {
  val source =
    if (includeCoveredLines) detectedLines
    else {
      detectedLines.filterNot { ln ->
        DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, layers)
      }
    }
  return OcrRangeSelectionEngine.sortLinesInReadingOrder(source)
}

/** Convierte una selección táctil por rango OCR en un cuadro editable y abre el cursor en vivo. */
internal fun applyOcrRangeEdit(
  state: DirectStudioStateHolder,
  fontCatalog: PdfFontCatalogManager,
  detectedLines: List<DetectedPdfTextLine>,
  selection: OcrFragmentSelection,
  overrideText: String? = null,
) {
  val ordered = resolveSelectableRangeLines(detectedLines, state.layers, includeCoveredLines = true)
  val slices = OcrRangeSelectionEngine.computeSelectedSlices(ordered, selection)
  val dom = slices.maxByOrNull { it.sliceText.length }?.line ?: return
  state.userManuallyPickedStyle = true
  val (matched, missing) = fontCatalog.matchDetectedPdfFont(dom.fontFamily, dom.familyClass)
  state.selectedFont = matched
  state.missingExternalFont = missing
  state.detectedInkRgb = dom.colorRgb
  val plan =
    OcrRangeSelectionEngine.buildRangeEditPlan(
      orderedLines = ordered,
      selection = selection,
      matchedFont = matched,
      coverRgb = state.effectiveCoverRgb,
    ) ?: return
  val finalBox =
    if (overrideText != null) autoFitTextBoxToContent(plan.textBox.copy(text = overrideText))
    else plan.textBox
  state.activeRangeSelection = null
  state.showBottomDockInRange = false
  state.selectionMode = PageSelectionMode.PARAGRAPHS
  state.commitLayers(state.layers + plan.erasePatches + finalBox, selectId = finalBox.id, recordHistory = true)
  state.startInlineTextEdit(finalBox.id)
}

/**
 * Extrae el tramo OCR seleccionado, cubre el original con tono de papel y crea un [PageComposerLayer.TextBox]
 * con negrita o color aplicado en un solo toque (sin pintar resaltadores encima).
 */
internal fun applyOcrRangeQuickStyle(
  state: DirectStudioStateHolder,
  fontCatalog: PdfFontCatalogManager,
  detectedLines: List<DetectedPdfTextLine>,
  selection: OcrFragmentSelection,
  forceBold: Boolean? = null,
  forceTextRgb: Int? = null,
) {
  val ordered = resolveSelectableRangeLines(detectedLines, state.layers, includeCoveredLines = true)
  val slices = OcrRangeSelectionEngine.computeSelectedSlices(ordered, selection)
  val dom = slices.maxByOrNull { it.sliceText.length }?.line ?: return
  state.userManuallyPickedStyle = true
  val (matched, missing) = fontCatalog.matchDetectedPdfFont(dom.fontFamily, dom.familyClass)
  state.selectedFont = matched
  state.missingExternalFont = missing
  state.detectedInkRgb = forceTextRgb ?: dom.colorRgb
  val plan =
    OcrRangeSelectionEngine.buildRangeEditPlan(
      orderedLines = ordered,
      selection = selection,
      matchedFont = matched,
      coverRgb = state.effectiveCoverRgb,
    ) ?: return
  val nextBold = forceBold ?: !plan.textBox.isBold
  val isPartialSingleLine = slices.size == 1 && !slices.first().isFullLine
  val widenedWidth =
    if (isPartialSingleLine && nextBold) {
      (plan.textBox.widthNorm * 1.14f)
        .coerceAtLeast(plan.textBox.widthNorm + 0.012f)
        .coerceAtMost((0.995f - plan.textBox.xNorm).coerceAtLeast(plan.textBox.widthNorm))
    } else {
      plan.textBox.widthNorm
    }
  val styledBox =
    autoFitTextBoxToContent(
      plan.textBox.copy(
        widthNorm = widenedWidth,
        isBold = nextBold,
        textRgb = forceTextRgb?.and(0xFFFFFF) ?: plan.textBox.textRgb,
      ),
    )
  state.activeRangeSelection = null
  state.showBottomDockInRange = false
  state.selectionMode = PageSelectionMode.PARAGRAPHS
  state.commitLayers(state.layers + plan.erasePatches + styledBox, selectId = styledBox.id, recordHistory = true)
}

/** Reemplaza el rango OCR seleccionado directamente con el texto saneado del portapapeles. */
internal fun applyOcrRangeReplaceFromClipboard(
  context: Context,
  state: DirectStudioStateHolder,
  fontCatalog: PdfFontCatalogManager,
  detectedLines: List<DetectedPdfTextLine>,
  selection: OcrFragmentSelection,
  onNotice: (String, Boolean) -> Unit,
  strings: NextScanStrings,
) {
  val (clipText, truncated) = readSanitizedClipboardText(context)
  if (clipText.isBlank()) {
    onNotice(strings.tr("El portapapeles no tiene texto para reemplazar.", "Clipboard has no text to replace with."), true)
    return
  }
  applyOcrRangeEdit(state, fontCatalog, detectedLines, selection, overrideText = clipText)
  val msg =
    if (truncated) {
      strings.tr("Sección reemplazada (texto recortado al límite seguro).", "Selection replaced (text trimmed to safe limit).")
    } else {
      strings.tr("Sección reemplazada desde el portapapeles.", "Selection replaced from clipboard.")
    }
  onNotice(msg, false)
}

/** Borra únicamente los renglones o fragmentos del rango OCR seleccionado usando parches tono papel. */
internal fun applyOcrRangeErase(
  state: DirectStudioStateHolder,
  detectedLines: List<DetectedPdfTextLine>,
  selection: OcrFragmentSelection,
) {
  val ordered = resolveSelectableRangeLines(detectedLines, state.layers, includeCoveredLines = true)
  val patches =
    OcrRangeSelectionEngine.buildRangeErasePatches(
      orderedLines = ordered,
      selection = selection,
      coverRgb = state.effectiveCoverRgb,
    )
  if (patches.isEmpty()) return
  state.activeRangeSelection = null
  state.commitLayers(state.layers + patches, selectId = null, recordHistory = true)
}

/** Copia al portapapeles el texto exacto del rango OCR seleccionado (marcado como sensible en API 33+). */
internal fun copyOcrRangeText(
  context: Context,
  detectedLines: List<DetectedPdfTextLine>,
  layers: List<PageComposerLayer>,
  selection: OcrFragmentSelection,
  onNotice: (String, Boolean) -> Unit,
  strings: NextScanStrings,
) {
  val ordered = resolveSelectableRangeLines(detectedLines, layers, includeCoveredLines = true)
  val text = OcrRangeSelectionEngine.extractSelectedText(ordered, selection)
  if (text.isBlank()) return
  writePlainTextToClipboard(context, text)
  onNotice(strings.tr("Sección copiada al portapapeles.", "Selection copied to clipboard."), false)
}

/** Expande la selección actual al párrafo contiguo o inicia la selección sobre el párrafo pulsado. */
internal fun expandRangeSelectionToParagraph(
  state: DirectStudioStateHolder,
  detectedLines: List<DetectedPdfTextLine>,
  paragraphs: List<DetectedPdfParagraph>,
  selection: OcrFragmentSelection,
) {
  val ordered = resolveSelectableRangeLines(detectedLines, state.layers, includeCoveredLines = true)
  val expanded = OcrRangeSelectionEngine.expandSelectionToParagraph(ordered, paragraphs, selection) ?: return
  state.activeRangeSelection = expanded
}

/** Selecciona todos los renglones OCR detectados en la hoja dentro del modo de rango. */
internal fun selectAllLinesInRangeMode(
  state: DirectStudioStateHolder,
  detectedLines: List<DetectedPdfTextLine>,
) {
  val ordered = resolveSelectableRangeLines(detectedLines, state.layers, includeCoveredLines = true)
  val all = OcrRangeSelectionEngine.selectAllLinesRange(ordered) ?: return
  state.activeRangeSelection = all
}

/**
 * Inicia selección táctil por rango al mantener pulsado directamente sobre un renglón OCR,
 * evitando tener que buscar primero el selector de modo en la barra superior.
 */
internal fun tryStartRangeSelectionAtNormPoint(
  state: DirectStudioStateHolder,
  detectedLines: List<DetectedPdfTextLine>,
  xNorm: Float,
  yNorm: Float,
): Boolean {
  if (detectedLines.isEmpty()) return false
  val ordered = resolveSelectableRangeLines(detectedLines, state.layers, includeCoveredLines = true)
  val hitIdx =
    ordered.indexOfFirst { ln ->
      xNorm in (ln.xNorm - 0.02f)..(ln.xNorm + ln.widthNorm + 0.02f) &&
        yNorm in (ln.yNorm - 0.015f)..(ln.yNorm + ln.heightNorm + 0.015f)
    }
  if (hitIdx < 0) return false
  selectStudioPageMode(state, PageSelectionMode.RANGE)
  state.activeRangeSelection = OcrRangeSelectionEngine.createInitialSelectionForLine(ordered, hitIdx)
  return true
}
