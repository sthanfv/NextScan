package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex

/** Constantes de configuración del motor de auto-desplazamiento por cercanía a los bordes. */
internal object ComposerRangeAutoScroll {
  const val MIN_FRAME_DT_SECONDS = 0.001f
  const val MAX_FRAME_DT_SECONDS = 0.05f
}

/** Resultado de un paso de auto-desplazamiento por cercanía del tirador a los bordes del lienzo. */
@Immutable
internal data class RangeAutoScrollStep(
  val panDeltaX: Float,
  val panDeltaY: Float,
  val topGlow: Float,
  val bottomGlow: Float,
  val leftGlow: Float,
  val rightGlow: Float,
) {
  val hasMovement: Boolean
    get() = panDeltaX != 0f || panDeltaY != 0f

  companion object {
    val Idle = RangeAutoScrollStep(0f, 0f, 0f, 0f, 0f, 0f)
  }
}

/**
 * Calcula el desplazamiento de cámara `(panDeltaX, panDeltaY)` independiente de FPS para un paso
 * `dtSeconds` cuando la gota del selector OCR se acerca a cualquiera de los bordes del viewport.
 *
 * - Al acercarse al borde inferior, `panDeltaY` es negativo (la hoja sube para revelar líneas más abajo).
 * - Al acercarse al borde superior, `panDeltaY` es positivo (la hoja baja para revelar líneas más arriba).
 * - Aplica una curva cuadrática progresiva (`0.35 + 0.65 * ratio²`) para control fino cerca del
 *   umbral y avance rápido al pegar el dedo contra el extremo de la pantalla.
 */
internal fun computeRangeAutoScrollStep(
  fingerScreen: Offset,
  viewport: IntSize,
  dtSeconds: Float,
  edgeZoneYPx: Float,
  edgeZoneXPx: Float,
  maxSpeedYPxPerSec: Float,
  maxSpeedXPxPerSec: Float,
  allowHorizontal: Boolean,
): RangeAutoScrollStep {
  val inputsFinite =
    fingerScreen.x.isFinite() && fingerScreen.y.isFinite() && dtSeconds.isFinite() &&
      edgeZoneYPx.isFinite() && edgeZoneXPx.isFinite() &&
      maxSpeedYPxPerSec.isFinite() && maxSpeedXPxPerSec.isFinite()
  if (!inputsFinite || viewport.width <= 0 || viewport.height <= 0 || dtSeconds <= 0f) {
    return RangeAutoScrollStep.Idle
  }
  val clampedDt = dtSeconds.coerceIn(0.001f, 0.05f)
  val maxZoneY = (viewport.height * 0.28f).coerceAtLeast(1f)
  val maxZoneX = (viewport.width * 0.22f).coerceAtLeast(1f)
  val zoneY = edgeZoneYPx.coerceIn(minOf(24f, maxZoneY), maxZoneY)
  val zoneX = edgeZoneXPx.coerceIn(minOf(20f, maxZoneX), maxZoneX)

  val distTop = fingerScreen.y
  val distBottom = viewport.height - fingerScreen.y
  var topGlow = 0f
  var bottomGlow = 0f
  val dy =
    when {
      distTop < zoneY -> {
        val ratio = ((zoneY - distTop) / zoneY).coerceIn(0f, 1.25f)
        topGlow = ratio.coerceIn(0f, 1f)
        val factor = 0.35f + 0.65f * ratio * ratio
        maxSpeedYPxPerSec * factor * clampedDt
      }
      distBottom < zoneY -> {
        val ratio = ((zoneY - distBottom) / zoneY).coerceIn(0f, 1.25f)
        bottomGlow = ratio.coerceIn(0f, 1f)
        val factor = 0.35f + 0.65f * ratio * ratio
        -maxSpeedYPxPerSec * factor * clampedDt
      }
      else -> 0f
    }

  var leftGlow = 0f
  var rightGlow = 0f
  val dx =
    if (!allowHorizontal) {
      0f
    } else {
      val distLeft = fingerScreen.x
      val distRight = viewport.width - fingerScreen.x
      when {
        distLeft < zoneX -> {
          val ratio = ((zoneX - distLeft) / zoneX).coerceIn(0f, 1.25f)
          leftGlow = ratio.coerceIn(0f, 1f)
          val factor = 0.35f + 0.65f * ratio * ratio
          maxSpeedXPxPerSec * factor * clampedDt
        }
        distRight < zoneX -> {
          val ratio = ((zoneX - distRight) / zoneX).coerceIn(0f, 1.25f)
          rightGlow = ratio.coerceIn(0f, 1f)
          val factor = 0.35f + 0.65f * ratio * ratio
          -maxSpeedXPxPerSec * factor * clampedDt
        }
        else -> 0f
      }
    }

  return RangeAutoScrollStep(
    panDeltaX = dx,
    panDeltaY = dy,
    topGlow = topGlow,
    bottomGlow = bottomGlow,
    leftGlow = leftGlow,
    rightGlow = rightGlow,
  )
}

