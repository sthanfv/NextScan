package com.nextscan.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.PublicDownloadsExporter
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.ui.components.DevicePdfExplorerSheet
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.viewmodel.DevicePdfExplorerUiState
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanUiState
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Conecta [DocumentsLibraryScreen] con el estado, lanzadores SAF, explorador de PDFs del teléfono,
 * exportación por lote a `Descargas/NextScan` y acciones del [NextScanViewModel].
 */
@Composable
internal fun NextScanLibraryRoute(
  context: Context,
  scope: CoroutineScope,
  state: NextScanUiState,
  viewModel: NextScanViewModel,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
  launchers: RootSystemLaunchers,
  v2Host: V2DialogsController,
  glassPreference: GlassPreference,
  glassDecision: GlassDecision,
  fontsSummary: String,
  appLanguage: AppLanguageOption,
  isEnglish: Boolean,
  pauseBlurDuringTransition: Boolean = false,
  onSelectGlassPreference: (GlassPreference) -> Unit,
  onToggleBiometricLock: () -> Unit,
  onOpenAddFont: () -> Unit,
  onOpenConverter: (PdfDocumentEntry) -> Unit,
  onSharePdf: (PdfDocumentEntry) -> Unit,
  onShareMultiplePdfs: (List<PdfDocumentEntry>) -> Unit,
) {
  var showDevicePdfsSheet by remember { mutableStateOf(false) }

  DocumentsLibraryScreen(
    documents = state.documents,
    selectedMergeIds = state.selectedMergeIds,
    thumbnailLoader = thumbnailLoader,
    isWideLayout = isWideLayout,
    pauseBlurDuringTransition = pauseBlurDuringTransition,
    selectedFolder = state.selectedFolder,
    sortOrder = state.sortOrder,
    biometricLockEnabled = state.biometricLockEnabled,
    onImportPdf = launchers.launchPdfImport,
    onOpenDevicePdfs = {
      viewModel.deviceExplorer?.refreshDevicePdfs()
      showDevicePdfsSheet = true
    },
    onOpenViewer = { entry -> viewModel.openViewer(entry) },
    onOpenEditor = viewModel::openInEditor,
    onToggleMerge = viewModel::toggleMergeSelection,
    onMergeSelected = viewModel::mergeSelectedDocuments,
    onExportSaf = launchers.launchExportPdfSaf,
    onShare = onSharePdf,
    onDelete = viewModel::deleteDocument,
    onSelectFolder = { folder -> viewModel.performLibraryAction(LibraryAction.SelectFolder(folder)) },
    onSelectSortOrder = { order -> viewModel.performLibraryAction(LibraryAction.SelectSortOrder(order)) },
    onRenameDocument = { doc, name -> viewModel.performLibraryAction(LibraryAction.RenameDocument(doc, name)) },
    onMoveDocumentToFolder = { doc, folder -> viewModel.performLibraryAction(LibraryAction.MoveToFolder(doc, folder)) },
    onCompressDocument = { doc -> viewModel.performLibraryAction(LibraryAction.CompressDocument(doc, PdfExportProfile.LIGERA)) },
    onExportZipBackup = {
      val zipName = "NextScan_Respaldo_${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())}.zip"
      launchers.launchExportZipSaf(zipName)
    },
    onRestoreZipBackup = launchers.launchRestoreZipSaf,
    onIndexDocumentOcr = { doc -> viewModel.performLibraryAction(LibraryAction.IndexDocumentOcr(doc)) },
    onIndexPendingOcr = { viewModel.performLibraryAction(LibraryAction.IndexPendingOcr) },
    trashedDocuments = state.trashedDocuments,
    ocrIndex = state.ocrIndex,
    onOpenViewerAtPage = { entry, page0 -> viewModel.openViewer(entry, initialPageIndex = page0) },
    onRestoreFromTrash = { id -> viewModel.performLibraryAction(LibraryAction.RestoreFromTrash(id)) },
    onDeleteTrashedPermanently = { id -> viewModel.performLibraryAction(LibraryAction.DeleteTrashedPermanently(id)) },
    onEmptyTrash = { viewModel.performLibraryAction(LibraryAction.EmptyTrash) },
    onToggleBiometricLock = onToggleBiometricLock,
    glassPreference = glassPreference,
    glassDecision = glassDecision,
    onSelectGlassPreference = onSelectGlassPreference,
    installedFontsSummary = fontsSummary,
    onOpenAddFontFromSettings = onOpenAddFont,
    recoverableDraft = state.recoverableDraft,
    onResumeRecoverableDraft = { viewModel.performLibraryAction(LibraryAction.ResumeRecoverableDraft) },
    onDiscardRecoverableDraft = { viewModel.performLibraryAction(LibraryAction.DiscardRecoverableDraft) },
    onOpenConverterForDoc = onOpenConverter,
    onMakeDocumentSearchableOcr = { doc -> viewModel.performLibraryAction(LibraryAction.MakeDocumentSearchableOcr(doc)) },
    onProtectDocumentWithPassword = v2Host.openProtectPdf,
    appLanguageSummary = if (isEnglish) appLanguage.labelEn else appLanguage.labelEs,
    ocrLanguagesSummary = v2Host.ocrLanguagesSummary,
    onOpenLanguagePickerFromSettings = v2Host.openLanguagePicker,
    onOpenOcrLanguagesFromSettings = v2Host.openOcrLanguagesManager,
    onTogglePinDocument = { doc -> viewModel.performLibraryAction(LibraryAction.TogglePinDocument(doc)) },
    onSelectAllVisible = { ids -> viewModel.performLibraryAction(LibraryAction.SelectAllVisible(ids)) },
    onClearBatchSelection = { viewModel.performLibraryAction(LibraryAction.ClearBatchSelection) },
    onShareSelected = onShareMultiplePdfs,
    onMoveSelectedToFolder = { ids, folder -> viewModel.performLibraryAction(LibraryAction.MoveSelectedToFolder(ids, folder)) },
    onExportSelectedToDownloads = { docs ->
      scope.launch {
        PublicDownloadsExporter.saveMultiplePdfsToDownloads(context, docs).fold(
          onSuccess = { n ->
            val msg = if (n == 1) "1 copia guardada en Descargas/NextScan." else "$n copias guardadas en Descargas/NextScan."
            viewModel.reportNotice(msg, isError = false)
          },
          onFailure = { e ->
            viewModel.reportNotice(e.message ?: "No se pudieron guardar las copias en Descargas.", isError = true)
          },
        )
      }
    },
    onDeleteSelected = { ids -> viewModel.performLibraryAction(LibraryAction.DeleteSelectedToTrash(ids)) },
    onOpenAdvancedToolsForDoc = { doc -> viewModel.phase2Toolkit?.openToolkit(doc) },
    onMergeWithOutlines = { docs -> viewModel.phase2Toolkit?.mergeWithOutlines(docs) },
  )

  if (showDevicePdfsSheet) {
    val explorer = viewModel.deviceExplorer
    val explorerState = explorer?.explorerState?.collectAsStateWithLifecycle()?.value ?: DevicePdfExplorerUiState()
    DevicePdfExplorerSheet(
      devicePdfs = explorerState.devicePdfs,
      linkedFolders = explorerState.linkedFolders,
      isLoading = explorerState.isLoading,
      onConnectFolder = launchers.launchLinkPdfFolder,
      onUnlinkFolder = { uri -> explorer?.unlinkSafFolder(uri) },
      onRefresh = { explorer?.refreshDevicePdfs() },
      onOpenQuickView = { entry ->
        val uri = Uri.parse(entry.uriString)
        explorer?.openExternalPdfQuickView(uri) ?: viewModel.importExternalPdfUris(listOf(uri), openInViewer = true)
      },
      onImportToVault = { entry -> viewModel.importExternalPdfUris(listOf(Uri.parse(entry.uriString)), openInViewer = false) },
      onDismiss = { showDevicePdfsSheet = false },
    )
  }
}
