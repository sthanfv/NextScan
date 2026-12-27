package com.nextscan.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.sizeIn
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
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.IndexedDocumentText
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.TrashedDocumentEntry
import com.nextscan.app.ui.components.ChangelogHistoryDialog
import com.nextscan.app.ui.components.DocumentRowCard
import com.nextscan.app.ui.components.DocumentsEmptyStateCard
import com.nextscan.app.ui.components.LibraryFilterAndSortBar
import com.nextscan.app.ui.components.LibraryHeaderStatusPills
import com.nextscan.app.ui.components.LibrarySearchBar
import com.nextscan.app.ui.components.MoveToFolderDialog
import com.nextscan.app.ui.components.RenameDocumentDialog
import com.nextscan.app.ui.components.TrashBottomSheet
import com.nextscan.app.ui.components.VaultToolsBottomSheet
import com.nextscan.app.ui.components.VisualEffectsBottomSheet
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.nextScanGlass

/**
 * Pantalla principal de Documentos (*Content-First*): búsqueda por título y contenido OCR local,
 * carpetas, papelera de 30 días, respaldo ZIP bidireccional, candado biométrico y portadas reales.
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
  onRestoreZipBackup: () -> Unit = {},
  onIndexDocumentOcr: (PdfDocumentEntry) -> Unit = {},
  onIndexPendingOcr: () -> Unit = {},
  trashedDocuments: List<TrashedDocumentEntry> = emptyList(),
  ocrIndex: Map<String, IndexedDocumentText> = emptyMap(),
  onOpenViewerAtPage: (PdfDocumentEntry, Int) -> Unit = { entry, _ -> onOpenViewer(entry) },
  onRestoreFromTrash: (String) -> Unit = {},
  onDeleteTrashedPermanently: (String) -> Unit = {},
  onEmptyTrash: () -> Unit = {},
  onToggleBiometricLock: () -> Unit = {},
  glassPreference: GlassPreference = GlassPreference.AUTO,
  glassDecision: GlassDecision = GlassDecision(GlassTier.FLAT, "Alto contraste sólido activo."),
  onSelectGlassPreference: (GlassPreference) -> Unit = {},
  installedFontsSummary: String = "4 familias métricas de oficina incluidas de fábrica",
  onOpenAddFontFromSettings: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var showChangelog by remember { mutableStateOf(false) }
  var showAppearanceSheet by remember { mutableStateOf(false) }
  var showVaultToolsSheet by remember { mutableStateOf(false) }
  var showTrashSheet by remember { mutableStateOf(false) }
  var pendingDelete by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  var pendingRename by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  var pendingFolder by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  val glassTier = LocalGlassTier.current
  val backdropHazeState = LocalBackdropHazeState.current

  val availableFolders =
    remember(documents) {
      (DEFAULT_DOCUMENT_FOLDERS + documents.map { it.folder }.filter { it.isNotBlank() }).distinct()
    }

  val indexedDocIds =
    remember(documents, ocrIndex) {
      documents
        .filter { doc -> ocrIndex[doc.id]?.fingerprint == VaultOcrIndexStore.fingerprintFor(doc) }
        .mapTo(HashSet()) { it.id }
    }

  val ocrMatches =
    remember(documents, searchQuery, ocrIndex) {
      VaultOcrIndexStore.searchMatches(searchQuery, documents, ocrIndex)
    }

  val filteredDocs =
    remember(documents, searchQuery, selectedFolder, sortOrder, ocrMatches) {
      val normalizedQuery = VaultOcrIndexStore.normalizeForSearch(searchQuery.trim())
      val base =
        documents.filter { doc ->
          val folderOk = selectedFolder.isBlank() || doc.folder.equals(selectedFolder, ignoreCase = true)
          val titleOk =
            normalizedQuery.isEmpty() ||
              VaultOcrIndexStore.normalizeForSearch(doc.displayName).contains(normalizedQuery)
          val contentOk = doc.id in ocrMatches
          folderOk && (titleOk || contentOk)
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
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Documentos",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onToggleBiometricLock, modifier = Modifier.testTag("btn_candado_biometrico")) {
            Icon(
              imageVector = if (biometricLockEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
              contentDescription = if (biometricLockEnabled) "Desactivar bloqueo biométrico" else "Activar bloqueo biométrico",
              tint = if (biometricLockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = { showVaultToolsSheet = true }, modifier = Modifier.testTag("btn_respaldo_zip")) {
            Icon(
              Icons.Rounded.FolderZip,
              contentDescription = "Bóveda, respaldo ZIP, índice OCR y papelera",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = { showAppearanceSheet = true },
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_ajustes_app"),
          ) {
            Icon(
              Icons.Rounded.Settings,
              contentDescription = "Ajustes y acerca de NextScan",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Box(
            modifier =
              if (glassTier == GlassTier.FLAT) {
                Modifier
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.surface, CircleShape)
                  .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
              } else {
                Modifier.nextScanGlass(shape = CircleShape, hazeState = backdropHazeState)
              },
          ) {
            IconButton(onClick = onImportPdf, modifier = Modifier.testTag("btn_importar_pdf")) {
              Icon(Icons.Rounded.Add, contentDescription = "Importar PDF")
            }
          }
        }
      }

      LibraryHeaderStatusPills(
        documentCount = documents.size,
        trashedCount = trashedDocuments.size,
        onOpenTrash = { showTrashSheet = true },
      )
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
      DocumentsEmptyStateCard(
        hasAnyDocuments = documents.isNotEmpty(),
        selectedFolder = selectedFolder,
        searchQuery = searchQuery,
      )
    } else if (isWideLayout) {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 300.dp),
        modifier = Modifier.weight(1f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 88.dp),
      ) {
        gridItems(filteredDocs, key = { it.id }) { entry ->
          val match = ocrMatches[entry.id]
          DocumentRowCard(
            entry = entry,
            isSelectedForMerge = entry.id in selectedMergeIds,
            mergeModeActive = selectedMergeIds.isNotEmpty(),
            thumbnailLoader = thumbnailLoader,
            onToggleMerge = { onToggleMerge(entry.id) },
            onOpenViewer = { onOpenViewerAtPage(entry, match?.pageIndex0Based ?: 0) },
            onOpenEditor = { onOpenEditor(entry) },
            onExportSaf = { onExportSaf(entry) },
            onShare = { onShare(entry) },
            onRequestDelete = { pendingDelete = entry },
            onRequestRename = { pendingRename = entry },
            onRequestMoveFolder = { pendingFolder = entry },
            onCompressPdf = { onCompressDocument(entry) },
            onIndexOcr = { onIndexDocumentOcr(entry) },
            isOcrIndexed = entry.id in indexedDocIds,
            ocrMatch = match,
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
          val match = ocrMatches[entry.id]
          DocumentRowCard(
            entry = entry,
            isSelectedForMerge = entry.id in selectedMergeIds,
            mergeModeActive = selectedMergeIds.isNotEmpty(),
            thumbnailLoader = thumbnailLoader,
            onToggleMerge = { onToggleMerge(entry.id) },
            onOpenViewer = { onOpenViewerAtPage(entry, match?.pageIndex0Based ?: 0) },
            onOpenEditor = { onOpenEditor(entry) },
            onExportSaf = { onExportSaf(entry) },
            onShare = { onShare(entry) },
            onRequestDelete = { pendingDelete = entry },
            onRequestRename = { pendingRename = entry },
            onRequestMoveFolder = { pendingFolder = entry },
            onCompressPdf = { onCompressDocument(entry) },
            onIndexOcr = { onIndexDocumentOcr(entry) },
            isOcrIndexed = entry.id in indexedDocIds,
            ocrMatch = match,
            modifier = Modifier.animateItem(),
          )
        }
      }
    }
  }

  if (showChangelog) ChangelogHistoryDialog(onDismiss = { showChangelog = false })

  if (showAppearanceSheet) {
    VisualEffectsBottomSheet(
      selectedPreference = glassPreference,
      activeDecision = glassDecision,
      onSelectPreference = onSelectGlassPreference,
      onDismiss = { showAppearanceSheet = false },
      installedFontsSummary = installedFontsSummary,
      onOpenAddFont =
        onOpenAddFontFromSettings?.let { action ->
          {
            showAppearanceSheet = false
            action()
          }
        },
      onOpenChangelog = { showChangelog = true },
    )
  }

  if (showVaultToolsSheet) {
    VaultToolsBottomSheet(
      totalDocuments = documents.size,
      indexedDocuments = indexedDocIds.size,
      trashedCount = trashedDocuments.size,
      onExportZipBackup = onExportZipBackup,
      onRestoreZipBackup = onRestoreZipBackup,
      onIndexPendingOcr = onIndexPendingOcr,
      onOpenTrash = { showTrashSheet = true },
      onDismiss = { showVaultToolsSheet = false },
    )
  }

  if (showTrashSheet) {
    TrashBottomSheet(
      trashedDocuments = trashedDocuments,
      onRestore = onRestoreFromTrash,
      onDeletePermanently = onDeleteTrashedPermanently,
      onEmptyTrash = onEmptyTrash,
      onDismiss = { showTrashSheet = false },
    )
  }

  pendingDelete?.let { doc ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Mover a la papelera") },
      text = { Text("«${doc.displayName}» permanecerá en la papelera 30 días antes de borrarse definitivamente.") },
      confirmButton = {
        TextButton(onClick = { pendingDelete = null; onDelete(doc) }) {
          Text("Mover a papelera", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") } },
    )
  }

  pendingRename?.let { doc ->
    RenameDocumentDialog(
      document = doc,
      onDismiss = { pendingRename = null },
      onConfirm = { newName -> pendingRename = null; onRenameDocument(doc, newName) },
    )
  }

  pendingFolder?.let { doc ->
    MoveToFolderDialog(
      document = doc,
      onDismiss = { pendingFolder = null },
      onSelectFolder = { folder -> pendingFolder = null; onMoveDocumentToFolder(doc, folder) },
      availableFolders = availableFolders,
    )
  }
}
