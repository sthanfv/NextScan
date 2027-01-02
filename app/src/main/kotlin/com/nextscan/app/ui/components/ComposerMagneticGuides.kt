package com.nextscan.app.ui.components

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

/** Tipo semántico de guía inteligente activa sobre el lienzo. */
internal enum class SmartGuideKind {
  PAGE_CENTER,
  PAGE_MARGIN,
  PEER_EDGE,
  PEER_CENTER,
}

/** Segmento de guía inteligente en coordenadas normalizadas de la hoja (`0..1`). */
internal data class SmartAlignmentGuide(
  val coordNorm: Float,
  val spanStartNorm: Float,
  val spanEndNorm: Float,
  val kind: SmartGuideKind,
)

/** Resultado del cálculo magnético de posición/tamaño, guías activas y etiqueta de alineación. */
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
  val snappedPeerX: Boolean = false,
  val snappedPeerY: Boolean = false,
  val verticalGuides: List<SmartAlignmentGuide> = emptyList(),
  val horizontalGuides: List<SmartAlignmentGuide> = emptyList(),
  val snapLabelEs: String? = null,
  val snapLabelEn: String? = null,
) {
  val hasAnySnap: Boolean
    get() =
      alignedCenterX || alignedCenterY || snappedLeftMargin || snappedRightMargin ||
        snappedTopMargin || snappedBottomMargin || snappedPeerX || snappedPeerY

  /** Clave compacta de los ejes actualmente imantados para disparar háptica solo al cambiar de anclaje. */
  val snapLockKey: String
    get() =
      buildString {
        if (alignedCenterX) append("CX")
        if (snappedLeftMargin) append("ML")
        if (snappedRightMargin) append("MR")
        if (snappedPeerX) append("PX")
        append('|')
        if (alignedCenterY) append("CY")
        if (snappedTopMargin) append("MT")
        if (snappedBottomMargin) append("MB")
        if (snappedPeerY) append("PY")
      }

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

private data class AxisSnapCandidate(
  val targetPos: Float,
  val delta: Float,
  val guide: SmartAlignmentGuide,
  val isCenter: Boolean = false,
  val isStartMargin: Boolean = false,
  val isEndMargin: Boolean = false,
  val isPeer: Boolean = false,
)

/**
 * Aplica atracción magnética inteligente estilo Canva al mover una capa:
 * - Imanta contra el centro horizontal/vertical de la hoja, los 4 márgenes seguros de impresión
 *   y los bordes/centros de otros bloques visibles o párrafos detectados ([referenceBounds]).
 * - Fuera de [threshold], preserva libertad total de ubicación.
 */
internal fun snapMoveToMagneticGuides(
  rawX: Float,
  rawY: Float,
  widthNorm: Float,
  heightNorm: Float,
  marginX: Float = ComposerMagneticDefaults.MARGIN_X_NORM,
  marginY: Float = ComposerMagneticDefaults.MARGIN_Y_NORM,
  threshold: Float = ComposerMagneticDefaults.SNAP_THRESHOLD_NORM,
  referenceBounds: List<NormalizedBounds> = emptyList(),
): MagneticSnapResult {
  val maxX = (ComposerMagneticDefaults.MAX_RIGHT_NORM - widthNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_POS_NORM)
  val maxY = (ComposerMagneticDefaults.MAX_BOTTOM_NORM - heightNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_POS_NORM)
  val clampedX = rawX.coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxX)
  val clampedY = rawY.coerceIn(ComposerMagneticDefaults.MIN_POS_NORM, maxY)

  val bestX = findBestHorizontalMoveSnap(clampedX, clampedY, widthNorm, heightNorm, maxX, marginX, threshold, referenceBounds)
  val x = bestX?.targetPos ?: clampedX

  val bestY = findBestVerticalMoveSnap(x, clampedY, widthNorm, heightNorm, maxY, marginY, threshold, referenceBounds)
  val y = bestY?.targetPos ?: clampedY

  val alignedCenterX = (bestX?.isCenter == true) || abs((x + widthNorm * 0.5f) - 0.5f) <= 0.004f
  val alignedCenterY = (bestY?.isCenter == true) || abs((y + heightNorm * 0.5f) - 0.5f) <= 0.004f
  val snappedLeft = (bestX?.isStartMargin == true) || abs(x - marginX) <= 0.003f
  val snappedRight = (bestX?.isEndMargin == true) || abs((x + widthNorm) - (1f - marginX)) <= 0.003f
  val snappedTop = (bestY?.isStartMargin == true) || abs(y - marginY) <= 0.003f
  val snappedBottom = (bestY?.isEndMargin == true) || abs((y + heightNorm) - (1f - marginY)) <= 0.003f
  val snappedPeerX = bestX?.isPeer == true
  val snappedPeerY = bestY?.isPeer == true

  val vGuides = buildList {
    bestX?.let { add(it.guide) }
    if (alignedCenterX && none { it.kind == SmartGuideKind.PAGE_CENTER }) {
      add(SmartAlignmentGuide(0.5f, 0f, 1f, SmartGuideKind.PAGE_CENTER))
    }
  }
  val hGuides = buildList {
    bestY?.let { add(it.guide) }
    if (alignedCenterY && none { it.kind == SmartGuideKind.PAGE_CENTER }) {
      add(SmartAlignmentGuide(0.5f, 0f, 1f, SmartGuideKind.PAGE_CENTER))
    }
  }
  val (labelEs, labelEn) =
    resolveSnapLabels(alignedCenterX, alignedCenterY, snappedLeft, snappedRight, snappedTop, snappedBottom, snappedPeerX, snappedPeerY)

  return MagneticSnapResult(
    xNorm = x, yNorm = y, widthNorm = widthNorm, heightNorm = heightNorm,
    alignedCenterX = alignedCenterX, alignedCenterY = alignedCenterY,
    snappedLeftMargin = snappedLeft, snappedRightMargin = snappedRight,
    snappedTopMargin = snappedTop, snappedBottomMargin = snappedBottom,
    snappedPeerX = snappedPeerX, snappedPeerY = snappedPeerY,
    verticalGuides = vGuides, horizontalGuides = hGuides,
    snapLabelEs = labelEs, snapLabelEn = labelEn,
  )
}

