package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
 * Lienzo interactivo multi-capa del Compositor Visual de Página (`v1.13.0`):
 * - Renderiza múltiples capas simultáneas (resaltados, cuadros de texto con alineación, imágenes y firmas).
 * - Calibra el desplazamiento y redimensión por `canvasZoom` (`1×..3.5×`) para precisión exacta con zoom.
 * - Muestra guías magnéticas de centrado y asegura objetivo táctil `48×48 dp` en el tirador de esquina.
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
  var rawResizeW by remember { mutableFloatStateOf(0f) }
  var rawResizeH by remember { mutableFloatStateOf(0f) }
  var canvasZoom by remember(pageNumber) { mutableFloatStateOf(1f) }
  var panX by remember(pageNumber) { mutableFloatStateOf(0f) }
  var panY by remember(pageNumber) { mutableFloatStateOf(0f) }

  val fittedRect =
    remember(previewBoxSize, pageBmp, paddingPx) {
      if (previewBoxSize.width > 0 && previewBoxSize.height > 0) {
        computeFittedContentRect(
          Size(previewBoxSize.width.toFloat(), previewBoxSize.height.toFloat()),
          pageBmp?.width ?: 595,
          pageBmp?.height ?: 842,
          paddingPx,
        )
      } else Rect.Zero
    }

  val selectedLayer = remember(layers, selectedLayerId) { layers.firstOrNull { it.id == selectedLayerId } }
  val latestSelectedLayer by rememberUpdatedState(selectedLayer)
  val latestOnTransform by rememberUpdatedState(onTransformSelectedLayer)

  // Calibración exacta teniendo en cuenta el zoom activo y las guías magnéticas de centro/márgenes
  val beginMoveGesture: (PageComposerLayer?) -> Unit = { target ->
    (target ?: latestSelectedLayer)?.let { active ->
      rawMoveX = active.xNorm; rawMoveY = active.yNorm
      activeGuideState = snapMoveToMagneticGuides(active.xNorm, active.yNorm, active.widthNorm, active.heightNorm)
    }
    isInteracting = true
  }
  val endInteractiveGesture: () -> Unit = { isInteracting = false; activeGuideState = null }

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

  val resizeByPx: (Float, Float) -> Unit = { dx, dy ->
    if (!floatingActions.isLocked) {
      val w = (fittedRect.width * canvasZoom).coerceAtLeast(1f)
      val h = (fittedRect.height * canvasZoom).coerceAtLeast(1f)
      val dwN = dx / w
      val dhN = dy / h
      val active = latestSelectedLayer
      if (onSetSelectedBoundsNorm != null && active != null) {
        if (active is PageComposerLayer.ImageBox && active.keepAspectRatio) {
          val (nextW, nextH) = DirectStudioFontActions.computeAspectLockedImageResize(active, rawResizeW, dwN, dhN)
          rawResizeW = nextW; rawResizeH = nextH
          onSetSelectedBoundsNorm(active.xNorm, active.yNorm, nextW, nextH)
        } else {
          rawResizeW += dwN
          rawResizeH += dhN
          val snapped = snapResizeToMagneticGuides(active.xNorm, active.yNorm, rawResizeW, rawResizeH)
          activeGuideState = snapped
          onSetSelectedBoundsNorm(snapped.xNorm, snapped.yNorm, snapped.widthNorm, snapped.heightNorm)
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
        .pointerInput(pageNumber) {
          detectTapGestures(
            onTap = { onSelectLayer(null) },
            onDoubleTap = {
              if (canvasZoom > 1.05f) {
                canvasZoom = 1f; panX = 0f; panY = 0f
              } else {
                canvasZoom = 2.0f
              }
            },
          )
        }
        .pointerInput(pageNumber, fittedRect) {
          awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
              val event = awaitPointerEvent()
              if (event.changes.count { it.pressed } >= 2) {
                val active = latestSelectedLayer; val transformCb = latestOnTransform
                if (active != null && supportsTwoFingerTransform(active) && !floatingActions.isLocked && transformCb != null) {
                  val z = event.calculateZoom(); val rot = event.calculateRotation()
                  if (kotlin.math.abs(z - 1f) > 0.002f || kotlin.math.abs(rot) > 0.1f) transformCb(z, rot)
                } else {
                  val z = (canvasZoom * event.calculateZoom()).coerceIn(1f, 3.5f)
                  val p = event.calculatePan(); canvasZoom = z
                  if (z <= 1.02f) { panX = 0f; panY = 0f } else {
                    val maxX = previewBoxSize.width * (z - 1f) * 0.5f; val maxY = previewBoxSize.height * (z - 1f) * 0.5f
                    panX = (panX + p.x).coerceIn(-maxX, maxX); panY = (panY + p.y).coerceIn(-maxY, maxY)
                  }
                }
                event.changes.forEach { it.consume() }
              }
            } while (event.changes.any { it.pressed })
          }
        },
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize().graphicsLayer {
          scaleX = canvasZoom; scaleY = canvasZoom; translationX = panX; translationY = panY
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
        // Hoja blanca de respaldo con indicador de carga visible para equipos lentos
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .zIndex(-1f)
              .offset { IntOffset(fittedRect.left.roundToInt(), fittedRect.top.roundToInt()) }
              .size(with(density) { fittedRect.width.toDp() }, with(density) { fittedRect.height.toDp() })
              .background(Color.White, RoundedCornerShape(2.dp)),
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp, color = primary)
            Text(
              text = if (strings.isEnglish) "Preparing page…" else "Preparando hoja…",
              style = MaterialTheme.typography.labelMedium,
              color = Color(0xFF475569),
            )
          }
        }
      }

      if (fittedRect.width > 1f && fittedRect.height > 1f) {
        // Parches en vivo que limpian la posición original del texto PDF cuando el usuario lo mueve
        layers.forEach { layer ->
          val tb = layer as? PageComposerLayer.TextBox ?: return@forEach
          val origin = tb.originBounds ?: return@forEach
          if (tb.isErasePatch) return@forEach
          val ox = (fittedRect.left + origin.xNorm * fittedRect.width).roundToInt()
          val oy = (fittedRect.top + origin.yNorm * fittedRect.height).roundToInt()
          val ow = with(density) { (fittedRect.width * origin.widthNorm).toDp().coerceAtLeast(16.dp) }
          val oh = with(density) { (fittedRect.height * origin.heightNorm).toDp().coerceAtLeast(10.dp) }
          Box(
            modifier =
              Modifier
                .zIndex(0.2f)
                .offset { IntOffset(ox, oy) }
                .size(width = ow, height = oh)
                .background(Color(0xFF000000L or tb.coverRgb.toLong())),
          )
        }

        if (showLineGuides && selectionMode != PageSelectionMode.HIDDEN) {
          val useParagraphs = selectionMode == PageSelectionMode.PARAGRAPHS && detectedParagraphs.isNotEmpty() && onSelectDetectedParagraph != null
          if (useParagraphs) {
            detectedParagraphs.forEachIndexed { idx, para ->
              if (DirectStudioFontActions.isGuideCoveredByLayers(para.xNorm, para.yNorm, para.widthNorm, para.heightNorm, layers)) return@forEachIndexed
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
              if (DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, layers)) return@forEachIndexed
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

        // Marco azul suave de márgenes seguros de impresión + guías magnéticas centrales
        if (isInteracting && selectedLayer != null) {
          val guideSnapshot =
            activeGuideState ?: snapMoveToMagneticGuides(selectedLayer.xNorm, selectedLayer.yNorm, selectedLayer.widthNorm, selectedLayer.heightNorm)
          ComposerMagneticGuidesOverlay(
            fittedRect = fittedRect, guideState = guideSnapshot,
            guideBlueColor = MaterialTheme.colorScheme.primary, centerGuideColor = MaterialTheme.colorScheme.tertiary,
          )
        }

        layers.forEachIndexed { idx, layer ->
          val isSelected = layer.id == selectedLayerId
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
            onTap = {
              if (isSelected) onTapSelectedLayer(layer) else onSelectLayer(layer.id)
            },
            onDragStart = {
              if (!isSelected) onSelectLayer(layer.id)
              beginMoveGesture(layer)
            },
            onDragEnd = endInteractiveGesture,
            onDragDelta = moveByPx,
          )
        }

        if (selectedLayer != null) {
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
            onBeginResize = {
              rawResizeW = selectedLayer.widthNorm
              rawResizeH = selectedLayer.heightNorm
              activeGuideState =
                snapResizeToMagneticGuides(
                  selectedLayer.xNorm,
                  selectedLayer.yNorm,
                  selectedLayer.widthNorm,
                  selectedLayer.heightNorm,
                )
              isInteracting = true
            },
            onEndGesture = endInteractiveGesture,
            onResizeDeltaPx = resizeByPx,
            onMoveDragStateChange = { dragging ->
              if (dragging) beginMoveGesture(selectedLayer) else endInteractiveGesture()
            },
            onMoveDeltaPx = moveByPx,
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
