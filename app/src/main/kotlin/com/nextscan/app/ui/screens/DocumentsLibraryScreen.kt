package com.nextscan.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.DocumentRowCard
import com.nextscan.app.ui.components.LibrarySearchBar
import com.nextscan.app.ui.theme.NextScanGlassCard

/**
 * Pantalla principal de Documentos (*Content-First*): cabecera sobria, búsqueda local instantánea
 * y listado limpio con portadas reales y menú contextual.
 */
@Composable
fun DocumentsLibraryScreen(
  documents: List<PdfDocumentEntry>,
  selectedMergeIds: Set<String>,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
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
  var searchQuery by remember { mutableStateOf("") }
  var pendingDelete by remember { mutableStateOf<PdfDocumentEntry?>(null) }

  val filteredDocs =
    remember(documents, searchQuery) {
      val q = searchQuery.trim()
      if (q.isEmpty()) documents else documents.filter { it.displayName.contains(q, ignoreCase = true) }
    }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Documentos",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "${documents.size} ${if (documents.size == 1) "archivo" else "archivos"} • 100 % local",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        IconButton(
          onClick = onImportPdf,
          modifier = Modifier.testTag("btn_importar_pdf"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = "Importar PDF")
        }
      }
    }

    if (documents.isNotEmpty()) {
      LibrarySearchBar(onQueryChange = { searchQuery = it })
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

    if (filteredDocs.isEmpty()) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(24.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(
            Icons.Rounded.FolderCopy,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(38.dp),
          )
          Text(
            text = if (documents.isEmpty()) "Sin documentos todavía" else "Sin resultados para «$searchQuery»",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text =
              if (documents.isEmpty()) {
                "Pulsa «Escanear» o «+» para importar un PDF y trabajar 100 % sin conexión."
              } else {
                "Prueba con otro nombre de documento."
              },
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 88.dp),
      ) {
        gridItems(filteredDocs, key = { it.id }) { entry ->
          DocumentRowCard(
            entry = entry,
            isSelectedForMerge = entry.id in selectedMergeIds,
            mergeModeActive = selectedMergeIds.isNotEmpty(),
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 88.dp),
      ) {
        items(filteredDocs, key = { it.id }) { entry ->
          DocumentRowCard(
            entry = entry,
            isSelectedForMerge = entry.id in selectedMergeIds,
            mergeModeActive = selectedMergeIds.isNotEmpty(),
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
