package com.nextscan.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.ui.theme.tr
import kotlin.math.hypot

/**
 * Superposición óptica animada en tiempo real sobre el visor de cámara:
 * - Borde cuadrilátero interpolado con resortes (`animateFloatAsState`), halo pulsante y escuadras
 *   luminosas en las 4 esquinas cuando detecta un documento.
 * - Haz láser de barrido continuo recortado estrictamente dentro del contorno del documento detectado.
 * - Retícula guía animada de búsqueda cuando aún no se fija una hoja.
 * - Guía vertical en Modo Libro, anillo animado de toque-para-enfocar y estado bilingüe de estabilidad.
 */
@Composable
fun LiveQuadOverlay(
  quad: DocumentQuadModel?,
  bookModeEnabled: Boolean,
  autoCaptureEnabled: Boolean,
  stabilityProgress: Float = 0f,
  waitingForNextPage: Boolean = false,
  focusPointNorm: Offset? = null,
  opticalHint: LiveOpticalHint = LiveOpticalHint.CLEAR,
  modifier: Modifier = Modifier,
) {
  val accentColor =
    when {
      waitingForNextPage -> Color(0xFFF59E0B)
      autoCaptureEnabled -> Color(0xFF34D399)
      else -> MaterialTheme.colorScheme.primary
    }
  val clampedProgress = stabilityProgress.coerceIn(0f, 1f)
  val springSpec = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)

  val tlx by animateFloatAsState(quad?.topLeft?.x ?: 0.12f, springSpec, label = "tlx")
  val tly by animateFloatAsState(quad?.topLeft?.y ?: 0.14f, springSpec, label = "tly")
  val trx by animateFloatAsState(quad?.topRight?.x ?: 0.88f, springSpec, label = "trx")
  val tryY by animateFloatAsState(quad?.topRight?.y ?: 0.14f, springSpec, label = "try")
  val brx by animateFloatAsState(quad?.bottomRight?.x ?: 0.88f, springSpec, label = "brx")
  val bry by animateFloatAsState(quad?.bottomRight?.y ?: 0.84f, springSpec, label = "bry")
  val blx by animateFloatAsState(quad?.bottomLeft?.x ?: 0.12f, springSpec, label = "blx")
  val bly by animateFloatAsState(quad?.bottomLeft?.y ?: 0.84f, springSpec, label = "bly")
  val quadPresence by animateFloatAsState(
    targetValue = if (quad != null) 1f else 0f,
    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
    label = "quadPresence",
  )

  val infiniteTransition = rememberInfiniteTransition(label = "scannerOpticalLoop")
  val laserFraction by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 2100, easing = LinearEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "laserSweep",
  )
  val borderPulse by infiniteTransition.animateFloat(
    initialValue = 0.58f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "borderPulse",
  )
  val focusScale by animateFloatAsState(
    targetValue = if (focusPointNorm != null) 1f else 1.45f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
    label = "focusRingScale",
  )

  Box(modifier = modifier.fillMaxSize().testTag("overlay_escaneo_vivo")) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      if (bookModeEnabled) {
        val midX = size.width * 0.5f
        drawLine(
          color = Color.White.copy(alpha = 0.72f),
          start = Offset(midX, size.height * 0.08f),
          end = Offset(midX, size.height * 0.92f),
          strokeWidth = 2.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(14.dp.toPx(), 10.dp.toPx())),
        )
      }

      val p1 = Offset(tlx * size.width, tly * size.height)
      val p2 = Offset(trx * size.width, tryY * size.height)
      val p3 = Offset(brx * size.width, bry * size.height)
      val p4 = Offset(blx * size.width, bly * size.height)

      if (quadPresence > 0.02f) {
        drawDetectedQuadWithLaser(
          p1 = p1,
          p2 = p2,
          p3 = p3,
          p4 = p4,
          accentColor = accentColor,
          presence = quadPresence,
          pulse = borderPulse,
          laserFraction = laserFraction,
          stabilityProgress = clampedProgress,
          autoCaptureEnabled = autoCaptureEnabled,
        )
      } else {
        drawIdleSearchReticle(
          accentColor = accentColor,
          pulse = borderPulse,
          laserFraction = laserFraction,
        )
      }

      focusPointNorm?.let { pt ->
        val center = Offset(pt.x * size.width, pt.y * size.height)
        val radius = 28.dp.toPx() * focusScale
        drawCircle(
          color = Color(0xFFFACC15).copy(alpha = 0.92f),
          radius = radius,
          center = center,
          style = Stroke(width = 2.dp.toPx()),
        )
        drawCircle(
          color = Color(0xFFFACC15).copy(alpha = 0.35f),
          radius = radius + 6.dp.toPx(),
          center = center,
          style = Stroke(width = 1.dp.toPx()),
        )
        drawCircle(color = Color(0xFFFACC15), radius = 3.dp.toPx(), center = center)
      }
    }

    if (opticalHint != LiveOpticalHint.CLEAR && !waitingForNextPage) {
      Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xE6101626),
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 112.dp, start = 20.dp, end = 20.dp).testTag("aviso_optico_vivo"),
      ) {
        val hintText =
          if (opticalHint == LiveOpticalHint.GLARE_HOTSPOT) {
            tr("Reflejo detectado · inclina levemente", "Glare detected · tilt slightly")
          } else {
            tr("Poca luz · activa la linterna", "Low light · turn on flash")
          }
        Text(
          text = hintText, color = Color(0xFFF8FAFC), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
          maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
      }
    }

    if (autoCaptureEnabled && (waitingForNextPage || clampedProgress >= 0.33f)) {
      Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xCC0F172A),
        modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp).testTag("pill_estado_autocaptura"),
      ) {
        Text(
          text =
            if (waitingForNextPage) {
              tr("Cambia a la siguiente hoja…", "Turn to the next page…")
            } else {
              tr("Mantén firme para capturar…", "Hold steady to capture…")
            },
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
      }
    }
  }
}

