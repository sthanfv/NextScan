package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.ui.theme.tr
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ActiveRangeHandle { START, END }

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
 * auto-desplazamiento continuo con re-proyección en tiempo real de la selección al acercar la gota
 * a cualquier borde y barra flotante inteligente Liquid Glass.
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
  onQuickBoldSelection: ((OcrFragmentSelection) -> Unit)? = null,
  onQuickColorSelection: ((OcrFragmentSelection, Int) -> Unit)? = null,
  onExpandToParagraph: ((OcrFragmentSelection) -> Unit)? = null,
  onSelectAllLines: (() -> Unit)? = null,
  onExitRangeMode: (() -> Unit)? = null,
  onRevealBottomDock: (() -> Unit)? = null,
  onDragFocusNormChange: ((Pair<Float, Float>?) -> Unit)? = null,
  onEdgeAutoScroll: ((Float) -> Unit)? = null,
  onEdgeAutoScrollDelta: ((dxPx: Float, dyPx: Float) -> Offset)? = null,
  onAnyHandleDraggingChange: ((Boolean) -> Unit)? = null,
) {
  if (viewportSize.width <= 0 || viewportSize.height <= 0 || fittedRect.width <= 1f || fittedRect.height <= 1f) return
  val density = LocalDensity.current
  val view = LocalView.current
  val hapticSink = LocalRangeHapticSink.current
  val normalized = remember(orderedLines, selection) {
    OcrRangeSelectionEngine.normalizeSelection(selection, orderedLines)
  }
  val slices = remember(orderedLines, normalized) {
    OcrRangeSelectionEngine.computeSelectedSlices(orderedLines, normalized)
  }

  var activeHandle by remember { mutableStateOf<ActiveRangeHandle?>(null) }
  var dragFixedAnchor by remember { mutableStateOf<OcrTextAnchor?>(null) }
  var activeFingerScreen by remember { mutableStateOf<Offset?>(null) }
  var edgeGlow by remember { mutableStateOf(RangeAutoScrollStep.Idle) }
  val isAnyHandleDragging = activeHandle != null

  val latestZoom by rememberUpdatedState(displayZoom)
  val latestPanX by rememberUpdatedState(displayPanX)
  val latestPanY by rememberUpdatedState(displayPanY)
  val latestSelection by rememberUpdatedState(normalized)
  val latestOnChange by rememberUpdatedState(onSelectionChange)
  val latestEdgeScroll by rememberUpdatedState(onEdgeAutoScroll)
  val latestEdgeScrollDelta by rememberUpdatedState(onEdgeAutoScrollDelta)
  val latestDragNotify by rememberUpdatedState(onAnyHandleDraggingChange)
  val latestFocusCb by rememberUpdatedState(onDragFocusNormChange)
  val latestSink by rememberUpdatedState(hapticSink)
  val latestLines by rememberUpdatedState(orderedLines)

  LaunchedEffect(isAnyHandleDragging) {
    latestDragNotify?.invoke(isAnyHandleDragging)
    if (!isAnyHandleDragging) {
      activeFingerScreen = null
      dragFixedAnchor = null
      edgeGlow = RangeAutoScrollStep.Idle
    }
  }

  val edgeZoneYPx = with(density) { 64.dp.toPx() }
  val edgeZoneXPx = with(density) { 46.dp.toPx() }
  val maxSpeedYPxPerSec = with(density) { 520.dp.toPx() }
  val maxSpeedXPxPerSec = with(density) { 420.dp.toPx() }

  LaunchedEffect(activeHandle, viewportSize, fittedRect) {
    val handle = activeHandle ?: return@LaunchedEffect
    var lastFrameNanos = 0L
    var edgeLimitSignaled = false
    var lastResolvedLineIdx = -1
    while (activeHandle == handle) {
      val frameNanos = withFrameNanos { it }
      if (lastFrameNanos == 0L) {
        lastFrameNanos = frameNanos
        continue
      }
      val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
      lastFrameNanos = frameNanos
      val finger = activeFingerScreen ?: continue
      val step =
        computeRangeAutoScrollStep(
          fingerScreen = finger,
          viewport = viewportSize,
          dtSeconds = dtSec,
          edgeZoneYPx = edgeZoneYPx,
          edgeZoneXPx = edgeZoneXPx,
          maxSpeedYPxPerSec = maxSpeedYPxPerSec,
          maxSpeedXPxPerSec = maxSpeedXPxPerSec,
          allowHorizontal = latestZoom > 1.02f,
        )
      edgeGlow = step
      if (!step.hasMovement) {
        edgeLimitSignaled = false
        continue
      }
      val applied =
        latestEdgeScrollDelta?.invoke(step.panDeltaX, step.panDeltaY)
          ?: run {
            if (step.panDeltaY != 0f) latestEdgeScroll?.invoke(step.panDeltaY)
            Offset(0f, step.panDeltaY)
          }
      val actuallyMoved = abs(applied.x) > 0.05f || abs(applied.y) > 0.05f
      if (!actuallyMoved) {
        if (!edgeLimitSignaled) {
          edgeLimitSignaled = true
          view.performHapticFeedback(resolveRangeHapticConstant(RangeSelectionHapticEvent.EDGE_LIMIT))
          latestSink?.invoke(RangeSelectionHapticEvent.EDGE_LIMIT)
        }
        continue
      }
      edgeLimitSignaled = false
      val nextPanX = latestPanX + applied.x
      val nextPanY = latestPanY + applied.y
      val normPt = screenPointToClampedPageNorm(finger, fittedRect, viewportSize, latestZoom, nextPanX, nextPanY)
      latestFocusCb?.invoke(normPt.x to normPt.y)
      val curSel = latestSelection ?: continue
      val isEnd = handle == ActiveRangeHandle.END
      val fixed = dragFixedAnchor ?: if (isEnd) curSel.start else curSel.end
      val moving = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(latestLines, normPt.x, normPt.y, isEndHandle = isEnd)
      if (moving != null) {
        val nextSel =
          if (isEnd) OcrRangeSelectionEngine.normalizeSelection(OcrFragmentSelection(fixed, moving), latestLines)
          else OcrRangeSelectionEngine.normalizeSelection(OcrFragmentSelection(moving, fixed), latestLines)
        latestOnChange(nextSel)
        if (lastResolvedLineIdx >= 0 && moving.lineIndex != lastResolvedLineIdx) {
          view.performHapticFeedback(resolveRangeHapticConstant(RangeSelectionHapticEvent.LINE_CROSS))
          latestSink?.invoke(RangeSelectionHapticEvent.LINE_CROSS)
        }
        lastResolvedLineIdx = moving.lineIndex
      }
    }
  }

  Box(modifier = Modifier.fillMaxSize().zIndex(1200f)) {
    if (isAnyHandleDragging) {
      RangeAutoScrollEdgeGlow(
        topGlow = edgeGlow.topGlow,
        bottomGlow = edgeGlow.bottomGlow,
        leftGlow = edgeGlow.leftGlow,
        rightGlow = edgeGlow.rightGlow,
        primary = primary,
      )
    }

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
    val screenToNorm: (Offset) -> Offset = { pt ->
      screenPointToClampedPageNorm(pt, fittedRect, viewportSize, latestZoom, latestPanX, latestPanY)
    }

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
      fixedAnchorProvider = { latestSelection?.end ?: normalized.end },
      currentMovingAnchorProvider = { latestSelection?.start ?: normalized.start },
      onDragStateChange = { dragging ->
        if (dragging) {
          dragFixedAnchor = latestSelection?.end ?: normalized.end
          activeHandle = ActiveRangeHandle.START
        } else if (activeHandle == ActiveRangeHandle.START) {
          activeHandle = null
        }
      },
      onDragFocusNormChange = onDragFocusNormChange,
      onDragScreenPointChange = { pt -> activeFingerScreen = pt },
      screenPointToNormProvider = screenToNorm,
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
      fixedAnchorProvider = { latestSelection?.start ?: normalized.start },
      currentMovingAnchorProvider = { latestSelection?.end ?: normalized.end },
      onDragStateChange = { dragging ->
        if (dragging) {
          dragFixedAnchor = latestSelection?.start ?: normalized.start
          activeHandle = ActiveRangeHandle.END
        } else if (activeHandle == ActiveRangeHandle.END) {
          activeHandle = null
        }
      },
      onDragFocusNormChange = onDragFocusNormChange,
      onDragScreenPointChange = { pt -> activeFingerScreen = pt },
      screenPointToNormProvider = screenToNorm,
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
    val maxBarWidthPx = (viewportSize.width - edgeMarginPx * 2f).coerceAtLeast(with(density) { 200.dp.toPx() })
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
        onQuickBold = onQuickBoldSelection?.let { cb -> { cb(normalized) } },
        onQuickColor = onQuickColorSelection?.let { cb -> { rgb -> cb(normalized, rgb) } },
        onExpandParagraph = onExpandToParagraph?.let { cb -> { cb(normalized) } },
        onSelectAll = onSelectAllLines,
        onCancel = { onSelectionChange(null) },
      )
    }
  }
}
