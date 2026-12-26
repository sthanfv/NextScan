package com.nextscan.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.ui.components.PdfRangeDialog
import com.nextscan.app.ui.components.SignaturePadDialog
import com.nextscan.app.ui.theme.NextScanGlassCard

/**
 * Editor estructural visual de PDFs respaldado por `lopdf` en Rust:
 * miniaturas reales con rotación instantánea, animación física `animateItem()`, toque directo para
 * abrir en visor, extraer rango, insertar páginas, firma manuscrita/fecha y limpieza de metadatos.
 */
@Composable
fun PdfEditorScreen(
  document: PdfDocumentEntry?,
  pages: List<EditablePdfPage>,
  isBusy: Boolean,
  hasScannedBatch: Boolean,
  savedSignaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
  onGoToLibrary: () -> Unit,
  onOpenPageInViewer: (Int, Int) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRotatePage: (String) -> Unit,
  onDuplicatePage: (String) -> Unit,
  onRemovePage: (String) -> Unit,
  onSaveEdited: () -> Unit,
  onExtractRange: (Int, Int) -> Unit,
  onAppendExternalPdf: () -> Unit,
  onAppendScanBatch: () -> Unit,
  onStampSignature: (ByteArray, PdfSignaturePlacement) -> Unit,
  onStripMetadata: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showRangeDialog by remember { mutableStateOf(false) }
  var showAppendDialog by remember { mutableStateOf(false) }
  var showSignatureDialog by remember { mutableStateOf(false) }

  Column(
    modifier = modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (document == null) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Elige un PDF para editar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(
            text = "Abre cualquier documento desde «Documentos» y pulsa «Editar» para reordenar, " +
              "rotar, extraer rangos, añadir páginas, firmar o limpiar metadatos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(onClick = onGoToLibrary) { Text("Ir a Documentos") }
        }
      }
      return@Column
    }

    NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(document.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
          text = "${pages.size} páginas activas • Toca una hoja para verla en HD",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          item {
            Button(
              onClick = onSaveEdited,
              enabled = !isBusy && pages.isNotEmpty(),
              modifier = Modifier.testTag("btn_guardar_edicion"),
            ) {
              Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Guardar copia", maxLines = 1)
            }
          }
          item {
            FilledTonalButton(
              onClick = { showRangeDialog = true },
              enabled = !isBusy && document.pageCount >= 1,
              modifier = Modifier.testTag("btn_extraer_rango"),
            ) {
              Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Extraer rango", maxLines = 1)
            }
          }
          item {
            FilledTonalButton(
              onClick = { showAppendDialog = true },
              enabled = !isBusy,
              modifier = Modifier.testTag("btn_anadir_paginas"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Añadir páginas", maxLines = 1)
            }
          }
          item {
            FilledTonalButton(
              onClick = { showSignatureDialog = true },
              enabled = !isBusy,
              modifier = Modifier.testTag("btn_firmar_pdf"),
            ) {
              Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Firmar", maxLines = 1)
            }
          }
          item {
            OutlinedButton(
              onClick = onStripMetadata,
              enabled = !isBusy,
              modifier = Modifier.testTag("btn_limpiar_metadatos"),
            ) {
              Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Sin metadatos", maxLines = 1)
            }
          }
        }
      }
    }

    if (isWideLayout) {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 300.dp),
        modifier = Modifier.weight(1f),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
      ) {
        gridItemsIndexed(pages, key = { _, p -> p.uid }) { idx, page ->
          EditorPageCard(
            document = document,
            index = idx,
            total = pages.size,
            page = page,
            thumbnailLoader = thumbnailLoader,
            onOpenPage = { onOpenPageInViewer(page.sourcePage1Based - 1, page.extraRotationDeg) },
            onMovePage = { delta -> onMovePage(idx, delta) },
            onRotatePage = { onRotatePage(page.uid) },
            onDuplicatePage = { onDuplicatePage(page.uid) },
            onRemovePage = { onRemovePage(page.uid) },
            modifier = Modifier.animateItem(),
          )
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 96.dp),
      ) {
        itemsIndexed(pages, key = { _, p -> p.uid }) { idx, page ->
          EditorPageCard(
            document = document,
            index = idx,
            total = pages.size,
            page = page,
            thumbnailLoader = thumbnailLoader,
            onOpenPage = { onOpenPageInViewer(page.sourcePage1Based - 1, page.extraRotationDeg) },
            onMovePage = { delta -> onMovePage(idx, delta) },
            onRotatePage = { onRotatePage(page.uid) },
            onDuplicatePage = { onDuplicatePage(page.uid) },
            onRemovePage = { onRemovePage(page.uid) },
            modifier = Modifier.animateItem(),
          )
        }
      }
    }
  }

  if (showRangeDialog && document != null) {
    PdfRangeDialog(
      totalPages = document.pageCount,
      onDismiss = { showRangeDialog = false },
      onConfirmRange = { from, to ->
        showRangeDialog = false
        onExtractRange(from, to)
      },
    )
  }

  if (showAppendDialog && document != null) {
    AlertDialog(
      onDismissRequest = { showAppendDialog = false },
      title = { Text("Añadir páginas al PDF") },
      text = {
        Text(
          text = "Elige si deseas anexar otro archivo PDF del dispositivo o las páginas del lote actual del escáner.",
          style = MaterialTheme.typography.bodySmall,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showAppendDialog = false
            onAppendExternalPdf()
          },
        ) { Text("Desde otro PDF") }
      },
      dismissButton = {
        Row {
          if (hasScannedBatch) {
            TextButton(
              onClick = {
                showAppendDialog = false
                onAppendScanBatch()
              },
            ) { Text("Desde escáner") }
          }
          TextButton(onClick = { showAppendDialog = false }) { Text("Cancelar") }
        }
      },
    )
  }

  if (showSignatureDialog && document != null) {
    SignaturePadDialog(
      document = document,
      savedSignaturePng = savedSignaturePng,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { showSignatureDialog = false },
      onConfirmStamp = { pngBytes, placement ->
        showSignatureDialog = false
        onStampSignature(pngBytes, placement)
      },
    )
  }
}

