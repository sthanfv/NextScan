package com.nextscan.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Ubicación calculada y zona ocupada del sujetador táctil desplazado. */
internal data class OffsetHandlePlacement(
  val anchorX: Float,
  val anchorY: Float,
  val centerX: Float,
  val centerY: Float,
  val occupiedRect: Rect,
)

/** Posición calculada en píxeles para la cápsula flotante contextual. */
internal data class FloatingPillPlacement(val xPx: Float, val yPx: Float)

/**
 * Calcula la envolvente real del tirador de rotación (`48 dp`), su vástago y su insignia de grados
 * para impedir que la cápsula flotante o el sujetador de arrastre lo cubran.
 */
internal fun computeRotationHandleBounds(
  boxLeftPx: Float,
  boxTopPx: Float,
  boxWidthPx: Float,
  boxHeightPx: Float,
  containerWidthPx: Float,
  currentAngleDeg: Float,
  hitHalfPx: Float,
  stemGapPx: Float,
  badgeOffsetX: Float,
  badgeWidthPx: Float,
): Rect {
  val centerLocal = Offset(boxLeftPx + boxWidthPx * 0.5f, boxTopPx + boxHeightPx * 0.5f)
  val rad = currentAngleDeg.toDouble() * PI / 180.0
  val cosA = cos(rad).toFloat()
  val sinA = sin(rad).toFloat()
  val halfH = boxHeightPx * 0.5f
  val topMidX = centerLocal.x + halfH * sinA
  val topMidY = centerLocal.y - halfH * cosA
  val bottomMidX = centerLocal.x - halfH * sinA
  val bottomMidY = centerLocal.y + halfH * cosA
  val topTargetY = topMidY - stemGapPx * cosA
  val placeBelow = topTargetY < hitHalfPx
  val anchorX = if (placeBelow) bottomMidX else topMidX
  val anchorY = if (placeBelow) bottomMidY else topMidY
  val normalX = if (placeBelow) -sinA else sinA
  val normalY = if (placeBelow) cosA else -cosA
  val handleCenterX = (anchorX + normalX * stemGapPx).coerceIn(hitHalfPx, (containerWidthPx - hitHalfPx).coerceAtLeast(hitHalfPx))
  val handleCenterY = (anchorY + normalY * stemGapPx).coerceAtLeast(hitHalfPx)
  val showBadgeOnLeft = handleCenterX + badgeOffsetX + badgeWidthPx > containerWidthPx && handleCenterX - badgeOffsetX - badgeWidthPx > 0f
  val rawBadgeLeft = if (showBadgeOnLeft) handleCenterX - badgeOffsetX - badgeWidthPx else handleCenterX + badgeOffsetX
  val badgeLeft = rawBadgeLeft.coerceIn(0f, (containerWidthPx - badgeWidthPx).coerceAtLeast(0f))
  val badgeRight = badgeLeft + badgeWidthPx
  val left = min(handleCenterX - hitHalfPx, min(anchorX, badgeLeft))
  val right = max(handleCenterX + hitHalfPx, max(anchorX, badgeRight))
  val top = min(handleCenterY - hitHalfPx, anchorY)
  val bottom = max(handleCenterY + hitHalfPx, anchorY)
  return Rect(left = left, top = top, right = right, bottom = bottom)
}

/**
 * Calcula dónde situar el sujetador desplazado (`48 dp`) sin salirse de los bordes ni colisionar
 * con zonas prohibidas (como la manija de rotación). Evalúa primero abajo, luego arriba, derecha,
 * izquierda y finalmente desplazamientos laterales seguros en las mismas caras.
 */
