package com.nextscan.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.nextscan.app.domain.model.PageComposerLayer
import kotlin.math.abs
import kotlin.math.hypot

/** Límites simétricos seguros de traslación `(panX, panY)` para el lienzo con zoom o teclado abierto. */
internal data class CanvasPanBounds(
  val maxPanX: Float,
  val maxPanY: Float,
)

/**
 * Convierte un punto local `(localX, localY)` dentro del contenedor sin escalar a coordenadas de
 * pantalla tras aplicar `graphicsLayer` con origen centrado (`scaleX/Y`, `translationX/Y`).
 */
internal fun pageLocalToScreen(
  localX: Float,
  localY: Float,
  viewport: IntSize,
  zoom: Float,
  panX: Float,
  panY: Float,
): Offset {
  val cx = viewport.width * 0.5f
  val cy = viewport.height * 0.5f
  return Offset(
    x = cx + (localX - cx) * zoom + panX,
    y = cy + (localY - cy) * zoom + panY,
  )
}

/**
 * Calcula el rectángulo proyectado en pantalla de [layer] expandido con margen generoso para
 * proteger las dos gotas nativas de selección de Android y evitar interceptar gestos del editor.
 */
internal fun computeActiveLayerScreenRect(
  layer: PageComposerLayer?,
  fittedRect: Rect,
  viewport: IntSize,
  zoom: Float,
  panX: Float,
  panY: Float,
  sideMarginPx: Float = 40f,
  bottomMarginPx: Float = 72f,
): Rect? {
  val invalidViewport = viewport.width <= 0 || viewport.height <= 0
  val invalidFitted = fittedRect.width <= 1f || fittedRect.height <= 1f
  if (layer == null || invalidViewport || invalidFitted) return null
  val localLeft = fittedRect.left + layer.xNorm * fittedRect.width
  val localTop = fittedRect.top + layer.yNorm * fittedRect.height
  val localRight = localLeft + (fittedRect.width * layer.widthNorm).coerceAtLeast(24f)
  val localBottom = localTop + (fittedRect.height * layer.heightNorm).coerceAtLeast(18f)
  val topLeft = pageLocalToScreen(localLeft, localTop, viewport, zoom, panX, panY)
  val bottomRight = pageLocalToScreen(localRight, localBottom, viewport, zoom, panX, panY)
  return Rect(
    left = topLeft.x - sideMarginPx,
    top = topLeft.y - sideMarginPx,
    right = bottomRight.x + sideMarginPx,
    bottom = bottomRight.y + bottomMarginPx,
  )
}

/**
 * Calcula cuánto puede desplazarse el lienzo en X e Y garantizando acceso completo desde el borde
 * superior (encabezado/título) hasta el borde inferior de la hoja incluso cuando el teclado reduce
 * la altura visible y el zoom es cercano a `1×`.
 */
internal fun computeCanvasPanBounds(
  fittedRect: Rect,
  viewport: IntSize,
  zoom: Float,
  imeOpen: Boolean = false,
  edgeAllowancePx: Float = 24f,
  rangeDragActive: Boolean = false,
): CanvasPanBounds {
  val validInputs =
    zoom.isFinite() && edgeAllowancePx.isFinite() &&
      fittedRect.width.isFinite() && fittedRect.height.isFinite()
  val hasCanvas = viewport.width > 0 && viewport.height > 0 && fittedRect.width > 1f && fittedRect.height > 1f
  if (!validInputs || !hasCanvas) {
    return CanvasPanBounds(0f, 0f)
  }
  val safeZoom = zoom.coerceIn(1f, 3.5f)
  val scaledW = fittedRect.width * safeZoom
  val scaledH = fittedRect.height * safeZoom
  val safeAllowance = edgeAllowancePx.coerceAtLeast(0f)
  val effectiveAllowance = if (rangeDragActive) maxOf(safeAllowance, 48f) else safeAllowance
  val maxX =
    if (safeZoom <= 1.02f) 0f
    else ((scaledW - viewport.width) * 0.5f + effectiveAllowance).coerceAtLeast(
      viewport.width * (safeZoom - 1f) * 0.5f,
    )
  val naturalY = ((scaledH - viewport.height) * 0.5f).coerceAtLeast(0f)
  val imeExtraY = if (imeOpen) (viewport.height * 0.45f).coerceAtLeast(effectiveAllowance * 4f) else 0f
  val rangeExtraY = if (rangeDragActive) (viewport.height * 0.24f).coerceAtLeast(effectiveAllowance * 2.5f) else 0f
  val zoomFloorY = if (safeZoom > 1.02f) viewport.height * (safeZoom - 1f) * 0.5f + effectiveAllowance else 0f
  val maxY = maxOf(
    naturalY + effectiveAllowance * (if (safeZoom > 1.02f || rangeDragActive) 1f else 0f),
    zoomFloorY,
    imeExtraY,
    rangeExtraY,
  )
  return CanvasPanBounds(maxPanX = maxX, maxPanY = maxY)
}

