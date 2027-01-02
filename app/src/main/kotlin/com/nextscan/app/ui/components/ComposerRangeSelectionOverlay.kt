package com.nextscan.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.ocr.DetectedPdfParagraph
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.rememberReducedMotionEnabled
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Renderiza las guías interactivas de texto OCR sobre la hoja según el modo activo:
 * párrafos completos, renglones sueltos o selección táctil por sección con tiradores de arrastre.
 */
@Composable
internal fun ComposerDetectedGuidesLayer(
  selectionMode: PageSelectionMode,
  detectedLines: List<DetectedPdfTextLine>,
  detectedParagraphs: List<DetectedPdfParagraph>,
  layers: List<PageComposerLayer>,
  fittedRect: Rect,
  canvasZoom: Float,
  primary: Color,
  activeRangeSelection: OcrFragmentSelection?,
  onSelectDetectedParagraph: ((DetectedPdfParagraph) -> Unit)?,
  onSelectDetectedLine: (DetectedPdfTextLine) -> Unit,
  onRangeSelectionChange: (OcrFragmentSelection?) -> Unit,
  onEditRangeSelection: (OcrFragmentSelection) -> Unit,
  onEraseRangeSelection: (OcrFragmentSelection) -> Unit,
  onCopyRangeSelection: (OcrFragmentSelection) -> Unit,
  renderRangeControlsExternally: Boolean = false,
  isRangeHandleDraggingExternal: Boolean = false,
  hasSelectedLayer: Boolean = false,
) {
  val density = LocalDensity.current
  when (selectionMode) {
    PageSelectionMode.HIDDEN -> Unit
    PageSelectionMode.RANGE -> {
      ComposerRangeSelectionOverlay(
        detectedLines = detectedLines,
        layers = layers,
        fittedRect = fittedRect,
        canvasZoom = canvasZoom,
        primary = primary,
        selection = activeRangeSelection,
        onSelectionChange = onRangeSelectionChange,
        onEditSelection = onEditRangeSelection,
        onEraseSelection = onEraseRangeSelection,
        onCopySelection = onCopyRangeSelection,
        renderControlsExternally = renderRangeControlsExternally,
        includeCoveredLines = true,
        isAnyHandleDraggingExternal = isRangeHandleDraggingExternal,
      )
    }
    PageSelectionMode.PARAGRAPHS, PageSelectionMode.LINES -> {
      val useParagraphs = selectionMode == PageSelectionMode.PARAGRAPHS && detectedParagraphs.isNotEmpty() && onSelectDetectedParagraph != null
      val guideBg = if (hasSelectedLayer) Color.Transparent else primary.copy(alpha = 0.015f)
      val guideBorder = if (hasSelectedLayer) Color.Transparent else primary.copy(alpha = 0.16f)
      val guideStroke = if (hasSelectedLayer) 0.dp else 0.55.dp
      if (useParagraphs) {
        detectedParagraphs.forEachIndexed { idx, para ->
          if (DirectStudioFontActions.isGuideCoveredByLayers(para.xNorm, para.yNorm, para.widthNorm, para.heightNorm, layers)) return@forEachIndexed
          val lx = (fittedRect.left + para.xNorm * fittedRect.width).roundToInt()
          val ly = (fittedRect.top + para.yNorm * fittedRect.height).roundToInt()
          val lw = with(density) { (fittedRect.width * para.widthNorm).toDp().coerceAtLeast(18.dp) }
          val lh = with(density) { (fittedRect.height * para.heightNorm).toDp().coerceAtLeast(12.dp) }
          Box(
            modifier = Modifier.zIndex(0.4f).offset { IntOffset(lx, ly) }.size(lw, lh)
              .background(guideBg, RoundedCornerShape(4.dp))
              .then(if (guideStroke > 0.dp) Modifier.border(guideStroke, guideBorder, RoundedCornerShape(4.dp)) else Modifier)
              .clickable { onSelectDetectedParagraph(para) }.testTag("linea_detectada_$idx"),
          )
        }
      } else {
        detectedLines.forEachIndexed { idx, ln ->
          if (DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, layers)) return@forEachIndexed
          val lx = (fittedRect.left + ln.xNorm * fittedRect.width).roundToInt()
          val ly = (fittedRect.top + ln.yNorm * fittedRect.height).roundToInt()
          val lw = with(density) { (fittedRect.width * ln.widthNorm).toDp().coerceAtLeast(14.dp) }
          val lh = with(density) { (fittedRect.height * ln.heightNorm).toDp().coerceAtLeast(8.dp) }
          Box(
            modifier = Modifier.zIndex(0.4f).offset { IntOffset(lx, ly) }.size(lw, lh)
              .background(guideBg, RoundedCornerShape(2.dp))
              .then(if (guideStroke > 0.dp) Modifier.border(guideStroke, guideBorder, RoundedCornerShape(2.dp)) else Modifier)
              .clickable { onSelectDetectedLine(ln) }.testTag("linea_detectada_$idx"),
          )
        }
      }
    }
  }
}

