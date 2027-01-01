package com.nextscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lienzo interactivo para colocar y redimensionar libremente cualquier imagen/logo/foto sobre una
 * página existente del PDF (`v1.11.0`), conservando la resolución original sin rasterizar la hoja.
 */
@Composable
fun PdfImageOverlayDialog(
  document: PdfDocumentEntry,
  imageUri: Uri,
  initialPage1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  onPickAnotherImage: () -> Unit,
  onDismiss: () -> Unit,
  onConfirm: (Uri, PdfImageOverlaySpec) -> Unit,
) {
  val context = LocalContext.current
  var page by remember { mutableIntStateOf(initialPage1Based.coerceIn(1, document.pageCount.coerceAtLeast(1))) }
  var keepAspect by remember { mutableStateOf(true) }
  var posX by remember { mutableFloatStateOf(0.22f) }
  var posY by remember { mutableFloatStateOf(0.26f) }
  var widthNorm by remember { mutableFloatStateOf(0.46f) }
  var heightNorm by remember { mutableFloatStateOf(0.26f) }
  var isInteracting by remember { mutableStateOf(false) }
  var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }

  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, page, document.updatedAtMs) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 1080)
  }

  val overlayBmp by produceState<Bitmap?>(initialValue = null, imageUri) {
    value =
      withContext(Dispatchers.IO) {
        runCatching {
          val raw = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() } ?: return@runCatching null
          val norm = ExifNormalizer.normalizeIfNeeded(raw)
          val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
          BitmapFactory.decodeByteArray(norm, 0, norm.size, bounds)
          val opts = BitmapFactory.Options().apply {
            inSampleSize = LocalMultiPagePdfCompiler.computeSampleSize(bounds.outWidth, bounds.outHeight, 1024)
          }
          BitmapFactory.decodeByteArray(norm, 0, norm.size, opts)
        }.getOrNull()
      }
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
    posX = (posX + dx / w).coerceIn(0.0f, (0.98f - widthNorm).coerceAtLeast(0.0f))
    posY = (posY + dy / h).coerceIn(0.0f, (0.98f - heightNorm).coerceAtLeast(0.0f))
  }

  val resizeByPx: (Float, Float) -> Unit = { dx, dy ->
    val w = fittedRect.width.coerceAtLeast(1f)
    val h = fittedRect.height.coerceAtLeast(1f)
    val nextW = (widthNorm + dx / w).coerceIn(0.06f, (1.0f - posX).coerceAtLeast(0.06f))
    val currentBmp = overlayBmp
    val nextH =
      if (keepAspect && currentBmp != null && currentBmp.width > 0 && currentBmp.height > 0) {
        val pageAspect = w / h
        val imgAspect = currentBmp.width.toFloat() / currentBmp.height.toFloat()
        (nextW * pageAspect / imgAspect).coerceIn(0.04f, (1.0f - posY).coerceAtLeast(0.04f))
      } else {
        (heightNorm + dy / h).coerceIn(0.04f, (1.0f - posY).coerceAtLeast(0.04f))
      }
    widthNorm = nextW
    heightNorm = nextH
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
      Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close")) }
          Text(
            tr("Insertar y redimensionar imagen", "Insert and resize image"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
          )
          PageStepper(page = page, total = document.pageCount, onChange = { page = it })
        }

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
              checked = keepAspect,
              onCheckedChange = { keepAspect = it },
              modifier = Modifier.testTag("chk_proporcion_imagen"),
            )
            Text(tr("Mantener proporción", "Keep aspect ratio"), style = MaterialTheme.typography.bodySmall)
          }
          listOf(
            Triple(tr("Sello (22%)", "Stamp (22%)"), 0.22f, 0.14f),
            Triple(tr("Mediana (46%)", "Medium (46%)"), 0.46f, 0.28f),
            Triple(tr("Grande (78%)", "Large (78%)"), 0.78f, 0.46f),
          ).forEach { (lbl, pw, ph) ->
            FilterChip(
              selected = false,
              onClick = {
                widthNorm = pw.coerceAtMost((0.98f - posX).coerceAtLeast(0.08f))
                heightNorm = ph.coerceAtMost((0.98f - posY).coerceAtLeast(0.06f))
              },
              label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
          TextButton(onClick = onPickAnotherImage) { Text(tr("Cambiar imagen", "Change image")) }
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
              contentDescription = tr("Página $page", "Page $page"),
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().padding(8.dp),
            )
          }

          if (fittedRect.width > 1f && fittedRect.height > 1f) {
            val leftPx = fittedRect.left + posX * fittedRect.width
            val topPx = fittedRect.top + posY * fittedRect.height
            val widthPx = (fittedRect.width * widthNorm).coerceAtLeast(28f)
            val heightPx = (fittedRect.height * heightNorm).coerceAtLeast(24f)
            val boxW = with(density) { widthPx.toDp() }
            val boxH = with(density) { heightPx.toDp() }

            Box(
              modifier =
                Modifier
                  .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                  .size(width = boxW, height = boxH)
                  .border(1.8.dp, primary, RoundedCornerShape(4.dp)),
              contentAlignment = Alignment.Center,
            ) {
              overlayBmp?.let { img ->
                Image(
                  bitmap = img.asImageBitmap(),
                  contentDescription = tr("Imagen a insertar", "Image to insert"),
                  contentScale = if (keepAspect) ContentScale.Fit else ContentScale.FillBounds,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }

            val hitBoxDp = 48.dp
            val hitHalfPx = with(density) { (hitBoxDp / 2).toPx() }
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .offset {
                    IntOffset(
                      (leftPx + widthPx - hitHalfPx).roundToInt(),
                      (topPx + heightPx - hitHalfPx).roundToInt(),
                    )
                  }
                  .size(hitBoxDp)
                  .testTag("manija_estirar_imagen_pdf")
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
              Surface(
                shape = CircleShape,
                color = Color.White,
                contentColor = primary,
                shadowElevation = 5.dp,
                border = BorderStroke(1.8.dp, primary),
                modifier = Modifier.size(30.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(Icons.Rounded.OpenInFull, contentDescription = tr("Redimensionar imagen", "Resize image"), modifier = Modifier.size(15.dp))
                }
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
              testTag = "manija_mover_imagen_pdf",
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

        Button(
          onClick = {
            onConfirm(
              imageUri,
              PdfImageOverlaySpec(
                page1Based = page,
                xNorm = posX,
                yNorm = posY,
                widthNorm = widthNorm,
                heightNorm = heightNorm,
                keepAspectRatio = keepAspect,
              ),
            )
          },
          modifier = Modifier.fillMaxWidth().testTag("btn_confirmar_imagen_en_pagina"),
        ) { Text(tr("Incrustar imagen en página $page (sin perder calidad)", "Embed image on page $page (lossless)")) }
      }
    }
  }
}
