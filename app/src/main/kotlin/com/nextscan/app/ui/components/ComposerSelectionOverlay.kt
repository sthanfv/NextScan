package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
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
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Controles estándar de selección de capa (`zIndex = 1000f`):
 * - 4 nodos circulares limpios en las esquinas (redimensionar caja libremente).
 * - 2 píldoras verticales laterales (ajustar ancho del párrafo sin deformar la altura).
 * - Asa de arrastre de precisión solo en bloques muy pequeños (para no tapar palabras cortas).
 * - Cápsula flotante contextual inteligente que se oculta al arrastrar y reaparece al detenerse.
 */
@Composable
internal fun ComposerSelectionOverlay(
  selectedLayer: PageComposerLayer,
  fittedRect: Rect,
  containerWidthPx: Float,
  containerHeightPx: Float,
  canvasZoom: Float,
  primary: Color,
  isInteracting: Boolean = false,
  hasDetectedText: Boolean = false,
  selectionMode: PageSelectionMode = PageSelectionMode.PARAGRAPHS,
  floatingActions: ComposerFloatingActions = ComposerFloatingActions(),
  onBeginResize: () -> Unit,
  onEndGesture: () -> Unit,
  onResizeDeltaPx: (Float, Float) -> Unit,
  onMoveDragStateChange: (Boolean) -> Unit,
  onMoveDeltaPx: (Float, Float) -> Unit,
) {
  val isLocked = floatingActions.isLocked
  val density = LocalDensity.current
  val leftPx = fittedRect.left + selectedLayer.xNorm * fittedRect.width
  val topPx = fittedRect.top + selectedLayer.yNorm * fittedRect.height
  val widthPx = (fittedRect.width * selectedLayer.widthNorm).coerceAtLeast(24f)
  val heightPx = (fittedRect.height * selectedLayer.heightNorm).coerceAtLeast(12f)
  val cornerVisualDp = 14.dp
  val cornerVisualHalfPx = with(density) { (cornerVisualDp / 2).toPx() }
  val hitBoxDp = 48.dp
  val hitHalfPx = with(density) { (hitBoxDp / 2).toPx() }

  val currentOnBeginResize by rememberUpdatedState(onBeginResize)
  val currentOnEndGesture by rememberUpdatedState(onEndGesture)
  val currentOnResizeDeltaPx by rememberUpdatedState(onResizeDeltaPx)

  Box(modifier = Modifier.fillMaxSize().zIndex(1000f)) {
    if (isLocked) {
      // Indicador discreto de bloqueo en la esquina superior derecha
      Surface(
        shape = CircleShape,
        color = Color(0xFF16181F),
        contentColor = Color.White,
        shadowElevation = 4.dp,
        border = BorderStroke(1.2.dp, primary),
        modifier =
          Modifier
            .offset {
              IntOffset((leftPx + widthPx - cornerVisualHalfPx * 2f).roundToInt(), (topPx - cornerVisualHalfPx).coerceAtLeast(0f).roundToInt())
            }
            .size(24.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.Lock, contentDescription = tr("Elemento bloqueado", "Locked item"), modifier = Modifier.size(13.dp))
        }
      }
    } else {
      // 3 nodos visuales de esquina (TL, TR, BL)
      val passiveCorners =
        listOf(
          leftPx - cornerVisualHalfPx to topPx - cornerVisualHalfPx,
          leftPx + widthPx - cornerVisualHalfPx to topPx - cornerVisualHalfPx,
          leftPx - cornerVisualHalfPx to topPx + heightPx - cornerVisualHalfPx,
        )
      passiveCorners.forEach { (cx, cy) ->
        Surface(
          shape = CircleShape,
          color = Color.White,
          shadowElevation = 3.dp,
          border = BorderStroke(1.8.dp, primary),
          modifier = Modifier.offset { IntOffset(cx.roundToInt(), cy.roundToInt()) }.size(cornerVisualDp),
        ) {}
      }

      // Píldora lateral izquierda (visual) y píldora lateral derecha (interactiva para ancho de párrafo)
      if (heightPx >= with(density) { 30.dp.toPx() }) {
        val pillW = 7.dp
        val pillH = 22.dp
        val pillHalfW = with(density) { (pillW / 2).toPx() }
        val pillHalfH = with(density) { (pillH / 2).toPx() }
        Surface(
          shape = RoundedCornerShape(4.dp),
          color = Color.White,
          shadowElevation = 3.dp,
          border = BorderStroke(1.6.dp, primary),
          modifier =
            Modifier
              .offset { IntOffset((leftPx - pillHalfW).roundToInt(), (topPx + heightPx * 0.5f - pillHalfH).roundToInt()) }
              .size(width = pillW, height = pillH),
        ) {}

        val sideHitDp = 48.dp
        val sideHitHalfPx = with(density) { (sideHitDp / 2).toPx() }
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .offset {
                IntOffset((leftPx + widthPx - sideHitHalfPx).roundToInt(), (topPx + heightPx * 0.5f - sideHitHalfPx).roundToInt())
              }
              .size(sideHitDp)
              .testTag("manija_ancho_derecho")
              .pointerInput(selectedLayer.id) {
                detectDragGestures(
                  onDragStart = { currentOnBeginResize() },
                  onDragEnd = { currentOnEndGesture() },
                  onDragCancel = { currentOnEndGesture() },
                  onDrag = { change, drag ->
                    change.consume()
                    currentOnResizeDeltaPx(drag.x, 0f)
                  },
                )
              },
        ) {
          Surface(
            shape = RoundedCornerShape(4.dp),
            color = Color.White,
            shadowElevation = 3.dp,
            border = BorderStroke(1.6.dp, primary),
            modifier = Modifier.size(width = pillW, height = pillH),
          ) {}
        }
      }

      // Esquina inferior derecha interactiva (redimensionar H+V sin icono duplicado de mover)
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .offset { IntOffset((leftPx + widthPx - hitHalfPx).roundToInt(), (topPx + heightPx - hitHalfPx).roundToInt()) }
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
          shadowElevation = 4.dp,
          border = BorderStroke(2.2.dp, primary),
          modifier = Modifier.size(18.dp),
        ) {}
      }

      // Asa de precisión solo cuando el bloque es pequeño para que el dedo no tape el texto
      val isCompactTarget = widthPx < with(density) { 120.dp.toPx() } || heightPx < with(density) { 52.dp.toPx() }
      if (isCompactTarget) {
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

    ComposerFloatingActionPill(
      selectedLayer = selectedLayer,
      isInteracting = isInteracting,
      isLocked = isLocked,
      hasDetectedText = hasDetectedText,
      selectionMode = selectionMode,
      canBringForward = floatingActions.canBringForward,
      canSendBackward = floatingActions.canSendBackward,
      targetLeftPx = leftPx,
      targetTopPx = topPx,
      targetWidthPx = widthPx,
      targetHeightPx = heightPx,
      containerWidthPx = containerWidthPx,
      containerHeightPx = containerHeightPx,
      onEditText = floatingActions.onEditText,
      onOpenStyle = floatingActions.onOpenStyle,
      onSelectMode = floatingActions.onSelectMode,
      onSelectAllPageText = floatingActions.onSelectAllPageText,
      onDuplicate = floatingActions.onDuplicate,
      onDelete = floatingActions.onDelete,
      onToggleLock = floatingActions.onToggleLock,
      onBringForward = floatingActions.onBringForward,
      onSendBackward = floatingActions.onSendBackward,
      onStartMultiSelect = floatingActions.onStartMultiSelect,
    )
  }
}