/** Aplica zoom/rotación sobre la capa activa o pellizco/paneo libre sobre la página completa. */
private fun applyTwoFingerCanvasTransform(
  event: androidx.compose.ui.input.pointer.PointerEvent,
  fittedRect: Rect,
  previewBoxSize: IntSize,
  canvasZoom: () -> Float,
  panX: () -> Float,
  panY: () -> Float,
  selectedLayer: () -> PageComposerLayer?,
  isLayerLocked: () -> Boolean,
  isInlineEditing: () -> Boolean,
  isImeVisible: () -> Boolean,
  isRangeMode: () -> Boolean,
  onManualPanStart: () -> Unit,
  onTransformSelected: () -> ((Float, Float) -> Unit)?,
  onUpdateTransform: (Float, Float, Float) -> Unit,
) {
  val active = selectedLayer()
  val transformCb = onTransformSelected()
  val canTransformLayer = active != null && supportsTwoFingerTransform(active) && !isLayerLocked() && !isRangeMode()
  if (!isInlineEditing() && canTransformLayer && transformCb != null) {
    val z = event.calculateZoom()
    val rot = event.calculateRotation()
    if (abs(z - 1f) > 0.002f || abs(rot) > 0.1f) transformCb(z, rot)
  } else {
    val nextZoom = (canvasZoom() * event.calculateZoom()).coerceIn(1f, 3.5f)
    val panDelta = event.calculatePan()
    val bounds = computeCanvasPanBounds(fittedRect, previewBoxSize, nextZoom, isImeVisible())
    onManualPanStart()
    if (nextZoom <= 1.02f && !isImeVisible()) {
      onUpdateTransform(nextZoom, 0f, 0f)
    } else {
      onUpdateTransform(
        nextZoom,
        (panX() + panDelta.x).coerceIn(-bounds.maxPanX, bounds.maxPanX),
        (panY() + panDelta.y).coerceIn(-bounds.maxPanY, bounds.maxPanY),
      )
    }
  }
  event.changes.forEach { it.consume() }
}

/** Maneja doble toque centrado en el punto tocado para alternar zoom `1× ↔ 2.0×`. */
private fun applyDoubleTapZoomAtPoint(
  tapOffset: Offset,
  fittedRect: Rect,
  previewBoxSize: IntSize,
  canvasZoom: Float,
  imeOpen: Boolean,
  onManualPanStart: () -> Unit,
  onUpdateTransform: (Float, Float, Float) -> Unit,
) {
  onManualPanStart()
  if (canvasZoom > 1.05f) {
    onUpdateTransform(1f, 0f, 0f)
    return
  }
  val targetZoom = 2.0f
  val rawPanX = (previewBoxSize.width * 0.5f - tapOffset.x) * (targetZoom - 1f)
  val rawPanY = (previewBoxSize.height * 0.5f - tapOffset.y) * (targetZoom - 1f)
  val bounds = computeCanvasPanBounds(fittedRect, previewBoxSize, targetZoom, imeOpen)
  onUpdateTransform(
    targetZoom,
    rawPanX.coerceIn(-bounds.maxPanX, bounds.maxPanX),
    rawPanY.coerceIn(-bounds.maxPanY, bounds.maxPanY),
  )
}

/**
 * Gestos táctiles unificados del lienzo del compositor:
 * - **1 dedo**: desplaza en X/Y libremente cuando hay zoom activo (`> 1.02×`) o teclado abierto, y
 *   permite detectar un tirón al fondo en modo selección para re-mostrar las herramientas inferiores.
 * - **2 dedos**: pellizco y paneo libre (o escala/rotación en imágenes/firmas fuera de edición).
 * - **Doble toque**: zoom `1× ↔ 2.0×` centrado exactamente en el punto tocado.
 * - **Pulsación larga**: inicia selección OCR o crea cuadro de texto según la zona pulsada.
 */
