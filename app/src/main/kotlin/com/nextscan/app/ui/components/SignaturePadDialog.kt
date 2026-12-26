package com.nextscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfSignaturePlacement
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val INK_BLACK = Color(0xFF0F172A)
private val INK_BLUE = Color(0xFF1D4ED8)

/**
 * Diálogo de firma manuscrita local y sello de fecha sobre PDF:
 * Paso 1 dibuja o reutiliza la firma transparente PNG; Paso 2 elige página, posición y escala visual.
 */
@Composable
fun SignaturePadDialog(
  document: PdfDocumentEntry,
  savedSignaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  onDismiss: () -> Unit,
  onConfirmStamp: (ByteArray, PdfSignaturePlacement) -> Unit,
) {
  var step by remember { mutableIntStateOf(0) }
  val strokes = remember { mutableStateListOf<List<Offset>>() }
  var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
  var canvasSize by remember { mutableStateOf(IntSize(600, 260)) }
  var inkColor by remember { mutableStateOf(INK_BLACK) }
  var includeDate by remember { mutableStateOf(true) }
  var activeSignaturePng by remember { mutableStateOf<ByteArray?>(null) }

  var targetPage by remember(document.pageCount) { mutableIntStateOf(1) }
  var posX by remember { mutableFloatStateOf(0.56f) }
  var posY by remember { mutableFloatStateOf(0.76f) }
  var sigWidth by remember { mutableFloatStateOf(0.34f) }

  val todayText = remember {
    "Firmado ${SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("es")).format(Date())}"
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Cerrar firma")
          }
          Text(
            text = if (step == 0) "Dibujar firma manuscrita" else "Ubicar firma en el PDF",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
          )
        }

        if (step == 0) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
              selected = inkColor == INK_BLACK,
              onClick = { inkColor = INK_BLACK },
              label = { Text("Tinta negra") },
            )
            FilterChip(
              selected = inkColor == INK_BLUE,
              onClick = { inkColor = INK_BLUE },
              label = { Text("Tinta azul") },
            )
          }

          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .height(230.dp)
              .onSizeChanged { canvasSize = it },
            shape = MaterialTheme.shapes.medium,
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Canvas(
              modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                  detectDragGestures(
                    onDragStart = { start -> currentStroke = listOf(start) },
                    onDrag = { change, _ ->
                      change.consume()
                      currentStroke = currentStroke + change.position
                    },
                    onDragEnd = {
                      if (currentStroke.size >= 2) strokes.add(currentStroke)
                      currentStroke = emptyList()
                    },
                    onDragCancel = { currentStroke = emptyList() },
                  )
                },
            ) {
              val allStrokes = strokes + listOf(currentStroke)
              allStrokes.forEach { pts ->
                if (pts.size >= 2) {
                  val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                  }
                  drawPath(
                    path = path,
                    color = inkColor,
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                  )
                }
              }
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = includeDate, onCheckedChange = { includeDate = it })
            Text("Añadir sello: $todayText", style = MaterialTheme.typography.bodySmall)
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { strokes.clear(); currentStroke = emptyList() },
              modifier = Modifier.weight(1f),
            ) { Text("Limpiar") }

            if (savedSignaturePng != null) {
              OutlinedButton(
                onClick = {
                  activeSignaturePng = savedSignaturePng
                  step = 1
                },
                modifier = Modifier.weight(1f),
              ) { Text("Usar guardada") }
            }
          }

          Button(
            onClick = {
              val png = renderSignatureToPng(strokes.toList(), canvasSize, inkColor.toArgb())
              if (png != null) {
                activeSignaturePng = png
                step = 1
              }
            },
            enabled = strokes.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().testTag("btn_continuar_ubicacion_firma"),
          ) { Text("Elegir posición en página") }
        } else {
          SignaturePlacementStep(
            document = document,
            signaturePng = activeSignaturePng,
            thumbnailLoader = thumbnailLoader,
            targetPage = targetPage,
            posX = posX,
            posY = posY,
            sigWidth = sigWidth,
            dateText = if (includeDate) todayText else null,
            onChangePage = { targetPage = it },
            onMoveSignature = { nx, ny ->
              posX = nx
              posY = ny
            },
            onChangeWidth = { sigWidth = it },
            onBack = { step = 0 },
            onConfirm = {
              val png = activeSignaturePng ?: return@SignaturePlacementStep
              val sigHeight = (sigWidth * 0.42f).coerceIn(0.06f, 0.35f)
              onConfirmStamp(
                png,
                PdfSignaturePlacement(
                  page1Based = targetPage,
                  xNorm = posX.coerceIn(0.02f, (0.98f - sigWidth).coerceAtLeast(0.02f)),
                  yNorm = posY.coerceIn(0.02f, (0.96f - sigHeight).coerceAtLeast(0.02f)),
                  widthNorm = sigWidth.coerceIn(0.14f, 0.65f),
                  heightNorm = sigHeight,
                  dateLabel = if (includeDate) todayText else null,
                ),
              )
            },
          )
        }
      }
    }
  }
}

