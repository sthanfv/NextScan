package com.nextscan.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs

/** Constantes de margen seguro de impresión estilo editorial y zona magnética suave sin bloqueo. */
internal object ComposerMagneticDefaults {
  /** Margen lateral sugerido para impresión limpia (`~13.6 mm` en hoja A4). */
  const val MARGIN_X_NORM = 0.065f

  /** Margen vertical sugerido para impresión limpia (`~16.3 mm` en hoja A4). */
  const val MARGIN_Y_NORM = 0.055f

  /** Banda de atracción magnética suave (`1.4 %` del ancho/alto); al superarla se libera al instante. */
  const val SNAP_THRESHOLD_NORM = 0.014f

  const val MIN_POS_NORM = 0.003f
  const val MAX_RIGHT_NORM = 0.995f
  const val MAX_BOTTOM_NORM = 0.995f
  const val MIN_WIDTH_NORM = 0.03f
  const val MIN_HEIGHT_NORM = 0.012f
}

/** Resultado del cálculo magnético de posición/tamaño y bordes activos para el lienzo del Compositor. */
internal data class MagneticSnapResult(
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val alignedCenterX: Boolean = false,
  val alignedCenterY: Boolean = false,
  val snappedLeftMargin: Boolean = false,
  val snappedRightMargin: Boolean = false,
  val snappedTopMargin: Boolean = false,
  val snappedBottomMargin: Boolean = false,
) {
  val crossesSafeMargin: Boolean
    get() {
      val leftLimit = ComposerMagneticDefaults.MARGIN_X_NORM - 0.002f
      val rightLimit = 1f - ComposerMagneticDefaults.MARGIN_X_NORM + 0.002f
      val topLimit = ComposerMagneticDefaults.MARGIN_Y_NORM - 0.002f
      val bottomLimit = 1f - ComposerMagneticDefaults.MARGIN_Y_NORM + 0.002f
      return xNorm < leftLimit ||
        (xNorm + widthNorm) > rightLimit ||
        yNorm < topLimit ||
        (yNorm + heightNorm) > bottomLimit
    }
}

/**
 * Aplica atracción magnética suave al mover una capa hacia el centro de la hoja o hacia cualquiera
 * de los cuatro bordes del margen seguro de impresión, preservando libertad total fuera de la banda.
 */
internal fun snapMoveToMagneticGuides(
  rawX: Float,
  rawY: Float,
  widthNorm: Float,
  heightNorm: Float,
  marginX: Float = ComposerMagneticDefaults.MARGIN_X_NORM,
  marginY: Float = ComposerMagneticDefaults.MARGIN_Y_NORM,
  threshold: Float = ComposerMagneticDefaults.SNAP_THRESHOLD_NORM,
): MagneticSnapResult {
  val maxX = (ComposerMagneticDefaults.MAX_RIGHT_NORM - widthNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_POS_NORM)
  val maxY = (ComposerMagneticDefaults.MAX_BOTTOM_NORM - heightNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_POS_NORM)
  var x = rawX.coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxX)
  var y = rawY.coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxY)

  val centerTargetX = (0.5f - widthNorm * 0.5f).coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxX)
  val rightMarginTargetX = (1f - marginX - widthNorm).coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxX)
  val centerTargetY = (0.5f - heightNorm * 0.5f).coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxY)
  val bottomMarginTargetY = (1f - marginY - heightNorm).coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxY)

  var alignedCenterX = false
  var snappedLeft = false
  var snappedRight = false
  when {
    abs(x - centerTargetX) <= threshold -> {
      x = centerTargetX
      alignedCenterX = true
    }
    abs(x - marginX) <= threshold -> {
      x = marginX
      snappedLeft = true
    }
    abs(x - rightMarginTargetX) <= threshold -> {
      x = rightMarginTargetX
      snappedRight = true
    }
  }

  var alignedCenterY = false
  var snappedTop = false
  var snappedBottom = false
  when {
    abs(y - centerTargetY) <= threshold -> {
      y = centerTargetY
      alignedCenterY = true
    }
    abs(y - marginY) <= threshold -> {
      y = marginY
      snappedTop = true
    }
    abs(y - bottomMarginTargetY) <= threshold -> {
      y = bottomMarginTargetY
      snappedBottom = true
    }
  }

  return MagneticSnapResult(
    xNorm = x,
    yNorm = y,
    widthNorm = widthNorm,
    heightNorm = heightNorm,
    alignedCenterX = alignedCenterX || abs((x + widthNorm * 0.5f) - 0.5f) <= 0.004f,
    alignedCenterY = alignedCenterY || abs((y + heightNorm * 0.5f) - 0.5f) <= 0.004f,
    snappedLeftMargin = snappedLeft || abs(x - marginX) <= 0.003f,
    snappedRightMargin = snappedRight || abs((x + widthNorm) - (1f - marginX)) <= 0.003f,
    snappedTopMargin = snappedTop || abs(y - marginY) <= 0.003f,
    snappedBottomMargin = snappedBottom || abs((y + heightNorm) - (1f - marginY)) <= 0.003f,
  )
}

/**
 * Aplica atracción magnética suave al estirar el ancho/alto de una capa hacia los márgenes derecho
 * e inferior de impresión (estilo Canva), sin impedir que el usuario extienda más allá si lo desea.
 */
