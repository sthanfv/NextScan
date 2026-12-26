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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanGlassCard

/**
 * Pantalla principal de biblioteca PDF con portadas reales en miniatura, toque directo en toda la
 * tarjeta para abrir el visor HD, animación suave y cuadrícula adaptable en pantallas anchas.
 */
@Composable
fun DocumentsLibraryScreen(
  documents: List<PdfDocumentEntry>,
  selectedMergeIds: Set<String>,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
  onOpenScanner: () -> Unit,
  onImportPdf: () -> Unit,
  onOpenViewer: (PdfDocumentEntry) -> Unit,
  onOpenEditor: (PdfDocumentEntry) -> Unit,
  onToggleMerge: (String) -> Unit,
  onMergeSelected: () -> Unit,
  onExportSaf: (PdfDocumentEntry) -> Unit,
  onShare: (PdfDocumentEntry) -> Unit,
  onDelete: (PdfDocumentEntry) -> Unit,
  modifier: Modifier = Modifier,
) {
  var pendingDelete by remember { mutableStateOf<PdfDocumentEntry?>(null) }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Button(
        onClick = onOpenScanner,
        modifier = Modifier.weight(1f).testTag("btn_nuevo_escaneo"),
      ) {
        Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Escanear", maxLines = 1)
      }
      OutlinedButton(
        onClick = onImportPdf,
        modifier = Modifier.weight(1f).testTag("btn_importar_pdf"),
      ) {
        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Importar PDF", maxLines = 1)
      }
    }

    if (selectedMergeIds.size >= 2) {
      FilledTonalButton(
        onClick = onMergeSelected,
        modifier = Modifier.fillMaxWidth().testTag("btn_unir_seleccionados"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.CallMerge, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Unir ${selectedMergeIds.size} PDFs seleccionados", maxLines = 1)
      }
    }

    if (documents.isEmpty()) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(
            Icons.Rounded.FolderCopy,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp),
          )
          Text(
            text = "Sin documentos guardados todavía",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "Escanea con la cámara o importa un PDF para verlo, ordenarlo, firmarlo o unirlo 100 % offline.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else if (isWideLayout) {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 300.dp),
        modifier = Modifier.weight(1f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
      ) {
        gridItems(documents, key = { it.id }) { entry ->
          DocumentRowCard(
            entry = entry,
            isSelectedForMerge = entry.id in selectedMergeIds,
            thumbnailLoader = thumbnailLoader,
            onToggleMerge = { onToggleMerge(entry.id) },
            onOpenViewer = { onOpenViewer(entry) },
            onOpenEditor = { onOpenEditor(entry) },
            onExportSaf = { onExportSaf(entry) },
            onShare = { onShare(entry) },
            onRequestDelete = { pendingDelete = entry },
            modifier = Modifier.animateItem(),
          )
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 96.dp),
      ) {
        items(documents, key = { it.id }) { entry ->
          DocumentRowCard(
            entry = entry,
            isSelectedForMerge = entry.id in selectedMergeIds,
            thumbnailLoader = thumbnailLoader,
            onToggleMerge = { onToggleMerge(entry.id) },
            onOpenViewer = { onOpenViewer(entry) },
            onOpenEditor = { onOpenEditor(entry) },
            onExportSaf = { onExportSaf(entry) },
            onShare = { onShare(entry) },
            onRequestDelete = { pendingDelete = entry },
            modifier = Modifier.animateItem(),
          )
        }
      }
    }
  }

  pendingDelete?.let { doc ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Eliminar documento") },
      text = { Text("¿Deseas borrar «${doc.displayName}» de la biblioteca local?") },
      confirmButton = {
        TextButton(
          onClick = {
            pendingDelete = null
            onDelete(doc)
          },
        ) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") }
      },
    )
  }
}

@Composable
private fun DocumentRowCard(
  entry: PdfDocumentEntry,
  isSelectedForMerge: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  onToggleMerge: () -> Unit,
  onOpenViewer: () -> Unit,
  onOpenEditor: () -> Unit,
  onExportSaf: () -> Unit,
  onShare: () -> Unit,
  onRequestDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val coverBitmap by produceState<Bitmap?>(initialValue = null, entry.filePath, entry.updatedAtMs) {
    value = thumbnailLoader.loadPdfPageThumbnail(entry.filePath, pageIndex = 0, versionTag = entry.updatedAtMs)
  }

  NextScanGlassCard(
    selected = isSelectedForMerge,
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onOpenViewer)
      .testTag("doc_card_${entry.id}"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = isSelectedForMerge, onCheckedChange = { onToggleMerge() })
        Spacer(modifier = Modifier.width(4.dp))
        Box(
          modifier = Modifier
            .size(width = 50.dp, height = 68.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
          contentAlignment = Alignment.Center,
        ) {
          val bmp = coverBitmap
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Portada de ${entry.displayName}",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Icon(
              Icons.Rounded.Description,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(24.dp),
            )
          }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = entry.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${entry.pageCount} pág. • ${MemoryGuard.formatSizeHuman(entry.sizeBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onRequestDelete) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(onClick = onOpenViewer, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
          Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Ver", maxLines = 1)
        }
        OutlinedButton(onClick = onOpenEditor, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
          Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Editar", maxLines = 1)
        }
        IconButton(onClick = onExportSaf) {
          Icon(Icons.Rounded.FileDownload, contentDescription = "Guardar en dispositivo")
        }
        IconButton(onClick = onShare) {
          Icon(Icons.Rounded.Share, contentDescription = "Compartir PDF")
        }
      }
      Spacer(modifier = Modifier.height(1.dp))
    }
  }
}
