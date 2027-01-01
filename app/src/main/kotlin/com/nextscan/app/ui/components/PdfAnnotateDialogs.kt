package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Diálogo visual para escribir texto libre (con corrector blanco opcional que tapa texto anterior),
 * equipado con **manija inferior desplazada** (el dedo nunca tapa el renglón) y **lupa HD en vivo**.
 */
@Composable
fun PdfTextAnnotateDialog(
  document: PdfDocumentEntry,
  initialPage1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  onDismiss: () -> Unit,
  onConfirm: (PdfTextAnnotation) -> Unit,
) {
  var page by remember { mutableIntStateOf(initialPage1Based.coerceIn(1, document.pageCount.coerceAtLeast(1))) }
  var text by remember { mutableStateOf("") }
  var coverBg by remember { mutableStateOf(true) }
  var colorRgb by remember { mutableIntStateOf(0x111114) }
  var fontSize by remember { mutableFloatStateOf(12f) }
  var posX by remember { mutableFloatStateOf(0.14f) }
  var posY by remember { mutableFloatStateOf(0.28f) }
  var isDragging by remember { mutableStateOf(false) }
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }
  var labelSizePx by remember { mutableStateOf(IntSize(120, 28)) }

  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, page) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 1080)
  }
  val density = LocalDensity.current
  val paddingPx = with(density) { 8.dp.toPx() }
  val primary = MaterialTheme.colorScheme.primary
  val fittedRect =
    remember(previewBoxSize, pageBmp, paddingPx) {
      val bmp = pageBmp
      if (previewBoxSize.width > 0 && previewBoxSize.height > 0) {
        computeFittedContentRect(
          containerSize = Size(previewBoxSize.width.toFloat(), previewBoxSize.height.toFloat()),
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
    posX = (posX + dx / w).coerceIn(0.02f, 0.92f)
    posY = (posY + dy / h).coerceIn(0.02f, 0.94f)
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(),
      color = MaterialTheme.colorScheme.background,
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close")) }
          Text(
            tr("Escribir / Corrector en PDF", "Write / Whiteout on PDF"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
          )
          PageStepper(page = page, total = document.pageCount, onChange = { page = it })
        }

        OutlinedTextField(
          value = text,
          onValueChange = { text = it.take(180) },
          singleLine = true,
          label = { Text(tr("Texto a escribir", "Text to write")) },
          placeholder = { Text(tr("Ej. Corregido / Nombre / Fecha", "e.g. Corrected / Name / Date")) },
          modifier = Modifier.fillMaxWidth().testTag("input_texto_pdf"),
        )

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Checkbox(checked = coverBg, onCheckedChange = { coverBg = it })
          Text(tr("Corrector blanco", "Whiteout cover"), style = MaterialTheme.typography.bodySmall)
          listOf(
            tr("Negro", "Black") to 0x111114,
            tr("Azul", "Blue") to 0x0A84FF,
            tr("Rojo", "Red") to 0xD92D20,
          ).forEach { (lbl, rgb) ->
            FilterChip(
              selected = colorRgb == rgb, onClick = { colorRgb = rgb },
              label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
          listOf(10f to "10pt", 12f to "12pt", 16f to "16pt", 22f to "22pt").forEach { (sz, lbl) ->
            FilterChip(
              selected = fontSize == sz, onClick = { fontSize = sz },
              label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
        }

        Box(
          modifier =
            Modifier
              .weight(1f)
              .fillMaxWidth()
              .background(Color(0xFF0B0B0D), RoundedCornerShape(12.dp))
              .onSizeChanged { previewBoxSize = it }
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
        ) {
          pageBmp?.let { bmp ->
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = tr("Vista previa página $page", "Page $page preview"),
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().padding(8.dp),
            )
          }
          if (fittedRect.width > 1f && fittedRect.height > 1f) {
            val leftPx = fittedRect.left + posX * fittedRect.width
            val topPx = fittedRect.top + posY * fittedRect.height
            val previewFontSp = with(density) { ((fontSize / 842f) * fittedRect.height).toSp() }

            Surface(
              shape = RoundedCornerShape(4.dp),
              color = if (coverBg) Color.White else Color.Transparent,
              modifier =
                Modifier
                  .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                  .onSizeChanged { labelSizePx = it }
                  .border(1.5.dp, primary, RoundedCornerShape(4.dp)),
            ) {
              Text(
                text = text.ifBlank { tr("Vista previa", "Preview") },
                color = Color(0xFF000000L or colorRgb.toLong()),
                fontSize = if (previewFontSp.value >= 8f) previewFontSp else 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
              )
            }

            OffsetPlacementHandle(
              targetLeftPx = leftPx,
              targetTopPx = topPx,
              targetWidthPx = labelSizePx.width.toFloat().coerceAtLeast(36f),
              targetHeightPx = labelSizePx.height.toFloat().coerceAtLeast(18f),
              containerHeightPx = previewBoxSize.height.toFloat(),
              accentColor = primary,
              onDragStateChange = { isDragging = it },
              onDragDeltaPx = moveByPx,
              testTag = "manija_corrector_pdf",
            )

            if (isDragging) {
              val focusX = (posX + (labelSizePx.width * 0.5f) / fittedRect.width).coerceIn(0f, 1f)
              val focusY = (posY + (labelSizePx.height * 0.5f) / fittedRect.height).coerceIn(0f, 1f)
              PrecisionPageMagnifier(
                pageBitmap = pageBmp,
                focusXNorm = focusX,
                focusYNorm = focusY,
                accentColor = primary,
              )
            }
          }
        }

        Text(
          text = tr(
            "Agarra el botón circular azul de abajo para cuadrar el corrector sin taparlo con tu dedo",
            "Drag the blue handle below to position the text without covering it with your finger",
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
          onClick = {
            onConfirm(
              PdfTextAnnotation(
                page1Based = page,
                xNorm = posX,
                yNorm = posY,
                fontSizePt = fontSize,
                colorRgb = colorRgb,
                coverBackground = coverBg,
                text = text.trim(),
              ),
            )
          },
          enabled = text.isNotBlank(),
          modifier = Modifier.fillMaxWidth().testTag("btn_aplicar_texto_pdf"),
        ) { Text(tr("Aplicar texto en página $page", "Apply text on page $page")) }
      }
    }
  }
}

/** Diálogo rápido para estampar marca de agua diagonal en todas las páginas del PDF. */
@Composable
fun PdfWatermarkDialog(
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  val defaultWatermark = tr("CONFIDENCIAL", "CONFIDENTIAL")
  var watermarkText by remember { mutableStateOf(defaultWatermark) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(tr("Marca de agua", "Watermark")) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = watermarkText,
          onValueChange = { watermarkText = it.take(36) },
          singleLine = true,
          label = { Text(tr("Texto diagonal en todas las hojas", "Diagonal text across all pages")) },
          modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(
            tr("CONFIDENCIAL", "CONFIDENTIAL"),
            tr("COPIA", "COPY"),
            tr("BORRADOR", "DRAFT"),
          ).forEach { preset ->
            FilterChip(
              selected = watermarkText == preset, onClick = { watermarkText = preset },
              label = { Text(preset, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { onConfirm(watermarkText.trim()) }, enabled = watermarkText.isNotBlank()) { Text(tr("Aplicar", "Apply")) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) }
    },
  )
}
