package com.nextscan.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.IndexedDocumentText
import com.nextscan.app.data.storage.RecoverableDraftInfo
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.LIBRARY_FILTER_PINNED
import com.nextscan.app.domain.model.LIBRARY_FILTER_RECENT
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.TrashedDocumentEntry
import com.nextscan.app.ui.components.AppUpdateCheckDialog
import com.nextscan.app.ui.components.BatchDeleteConfirmDialog
import com.nextscan.app.ui.components.BatchMoveToFolderDialog
import com.nextscan.app.ui.components.ChangelogHistoryDialog
import com.nextscan.app.ui.components.DocumentRowCard
import com.nextscan.app.ui.components.DocumentsEmptyStateCard
import com.nextscan.app.ui.components.DocumentsLibraryTopHeader
import com.nextscan.app.ui.components.LibraryBatchSelectionBar
import com.nextscan.app.ui.components.LibraryFilterAndSortBar
import com.nextscan.app.ui.components.LibrarySearchBar
import com.nextscan.app.ui.components.MoveToFolderDialog
import com.nextscan.app.ui.components.RecoverableDraftBanner
import com.nextscan.app.ui.components.RenameDocumentDialog
import com.nextscan.app.ui.components.TrashBottomSheet
import com.nextscan.app.ui.components.VaultToolsBottomSheet
import com.nextscan.app.ui.components.VisualEffectsBottomSheet
import com.nextscan.app.ui.components.filterAndSortLibraryDocuments
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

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
  recoverableDraft: RecoverableDraftInfo? = null,
  onResumeRecoverableDraft: () -> Unit = {},
  onDiscardRecoverableDraft: () -> Unit = {},
  onOpenConverterForDoc: (PdfDocumentEntry) -> Unit = {},
  onMakeDocumentSearchableOcr: (PdfDocumentEntry) -> Unit = {},
  onProtectDocumentWithPassword: (PdfDocumentEntry) -> Unit = {},
  appLanguageSummary: String = "Español",
  ocrLanguagesSummary: String = "Español (spa)",
  onOpenLanguagePickerFromSettings: (() -> Unit)? = null,
  onOpenOcrLanguagesFromSettings: (() -> Unit)? = null,
  onTogglePinDocument: (PdfDocumentEntry) -> Unit = {},
  onSelectAllVisible: (Set<String>) -> Unit = {},
  onClearBatchSelection: () -> Unit = {},
  onShareSelected: (List<PdfDocumentEntry>) -> Unit = {},
  onMoveSelectedToFolder: (Set<String>, String) -> Unit = { _, _ -> },
  onExportSelectedToDownloads: (List<PdfDocumentEntry>) -> Unit = {},
  onDeleteSelected: (Set<String>) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val strings = nextScanStrings()
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var showChangelog by remember { mutableStateOf(false) }
  var showUpdateDialog by remember { mutableStateOf(false) }
  var showAppearanceSheet by remember { mutableStateOf(false) }
  var showVaultToolsSheet by remember { mutableStateOf(false) }
  var showTrashSheet by remember { mutableStateOf(false) }
  var showBatchMoveDialog by remember { mutableStateOf(false) }
  var showBatchDeleteDialog by remember { mutableStateOf(false) }
  var pendingDelete by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  var pendingRename by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  var pendingFolder by remember { mutableStateOf<PdfDocumentEntry?>(null) }

  val availableFolders = remember(documents) { (DEFAULT_DOCUMENT_FOLDERS + documents.map { it.folder }.filter { it.isNotBlank() }).distinct() }
  val pinnedCount = remember(documents) { documents.count { it.isPinned } }

  LaunchedEffect(selectedFolder, availableFolders) {
    val isVirtual = selectedFolder == LIBRARY_FILTER_RECENT || selectedFolder == LIBRARY_FILTER_PINNED
    if (selectedFolder.isNotBlank() && !isVirtual && availableFolders.none { it.equals(selectedFolder, ignoreCase = true) }) {
      onSelectFolder("")
    }
  }

  val indexedDocIds = remember(documents, ocrIndex) {
    documents.filter { ocrIndex[it.id]?.fingerprint == VaultOcrIndexStore.fingerprintFor(it) }.mapTo(HashSet()) { it.id }
  }
  val ocrMatches = remember(documents, searchQuery, ocrIndex) { VaultOcrIndexStore.searchMatches(searchQuery, documents, ocrIndex) }
  val filteredDocs = remember(documents, searchQuery, selectedFolder, sortOrder, ocrMatches) {
    filterAndSortLibraryDocuments(documents, searchQuery, selectedFolder, sortOrder, ocrMatches)
  }
  val selectedDocs = remember(documents, selectedMergeIds) { documents.filter { it.id in selectedMergeIds } }
  val allVisibleSelected = remember(filteredDocs, selectedMergeIds) { filteredDocs.isNotEmpty() && filteredDocs.all { it.id in selectedMergeIds } }

  val glassTier = LocalGlassTier.current
  val activeLibraryHaze = if (glassTier == GlassTier.REAL) rememberHazeState(blurEnabled = true) else null
  var headerHeightPx by remember { mutableIntStateOf(0) }
  val headerTopPadding = with(LocalDensity.current) { headerHeightPx.toDp() }.coerceAtLeast(80.dp) + 8.dp
  val headerShape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)

  Box(modifier = modifier.fillMaxSize()) {
    val contentHazeModifier = if (activeLibraryHaze != null) Modifier.hazeSource(state = activeLibraryHaze) else Modifier
    if (filteredDocs.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().then(contentHazeModifier).padding(top = headerTopPadding, start = 16.dp, end = 16.dp)) {
        DocumentsEmptyStateCard(
          hasAnyDocuments = documents.isNotEmpty(),
          selectedFolder = selectedFolder,
          searchQuery = searchQuery,
        )
      }
    } else if (isWideLayout) {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 300.dp),
        modifier = Modifier.fillMaxSize().then(contentHazeModifier).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = headerTopPadding, bottom = 88.dp),
      ) {
        gridItems(filteredDocs, key = { it.id }) { entry ->
          val match = ocrMatches[entry.id]
          DocumentRowCard(
            entry = entry, isSelectedForMerge = entry.id in selectedMergeIds, mergeModeActive = selectedMergeIds.isNotEmpty(),
            thumbnailLoader = thumbnailLoader, onToggleMerge = { onToggleMerge(entry.id) },
            onOpenViewer = { onOpenViewerAtPage(entry, match?.pageIndex0Based ?: 0) }, onOpenEditor = { onOpenEditor(entry) },
            onExportSaf = { onExportSaf(entry) }, onShare = { onShare(entry) }, onRequestDelete = { pendingDelete = entry },
            onRequestRename = { pendingRename = entry }, onRequestMoveFolder = { pendingFolder = entry },
            onCompressPdf = { onCompressDocument(entry) }, onIndexOcr = { onIndexDocumentOcr(entry) },
            onOpenConverter = { onOpenConverterForDoc(entry) }, onMakeSearchableOcr = { onMakeDocumentSearchableOcr(entry) },
            onProtectWithPassword = { onProtectDocumentWithPassword(entry) }, onTogglePin = { onTogglePinDocument(entry) },
            isOcrIndexed = entry.id in indexedDocIds, ocrMatch = match, modifier = Modifier.animateItem(),
          )
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize().then(contentHazeModifier).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = headerTopPadding, bottom = 88.dp),
      ) {
        items(filteredDocs, key = { it.id }) { entry ->
          val match = ocrMatches[entry.id]
          DocumentRowCard(
            entry = entry, isSelectedForMerge = entry.id in selectedMergeIds, mergeModeActive = selectedMergeIds.isNotEmpty(),
            thumbnailLoader = thumbnailLoader, onToggleMerge = { onToggleMerge(entry.id) },
            onOpenViewer = { onOpenViewerAtPage(entry, match?.pageIndex0Based ?: 0) }, onOpenEditor = { onOpenEditor(entry) },
            onExportSaf = { onExportSaf(entry) }, onShare = { onShare(entry) }, onRequestDelete = { pendingDelete = entry },
            onRequestRename = { pendingRename = entry }, onRequestMoveFolder = { pendingFolder = entry },
            onCompressPdf = { onCompressDocument(entry) }, onIndexOcr = { onIndexDocumentOcr(entry) },
            onOpenConverter = { onOpenConverterForDoc(entry) }, onMakeSearchableOcr = { onMakeDocumentSearchableOcr(entry) },
            onProtectWithPassword = { onProtectDocumentWithPassword(entry) }, onTogglePin = { onTogglePinDocument(entry) },
            isOcrIndexed = entry.id in indexedDocIds, ocrMatch = match, modifier = Modifier.animateItem(),
          )
        }
      }
    }

    // Cabecera flotante «Cristal Vivo»: capa de vidrio aislada detrás de los controles interactivos
    Box(
      modifier =
        Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .onSizeChanged { headerHeightPx = it.height }
          .testTag("cabecera_cristal_biblioteca"),
    ) {
      Box(
        modifier =
          Modifier
            .matchParentSize()
            .then(
              if (glassTier == GlassTier.FLAT) Modifier.background(MaterialTheme.colorScheme.background, headerShape)
              else Modifier.nextScanGlass(shape = headerShape, hazeState = activeLibraryHaze),
            ),
      )
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DocumentsLibraryTopHeader(
          documentCount = documents.size, trashedCount = trashedDocuments.size, biometricLockEnabled = biometricLockEnabled,
          onToggleBiometricLock = onToggleBiometricLock, onOpenVaultTools = { showVaultToolsSheet = true },
          onOpenSettings = { showAppearanceSheet = true },
          onOpenTrash = { showTrashSheet = true },
        )
        if (recoverableDraft != null) {
          RecoverableDraftBanner(
            draftInfo = recoverableDraft, onResumeDraft = onResumeRecoverableDraft, onDiscardDraft = onDiscardRecoverableDraft,
          )
        }
        if (documents.isNotEmpty()) {
          LibrarySearchBar(onQueryChange = { searchQuery = it })
          LibraryFilterAndSortBar(
            selectedFolder = selectedFolder, sortOrder = sortOrder, pinnedCount = pinnedCount,
            onSelectFolder = onSelectFolder, onSelectSortOrder = onSelectSortOrder, availableFolders = availableFolders,
          )
        }
        if (selectedMergeIds.isNotEmpty()) {
          LibraryBatchSelectionBar(
            selectedCount = selectedMergeIds.size, allVisibleSelected = allVisibleSelected,
            onToggleSelectAll = { if (allVisibleSelected) onClearBatchSelection() else onSelectAllVisible(filteredDocs.mapTo(LinkedHashSet()) { it.id }) },
            onClearSelection = onClearBatchSelection, onShareSelected = { onShareSelected(selectedDocs) },
            onMoveSelected = { showBatchMoveDialog = true }, onSaveSelectedToDownloads = { onExportSelectedToDownloads(selectedDocs) },
            onMergeSelected = onMergeSelected, onDeleteSelected = { showBatchDeleteDialog = true },
          )
        }
      }
    }
  }

  if (showChangelog) ChangelogHistoryDialog(onDismiss = { showChangelog = false })
  if (showUpdateDialog) AppUpdateCheckDialog(onDismiss = { showUpdateDialog = false })

  if (showAppearanceSheet) {
    VisualEffectsBottomSheet(
      selectedPreference = glassPreference,
      activeDecision = glassDecision,
      onSelectPreference = onSelectGlassPreference,
      onDismiss = { showAppearanceSheet = false },
      installedFontsSummary = installedFontsSummary,
      onOpenAddFont = onOpenAddFontFromSettings?.let { a ->
        {
          showAppearanceSheet = false
          a()
        }
      },
      appLanguageSummary = appLanguageSummary,
      ocrLanguagesSummary = ocrLanguagesSummary,
      onOpenLanguagePicker = onOpenLanguagePickerFromSettings?.let { a ->
        {
          showAppearanceSheet = false
          a()
        }
      },
      onOpenOcrLanguagesManager = onOpenOcrLanguagesFromSettings?.let { a ->
        {
          showAppearanceSheet = false
          a()
        }
      },
      onOpenChangelog = { showChangelog = true },
      onCheckUpdates = { showUpdateDialog = true },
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
      title = { Text(strings.tr("Mover a la papelera", "Move to trash")) },
      text = {
        Text(
          strings.tr(
            "«${doc.displayName}» permanecerá en la papelera 30 días antes de borrarse definitivamente.",
            "\"${doc.displayName}\" will stay in Trash for 30 days before permanent deletion.",
          ),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            pendingDelete = null
            onDelete(doc)
          },
        ) {
          Text(strings.actionMoveToTrash, color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(strings.cancelButton) } },
    )
  }

  pendingRename?.let { doc ->
    RenameDocumentDialog(
      document = doc, onDismiss = { pendingRename = null },
      onConfirm = { newName ->
        pendingRename = null
        onRenameDocument(doc, newName)
      },
    )
  }
  pendingFolder?.let { doc ->
    MoveToFolderDialog(
      document = doc, onDismiss = { pendingFolder = null }, availableFolders = availableFolders,
      onSelectFolder = { folder ->
        pendingFolder = null
        onMoveDocumentToFolder(doc, folder)
      },
    )
  }
  if (showBatchMoveDialog) {
    BatchMoveToFolderDialog(
      selectedCount = selectedMergeIds.size, onDismiss = { showBatchMoveDialog = false }, availableFolders = availableFolders,
      onSelectFolder = { folder ->
        showBatchMoveDialog = false
        onMoveSelectedToFolder(selectedMergeIds, folder)
      },
    )
  }
  if (showBatchDeleteDialog) {
    BatchDeleteConfirmDialog(
      selectedCount = selectedMergeIds.size, onDismiss = { showBatchDeleteDialog = false },
      onConfirm = {
        showBatchDeleteDialog = false
        onDeleteSelected(selectedMergeIds)
      },
    )
  }
}