/**
 * Aplica atracción magnética suave al estirar el ancho/alto de una capa hacia los márgenes derecho
 * e inferior de impresión o hacia los bordes de otros bloques ([referenceBounds]), sin bloquear.
 */
internal fun snapResizeToMagneticGuides(
  xNorm: Float,
  yNorm: Float,
  rawWidth: Float,
  rawHeight: Float,
  marginX: Float = ComposerMagneticDefaults.MARGIN_X_NORM,
  marginY: Float = ComposerMagneticDefaults.MARGIN_Y_NORM,
  threshold: Float = ComposerMagneticDefaults.SNAP_THRESHOLD_NORM,
  referenceBounds: List<NormalizedBounds> = emptyList(),
): MagneticSnapResult {
  val maxW = (ComposerMagneticDefaults.MAX_RIGHT_NORM - xNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_WIDTH_NORM)
  val maxH = (0.94f - yNorm).coerceAtLeast(ComposerMagneticDefaults.MIN_HEIGHT_NORM)
  var w = rawWidth.coerceIn(ComposerMagneticDefaults.MIN_WIDTH_NORM, maxW)
  var h = rawHeight.coerceIn(ComposerMagneticDefaults.MIN_HEIGHT_NORM, maxH)

  val rightMargin = 1f - marginX
  val bottomMargin = 1f - marginY
  val vGuides = mutableListOf<SmartAlignmentGuide>()
  val hGuides = mutableListOf<SmartAlignmentGuide>()

  var snappedRight = false
  var snappedPeerX = false
  val rightEdge = xNorm + w
  if (abs(rightEdge - rightMargin) <= threshold) {
    w = (rightMargin - xNorm).coerceIn(ComposerMagneticDefaults.MIN_WIDTH_NORM, maxW)
    snappedRight = true
    vGuides += SmartAlignmentGuide(rightMargin, 0f, 1f, SmartGuideKind.PAGE_MARGIN)
  } else {
    val peerRight = referenceBounds.minByOrNull { abs(rightEdge - (it.xNorm + it.widthNorm)) }
    val targetEdge = peerRight?.let { it.xNorm + it.widthNorm }
    if (peerRight != null && targetEdge != null && abs(rightEdge - targetEdge) <= threshold) {
      w = (targetEdge - xNorm).coerceIn(ComposerMagneticDefaults.MIN_WIDTH_NORM, maxW)
      snappedPeerX = true
      val spanStart = minOf(yNorm, peerRight.yNorm)
      val spanEnd = maxOf(yNorm + h, peerRight.yNorm + peerRight.heightNorm)
      vGuides += SmartAlignmentGuide(targetEdge, spanStart, spanEnd, SmartGuideKind.PEER_EDGE)
    }
  }

  var snappedBottom = false
  var snappedPeerY = false
  val bottomEdge = yNorm + h
  if (abs(bottomEdge - bottomMargin) <= threshold) {
    h = (bottomMargin - yNorm).coerceIn(ComposerMagneticDefaults.MIN_HEIGHT_NORM, maxH)
    snappedBottom = true
    hGuides += SmartAlignmentGuide(bottomMargin, 0f, 1f, SmartGuideKind.PAGE_MARGIN)
  } else {
    val peerBottom = referenceBounds.minByOrNull { abs(bottomEdge - (it.yNorm + it.heightNorm)) }
    val targetEdge = peerBottom?.let { it.yNorm + it.heightNorm }
    if (peerBottom != null && targetEdge != null && abs(bottomEdge - targetEdge) <= threshold) {
      h = (targetEdge - yNorm).coerceIn(ComposerMagneticDefaults.MIN_HEIGHT_NORM, maxH)
      snappedPeerY = true
      val spanStart = minOf(xNorm, peerBottom.xNorm)
      val spanEnd = maxOf(xNorm + w, peerBottom.xNorm + peerBottom.widthNorm)
      hGuides += SmartAlignmentGuide(targetEdge, spanStart, spanEnd, SmartGuideKind.PEER_EDGE)
    }
  }

  val alignedCenterX = abs((xNorm + w * 0.5f) - 0.5f) <= 0.005f
  val alignedCenterY = abs((yNorm + h * 0.5f) - 0.5f) <= 0.005f
  val snappedLeft = abs(xNorm - marginX) <= 0.003f
  val snappedTop = abs(yNorm - marginY) <= 0.003f
  val finalRight = snappedRight || abs((xNorm + w) - rightMargin) <= 0.003f
  val finalBottom = snappedBottom || abs((yNorm + h) - bottomMargin) <= 0.003f
  val (labelEs, labelEn) =
    resolveSnapLabels(alignedCenterX, alignedCenterY, snappedLeft, finalRight, snappedTop, finalBottom, snappedPeerX, snappedPeerY)

  return MagneticSnapResult(
    xNorm = xNorm, yNorm = yNorm, widthNorm = w, heightNorm = h,
    alignedCenterX = alignedCenterX, alignedCenterY = alignedCenterY,
    snappedLeftMargin = snappedLeft, snappedRightMargin = finalRight,
    snappedTopMargin = snappedTop, snappedBottomMargin = finalBottom,
    snappedPeerX = snappedPeerX, snappedPeerY = snappedPeerY,
    verticalGuides = vGuides, horizontalGuides = hGuides,
    snapLabelEs = labelEs, snapLabelEn = labelEn,
  )
}

