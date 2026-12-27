package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
import kotlin.math.abs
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
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val paddingPx = with(density) { 6.dp.toPx() }
  val primary = MaterialTheme.colorScheme.primary
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }
  var isInteracting by remember { mutableStateOf(false) }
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

  // Calibración exacta teniendo en cuenta el zoom activo del lienzo
  val moveByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = (fittedRect.width * canvasZoom).coerceAtLeast(1f)
    val h = (fittedRect.height * canvasZoom).coerceAtLeast(1f)
    onMoveSelectedNorm(dx / w, dy / h)
  }

  val resizeByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = (fittedRect.width * canvasZoom).coerceAtLeast(1f)
    val h = (fittedRect.height * canvasZoom).coerceAtLeast(1f)
    onResizeSelectedNorm(dx / w, dy / h)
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

        // Guías magnéticas de centrado horizontal y vertical mientras el usuario arrastra una capa
        if (isInteracting && selectedLayer != null) {
          val cx = selectedLayer.xNorm + selectedLayer.widthNorm * 0.5f
          val cy = selectedLayer.yNorm + selectedLayer.heightNorm * 0.5f
          val alignedX = abs(cx - 0.5f) <= 0.015f
          val alignedY = abs(cy - 0.5f) <= 0.015f
          if (alignedX || alignedY) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
              if (alignedX) {
                val midX = fittedRect.left + fittedRect.width * 0.5f
                drawLine(primary, Offset(midX, fittedRect.top), Offset(midX, fittedRect.bottom), strokeWidth = 2f, pathEffect = dash)
              }
              if (alignedY) {
                val midY = fittedRect.top + fittedRect.height * 0.5f
                drawLine(primary, Offset(fittedRect.left, midY), Offset(fittedRect.right, midY), strokeWidth = 2f, pathEffect = dash)
              }
            }
          }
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
              isInteracting = true
            },
            onDragEnd = { isInteracting = false },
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
                    onDragStart = { isInteracting = true },
                    onDragEnd = { isInteracting = false },
                    onDragCancel = { isInteracting = false },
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
            onDragStateChange = { isInteracting = it },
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
