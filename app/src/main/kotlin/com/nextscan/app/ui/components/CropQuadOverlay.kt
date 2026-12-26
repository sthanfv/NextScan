package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Superposición interactiva de recorte de perspectiva de 4 esquinas sobre la foto original,
 * con arrastre táctil directo y lupa circular de precisión al mover cada vértice.
 */
@Composable
fun CropQuadOverlay(
  rawImagePath: String,
  initialQuad: DocumentQuadModel,
  thumbnailLoader: PdfThumbnailLoader,
  onCancel: () -> Unit,
  onApplyCrop: (DocumentQuadModel) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bitmap by produceState<Bitmap?>(initialValue = null, key1 = rawImagePath) {
    value = thumbnailLoader.loadImageBounded(rawImagePath, maxSidePx = 1280)
  }

  var corners by remember(initialQuad) {
    mutableStateOf(
      listOf(
        initialQuad.topLeft,
        initialQuad.topRight,
        initialQuad.bottomRight,
        initialQuad.bottomLeft,
      ),
    )
  }
  var activeCornerIndex by remember { mutableStateOf<Int?>(null) }
  var imageRect by remember { mutableStateOf(Rect.Zero) }
  val accentColor = MaterialTheme.colorScheme.primary

  Column(
    modifier = modifier.fillMaxSize().background(Color(0xFF0B111A)).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Ajustar 4 esquinas",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = Color.White,
        )
        Text(
          text = "Arrastra cada círculo hasta las puntas del documento",
          style = MaterialTheme.typography.bodySmall,
          color = Color(0xFFCBD5E1),
        )
      }
      TextButton(
        onClick = {
          corners = listOf(
            DocumentQuadModel.FULL_FRAME.topLeft,
            DocumentQuadModel.FULL_FRAME.topRight,
            DocumentQuadModel.FULL_FRAME.bottomRight,
            DocumentQuadModel.FULL_FRAME.bottomLeft,
          )
        },
      ) { Text("Marco completo") }
    }

    Box(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      val bmp = bitmap
      if (bmp == null) {
        CircularProgressIndicator()
      } else {
        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(bmp) {
              detectDragGestures(
                onDragStart = { startOffset ->
                  val rect = imageRect
                  if (rect.width <= 1f || rect.height <= 1f) return@detectDragGestures
                  val hitRadiusPx = 42.dp.toPx()
                  var bestIdx: Int? = null
                  var bestDist = hitRadiusPx
                  corners.forEachIndexed { idx, c ->
                    val cx = rect.left + c.x * rect.width
                    val cy = rect.top + c.y * rect.height
                    val d = hypot(startOffset.x - cx, startOffset.y - cy)
                    if (d < bestDist) {
                      bestDist = d
                      bestIdx = idx
                    }
                  }
                  activeCornerIndex = bestIdx
                },
                onDragEnd = { activeCornerIndex = null },
                onDragCancel = { activeCornerIndex = null },
                onDrag = { change, _ ->
                  val idx = activeCornerIndex ?: return@detectDragGestures
                  val rect = imageRect
                  if (rect.width <= 1f || rect.height <= 1f) return@detectDragGestures
                  change.consume()
                  val nx = ((change.position.x - rect.left) / rect.width).coerceIn(0f, 1f)
                  val ny = ((change.position.y - rect.top) / rect.height).coerceIn(0f, 1f)
                  corners = corners.mapIndexed { i, old -> if (i == idx) NormalizedCorner(nx, ny) else old }
                },
              )
            },
        ) {
          val fitted = computeFittedRect(size, bmp.width, bmp.height)
          imageRect = fitted

          drawImage(
            image = imageBitmap,
            dstOffset = IntOffset(fitted.left.roundToInt(), fitted.top.roundToInt()),
            dstSize = IntSize(fitted.width.roundToInt().coerceAtLeast(1), fitted.height.roundToInt().coerceAtLeast(1)),
          )

          val pts = corners.map { c -> Offset(fitted.left + c.x * fitted.width, fitted.top + c.y * fitted.height) }
          drawQuadOverlay(pts, accentColor, activeCornerIndex)

          // Lupa circular de precisión mientras se arrastra una esquina
          val draggingIdx = activeCornerIndex
          if (draggingIdx != null && draggingIdx in corners.indices) {
            drawCornerMagnifier(
              imageBitmap = imageBitmap,
              srcWidth = bmp.width,
              srcHeight = bmp.height,
              corner = corners[draggingIdx],
              accentColor = accentColor,
            )
          }
        }
      }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
        Text("Cancelar")
      }
      Button(
        onClick = {
          onApplyCrop(
            DocumentQuadModel(
              topLeft = corners[0],
              topRight = corners[1],
              bottomRight = corners[2],
              bottomLeft = corners[3],
            ),
          )
        },
        modifier = Modifier.weight(1f).testTag("btn_aplicar_recorte"),
      ) {
        Text("Aplicar recorte")
      }
    }
  }
}

