package com.nextscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Paso 2 del flujo de firma manuscrita: posiciona la firma con correspondencia exacta 1:1 sobre la
 * hoja PDF en alta nitidez (`1080 px`), respetando su proporción real y usando **manija desplazada**
 * + **lupa circular** para que el dedo jamás tape la línea donde vas a firmar.
 */
@Composable
internal fun SignaturePlacementStep(
  document: PdfDocumentEntry,
  signaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  targetPage: Int,
  posX: Float,
  posY: Float,
  sigWidth: Float,
  dateText: String?,
  onChangePage: (Int) -> Unit,
  onDragSignature: (Float, Float) -> Unit,
  onChangeWidth: (Float) -> Unit,
  onBack: () -> Unit,
  onConfirm: (aspectRatio: Float) -> Unit,
) {
  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, targetPage) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, targetPage - 1, document.updatedAtMs, targetWidthPx = 1080)
  }
  val sigBmp by produceState<Bitmap?>(initialValue = null, signaturePng) {
    value =
      signaturePng?.let { bytes ->
        withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
      }
  }
  DisposableEffect(sigBmp) {
    onDispose { runCatching { sigBmp?.recycle() } }
  }
  val primary = MaterialTheme.colorScheme.primary
  var boxSize by remember { mutableStateOf(IntSize.Zero) }
  var isDragging by remember { mutableStateOf(false) }
  val density = LocalDensity.current
  val paddingPx = with(density) { 8.dp.toPx() }

  val sigAspect =
    remember(sigBmp) {
      val b = sigBmp
      if (b != null && !b.isRecycled && b.width > 0) {
        (b.height.toFloat() / b.width.toFloat()).coerceIn(0.20f, 1.10f)
      } else {
        0.42f
      }
    }

  val fittedRect =
    remember(boxSize, pageBmp, paddingPx) {
      val bmp = pageBmp
      if (boxSize.width > 0 && boxSize.height > 0) {
        computeFittedContentRect(
          containerSize = Size(boxSize.width.toFloat(), boxSize.height.toFloat()),
          contentWidth = bmp?.width ?: 595,
          contentHeight = bmp?.height ?: 842,
          paddingPx = paddingPx,
        )
      } else {
        Rect.Zero
      }
    }

  val moveByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = fittedRect.width.coerceAtLeast(1f)
    val h = fittedRect.height.coerceAtLeast(1f)
    onDragSignature(dx / w, dy / h)
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(tr("Página donde irá la firma", "Page for signature"), style = MaterialTheme.typography.labelLarge)
      PageStepper(page = targetPage, total = document.pageCount, onChange = onChangePage)
    }

    Box(
      modifier =
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .background(Color(0xFF0F172A))
          .onSizeChanged { boxSize = it }
          .pointerInput(fittedRect) {
            detectDragGestures(
              onDragStart = { isDragging = true },
              onDragEnd = { isDragging = false },
              onDragCancel = { isDragging = false },
              onDrag = { change, drag ->
                change.consume()
                moveByPx(drag.x, drag.y)
              },
            )
          },
      contentAlignment = Alignment.Center,
    ) {
      val currentPageBmp = pageBmp
      if (currentPageBmp != null && !currentPageBmp.isRecycled) {
        Image(
          bitmap = currentPageBmp.asImageBitmap(),
          contentDescription = tr("Vista previa página $targetPage", "Page $targetPage preview"),
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize().padding(8.dp),
        )
      }

      if (fittedRect.width > 1f && fittedRect.height > 1f) {
        val boxW = fittedRect.width * sigWidth
        val boxH = (boxW * sigAspect).coerceAtMost(fittedRect.height * 0.42f)
        val left = (fittedRect.left + fittedRect.width * posX).coerceIn(fittedRect.left, (fittedRect.right - boxW).coerceAtLeast(fittedRect.left))
        val top = (fittedRect.top + fittedRect.height * posY).coerceIn(fittedRect.top, (fittedRect.bottom - boxH).coerceAtLeast(fittedRect.top))

        Canvas(modifier = Modifier.fillMaxSize()) {
          drawRect(color = primary.copy(alpha = 0.14f), topLeft = Offset(left, top), size = Size(boxW, boxH))
          drawRect(color = primary, topLeft = Offset(left, top), size = Size(boxW, boxH), style = Stroke(width = 1.8.dp.toPx()))
          val currentSigBmp = sigBmp
          if (currentSigBmp != null && !currentSigBmp.isRecycled) {
            drawImage(
              image = currentSigBmp.asImageBitmap(),
              dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
              dstSize = IntSize(boxW.roundToInt().coerceAtLeast(1), boxH.roundToInt().coerceAtLeast(1)),
            )
          }
        }

        OffsetPlacementHandle(
          targetLeftPx = left,
          targetTopPx = top,
          targetWidthPx = boxW,
          targetHeightPx = boxH,
          containerHeightPx = boxSize.height.toFloat(),
          accentColor = primary,
          onDragStateChange = { isDragging = it },
          onDragDeltaPx = moveByPx,
          testTag = "manija_ubicar_firma",
        )

        if (isDragging) {
          val pageAspectRatio = fittedRect.width / fittedRect.height.coerceAtLeast(1f)
          val normH = sigWidth * sigAspect * pageAspectRatio
          PrecisionPageMagnifier(
            pageBitmap = pageBmp,
            focusXNorm = (posX + sigWidth * 0.5f).coerceIn(0f, 1f),
            focusYNorm = (posY + normH * 0.5f).coerceIn(0f, 1f),
            accentColor = primary,
          )
        }
      }
    }

    val hintText =
      if (dateText != null) {
        tr(
          "Agarra el botón azul inferior para ubicar sin tapar • $dateText",
          "Drag the blue handle below to place without covering • $dateText",
        )
      } else {
        tr(
          "Agarra el botón azul inferior para mover la firma sin taparla",
          "Drag the blue handle below to move the signature without covering it",
        )
      }
    Text(
      text = hintText,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(tr("Tamaño", "Size"), style = MaterialTheme.typography.labelMedium)
      @Suppress("DEPRECATION")
      Slider(value = sigWidth, onValueChange = onChangeWidth, valueRange = 0.14f..0.60f, modifier = Modifier.weight(1f))
    }
    var stampSubmitted by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(onClick = onBack, enabled = !stampSubmitted, modifier = Modifier.weight(1f)) { Text(tr("Cambiar firma", "Change signature")) }
      Button(
        onClick = {
          if (!stampSubmitted) {
            stampSubmitted = true
            onConfirm(sigAspect)
          }
        },
        enabled = !stampSubmitted,
        modifier = Modifier.weight(1.2f).testTag("btn_estampar_firma"),
      ) { Text(tr("Estampar firma", "Stamp signature")) }
    }
  }
}
