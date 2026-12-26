package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val INK_BLACK = Color(0xFF0F172A)
private val INK_BLUE = Color(0xFF1D4ED8)

/**
 * Diálogo de firma manuscrita local y sello de fecha sobre PDF:
 * Paso 1 dibuja o reutiliza la firma transparente PNG; Paso 2 delega a [SignaturePlacementStep].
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
            FilterChip(selected = inkColor == INK_BLACK, onClick = { inkColor = INK_BLACK }, label = { Text("Tinta negra") })
            FilterChip(selected = inkColor == INK_BLUE, onClick = { inkColor = INK_BLUE }, label = { Text("Tinta azul") })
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
              (strokes + listOf(currentStroke)).forEach { pts ->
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
            onDragSignature = { dx, dy ->
              posX = (posX + dx).coerceIn(0.02f, (0.98f - sigWidth).coerceAtLeast(0.02f))
              posY = (posY + dy).coerceIn(0.02f, 0.86f)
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