/**
 * Superposición de selección táctil precisa por rango/fragmento sobre los bloques OCR fraccionados.
 * Cuando [renderControlsExternally] es `true`, las guías y los resaltados permanecen anclados a los
 * píxeles del papel dentro del zoom mientras `ComposerRangeScreenControls` dibuja los tiradores y la
 * barra flotante inteligente fuera del recorte del lienzo.
 */
@Composable
internal fun ComposerRangeSelectionOverlay(
  detectedLines: List<DetectedPdfTextLine>,
  layers: List<PageComposerLayer>,
  fittedRect: Rect,
  canvasZoom: Float,
  primary: Color,
  selection: OcrFragmentSelection?,
  onSelectionChange: (OcrFragmentSelection?) -> Unit,
  onEditSelection: (OcrFragmentSelection) -> Unit,
  onEraseSelection: (OcrFragmentSelection) -> Unit,
  onCopySelection: (OcrFragmentSelection) -> Unit,
  renderControlsExternally: Boolean = false,
  includeCoveredLines: Boolean = false,
  isAnyHandleDraggingExternal: Boolean = false,
) {
  val density = LocalDensity.current
  val view = LocalView.current
  val hapticSink = LocalRangeHapticSink.current
  val reducedMotion = rememberReducedMotionEnabled()
  val orderedLines = remember(detectedLines, layers, includeCoveredLines) {
    resolveSelectableRangeLines(detectedLines, layers, includeCoveredLines)
  }
  if (orderedLines.isEmpty() || fittedRect.width <= 1f || fittedRect.height <= 1f) return

  val normalized = remember(orderedLines, selection) {
    OcrRangeSelectionEngine.normalizeSelection(selection, orderedLines)
  }
  val slices = remember(orderedLines, normalized) {
    OcrRangeSelectionEngine.computeSelectedSlices(orderedLines, normalized)
  }
  var startHandleDragging by remember { mutableStateOf(false) }
  var endHandleDragging by remember { mutableStateOf(false) }
  val isAnyHandleDragging = startHandleDragging || endHandleDragging || isAnyHandleDraggingExternal
  val sliceFillAlpha by animateFloatAsState(
    targetValue = if (isAnyHandleDragging) 0.34f else 0.24f,
    animationSpec = if (reducedMotion) tween(0) else tween(140),
    label = "sliceFillAlpha",
  )
  val sliceBorderAlpha by animateFloatAsState(
    targetValue = if (isAnyHandleDragging) 0.96f else 0.72f,
    animationSpec = if (reducedMotion) tween(0) else tween(140),
    label = "sliceBorderAlpha",
  )

  orderedLines.forEachIndexed { idx, ln ->
    val lx = (fittedRect.left + ln.xNorm * fittedRect.width).roundToInt()
    val ly = (fittedRect.top + ln.yNorm * fittedRect.height).roundToInt()
    val lw = with(density) { (fittedRect.width * ln.widthNorm).toDp().coerceAtLeast(16.dp) }
    val lh = with(density) { (fittedRect.height * ln.heightNorm).toDp().coerceAtLeast(10.dp) }
    Box(
      modifier =
        Modifier
          .zIndex(900f)
          .offset { IntOffset(lx, ly) }
          .size(width = lw, height = lh)
          .background(primary.copy(alpha = 0.04f), RoundedCornerShape(2.dp))
          .border(0.65.dp, primary.copy(alpha = 0.30f), RoundedCornerShape(2.dp))
          .clickable {
            view.performHapticFeedback(resolveRangeHapticConstant(RangeSelectionHapticEvent.SELECTION_INIT))
            hapticSink?.invoke(RangeSelectionHapticEvent.SELECTION_INIT)
            onSelectionChange(OcrRangeSelectionEngine.createInitialSelectionForLine(orderedLines, idx))
          }
          .testTag("linea_rango_ocr_$idx"),
    )
  }

  if (normalized == null || slices.isEmpty()) return

  val sliceBorderWidth = if (isAnyHandleDragging) 1.6.dp else 1.1.dp
  slices.forEachIndexed { sIdx, slice ->
    val sx = (fittedRect.left + slice.xNorm * fittedRect.width).roundToInt()
    val sy = (fittedRect.top + slice.line.yNorm * fittedRect.height).roundToInt()
    val sw = with(density) { (fittedRect.width * slice.widthNorm).toDp().coerceAtLeast(12.dp) }
    val sh = with(density) { (fittedRect.height * slice.line.heightNorm).toDp().coerceAtLeast(10.dp) }
    Box(
      modifier =
        Modifier
          .zIndex(901f)
          .offset { IntOffset(sx, sy) }
          .size(width = sw, height = sh)
          .background(primary.copy(alpha = sliceFillAlpha), RoundedCornerShape(3.dp))
          .border(sliceBorderWidth, primary.copy(alpha = sliceBorderAlpha), RoundedCornerShape(3.dp))
          .testTag("resaltado_rango_ocr_$sIdx"),
    )
  }

  if (renderControlsExternally) return

  val firstSlice = slices.first()
  val lastSlice = slices.last()
  val handleSizePx = with(density) { 48.dp.toPx() }
  val latestSelection by rememberUpdatedState(normalized)
  val latestOnChange by rememberUpdatedState(onSelectionChange)

  RangeDragHandle(
    anchorXNorm = firstSlice.xNorm,
    anchorYNorm = firstSlice.line.yNorm,
    lineHeightNorm = firstSlice.line.heightNorm,
    fittedRect = fittedRect,
    handleSizePx = handleSizePx,
    canvasZoom = canvasZoom,
    primary = primary,
    isEndHandle = false,
    tag = "manija_rango_inicio",
    desc = tr("Tirador inicial de selección", "Start selection handle"),
    fixedAnchorProvider = { latestSelection.end },
    currentMovingAnchorProvider = { latestSelection.start },
    onDragStateChange = { startHandleDragging = it },
    onDragWithFixedAnchor = { fixedEnd, nextX, nextY ->
      val moving = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(orderedLines, nextX, nextY, isEndHandle = false)
      if (moving != null) {
        latestOnChange(OcrRangeSelectionEngine.normalizeSelection(OcrFragmentSelection(moving, fixedEnd), orderedLines))
      }
      moving
    },
  )

  RangeDragHandle(
    anchorXNorm = (lastSlice.xNorm + lastSlice.widthNorm).coerceAtMost(0.995f),
    anchorYNorm = (lastSlice.line.yNorm + lastSlice.line.heightNorm).coerceAtMost(0.985f),
    lineHeightNorm = lastSlice.line.heightNorm,
    fittedRect = fittedRect,
    handleSizePx = handleSizePx,
    canvasZoom = canvasZoom,
    primary = primary,
    isEndHandle = true,
    tag = "manija_rango_fin",
    desc = tr("Tirador final de selección", "End selection handle"),
    fixedAnchorProvider = { latestSelection.start },
    currentMovingAnchorProvider = { latestSelection.end },
    onDragStateChange = { endHandleDragging = it },
    onDragWithFixedAnchor = { fixedStart, nextX, nextY ->
      val moving = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(orderedLines, nextX, nextY, isEndHandle = true)
      if (moving != null) {
        latestOnChange(OcrRangeSelectionEngine.normalizeSelection(OcrFragmentSelection(fixedStart, moving), orderedLines))
      }
      moving
    },
  )

  val barHeightPx = with(density) { 56.dp.toPx() }
  val selTopPx = fittedRect.top + firstSlice.line.yNorm * fittedRect.height
  val selBottomPx = fittedRect.top + (lastSlice.line.yNorm + lastSlice.line.heightNorm) * fittedRect.height
  val barOffset =
    computeSmartRangeBarPlacement(
      selScreenTop = selTopPx,
      selScreenBottom = selBottomPx,
      selScreenCenterX = fittedRect.left + fittedRect.width * 0.5f,
      viewportW = fittedRect.right,
      viewportH = fittedRect.bottom,
      barWidthPx = (fittedRect.width - 16f).coerceIn(220f, with(density) { 340.dp.toPx() }),
      barHeightPx = barHeightPx,
      clearancePx = with(density) { 26.dp.toPx() },
      edgeMarginPx = (fittedRect.top + 4f).coerceAtLeast(4f),
    )
  val maxBarWidth = with(density) { (fittedRect.width - 16f).toDp().coerceAtLeast(220.dp) }

  if (isAnyHandleDragging) {
    val totalChars = remember(slices) { slices.sumOf { it.sliceText.length } }
    val badgeY = (selTopPx - with(density) { 38.dp.toPx() }).coerceAtLeast(fittedRect.top + 4f)
    RangeActiveDragBadge(lineCount = slices.size, charCount = totalChars, offset = IntOffset(barOffset.x, badgeY.roundToInt()))
  } else {
    RangeSelectionActionBar(
      lineCount = slices.size,
      offset = barOffset,
      maxWidth = maxBarWidth,
      onEdit = { onEditSelection(normalized) },
      onErase = { onEraseSelection(normalized) },
      onCopy = { onCopySelection(normalized) },
      onCancel = { onSelectionChange(null) },
    )
  }
}
