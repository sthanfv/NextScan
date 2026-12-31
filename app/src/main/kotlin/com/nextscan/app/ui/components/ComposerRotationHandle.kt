package com.nextscan.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.ui.theme.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Convierte cualquier ángulo en grados a escala continua de reloj **`0°..359°`**. */
internal fun toClockDegrees360(deg: Float): Int {
  val mod = ((deg.roundToInt() % 360) + 360) % 360
  return if (mod == 360) 0 else mod
}

/**
 * Aplica ajuste magnético suave en los cuatro ángulos cardinales (`0°`, `90°`, `180°`, `270°`)
 * para enderezar imágenes, sellos y firmas con facilidad y devuelve `(ánguloFinal, encajado)`.
 */
internal fun snapAngleToCardinals(rawDeg: Float, thresholdDeg: Float = 3.5f): Pair<Float, Boolean> {
  val norm360 = ((rawDeg % 360f) + 360f) % 360f
  val cardinals = floatArrayOf(0f, 90f, 180f, 270f, 360f)
  for (target in cardinals) {
    if (abs(norm360 - target) <= thresholdDeg) {
      return normalizeAngleDeg(target) to true
    }
  }
  return normalizeAngleDeg(rawDeg) to false
}

/** Calcula el ángulo absoluto (`-180..180`) de un punto respecto al centro de la caja. */
internal fun pointerAngleFromCenterDeg(center: Offset, pointer: Offset): Float {
  val rad = atan2((pointer.y - center.y).toDouble(), (pointer.x - center.x).toDouble())
  return (rad * 180.0 / PI).toFloat()
}

/**
 * Tirador de rotación situado en el borde superior del contenedor de la capa con **indicador
 * compacto `0°..359°`** junto al ícono de giro:
 * - Arrastrar gira suavemente alrededor del centro real de la imagen, sello o firma.
 * - Ajuste magnético con respuesta háptica en `0°`, `90°`, `180°` y `270°`.
 * - Doble toque sobre el tirador o la insignia restablece el giro a **`0°`**.
 */
