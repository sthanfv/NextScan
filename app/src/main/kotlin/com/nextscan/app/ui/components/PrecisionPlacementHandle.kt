package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Manija táctil desplazada 46 dp fuera del elemento (debajo, o encima si está cerca del borde
 * inferior) conectada por una línea guía fina, para que el dedo nunca tape el texto ni la firma.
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
  val handleSizeDp = 42.dp
  val handleRadiusPx = with(density) { (handleSizeDp / 2).toPx() }
  val stemGapPx = with(density) { 46.dp.toPx() }
  val edgeMarginPx = with(density) { 8.dp.toPx() }

  val targetCenterX = targetLeftPx + targetWidthPx * 0.5f
  val targetCenterY = targetTopPx + targetHeightPx * 0.5f
  val targetBottom = targetTopPx + targetHeightPx
  val targetRight = targetLeftPx + targetWidthPx
  val maxW = if (containerWidthPx > 0f) containerWidthPx else targetRight + stemGapPx + handleRadiusPx * 2f

  val canPlaceBelow = (targetBottom + stemGapPx + handleRadiusPx) <= (containerHeightPx - edgeMarginPx)
  val canPlaceAbove = (targetTopPx - stemGapPx - handleRadiusPx) >= edgeMarginPx
  val canPlaceRight = (targetRight + stemGapPx + handleRadiusPx) <= (maxW - edgeMarginPx)
  val canPlaceLeft = (targetLeftPx - stemGapPx - handleRadiusPx) >= edgeMarginPx

  val (anchorX, anchorY, rawHandleX, rawHandleY) =
    when {
      canPlaceBelow -> listOf(targetCenterX, targetBottom, targetCenterX, targetBottom + stemGapPx)
      canPlaceAbove -> listOf(targetCenterX, targetTopPx, targetCenterX, targetTopPx - stemGapPx)
      canPlaceRight -> listOf(targetRight, targetCenterY, targetRight + stemGapPx, targetCenterY)
      canPlaceLeft -> listOf(targetLeftPx, targetCenterY, targetLeftPx - stemGapPx, targetCenterY)
      else -> listOf(targetCenterX, targetTopPx, targetCenterX, edgeMarginPx + handleRadiusPx)
    }

  val minX = edgeMarginPx + handleRadiusPx
  val maxX = (maxW - edgeMarginPx - handleRadiusPx).coerceAtLeast(minX)
  val minY = edgeMarginPx + handleRadiusPx
  val maxY = (containerHeightPx - edgeMarginPx - handleRadiusPx).coerceAtLeast(minY)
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

  Surface(
    shape = CircleShape,
    color = accentColor,
    contentColor = Color.White,
    shadowElevation = 6.dp,
    border = BorderStroke(2.dp, Color.White),
    modifier =
      Modifier
        .offset {
          IntOffset(
            (handleCenterX - handleRadiusPx).roundToInt(),
            (handleCenterY - handleRadiusPx).roundToInt(),
          )
        }
        .size(handleSizeDp)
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
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = Icons.Rounded.OpenWith,
        contentDescription = tr("Arrastrar desde aquí sin tapar la hoja", "Drag from here without covering the page"),
        modifier = Modifier.size(21.dp),
      )
    }
  }
}

/**
 * Lupa circular de alta nitidez que aparece automáticamente en la esquina superior despejada
 * mientras el usuario arrastra un corrector, resaltado o firma sobre la hoja.
 */
@Composable
internal fun PrecisionPageMagnifier(
  pageBitmap: Bitmap?,
  focusXNorm: Float,
  focusYNorm: Float,
  accentColor: Color,
) {
  val bmp = pageBitmap ?: return
  if (bmp.isRecycled) return
  val imageBmp = bmp.asImageBitmap()

  Canvas(modifier = Modifier.fillMaxSize()) {
    val radius = 54.dp.toPx()
    val margin = 14.dp.toPx()
    val centerX = if (focusXNorm < 0.5f) size.width - radius - margin else radius + margin
    val centerY = radius + margin
    val center = Offset(centerX, centerY)

    val cropW = (bmp.width * 0.22f).roundToInt().coerceIn(64, bmp.width)
    val cropH = (cropW * 0.85f).roundToInt().coerceIn(56, bmp.height)
    val cx = (focusXNorm.coerceIn(0f, 1f) * bmp.width).roundToInt()
    val cy = (focusYNorm.coerceIn(0f, 1f) * bmp.height).roundToInt()
    val srcLeft = (cx - cropW / 2).coerceIn(0, (bmp.width - cropW).coerceAtLeast(0))
    val srcTop = (cy - cropH / 2).coerceIn(0, (bmp.height - cropH).coerceAtLeast(0))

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
      val cross = 11.dp.toPx()
      drawLine(accentColor, Offset(center.x - cross, center.y), Offset(center.x + cross, center.y), strokeWidth = 1.8.dp.toPx())
      drawLine(accentColor, Offset(center.x, center.y - cross), Offset(center.x, center.y + cross), strokeWidth = 1.8.dp.toPx())
    }
    drawCircle(color = accentColor, radius = radius + 1.5.dp.toPx(), center = center, style = Stroke(width = 3.dp.toPx()))
    drawCircle(color = Color.White, radius = radius, center = center, style = Stroke(width = 2.dp.toPx()))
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