private fun findBestHorizontalMoveSnap(
  x: Float,
  y: Float,
  w: Float,
  h: Float,
  maxX: Float,
  marginX: Float,
  threshold: Float,
  peers: List<NormalizedBounds>,
): AxisSnapCandidate? {
  val candidates = mutableListOf<AxisSnapCandidate>()
  val minPos = ComposerMagneticDefaults.MIN_POS_NORM
  val centerX = (0.5f - w * 0.5f).coerceIn(minPos, maxX)
  val rightMarginX = (1f - marginX - w).coerceIn(minPos, maxX)
  addIfWithin(candidates, x, centerX, threshold, SmartAlignmentGuide(0.5f, 0f, 1f, SmartGuideKind.PAGE_CENTER), isCenter = true)
  addIfWithin(candidates, x, marginX, threshold, SmartAlignmentGuide(marginX, 0f, 1f, SmartGuideKind.PAGE_MARGIN), isStartMargin = true)
  addIfWithin(candidates, x, rightMarginX, threshold, SmartAlignmentGuide(1f - marginX, 0f, 1f, SmartGuideKind.PAGE_MARGIN), isEndMargin = true)

  for (peer in peers) {
    val spanStart = minOf(y, peer.yNorm)
    val spanEnd = maxOf(y + h, peer.yNorm + peer.heightNorm)
    val pLeft = peer.xNorm
    val pRight = peer.xNorm + peer.widthNorm
    val pCenter = peer.xNorm + peer.widthNorm * 0.5f
    val leftGuide = SmartAlignmentGuide(pLeft, spanStart, spanEnd, SmartGuideKind.PEER_EDGE)
    val rightGuide = SmartAlignmentGuide(pRight, spanStart, spanEnd, SmartGuideKind.PEER_EDGE)
    val centerGuide = SmartAlignmentGuide(pCenter, spanStart, spanEnd, SmartGuideKind.PEER_CENTER)
    addIfWithin(candidates, x, pLeft.coerceIn(minPos, maxX), threshold, leftGuide, isPeer = true)
    addIfWithin(candidates, x, (pRight - w).coerceIn(minPos, maxX), threshold, rightGuide, isPeer = true)
    addIfWithin(candidates, x, (pCenter - w * 0.5f).coerceIn(minPos, maxX), threshold, centerGuide, isPeer = true)
  }
  return candidates.minByOrNull { it.delta }
}