private fun computeFittedRect(canvasSize: Size, bmpW: Int, bmpH: Int): Rect {
  val padding = 16f
  val availW = (canvasSize.width - padding * 2).coerceAtLeast(1f)
  val availH = (canvasSize.height - padding * 2).coerceAtLeast(1f)
  val scale = minOf(availW / bmpW.coerceAtLeast(1), availH / bmpH.coerceAtLeast(1))
  val drawW = bmpW * scale
  val drawH = bmpH * scale
  val left = (canvasSize.width - drawW) * 0.5f
  val top = (canvasSize.height - drawH) * 0.5f
  return Rect(left, top, left + drawW, top + drawH)
}

private fun DrawScope.drawQuadOverlay(
  pts: List<Offset>,
  accentColor: Color,
  activeIdx: Int?,
) {
  if (pts.size != 4) return
  val quadPath = Path().apply {
    moveTo(pts[0].x, pts[0].y)
    lineTo(pts[1].x, pts[1].y)
    lineTo(pts[2].x, pts[2].y)
    lineTo(pts[3].x, pts[3].y)
    close()
  }
  val fullPath = Path().apply { addRect(Rect(Offset.Zero, size)) }
  val scrimPath = Path().apply { op(fullPath, quadPath, PathOperation.Difference) }
  drawPath(scrimPath, color = Color.Black.copy(alpha = 0.48f))
  drawPath(quadPath, color = accentColor, style = Stroke(width = 2.5.dp.toPx()))

  pts.forEachIndexed { idx, pt ->
    val isActive = idx == activeIdx
    val outerRadius = if (isActive) 18.dp.toPx() else 14.dp.toPx()
    drawCircle(color = accentColor.copy(alpha = 0.28f), radius = outerRadius + 4.dp.toPx(), center = pt)
    drawCircle(color = Color.White, radius = outerRadius, center = pt)
    drawCircle(color = accentColor, radius = outerRadius - 3.dp.toPx(), center = pt)
  }
}

private fun DrawScope.drawCornerMagnifier(
  imageBitmap: androidx.compose.ui.graphics.ImageBitmap,
  srcWidth: Int,
  srcHeight: Int,
  corner: NormalizedCorner,
  accentColor: Color,
) {
  val radius = 52.dp.toPx()
  val margin = 16.dp.toPx()
  val centerX = if (corner.x < 0.5f) size.width - radius - margin else radius + margin
  val centerY = radius + margin
  val center = Offset(centerX, centerY)

  val cropSide = (minOf(srcWidth, srcHeight) * 0.16f).roundToInt().coerceIn(48, 220)
  val cx = (corner.x * srcWidth).roundToInt()
  val cy = (corner.y * srcHeight).roundToInt()
  val srcLeft = (cx - cropSide / 2).coerceIn(0, (srcWidth - cropSide).coerceAtLeast(0))
  val srcTop = (cy - cropSide / 2).coerceIn(0, (srcHeight - cropSide).coerceAtLeast(0))
  val safeW = cropSide.coerceAtMost(srcWidth - srcLeft).coerceAtLeast(1)
  val safeH = cropSide.coerceAtMost(srcHeight - srcTop).coerceAtLeast(1)

  val circlePath = Path().apply {
    addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
  }
  clipPath(circlePath) {
    drawRect(color = Color.Black, topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2, radius * 2))
    drawImage(
      image = imageBitmap,
      srcOffset = IntOffset(srcLeft, srcTop),
      srcSize = IntSize(safeW, safeH),
      dstOffset = IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt()),
      dstSize = IntSize((radius * 2).roundToInt(), (radius * 2).roundToInt()),
    )
    // Mira central de precisión
    val cross = 12.dp.toPx()
    drawLine(accentColor, Offset(center.x - cross, center.y), Offset(center.x + cross, center.y), strokeWidth = 2.dp.toPx())
    drawLine(accentColor, Offset(center.x, center.y - cross), Offset(center.x, center.y + cross), strokeWidth = 2.dp.toPx())
  }
  drawCircle(color = Color.White, radius = radius, center = center, style = Stroke(width = 3.dp.toPx()))
}
