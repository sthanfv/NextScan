package com.nextscan.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.screens.PdfEditorScreen
import com.nextscan.app.ui.screens.PdfViewerDialog
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.theme.NextScanLiquidBackdrop
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction

class MainActivity : ComponentActivity() {

  private lateinit var viewModel: NextScanViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = (application as NextScanApplication).container
    viewModel =
      ViewModelProvider(
        this,
        object : ViewModelProvider.Factory {
          @Suppress("UNCHECKED_CAST")
          override fun <T : ViewModel> create(modelClass: Class<T>): T =
            NextScanViewModel(container.nativeEngine, container.documentRepository, container.performanceProfile) as T
        },
      )[NextScanViewModel::class.java]

    handleIncomingIntent(intent)

    setContent {
      NextScanTheme(glassEnabled = container.performanceProfile.enableGpuGlassEffect) {
        NextScanRootScreen(
          viewModel = viewModel,
          thumbnailLoader = container.thumbnailLoader,
          onSharePdf = { entry ->
            container.documentRepository.createSharePdfIntent(entry).fold(
              onSuccess = { shareIntent ->
                runCatching { startActivity(shareIntent) }
                  .onFailure { viewModel.reportUserError("No hay aplicaciones disponibles para compartir este PDF.") }
              },
              onFailure = { err ->
                viewModel.reportUserError(err.message ?: "No se pudo preparar el PDF para compartir.")
              },
            )
          },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun handleIncomingIntent(intent: Intent?) {
    val action = intent?.action ?: return
    val mime = intent.type.orEmpty()
    val uri: Uri? =
      when (action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND ->
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
          } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
          }
        else -> null
      }
    if (uri == null) return
    intent.action = null
    if (mime.contains("pdf", ignoreCase = true)) {
      viewModel.importExternalPdfUri(uri)
    } else if (mime.startsWith("image/", ignoreCase = true)) {
      viewModel.selectTab(NextScanTab.ESCANEAR)
      viewModel.importImageUri(uri)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NextScanRootScreen(
  viewModel: NextScanViewModel,
  onSharePdf: (PdfDocumentEntry) -> Unit,
  thumbnailLoader: PdfThumbnailLoader = remember { PdfThumbnailLoader() },
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var pendingExportDoc by remember { mutableStateOf<PdfDocumentEntry?>(null) }

  BackHandler(enabled = state.selectedTab != NextScanTab.DOCUMENTOS) {
    viewModel.selectTab(NextScanTab.DOCUMENTOS)
  }

  val importPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.importExternalPdfUri(uri)
    }
  val appendPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.performEditorTool(PdfEditorToolAction.AppendExternalPdf(uri))
    }
  val importImageLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) viewModel.importImageUri(uri)
    }
  val exportPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
      val doc = pendingExportDoc
      pendingExportDoc = null
      if (destUri != null && doc != null) viewModel.exportDocumentToSaf(doc, destUri)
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

      Scaffold(
        containerColor = Color.Transparent,
        topBar = {
          if (state.selectedTab == NextScanTab.ESCANEAR) {
            TopAppBar(
              colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
              navigationIcon = {
                IconButton(
                  onClick = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
                  modifier = Modifier.testTag("btn_volver_documentos"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver a Documentos")
                }
              },
              title = {
                Text("Escanear", fontWeight = FontWeight.SemiBold)
              },
            )
          }
        },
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
            NavigationRail(
              containerColor = Color.Transparent,
              modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
            ) {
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

          Box(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentAlignment = Alignment.TopCenter,
          ) {
            Column(
              modifier =
                Modifier
                  .fillMaxSize()
                  .then(if (isWideLayout) Modifier.widthIn(max = 1120.dp) else Modifier),
            ) {
              if (state.isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (state.busyMessage.isNotBlank()) {
                  Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                  ) {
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
                      onImportPdf = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                      onOpenViewer = { entry -> viewModel.openViewer(entry) },
                      onOpenEditor = viewModel::openInEditor,
                      onToggleMerge = viewModel::toggleMergeSelection,
                      onMergeSelected = viewModel::mergeSelectedDocuments,
                      onExportSaf = { entry ->
                        pendingExportDoc = entry
                        exportPdfLauncher.launch("${entry.displayName}.pdf")
                      },
                      onShare = onSharePdf,
                      onDelete = viewModel::deleteDocument,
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
                      onSelectFilter = { mode -> viewModel.updateScanConfig(filter = mode) },
                      onSelectExportProfile = { prof -> viewModel.updateScanConfig(exportProfile = prof) },
                      onCapturedImageBytes = viewModel::addImageBytesToScanBatch,
                      onImportFromGallery = {
                        importImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                      },
                      onReprocessPage = viewModel::reprocessScannedPage,
                      onMovePage = viewModel::moveScannedPage,
                      onRemovePage = viewModel::removeScannedPage,
                      onExportPdf = viewModel::exportScanBatchToPdf,
                      onCameraError = viewModel::reportUserError,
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
                      onExtractRange = { from, to ->
                        viewModel.performEditorTool(PdfEditorToolAction.ExtractRange(from, to))
                      },
                      onAppendExternalPdf = { appendPdfLauncher.launch(arrayOf("application/pdf")) },
                      onAppendScanBatch = { viewModel.performEditorTool(PdfEditorToolAction.AppendScanBatch) },
                      onStampSignature = { pngBytes, placement ->
                        viewModel.performEditorTool(PdfEditorToolAction.StampSignature(pngBytes, placement))
                      },
                      onStripMetadata = { viewModel.performEditorTool(PdfEditorToolAction.StripMetadata) },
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
    )
  }
}
