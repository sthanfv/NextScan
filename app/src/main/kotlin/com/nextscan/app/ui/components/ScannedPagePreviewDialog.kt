package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.tr

/**
 * Diálogo de vista previa ampliada para una página escaneada del lote:
 * permite revisar la nitidez, rotar 90°, retomar la foto en su lugar, cambiar filtro y recortar 4 esquinas.
 */
@Composable
fun ScannedPagePreviewDialog(
  page: ScannedPageItem,
  pageNumber1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onChangeFilter: (ScanFilterMode) -> Unit,
  onApplyQuad: (DocumentQuadModel) -> Unit,
  onRotate90: () -> Unit = {},
  onRetakePage: () -> Unit = {},
) {
  var editingCrop by remember(page.id) { mutableStateOf(false) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
      if (editingCrop) {
        CropQuadOverlay(
          rawImagePath = page.rawImagePath,
          initialQuad = page.quad,
          thumbnailLoader = thumbnailLoader,
          onCancel = { editingCrop = false },
          onApplyCrop = { newQuad ->
            editingCrop = false
            onApplyQuad(newQuad)
          },
        )
      } else {
        val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = page.processedJpegPath) {
          value = thumbnailLoader.loadImageBounded(page.processedJpegPath, maxSidePx = 1400)
        }

        Column(modifier = Modifier.fillMaxSize()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(onClick = onDismiss) {
              Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar vista previa", "Close preview"))
            }
            Column(modifier = Modifier.weight(1f)) {
              val filterLabel = when (page.filterMode) {
                ScanFilterMode.MODO_LENTE_DIFICIL -> tr(page.filterMode.label, "Pro Enhance")
                ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> tr(page.filterMode.label, "Black & White")
                ScanFilterMode.ESCALA_GRISES -> tr(page.filterMode.label, "Grayscale")
                else -> page.filterMode.label
              }
              val filterHint = when (page.filterMode) {
                ScanFilterMode.MODO_LENTE_DIFICIL -> tr(page.filterMode.hint, "Removes shadows, boosts contrast and sharpness")
                ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> tr(page.filterMode.hint, "Crisp ink on white paper")
                ScanFilterMode.DOCUMENTO_COLOR -> tr(page.filterMode.hint, "Preserves stamps and color signatures")
                ScanFilterMode.ESCALA_GRISES -> tr(page.filterMode.hint, "Soft gray tones without color")
                ScanFilterMode.ORIGINAL -> tr(page.filterMode.hint, "No optical enhancement")
              }
              Text(
                text = tr("Página $pageNumber1Based • $filterLabel", "Page $pageNumber1Based • $filterLabel"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
              )
              Text(
                text = filterHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
            ThemeModeQuickToggleButton(testTag = "btn_tema_preview_pagina")
            IconButton(onClick = onRotate90, enabled = !isBusy, modifier = Modifier.testTag("btn_preview_rotar_90")) {
              Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = tr("Rotar página 90°", "Rotate page 90°"))
            }
            IconButton(onClick = onRetakePage, enabled = !isBusy, modifier = Modifier.testTag("btn_preview_retomar")) {
              Icon(Icons.Rounded.CameraAlt, contentDescription = tr("Retomar foto de esta página", "Retake photo of this page"))
            }
            Button(
              onClick = { editingCrop = true },
              enabled = !isBusy,
              modifier = Modifier.testTag("btn_abrir_recorte_4_esquinas"),
            ) {
              Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(tr("Recortar", "Crop"), maxLines = 1)
            }
          }

          Box(
            modifier = Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center,
          ) {
            val bmp = previewBitmap
            if (bmp != null) {
              Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = tr("Vista previa página $pageNumber1Based", "Page $pageNumber1Based preview"),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(8.dp),
              )
            } else {
              CircularProgressIndicator()
            }
          }

          Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = tr("Cambiar filtro de esta página", "Change filter for this page"),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(ScanFilterMode.entries.size) { idx ->
                val mode = ScanFilterMode.entries[idx]
                val modeLabel = when (mode) {
                  ScanFilterMode.MODO_LENTE_DIFICIL -> tr(mode.label, "Pro Enhance")
                  ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> tr(mode.label, "Black & White")
                  ScanFilterMode.ESCALA_GRISES -> tr(mode.label, "Grayscale")
                  else -> mode.label
                }
                FilterChip(
                  selected = page.filterMode == mode,
                  onClick = { if (!isBusy && page.filterMode != mode) onChangeFilter(mode) },
                  label = { Text(modeLabel, maxLines = 1) },
                )
              }
            }
          }
        }
      }
    }
  }
}
