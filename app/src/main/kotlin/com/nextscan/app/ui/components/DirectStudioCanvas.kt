package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.ocr.DetectedPdfImageObject
import com.nextscan.app.data.ocr.DetectedPdfParagraph
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * Lienzo interactivo multi-capa del Compositor Visual de Página:
 * - Renderiza múltiples capas simultáneas (resaltados, cuadros de texto con alineación, imágenes y firmas).
 * - Calibra el desplazamiento y redimensión por `canvasZoom` (`1×..3.5×`) para precisión exacta con zoom.
 * - Mantiene la página libre de `BasicTextField` escalado; la escritura ocurre en [ComposerFocusedTextCard].
 */
@Composable
internal fun DirectPageInteractiveCanvas(
  pageNumber: Int,
  pageBmp: Bitmap?,
  detectedLines: List<DetectedPdfTextLine>,
  showLineGuides: Boolean,
  layers: List<PageComposerLayer>,
  selectedLayerId: String?,
  resolveTextFont: (PageComposerLayer.TextBox) -> FontFamily,
  resolveStampFont: (PageComposerLayer.StampBox) -> FontFamily = { FontFamily.Default },
  selectionMode: PageSelectionMode = PageSelectionMode.PARAGRAPHS,
  detectedParagraphs: List<DetectedPdfParagraph> = emptyList(),
  onSelectDetectedParagraph: ((DetectedPdfParagraph) -> Unit)? = null,
  onSelectDetectedLine: (DetectedPdfTextLine) -> Unit,
  onSelectLayer: (String?) -> Unit,
  onTapSelectedLayer: (PageComposerLayer) -> Unit,
  floatingActions: ComposerFloatingActions = ComposerFloatingActions(),
  onMoveSelectedNorm: (dxNorm: Float, dyNorm: Float) -> Unit,
  onResizeSelectedNorm: (dwNorm: Float, dhNorm: Float) -> Unit,
  onSetSelectedBoundsNorm: ((Float, Float, Float, Float) -> Unit)? = null,
  pageHeightPt: Float = 842f,
  multiSelectedIds: Set<String> = emptySet(),
  onTransformSelectedLayer: ((scaleFactor: Float, deltaAngleDeg: Float) -> Unit)? = null,
  onLongPressPageNorm: ((Float, Float) -> Unit)? = null,
  activeRangeSelection: OcrFragmentSelection? = null,
  onRangeSelectionChange: (OcrFragmentSelection?) -> Unit = {},
  onEditRangeSelection: (OcrFragmentSelection) -> Unit = {},
  onReplaceRangeSelection: ((OcrFragmentSelection) -> Unit)? = null,
  onEraseRangeSelection: (OcrFragmentSelection) -> Unit = {},
  onCopyRangeSelection: (OcrFragmentSelection) -> Unit = {},
  onQuickBoldRangeSelection: ((OcrFragmentSelection) -> Unit)? = null,
  onQuickColorRangeSelection: ((OcrFragmentSelection, Int) -> Unit)? = null,
  onExpandRangeToParagraph: ((OcrFragmentSelection) -> Unit)? = null,
  onSelectAllRange: (() -> Unit)? = null,
  onExitRangeMode: (() -> Unit)? = null,
  onRevealBottomDock: (() -> Unit)? = null,
  detectedImages: List<DetectedPdfImageObject> = emptyList(),
  hiddenLayerIds: Set<String> = emptySet(),
  onSelectDetectedImage: ((DetectedPdfImageObject) -> Unit)? = null,
  onRotateLayerToDeg: ((Float) -> Unit)? = null,
  onBeginRotate: (() -> Unit)? = null,
  onEndRotate: (() -> Unit)? = null,
  pageHazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val strings = nextScanStrings()
  val paddingPx = with(density) { 6.dp.toPx() }
  val primary = MaterialTheme.colorScheme.primary
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }
  var isInteracting by remember { mutableStateOf(false) }
  var activeGuideState by remember { mutableStateOf<MagneticSnapResult?>(null) }
  var rawMoveX by remember { mutableFloatStateOf(0f) }
  var rawMoveY by remember { mutableFloatStateOf(0f) }
  var resizeStartBounds by remember { mutableStateOf<NormalizedBounds?>(null) }
  var resizeAccumDx by remember { mutableFloatStateOf(0f) }
  var resizeAccumDy by remember { mutableFloatStateOf(0f) }
  var canvasZoom by remember(pageNumber) { mutableFloatStateOf(1f) }
  var panX by remember(pageNumber) { mutableFloatStateOf(0f) }
  var panY by remember(pageNumber) { mutableFloatStateOf(0f) }
  var rangeDragFocus by remember(pageNumber) { mutableStateOf<Pair<Float, Float>?>(null) }
  var isRangeHandleDragging by remember(pageNumber) { mutableStateOf(false) }
  val isImeVisible = WindowInsets.ime.getBottom(density) > 0
  val isRangeMode = selectionMode == PageSelectionMode.RANGE
  val fittedRect = remember(previewBoxSize, pageBmp, paddingPx) {
    if (previewBoxSize.width > 0 && previewBoxSize.height > 0) {
      computeFittedContentRect(
        Size(previewBoxSize.width.toFloat(), previewBoxSize.height.toFloat()),
        pageBmp?.width ?: 595, pageBmp?.height ?: 842, paddingPx,
      )
    } else Rect.Zero
  }
  val haptic = LocalHapticFeedback.current
  val selectedLayer = remember(layers, selectedLayerId) { layers.firstOrNull { it.id == selectedLayerId } }
  val isSelectedVisible = selectedLayer != null && selectedLayer.id !in hiddenLayerIds
  val referenceBounds =
    remember(layers, selectedLayerId, hiddenLayerIds, detectedParagraphs) {
      buildList {
        layers.forEach { layer ->
          val isErase = layer is PageComposerLayer.TextBox && layer.isErasePatch
          if (layer.id != selectedLayerId && layer.id !in hiddenLayerIds && !isErase) {
            add(NormalizedBounds(layer.xNorm, layer.yNorm, layer.widthNorm, layer.heightNorm))
          }
        }
        detectedParagraphs.forEach { p ->
          add(NormalizedBounds(p.xNorm, p.yNorm, p.widthNorm, p.heightNorm))
        }
      }
    }
  var lastSnapLockKey by remember { mutableStateOf("|") }
  val cameraSpec = spring<Float>(dampingRatio = 0.88f, stiffness = 260f)
  val animZoom by animateFloatAsState(canvasZoom, animationSpec = cameraSpec, label = "zoom")
  val animPanX by animateFloatAsState(panX, animationSpec = cameraSpec, label = "panX")
  val animPanY by animateFloatAsState(panY, animationSpec = cameraSpec, label = "panY")
  val displayZoom = if (isRangeHandleDragging) canvasZoom else animZoom
  val displayPanX = if (isRangeHandleDragging) panX else animPanX
  val displayPanY = if (isRangeHandleDragging) panY else animPanY
  val latestSelectedLayer by rememberUpdatedState(selectedLayer)
  val latestReferenceBounds by rememberUpdatedState(referenceBounds)
  val latestOnTransform by rememberUpdatedState(onTransformSelectedLayer)
  val latestImeVisible by rememberUpdatedState(isImeVisible)
  val latestRangeMode by rememberUpdatedState(isRangeMode)
  val latestLayerLocked by rememberUpdatedState(floatingActions.isLocked)
  val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
  val latestOnLongPressNorm by rememberUpdatedState(onLongPressPageNorm)

  val emitSnapHapticIfLocked: (MagneticSnapResult) -> Unit = { snap ->
    val key = snap.snapLockKey
    if (snap.hasAnySnap && key != lastSnapLockKey) {
      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    lastSnapLockKey = key
  }

  val beginMoveGesture: (PageComposerLayer?) -> Unit = { target ->
    (target ?: latestSelectedLayer)?.let { active ->
      rawMoveX = active.xNorm
      rawMoveY = active.yNorm
      val initial = snapMoveToMagneticGuides(active.xNorm, active.yNorm, active.widthNorm, active.heightNorm, referenceBounds = latestReferenceBounds)
      lastSnapLockKey = initial.snapLockKey
      activeGuideState = initial
    }
    isInteracting = true
  }
  val endInteractiveGesture: () -> Unit = {
    isInteracting = false
    activeGuideState = null
    lastSnapLockKey = "|"
  }

  val moveByPx: (Float, Float) -> Unit = { dx, dy ->
    if (!floatingActions.isLocked) {
      val w = (fittedRect.width * canvasZoom).coerceAtLeast(1f)
      val h = (fittedRect.height * canvasZoom).coerceAtLeast(1f)
      val dxN = dx / w
      val dyN = dy / h
      val active = latestSelectedLayer
      if (onSetSelectedBoundsNorm != null && active != null) {
        rawMoveX += dxN
        rawMoveY += dyN
        val snapped = snapMoveToMagneticGuides(rawMoveX, rawMoveY, active.widthNorm, active.heightNorm, referenceBounds = latestReferenceBounds)
        emitSnapHapticIfLocked(snapped)
        activeGuideState = snapped
        onSetSelectedBoundsNorm(snapped.xNorm, snapped.yNorm, snapped.widthNorm, snapped.heightNorm)
      } else {
        onMoveSelectedNorm(dxN, dyN)
      }
    }
  }

  val beginResizeHandle: (LayerResizeHandle) -> Unit = { _ ->
    latestSelectedLayer?.let { active ->
      resizeStartBounds = NormalizedBounds(active.xNorm, active.yNorm, active.widthNorm, active.heightNorm)
      resizeAccumDx = 0f
      resizeAccumDy = 0f
      val initial = snapResizeToMagneticGuides(active.xNorm, active.yNorm, active.widthNorm, active.heightNorm, referenceBounds = latestReferenceBounds)
      lastSnapLockKey = initial.snapLockKey
      activeGuideState = initial
    }
    isInteracting = true
  }

  val resizeHandleByPx: (LayerResizeHandle, Float, Float) -> Unit = { handle, dx, dy ->
    if (!floatingActions.isLocked) {
      val w = (fittedRect.width * canvasZoom).coerceAtLeast(1f)
      val h = (fittedRect.height * canvasZoom).coerceAtLeast(1f)
      val dwN = dx / w
      val dhN = dy / h
      val active = latestSelectedLayer
      val start = resizeStartBounds
      if (onSetSelectedBoundsNorm != null && active != null && start != null) {
        if (active is PageComposerLayer.ImageBox && active.keepAspectRatio && handle == LayerResizeHandle.BOTTOM_RIGHT) {
          val (nextW, nextH) = DirectStudioFontActions.computeAspectLockedImageResize(active, start.widthNorm + resizeAccumDx, dwN, dhN)
          resizeAccumDx = nextW - start.widthNorm
          onSetSelectedBoundsNorm(active.xNorm, active.yNorm, nextW, nextH)
        } else {
          resizeAccumDx += dwN
          resizeAccumDy += dhN
          val resized = computeEdgeOrCornerResize(start, handle, resizeAccumDx, resizeAccumDy)
          if (handle == LayerResizeHandle.BOTTOM_RIGHT || handle == LayerResizeHandle.RIGHT_EDGE) {
            val snapped =
              snapResizeToMagneticGuides(
                resized.xNorm, resized.yNorm, resized.widthNorm, resized.heightNorm,
                referenceBounds = latestReferenceBounds,
              )
            emitSnapHapticIfLocked(snapped)
            activeGuideState = snapped
            onSetSelectedBoundsNorm(snapped.xNorm, snapped.yNorm, snapped.widthNorm, snapped.heightNorm)
          } else {
            activeGuideState = null
            onSetSelectedBoundsNorm(resized.xNorm, resized.yNorm, resized.widthNorm, resized.heightNorm)
          }
        }
      } else {
        onResizeSelectedNorm(dwN, dhN)
      }
    }
  }

  Box(
    modifier = modifier.fillMaxWidth().clipToBounds().background(Color(0xFF0B0B0D), RoundedCornerShape(12.dp))
      .onSizeChanged { previewBoxSize = it }
      .composerCanvasGestures(
        pageNumber = pageNumber, fittedRect = fittedRect, previewBoxSize = previewBoxSize,
        canvasZoom = { canvasZoom }, panX = { panX }, panY = { panY },
        selectedLayer = { latestSelectedLayer }, isLayerLocked = { latestLayerLocked },
        isImeVisible = { latestImeVisible }, isRangeMode = { latestRangeMode },
        onRevealBottomDockRequest = { onRevealBottomDock?.invoke() },
        onTransformSelected = { latestOnTransform },
        onUpdateTransform = { z, px, py ->
          canvasZoom = z
          panX = px
          panY = py
        },
        onClearSelection = { latestOnSelectLayer(null) },
        onLongPressPageNorm = { nx, ny -> latestOnLongPressNorm?.invoke(nx, ny) },
      ),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize().graphicsLayer {
          scaleX = displayZoom
          scaleY = displayZoom
          translationX = displayPanX
          translationY = displayPanY
        },
    ) {
      // Aísla hazeSource únicamente sobre el papel y sus capas para impedir ciclos en cápsulas flotantes
      Box(modifier = Modifier.fillMaxSize().then(if (pageHazeState != null) Modifier.hazeSource(pageHazeState) else Modifier)) {
        CompositionLocalProvider(LocalBackdropHazeState provides null) {
          if (pageBmp != null) {
            Image(
              bitmap = pageBmp.asImageBitmap(),
              contentDescription = strings.tr("Página $pageNumber", "Page $pageNumber"),
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().padding(6.dp).zIndex(-1f),
            )
          } else if (fittedRect.width > 1f && fittedRect.height > 1f) {
            PageCanvasLoadingPlaceholder(fittedRect = fittedRect, primary = primary, strings = strings)
          }
          if (fittedRect.width > 1f && fittedRect.height > 1f) {
            val visibleLayers = if (hiddenLayerIds.isEmpty()) layers else layers.filterNot { it.id in hiddenLayerIds }
            ComposerOriginErasePatches(layers = visibleLayers, fittedRect = fittedRect)
            if (showLineGuides && selectionMode != PageSelectionMode.HIDDEN) {
              if (detectedImages.isNotEmpty() && onSelectDetectedImage != null && !isRangeMode) {
                ComposerDetectedImagesOverlay(detectedImages, fittedRect, primary, onSelectDetectedImage, hasSelectedLayer = isSelectedVisible)
              }
              ComposerDetectedGuidesLayer(
                selectionMode = selectionMode, detectedLines = detectedLines, detectedParagraphs = detectedParagraphs,
                layers = visibleLayers, fittedRect = fittedRect, canvasZoom = canvasZoom, primary = primary,
                activeRangeSelection = activeRangeSelection, onSelectDetectedParagraph = onSelectDetectedParagraph,
                onSelectDetectedLine = onSelectDetectedLine, onRangeSelectionChange = onRangeSelectionChange,
                onEditRangeSelection = onEditRangeSelection, onEraseRangeSelection = onEraseRangeSelection,
                onCopyRangeSelection = onCopyRangeSelection, renderRangeControlsExternally = true,
                isRangeHandleDraggingExternal = isRangeHandleDragging, hasSelectedLayer = isSelectedVisible,
              )
            }
            if (isInteracting && isSelectedVisible) {
              val guideSnapshot = activeGuideState ?: snapMoveToMagneticGuides(
                selectedLayer.xNorm, selectedLayer.yNorm, selectedLayer.widthNorm, selectedLayer.heightNorm, referenceBounds = referenceBounds,
              )
              ComposerMagneticGuidesOverlay(
                fittedRect = fittedRect, guideState = guideSnapshot,
                guideBlueColor = MaterialTheme.colorScheme.primary, centerGuideColor = MaterialTheme.colorScheme.tertiary,
              )
            }
            layers.forEachIndexed { idx, layer ->
              if (layer.id in hiddenLayerIds) return@forEachIndexed
              val isSelected = layer.id == selectedLayerId
              ComposerLayerNode(
                layer = layer, isSelected = isSelected, fittedRect = fittedRect, primary = primary,
                resolveTextFont = resolveTextFont, resolveStampFont = resolveStampFont, layerZIndex = (idx + 1).toFloat(),
                pageHeightPt = pageHeightPt, isMultiSelected = layer.id in multiSelectedIds,
                onTap = { if (isSelected) onTapSelectedLayer(layer) else onSelectLayer(layer.id) },
                onDragStart = {
                  if (!isSelected) onSelectLayer(layer.id)
                  beginMoveGesture(layer)
                },
                onDragEnd = endInteractiveGesture, onDragDelta = moveByPx, isDraggingLayer = isSelected && isInteracting,
              )
            }
          }
        }
      }
      if (fittedRect.width > 1f && fittedRect.height > 1f && isSelectedVisible && !isRangeMode) {
        ComposerSelectionOverlay(
          selectedLayer = selectedLayer, fittedRect = fittedRect,
          containerWidthPx = previewBoxSize.width.toFloat(), containerHeightPx = previewBoxSize.height.toFloat(),
          canvasZoom = canvasZoom, primary = primary, isInteracting = isInteracting,
          hasDetectedText = detectedLines.isNotEmpty(), selectionMode = selectionMode, floatingActions = floatingActions,
          onBeginResize = beginResizeHandle, onEndGesture = endInteractiveGesture, onResizeHandleDeltaPx = resizeHandleByPx,
          onMoveDragStateChange = { dragging -> if (dragging) beginMoveGesture(selectedLayer) else endInteractiveGesture() },
          onMoveDeltaPx = moveByPx, onRotateLayerToDeg = onRotateLayerToDeg,
          onBeginRotate = onBeginRotate, onEndRotate = onEndRotate,
        )
      }
    }
    val hasFittedPage = fittedRect.width > 1f && fittedRect.height > 1f
    val showRangeControls = showLineGuides && isRangeMode && hasFittedPage
    if (showRangeControls) {
      val orderedRangeLines = remember(detectedLines, layers) { resolveSelectableRangeLines(detectedLines, layers, true) }
      ComposerRangeScreenControls(
        orderedLines = orderedRangeLines, fittedRect = fittedRect, viewportSize = previewBoxSize,
        displayZoom = displayZoom, displayPanX = displayPanX, displayPanY = displayPanY, primary = primary,
        selection = activeRangeSelection, onSelectionChange = onRangeSelectionChange,
        onEditSelection = onEditRangeSelection, onReplaceSelection = onReplaceRangeSelection,
        onEraseSelection = onEraseRangeSelection, onCopySelection = onCopyRangeSelection,
        onQuickBoldSelection = onQuickBoldRangeSelection, onQuickColorSelection = onQuickColorRangeSelection,
        onExpandToParagraph = onExpandRangeToParagraph, onSelectAllLines = onSelectAllRange,
        onExitRangeMode = onExitRangeMode, onRevealBottomDock = onRevealBottomDock,
        onDragFocusNormChange = { rangeDragFocus = it },
        onEdgeAutoScrollDelta = { dx, dy ->
          val bounds = computeCanvasPanBounds(fittedRect, previewBoxSize, canvasZoom, isImeVisible, rangeDragActive = true)
          val prevX = panX
          val prevY = panY
          val nextX = (prevX + dx).coerceIn(-bounds.maxPanX, bounds.maxPanX)
          val nextY = (prevY + dy).coerceIn(-bounds.maxPanY, bounds.maxPanY)
          panX = nextX
          panY = nextY
          Offset(nextX - prevX, nextY - prevY)
        },
        onAnyHandleDraggingChange = { isRangeHandleDragging = it },
      )
    }
    val magnifierFocus = rangeDragFocus ?: if (isInteracting && isSelectedVisible) {
      (selectedLayer.xNorm + selectedLayer.widthNorm * 0.5f).coerceIn(0f, 1f) to
        (selectedLayer.yNorm + selectedLayer.heightNorm * 0.5f).coerceIn(0f, 1f)
    } else null
    if (magnifierFocus != null) {
      val guideForHud = if (rangeDragFocus == null) activeGuideState else null
      val snapLabel = guideForHud?.let { g -> if (g.snapLabelEs != null && g.snapLabelEn != null) strings.tr(g.snapLabelEs, g.snapLabelEn) else null }
      PrecisionPageMagnifier(
        pageBitmap = pageBmp, focusXNorm = magnifierFocus.first, focusYNorm = magnifierFocus.second,
        accentColor = primary, snapLabel = snapLabel, isSnapped = guideForHud?.hasAnySnap == true,
        snappedAccentColor = MaterialTheme.colorScheme.tertiary,
      )
    }
  }
}
