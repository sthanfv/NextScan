package com.nextscan.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.components.CameraViewportCard
import com.nextscan.app.ui.components.LiveQuadOverlay
import com.nextscan.app.ui.components.QuadStabilityTracker
import com.nextscan.app.ui.components.ScannedPagePreviewDialog
import com.nextscan.app.ui.components.ScannerBatchReviewDialog
import com.nextscan.app.ui.components.ScannerBottomControlBar
import com.nextscan.app.ui.components.ScannerTopFloatingBar
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Escáner de cámara profesional a pantalla completa (`100 %`): visor inmersivo sin zonas negras
 * muertas, barra superior flotante (`←` + aviso óptico + linterna) y controles inferiores de cámara
 * real delegados a [ScannerTopFloatingBar] y [ScannerBottomControlBar].
 */
@Composable
fun ScannerScreen(
  scannedPages: List<ScannedPageItem>,
  activeFilter: ScanFilterMode,
  exportProfile: PdfExportProfile,
  opticalAdvice: String,
  isBusy: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
  onBack: () -> Unit,
  onSelectFilter: (ScanFilterMode) -> Unit,
  onSelectExportProfile: (PdfExportProfile) -> Unit,
  onCapturedImageBytes: (ByteArray) -> Unit,
  onImportFromGallery: () -> Unit,
  onReprocessPage: (String, ScanFilterMode, DocumentQuadModel?) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (String) -> Unit,
  onExportPdf: (String, Boolean) -> Unit,
  onCameraError: (String) -> Unit,
  bookModeEnabled: Boolean = false,
  autoCaptureEnabled: Boolean = false,
  onToggleBookMode: () -> Unit = {},
  onToggleAutoCapture: () -> Unit = {},
  liveQuadAnalyzer: ((ByteArray, Int, Int) -> DocumentQuadModel?)? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
    )
  }
  var torchEnabled by remember { mutableStateOf(false) }
  var docName by remember { mutableStateOf("") }
  var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
  var activeCamera by remember { mutableStateOf<Camera?>(null) }
  var showBatchDialog by remember { mutableStateOf(false) }
  var inspectingPageId by remember { mutableStateOf<String?>(null) }
  var detectedLiveQuad by remember { mutableStateOf<DocumentQuadModel?>(null) }
  val stabilityTracker = remember { QuadStabilityTracker() }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasCameraPermission = granted
      if (!granted) {
        onCameraError("Sin permiso de cámara. Puedes seguir escaneando fotos desde «Galería».")
      }
    }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        torchEnabled = false
        runCatching { activeCamera?.cameraControl?.enableTorch(false) }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      runCatching { activeCamera?.cameraControl?.enableTorch(false) }
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  val onCaptureClick = {
    val cap = imageCapture
    if (cap == null) {
      onCameraError("La cámara aún no está lista. Usa «Galería» o reintenta en un segundo.")
    } else {
      val tempFile = File(context.cacheDir, "capture_${System.nanoTime()}.jpg")
      val opts = ImageCapture.OutputFileOptions.Builder(tempFile).build()
      cap.takePicture(
        opts,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
          override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
            scope.launch {
              val bytes =
                withContext(Dispatchers.IO) {
                  val data = runCatching { tempFile.readBytes() }.getOrNull()
                  runCatching { tempFile.delete() }
                  data
                }
              if (bytes != null && bytes.isNotEmpty()) {
                onCapturedImageBytes(bytes)
              } else {
                onCameraError("La foto capturada quedó vacía; intenta nuevamente.")
              }
            }
          }

          override fun onError(exception: ImageCaptureException) {
            runCatching { tempFile.delete() }
            onCameraError("Fallo al capturar (${exception.message ?: "error de cámara"}). Usa «Galería».")
          }
        },
      )
    }
  }

  val lastPage = scannedPages.lastOrNull()
  val lastThumb by produceState<Bitmap?>(initialValue = null, lastPage?.processedJpegPath) {
    value = lastPage?.let { thumbnailLoader.loadSampledImage(it.processedJpegPath, sampleSize = 4) }
  }

  val toggleTorch: () -> Unit = {
    val next = !torchEnabled
    torchEnabled = next
    runCatching { activeCamera?.cameraControl?.enableTorch(next) }
  }

  Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
    CameraViewportCard(
      hasCameraPermission = hasCameraPermission,
      onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
      onCameraReady = { cam, cap ->
        activeCamera = cam
        imageCapture = cap
      },
      onCameraError = onCameraError,
      onAnalyzeLuma =
        liveQuadAnalyzer?.let { analyzer ->
          { luma, width, height, rotationDegrees ->
            val rawQuad = runCatching { analyzer(luma, width, height) }.getOrNull()
            val quad = rawQuad?.let { QuadStabilityTracker.rotateNormalizedQuad(it, rotationDegrees) }
            scope.launch(Dispatchers.Main.immediate) {
              detectedLiveQuad = quad
              val captureReady = autoCaptureEnabled && !isBusy && imageCapture != null
              val noModalOpen = !showBatchDialog && inspectingPageId == null
              if (captureReady && noModalOpen) {
                if (stabilityTracker.record(quad)) {
                  onCaptureClick()
                }
              } else {
                stabilityTracker.reset()
              }
            }
          }
        },
      modifier = Modifier.fillMaxSize(),
    )

    if (hasCameraPermission) {
      LiveQuadOverlay(
        quad = detectedLiveQuad,
        bookModeEnabled = bookModeEnabled,
        autoCaptureEnabled = autoCaptureEnabled,
        modifier = Modifier.fillMaxSize(),
      )
    }

    ScannerTopFloatingBar(
      opticalAdvice = opticalAdvice,
      torchEnabled = torchEnabled,
      onBack = onBack,
      onToggleTorch = toggleTorch,
      bookModeEnabled = bookModeEnabled,
      autoCaptureEnabled = autoCaptureEnabled,
      onToggleBookMode = {
        stabilityTracker.reset()
        onToggleBookMode()
      },
      onToggleAutoCapture = {
        stabilityTracker.reset()
        onToggleAutoCapture()
      },
      modifier = Modifier.align(Alignment.TopCenter),
    )

    ScannerBottomControlBar(
      activeFilter = activeFilter,
      scannedCount = scannedPages.size,
      lastThumb = lastThumb,
      hasCameraPermission = hasCameraPermission,
      isBusy = isBusy,
      isWideLayout = isWideLayout,
      onSelectFilter = onSelectFilter,
      onImportFromGallery = onImportFromGallery,
      onCaptureClick = onCaptureClick,
      onOpenBatchReview = { showBatchDialog = true },
      modifier = Modifier.align(Alignment.BottomCenter),
    )
  }

  if (showBatchDialog && scannedPages.isNotEmpty()) {
    ScannerBatchReviewDialog(
      scannedPages = scannedPages,
      exportProfile = exportProfile,
      docName = docName,
      isBusy = isBusy,
      thumbnailLoader = thumbnailLoader,
      onDocNameChange = { docName = it.take(48) },
      onSelectExportProfile = onSelectExportProfile,
      onInspectPage = { pageId ->
        showBatchDialog = false
        inspectingPageId = pageId
      },
      onMovePage = onMovePage,
      onRemovePage = onRemovePage,
      onExportPdf = onExportPdf,
      onDismiss = { showBatchDialog = false },
    )
  }

  val inspectedIdx = scannedPages.indexOfFirst { it.id == inspectingPageId }
  val inspectedPage = scannedPages.getOrNull(inspectedIdx)
  if (inspectedPage != null) {
    ScannedPagePreviewDialog(
      page = inspectedPage,
      pageNumber1Based = inspectedIdx + 1,
      isBusy = isBusy,
      thumbnailLoader = thumbnailLoader,
      onChangeFilter = { filter -> inspectingPageId = null; onReprocessPage(inspectedPage.id, filter, null) },
      onApplyQuad = { quad -> inspectingPageId = null; onReprocessPage(inspectedPage.id, inspectedPage.filterMode, quad) },
      onDismiss = { inspectingPageId = null },
    )
  }
}
