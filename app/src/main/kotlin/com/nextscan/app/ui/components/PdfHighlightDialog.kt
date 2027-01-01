package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Button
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Diálogo de resaltado elástico y multi-línea:
 * - Altura por defecto calibrada a **1 solo renglón real (`0.019f` ≈ `16 pt`)**.
 * - **Tirador de esquina derecha (`⤡`)** para estirar/encoger libremente el ancho y el alto.
 * - **Manija desplazada inferior** + **lupa HD** para ubicar sin tapar el texto con el dedo.
 * - Permite acumular **varios resaltados** en una o varias páginas antes de guardar.
 */
@Composable
fun PdfHighlightDialog(
  document: PdfDocumentEntry,
  initialPage1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  onDismiss: () -> Unit,
  onConfirmBatch: (List<PdfHighlightPlacement>) -> Unit,
) {
  var page by remember { mutableIntStateOf(initialPage1Based.coerceIn(1, document.pageCount.coerceAtLeast(1))) }
  var colorRgb by remember { mutableIntStateOf(0xFFEB3B) }
  var posX by remember { mutableFloatStateOf(0.12f) }
  var posY by remember { mutableFloatStateOf(0.30f) }
  var widthNorm by remember { mutableFloatStateOf(0.56f) }
  var heightNorm by remember { mutableFloatStateOf(0.019f) }
  var isInteracting by remember { mutableStateOf(false) }
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }
  val pinnedHighlights = remember { mutableStateListOf<PdfHighlightPlacement>() }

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

  val currentPlacement = {
    PdfHighlightPlacement(
      page1Based = page,
      xNorm = posX,
      yNorm = posY,
      widthNorm = widthNorm,
      heightNorm = heightNorm,
      colorRgb = colorRgb,
    )
  }

  val moveByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = fittedRect.width.coerceAtLeast(1f)
    val h = fittedRect.height.coerceAtLeast(1f)
    posX = (posX + dx / w).coerceIn(0.01f, (0.985f - widthNorm).coerceAtLeast(0.01f))
    posY = (posY + dy / h).coerceIn(0.01f, (0.985f - heightNorm).coerceAtLeast(0.01f))
  }

  val resizeByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = fittedRect.width.coerceAtLeast(1f)
    val h = fittedRect.height.coerceAtLeast(1f)
    widthNorm = (widthNorm + dx / w).coerceIn(0.04f, (0.985f - posX).coerceAtLeast(0.04f))
    heightNorm = (heightNorm + dy / h).coerceIn(0.011f, (0.85f - posY).coerceAtLeast(0.011f))
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
      Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close")) }
          Text(
            tr("Resaltar texto en PDF", "Highlight text on PDF"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
          )
          PageStepper(page = page, total = document.pageCount, onChange = { page = it })
        }

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          listOf(
            tr("Amarillo", "Yellow") to 0xFFEB3B,
            tr("Verde", "Green") to 0x4ADE80,
            tr("Cian", "Cyan") to 0x38BDF8,
            tr("Rosa", "Pink") to 0xFB7185,
          ).forEach { (lbl, rgb) ->
            FilterChip(
              selected = colorRgb == rgb, onClick = { colorRgb = rgb },
              label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
          listOf(
            Triple(tr("Palabra", "Word"), 0.18f, 0.018f),
            Triple(tr("1 línea", "1 line"), 0.76f, 0.019f),
            Triple(tr("3 líneas", "3 lines"), 0.76f, 0.055f),
            Triple(tr("Párrafo", "Paragraph"), 0.78f, 0.12f),
          ).forEach { (lbl, presetW, presetH) ->
            FilterChip(
              selected = false,
              onClick = {
                widthNorm = presetW.coerceAtMost((0.985f - posX).coerceAtLeast(0.06f))
                heightNorm = presetH.coerceAtMost((0.98f - posY).coerceAtLeast(0.015f))
              },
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
                  onDragStart = { isInteracting = true },
                  onDragEnd = { isInteracting = false },
                  onDragCancel = { isInteracting = false },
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
            // Pintar los resaltados ya fijados en esta página
            pinnedHighlights.filter { it.page1Based == page }.forEach { pin ->
              val pLeft = (fittedRect.left + pin.xNorm * fittedRect.width).roundToInt()
              val pTop = (fittedRect.top + pin.yNorm * fittedRect.height).roundToInt()
              val pW = with(density) { (fittedRect.width * pin.widthNorm).toDp() }
              val pH = with(density) { (fittedRect.height * pin.heightNorm).toDp().coerceAtLeast(6.dp) }
              Box(
                modifier =
                  Modifier
                    .offset { IntOffset(pLeft, pTop) }
                    .size(width = pW, height = pH)
                    .background(Color(0x66000000L or pin.colorRgb.toLong()), RoundedCornerShape(2.dp)),
              )
            }

            // Resaltado activo editable
            val leftPx = fittedRect.left + posX * fittedRect.width
            val topPx = fittedRect.top + posY * fittedRect.height
            val widthPx = (fittedRect.width * widthNorm).coerceAtLeast(16f)
            val heightPx = (fittedRect.height * heightNorm).coerceAtLeast(8f)
            val bandW = with(density) { widthPx.toDp() }
            val bandH = with(density) { heightPx.toDp() }

            Box(
              modifier =
                Modifier
                  .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                  .size(width = bandW, height = bandH)
                  .background(Color(0x70000000L or colorRgb.toLong()), RoundedCornerShape(3.dp))
                  .border(1.5.dp, primary, RoundedCornerShape(3.dp)),
            )

            // Tirador de esquina inferior derecha para estirar ancho y alto libremente
            val resizeSizeDp = 30.dp
            val resizeHalfPx = with(density) { (resizeSizeDp / 2).toPx() }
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
                  .size(resizeSizeDp)
                  .testTag("manija_estirar_resaltado")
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
                Icon(
                  Icons.Rounded.OpenInFull,
                  contentDescription = tr("Estirar ancho y alto del resaltado", "Resize highlight width and height"),
                  modifier = Modifier.size(16.dp),
                )
              }
            }

            // Manija inferior desplazada para mover sin tapar con el dedo
            OffsetPlacementHandle(
              targetLeftPx = leftPx,
              targetTopPx = topPx,
              targetWidthPx = widthPx,
              targetHeightPx = heightPx,
              containerHeightPx = previewBoxSize.height.toFloat(),
              accentColor = primary,
              onDragStateChange = { isInteracting = it },
              onDragDeltaPx = moveByPx,
              testTag = "manija_mover_resaltado",
            )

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

        Text(
          text = tr(
            "Mueve desde el botón azul inferior • Estira ancho/alto desde el círculo blanco de la esquina",
            "Move using the blue handle below • Resize width/height from the white corner circle",
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              pinnedHighlights.add(currentPlacement())
              posY = (posY + heightNorm + 0.025f).coerceAtMost(0.92f)
            },
            modifier = Modifier.weight(1f).testTag("btn_fijar_otro_resaltado"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(tr(" Fijar y otro", " Pin & add another"))
          }
          if (pinnedHighlights.isNotEmpty()) {
            OutlinedButton(
              onClick = { pinnedHighlights.removeAt(pinnedHighlights.lastIndex) },
              modifier = Modifier.testTag("btn_deshacer_resaltado_fijado"),
            ) {
              Icon(
                Icons.AutoMirrored.Rounded.Undo,
                contentDescription = tr("Quitar último resaltado", "Remove last highlight"),
                modifier = Modifier.size(18.dp),
              )
              Text(" (${pinnedHighlights.size})")
            }
          }
        }

        val totalCount = pinnedHighlights.size + 1
        Button(
          onClick = { onConfirmBatch(pinnedHighlights.toList() + currentPlacement()) },
          modifier = Modifier.fillMaxWidth().testTag("btn_aplicar_resaltado_pdf"),
        ) {
          Text(
            if (totalCount == 1) tr("Aplicar resaltado en página $page", "Apply highlight on page $page")
            else tr("Aplicar $totalCount resaltados al PDF", "Apply $totalCount highlights to PDF"),
          )
        }
      }
    }
  }
}
