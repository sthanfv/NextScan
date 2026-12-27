package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.DetectedPdfTextLine
import kotlin.math.roundToInt

/**
 * Lienzo interactivo de pantalla completa (~85 % del viewport) del Estudio Directo de Página (`v1.12.0`):
 * - Soporta **pellizco de zoom (`1×..3.5×`) con dos dedos** y doble toque `1× ↔ 2×` para editar letras pequeñas.
 * - Dibuja guías *Tap-to-Edit* exactas sobre cada renglón, caja elástica de corrector/texto WYSIWYG,
 *   tirador de esquina (`⤡`), manija desplazada inferior y lupa circular HD.
 */
@Composable
internal fun DirectPageInteractiveCanvas(
  pageNumber: Int,
  pageBmp: Bitmap?,
  detectedLines: List<DetectedPdfTextLine>,
  showLineGuides: Boolean,
  posX: Float,
  posY: Float,
  widthNorm: Float,
  heightNorm: Float,
  text: String,
  coverBg: Boolean,
  effectiveCoverRgb: Int,
  textRgb: Int,
  composeFontFamily: FontFamily,
  fontSizePt: Float,
  lineSpacingMult: Float,
  isBold: Boolean,
  isItalic: Boolean,
  onSelectDetectedLine: (DetectedPdfTextLine) -> Unit,
  onTapActiveBox: () -> Unit,
  onMoveNorm: (dxNorm: Float, dyNorm: Float) -> Unit,
  onResizeNorm: (dwNorm: Float, dhNorm: Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val paddingPx = with(density) { 6.dp.toPx() }
  val primary = MaterialTheme.colorScheme.primary
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }
  var isInteracting by remember { mutableStateOf(false) }
  var canvasZoom by remember(pageNumber) { mutableFloatStateOf(1f) }
  var panX by remember(pageNumber) { mutableFloatStateOf(0f) }
  var panY by remember(pageNumber) { mutableFloatStateOf(0f) }

  val fittedRect =
    remember(previewBoxSize, pageBmp, paddingPx) {
      if (previewBoxSize.width > 0 && previewBoxSize.height > 0) {
        computeFittedContentRect(
          containerSize = Size(previewBoxSize.width.toFloat(), previewBoxSize.height.toFloat()),
          contentWidth = pageBmp?.width ?: 595,
          contentHeight = pageBmp?.height ?: 842,
          paddingPx = paddingPx,
        )
      } else {
        Rect.Zero
      }
    }

  val moveByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = fittedRect.width.coerceAtLeast(1f)
    val h = fittedRect.height.coerceAtLeast(1f)
    onMoveNorm(dx / w, dy / h)
  }

  val resizeByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = fittedRect.width.coerceAtLeast(1f)
    val h = fittedRect.height.coerceAtLeast(1f)
    onResizeNorm(dx / w, dy / h)
  }

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .clipToBounds()
        .background(Color(0xFF0B0B0D), RoundedCornerShape(12.dp))
        .onSizeChanged { previewBoxSize = it }
        .pointerInput(pageNumber) {
          detectTapGestures(
            onDoubleTap = {
              if (canvasZoom > 1.05f) {
                canvasZoom = 1f; panX = 0f; panY = 0f
              } else {
                canvasZoom = 2.0f
              }
            },
          )
        }
        .pointerInput(pageNumber, fittedRect) {
          awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
              val event = awaitPointerEvent()
              val pressed = event.changes.count { it.pressed }
              if (pressed >= 2) {
                val z = (canvasZoom * event.calculateZoom()).coerceIn(1f, 3.5f)
                val p = event.calculatePan()
                canvasZoom = z
                if (z <= 1.02f) {
                  panX = 0f; panY = 0f
                } else {
                  val maxX = previewBoxSize.width * (z - 1f) * 0.5f
                  val maxY = previewBoxSize.height * (z - 1f) * 0.5f
                  panX = (panX + p.x).coerceIn(-maxX, maxX)
                  panY = (panY + p.y).coerceIn(-maxY, maxY)
                }
                event.changes.forEach { it.consume() }
              }
            } while (event.changes.any { it.pressed })
          }
        },
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .graphicsLayer {
            scaleX = canvasZoom
            scaleY = canvasZoom
            translationX = panX
            translationY = panY
          },
    ) {
      pageBmp?.let { bmp ->
        Image(
          bitmap = bmp.asImageBitmap(),
          contentDescription = "Página $pageNumber",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize().padding(6.dp),
        )
      }

      if (fittedRect.width > 1f && fittedRect.height > 1f) {
        if (showLineGuides) {
          detectedLines.forEachIndexed { idx, ln ->
            val lx = (fittedRect.left + ln.xNorm * fittedRect.width).roundToInt()
            val ly = (fittedRect.top + ln.yNorm * fittedRect.height).roundToInt()
            val lw = with(density) { (fittedRect.width * ln.widthNorm).toDp().coerceAtLeast(14.dp) }
            val lh = with(density) { (fittedRect.height * ln.heightNorm).toDp().coerceAtLeast(8.dp) }
            Box(
              modifier =
                Modifier
                  .offset { IntOffset(lx, ly) }
                  .size(width = lw, height = lh)
                  .background(primary.copy(alpha = 0.08f), RoundedCornerShape(2.dp))
                  .border(0.75.dp, primary.copy(alpha = 0.38f), RoundedCornerShape(2.dp))
                  .clickable { onSelectDetectedLine(ln) }
                  .testTag("linea_detectada_$idx"),
            )
          }
        }

        val leftPx = fittedRect.left + posX * fittedRect.width
        val topPx = fittedRect.top + posY * fittedRect.height
        val widthPx = (fittedRect.width * widthNorm).coerceAtLeast(24f)
        val heightPx = (fittedRect.height * heightNorm).coerceAtLeast(12f)
        val boxW = with(density) { widthPx.toDp() }
        val boxH = with(density) { heightPx.toDp() }
        val scaledSp = with(density) { ((fontSizePt / 842f) * fittedRect.height).toSp() }
        val safeFontSp = if (scaledSp.value >= 7f) scaledSp else 8.sp

        Box(
          modifier =
            Modifier
              .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
              .size(width = boxW, height = boxH)
              .background(
                color = if (coverBg) Color(0xFF000000L or effectiveCoverRgb.toLong()) else Color.Transparent,
                shape = RoundedCornerShape(3.dp),
              )
              .border(1.7.dp, primary, RoundedCornerShape(3.dp))
              .clickable { onTapActiveBox() }
              .pointerInput(fittedRect) {
                detectDragGestures(
                  onDragStart = { isInteracting = true },
                  onDragEnd = { isInteracting = false },
                  onDragCancel = { isInteracting = false },
                  onDrag = { change, drag ->
                    change.consume()
                    moveByPx(drag.x, drag.y)
                  },
                )
              }
              .padding(horizontal = 2.dp)
              .testTag("caja_activa_estudio"),
        ) {
          if (text.isNotBlank()) {
            Text(
              text = text,
              color = Color(0xFF000000L or textRgb.toLong()),
              fontFamily = composeFontFamily,
              fontSize = safeFontSp,
              lineHeight = safeFontSp * lineSpacingMult,
              fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
              fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
            )
          }
        }

        val resizeDp = 30.dp
        val resizeHalfPx = with(density) { (resizeDp / 2).toPx() }
        Surface(
          shape = CircleShape,
          color = Color.White,
          contentColor = primary,
          shadowElevation = 5.dp,
          border = BorderStroke(1.8.dp, primary),
          modifier =
            Modifier
              .offset {
                IntOffset(
                  (leftPx + widthPx - resizeHalfPx).roundToInt(),
                  (topPx + heightPx - resizeHalfPx).roundToInt(),
                )
              }
              .size(resizeDp)
              .testTag("manija_estirar_corrector")
              .pointerInput(fittedRect) {
                detectDragGestures(
                  onDragStart = { isInteracting = true },
                  onDragEnd = { isInteracting = false },
                  onDragCancel = { isInteracting = false },
                  onDrag = { change, drag ->
                    change.consume()
                    resizeByPx(drag.x, drag.y)
                  },
                )
              },
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.OpenInFull, contentDescription = "Estirar ancho y alto", modifier = Modifier.size(15.dp))
          }
        }

        OffsetPlacementHandle(
          targetLeftPx = leftPx,
          targetTopPx = topPx,
          targetWidthPx = widthPx,
          targetHeightPx = heightPx,
          containerHeightPx = previewBoxSize.height.toFloat(),
          accentColor = primary,
          onDragStateChange = { isInteracting = it },
          onDragDeltaPx = moveByPx,
          testTag = "manija_corrector_pdf",
        )
      }
    }

    if (isInteracting) {
      PrecisionPageMagnifier(
        pageBitmap = pageBmp,
        focusXNorm = (posX + widthNorm * 0.5f).coerceIn(0f, 1f),
        focusYNorm = (posY + heightNorm * 0.5f).coerceIn(0f, 1f),
        accentColor = primary,
      )
    }
  }
}