internal fun computeOffsetHandlePlacement(
  targetLeftPx: Float,
  targetTopPx: Float,
  targetWidthPx: Float,
  targetHeightPx: Float,
  containerWidthPx: Float,
  containerHeightPx: Float,
  touchRadiusPx: Float,
  stemGapPx: Float,
  edgeMarginPx: Float,
  avoidRects: List<Rect> = emptyList(),
): OffsetHandlePlacement {
  val targetCenterX = targetLeftPx + targetWidthPx * 0.5f
  val targetCenterY = targetTopPx + targetHeightPx * 0.5f
  val targetBottom = targetTopPx + targetHeightPx
  val targetRight = targetLeftPx + targetWidthPx
  val maxW = if (containerWidthPx > 0f) containerWidthPx else targetRight + stemGapPx + touchRadiusPx * 2f
  val maxH = if (containerHeightPx > 0f) containerHeightPx else targetBottom + stemGapPx + touchRadiusPx * 2f
  val minX = edgeMarginPx + touchRadiusPx
  val maxX = (maxW - edgeMarginPx - touchRadiusPx).coerceAtLeast(minX)
  val minY = edgeMarginPx + touchRadiusPx
  val maxY = (maxH - edgeMarginPx - touchRadiusPx).coerceAtLeast(minY)
  val sideShift = touchRadiusPx * 2.2f

  data class Candidate(val ax: Float, val ay: Float, val rawX: Float, val rawY: Float, val fits: Boolean)

  val fitsBelow = (targetBottom + stemGapPx + touchRadiusPx) <= (maxH - edgeMarginPx)
  val fitsAbove = (targetTopPx - stemGapPx - touchRadiusPx) >= edgeMarginPx
  val fitsRight = (targetRight + stemGapPx + touchRadiusPx) <= (maxW - edgeMarginPx)
  val fitsLeft = (targetLeftPx - stemGapPx - touchRadiusPx) >= edgeMarginPx

  val candidates =
    listOf(
      Candidate(targetCenterX, targetBottom, targetCenterX, targetBottom + stemGapPx, fitsBelow),
      Candidate(targetCenterX, targetTopPx, targetCenterX, targetTopPx - stemGapPx, fitsAbove),
      Candidate(targetRight, targetCenterY, targetRight + stemGapPx, targetCenterY, fitsRight),
      Candidate(targetLeftPx, targetCenterY, targetLeftPx - stemGapPx, targetCenterY, fitsLeft),
      Candidate(targetCenterX, targetBottom, targetCenterX + sideShift, targetBottom + stemGapPx, fitsBelow),
      Candidate(targetCenterX, targetBottom, targetCenterX - sideShift, targetBottom + stemGapPx, fitsBelow),
      Candidate(targetCenterX, targetTopPx, targetCenterX + sideShift, targetTopPx - stemGapPx, fitsAbove),
      Candidate(targetCenterX, targetTopPx, targetCenterX - sideShift, targetTopPx - stemGapPx, fitsAbove),
    )

  fun build(c: Candidate): OffsetHandlePlacement {
    val cx = c.rawX.coerceIn(minX, maxX)
    val cy = c.rawY.coerceIn(minY, maxY)
    val rect = Rect(cx - touchRadiusPx, cy - touchRadiusPx, cx + touchRadiusPx, cy + touchRadiusPx)
    return OffsetHandlePlacement(c.ax, c.ay, cx, cy, rect)
  }

  val built = candidates.map { it to build(it) }
  val chosen =
    built.firstOrNull { (c, p) -> c.fits && avoidRects.none { it.overlaps(p.occupiedRect) } }?.second
      ?: built.firstOrNull { (_, p) -> avoidRects.none { it.overlaps(p.occupiedRect) } }?.second
      ?: built.firstOrNull { (c, _) -> c.fits }?.second
      ?: OffsetHandlePlacement(
        anchorX = targetCenterX,
        anchorY = targetTopPx,
        centerX = targetCenterX.coerceIn(minX, maxX),
        centerY = minY,
        occupiedRect = Rect(
          targetCenterX.coerceIn(minX, maxX) - touchRadiusPx, minY - touchRadiusPx,
          targetCenterX.coerceIn(minX, maxX) + touchRadiusPx, minY + touchRadiusPx,
        ),
      )
  return chosen
}