private fun findBestVerticalMoveSnap(
  x: Float,
  y: Float,
  w: Float,
  h: Float,
  maxY: Float,
  marginY: Float,
  threshold: Float,
  peers: List<NormalizedBounds>,
): AxisSnapCandidate? {
  val candidates = mutableListOf<AxisSnapCandidate>()
  val minPos = ComposerMagneticDefaults.MIN_POS_NORM
  val centerY = (0.5f - h * 0.5f).coerceIn(minPos, maxY)
  val bottomMarginY = (1f - marginY - h).coerceIn(minPos, maxY)
  addIfWithin(candidates, y, centerY, threshold, SmartAlignmentGuide(0.5f, 0f, 1f, SmartGuideKind.PAGE_CENTER), isCenter = true)
  addIfWithin(candidates, y, marginY, threshold, SmartAlignmentGuide(marginY, 0f, 1f, SmartGuideKind.PAGE_MARGIN), isStartMargin = true)
  addIfWithin(candidates, y, bottomMarginY, threshold, SmartAlignmentGuide(1f - marginY, 0f, 1f, SmartGuideKind.PAGE_MARGIN), isEndMargin = true)

  for (peer in peers) {
    val spanStart = minOf(x, peer.xNorm)
    val spanEnd = maxOf(x + w, peer.xNorm + peer.widthNorm)
    val pTop = peer.yNorm
    val pBottom = peer.yNorm + peer.heightNorm
    val pCenter = peer.yNorm + peer.heightNorm * 0.5f
    val topGuide = SmartAlignmentGuide(pTop, spanStart, spanEnd, SmartGuideKind.PEER_EDGE)
    val bottomGuide = SmartAlignmentGuide(pBottom, spanStart, spanEnd, SmartGuideKind.PEER_EDGE)
    val centerGuide = SmartAlignmentGuide(pCenter, spanStart, spanEnd, SmartGuideKind.PEER_CENTER)
    addIfWithin(candidates, y, pTop.coerceIn(minPos, maxY), threshold, topGuide, isPeer = true)
    addIfWithin(candidates, y, (pBottom - h).coerceIn(minPos, maxY), threshold, bottomGuide, isPeer = true)
    addIfWithin(candidates, y, (pCenter - h * 0.5f).coerceIn(minPos, maxY), threshold, centerGuide, isPeer = true)
  }
  return candidates.minByOrNull { it.delta }
}

private fun addIfWithin(
  out: MutableList<AxisSnapCandidate>,
  current: Float,
  target: Float,
  threshold: Float,
  guide: SmartAlignmentGuide,
  isCenter: Boolean = false,
  isStartMargin: Boolean = false,
  isEndMargin: Boolean = false,
  isPeer: Boolean = false,
) {
  val delta = abs(current - target)
  if (delta <= threshold) {
    out += AxisSnapCandidate(target, delta, guide, isCenter, isStartMargin, isEndMargin, isPeer)
  }
}

private fun resolveSnapLabels(
  centerX: Boolean,
  centerY: Boolean,
  leftMargin: Boolean,
  rightMargin: Boolean,
  topMargin: Boolean,
  bottomMargin: Boolean,
  peerX: Boolean,
  peerY: Boolean,
): Pair<String?, String?> =
  when {
    centerX && centerY -> "Centrado" to "Centered"
    centerX -> "Centrado H" to "Centered H"
    centerY -> "Centrado V" to "Centered V"
    peerX && peerY -> "Alineado" to "Aligned"
    peerX -> "Alineado V" to "Aligned V"
    peerY -> "Alineado H" to "Aligned H"
    leftMargin -> "Margen izq." to "Left margin"
    rightMargin -> "Margen der." to "Right margin"
    topMargin -> "Margen sup." to "Top margin"
    bottomMargin -> "Margen inf." to "Bottom margin"
    else -> null to null
  }
