package com.nextscan.app

import androidx.compose.runtime.Composable
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.ui.components.CreateActionBottomSheet
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.viewmodel.NextScanUiState
import com.nextscan.app.ui.viewmodel.NextScanViewModel

/** Anfitrión de la hoja del punto de entrada unificado «Crear» (Nuevo PDF en blanco, Escáner, Importar). */
@Composable
internal fun RootCreateDocumentDialogsHost(
  showCreateMenu: Boolean,
  selectedFolder: String,
  existingFolders: List<String>,
  onDismissCreateMenu: () -> Unit,
  onStartRichWriter: () -> Unit,
  onStartCameraScan: () -> Unit,
  onImportPdf: () -> Unit,
  onImportPhotos: () -> Unit,
  onConfirmBlankPdf: (BlankPdfCreationSpec) -> Unit,
) {
  if (!showCreateMenu) return
  CreateActionBottomSheet(
    initialFolder = selectedFolder,
    existingFolders = existingFolders,
    onDismiss = onDismissCreateMenu,
    onConfirmBlankPdf = onConfirmBlankPdf,
    onStartCameraScan = onStartCameraScan,
    onImportPdf = onImportPdf,
    onImportPhotos = onImportPhotos,
    onStartRichWriter = onStartRichWriter,
  )
}

/** Contenido de la pestaña Escáner conectado al Modo Lote continuo del ViewModel. */
@Composable
internal fun RootScannerTabContent(
  state: NextScanUiState,
  viewModel: NextScanViewModel,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
  existingFolders: List<String>,
  onImportFromGallery: () -> Unit,
  liveQuadAnalyzer: ((ByteArray, Int, Int) -> DocumentQuadModel?)?,
  isActiveTab: Boolean = true,
  isTransitionSettled: Boolean = true,
) {
  ScannerScreen(
    scannedPages = state.scannedPages,
    activeFilter = state.activeFilter,
    exportProfile = state.exportProfile,
    opticalAdvice = state.opticalAdvice,
    isBusy = state.isBusy,
    thumbnailLoader = thumbnailLoader,
    isWideLayout = isWideLayout,
    batchModeEnabled = state.batchModeEnabled,
    pendingBatchCaptures = state.pendingBatchCaptures,
    retakingPageId = state.retakingPageId,
    batchDocName = state.batchDocumentName,
    batchTargetFolder = state.batchTargetFolder,
    existingFolders = existingFolders,
    bookModeEnabled = state.bookModeEnabled,
    autoCaptureEnabled = state.autoCaptureEnabled,
    onBack = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
    onSelectFilter = { mode -> viewModel.updateScanConfig(filter = mode) },
    onSelectExportProfile = { prof -> viewModel.updateScanConfig(exportProfile = prof) },
    onBatchDocNameChange = { name -> viewModel.updateScanConfig(batchDocName = name) },
    onSelectBatchFolder = { folder -> viewModel.updateScanConfig(batchFolder = folder) },
    onToggleBatchMode = { viewModel.updateScanConfig(batchMode = !state.batchModeEnabled) },
    onToggleBookMode = { viewModel.updateScanConfig(bookMode = !state.bookModeEnabled) },
    onToggleAutoCapture = { viewModel.updateScanConfig(autoCapture = !state.autoCaptureEnabled) },
    onBatchAction = viewModel::performBatchAction,
    onCapturedImageBytes = { bytes -> viewModel.addImageBytesToScanBatch(bytes) },
    onImportFromGallery = onImportFromGallery,
    onReprocessPage = viewModel::reprocessScannedPage,
    onMovePage = viewModel::moveScannedPage,
    onRemovePage = viewModel::removeScannedPage,
    onExportPdf = { name, idCard -> viewModel.exportScanBatchToPdf(name, idCard) },
    onCameraError = { err -> viewModel.reportNotice(err, isError = true) },
    embedSearchableOcr = state.embedSearchableOcrOnBatch,
    onToggleEmbedSearchableOcr = { enabled -> viewModel.updateScanConfig(embedSearchableOcr = enabled) },
    liveQuadAnalyzer = liveQuadAnalyzer,
    isActiveTab = isActiveTab,
    isTransitionSettled = isTransitionSettled,
  )
}
