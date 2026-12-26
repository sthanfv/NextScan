package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import kotlin.math.roundToInt

/**
 * Diálogo visual para escribir texto libre (con opción de corrector blanco que tapa texto anterior)
 * y ubicarlo arrastrando con proyección exacta 1:1 sobre el área real de la hoja PDF.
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
  var fontSize by remember { mutableFloatStateOf(14f) }
  var posX by remember { mutableFloatStateOf(0.14f) }
  var posY by remember { mutableFloatStateOf(0.28f) }
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }

  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, page) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 420)
  }
  val density = LocalDensity.current
  val paddingPx = with(density) { 8.dp.toPx() }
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

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar") }
          Text("Escribir / Corrector en PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
          PageStepper(page = page, total = document.pageCount, onChange = { page = it })
        }

        OutlinedTextField(
          value = text,
          onValueChange = { text = it.take(180) },
          singleLine = true,
          label = { Text("Texto a escribir") },
          placeholder = { Text("Ej. Corregido / Nombre / Fecha") },
          modifier = Modifier.fillMaxWidth().testTag("input_texto_pdf"),
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Checkbox(checked = coverBg, onCheckedChange = { coverBg = it })
          Text("Corrector blanco (tapa texto debajo)", style = MaterialTheme.typography.bodySmall)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Negro" to 0x111114, "Azul" to 0x0A84FF, "Rojo" to 0xD92D20).forEach { (lbl, rgb) ->
            FilterChip(selected = colorRgb == rgb, onClick = { colorRgb = rgb }, label = { Text(lbl) })
          }
          listOf(12f to "12pt", 16f to "16pt", 22f to "22pt").forEach { (sz, lbl) ->
            FilterChip(selected = fontSize == sz, onClick = { fontSize = sz }, label = { Text(lbl) })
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
                detectDragGestures { change, drag ->
                  change.consume()
                  val w = fittedRect.width.coerceAtLeast(1f)
                  val h = fittedRect.height.coerceAtLeast(1f)
                  posX = (posX + drag.x / w).coerceIn(0.02f, 0.90f)
                  posY = (posY + drag.y / h).coerceIn(0.02f, 0.92f)
                }
              },
        ) {
          pageBmp?.let { bmp ->
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Vista previa página $page",
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().padding(8.dp),
            )
          }
          if (fittedRect.width > 1f && fittedRect.height > 1f) {
            val offsetX = (fittedRect.left + posX * fittedRect.width).roundToInt()
            val offsetY = (fittedRect.top + posY * fittedRect.height).roundToInt()
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = if (coverBg) Color.White else Color.Transparent,
              modifier =
                Modifier
                  .offset { IntOffset(offsetX, offsetY) }
                  .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)),
            ) {
              Text(
                text = text.ifBlank { "Arrastra para ubicar" },
                color = Color(0xFF000000L or colorRgb.toLong()),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
              )
            }
          }
        }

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
        ) { Text("Aplicar texto en página $page") }
      }
    }
  }
}

/** Diálogo visual para resaltar una banda translúcida proyectada exactamente sobre la hoja PDF. */
@Composable
fun PdfHighlightDialog(
  document: PdfDocumentEntry,
  initialPage1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  onDismiss: () -> Unit,
  onConfirm: (PdfHighlightPlacement) -> Unit,
) {
  var page by remember { mutableIntStateOf(initialPage1Based.coerceIn(1, document.pageCount.coerceAtLeast(1))) }
  var colorRgb by remember { mutableIntStateOf(0xFFEB3B) }
  var posX by remember { mutableFloatStateOf(0.10f) }
  var posY by remember { mutableFloatStateOf(0.32f) }
  val widthNorm = 0.76f
  val heightNorm = 0.045f
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }

  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, page) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 420)
  }
  val density = LocalDensity.current
  val paddingPx = with(density) { 8.dp.toPx() }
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

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar") }
          Text("Resaltar texto en PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
          PageStepper(page = page, total = document.pageCount, onChange = { page = it })
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Amarillo" to 0xFFEB3B, "Verde" to 0x4ADE80, "Cian" to 0x38BDF8).forEach { (lbl, rgb) ->
            FilterChip(selected = colorRgb == rgb, onClick = { colorRgb = rgb }, label = { Text(lbl) })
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
                detectDragGestures { change, drag ->
                  change.consume()
                  val w = fittedRect.width.coerceAtLeast(1f)
                  val h = fittedRect.height.coerceAtLeast(1f)
                  posX = (posX + drag.x / w).coerceIn(0.02f, (0.98f - widthNorm).coerceAtLeast(0.02f))
                  posY = (posY + drag.y / h).coerceIn(0.02f, (0.98f - heightNorm).coerceAtLeast(0.02f))
                }
              },
        ) {
          pageBmp?.let { bmp ->
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Vista previa página $page",
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().padding(8.dp),
            )
          }
          if (fittedRect.width > 1f && fittedRect.height > 1f) {
            val offsetX = (fittedRect.left + posX * fittedRect.width).roundToInt()
            val offsetY = (fittedRect.top + posY * fittedRect.height).roundToInt()
            val bandW = with(density) { (fittedRect.width * widthNorm).toDp() }
            val bandH = with(density) { (fittedRect.height * heightNorm).toDp().coerceAtLeast(14.dp) }
            Box(
              modifier =
                Modifier
                  .offset { IntOffset(offsetX, offsetY) }
                  .size(width = bandW, height = bandH)
                  .background(Color(0x66000000L or colorRgb.toLong()), RoundedCornerShape(4.dp)),
            )
          }
        }

        Text(
          text = "Arrastra la franja sobre la línea que quieres resaltar",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
          onClick = {
            onConfirm(
              PdfHighlightPlacement(
                page1Based = page,
                xNorm = posX,
                yNorm = posY,
                widthNorm = widthNorm,
                heightNorm = heightNorm,
                colorRgb = colorRgb,
              ),
            )
          },
          modifier = Modifier.fillMaxWidth().testTag("btn_aplicar_resaltado_pdf"),
        ) { Text("Aplicar resaltado en página $page") }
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
  var watermarkText by remember { mutableStateOf("CONFIDENCIAL") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Marca de agua") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = watermarkText,
          onValueChange = { watermarkText = it.take(36) },
          singleLine = true,
          label = { Text("Texto diagonal en todas las hojas") },
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf("CONFIDENCIAL", "COPIA", "BORRADOR").forEach { preset ->
            FilterChip(selected = watermarkText == preset, onClick = { watermarkText = preset }, label = { Text(preset) })
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { onConfirm(watermarkText.trim()) }, enabled = watermarkText.isNotBlank()) { Text("Aplicar") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
private fun PageStepper(page: Int, total: Int, onChange: (Int) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = { onChange((page - 1).coerceAtLeast(1)) }, enabled = page > 1) {
      Icon(Icons.Rounded.Remove, contentDescription = "Página anterior")
    }
    Text("$page/$total", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    IconButton(onClick = { onChange((page + 1).coerceAtMost(total)) }, enabled = page < total) {
      Icon(Icons.Rounded.Add, contentDescription = "Página siguiente")
    }
  }
}
