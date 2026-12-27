package com.nextscan.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.BuildConfig
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.ChangelogHistoryDialog
import com.nextscan.app.ui.components.DocumentRowCard
import com.nextscan.app.ui.components.LibraryFilterAndSortBar
import com.nextscan.app.ui.components.LibrarySearchBar
import com.nextscan.app.ui.components.MoveToFolderDialog
import com.nextscan.app.ui.components.RenameDocumentDialog
import com.nextscan.app.ui.theme.NextScanGlassCard

/**
 * Pantalla principal de Documentos (*Content-First*): cabecera sobria con candado biométrico,
 * respaldo ZIP local e importación, búsqueda, carpetas locales, ordenación y portadas reales.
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
  selectedFolder: String = "",
  sortOrder: DocumentSortOrder = DocumentSortOrder.RECIENTES,
  biometricLockEnabled: Boolean = false,
  onSelectFolder: (String) -> Unit = {},
  onSelectSortOrder: (DocumentSortOrder) -> Unit = {},
  onRenameDocument: (PdfDocumentEntry, String) -> Unit = { _, _ -> },
  onMoveDocumentToFolder: (PdfDocumentEntry, String) -> Unit = { _, _ -> },
  onCompressDocument: (PdfDocumentEntry) -> Unit = {},
  onExportZipBackup: () -> Unit = {},
  onToggleBiometricLock: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var showChangelog by remember { mutableStateOf(false) }
  var pendingDelete by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  var pendingRename by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  var pendingFolder by remember { mutableStateOf<PdfDocumentEntry?>(null) }

  val availableFolders =
    remember(documents) {
      (DEFAULT_DOCUMENT_FOLDERS + documents.map { it.folder }.filter { it.isNotBlank() }).distinct()
    }

  val filteredDocs =
    remember(documents, searchQuery, selectedFolder, sortOrder) {
      val q = searchQuery.trim()
      val base =
        documents.filter { doc ->
          val folderOk = selectedFolder.isBlank() || doc.folder.equals(selectedFolder, ignoreCase = true)
          val queryOk = q.isEmpty() || doc.displayName.contains(q, ignoreCase = true)
          folderOk && queryOk
        }
      when (sortOrder) {
        DocumentSortOrder.RECIENTES -> base.sortedByDescending { it.updatedAtMs }
        DocumentSortOrder.NOMBRE_AZ -> base.sortedBy { it.displayName.lowercase() }
        DocumentSortOrder.PESO -> base.sortedByDescending { it.sizeBytes }
      }
    }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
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
          color = MaterialTheme.colorScheme.onBackground,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = if (documents.isEmpty()) "Sin archivos" else "${documents.size} ${if (documents.size == 1) "archivo" else "archivos"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            modifier =
              Modifier
                .clip(RoundedCornerShape(50))
                .clickable { showChangelog = true }
                .testTag("btn_ver_changelog"),
          ) {
            Text(
              text = "v${BuildConfig.VERSION_NAME} • Cambios",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onToggleBiometricLock, modifier = Modifier.testTag("btn_candado_biometrico")) {
          Icon(
            imageVector = if (biometricLockEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            contentDescription = if (biometricLockEnabled) "Desactivar bloqueo biométrico" else "Activar bloqueo biométrico",
            tint = if (biometricLockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (documents.isNotEmpty()) {
          IconButton(onClick = onExportZipBackup, modifier = Modifier.testTag("btn_respaldo_zip")) {
            Icon(
              Icons.Rounded.FolderZip,
              contentDescription = "Exportar respaldo local ZIP",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          IconButton(onClick = onImportPdf, modifier = Modifier.testTag("btn_importar_pdf")) {
            Icon(Icons.Rounded.Add, contentDescription = "Importar PDF")
          }
        }
      }
    }

    if (documents.isNotEmpty()) {
      LibrarySearchBar(onQueryChange = { searchQuery = it })
      LibraryFilterAndSortBar(
        selectedFolder = selectedFolder,
        sortOrder = sortOrder,
        onSelectFolder = onSelectFolder,
        onSelectSortOrder = onSelectSortOrder,
        availableFolders = availableFolders,
      )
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
          Icon(Icons.Rounded.FolderCopy, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
          Text(
            text =
              when {
                documents.isEmpty() -> "Sin documentos todavía"
                selectedFolder.isNotBlank() && searchQuery.isBlank() -> "Sin archivos en «$selectedFolder»"
                else -> "Sin resultados para «$searchQuery»"
              },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text =
              if (documents.isEmpty()) {
                "Pulsa «Escanear» o «+» para importar un PDF y trabajar 100 % sin conexión."
              } else {
                "Prueba otra carpeta o cambia el criterio de búsqueda."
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
            onRequestRename = { pendingRename = entry },
            onRequestMoveFolder = { pendingFolder = entry },
            onCompressPdf = { onCompressDocument(entry) },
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
            onRequestRename = { pendingRename = entry },
            onRequestMoveFolder = { pendingFolder = entry },
            onCompressPdf = { onCompressDocument(entry) },
            modifier = Modifier.animateItem(),
          )
        }
      }
    }
  }

  if (showChangelog) {
    ChangelogHistoryDialog(onDismiss = { showChangelog = false })
  }

  pendingDelete?.let { doc ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Eliminar documento") },
      text = { Text("¿Deseas borrar «${doc.displayName}» de la biblioteca local?") },
      confirmButton = {
        TextButton(onClick = { pendingDelete = null; onDelete(doc) }) {
          Text("Eliminar", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") } },
    )
  }

  pendingRename?.let { doc ->
    RenameDocumentDialog(
      document = doc,
      onDismiss = { pendingRename = null },
      onConfirm = { newName ->
        pendingRename = null
        onRenameDocument(doc, newName)
      },
    )
  }

  pendingFolder?.let { doc ->
    MoveToFolderDialog(
      document = doc,
      onDismiss = { pendingFolder = null },
      onSelectFolder = { folder ->
        pendingFolder = null
        onMoveDocumentToFolder(doc, folder)
      },
      availableFolders = availableFolders,
    )
  }
}