internal fun Modifier.composerCanvasGestures(
  pageNumber: Int,
  fittedRect: Rect,
  previewBoxSize: IntSize,
  canvasZoom: () -> Float,
  panX: () -> Float,
  panY: () -> Float,
  selectedLayer: () -> PageComposerLayer?,
  isLayerLocked: () -> Boolean,
  isInlineEditingKey: Boolean = false,
  isInlineEditing: () -> Boolean = { isInlineEditingKey },
  activeInlineScreenRect: () -> Rect? = { null },
  isImeVisible: () -> Boolean = { false },
  isRangeMode: () -> Boolean = { false },
  onManualPanStart: () -> Unit = {},
  onRevealBottomDockRequest: () -> Unit = {},
  onTransformSelected: () -> ((Float, Float) -> Unit)?,
  onUpdateTransform: (zoom: Float, panX: Float, panY: Float) -> Unit,
  onClearSelection: () -> Unit,
  onLongPressPageNorm: ((Float, Float) -> Unit)? = null,
): Modifier =
  this
    .pointerInput(pageNumber, fittedRect, previewBoxSize, isInlineEditingKey) {
      if (isInlineEditingKey) {
        // En edición en línea, BasicTextField conserva 100 % el doble toque y la pulsación larga para las 2 gotas
        detectTapGestures(
          onTap = { tapOffset ->
            val protectedRect = activeInlineScreenRect()
            if (protectedRect != null && !protectedRect.contains(tapOffset)) onClearSelection()
          },
        )
      } else {
        detectTapGestures(
          onTap = { onClearSelection() },
          onLongPress = { offset ->
            if (!isInlineEditing() && onLongPressPageNorm != null) {
              val pt = screenOffsetToNormalizedPagePoint(offset, fittedRect, previewBoxSize, canvasZoom(), panX(), panY())
              if (pt != null) onLongPressPageNorm(pt.x, pt.y)
            }
          },
          onDoubleTap = { tapOffset ->
            if (!isInlineEditing()) {
              applyDoubleTapZoomAtPoint(
                tapOffset, fittedRect, previewBoxSize, canvasZoom(), isImeVisible(), onManualPanStart, onUpdateTransform,
              )
            }
          },
        )
      }
    }
    .pointerInput(pageNumber, fittedRect, previewBoxSize, isInlineEditingKey) {
      val touchSlop = viewConfiguration.touchSlop
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var panActivated = false
        var totalDx = 0f
        var totalDy = 0f
        var bottomOverscrollPx = 0f
        do {
          val event = awaitPointerEvent()
          val pressedCount = event.changes.count { it.pressed }
          if (pressedCount >= 2) {
            applyTwoFingerCanvasTransform(
              event, fittedRect, previewBoxSize, canvasZoom, panX, panY, selectedLayer, isLayerLocked,
              isInlineEditing, isImeVisible, isRangeMode, onManualPanStart, onTransformSelected, onUpdateTransform,
            )
          } else if (pressedCount == 1 && !isInlineEditingKey && !isInlineEditing()) {
            val change = event.changes.firstOrNull { it.pressed } ?: continue
            val canPan = !change.isConsumed && (canvasZoom() > 1.02f || isImeVisible() || isRangeMode())
            if (!canPan) continue
            val delta = change.position - change.previousPosition
            if (!panActivated) {
              totalDx += delta.x
              totalDy += delta.y
              if (hypot(totalDx, totalDy) > touchSlop) {
                panActivated = true
                if (canvasZoom() > 1.02f || isImeVisible()) onManualPanStart()
              }
            }
            if (panActivated) {
              bottomOverscrollPx = applySingleFingerPanStep(
                delta = delta, downY = down.position.y, fittedRect = fittedRect, previewBoxSize = previewBoxSize,
                curZoom = canvasZoom(), curPanX = panX(), curPanY = panY(), imeOpen = isImeVisible(), inRange = isRangeMode(),
                bottomOverscrollPx = bottomOverscrollPx, onUpdateTransform = onUpdateTransform,
                onRevealBottomDockRequest = onRevealBottomDockRequest,
              )
              change.consume()
            }
          }
        } while (event.changes.any { it.pressed })
      }
    }

