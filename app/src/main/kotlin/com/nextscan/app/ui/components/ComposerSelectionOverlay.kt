package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.domain.model.PageComposerLayer
import kotlin.math.roundToInt

/**
 * Controles flotantes de la capa seleccionada dibujados siempre por encima de todas las capas
 * (`zIndex = 1000f`): botón rápido `×` para quitar, tirador de esquina y asa adaptativa de arrastre.
 */
@Composable
internal fun ComposerSelectionOverlay(
  selectedLayer: PageComposerLayer,
  fittedRect: Rect,
  containerWidthPx: Float,
  containerHeightPx: Float,
  canvasZoom: Float,
  primary: Color,
  onDeleteSelectedLayer: (() -> Unit)?,
  onBeginResize: () -> Unit,
  onEndGesture: () -> Unit,
  onResizeDeltaPx: (Float, Float) -> Unit,
  onMoveDragStateChange: (Boolean) -> Unit,
  onMoveDeltaPx: (Float, Float) -> Unit,
) {
  val density = LocalDensity.current
  val leftPx = fittedRect.left + selectedLayer.xNorm * fittedRect.width
  val topPx = fittedRect.top + selectedLayer.yNorm * fittedRect.height
  val widthPx = (fittedRect.width * selectedLayer.widthNorm).coerceAtLeast(24f)
  val heightPx = (fittedRect.height * selectedLayer.heightNorm).coerceAtLeast(12f)
  val hitBoxDp = 48.dp
  val hitHalfPx = with(density) { (hitBoxDp / 2).toPx() }

  val currentOnBeginResize by rememberUpdatedState(onBeginResize)
  val currentOnEndGesture by rememberUpdatedState(onEndGesture)
  val currentOnResizeDeltaPx by rememberUpdatedState(onResizeDeltaPx)

  Box(modifier = Modifier.fillMaxSize().zIndex(1000f)) {
    if (onDeleteSelectedLayer != null) {
      val closeSizeDp = 30.dp
      val closeHitDp = 44.dp
      val closeHalfPx = with(density) { (closeHitDp / 2).toPx() }
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .offset {
              IntOffset(
                (leftPx + widthPx - closeHalfPx).roundToInt(),
                (topPx - closeHalfPx).coerceAtLeast(0f).roundToInt(),
              )
            }
            .size(closeHitDp)
            .clickable { onDeleteSelectedLayer() }
            .testTag("btn_quitar_capa_x"),
      ) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.error,
          contentColor = MaterialTheme.colorScheme.onError,
          shadowElevation = 5.dp,
          border = BorderStroke(1.5.dp, Color.White),
          modifier = Modifier.size(closeSizeDp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, contentDescription = "Quitar elemento", modifier = Modifier.size(16.dp))
          }
        }
      }
    }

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
          .pointerInput(selectedLayer.id) {
            detectDragGestures(
              onDragStart = { currentOnBeginResize() },
              onDragEnd = { currentOnEndGesture() },
              onDragCancel = { currentOnEndGesture() },
              onDrag = { change, drag ->
                change.consume()
                currentOnResizeDeltaPx(drag.x, drag.y)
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
          Icon(Icons.Rounded.OpenWith, contentDescription = "Redimensionar en horizontal y vertical", modifier = Modifier.size(16.dp))
        }
      }
    }

    OffsetPlacementHandle(
      targetLeftPx = leftPx,
      targetTopPx = topPx,
      targetWidthPx = widthPx,
      targetHeightPx = heightPx,
      containerHeightPx = containerHeightPx,
      containerWidthPx = containerWidthPx,
      accentColor = primary,
      onDragStateChange = onMoveDragStateChange,
      onDragDeltaPx = onMoveDeltaPx,
      testTag = "manija_corrector_pdf",
    )
  }
}