@Composable
private fun SignaturePlacementStep(
  document: PdfDocumentEntry,
  signaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  targetPage: Int,
  posX: Float,
  posY: Float,
  sigWidth: Float,
  dateText: String?,
  onChangePage: (Int) -> Unit,
  onMoveSignature: (Float, Float) -> Unit,
  onChangeWidth: (Float) -> Unit,
  onBack: () -> Unit,
  onConfirm: () -> Unit,
) {
  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, targetPage) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, targetPage - 1, document.updatedAtMs, targetWidthPx = 420)
  }
  val sigBmp = remember(signaturePng) {
    signaturePng?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
  }
  val primary = MaterialTheme.colorScheme.primary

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
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .background(Color(0xFF0F172A))
        .pointerInput(sigWidth) {
          detectDragGestures { change, drag ->
            change.consume()
            val w = size.width.coerceAtLeast(1).toFloat()
            val h = size.height.coerceAtLeast(1).toFloat()
            val nextX = (posX + drag.x / w).coerceIn(0.02f, (0.98f - sigWidth).coerceAtLeast(0.02f))
            val nextY = (posY + drag.y / h).coerceIn(0.02f, 0.86f)
            onMoveSignature(nextX, nextY)
          }
        },
      contentAlignment = Alignment.Center,
    ) {
      if (pageBmp != null) {
        Image(
          bitmap = pageBmp!!.asImageBitmap(),
          contentDescription = "Vista previa página $targetPage",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize().padding(8.dp),
        )
      }
      Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        val boxW = size.width * sigWidth
        val boxH = (boxW * 0.42f).coerceAtMost(size.height * 0.35f)
        val left = (size.width * posX).coerceIn(0f, (size.width - boxW).coerceAtLeast(0f))
        val top = (size.height * posY).coerceIn(0f, (size.height - boxH).coerceAtLeast(0f))
        drawRect(
          color = primary.copy(alpha = 0.16f),
          topLeft = Offset(left, top),
          size = Size(boxW, boxH),
        )
        drawRect(
          color = primary,
          topLeft = Offset(left, top),
          size = Size(boxW, boxH),
          style = Stroke(width = 2.dp.toPx()),
        )
        if (sigBmp != null) {
          drawImage(
            image = sigBmp.asImageBitmap(),
            dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
            dstSize = IntSize(boxW.toInt().coerceAtLeast(1), boxH.toInt().coerceAtLeast(1)),
          )
        }
      }
    }

    Text(
      text = if (dateText != null) "Arrastra el recuadro sobre la hoja • $dateText" else "Arrastra el recuadro para mover la firma",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Slider(
      value = sigWidth,
      onValueChange = onChangeWidth,
      valueRange = 0.18f..0.60f,
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Redibujar") }
      Button(
        onClick = onConfirm,
        modifier = Modifier.weight(1f).testTag("btn_estampar_firma"),
      ) { Text("Estampar firma") }
    }
  }
}

private fun renderSignatureToPng(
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
