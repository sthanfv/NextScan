package com.nextscan.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.nextscan.app.domain.model.PageComposerLayer
import kotlin.math.abs

/**
 * Gestos táctiles del lienzo interactivo del compositor:
 * toque simple/doble toque para zoom y gestos de dos dedos para rotar/escalar la capa activa
 * o desplazar/acercar la página completa.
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
  isInlineEditing: () -> Boolean = { false },
  onTransformSelected: () -> ((Float, Float) -> Unit)?,
  onUpdateTransform: (zoom: Float, panX: Float, panY: Float) -> Unit,
  onClearSelection: () -> Unit,
  onLongPressPageNorm: ((Float, Float) -> Unit)? = null,
): Modifier =
  this
    .pointerInput(pageNumber, fittedRect, previewBoxSize) {
      detectTapGestures(
        onTap = { onClearSelection() },
        onLongPress = { offset ->
          if (!isInlineEditing() && onLongPressPageNorm != null) {
            val pt = screenOffsetToNormalizedPagePoint(offset, fittedRect, previewBoxSize, canvasZoom(), panX(), panY())
            if (pt != null) onLongPressPageNorm(pt.x, pt.y)
          }
        },
        onDoubleTap = {
          if (!isInlineEditing()) {
            if (canvasZoom() > 1.05f) {
              onUpdateTransform(1f, 0f, 0f)
            } else {
              onUpdateTransform(2.0f, panX(), panY())
            }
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
            val active = selectedLayer()
            val transformCb = onTransformSelected()
            val canTransformLayer = active != null && supportsTwoFingerTransform(active) && !isLayerLocked()
            if (!isInlineEditing() && canTransformLayer && transformCb != null) {
              val z = event.calculateZoom()
              val rot = event.calculateRotation()
              if (abs(z - 1f) > 0.002f || abs(rot) > 0.1f) {
                transformCb(z, rot)
              }
            } else {
              val nextZoom = (canvasZoom() * event.calculateZoom()).coerceIn(1f, 3.5f)
              val panDelta = event.calculatePan()
              if (nextZoom <= 1.02f) {
                onUpdateTransform(nextZoom, 0f, 0f)
              } else {
                val maxX = previewBoxSize.width * (nextZoom - 1f) * 0.5f
                val maxY = previewBoxSize.height * (nextZoom - 1f) * 0.5f
                val nextX = (panX() + panDelta.x).coerceIn(-maxX, maxX)
                val nextY = (panY() + panDelta.y).coerceIn(-maxY, maxY)
                onUpdateTransform(nextZoom, nextX, nextY)
              }
            }
            event.changes.forEach { it.consume() }
          }
        } while (event.changes.any { it.pressed })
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
 * capa de texto en línea cuando aparece el teclado virtual en teléfonos, plegables o tablets.
 */
internal fun computeInlineFocusCamera(
  layer: PageComposerLayer.TextBox,
  fittedRect: Rect,
  viewport: IntSize,
  cursorLocalCenterY: Float,
  currentZoom: Float,
  isCompactWidth: Boolean = true,
): InlineFocusCamera {
  if (viewport.width <= 0 || viewport.height <= 0 || fittedRect.width <= 1f || fittedRect.height <= 1f) {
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
