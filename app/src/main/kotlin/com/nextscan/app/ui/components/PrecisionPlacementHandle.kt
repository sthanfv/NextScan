package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Manija táctil desplazada 46 dp fuera del elemento (debajo, o encima si está cerca del borde
 * inferior) conectada por una línea guía fina, para que el dedo nunca tape el texto ni la firma.
 * Reserva un objetivo táctil accesible `≥ 48 dp`.
 */
@Composable
internal fun OffsetPlacementHandle(
  targetLeftPx: Float,
  targetTopPx: Float,
  targetWidthPx: Float,
  targetHeightPx: Float,
  containerHeightPx: Float,
  containerWidthPx: Float = 0f,
  accentColor: Color,
  onDragStateChange: (Boolean) -> Unit,
  onDragDeltaPx: (Float, Float) -> Unit,
  testTag: String = "manija_precision_desplazada",
) {
  val density = LocalDensity.current
  val touchSizeDp = 48.dp
  val visualSizeDp = 40.dp
  val touchRadiusPx = with(density) { (touchSizeDp / 2).toPx() }
  val stemGapPx = with(density) { 48.dp.toPx() }
  val edgeMarginPx = with(density) { 6.dp.toPx() }

  val targetCenterX = targetLeftPx + targetWidthPx * 0.5f
  val targetCenterY = targetTopPx + targetHeightPx * 0.5f
  val targetBottom = targetTopPx + targetHeightPx
  val targetRight = targetLeftPx + targetWidthPx
  val maxW = if (containerWidthPx > 0f) containerWidthPx else targetRight + stemGapPx + touchRadiusPx * 2f

  val canPlaceBelow = (targetBottom + stemGapPx + touchRadiusPx) <= (containerHeightPx - edgeMarginPx)
  val canPlaceAbove = (targetTopPx - stemGapPx - touchRadiusPx) >= edgeMarginPx
  val canPlaceRight = (targetRight + stemGapPx + touchRadiusPx) <= (maxW - edgeMarginPx)
  val canPlaceLeft = (targetLeftPx - stemGapPx - touchRadiusPx) >= edgeMarginPx

  val (anchorX, anchorY, rawHandleX, rawHandleY) =
    when {
      canPlaceBelow -> listOf(targetCenterX, targetBottom, targetCenterX, targetBottom + stemGapPx)
      canPlaceAbove -> listOf(targetCenterX, targetTopPx, targetCenterX, targetTopPx - stemGapPx)
      canPlaceRight -> listOf(targetRight, targetCenterY, targetRight + stemGapPx, targetCenterY)
      canPlaceLeft -> listOf(targetLeftPx, targetCenterY, targetLeftPx - stemGapPx, targetCenterY)
      else -> listOf(targetCenterX, targetTopPx, targetCenterX, edgeMarginPx + touchRadiusPx)
    }

  val minX = edgeMarginPx + touchRadiusPx
  val maxX = (maxW - edgeMarginPx - touchRadiusPx).coerceAtLeast(minX)
  val minY = edgeMarginPx + touchRadiusPx
  val maxY = (containerHeightPx - edgeMarginPx - touchRadiusPx).coerceAtLeast(minY)
  val handleCenterX = rawHandleX.coerceIn(minX, maxX)
  val handleCenterY = rawHandleY.coerceIn(minY, maxY)

  Canvas(modifier = Modifier.fillMaxSize()) {
    drawLine(
      color = accentColor,
      start = Offset(anchorX, anchorY),
      end = Offset(handleCenterX, handleCenterY),
      strokeWidth = 1.8.dp.toPx(),
      pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
    )
    drawCircle(
      color = accentColor,
      radius = 3.5.dp.toPx(),
      center = Offset(anchorX, anchorY),
    )
  }

  val currentOnDragStateChange by rememberUpdatedState(onDragStateChange)
  val currentOnDragDeltaPx by rememberUpdatedState(onDragDeltaPx)

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .offset {
          IntOffset(
            (handleCenterX - touchRadiusPx).roundToInt(),
            (handleCenterY - touchRadiusPx).roundToInt(),
          )
        }
        .size(touchSizeDp)
        .testTag(testTag)
        .pointerInput(testTag) {
          detectDragGestures(
            onDragStart = { currentOnDragStateChange(true) },
            onDragEnd = { currentOnDragStateChange(false) },
            onDragCancel = { currentOnDragStateChange(false) },
            onDrag = { change, drag ->
              change.consume()
              currentOnDragDeltaPx(drag.x, drag.y)
            },
          )
        },
  ) {
    Surface(
      shape = CircleShape,
      color = accentColor,
      contentColor = Color.White,
      shadowElevation = 6.dp,
      border = BorderStroke(2.dp, Color.White),
      modifier = Modifier.size(visualSizeDp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.OpenWith,
          contentDescription = tr("Arrastrar desde aquí sin tapar la hoja", "Drag from here without covering the page"),
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

/**
 * Lupa circular de precisión + cápsula HUD de ubicación en vivo:
 * - Cambia automáticamente de esquina (4 cuadrantes seguros) para no cubrir nunca el texto que
 *   se está ubicando.
 * - Muestra una retícula abierta de alta nitidez que ilumina su aro cuando se activa el imán.
 * - Incluye una insignia limpia con estado magnético (`Centrado`, `Alineado`, `Margen…`) y
 *   coordenadas porcentuales (`X · Y`) sin interferir con el gesto táctil.
 */
@Composable
internal fun PrecisionPageMagnifier(
  pageBitmap: Bitmap?,
  focusXNorm: Float,
  focusYNorm: Float,
  accentColor: Color,
  snapLabel: String? = null,
  isSnapped: Boolean = false,
  snappedAccentColor: Color = accentColor,
  showPositionHud: Boolean = true,
) {
  val ringColor = if (isSnapped) snappedAccentColor else accentColor
  val safeX = focusXNorm.coerceIn(0f, 1f)
  val safeY = focusYNorm.coerceIn(0f, 1f)
  val bmp = pageBitmap?.takeIf { !it.isRecycled }
  val imageBmp = bmp?.asImageBitmap()

  Box(modifier = Modifier.fillMaxSize()) {
    if (bmp != null && imageBmp != null) {
      Canvas(modifier = Modifier.fillMaxSize().testTag("lupa_precision_lienzo")) {
        val radius = 50.dp.toPx()
        val margin = 12.dp.toPx()
        val placeOnRight = safeX < 0.50f
        val placeNearBottom = safeY < 0.24f && safeX in 0.22f..0.78f
        val centerX = if (placeOnRight) size.width - radius - margin else radius + margin
        val centerY = if (placeNearBottom) size.height - radius - margin else radius + margin
        val center = Offset(centerX, centerY)

        val cropW = (bmp.width * 0.20f).roundToInt().coerceIn(64, bmp.width)
        val cropH = (cropW * 0.88f).roundToInt().coerceIn(56, bmp.height)
        val cx = (safeX * bmp.width).roundToInt()
        val cy = (safeY * bmp.height).roundToInt()
        val srcLeft = (cx - cropW / 2).coerceIn(0, (bmp.width - cropW).coerceAtLeast(0))
        val srcTop = (cy - cropH / 2).coerceIn(0, (bmp.height - cropH).coerceAtLeast(0))

        // Sombra suave exterior para separar la lupa de páginas blancas
        drawCircle(color = Color.Black.copy(alpha = 0.22f), radius = radius + 4.dp.toPx(), center = center + Offset(0f, 2.dp.toPx()))

        val clipCircle = Path().apply {
          addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
        }
        clipPath(clipCircle) {
          drawRect(Color.White, topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2, radius * 2))
          drawImage(
            image = imageBmp,
            srcOffset = IntOffset(srcLeft, srcTop),
            srcSize = IntSize(cropW.coerceAtMost(bmp.width - srcLeft), cropH.coerceAtMost(bmp.height - srcTop)),
            dstOffset = IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt()),
            dstSize = IntSize((radius * 2).roundToInt(), (radius * 2).roundToInt()),
          )
          // Retícula abierta de precisión (deja libre el centro para leer la letra exacta)
          val innerGap = 4.dp.toPx()
          val outerLen = 14.dp.toPx()
          val sw = 1.8.dp.toPx()
          drawLine(ringColor, Offset(center.x - outerLen, center.y), Offset(center.x - innerGap, center.y), strokeWidth = sw)
          drawLine(ringColor, Offset(center.x + innerGap, center.y), Offset(center.x + outerLen, center.y), strokeWidth = sw)
          drawLine(ringColor, Offset(center.x, center.y - outerLen), Offset(center.x, center.y - innerGap), strokeWidth = sw)
          drawLine(ringColor, Offset(center.x, center.y + innerGap), Offset(center.x, center.y + outerLen), strokeWidth = sw)
          drawCircle(color = ringColor, radius = 1.8.dp.toPx(), center = center)
        }
        drawCircle(color = ringColor, radius = radius + 1.5.dp.toPx(), center = center, style = Stroke(width = if (isSnapped) 3.4.dp.toPx() else 2.6.dp.toPx()))
        drawCircle(color = Color.White, radius = radius, center = center, style = Stroke(width = 1.8.dp.toPx()))
      }
    }

    if (showPositionHud) {
      val xPct = (safeX * 100f).roundToInt()
      val yPct = (safeY * 100f).roundToInt()
      val hudAlignment = if (safeY < 0.20f) Alignment.BottomCenter else Alignment.TopCenter
      val labelText = if (!snapLabel.isNullOrBlank()) "$snapLabel · X $xPct% · Y $yPct%" else "X $xPct% · Y $yPct%"
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isSnapped) snappedAccentColor else Color(0xE616181F),
        contentColor = Color.White,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (isSnapped) 0.55f else 0.22f)),
        modifier =
          Modifier
            .align(hudAlignment)
            .padding(vertical = 10.dp, horizontal = 12.dp)
            .testTag("hud_ubicacion_lienzo"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = labelText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
internal fun PageStepper(page: Int, total: Int, onChange: (Int) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = { onChange((page - 1).coerceAtLeast(1)) }, enabled = page > 1) {
      Icon(Icons.Rounded.Remove, contentDescription = tr("Página anterior", "Previous page"))
    }
    Text("$page/$total", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    IconButton(onClick = { onChange((page + 1).coerceAtMost(total)) }, enabled = page < total) {
      Icon(Icons.Rounded.Add, contentDescription = tr("Página siguiente", "Next page"))
    }
  }
}