/**
 * Posicionador inteligente libre de colisiones para la cápsula flotante contextual:
 * - Evita tapar el recuadro activo, el sujetador desplazado, la manija de rotación y las orillas.
 * - Si el espacio preferido está bloqueado por una manija, salta al lado libre, sobre/bajo el
 *   obstáculo o a la orilla opuesta de la hoja garantizando acceso total a todos los controles.
 */
internal fun computeSmartFloatingPillPlacement(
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
): FloatingPillPlacement {
  val safePillW = pillWidthPx.coerceAtLeast(1f)
  val safePillH = pillHeightPx.coerceAtLeast(1f)
  val maxX = (containerWidthPx - safePillW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
  val maxY = (containerHeightPx - safePillH - edgeMarginPx).coerceAtLeast(edgeMarginPx)
  val targetRect = Rect(targetLeftPx, targetTopPx, targetLeftPx + targetWidthPx, targetTopPx + targetHeightPx)
  val centerX = targetLeftPx + targetWidthPx * 0.5f
  val centeredX = (centerX - safePillW * 0.5f).coerceIn(edgeMarginPx, maxX)
  val leftAlignX = targetLeftPx.coerceIn(edgeMarginPx, maxX)
  val rightAlignX = (targetRect.right - safePillW).coerceIn(edgeMarginPx, maxX)

  val aboveY = targetRect.top - safePillH - gapPx
  val belowY = targetRect.bottom + gapPx
  val candidates = ArrayList<Offset>(20)

  fun addRowCandidates(y: Float) {
    if (y in edgeMarginPx..maxY) {
      candidates += Offset(centeredX, y)
      candidates += Offset(leftAlignX, y)
      candidates += Offset(rightAlignX, y)
    }
  }

  val primaryOrder = if (preferBelow) listOf(belowY, aboveY) else listOf(aboveY, belowY)
  primaryOrder.forEach { addRowCandidates(it) }

  // Si un obstáculo (rotación/sujetador) ocupa el lado deseado, probar justo fuera de ese obstáculo
  forbiddenRects.forEach { obs ->
    addRowCandidates(obs.top - safePillH - gapPx)
    addRowCandidates(obs.bottom + gapPx)
    val midY = (targetRect.center.y - safePillH * 0.5f).coerceIn(edgeMarginPx, maxY)
    val obsRightX = obs.right + gapPx
    val obsLeftX = obs.left - safePillW - gapPx
    if (obsRightX in edgeMarginPx..maxX) candidates += Offset(obsRightX, midY)
    if (obsLeftX in edgeMarginPx..maxX) candidates += Offset(obsLeftX, midY)
  }

  // Laterales libres del recuadro y orillas seguras superior/inferior como último recurso
  val sideMidY = (targetRect.center.y - safePillH * 0.5f).coerceIn(edgeMarginPx, maxY)
  val rightSideX = targetRect.right + gapPx
  val leftSideX = targetRect.left - safePillW - gapPx
  if (rightSideX in edgeMarginPx..maxX) candidates += Offset(rightSideX, sideMidY)
  if (leftSideX in edgeMarginPx..maxX) candidates += Offset(leftSideX, sideMidY)
  addRowCandidates(maxY)
  addRowCandidates(edgeMarginPx)

  fun toRect(pt: Offset): Rect = Rect(pt.x, pt.y, pt.x + safePillW, pt.y + safePillH)

  val clearAll = candidates.firstOrNull { pt ->
    val r = toRect(pt)
    !r.overlaps(targetRect) && forbiddenRects.none { it.overlaps(r) }
  }
  if (clearAll != null) return FloatingPillPlacement(clearAll.x, clearAll.y)

  val clearObstacles = candidates.firstOrNull { pt ->
    val r = toRect(pt)
    forbiddenRects.none { it.overlaps(r) }
  }
  if (clearObstacles != null) return FloatingPillPlacement(clearObstacles.x, clearObstacles.y)

  return FloatingPillPlacement(centeredX, maxY)
}