private fun applySingleFingerPanStep(
  delta: Offset,
  downY: Float,
  fittedRect: Rect,
  previewBoxSize: IntSize,
  curZoom: Float,
  curPanX: Float,
  curPanY: Float,
  imeOpen: Boolean,
  inRange: Boolean,
  bottomOverscrollPx: Float,
  onUpdateTransform: (zoom: Float, panX: Float, panY: Float) -> Unit,
  onRevealBottomDockRequest: () -> Unit,
): Float {
  val bounds = computeCanvasPanBounds(fittedRect, previewBoxSize, curZoom, imeOpen, rangeDragActive = inRange)
  val activePan = curZoom > 1.02f || imeOpen || (inRange && (curPanY != 0f || bounds.maxPanY > 0f))
  val overscrollHit =
    if (activePan) {
      val nextX = (curPanX + delta.x).coerceIn(-bounds.maxPanX, bounds.maxPanX)
      val nextY = (curPanY + delta.y).coerceIn(-bounds.maxPanY, bounds.maxPanY)
      onUpdateTransform(curZoom, nextX, nextY)
      inRange && delta.y < 0f && nextY <= -bounds.maxPanY + 2f
    } else {
      inRange && delta.y < 0f && downY > previewBoxSize.height * 0.45f
    }
  if (!overscrollHit) return bottomOverscrollPx
  val nextOverscroll = bottomOverscrollPx - delta.y
  return if (nextOverscroll > 72f) {
    onRevealBottomDockRequest()
    0f
  } else {
    nextOverscroll
  }
}

/** Transformación de cámara calculada para enfocar la línea activa sobre el teclado virtual. */
internal data class InlineFocusCamera(
  val zoom: Float,
  val panX: Float,
  val panY: Float,
)

/**
 * Calcula un acercamiento adaptativo y desplazamiento suave para mantener visible el cursor de una
 * capa de texto en línea cuando aparece el teclado virtual en teléfonos, plegables o tablets,
 * permitiendo siempre subir hasta el encabezado superior con un dedo.
 */
internal fun computeInlineFocusCamera(
  layer: PageComposerLayer.TextBox,
  fittedRect: Rect,
  viewport: IntSize,
  cursorLocalCenterY: Float,
  currentZoom: Float,
  isCompactWidth: Boolean = true,
): InlineFocusCamera {
  val validInputs =
    cursorLocalCenterY.isFinite() && currentZoom.isFinite() &&
      fittedRect.left.isFinite() && fittedRect.top.isFinite() &&
      fittedRect.width.isFinite() && fittedRect.height.isFinite()
  val hasCanvas = viewport.width > 0 && viewport.height > 0 && fittedRect.width > 1f && fittedRect.height > 1f
  if (!validInputs || !hasCanvas) {
    return InlineFocusCamera(1f, 0f, 0f)
  }
  val boxCenterX = fittedRect.left + (layer.xNorm + layer.widthNorm * 0.5f) * fittedRect.width
  val boxTopY = fittedRect.top + layer.yNorm * fittedRect.height
  val boxHeightPx = fittedRect.height * layer.heightNorm
  val clampedLocalY = cursorLocalCenterY.coerceIn(0f, maxOf(boxHeightPx, fittedRect.height))
  val focusY = boxTopY + clampedLocalY
  val focusNormY = ((focusY - fittedRect.top) / fittedRect.height).coerceIn(0f, 1f)

  val baseZoom =
    if (isCompactWidth) {
      when {
        layer.fontSizePt <= 10.5f -> 1.72f
        layer.fontSizePt <= 13.5f -> 1.50f
        layer.fontSizePt <= 18f -> 1.28f
        else -> 1.12f
      }
    } else {
      when {
        layer.fontSizePt <= 10.5f -> 1.36f
        layer.fontSizePt <= 13.5f -> 1.20f
        else -> 1.0f
      }
    }
  val lowerLiftZoom =
    if (focusNormY > 0.55f) {
      if (isCompactWidth) 1.48f else 1.26f
    } else {
      1f
    }
  val targetZoom = maxOf(baseZoom, lowerLiftZoom, if (currentZoom > 1.8f) currentZoom else 1f).coerceIn(1f, 2.35f)
  val vpCenterX = viewport.width * 0.5f
  val vpCenterY = viewport.height * 0.5f
  val desiredScreenY = viewport.height * (if (isCompactWidth) 0.40f else 0.44f)
  val rawPanX = (vpCenterX - boxCenterX) * targetZoom
  val rawPanY = desiredScreenY - vpCenterY - (focusY - vpCenterY) * targetZoom
  val maxPanX = viewport.width * (targetZoom - 1f) * 0.5f
  val maxPanY = viewport.height * (targetZoom - 1f) * 0.5f
  return InlineFocusCamera(
    zoom = targetZoom,
    panX = rawPanX.coerceIn(-maxPanX, maxPanX),
    panY = rawPanY.coerceIn(-maxPanY, maxPanY),
  )
}