internal fun snapResizeToMagneticGuides(
  xNorm: Float,
  yNorm: Float,
  rawWidth: Float,
  rawHeight: Float,
  marginX: Float = ComposerMagneticDefaults.MARGIN_X_NORM,
  marginY: Float = ComposerMagneticDefaults.MARGIN_Y_NORM,
  threshold: Float = ComposerMagneticDefaults.SNAP_THRESHOLD_NORM,
): MagneticSnapResult {
  val maxW = (ComposerMagneticDefaults.MAX_RIGHT_NORM - xNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_WIDTH_NORM)
  val maxH = (0.94f - yNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_HEIGHT_NORM)
  var w = rawWidth.coerceIn(ComposerMagneticDefaults.MIN_WIDTH_NORM, maxW)
  var h = rawHeight.coerceIn(ComposerMagneticDefaults.MIN_HEIGHT_NORM, maxH)

  val rightEdge = xNorm + w
  val bottomEdge = yNorm + h
  val rightMargin = 1f - marginX
  val bottomMargin = 1f - marginY

  var snappedRight = false
  if (abs(rightEdge - rightMargin) <= threshold) {
    w = (rightMargin - xNorm).coerceIn(ComposerMagneticDefaults.MIN_WIDTH_NORM, maxW)
    snappedRight = true
  }

  var snappedBottom = false
  if (abs(bottomEdge - bottomMargin) <= threshold) {
    h = (bottomMargin - yNorm).coerceIn(ComposerMagneticDefaults.MIN_HEIGHT_NORM, maxH)
    snappedBottom = true
  }

  return MagneticSnapResult(
    xNorm = xNorm,
    yNorm = yNorm,
    widthNorm = w,
    heightNorm = h,
    alignedCenterX = abs((xNorm + w * 0.5f) - 0.5f) <= 0.005f,
    alignedCenterY = abs((yNorm + h * 0.5f) - 0.5f) <= 0.005f,
    snappedLeftMargin = abs(xNorm - marginX) <= 0.003f,
    snappedRightMargin = snappedRight || abs((xNorm + w) - rightMargin) <= 0.003f,
    snappedTopMargin = abs(yNorm - marginY) <= 0.003f,
    snappedBottomMargin = snappedBottom || abs((yNorm + h) - bottomMargin) <= 0.003f,
  )
}

/**
 * Superposición vectorial del marco azul de márgenes seguros de impresión y las guías centrales
 * horizontales/verticales durante el arrastre o redimensión de una capa sobre la hoja.
 */
@Composable
internal fun ComposerMagneticGuidesOverlay(
  fittedRect: Rect,
  guideState: MagneticSnapResult,
  guideBlueColor: Color,
  centerGuideColor: Color,
) {
  Canvas(modifier = Modifier.fillMaxSize()) {
    val dashMargin = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
    val dashCenter = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

    val mLeft = fittedRect.left + fittedRect.width * ComposerMagneticDefaults.MARGIN_X_NORM
    val mRight = fittedRect.left + fittedRect.width * (1f - ComposerMagneticDefaults.MARGIN_X_NORM)
    val mTop = fittedRect.top + fittedRect.height * ComposerMagneticDefaults.MARGIN_Y_NORM
    val mBottom = fittedRect.top + fittedRect.height * (1f - ComposerMagneticDefaults.MARGIN_Y_NORM)

    // Marco azul suave de margen seguro de impresión (sugiere límites editoriales sin bloquear)
    val baseAlpha = if (guideState.crossesSafeMargin) 0.58f else 0.42f
    drawRect(
      color = guideBlueColor.copy(alpha = baseAlpha),
      topLeft = Offset(mLeft, mTop),
      size = Size((mRight - mLeft).coerceAtLeast(1f), (mBottom - mTop).coerceAtLeast(1f)),
      style = Stroke(width = 1.6f, pathEffect = dashMargin),
    )

    // Resaltado nítido del lado del margen al que se acaba de imantar el elemento
    val activeColor = guideBlueColor.copy(alpha = 0.95f)
    if (guideState.snappedLeftMargin) {
      drawLine(activeColor, Offset(mLeft, fittedRect.top), Offset(mLeft, fittedRect.bottom), strokeWidth = 2.4f)
    }
    if (guideState.snappedRightMargin) {
      drawLine(activeColor, Offset(mRight, fittedRect.top), Offset(mRight, fittedRect.bottom), strokeWidth = 2.4f)
    }
    if (guideState.snappedTopMargin) {
      drawLine(activeColor, Offset(fittedRect.left, mTop), Offset(fittedRect.right, mTop), strokeWidth = 2.4f)
    }
    if (guideState.snappedBottomMargin) {
      drawLine(activeColor, Offset(fittedRect.left, mBottom), Offset(fittedRect.right, mBottom), strokeWidth = 2.4f)
    }

    // Guías magnéticas centrales horizontal y vertical
    if (guideState.alignedCenterX) {
      val midX = fittedRect.left + fittedRect.width * 0.5f
      drawLine(centerGuideColor, Offset(midX, fittedRect.top), Offset(midX, fittedRect.bottom), strokeWidth = 2.2f, pathEffect = dashCenter)
    }
    if (guideState.alignedCenterY) {
      val midY = fittedRect.top + fittedRect.height * 0.5f
      drawLine(centerGuideColor, Offset(fittedRect.left, midY), Offset(fittedRect.right, midY), strokeWidth = 2.2f, pathEffect = dashCenter)
    }
  }
}
