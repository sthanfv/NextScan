package com.nextscan.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfInkPoint
import com.nextscan.app.domain.model.PdfReviewAnnotationSpec
import com.nextscan.app.domain.model.PdfReviewMarkupType
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Diálogo a pantalla completa **Revisión y Anotaciones PDF (Fase 3)**:
 * permite añadir subrayado, tachado, nota adhesiva colapsable (`/Comment`) y dibujo vectorial libre (`/Ink`).
 */
@Composable
fun PdfReviewToolsDialog(
  document: PdfDocumentEntry,
  onApply: (PdfReviewAnnotationSpec) -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  var mode by remember { mutableStateOf(PdfReviewMarkupType.UNDERLINE) }
  var page1 by remember { mutableIntStateOf(1) }
  var noteText by remember { mutableStateOf("") }
  var colorIdx by remember { mutableIntStateOf(0) }
  var posYNorm by remember { mutableStateOf(0.28f) }
  val strokes = remember { mutableStateListOf<List<PdfInkPoint>>() }
  var activeStroke by remember { mutableStateOf<List<PdfInkPoint>>(emptyList()) }
  var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

  val palette =
    remember {
      listOf(
        Triple(0.10f, 0.45f, 0.91f) to Color(0xFF1A73E8),
        Triple(0.86f, 0.21f, 0.27f) to Color(0xFFDC3545),
        Triple(0.10f, 0.53f, 0.33f) to Color(0xFF198754),
        Triple(0.92f, 0.62f, 0.04f) to Color(0xFFEB9E0A),
      )
    }
  val selectedColor = palette[colorIdx]
  val canSave =
    when (mode) {
      PdfReviewMarkupType.STICKY_NOTE -> noteText.isNotBlank()
      PdfReviewMarkupType.FREEHAND_INK -> strokes.isNotEmpty()
      PdfReviewMarkupType.UNDERLINE, PdfReviewMarkupType.STRIKEOUT -> true
    }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    ProvideNextScanDisplayProfile {
      Surface(
        modifier = Modifier.fillMaxSize().testTag("dialogo_revision_pdf_fase3"),
        color = MaterialTheme.colorScheme.background,
      ) {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
              AdaptiveSingleLineText(
                text = s.tr("Anotar y dibujar en PDF", "Annotate & draw on PDF"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              AdaptiveSingleLineText(
                text = document.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_cerrar_revision"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = s.tr("Cerrar anotaciones", "Close annotations"))
            }
          }

          Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              PdfReviewMarkupType.entries.forEach { t ->
                FilterChip(
                  selected = mode == t,
                  onClick = { mode = t },
                  label = { Text(s.tr(t.labelEs, t.labelEn), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.heightIn(min = 48.dp).testTag("chip_anot_${t.name.lowercase()}"),
                )
              }
            }

            if (document.pageCount > 1) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = s.tr("Página: $page1 / ${document.pageCount}", "Page: $page1 / ${document.pageCount}"),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                )
                Slider(
                  value = page1.toFloat(),
                  onValueChange = { page1 = it.toInt().coerceIn(1, document.pageCount) },
                  valueRange = 1f..document.pageCount.toFloat(),
                  steps = (document.pageCount - 2).coerceAtLeast(0),
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              val labels = listOf(s.tr("Azul", "Blue"), s.tr("Rojo", "Red"), s.tr("Verde", "Green"), s.tr("Ámbar", "Amber"))
              labels.forEachIndexed { idx, lbl ->
                FilterChip(
                  selected = colorIdx == idx,
                  onClick = { colorIdx = idx },
                  label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.heightIn(min = 48.dp).testTag("chip_color_anot_$idx"),
                )
              }
            }

            if (mode == PdfReviewMarkupType.FREEHAND_INK) {
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(Unit) {
                      detectDragGestures(
                        onDragStart = { offset ->
                          val w = canvasSize.width.coerceAtLeast(1).toFloat()
                          val h = canvasSize.height.coerceAtLeast(1).toFloat()
                          activeStroke = listOf(PdfInkPoint((offset.x / w).coerceIn(0f, 1f), (offset.y / h).coerceIn(0f, 1f)))
                        },
                        onDrag = { change, _ ->
                          change.consume()
                          val w = canvasSize.width.coerceAtLeast(1).toFloat()
                          val h = canvasSize.height.coerceAtLeast(1).toFloat()
                          activeStroke = activeStroke +
                            PdfInkPoint((change.position.x / w).coerceIn(0f, 1f), (change.position.y / h).coerceIn(0f, 1f))
                        },
                        onDragEnd = {
                          if (activeStroke.size >= 2) strokes += activeStroke
                          activeStroke = emptyList()
                        },
                        onDragCancel = { activeStroke = emptyList() },
                      )
                    }
                    .testTag("lienzo_dibujo_libre"),
              ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                  val drawList = strokes + listOfNotNull(activeStroke.takeIf { it.size >= 2 })
                  drawList.forEach { pts ->
                    val path = Path()
                    pts.forEachIndexed { idx, p ->
                      val x = p.xNorm * size.width
                      val y = p.yNorm * size.height
                      if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, selectedColor.second, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                  }
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                  enabled = strokes.isNotEmpty(),
                  modifier = Modifier.heightIn(min = 48.dp).testTag("btn_deshacer_trazo"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null)
                  Spacer(Modifier.padding(start = 4.dp))
                  Text(s.tr("Deshacer", "Undo"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                  onClick = { strokes.clear() },
                  enabled = strokes.isNotEmpty(),
                  modifier = Modifier.heightIn(min = 48.dp).testTag("btn_limpiar_dibujo"),
                ) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                  Spacer(Modifier.padding(start = 4.dp))
                  Text(s.tr("Limpiar", "Clear"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            } else {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = s.tr("Altura vertical en la hoja (${(posYNorm * 100).toInt()}%)", "Vertical position (${(posYNorm * 100).toInt()}%)"),
                  style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                  value = posYNorm,
                  onValueChange = { posYNorm = it },
                  valueRange = 0.08f..0.88f,
                  modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                )
              }
              OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(1000) },
                label = {
                  Text(
                    if (mode == PdfReviewMarkupType.STICKY_NOTE) s.tr("Texto de la nota adhesiva", "Sticky note text")
                    else s.tr("Comentario opcional", "Optional comment"),
                  )
                },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("input_nota_revision"),
              )
            }
          }

          Button(
            onClick = {
              val spec =
                PdfReviewAnnotationSpec(
                  type = mode,
                  page1Based = page1,
                  xNorm = if (mode == PdfReviewMarkupType.STICKY_NOTE) 0.78f else 0.12f,
                  yNorm = posYNorm,
                  widthNorm = 0.65f,
                  heightNorm = 0.035f,
                  colorRgb = selectedColor.first,
                  noteText = noteText,
                  inkStrokes = strokes.toList(),
                )
              onApply(spec)
            },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_guardar_anotacion"),
          ) {
            Text(s.tr("Guardar anotación en el PDF", "Save annotation to PDF"), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}
