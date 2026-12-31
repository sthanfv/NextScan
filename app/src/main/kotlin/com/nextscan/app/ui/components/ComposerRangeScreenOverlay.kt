package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.ui.theme.tr
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Posición inteligente en coordenadas de pantalla para la barra flotante de selección OCR:
 * prefiere ubicarse sobre la selección centrada horizontalmente, se voltea debajo cuando falta
 * espacio arriba y siempre permanece dentro de márgenes seguros sin tapar ambos tiradores.
 */
internal fun computeSmartRangeBarPlacement(
  selScreenTop: Float,
  selScreenBottom: Float,
  selScreenCenterX: Float,
  viewportW: Float,
  viewportH: Float,
  barWidthPx: Float,
  barHeightPx: Float,
  clearancePx: Float,
  edgeMarginPx: Float,
): IntOffset {
  val safeMaxX = (viewportW - barWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
  val safeMaxY = (viewportH - barHeightPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
  val x = (selScreenCenterX - barWidthPx * 0.5f).coerceIn(edgeMarginPx, safeMaxX)
  val aboveY = selScreenTop - barHeightPx - clearancePx
  val belowY = selScreenBottom + clearancePx
  val y =
    when {
      aboveY >= edgeMarginPx -> aboveY
      belowY + barHeightPx <= viewportH - edgeMarginPx -> belowY
      else -> edgeMarginPx
    }.coerceIn(edgeMarginPx, safeMaxY)
  return IntOffset(x.roundToInt(), y.roundToInt())
}

/**
 * Controles de selección OCR renderizados **en espacio de pantalla** (fuera del `graphicsLayer` con
 * zoom/recorte del lienzo) para garantizar tiradores nítidos de `48 dp`, lupa en vivo,
 * auto-scroll suave en los bordes y barra flotante inteligente Liquid Glass.
 */
@Composable
internal fun ComposerRangeScreenControls(
  orderedLines: List<DetectedPdfTextLine>,
  fittedRect: Rect,
  viewportSize: IntSize,
  displayZoom: Float,
  displayPanX: Float,
  displayPanY: Float,
  primary: Color,
  selection: OcrFragmentSelection?,
  onSelectionChange: (OcrFragmentSelection?) -> Unit,
  onEditSelection: (OcrFragmentSelection) -> Unit,
  onReplaceSelection: ((OcrFragmentSelection) -> Unit)? = null,
  onEraseSelection: (OcrFragmentSelection) -> Unit,
  onCopySelection: (OcrFragmentSelection) -> Unit,
  onExpandToParagraph: ((OcrFragmentSelection) -> Unit)? = null,
  onSelectAllLines: (() -> Unit)? = null,
  onExitRangeMode: (() -> Unit)? = null,
  onRevealBottomDock: (() -> Unit)? = null,
  onDragFocusNormChange: ((Pair<Float, Float>?) -> Unit)? = null,
  onEdgeAutoScroll: ((Float) -> Unit)? = null,
  onAnyHandleDraggingChange: ((Boolean) -> Unit)? = null,
) {
  if (viewportSize.width <= 0 || viewportSize.height <= 0 || fittedRect.width <= 1f || fittedRect.height <= 1f) return
  val density = LocalDensity.current
  val normalized = remember(orderedLines, selection) {
    OcrRangeSelectionEngine.normalizeSelection(selection, orderedLines)
  }
  val slices = remember(orderedLines, normalized) {
    OcrRangeSelectionEngine.computeSelectedSlices(orderedLines, normalized)
  }

  var startHandleDragging by remember { mutableStateOf(false) }
  var endHandleDragging by remember { mutableStateOf(false) }
  val isAnyHandleDragging = startHandleDragging || endHandleDragging
  var activeDragScreenY by remember { mutableFloatStateOf(-1f) }
  val latestEdgeScroll by rememberUpdatedState(onEdgeAutoScroll)
  val latestDragNotify by rememberUpdatedState(onAnyHandleDraggingChange)

  LaunchedEffect(isAnyHandleDragging) {
    latestDragNotify?.invoke(isAnyHandleDragging)
    if (!isAnyHandleDragging) activeDragScreenY = -1f
  }

  val edgeThresholdPx = with(density) { 52.dp.toPx() }
  LaunchedEffect(isAnyHandleDragging, activeDragScreenY, viewportSize.height) {
    val cb = latestEdgeScroll ?: return@LaunchedEffect
    while (isAnyHandleDragging && activeDragScreenY >= 0f) {
      val distTop = activeDragScreenY
      val distBottom = viewportSize.height - activeDragScreenY
      val dy =
        when {
          distTop < edgeThresholdPx -> ((edgeThresholdPx - distTop) / edgeThresholdPx) * 14f
          distBottom < edgeThresholdPx -> -((edgeThresholdPx - distBottom) / edgeThresholdPx) * 14f
          else -> 0f
        }
      if (dy != 0f) cb(dy)
      delay(16L)
    }
  }

  Box(modifier = Modifier.fillMaxSize().zIndex(1200f)) {
    if (normalized == null || slices.isEmpty()) {
      RangeSelectionEmptyHintPill(
        hasLines = orderedLines.isNotEmpty(),
        onRevealTools = onRevealBottomDock,
        onExit = onExitRangeMode,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
      )
      return@Box
    }

    val firstSlice = slices.first()
    val lastSlice = slices.last()
    val startLocalX = fittedRect.left + firstSlice.xNorm * fittedRect.width
    val startLocalY = fittedRect.top + firstSlice.line.yNorm * fittedRect.height
    val endLocalX = fittedRect.left + (lastSlice.xNorm + lastSlice.widthNorm).coerceAtMost(0.995f) * fittedRect.width
    val endLocalY = fittedRect.top + (lastSlice.line.yNorm + lastSlice.line.heightNorm).coerceAtMost(0.985f) * fittedRect.height

    val startScreen = pageLocalToScreen(startLocalX, startLocalY, viewportSize, displayZoom, displayPanX, displayPanY)
    val endScreen = pageLocalToScreen(endLocalX, endLocalY, viewportSize, displayZoom, displayPanX, displayPanY)
    val handleSizePx = with(density) { 48.dp.toPx() }
    val latestSelection by rememberUpdatedState(normalized)
    val latestOnChange by rememberUpdatedState(onSelectionChange)

    RangeDragHandle(
      anchorXNorm = firstSlice.xNorm,
      anchorYNorm = firstSlice.line.yNorm,
      lineHeightNorm = firstSlice.line.heightNorm,
      fittedRect = fittedRect,
      handleSizePx = handleSizePx,
      canvasZoom = displayZoom,
      primary = primary,
      isEndHandle = false,
      tag = "manija_rango_inicio",
      desc = tr("Tirador inicial de selección", "Start selection handle"),
      screenPosition = startScreen,
      dragDeltaScale = displayZoom.coerceAtLeast(1f),
      fixedAnchorProvider = { latestSelection.end },
      currentMovingAnchorProvider = { latestSelection.start },
      onDragStateChange = { startHandleDragging = it },
      onDragFocusNormChange = onDragFocusNormChange,
      onDragScreenYChange = { y -> activeDragScreenY = y ?: -1f },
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
      canvasZoom = displayZoom,
      primary = primary,
      isEndHandle = true,
      tag = "manija_rango_fin",
      desc = tr("Tirador final de selección", "End selection handle"),
      screenPosition = endScreen,
      dragDeltaScale = displayZoom.coerceAtLeast(1f),
      fixedAnchorProvider = { latestSelection.start },
      currentMovingAnchorProvider = { latestSelection.end },
      onDragStateChange = { endHandleDragging = it },
      onDragFocusNormChange = onDragFocusNormChange,
      onDragScreenYChange = { y -> activeDragScreenY = y ?: -1f },
      onDragWithFixedAnchor = { fixedStart, nextX, nextY ->
        val moving = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(orderedLines, nextX, nextY, isEndHandle = true)
        if (moving != null) {
          latestOnChange(OcrRangeSelectionEngine.normalizeSelection(OcrFragmentSelection(fixedStart, moving), orderedLines))
        }
        moving
      },
    )

    val selTop = minOf(startScreen.y, endScreen.y)
    val selBottom = maxOf(startScreen.y, endScreen.y)
    val selCenterX = (startScreen.x + endScreen.x) * 0.5f
    val edgeMarginPx = with(density) { 8.dp.toPx() }
    val clearancePx = with(density) { 30.dp.toPx() }
    val maxBarWidthPx = (viewportSize.width - edgeMarginPx * 2f).coerceAtLeast(with(density) { 220.dp.toPx() })
    val maxBarWidthDp = with(density) { maxBarWidthPx.toDp() }

    if (isAnyHandleDragging) {
      val totalChars = remember(slices) { slices.sumOf { it.sliceText.length } }
      val badgeOffset =
        computeSmartRangeBarPlacement(
          selScreenTop = selTop,
          selScreenBottom = selBottom,
          selScreenCenterX = selCenterX,
          viewportW = viewportSize.width.toFloat(),
          viewportH = viewportSize.height.toFloat(),
          barWidthPx = with(density) { 150.dp.toPx() },
          barHeightPx = with(density) { 30.dp.toPx() },
          clearancePx = with(density) { 38.dp.toPx() },
          edgeMarginPx = edgeMarginPx,
        )
      RangeActiveDragBadge(lineCount = slices.size, charCount = totalChars, offset = badgeOffset)
    } else {
      val estBarWidthPx = maxBarWidthPx.coerceAtMost(with(density) { 340.dp.toPx() })
      val barOffset =
        computeSmartRangeBarPlacement(
          selScreenTop = selTop,
          selScreenBottom = selBottom,
          selScreenCenterX = selCenterX,
          viewportW = viewportSize.width.toFloat(),
          viewportH = viewportSize.height.toFloat(),
          barWidthPx = estBarWidthPx,
          barHeightPx = with(density) { 54.dp.toPx() },
          clearancePx = clearancePx,
          edgeMarginPx = edgeMarginPx,
        )
      RangeSelectionActionBar(
        lineCount = slices.size,
        offset = barOffset,
        maxWidth = maxBarWidthDp,
        onEdit = { onEditSelection(normalized) },
        onReplace = onReplaceSelection?.let { cb -> { cb(normalized) } },
        onErase = { onEraseSelection(normalized) },
        onCopy = { onCopySelection(normalized) },
        onExpandParagraph = onExpandToParagraph?.let { cb -> { cb(normalized) } },
        onSelectAll = onSelectAllLines,
        onCancel = { onSelectionChange(null) },
      )
    }
  }
}
