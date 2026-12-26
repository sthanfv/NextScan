package com.nextscan.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.pdf.PdfExportAndPrintHelper
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.ui.components.OcrResultDialog
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.screens.PdfEditorScreen
import com.nextscan.app.ui.screens.PdfViewerDialog
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.theme.NextScanLiquidBackdrop
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Raíz de interfaz adaptable de NextScan: coordina lanzadores SAF/PhotoPicker, respaldo ZIP,
 * navegación móvil/tablet, Visor PDF HD, Editor con Undo/Redo, OCR local y Escáner en vivo.
 */
@Composable
fun NextScanRootScreen(
  viewModel: NextScanViewModel,
  onSharePdf: (PdfDocumentEntry) -> Unit,
  thumbnailLoader: PdfThumbnailLoader = remember { PdfThumbnailLoader() },
  processingScheduler: ProcessingScheduler? = null,
  liveQuadAnalyzer: ((ByteArray, Int, Int) -> DocumentQuadModel?)? = null,
  onToggleBiometricLock: () -> Unit = {},
  onSystemPickerLaunching: () -> Unit = {},
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var pendingExportDoc by remember { mutableStateOf<PdfDocumentEntry?>(null) }

  BackHandler(enabled = state.selectedTab != NextScanTab.DOCUMENTOS) {
    viewModel.selectTab(NextScanTab.DOCUMENTOS)
  }

  val importPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
    if (uris.isNotEmpty()) viewModel.importExternalPdfUris(uris, openInViewer = false)
  }
  val importPdfSingleFallbackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.importExternalPdfUris(listOf(uri), openInViewer = false)
  }
  val importPdfGetContentFallback = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) viewModel.importExternalPdfUris(listOf(uri), openInViewer = false)
  }
  val appendPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.performEditorTool(PdfEditorToolAction.AppendExternalPdf(uri))
  }
  val importImageLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.PickMultipleVisualMedia(DocumentSecurityValidator.MAX_IMPORT_IMAGE_BATCH),
  ) { uris -> if (uris.isNotEmpty()) viewModel.importImageUris(uris) }
  val importImageFallbackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) viewModel.importImageUris(listOf(uri))
  }
  val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
    val doc = pendingExportDoc; pendingExportDoc = null
    if (destUri != null && doc != null) viewModel.exportDocumentToSaf(doc, destUri)
  }
  val exportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { destUri ->
    if (destUri != null) viewModel.performLibraryAction(LibraryAction.ExportZipBackup(destUri))
  }
  val safeLaunchPdfImport: () -> Unit = {
    onSystemPickerLaunching()
    runCatching { importPdfLauncher.launch(arrayOf("application/pdf")) }
      .recoverCatching { importPdfSingleFallbackLauncher.launch(arrayOf("application/pdf")) }
      .recoverCatching { importPdfGetContentFallback.launch("application/pdf") }
      .onFailure { viewModel.reportNotice("No se encontró un selector de archivos PDF en tu teléfono.", isError = true) }
  }
  val safeLaunchImageImport: () -> Unit = {
    onSystemPickerLaunching()
    runCatching { importImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
      .recoverCatching { importImageFallbackLauncher.launch("image/*") }
      .onFailure { viewModel.reportNotice("No se pudo abrir la galería en tu teléfono.", isError = true) }
  }

  val exportToGallery: (PdfDocumentEntry, Int?) -> Unit = { doc, page0 ->
    scope.launch {
      PdfExportAndPrintHelper.exportPdfPagesToGallery(context, doc, page0, processingScheduler).fold(
        onSuccess = { count ->
          val msg = if (count == 1) "Imagen guardada en tu Galería (carpeta NextScan)." else "$count imágenes guardadas en tu Galería."
          viewModel.reportNotice(msg, isError = false)
        },
        onFailure = { err -> viewModel.reportNotice(err.message ?: "No se pudieron guardar las imágenes en la Galería.", isError = true) },
      )
    }
  }

  val printDocument: (PdfDocumentEntry) -> Unit = { doc ->
    PdfExportAndPrintHelper.printPdfDocument(context, doc).onFailure { err ->
      viewModel.reportNotice(err.message ?: "No se pudo iniciar la impresión.", isError = true)
    }
  }

  LaunchedEffect(state.statusMessage, state.errorMessage) {
    val msg = state.errorMessage ?: state.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
      viewModel.clearNotifications()
    }
  }

  NextScanLiquidBackdrop {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val isWideLayout = maxWidth >= 600.dp
      val isFullScreenCamera = state.selectedTab == NextScanTab.ESCANEAR && !isWideLayout

      Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = if (isFullScreenCamera) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        floatingActionButton = {
          if (state.selectedTab == NextScanTab.DOCUMENTOS) {
            ExtendedFloatingActionButton(
              onClick = { viewModel.selectTab(NextScanTab.ESCANEAR) },
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
              shape = RoundedCornerShape(50),
              icon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) },
              text = { Text("Escanear", fontWeight = FontWeight.SemiBold) },
              modifier = Modifier.testTag("btn_nuevo_escaneo"),
            )
          }
        },
        snackbarHost = {
          SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.padding(bottom = if (state.selectedTab == NextScanTab.EDITOR_PDF) 78.dp else 0.dp),
          )
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (isWideLayout) {
            NavigationRail(containerColor = Color.Transparent, modifier = Modifier.fillMaxHeight().padding(top = 8.dp)) {
              NavigationRailItem(
                selected = state.selectedTab == NextScanTab.DOCUMENTOS,
                onClick = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
                icon = { Icon(Icons.Rounded.FolderCopy, contentDescription = null) },
                label = { Text("Documentos") },
              )
              NavigationRailItem(
                selected = state.selectedTab == NextScanTab.ESCANEAR,
                onClick = { viewModel.selectTab(NextScanTab.ESCANEAR) },
                icon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) },
                label = { Text("Escanear") },
              )
              if (state.editorDocument != null) {
                NavigationRailItem(
                  selected = state.selectedTab == NextScanTab.EDITOR_PDF,
                  onClick = { viewModel.selectTab(NextScanTab.EDITOR_PDF) },
                  icon = { Icon(Icons.Rounded.EditNote, contentDescription = null) },
                  label = { Text("Editor") },
                )
              }
            }
          }

          Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Column(
              modifier = Modifier.fillMaxSize().then(if (isWideLayout) Modifier.widthIn(max = 1120.dp) else Modifier),
            ) {
              if (state.isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (state.busyMessage.isNotBlank()) {
                  Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                      text = state.busyMessage,
                      style = MaterialTheme.typography.labelMedium,
                      modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                  }
                }
              }

              AnimatedContent(
                targetState = state.selectedTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "transicion_pantallas",
                modifier = Modifier.weight(1f).fillMaxWidth(),
              ) { tab ->
                when (tab) {
                  NextScanTab.DOCUMENTOS ->
                    DocumentsLibraryScreen(
                      documents = state.documents,
                      selectedMergeIds = state.selectedMergeIds,
                      thumbnailLoader = thumbnailLoader,
                      isWideLayout = isWideLayout,
                      selectedFolder = state.selectedFolder,
                      sortOrder = state.sortOrder,
                      biometricLockEnabled = state.biometricLockEnabled,
                      onImportPdf = safeLaunchPdfImport,
                      onOpenViewer = { entry -> viewModel.openViewer(entry) },
                      onOpenEditor = viewModel::openInEditor,
                      onToggleMerge = viewModel::toggleMergeSelection,
                      onMergeSelected = viewModel::mergeSelectedDocuments,
                      onExportSaf = { entry ->
                        pendingExportDoc = entry
                        onSystemPickerLaunching()
                        runCatching { exportPdfLauncher.launch("${entry.displayName}.pdf") }
                          .onFailure {
                            pendingExportDoc = null
                            viewModel.reportNotice("No se pudo abrir el selector para guardar el PDF.", isError = true)
                          }
                      },
                      onShare = onSharePdf,
                      onDelete = viewModel::deleteDocument,
                      onSelectFolder = { folder -> viewModel.performLibraryAction(LibraryAction.SelectFolder(folder)) },
                      onSelectSortOrder = { order -> viewModel.performLibraryAction(LibraryAction.SelectSortOrder(order)) },
                      onRenameDocument = { doc, name -> viewModel.performLibraryAction(LibraryAction.RenameDocument(doc, name)) },
                      onMoveDocumentToFolder = { doc, folder -> viewModel.performLibraryAction(LibraryAction.MoveToFolder(doc, folder)) },
                      onCompressDocument = { doc ->
                        viewModel.performLibraryAction(LibraryAction.CompressDocument(doc, PdfExportProfile.LIGERA))
                      },
                      onExportZipBackup = {
                        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                        onSystemPickerLaunching()
                        runCatching { exportZipLauncher.launch("NextScan_Respaldo_$stamp.zip") }
                          .onFailure {
                            viewModel.reportNotice("No se pudo abrir el selector para guardar el respaldo ZIP.", isError = true)
                          }
                      },
                      onToggleBiometricLock = onToggleBiometricLock,
                    )
                  NextScanTab.ESCANEAR ->
                    ScannerScreen(
                      scannedPages = state.scannedPages,
                      activeFilter = state.activeFilter,
                      exportProfile = state.exportProfile,
                      opticalAdvice = state.opticalAdvice,
                      isBusy = state.isBusy,
                      thumbnailLoader = thumbnailLoader,
                      isWideLayout = isWideLayout,
                      bookModeEnabled = state.bookModeEnabled,
                      autoCaptureEnabled = state.autoCaptureEnabled,
                      onBack = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
                      onSelectFilter = { mode -> viewModel.updateScanConfig(filter = mode) },
                      onSelectExportProfile = { prof -> viewModel.updateScanConfig(exportProfile = prof) },
                      onToggleBookMode = { viewModel.updateScanConfig(bookMode = !state.bookModeEnabled) },
                      onToggleAutoCapture = { viewModel.updateScanConfig(autoCapture = !state.autoCaptureEnabled) },
                      onCapturedImageBytes = { bytes -> viewModel.addImageBytesToScanBatch(bytes) },
                      onImportFromGallery = safeLaunchImageImport,
                      onReprocessPage = viewModel::reprocessScannedPage,
                      onMovePage = viewModel::moveScannedPage,
                      onRemovePage = viewModel::removeScannedPage,
                      onExportPdf = viewModel::exportScanBatchToPdf,
                      onCameraError = { err -> viewModel.reportNotice(err, isError = true) },
                      liveQuadAnalyzer = liveQuadAnalyzer,
                    )
                  NextScanTab.EDITOR_PDF ->
                    PdfEditorScreen(
                      document = state.editorDocument,
                      pages = state.editorPages,
                      isBusy = state.isBusy,
                      hasScannedBatch = state.scannedPages.isNotEmpty(),
                      savedSignaturePng = state.savedSignature?.bytes,
                      thumbnailLoader = thumbnailLoader,
                      isWideLayout = isWideLayout,
                      canUndo = state.canUndoEditor,
                      canRedo = state.canRedoEditor,
                      onGoToLibrary = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
                      onOpenPageInViewer = { pageIdx, extraRot ->
                        state.editorDocument?.let { doc ->
                          viewModel.openViewer(doc, initialPageIndex = pageIdx, previewExtraRotationDeg = extraRot)
                        }
                      },
                      onMovePage = viewModel::moveEditorPage,
                      onRotatePage = viewModel::rotateEditorPage,
                      onDuplicatePage = { uid -> viewModel.performEditorTool(PdfEditorToolAction.DuplicatePage(uid)) },
                      onRemovePage = viewModel::removeEditorPage,
                      onSaveEdited = viewModel::saveEditedPdf,
                      onExtractRange = { from, to -> viewModel.performEditorTool(PdfEditorToolAction.ExtractRange(from, to)) },
                      onAppendExternalPdf = {
                        onSystemPickerLaunching()
                        runCatching { appendPdfLauncher.launch(arrayOf("application/pdf")) }
                          .onFailure {
                            viewModel.reportNotice("No se pudo abrir el selector para añadir páginas PDF.", isError = true)
                          }
                      },
                      onAppendScanBatch = { viewModel.performEditorTool(PdfEditorToolAction.AppendScanBatch) },
                      onStampSignature = { pngBytes, placement ->
                        viewModel.performEditorTool(PdfEditorToolAction.StampSignature(pngBytes, placement))
                      },
                      onAddTextAnnotation = { ann -> viewModel.performEditorTool(PdfEditorToolAction.AddTextAnnotation(ann)) },
                      onAddHighlight = { hi -> viewModel.performEditorTool(PdfEditorToolAction.AddHighlight(hi)) },
                      onAddWatermark = { label -> viewModel.performEditorTool(PdfEditorToolAction.AddWatermark(label)) },
                      onAddPageNumbers = { viewModel.performEditorTool(PdfEditorToolAction.AddPageNumbers) },
                      onExportImages = { doc -> exportToGallery(doc, null) },
                      onPrintPdf = printDocument,
                      onStripMetadata = { viewModel.performEditorTool(PdfEditorToolAction.StripMetadata) },
                      onUndo = { viewModel.performEditorTool(PdfEditorToolAction.Undo) },
                      onRedo = { viewModel.performEditorTool(PdfEditorToolAction.Redo) },
                      onCompressPdf = { viewModel.performEditorTool(PdfEditorToolAction.CompressPdf(PdfExportProfile.LIGERA)) },
                      onExtractOcr = { page0 -> viewModel.performEditorTool(PdfEditorToolAction.ExtractOcrText(page0)) },
                    )
                }
              }
            }
          }
        }
      }
    }
  }

  state.viewerRequest?.let { req ->
    PdfViewerDialog(
      request = req,
      onDismiss = viewModel::closeViewer,
      onOpenEditor = { viewModel.openInEditor(req.document) },
      onShare = { onSharePdf(req.document) },
      onPrint = { printDocument(req.document) },
      onExportPageJpg = { page0 -> exportToGallery(req.document, page0) },
      onExtractPageOcr = { page0 ->
        viewModel.performLibraryAction(LibraryAction.ExtractOcrFromDocument(req.document, page0))
      },
    )
  }

  state.ocrResultDialog?.let { ocr ->
    OcrResultDialog(
      result = ocr,
      onCopied = { msg -> viewModel.reportNotice(msg, isError = false) },
      onDismiss = { viewModel.performLibraryAction(LibraryAction.DismissOcrDialog) },
    )
  }
}