@Composable
private fun EditorPageCard(
  document: PdfDocumentEntry,
  index: Int,
  total: Int,
  page: EditablePdfPage,
  thumbnailLoader: PdfThumbnailLoader,
  onOpenPage: () -> Unit,
  onMovePage: (Int) -> Unit,
  onRotatePage: () -> Unit,
  onDuplicatePage: () -> Unit,
  onRemovePage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val thumb by produceState<Bitmap?>(initialValue = null, document.filePath, document.updatedAtMs, page.sourcePage1Based) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page.sourcePage1Based - 1, document.updatedAtMs)
  }

  NextScanGlassCard(
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onOpenPage)
      .testTag("editor_page_${page.uid}"),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(width = 52.dp, height = 70.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
          contentAlignment = Alignment.Center,
        ) {
          val bmp = thumb
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Miniatura página ${page.sourcePage1Based}",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize().graphicsLayer {
                rotationZ = page.extraRotationDeg.toFloat()
              },
            )
          } else {
            Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Posición ${index + 1} (Origen pág. ${page.sourcePage1Based})",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = if (page.extraRotationDeg != 0) "Rotación añadida: ${page.extraRotationDeg}°" else "Toca para ver esta página en HD",
            style = MaterialTheme.typography.bodySmall,
            color = if (page.extraRotationDeg != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        IconButton(onClick = { onMovePage(-1) }, enabled = index > 0) {
          Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir página")
        }
        IconButton(onClick = { onMovePage(1) }, enabled = index < total - 1) {
          Icon(Icons.Rounded.ArrowDownward, contentDescription = "Bajar página")
        }
        IconButton(onClick = onRotatePage) {
          Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotar 90 grados")
        }
        IconButton(onClick = onDuplicatePage) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicar página")
        }
        IconButton(onClick = onRemovePage, enabled = total > 1) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar página", tint = MaterialTheme.colorScheme.error)
        }
      }
    }
  }
}