@Composable
internal fun ComposerRotationEdgeHandle(
  layerId: String,
  currentAngleDeg: Float,
  boxLeftPx: Float,
  boxTopPx: Float,
  boxWidthPx: Float,
  boxHeightPx: Float,
  containerWidthPx: Float,
  primary: Color,
  onBeginRotate: () -> Unit,
  onRotateToDeg: (Float) -> Unit,
  onEndRotate: () -> Unit,
) {
  val density = LocalDensity.current
  val haptics = LocalHapticFeedback.current
  val hitPx = with(density) { 48.dp.toPx() }
  val hitHalfPx = hitPx * 0.5f
  val stemGapPx = with(density) { 30.dp.toPx() }
  val badgeOffsetX = with(density) { 26.dp.toPx() }
  val badgeWidthPx = with(density) { 54.dp.toPx() }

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
  val stemMidX = (anchorX + handleCenterX) * 0.5f
  val stemMidY = (anchorY + handleCenterY) * 0.5f
  val stemLenPx = kotlin.math.hypot(handleCenterX - anchorX, handleCenterY - anchorY).coerceAtLeast(8f)
  val stemHeightPx = (stemLenPx - with(density) { 10.dp.toPx() }).coerceAtLeast(8f)
  val stemAngleDeg = (atan2((handleCenterY - anchorY).toDouble(), (handleCenterX - anchorX).toDouble()) * 180.0 / PI).toFloat() - 90f
  val stemHeightDp = with(density) { stemHeightPx.toDp() }

  var isDragging by remember(layerId) { mutableStateOf(false) }
  var startPointerAngle by remember(layerId) { mutableFloatStateOf(0f) }
  var startLayerAngle by remember(layerId) { mutableFloatStateOf(currentAngleDeg) }
  var lastSnappedDeg by remember(layerId) { mutableIntStateOf(-1) }
  var lastPointerLocal by remember(layerId) { mutableStateOf(Offset.Zero) }

  val latestAngle by rememberUpdatedState(currentAngleDeg)
  val latestCenter by rememberUpdatedState(centerLocal)
  val latestBegin by rememberUpdatedState(onBeginRotate)
  val latestRotate by rememberUpdatedState(onRotateToDeg)
  val latestEnd by rememberUpdatedState(onEndRotate)

  val displayDeg = toClockDegrees360(currentAngleDeg)
  val isCardinal = displayDeg == 0 || displayDeg == 90 || displayDeg == 180 || displayDeg == 270
  val scale by animateFloatAsState(if (isDragging) 1.16f else 1f, animationSpec = spring(stiffness = 500f), label = "rotScale")
  val pillColor by animateColorAsState(
    targetValue = if (isDragging || (isCardinal && displayDeg != 0)) primary else Color(0xEE181B24),
    label = "rotPillColor",
  )

  val handleX = (handleCenterX - hitHalfPx).roundToInt()
  val handleY = (handleCenterY - hitHalfPx).roundToInt()
  val latestHandleX by rememberUpdatedState(handleX)
  val latestHandleY by rememberUpdatedState(handleY)
  val showBadgeOnLeft = handleCenterX + badgeOffsetX + badgeWidthPx > containerWidthPx && handleCenterX - badgeOffsetX - badgeWidthPx > 0f
  val rawBadgeX =
    if (showBadgeOnLeft) (handleCenterX - badgeOffsetX - badgeWidthPx).roundToInt()
    else (handleCenterX + badgeOffsetX).roundToInt()
  val badgeX = rawBadgeX.coerceIn(0, (containerWidthPx - badgeWidthPx).roundToInt().coerceAtLeast(0))
  val badgeY = (handleCenterY - with(density) { 13.dp.toPx() }).roundToInt()

  // Línea conectora rotada perpendicularmente entre el borde real del contenedor y el tirador de giro
  Box(
    modifier =
      Modifier
        .offset { IntOffset((stemMidX - with(density) { 1.dp.toPx() }).roundToInt(), (stemMidY - stemHeightPx * 0.5f).roundToInt()) }
        .width(2.dp)
        .height(stemHeightDp)
        .graphicsLayer { rotationZ = stemAngleDeg }
        .background(primary.copy(alpha = 0.72f)),
  )

  // Botón táctil circular >= 48 dp para arrastrar y girar (doble toque -> 0°)
  val rotateDesc = tr("Girar elemento ($displayDeg grados)", "Rotate item ($displayDeg degrees)")
  val rotateState = if (isDragging) tr("Girando: $displayDeg°", "Rotating: $displayDeg°") else "$displayDeg°"
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .offset { IntOffset(handleX, handleY) }
        .size(48.dp)
        .semantics {
          contentDescription = rotateDesc
          stateDescription = rotateState
        }
        .testTag("manija_rotar_capa")
        .pointerInput(layerId) {
          detectTapGestures(
            onDoubleTap = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              latestBegin()
              latestRotate(0f)
              latestEnd()
            },
          )
        }
        .pointerInput(layerId) {
          detectDragGestures(
            onDragStart = { localDown ->
              isDragging = true
              lastSnappedDeg = -1
              val absDown = Offset(latestHandleX + localDown.x, latestHandleY + localDown.y)
              lastPointerLocal = absDown
              startPointerAngle = pointerAngleFromCenterDeg(latestCenter, absDown)
              startLayerAngle = latestAngle
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              latestBegin()
            },
            onDragEnd = {
              isDragging = false
              lastSnappedDeg = -1
              latestEnd()
            },
            onDragCancel = {
              isDragging = false
              lastSnappedDeg = -1
              latestEnd()
            },
            onDrag = { change, drag ->
              change.consume()
              lastPointerLocal += drag
              val currentPointerAngle = pointerAngleFromCenterDeg(latestCenter, lastPointerLocal)
              val rawNext = startLayerAngle + (currentPointerAngle - startPointerAngle)
              val (finalAngle, snapped) = snapAngleToCardinals(rawNext)
              val snapped360 = toClockDegrees360(finalAngle)
              if (snapped && snapped360 != lastSnappedDeg) {
                lastSnappedDeg = snapped360
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              } else if (!snapped) {
                lastSnappedDeg = -1
              }
              latestRotate(finalAngle)
            },
          )
        },
  ) {
    Surface(
      shape = CircleShape,
      color = if (isDragging) primary else Color.White,
      contentColor = if (isDragging) Color.White else primary,
      shadowElevation = if (isDragging) 6.dp else 3.dp,
      border = BorderStroke(1.8.dp, if (isDragging) Color.White else primary),
      modifier = Modifier.size(30.dp).scale(scale),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
      }
    }
  }

  // Indicador compacto en grados 0°..359° acoplado a la orilla junto al tirador (doble toque -> 0°)
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = pillColor,
    contentColor = Color.White,
    shadowElevation = 4.dp,
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
    modifier =
      Modifier
        .offset { IntOffset(badgeX, badgeY) }
        .testTag("indicador_rotacion_grados")
        .pointerInput(layerId) {
          detectTapGestures(
            onDoubleTap = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              latestBegin()
              latestRotate(0f)
              latestEnd()
            },
          )
        },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = "$displayDeg°",
        fontSize = 11.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}
