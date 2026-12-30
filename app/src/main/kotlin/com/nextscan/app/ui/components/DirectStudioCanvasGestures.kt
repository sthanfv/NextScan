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
  onTransformSelected: () -> ((Float, Float) -> Unit)?,
  onUpdateTransform: (zoom: Float, panX: Float, panY: Float) -> Unit,
  onClearSelection: () -> Unit,
): Modifier =
  this
    .pointerInput(pageNumber) {
      detectTapGestures(
        onTap = { onClearSelection() },
        onDoubleTap = {
          if (canvasZoom() > 1.05f) {
            onUpdateTransform(1f, 0f, 0f)
          } else {
            onUpdateTransform(2.0f, panX(), panY())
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
            if (active != null && supportsTwoFingerTransform(active) && !isLayerLocked() && transformCb != null) {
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
