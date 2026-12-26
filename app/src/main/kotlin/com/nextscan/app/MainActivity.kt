package com.nextscan.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.screens.PdfEditorScreen
import com.nextscan.app.ui.screens.PdfViewerDialog
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.NextScanViewModel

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
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var pendingExportDoc by remember { mutableStateOf<PdfDocumentEntry?>(null) }

  val importPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.importExternalPdfUri(uri)
    }

  val importImageLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
      if (uri != null) viewModel.importImageUri(uri)
    }

  val exportPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
      val doc = pendingExportDoc
      pendingExportDoc = null
      if (destUri != null && doc != null) {
        viewModel.exportDocumentToSaf(doc, destUri)
      }
    }

  LaunchedEffect(state.statusMessage, state.errorMessage) {
    val msg = state.errorMessage ?: state.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
      viewModel.clearNotifications()
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text("NextScan", fontWeight = FontWeight.Bold)
            Text(
              text = "v${BuildConfig.VERSION_NAME} • Motor Rust 100 % local",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      NavigationBar {
        NavigationBarItem(
          selected = state.selectedTab == NextScanTab.DOCUMENTOS,
          onClick = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
          icon = { Icon(Icons.Rounded.Description, contentDescription = null) },
          label = { Text(NextScanTab.DOCUMENTOS.label) },
        )
        NavigationBarItem(
          selected = state.selectedTab == NextScanTab.ESCANEAR,
          onClick = { viewModel.selectTab(NextScanTab.ESCANEAR) },
          icon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
          label = { Text(NextScanTab.ESCANEAR.label) },
        )
        NavigationBarItem(
          selected = state.selectedTab == NextScanTab.EDITOR_PDF,
          onClick = { viewModel.selectTab(NextScanTab.EDITOR_PDF) },
          icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
          label = { Text(NextScanTab.EDITOR_PDF.label) },
        )
      }
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      Column(modifier = Modifier.fillMaxSize()) {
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
        when (state.selectedTab) {
          NextScanTab.DOCUMENTOS ->
            DocumentsLibraryScreen(
              documents = state.documents,
              selectedMergeIds = state.selectedMergeIds,
              onOpenScanner = { viewModel.selectTab(NextScanTab.ESCANEAR) },
              onImportPdf = { importPdfLauncher.launch(arrayOf("application/pdf")) },
              onOpenViewer = viewModel::openViewer,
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
              opticalAdvice = state.opticalAdvice,
              isBusy = state.isBusy,
              onSelectFilter = viewModel::selectFilter,
              onCapturedImageBytes = viewModel::addImageBytesToScanBatch,
              onImportFromGallery = { importImageLauncher.launch("image/*") },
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
              onGoToLibrary = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
              onMovePage = viewModel::moveEditorPage,
              onRotatePage = viewModel::rotateEditorPage,
              onRemovePage = viewModel::removeEditorPage,
              onSaveEdited = viewModel::saveEditedPdf,
              onStripMetadata = viewModel::stripMetadataOfEditedPdf,
            )
        }
      }
    }
  }

  state.viewerDocument?.let { doc ->
    PdfViewerDialog(document = doc, onDismiss = viewModel::closeViewer)
  }
}
