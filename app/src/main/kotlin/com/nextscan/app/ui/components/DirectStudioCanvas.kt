package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.ocr.DetectedPdfParagraph
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.nextScanStrings
import kotlin.math.roundToInt

/**
 * Lienzo interactivo multi-capa del Compositor Visual de Página (`v2.5.0`):
 * - Renderiza múltiples capas simultáneas (resaltados, cuadros de texto con alineación, imágenes y firmas).
 * - Calibra el desplazamiento y redimensión por `canvasZoom` (`1×..3.5×`) para precisión exacta con zoom.
 * - Muestra guías magnéticas de centrado y delega los gestos táctiles a `composerCanvasGestures`.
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
  editingLayerId: String? = null,
  onInlineTextChange: (String, String) -> Unit = { _, _ -> },
  onTransformSelectedLayer: ((scaleFactor: Float, deltaAngleDeg: Float) -> Unit)? = null,
  onLongPressPageNorm: ((Float, Float) -> Unit)? = null,
  autoFocusZoomEnabled: Boolean = true,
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
  var cursorLocalCenterY by remember(pageNumber, editingLayerId) { mutableFloatStateOf(0f) }

  val fittedRect = remember(previewBoxSize, pageBmp, paddingPx) {
    if (previewBoxSize.width > 0 && previewBoxSize.height > 0) {
      computeFittedContentRect(
        Size(previewBoxSize.width.toFloat(), previewBoxSize.height.toFloat()),
        pageBmp?.width ?: 595,
        pageBmp?.height ?: 842,
        paddingPx,
      )
    } else {
      Rect.Zero
    }
  }

  val selectedLayer = remember(layers, selectedLayerId) { layers.firstOrNull { it.id == selectedLayerId } }
  val isEditingInline = editingLayerId != null && selectedLayer?.id == editingLayerId && selectedLayer is PageComposerLayer.TextBox
  var wasEditingInline by remember(pageNumber) { mutableStateOf(false) }
  LaunchedEffect(isEditingInline, editingLayerId, fittedRect, previewBoxSize, cursorLocalCenterY, autoFocusZoomEnabled) {
    val activeText = selectedLayer as? PageComposerLayer.TextBox
    if (isEditingInline && activeText != null && autoFocusZoomEnabled) {
      wasEditingInline = true
      val isCompactWidth = with(density) { previewBoxSize.width.toDp() } < 600.dp
      val focusLocalY = if (cursorLocalCenterY > 1f) cursorLocalCenterY else fittedRect.height * activeText.heightNorm * 0.5f
      val cam = computeInlineFocusCamera(activeText, fittedRect, previewBoxSize, focusLocalY, canvasZoom, isCompactWidth)
      canvasZoom = cam.zoom
      panX = cam.panX
      panY = cam.panY
    } else if (wasEditingInline || (isEditingInline && !autoFocusZoomEnabled)) {
      wasEditingInline = false
      canvasZoom = 1f
      panX = 0f
      panY = 0f
    }
  }
  val cameraSpec = tween<Float>(durationMillis = 220)
  val displayZoom by animateFloatAsState(canvasZoom, animationSpec = cameraSpec, label = "zoom")
  val displayPanX by animateFloatAsState(panX, animationSpec = cameraSpec, label = "panX")
  val displayPanY by animateFloatAsState(panY, animationSpec = cameraSpec, label = "panY")
  val latestSelectedLayer by rememberUpdatedState(selectedLayer)
  val latestOnTransform by rememberUpdatedState(onTransformSelectedLayer)

  val beginMoveGesture: (PageComposerLayer?) -> Unit = { target ->
    (target ?: latestSelectedLayer)?.let { active ->
      rawMoveX = active.xNorm
      rawMoveY = active.yNorm
      activeGuideState = snapMoveToMagneticGuides(active.xNorm, active.yNorm, active.widthNorm, active.heightNorm)
    }
    isInteracting = true
  }
  val endInteractiveGesture: () -> Unit = {
    isInteracting = false
    activeGuideState = null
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
        val snapped = snapMoveToMagneticGuides(rawMoveX, rawMoveY, active.widthNorm, active.heightNorm)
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
      activeGuideState = snapResizeToMagneticGuides(active.xNorm, active.yNorm, active.widthNorm, active.heightNorm)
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
            val snapped = snapResizeToMagneticGuides(resized.xNorm, resized.yNorm, resized.widthNorm, resized.heightNorm)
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
    modifier =
      modifier
        .fillMaxWidth()
        .clipToBounds()
        .background(Color(0xFF0B0B0D), RoundedCornerShape(12.dp))
        .onSizeChanged { previewBoxSize = it }
        .composerCanvasGestures(
          pageNumber = pageNumber,
          fittedRect = fittedRect,
          previewBoxSize = previewBoxSize,
          canvasZoom = { canvasZoom },
          panX = { panX },
          panY = { panY },
          selectedLayer = { latestSelectedLayer },
          isLayerLocked = { floatingActions.isLocked },
          isInlineEditing = { isEditingInline },
          onTransformSelected = { latestOnTransform },
          onUpdateTransform = { z, px, py ->
            canvasZoom = z
            panX = px
            panY = py
          },
          onClearSelection = { onSelectLayer(null) },
          onLongPressPageNorm = onLongPressPageNorm,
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
        ComposerOriginErasePatches(layers = layers, fittedRect = fittedRect)

        if (!isEditingInline && showLineGuides && selectionMode != PageSelectionMode.HIDDEN) {
          val useParagraphs = selectionMode == PageSelectionMode.PARAGRAPHS && detectedParagraphs.isNotEmpty() && onSelectDetectedParagraph != null
          if (useParagraphs) {
            detectedParagraphs.forEachIndexed { idx, para ->
              if (DirectStudioFontActions.isGuideCoveredByLayers(para.xNorm, para.yNorm, para.widthNorm, para.heightNorm, layers)) {
                return@forEachIndexed
              }
              val lx = (fittedRect.left + para.xNorm * fittedRect.width).roundToInt()
              val ly = (fittedRect.top + para.yNorm * fittedRect.height).roundToInt()
              val lw = with(density) { (fittedRect.width * para.widthNorm).toDp().coerceAtLeast(18.dp) }
              val lh = with(density) { (fittedRect.height * para.heightNorm).toDp().coerceAtLeast(12.dp) }
              Box(
                modifier =
                  Modifier
                    .zIndex(0.4f)
                    .offset { IntOffset(lx, ly) }
                    .size(width = lw, height = lh)
                    .background(primary.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
                    .border(0.9.dp, primary.copy(alpha = 0.42f), RoundedCornerShape(4.dp))
                    .clickable { onSelectDetectedParagraph(para) }
                    .testTag("linea_detectada_$idx"),
              )
            }
          } else {
            detectedLines.forEachIndexed { idx, ln ->
              if (DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, layers)) {
                return@forEachIndexed
              }
              val lx = (fittedRect.left + ln.xNorm * fittedRect.width).roundToInt()
              val ly = (fittedRect.top + ln.yNorm * fittedRect.height).roundToInt()
              val lw = with(density) { (fittedRect.width * ln.widthNorm).toDp().coerceAtLeast(14.dp) }
              val lh = with(density) { (fittedRect.height * ln.heightNorm).toDp().coerceAtLeast(8.dp) }
              Box(
                modifier =
                  Modifier
                    .zIndex(0.4f)
                    .offset { IntOffset(lx, ly) }
                    .size(width = lw, height = lh)
                    .background(primary.copy(alpha = 0.08f), RoundedCornerShape(2.dp))
                    .border(0.75.dp, primary.copy(alpha = 0.38f), RoundedCornerShape(2.dp))
                    .clickable { onSelectDetectedLine(ln) }
                    .testTag("linea_detectada_$idx"),
              )
            }
          }
        }

        if (isInteracting && selectedLayer != null) {
          val guideSnapshot =
            activeGuideState ?: snapMoveToMagneticGuides(
              selectedLayer.xNorm,
              selectedLayer.yNorm,
              selectedLayer.widthNorm,
              selectedLayer.heightNorm,
            )
          ComposerMagneticGuidesOverlay(
            fittedRect = fittedRect,
            guideState = guideSnapshot,
            guideBlueColor = MaterialTheme.colorScheme.primary,
            centerGuideColor = MaterialTheme.colorScheme.tertiary,
          )
        }

        layers.forEachIndexed { idx, layer ->
          val isSelected = layer.id == selectedLayerId
          val layerInline = isEditingInline && isSelected
          ComposerLayerNode(
            layer = layer,
            isSelected = isSelected,
            fittedRect = fittedRect,
            primary = primary,
            resolveTextFont = resolveTextFont,
            resolveStampFont = resolveStampFont,
            layerZIndex = (idx + 1).toFloat(),
            pageHeightPt = pageHeightPt,
            isMultiSelected = layer.id in multiSelectedIds,
            isEditingInline = layerInline,
            onInlineTextChange = { next -> onInlineTextChange(layer.id, next) },
            onInlineCursorRectChange = { rect -> cursorLocalCenterY = rect.center.y },
            onTap = { if (isSelected) onTapSelectedLayer(layer) else onSelectLayer(layer.id) },
            onDragStart = {
              if (!isSelected) onSelectLayer(layer.id)
              beginMoveGesture(layer)
            },
            onDragEnd = endInteractiveGesture,
            onDragDelta = moveByPx,
          )
        }

        if (selectedLayer != null && !isEditingInline) {
          ComposerSelectionOverlay(
            selectedLayer = selectedLayer,
            fittedRect = fittedRect,
            containerWidthPx = previewBoxSize.width.toFloat(),
            containerHeightPx = previewBoxSize.height.toFloat(),
            canvasZoom = canvasZoom,
            primary = primary,
            isInteracting = isInteracting,
            hasDetectedText = detectedLines.isNotEmpty(),
            selectionMode = selectionMode,
            floatingActions = floatingActions,
            onBeginResize = beginResizeHandle,
            onEndGesture = endInteractiveGesture,
            onResizeHandleDeltaPx = resizeHandleByPx,
            onMoveDragStateChange = { dragging ->
              if (dragging) beginMoveGesture(selectedLayer) else endInteractiveGesture()
            },
            onMoveDeltaPx = moveByPx,
          )
        } else if (isEditingInline && !floatingActions.isLocked) {
          val inlineBox = selectedLayer
          ComposerInlineLiveHandles(
            layer = inlineBox, fittedRect = fittedRect, primary = primary,
            onBeginMove = { beginMoveGesture(inlineBox) }, onMoveDeltaPx = moveByPx,
            onBeginRightResize = { beginResizeHandle(LayerResizeHandle.RIGHT_EDGE) },
            onRightResizeDeltaPx = { dx -> resizeHandleByPx(LayerResizeHandle.RIGHT_EDGE, dx, 0f) },
            onEndGesture = endInteractiveGesture,
          )
        }
      }
    }

    if (isInteracting && selectedLayer != null) {
      PrecisionPageMagnifier(
        pageBitmap = pageBmp,
        focusXNorm = (selectedLayer.xNorm + selectedLayer.widthNorm * 0.5f).coerceIn(0f, 1f),
        focusYNorm = (selectedLayer.yNorm + selectedLayer.heightNorm * 0.5f).coerceIn(0f, 1f),
        accentColor = primary,
      )
    }
  }
}
