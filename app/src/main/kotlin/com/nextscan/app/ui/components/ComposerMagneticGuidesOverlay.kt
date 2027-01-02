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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Superposición vectorial de guías inteligentes de alineación:
 * - Marco editorial discreto con marcas de esquina tipo registro en los márgenes seguros.
 * - Líneas magnéticas vivas con anclajes en los extremos al alinear contra el centro, márgenes
 *   u otros bloques de texto/objetos de la hoja.
 */
@Composable
internal fun ComposerMagneticGuidesOverlay(
  fittedRect: Rect,
  guideState: MagneticSnapResult,
  guideBlueColor: Color,
  centerGuideColor: Color,
) {
  Canvas(modifier = Modifier.fillMaxSize()) {
    val dashMargin = PathEffect.dashPathEffect(floatArrayOf(10f, 9f), 0f)
    val dashCenter = PathEffect.dashPathEffect(floatArrayOf(12f, 7f), 0f)

    val mLeft = fittedRect.left + fittedRect.width * ComposerMagneticDefaults.MARGIN_X_NORM
    val mRight = fittedRect.left + fittedRect.width * (1f - ComposerMagneticDefaults.MARGIN_X_NORM)
    val mTop = fittedRect.top + fittedRect.height * ComposerMagneticDefaults.MARGIN_Y_NORM
    val mBottom = fittedRect.top + fittedRect.height * (1f - ComposerMagneticDefaults.MARGIN_Y_NORM)

    val baseAlpha = if (guideState.crossesSafeMargin) 0.46f else 0.24f
    drawRect(
      color = guideBlueColor.copy(alpha = baseAlpha),
      topLeft = Offset(mLeft, mTop),
      size = Size((mRight - mLeft).coerceAtLeast(1f), (mBottom - mTop).coerceAtLeast(1f)),
      style = Stroke(width = 1.2f, pathEffect = dashMargin),
    )
    val cornerColor = guideBlueColor.copy(alpha = (baseAlpha + 0.26f).coerceAtMost(0.85f))
    drawMarginCornerTicks(mLeft, mTop, mRight, mBottom, cornerColor)

    val activeMargin = guideBlueColor.copy(alpha = 0.94f)
    if (guideState.snappedLeftMargin) {
      drawLine(activeMargin, Offset(mLeft, fittedRect.top), Offset(mLeft, fittedRect.bottom), strokeWidth = 2.2f)
    }
    if (guideState.snappedRightMargin) {
      drawLine(activeMargin, Offset(mRight, fittedRect.top), Offset(mRight, fittedRect.bottom), strokeWidth = 2.2f)
    }
    if (guideState.snappedTopMargin) {
      drawLine(activeMargin, Offset(fittedRect.left, mTop), Offset(fittedRect.right, mTop), strokeWidth = 2.2f)
    }
    if (guideState.snappedBottomMargin) {
      drawLine(activeMargin, Offset(fittedRect.left, mBottom), Offset(fittedRect.right, mBottom), strokeWidth = 2.2f)
    }

    guideState.verticalGuides.forEach { g ->
      if (g.kind == SmartGuideKind.PAGE_MARGIN) return@forEach
      val xPx = fittedRect.left + fittedRect.width * g.coordNorm
      val y1 = fittedRect.top + fittedRect.height * g.spanStartNorm.coerceIn(0f, 1f)
      val y2 = fittedRect.top + fittedRect.height * g.spanEndNorm.coerceIn(0f, 1f)
      val isCenter = g.kind == SmartGuideKind.PAGE_CENTER
      val color = if (isCenter) centerGuideColor else centerGuideColor.copy(alpha = 0.95f)
      drawLine(color, Offset(xPx, y1), Offset(xPx, y2), strokeWidth = 2.2f, pathEffect = if (isCenter) dashCenter else null)
      if (!isCenter) drawGuideAnchorCaps(Offset(xPx, y1), Offset(xPx, y2), vertical = true, color = color)
    }

    guideState.horizontalGuides.forEach { g ->
      if (g.kind == SmartGuideKind.PAGE_MARGIN) return@forEach
      val yPx = fittedRect.top + fittedRect.height * g.coordNorm
      val x1 = fittedRect.left + fittedRect.width * g.spanStartNorm.coerceIn(0f, 1f)
      val x2 = fittedRect.left + fittedRect.width * g.spanEndNorm.coerceIn(0f, 1f)
      val isCenter = g.kind == SmartGuideKind.PAGE_CENTER
      val color = if (isCenter) centerGuideColor else centerGuideColor.copy(alpha = 0.95f)
      drawLine(color, Offset(x1, yPx), Offset(x2, yPx), strokeWidth = 2.2f, pathEffect = if (isCenter) dashCenter else null)
      if (!isCenter) drawGuideAnchorCaps(Offset(x1, yPx), Offset(x2, yPx), vertical = false, color = color)
    }
  }
}

private fun DrawScope.drawMarginCornerTicks(left: Float, top: Float, right: Float, bottom: Float, color: Color) {
  val tick = 9f
  val sw = 2.0f
  drawLine(color, Offset(left, top), Offset(left + tick, top), sw)
  drawLine(color, Offset(left, top), Offset(left, top + tick), sw)
  drawLine(color, Offset(right, top), Offset(right - tick, top), sw)
  drawLine(color, Offset(right, top), Offset(right, top + tick), sw)
  drawLine(color, Offset(left, bottom), Offset(left + tick, bottom), sw)
  drawLine(color, Offset(left, bottom), Offset(left, bottom - tick), sw)
  drawLine(color, Offset(right, bottom), Offset(right - tick, bottom), sw)
  drawLine(color, Offset(right, bottom), Offset(right, bottom - tick), sw)
}

private fun DrawScope.drawGuideAnchorCaps(start: Offset, end: Offset, vertical: Boolean, color: Color) {
  val cap = 5.5f
  if (vertical) {
    drawLine(color, Offset(start.x - cap, start.y), Offset(start.x + cap, start.y), strokeWidth = 2.0f)
    drawLine(color, Offset(end.x - cap, end.y), Offset(end.x + cap, end.y), strokeWidth = 2.0f)
  } else {
    drawLine(color, Offset(start.x, start.y - cap), Offset(start.x, start.y + cap), strokeWidth = 2.0f)
    drawLine(color, Offset(end.x, end.y - cap), Offset(end.x, end.y + cap), strokeWidth = 2.0f)
  }
  drawCircle(color = color, radius = 3.2f, center = start)
  drawCircle(color = color, radius = 3.2f, center = end)
}
