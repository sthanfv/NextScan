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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Rota un punto alrededor de `(cx, cy)` según el ángulo en grados (sentido horario en pantalla). */
internal fun rotateLayerPoint(px: Float, py: Float, cx: Float, cy: Float, angleDeg: Float): Offset {
  if (angleDeg == 0f) return Offset(px, py)
  val rad = angleDeg.toDouble() * PI / 180.0
  val c = cos(rad).toFloat()
  val s = sin(rad).toFloat()
  val dx = px - cx
  val dy = py - cy
  return Offset(cx + dx * c - dy * s, cy + dx * s + dy * c)
}

/** Convierte un delta de arrastre en pantalla al sistema local no rotado de la capa (`R(-θ)`). */
internal fun rotateDeltaToLocalFrame(dx: Float, dy: Float, angleDeg: Float): Offset {
  if (angleDeg == 0f) return Offset(dx, dy)
  val rad = angleDeg.toDouble() * PI / 180.0
  val c = cos(rad).toFloat()
  val s = sin(rad).toFloat()
  return Offset(dx * c + dy * s, -dx * s + dy * c)
}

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

  val isRotatable = supportsTwoFingerTransform(selectedLayer)
  val rotationDeg = if (isRotatable) effectiveLayerRotationDeg(selectedLayer) else 0f
  val centerX = leftPx + widthPx * 0.5f
  val centerY = topPx + heightPx * 0.5f
  val currentRotationDeg by rememberUpdatedState(rotationDeg)

  val currentOnBeginResize by rememberUpdatedState(onBeginResize)
  val currentOnEndGesture by rememberUpdatedState(onEndGesture)
  val currentOnResizeDelta by rememberUpdatedState(onResizeHandleDeltaPx)

  Box(modifier = Modifier.fillMaxSize().zIndex(1000f)) {
    if (isLocked) {
      val lockPos = rotateLayerPoint(leftPx + widthPx, topPx, centerX, centerY, rotationDeg)
      Surface(
        shape = CircleShape,
        color = Color(0xFF16181F),
        contentColor = Color.White,
        shadowElevation = 4.dp,
        border = BorderStroke(1.2.dp, primary),
        modifier =
          Modifier
            .offset {
              IntOffset((lockPos.x - cornerVisualHalfPx * 2f).roundToInt(), (lockPos.y - cornerVisualHalfPx).coerceAtLeast(0f).roundToInt())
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
          Triple(LayerResizeHandle.TOP_LEFT, rotateLayerPoint(leftPx, topPx, centerX, centerY, rotationDeg), "manija_esquina_sup_izq"),
          Triple(LayerResizeHandle.TOP_RIGHT, rotateLayerPoint(leftPx + widthPx, topPx, centerX, centerY, rotationDeg), "manija_esquina_sup_der"),
          Triple(LayerResizeHandle.BOTTOM_LEFT, rotateLayerPoint(leftPx, topPx + heightPx, centerX, centerY, rotationDeg), "manija_esquina_inf_izq"),
          Triple(
            LayerResizeHandle.BOTTOM_RIGHT,
            rotateLayerPoint(leftPx + widthPx, topPx + heightPx, centerX, centerY, rotationDeg),
            "manija_estirar_corrector",
          ),
        )
      corners.forEach { (handle, pos, tag) ->
        val isPrimaryCorner = handle == LayerResizeHandle.BOTTOM_RIGHT
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .offset { IntOffset((pos.x - hitHalfPx).roundToInt(), (pos.y - hitHalfPx).roundToInt()) }
              .size(hitBoxDp)
              .testTag(tag)
              .pointerInput(selectedLayer.id, handle) {
                detectDragGestures(
                  onDragStart = { currentOnBeginResize(handle) },
                  onDragEnd = { currentOnEndGesture() },
                  onDragCancel = { currentOnEndGesture() },
                  onDrag = { change, drag ->
                    change.consume()
                    val localDrag = rotateDeltaToLocalFrame(drag.x, drag.y, currentRotationDeg)
                    currentOnResizeDelta(handle, localDrag.x, localDrag.y)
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
            Triple(LayerResizeHandle.LEFT_EDGE, rotateLayerPoint(leftPx, centerY, centerX, centerY, rotationDeg), "manija_ancho_izquierdo"),
            Triple(LayerResizeHandle.RIGHT_EDGE, rotateLayerPoint(leftPx + widthPx, centerY, centerX, centerY, rotationDeg), "manija_ancho_derecho"),
          )
        sideHandles.forEach { (handle, pos, tag) ->
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .offset { IntOffset((pos.x - hitHalfPx).roundToInt(), (pos.y - hitHalfPx).roundToInt()) }
                .size(hitBoxDp)
                .testTag(tag)
                .pointerInput(selectedLayer.id, handle) {
                  detectDragGestures(
                    onDragStart = { currentOnBeginResize(handle) },
                    onDragEnd = { currentOnEndGesture() },
                    onDragCancel = { currentOnEndGesture() },
                    onDrag = { change, drag ->
                      change.consume()
                      val localDrag = rotateDeltaToLocalFrame(drag.x, drag.y, currentRotationDeg)
                      currentOnResizeDelta(handle, localDrag.x, 0f)
                    },
                  )
                },
          ) {
            Surface(
              shape = RoundedCornerShape(4.dp),
              color = Color.White,
              shadowElevation = 3.dp,
              border = BorderStroke(1.6.dp, primary),
              modifier = Modifier.size(width = 7.dp, height = 22.dp).graphicsLayer { rotationZ = rotationDeg },
            ) {}
          }
        }
      }

      val showRotationHandle = !isLocked && supportsTwoFingerTransform(selectedLayer) && onRotateLayerToDeg != null
      val rotationRect =
        if (showRotationHandle) {
          computeRotationHandleBounds(
            boxLeftPx = leftPx, boxTopPx = topPx, boxWidthPx = widthPx, boxHeightPx = heightPx,
            containerWidthPx = containerWidthPx, currentAngleDeg = rotationDeg,
            hitHalfPx = hitHalfPx, stemGapPx = with(density) { 30.dp.toPx() },
            badgeOffsetX = with(density) { 26.dp.toPx() }, badgeWidthPx = with(density) { 54.dp.toPx() },
          )
        } else null
      val isCompactTarget = widthPx < with(density) { 160.dp.toPx() } || heightPx < with(density) { 68.dp.toPx() }
      val offsetPlacement =
        if (isCompactTarget) {
          computeOffsetHandlePlacement(
            targetLeftPx = leftPx, targetTopPx = topPx, targetWidthPx = widthPx, targetHeightPx = heightPx,
            containerWidthPx = containerWidthPx, containerHeightPx = containerHeightPx,
            touchRadiusPx = with(density) { 24.dp.toPx() }, stemGapPx = with(density) { 48.dp.toPx() },
            edgeMarginPx = with(density) { 6.dp.toPx() }, avoidRects = listOfNotNull(rotationRect),
          )
        } else null
      if (offsetPlacement != null) {
        OffsetPlacementHandle(
          targetLeftPx = leftPx, targetTopPx = topPx, targetWidthPx = widthPx, targetHeightPx = heightPx,
          containerHeightPx = containerHeightPx, containerWidthPx = containerWidthPx,
          accentColor = primary, onDragStateChange = onMoveDragStateChange, onDragDeltaPx = onMoveDeltaPx,
          testTag = "manija_corrector_pdf", placement = offsetPlacement,
        )
      }

      if (showRotationHandle && onRotateLayerToDeg != null) {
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
      val forbiddenRects = listOfNotNull(rotationRect, offsetPlacement?.occupiedRect)
      ComposerFloatingActionPill(
        selectedLayer = selectedLayer, isInteracting = isInteracting, isLocked = isLocked,
        hasDetectedText = hasDetectedText, selectionMode = selectionMode,
        canBringForward = floatingActions.canBringForward, canSendBackward = floatingActions.canSendBackward,
        targetLeftPx = leftPx, targetTopPx = topPx, targetWidthPx = widthPx, targetHeightPx = heightPx,
        containerWidthPx = containerWidthPx, containerHeightPx = containerHeightPx,
        onEditText = floatingActions.onEditText, onOpenStyle = floatingActions.onOpenStyle,
        onSelectMode = floatingActions.onSelectMode, onSelectAllPageText = floatingActions.onSelectAllPageText,
        onDuplicate = floatingActions.onDuplicate, onDelete = floatingActions.onDelete,
        onToggleLock = floatingActions.onToggleLock, onBringForward = floatingActions.onBringForward,
        onSendBackward = floatingActions.onSendBackward, onStartMultiSelect = floatingActions.onStartMultiSelect,
        onOpenPosition = floatingActions.onOpenPosition, preferBelow = showRotationHandle, forbiddenRects = forbiddenRects,
      )
    }
    if (isLocked) {
      ComposerFloatingActionPill(
        selectedLayer = selectedLayer, isInteracting = isInteracting, isLocked = true,
        hasDetectedText = hasDetectedText, selectionMode = selectionMode,
        canBringForward = floatingActions.canBringForward, canSendBackward = floatingActions.canSendBackward,
        targetLeftPx = leftPx, targetTopPx = topPx, targetWidthPx = widthPx, targetHeightPx = heightPx,
        containerWidthPx = containerWidthPx, containerHeightPx = containerHeightPx,
        onEditText = floatingActions.onEditText, onOpenStyle = floatingActions.onOpenStyle,
        onSelectMode = floatingActions.onSelectMode, onSelectAllPageText = floatingActions.onSelectAllPageText,
        onDuplicate = floatingActions.onDuplicate, onDelete = floatingActions.onDelete,
        onToggleLock = floatingActions.onToggleLock, onBringForward = floatingActions.onBringForward,
        onSendBackward = floatingActions.onSendBackward, onStartMultiSelect = floatingActions.onStartMultiSelect,
        onOpenPosition = floatingActions.onOpenPosition, preferBelow = false,
      )
    }
  }
}

/** Delega al posicionador inteligente libre de colisiones manteniendo compatibilidad de firma. */
internal fun computeFloatingPillPlacement(
  targetLeftPx: Float,
  targetTopPx: Float,
  targetWidthPx: Float,
  targetHeightPx: Float,
  pillWidthPx: Float,
  pillHeightPx: Float,
  containerWidthPx: Float,
  containerHeightPx: Float,
  gapPx: Float,
  edgeMarginPx: Float,
  preferBelow: Boolean = false,
  forbiddenRects: List<Rect> = emptyList(),
): FloatingPillPlacement =
  computeSmartFloatingPillPlacement(
    targetLeftPx, targetTopPx, targetWidthPx, targetHeightPx, pillWidthPx, pillHeightPx,
    containerWidthPx, containerHeightPx, gapPx, edgeMarginPx, preferBelow, forbiddenRects,
  )
