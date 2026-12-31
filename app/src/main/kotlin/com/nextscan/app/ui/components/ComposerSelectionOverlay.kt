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
 * Controles profesionales de selección de capa (`zIndex = 1000f`):
 * - Las 4 esquinas (TL, TR, BL, BR) son interactivas con área táctil `48 dp` manteniendo anclada la
 *   esquina opuesta.
 * - Ambas píldoras laterales (izquierda y derecha) ajustan el ancho del párrafo en tiempo real.
 * - Asa de precisión desplazada en bloques pequeños para no tapar el contenido con el dedo.
 * - Cápsula flotante contextual que se oculta durante el arrastre y reaparece al soltar.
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
  onBeginResize: (LayerResizeHandle) -> Unit,
  onEndGesture: () -> Unit,
  onResizeHandleDeltaPx: (LayerResizeHandle, Float, Float) -> Unit,
  onMoveDragStateChange: (Boolean) -> Unit,
  onMoveDeltaPx: (Float, Float) -> Unit,
  onRotateLayerToDeg: ((Float) -> Unit)? = null,
  onBeginRotate: (() -> Unit)? = null,
  onEndRotate: (() -> Unit)? = null,
) {
  val isLocked = floatingActions.isLocked
  val density = LocalDensity.current
  val leftPx = fittedRect.left + selectedLayer.xNorm * fittedRect.width
  val topPx = fittedRect.top + selectedLayer.yNorm * fittedRect.height
  val widthPx = (fittedRect.width * selectedLayer.widthNorm).coerceAtLeast(24f)
  val heightPx = (fittedRect.height * selectedLayer.heightNorm).coerceAtLeast(12f)
  val cornerVisualHalfPx = with(density) { 7.dp.toPx() }
  val hitBoxDp = 48.dp
  val hitHalfPx = with(density) { (hitBoxDp / 2).toPx() }

  val currentOnBeginResize by rememberUpdatedState(onBeginResize)
  val currentOnEndGesture by rememberUpdatedState(onEndGesture)
  val currentOnResizeDelta by rememberUpdatedState(onResizeHandleDeltaPx)

  Box(modifier = Modifier.fillMaxSize().zIndex(1000f)) {
    if (isLocked) {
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
      val corners =
        listOf(
          Triple(LayerResizeHandle.TOP_LEFT, leftPx to topPx, "manija_esquina_sup_izq"),
          Triple(LayerResizeHandle.TOP_RIGHT, (leftPx + widthPx) to topPx, "manija_esquina_sup_der"),
          Triple(LayerResizeHandle.BOTTOM_LEFT, leftPx to (topPx + heightPx), "manija_esquina_inf_izq"),
          Triple(LayerResizeHandle.BOTTOM_RIGHT, (leftPx + widthPx) to (topPx + heightPx), "manija_estirar_corrector"),
        )
      corners.forEach { (handle, pos, tag) ->
        val isPrimaryCorner = handle == LayerResizeHandle.BOTTOM_RIGHT
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .offset { IntOffset((pos.first - hitHalfPx).roundToInt(), (pos.second - hitHalfPx).roundToInt()) }
              .size(hitBoxDp)
              .testTag(tag)
              .pointerInput(selectedLayer.id, handle) {
                detectDragGestures(
                  onDragStart = { currentOnBeginResize(handle) },
                  onDragEnd = { currentOnEndGesture() },
                  onDragCancel = { currentOnEndGesture() },
                  onDrag = { change, drag ->
                    change.consume()
                    currentOnResizeDelta(handle, drag.x, drag.y)
                  },
                )
              },
        ) {
          Surface(
            shape = CircleShape,
            color = Color.White,
            shadowElevation = if (isPrimaryCorner) 4.dp else 3.dp,
            border = BorderStroke(if (isPrimaryCorner) 2.2.dp else 1.8.dp, primary),
            modifier = Modifier.size(if (isPrimaryCorner) 18.dp else 14.dp),
          ) {}
        }
      }

      if (heightPx >= with(density) { 30.dp.toPx() }) {
        val sideHandles =
          listOf(
            Triple(LayerResizeHandle.LEFT_EDGE, leftPx, "manija_ancho_izquierdo"),
            Triple(LayerResizeHandle.RIGHT_EDGE, leftPx + widthPx, "manija_ancho_derecho"),
          )
        sideHandles.forEach { (handle, edgeX, tag) ->
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .offset { IntOffset((edgeX - hitHalfPx).roundToInt(), (topPx + heightPx * 0.5f - hitHalfPx).roundToInt()) }
                .size(hitBoxDp)
                .testTag(tag)
                .pointerInput(selectedLayer.id, handle) {
                  detectDragGestures(
                    onDragStart = { currentOnBeginResize(handle) },
                    onDragEnd = { currentOnEndGesture() },
                    onDragCancel = { currentOnEndGesture() },
                    onDrag = { change, drag ->
                      change.consume()
                      currentOnResizeDelta(handle, drag.x, 0f)
                    },
                  )
                },
          ) {
            Surface(
              shape = RoundedCornerShape(4.dp),
              color = Color.White,
              shadowElevation = 3.dp,
              border = BorderStroke(1.6.dp, primary),
              modifier = Modifier.size(width = 7.dp, height = 22.dp),
            ) {}
          }
        }
      }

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

      if (supportsTwoFingerTransform(selectedLayer) && onRotateLayerToDeg != null) {
        ComposerRotationEdgeHandle(
          layerId = selectedLayer.id,
          currentAngleDeg = effectiveLayerRotationDeg(selectedLayer),
          boxLeftPx = leftPx,
          boxTopPx = topPx,
          boxWidthPx = widthPx,
          boxHeightPx = heightPx,
          containerWidthPx = containerWidthPx,
          primary = primary,
          onBeginRotate = {
            onBeginRotate?.invoke()
            onMoveDragStateChange(true)
          },
          onRotateToDeg = onRotateLayerToDeg,
          onEndRotate = {
            onMoveDragStateChange(false)
            onEndRotate?.invoke()
          },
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
      onOpenPosition = floatingActions.onOpenPosition,
    )
  }
}