private fun DrawScope.drawDetectedQuadWithLaser(
  p1: Offset,
  p2: Offset,
  p3: Offset,
  p4: Offset,
  accentColor: Color,
  presence: Float,
  pulse: Float,
  laserFraction: Float,
  stabilityProgress: Float,
  autoCaptureEnabled: Boolean,
) {
  val quadPath =
    Path().apply {
      moveTo(p1.x, p1.y)
      lineTo(p2.x, p2.y)
      lineTo(p3.x, p3.y)
      lineTo(p4.x, p4.y)
      close()
    }
  val fillAlpha =
    if (autoCaptureEnabled) {
      (0.10f + stabilityProgress * 0.14f) * presence
    } else {
      0.11f * presence
    }
  drawPath(path = quadPath, color = accentColor.copy(alpha = fillAlpha))

  val minY = minOf(p1.y, p2.y, p3.y, p4.y)
  val maxY = maxOf(p1.y, p2.y, p3.y, p4.y)
  val minX = minOf(p1.x, p2.x, p3.x, p4.x)
  val maxX = maxOf(p1.x, p2.x, p3.x, p4.x)
  val quadHeight = (maxY - minY).coerceAtLeast(1f)
  val quadWidth = (maxX - minX).coerceAtLeast(1f)
  val laserY = minY + quadHeight * laserFraction
  val bandHalfHeight = (quadHeight * 0.16f).coerceIn(18.dp.toPx(), 72.dp.toPx())

  clipPath(quadPath) {
    drawRect(
      brush =
        Brush.verticalGradient(
          colors =
            listOf(
              Color.Transparent,
              accentColor.copy(alpha = 0.24f * presence * pulse),
              accentColor.copy(alpha = 0.50f * presence),
              accentColor.copy(alpha = 0.24f * presence * pulse),
              Color.Transparent,
            ),
          startY = laserY - bandHalfHeight,
          endY = laserY + bandHalfHeight,
        ),
      topLeft = Offset(minX, laserY - bandHalfHeight),
      size = Size(quadWidth, bandHalfHeight * 2f),
    )
    drawLine(
      brush =
        Brush.horizontalGradient(
          colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.9f * presence), accentColor.copy(alpha = presence), Color.Transparent),
          startX = minX,
          endX = maxX,
        ),
      start = Offset(minX, laserY),
      end = Offset(maxX, laserY),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )
  }

  // Halo suave respirando alrededor del borde detectado
  drawPath(
    path = quadPath,
    color = accentColor.copy(alpha = 0.30f * pulse * presence),
    style = Stroke(width = (7f + stabilityProgress * 2.5f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
  )
  // Trazo principal nítido
  drawPath(
    path = quadPath,
    color = accentColor.copy(alpha = 0.95f * presence),
    style = Stroke(width = (2.4f + stabilityProgress * 1.4f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
  )

  drawCornerBrackets(
    corners = listOf(p1, p2, p3, p4),
    color = Color.White.copy(alpha = 0.94f * presence),
    strokeWidth = (3.4f + stabilityProgress * 0.8f).dp.toPx(),
    targetLen = 22.dp.toPx(),
  )
}

private fun DrawScope.drawIdleSearchReticle(
  accentColor: Color,
  pulse: Float,
  laserFraction: Float,
) {
  val left = size.width * 0.12f
  val right = size.width * 0.88f
  val top = size.height * 0.18f
  val bottom = size.height * 0.78f
  val reticleW = (right - left).coerceAtLeast(1f)
  val reticleH = (bottom - top).coerceAtLeast(1f)
  val bracketColor = Color.White.copy(alpha = 0.48f + 0.28f * pulse)
  val bracketLen = 28.dp.toPx()
  val strokePx = 2.6.dp.toPx()

  val corners =
    listOf(
      Offset(left, top),
      Offset(right, top),
      Offset(right, bottom),
      Offset(left, bottom),
    )
  drawCornerBrackets(corners, bracketColor, strokePx, bracketLen)

  val scanY = top + reticleH * laserFraction
  val bandH = (reticleH * 0.08f).coerceAtLeast(14.dp.toPx())
  drawRect(
    brush =
      Brush.verticalGradient(
        colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.14f * pulse), Color.Transparent),
        startY = scanY - bandH,
        endY = scanY + bandH,
      ),
    topLeft = Offset(left + 6.dp.toPx(), scanY - bandH),
    size = Size((reticleW - 12.dp.toPx()).coerceAtLeast(1f), bandH * 2f),
  )
  drawLine(
    brush =
      Brush.horizontalGradient(
        colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.55f * pulse), Color.Transparent),
        startX = left + 10.dp.toPx(),
        endX = right - 10.dp.toPx(),
      ),
    start = Offset(left + 10.dp.toPx(), scanY),
    end = Offset(right - 10.dp.toPx(), scanY),
    strokeWidth = 1.5.dp.toPx(),
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawCornerBrackets(
  corners: List<Offset>,
  color: Color,
  strokeWidth: Float,
  targetLen: Float,
) {
  val count = corners.size
  for (i in 0 until count) {
    val curr = corners[i]
    val prev = corners[(i - 1 + count) % count]
    val next = corners[(i + 1) % count]
    val prevEnd = pointAlongEdge(curr, prev, targetLen)
    val nextEnd = pointAlongEdge(curr, next, targetLen)
    drawLine(color = color, start = curr, end = prevEnd, strokeWidth = strokeWidth, cap = StrokeCap.Round)
    drawLine(color = color, start = curr, end = nextEnd, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  }
}

private fun pointAlongEdge(from: Offset, to: Offset, maxDist: Float): Offset {
  val dx = to.x - from.x
  val dy = to.y - from.y
  val dist = hypot(dx, dy).coerceAtLeast(1f)
  val step = minOf(maxDist, dist * 0.28f)
  return Offset(from.x + (dx / dist) * step, from.y + (dy / dist) * step)
}