/**
 * Proyecta cualquier coordenada de pantalla del viewport al espacio normalizado `[0f..1f]` de la
 * hoja PDF (considerando `zoom`, `panX` y `panY`), acotando siempre al rectángulo de página para
 * que el arrastre de tiradores y el auto-scroll jamás pierdan seguimiento en los bordes.
 */
internal fun screenPointToClampedPageNorm(
  screenPoint: Offset,
  fittedRect: Rect,
  viewport: IntSize,
  zoom: Float,
  panX: Float,
  panY: Float,
): Offset {
  val validInputs =
    screenPoint.x.isFinite() && screenPoint.y.isFinite() &&
      zoom.isFinite() && panX.isFinite() && panY.isFinite() &&
      fittedRect.left.isFinite() && fittedRect.top.isFinite() &&
      fittedRect.width.isFinite() && fittedRect.height.isFinite()
  val hasCanvas = viewport.width > 0 && viewport.height > 0 && fittedRect.width > 1f && fittedRect.height > 1f
  if (!validInputs || !hasCanvas) {
    return Offset(0.5f, 0.5f)
  }
  val safeZoom = zoom.coerceAtLeast(0.5f)
  val cx = viewport.width * 0.5f
  val cy = viewport.height * 0.5f
  val canvasX = cx + (screenPoint.x - cx - panX) / safeZoom
  val canvasY = cy + (screenPoint.y - cy - panY) / safeZoom
  return Offset(
    x = ((canvasX - fittedRect.left) / fittedRect.width).coerceIn(0f, 1f),
    y = ((canvasY - fittedRect.top) / fittedRect.height).coerceIn(0f, 1f),
  )
}

/**
 * Resplandor direccional discreto (solo `drawBehind`, cero interceptación táctil) que confirma al
 * usuario que la página se está desplazando automáticamente mientras arrastra la gota en un borde.
 */
@Composable
internal fun RangeAutoScrollEdgeGlow(
  topGlow: Float,
  bottomGlow: Float,
  leftGlow: Float,
  rightGlow: Float,
  primary: Color,
) {
  if (topGlow <= 0.01f && bottomGlow <= 0.01f && leftGlow <= 0.01f && rightGlow <= 0.01f) return
  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .zIndex(1150f)
        .testTag("resplandor_autoscroll_rango")
        .drawBehind {
          val bandV = (size.height * 0.08f).coerceIn(18f, 54f)
          val bandH = (size.width * 0.07f).coerceIn(16f, 44f)
          if (topGlow > 0.01f) {
            drawRect(
              brush = Brush.verticalGradient(
                colors = listOf(primary.copy(alpha = 0.28f * topGlow), Color.Transparent),
                startY = 0f,
                endY = bandV,
              ),
              topLeft = Offset.Zero,
              size = Size(size.width, bandV),
            )
          }
          if (bottomGlow > 0.01f) {
            val startY = size.height - bandV
            drawRect(
              brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, primary.copy(alpha = 0.28f * bottomGlow)),
                startY = startY,
                endY = size.height,
              ),
              topLeft = Offset(0f, startY),
              size = Size(size.width, bandV),
            )
          }
          if (leftGlow > 0.01f) {
            drawRect(
              brush = Brush.horizontalGradient(
                colors = listOf(primary.copy(alpha = 0.24f * leftGlow), Color.Transparent),
                startX = 0f,
                endX = bandH,
              ),
              topLeft = Offset.Zero,
              size = Size(bandH, size.height),
            )
          }
          if (rightGlow > 0.01f) {
            val startX = size.width - bandH
            drawRect(
              brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, primary.copy(alpha = 0.24f * rightGlow)),
                startX = startX,
                endX = size.width,
              ),
              topLeft = Offset(startX, 0f),
              size = Size(bandH, size.height),
            )
          }
        },
  )
}
