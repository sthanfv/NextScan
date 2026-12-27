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
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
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
  onSelectDetectedLine: (DetectedPdfTextLine) -> Unit,
  onSelectLayer: (String?) -> Unit,
  onTapSelectedLayer: (PageComposerLayer) -> Unit,
  onMoveSelectedNorm: (dxNorm: Float, dyNorm: Float) -> Unit,
  onResizeSelectedNorm: (dwNorm: Float, dhNorm: Float) -> Unit,
  onSetSelectedBoundsNorm: ((Float, Float, Float, Float) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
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
          containerSize = Size(previewBoxSize.width.toFloat(), previewBoxSize.height.toFloat()),
          contentWidth = pageBmp?.width ?: 595,
          contentHeight = pageBmp?.height ?: 842,
          paddingPx = paddingPx,
        )
      } else {
        Rect.Zero
      }
    }

  val selectedLayer = remember(layers, selectedLayerId) { layers.firstOrNull { it.id == selectedLayerId } }

  // Calibración exacta teniendo en cuenta el zoom activo y las guías magnéticas de centro/márgenes
  val beginMoveGesture: (PageComposerLayer?) -> Unit = { target ->
    val active = target ?: selectedLayer
    if (active != null) {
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
    val w = (fittedRect.width * canvasZoom).coerceAtLeast(1f)
    val h = (fittedRect.height * canvasZoom).coerceAtLeast(1f)
    val dxN = dx / w
    val dyN = dy / h
    val active = selectedLayer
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

  val resizeByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = (fittedRect.width * canvasZoom).coerceAtLeast(1f)
    val h = (fittedRect.height * canvasZoom).coerceAtLeast(1f)
    val dwN = dx / w
    val dhN = dy / h
    val active = selectedLayer
    if (onSetSelectedBoundsNorm != null && active != null) {
      rawResizeW += dwN
      rawResizeH += dhN
      val snapped = snapResizeToMagneticGuides(active.xNorm, active.yNorm, rawResizeW, rawResizeH)
      activeGuideState = snapped
      onSetSelectedBoundsNorm(snapped.xNorm, snapped.yNorm, snapped.widthNorm, snapped.heightNorm)
    } else {
      onResizeSelectedNorm(dwN, dhN)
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
                val z = (canvasZoom * event.calculateZoom()).coerceIn(1f, 3.5f)
                val p = event.calculatePan()
                canvasZoom = z
                if (z <= 1.02f) {
                  panX = 0f; panY = 0f
                } else {
                  val maxX = previewBoxSize.width * (z - 1f) * 0.5f
                  val maxY = previewBoxSize.height * (z - 1f) * 0.5f
                  panX = (panX + p.x).coerceIn(-maxX, maxX)
                  panY = (panY + p.y).coerceIn(-maxY, maxY)
                }
                event.changes.forEach { it.consume() }
              }
            } while (event.changes.any { it.pressed })
          }
        },
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .graphicsLayer {
            scaleX = canvasZoom
            scaleY = canvasZoom
            translationX = panX
            translationY = panY
          },
    ) {
      if (pageBmp != null) {
        Image(
          bitmap = pageBmp.asImageBitmap(),
          contentDescription = "Página $pageNumber",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize().padding(6.dp),
        )
      } else if (fittedRect.width > 1f && fittedRect.height > 1f) {
        // Hoja blanca de respaldo mientras renderiza la vista previa de la página
        Box(
          modifier =
            Modifier
              .offset { IntOffset(fittedRect.left.roundToInt(), fittedRect.top.roundToInt()) }
              .size(
                width = with(density) { fittedRect.width.toDp() },
                height = with(density) { fittedRect.height.toDp() },
              )
              .background(Color.White, RoundedCornerShape(2.dp)),
        )
      }

      if (fittedRect.width > 1f && fittedRect.height > 1f) {
        if (showLineGuides) {
          detectedLines.forEachIndexed { idx, ln ->
            val lx = (fittedRect.left + ln.xNorm * fittedRect.width).roundToInt()
            val ly = (fittedRect.top + ln.yNorm * fittedRect.height).roundToInt()
            val lw = with(density) { (fittedRect.width * ln.widthNorm).toDp().coerceAtLeast(14.dp) }
            val lh = with(density) { (fittedRect.height * ln.heightNorm).toDp().coerceAtLeast(8.dp) }
            Box(
              modifier =
                Modifier
                  .offset { IntOffset(lx, ly) }
                  .size(width = lw, height = lh)
                  .background(primary.copy(alpha = 0.08f), RoundedCornerShape(2.dp))
                  .border(0.75.dp, primary.copy(alpha = 0.38f), RoundedCornerShape(2.dp))
                  .clickable { onSelectDetectedLine(ln) }
                  .testTag("linea_detectada_$idx"),
            )
          }
        }

        // Marco azul suave de márgenes seguros de impresión + guías magnéticas centrales
        if (isInteracting && selectedLayer != null) {
          val guideSnapshot =
            activeGuideState
              ?: snapMoveToMagneticGuides(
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

        layers.forEach { layer ->
          val isSelected = layer.id == selectedLayerId
          ComposerLayerNode(
            layer = layer,
            isSelected = isSelected,
            fittedRect = fittedRect,
            primary = primary,
            resolveTextFont = resolveTextFont,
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
          val leftPx = fittedRect.left + selectedLayer.xNorm * fittedRect.width
          val topPx = fittedRect.top + selectedLayer.yNorm * fittedRect.height
          val widthPx = (fittedRect.width * selectedLayer.widthNorm).coerceAtLeast(24f)
          val heightPx = (fittedRect.height * selectedLayer.heightNorm).coerceAtLeast(12f)
          val hitBoxDp = 48.dp
          val hitHalfPx = with(density) { (hitBoxDp / 2).toPx() }

          // Área táctil accesible 48x48 dp alrededor del tirador visual de 30 dp
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .offset {
                  IntOffset(
                    (leftPx + widthPx - hitHalfPx).roundToInt(),
                    (topPx + heightPx - hitHalfPx).roundToInt(),
                  )
                }
                .size(hitBoxDp)
                .testTag("manija_estirar_corrector")
                .pointerInput(selectedLayer.id, fittedRect, canvasZoom) {
                  detectDragGestures(
                    onDragStart = {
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
                    onDragEnd = endInteractiveGesture,
                    onDragCancel = endInteractiveGesture,
                    onDrag = { change, drag ->
                      change.consume()
                      resizeByPx(drag.x, drag.y)
                    },
                  )
                },
          ) {
            Surface(
              shape = CircleShape,
              color = Color.White,
              contentColor = primary,
              shadowElevation = 5.dp,
              border = BorderStroke(1.8.dp, primary),
              modifier = Modifier.size(30.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.OpenInFull, contentDescription = "Estirar ancho y alto", modifier = Modifier.size(15.dp))
              }
            }
          }

          OffsetPlacementHandle(
            targetLeftPx = leftPx,
            targetTopPx = topPx,
            targetWidthPx = widthPx,
            targetHeightPx = heightPx,
            containerHeightPx = previewBoxSize.height.toFloat(),
            accentColor = primary,
            onDragStateChange = { dragging ->
              if (dragging) beginMoveGesture(selectedLayer) else endInteractiveGesture()
            },
            onDragDeltaPx = moveByPx,
            testTag = "manija_corrector_pdf",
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
