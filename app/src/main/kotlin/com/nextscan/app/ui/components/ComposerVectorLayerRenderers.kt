package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.PageComposerLayer
import kotlin.math.min

/**
 * Renderizador vectorial en tiempo real para capas de **Forma / Casilla** (`ShapeBox`) y
 * **Sello Rápido** (`StampBox`) sobre el lienzo del Compositor Visual Multi-Capa.
 */
@Composable
internal fun ComposerShapeLayerContent(
  shape: PageComposerLayer.ShapeBox,
  pageHeightPx: Float,
  modifier: Modifier = Modifier,
) {
  val clampedOpacity = shape.opacity.coerceIn(0.10f, 1.0f)
  val color = Color(0xFF000000L or shape.strokeRgb.toLong()).copy(alpha = clampedOpacity)
  Canvas(modifier = modifier.fillMaxSize()) {
    val strokePx = ((shape.strokeWidthPt / 842f) * pageHeightPx).coerceIn(2f, 16f)
    drawComposerShape(
      kind = shape.kind,
      color = color,
      strokePx = strokePx,
      filled = shape.filled,
      fillAlpha = shape.fillAlpha * clampedOpacity,
    )
  }
}

/** Miniatura vectorial reutilizable de una forma para la galería de inserción rápida. */
@Composable
internal fun ComposerShapePreviewIcon(
  kind: ComposerShapeKind,
  color: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    drawComposerShape(
      kind = kind,
      color = color,
      strokePx = (min(size.width, size.height) * 0.11f).coerceIn(2f, 5f),
      filled = false,
      fillAlpha = 0.14f,
    )
  }
}

/** Renderizador fiel del sello rápido con marco doble redondeado, inclinación y fecha opcional. */
@Composable
internal fun ComposerStampLayerContent(
  stamp: PageComposerLayer.StampBox,
  boxHeightPx: Float,
  fontFamily: FontFamily? = null,
  rotationOverrideDeg: Float? = null,
  modifier: Modifier = Modifier,
) {
  val accent = Color(0xFF000000L or stamp.colorRgb.toLong())
  val density = LocalDensity.current
  val hasDate = !stamp.dateLabel.isNullOrBlank()
  val titleSp = with(density) { (boxHeightPx * (if (hasDate) 0.34f else 0.44f)).toSp() }
  val safeTitleSp = if (titleSp.value >= 7f) titleSp else 7.5.sp
  val dateSp = with(density) { (boxHeightPx * 0.21f).toSp() }
  val safeDateSp = if (dateSp.value >= 6f) dateSp else 6.5.sp

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .fillMaxSize()
        .graphicsLayer { rotationZ = rotationOverrideDeg ?: if (stamp.tilted) -12f else 0f }
        .padding(2.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(6.dp),
      color = accent.copy(alpha = 0.08f),
      border = BorderStroke(2.dp, accent),
      modifier = Modifier.fillMaxSize(),
    ) {
      Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color.Transparent,
        border = BorderStroke(0.9.dp, accent.copy(alpha = 0.72f)),
        modifier = Modifier.fillMaxSize().padding(2.5.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
          modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
        ) {
          Text(
            text = stamp.label.uppercase(),
            color = accent,
            fontFamily = fontFamily,
            fontSize = safeTitleSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (hasDate) {
            Text(
              text = stamp.dateLabel.orEmpty(),
              color = accent.copy(alpha = 0.90f),
              fontFamily = fontFamily,
              fontSize = safeDateSp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

private fun DrawScope.drawComposerShape(
  kind: ComposerShapeKind,
  color: Color,
  strokePx: Float,
  filled: Boolean,
  fillAlpha: Float,
) {
  val pad = strokePx * 0.75f + 2f
  val w = (size.width - pad * 2f).coerceAtLeast(4f)
  val h = (size.height - pad * 2f).coerceAtLeast(4f)
  val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

  when (kind) {
    ComposerShapeKind.RECTANGLE -> {
      val radius = CornerRadius(min(w, h) * 0.06f, min(w, h) * 0.06f)
      if (filled) {
        drawRoundRect(color = color.copy(alpha = fillAlpha), topLeft = Offset(pad, pad), size = Size(w, h), cornerRadius = radius)
      }
      drawRoundRect(color = color, topLeft = Offset(pad, pad), size = Size(w, h), cornerRadius = radius, style = stroke)
    }

    ComposerShapeKind.ELLIPSE -> {
      if (filled) {
        drawOval(color = color.copy(alpha = fillAlpha), topLeft = Offset(pad, pad), size = Size(w, h))
      }
      drawOval(color = color, topLeft = Offset(pad, pad), size = Size(w, h), style = stroke)
    }

    ComposerShapeKind.LINE -> {
      val midY = size.height * 0.5f
      drawLine(color = color, start = Offset(pad, midY), end = Offset(size.width - pad, midY), strokeWidth = strokePx, cap = StrokeCap.Round)
    }

    ComposerShapeKind.ARROW -> {
      val midY = size.height * 0.5f
      val headLen = min(w * 0.28f, maxOf(h * 0.85f, strokePx * 3.8f)).coerceAtLeast(10f)
      val headHalfH = min(h * 0.44f, headLen * 0.65f).coerceAtLeast(5f)
      val tipX = size.width - pad
      val shaftEndX = (tipX - headLen * 0.72f).coerceAtLeast(pad)
      drawLine(color = color, start = Offset(pad, midY), end = Offset(shaftEndX, midY), strokeWidth = strokePx, cap = StrokeCap.Round)
      val head =
        Path().apply {
          moveTo(tipX, midY)
          lineTo(tipX - headLen, midY - headHalfH)
          lineTo(tipX - headLen, midY + headHalfH)
          close()
        }
      drawPath(path = head, color = color)
    }

    ComposerShapeKind.CHECK_MARK -> {
      val checkPath =
        Path().apply {
          moveTo(pad + w * 0.14f, pad + h * 0.54f)
          lineTo(pad + w * 0.40f, pad + h * 0.84f)
          lineTo(pad + w * 0.88f, pad + h * 0.18f)
        }
      drawPath(path = checkPath, color = color, style = stroke)
    }

    ComposerShapeKind.CROSS_MARK -> {
      drawLine(color, Offset(pad + w * 0.16f, pad + h * 0.16f), Offset(pad + w * 0.84f, pad + h * 0.84f), strokeWidth = strokePx, cap = StrokeCap.Round)
      drawLine(color, Offset(pad + w * 0.84f, pad + h * 0.16f), Offset(pad + w * 0.16f, pad + h * 0.84f), strokeWidth = strokePx, cap = StrokeCap.Round)
    }

    ComposerShapeKind.CHECKBOX_CHECKED -> {
      val side = min(w, h)
      val ox = (size.width - side) * 0.5f
      val oy = (size.height - side) * 0.5f
      val corner = CornerRadius(side * 0.14f, side * 0.14f)
      if (filled) {
        drawRoundRect(color = color.copy(alpha = fillAlpha), topLeft = Offset(ox, oy), size = Size(side, side), cornerRadius = corner)
      }
      drawRoundRect(color = color, topLeft = Offset(ox, oy), size = Size(side, side), cornerRadius = corner, style = stroke)
      val innerCheck =
        Path().apply {
          moveTo(ox + side * 0.22f, oy + side * 0.54f)
          lineTo(ox + side * 0.43f, oy + side * 0.76f)
          lineTo(ox + side * 0.79f, oy + side * 0.28f)
        }
      drawPath(path = innerCheck, color = color, style = stroke)
    }
  }
}
