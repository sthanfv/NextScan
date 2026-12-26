package com.nextscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Paso 2 del flujo de firma manuscrita: posiciona la firma con correspondencia exacta 1:1 sobre el
 * rectángulo visible de la página PDF (`ContentScale.Fit`) sin desviaciones por bordes negros.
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
  onConfirm: () -> Unit,
) {
  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, targetPage) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, targetPage - 1, document.updatedAtMs, targetWidthPx = 420)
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
  val density = LocalDensity.current
  val paddingPx = with(density) { 8.dp.toPx() }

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

  Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Página destino", style = MaterialTheme.typography.labelLarge)
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChangePage((targetPage - 1).coerceAtLeast(1)) }, enabled = targetPage > 1) {
          Icon(Icons.Rounded.Remove, contentDescription = "Página anterior")
        }
        Text("$targetPage / ${document.pageCount}", fontWeight = FontWeight.Bold)
        IconButton(onClick = { onChangePage((targetPage + 1).coerceAtMost(document.pageCount)) }, enabled = targetPage < document.pageCount) {
          Icon(Icons.Rounded.Add, contentDescription = "Página siguiente")
        }
      }
    }

    Box(
      modifier =
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .background(Color(0xFF0F172A))
          .onSizeChanged { boxSize = it }
          .pointerInput(fittedRect) {
            detectDragGestures { change, drag ->
              change.consume()
              val w = fittedRect.width.coerceAtLeast(1f)
              val h = fittedRect.height.coerceAtLeast(1f)
              onDragSignature(drag.x / w, drag.y / h)
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      val currentPageBmp = pageBmp
      if (currentPageBmp != null && !currentPageBmp.isRecycled) {
        Image(
          bitmap = currentPageBmp.asImageBitmap(),
          contentDescription = "Vista previa página $targetPage",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize().padding(8.dp),
        )
      }
      Canvas(modifier = Modifier.fillMaxSize()) {
        val rect =
          computeFittedContentRect(
            containerSize = size,
            contentWidth = pageBmp?.width ?: 595,
            contentHeight = pageBmp?.height ?: 842,
            paddingPx = paddingPx,
          )
        val boxW = rect.width * sigWidth
        val boxH = (boxW * 0.42f).coerceAtMost(rect.height * 0.35f)
        val left = (rect.left + rect.width * posX).coerceIn(rect.left, (rect.right - boxW).coerceAtLeast(rect.left))
        val top = (rect.top + rect.height * posY).coerceIn(rect.top, (rect.bottom - boxH).coerceAtLeast(rect.top))
        drawRect(color = primary.copy(alpha = 0.16f), topLeft = Offset(left, top), size = Size(boxW, boxH))
        drawRect(color = primary, topLeft = Offset(left, top), size = Size(boxW, boxH), style = Stroke(width = 2.dp.toPx()))
        val currentSigBmp = sigBmp
        if (currentSigBmp != null && !currentSigBmp.isRecycled) {
          drawImage(
            image = currentSigBmp.asImageBitmap(),
            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize(boxW.roundToInt().coerceAtLeast(1), boxH.roundToInt().coerceAtLeast(1)),
          )
        }
      }
    }

    Text(
      text = if (dateText != null) "Arrastra el recuadro sobre la hoja • $dateText" else "Arrastra el recuadro para mover la firma",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Slider(value = sigWidth, onValueChange = onChangeWidth, valueRange = 0.18f..0.60f)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Redibujar") }
      Button(
        onClick = onConfirm,
        modifier = Modifier.weight(1f).testTag("btn_estampar_firma"),
      ) { Text("Estampar firma") }
    }
  }
}

/** Rasteriza los trazos dibujados a un PNG transparente (`ARGB_8888`) listo para el motor Rust `SMask`. */
internal fun renderSignatureToPng(
  strokes: List<List<Offset>>,
  sourceSize: IntSize,
  inkColorArgb: Int,
): ByteArray? {
  if (strokes.isEmpty() || sourceSize.width <= 0 || sourceSize.height <= 0) return null
  val outW = 640
  val outH = 260
  val scaleX = outW.toFloat() / sourceSize.width.toFloat()
  val scaleY = outH.toFloat() / sourceSize.height.toFloat()
  val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
  val canvas = AndroidCanvas(bmp)
  val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = inkColorArgb
    style = Paint.Style.STROKE
    strokeWidth = 9f
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  strokes.forEach { pts ->
    if (pts.size >= 2) {
      val path = AndroidPath().apply {
        moveTo(pts.first().x * scaleX, pts.first().y * scaleY)
        pts.drop(1).forEach { lineTo(it.x * scaleX, it.y * scaleY) }
      }
      canvas.drawPath(path, paint)
    }
  }
  val out = ByteArrayOutputStream()
  bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
  bmp.recycle()
  return out.toByteArray()
}
