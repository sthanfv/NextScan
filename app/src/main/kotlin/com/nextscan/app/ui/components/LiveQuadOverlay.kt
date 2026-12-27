package com.nextscan.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.DocumentQuadModel

/**
 * Superposición en tiempo real sobre el visor de cámara:
 * - Dibuja el cuadrilátero detectado animado con resortes (`animateFloatAsState`).
 * - Muestra guía vertical en Modo Libro, anillo de toque-para-enfocar y estado de estabilidad
 *   para auto-captura por lotes sin disparos duplicados.
 */
@Composable
fun LiveQuadOverlay(
  quad: DocumentQuadModel?,
  bookModeEnabled: Boolean,
  autoCaptureEnabled: Boolean,
  stabilityProgress: Float = 0f,
  waitingForNextPage: Boolean = false,
  focusPointNorm: Offset? = null,
  modifier: Modifier = Modifier,
) {
  val accentColor =
    when {
      waitingForNextPage -> Color(0xFFF59E0B)
      autoCaptureEnabled -> Color(0xFF34D399)
      else -> MaterialTheme.colorScheme.primary
    }
  val animSpec = spring<Float>(stiffness = Spring.StiffnessMediumLow)

  val tlx by animateFloatAsState(quad?.topLeft?.x ?: 0f, animSpec, label = "tlx")
  val tly by animateFloatAsState(quad?.topLeft?.y ?: 0f, animSpec, label = "tly")
  val trx by animateFloatAsState(quad?.topRight?.x ?: 0f, animSpec, label = "trx")
  val tryY by animateFloatAsState(quad?.topRight?.y ?: 0f, animSpec, label = "try")
  val brx by animateFloatAsState(quad?.bottomRight?.x ?: 0f, animSpec, label = "brx")
  val bry by animateFloatAsState(quad?.bottomRight?.y ?: 0f, animSpec, label = "bry")
  val blx by animateFloatAsState(quad?.bottomLeft?.x ?: 0f, animSpec, label = "blx")
  val bly by animateFloatAsState(quad?.bottomLeft?.y ?: 0f, animSpec, label = "bly")

  Box(modifier = modifier.fillMaxSize()) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      if (bookModeEnabled) {
        val midX = size.width * 0.5f
        drawLine(
          color = Color.White.copy(alpha = 0.72f),
          start = Offset(midX, size.height * 0.08f),
          end = Offset(midX, size.height * 0.92f),
          strokeWidth = 2.dp.toPx(),
        )
      }

      if (quad != null) {
        val p1 = Offset(tlx * size.width, tly * size.height)
        val p2 = Offset(trx * size.width, tryY * size.height)
        val p3 = Offset(brx * size.width, bry * size.height)
        val p4 = Offset(blx * size.width, bly * size.height)

        val path =
          Path().apply {
            moveTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            lineTo(p3.x, p3.y)
            lineTo(p4.x, p4.y)
            close()
          }
        val fillAlpha = if (autoCaptureEnabled) 0.12f + (stabilityProgress * 0.14f) else 0.14f
        drawPath(path = path, color = accentColor.copy(alpha = fillAlpha))
        drawPath(
          path = path,
          color = accentColor,
          style = Stroke(width = (2.5f + stabilityProgress * 1.5f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
      }

      focusPointNorm?.let { pt ->
        val center = Offset(pt.x * size.width, pt.y * size.height)
        drawCircle(
          color = Color(0xFFFACC15),
          radius = 30.dp.toPx(),
          center = center,
          style = Stroke(width = 2.dp.toPx()),
        )
        drawCircle(color = Color(0xFFFACC15), radius = 3.dp.toPx(), center = center)
      }
    }

    if (autoCaptureEnabled && (waitingForNextPage || stabilityProgress >= 0.33f)) {
      Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xCC0F172A),
        modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
      ) {
        Text(
          text = if (waitingForNextPage) "Cambia a la siguiente hoja…" else "Mantén firme para capturar…",
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
      }
    }
  }
}
