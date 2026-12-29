package com.nextscan.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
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
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.tr
import com.nextscan.app.ui.viewmodel.BatchScanAction
import com.nextscan.app.ui.viewmodel.ScanBatchQueueCoordinator
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Escáner de cámara profesional a pantalla completa con **Modo Lote Fluido**:
 * permite disparar múltiples páginas de corrido sin bloquear el obturador, ver la tira viva de
 * miniaturas, retomar/rotar/recortar hojas y empaquetarlas en un solo PDF multipágina.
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
  batchModeEnabled: Boolean = true,
  pendingBatchCaptures: Int = 0,
  retakingPageId: String? = null,
  batchDocName: String = "",
  batchTargetFolder: String = "",
  existingFolders: List<String> = emptyList(),
  bookModeEnabled: Boolean = false,
  autoCaptureEnabled: Boolean = false,
  onBatchDocNameChange: (String) -> Unit = {},
  onSelectBatchFolder: (String) -> Unit = {},
  onToggleBatchMode: () -> Unit = {},
  onToggleBookMode: () -> Unit = {},
  onToggleAutoCapture: () -> Unit = {},
  onBatchAction: (BatchScanAction) -> Unit = {},
  embedSearchableOcr: Boolean = false,
  onToggleEmbedSearchableOcr: (Boolean) -> Unit = {},
  liveQuadAnalyzer: ((ByteArray, Int, Int) -> DocumentQuadModel?)? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val s = nextScanStrings()
  val lifecycleOwner = LocalLifecycleOwner.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  var hasCameraPermission by remember {
    mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
  }
  var torchEnabled by remember { mutableStateOf(false) }
  var localDocName by remember(batchDocName) { mutableStateOf(batchDocName) }
  var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
  var activeCamera by remember { mutableStateOf<Camera?>(null) }
  var isSensorShooting by remember { mutableStateOf(false) }
  var shutterFlashVisible by remember { mutableStateOf(false) }
  var showBatchDialog by remember { mutableStateOf(false) }
  var showExitBatchConfirm by remember { mutableStateOf(false) }
  var returnToBatchAfterInspect by remember { mutableStateOf(false) }
  var inspectingPageId by remember { mutableStateOf<String?>(null) }
  var detectedLiveQuad by remember { mutableStateOf<DocumentQuadModel?>(null) }
  var stabilityProgress by remember { mutableFloatStateOf(0f) }
  var waitingForNextPage by remember { mutableStateOf(false) }
  var focusPointNorm by remember { mutableStateOf<Offset?>(null) }
  var prevPageCount by remember { mutableIntStateOf(scannedPages.size) }
  val stabilityTracker = remember { QuadStabilityTracker() }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasCameraPermission = granted
      if (!granted) {
        val msg = s.tr(
          "Sin permiso de cámara. Puedes seguir escaneando fotos desde «Galería».",
          "Camera permission denied. You can still scan photos from \"Gallery\".",
        )
        onCameraError(msg)
      }
    }

  LaunchedEffect(focusPointNorm) {
    if (focusPointNorm != null) { delay(1200); focusPointNorm = null }
  }
  LaunchedEffect(shutterFlashVisible) {
    if (shutterFlashVisible) { delay(130); shutterFlashVisible = false }
  }
  LaunchedEffect(scannedPages.size, batchModeEnabled) {
    if (!batchModeEnabled && scannedPages.size > prevPageCount && scannedPages.isNotEmpty() && retakingPageId == null) {
      showBatchDialog = true
    }
    prevPageCount = scannedPages.size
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

  val handleExitScanner: () -> Unit = {
    if (scannedPages.isNotEmpty()) showExitBatchConfirm = true else onBack()
  }
  BackHandler(enabled = scannedPages.isNotEmpty()) { showExitBatchConfirm = true }

  val canCaptureNow =
    !isSensorShooting &&
      pendingBatchCaptures < ScanBatchQueueCoordinator.MAX_PENDING_QUEUE &&
      (batchModeEnabled || !isBusy)

  val onCaptureClick: () -> Unit = {
    val cap = imageCapture
    if (cap == null) {
      onCameraError(
        s.tr("La cámara aún no está lista. Usa «Galería» o reintenta en un segundo.", "Camera is not ready yet. Use \"Gallery\" or retry in a second."),
      )
    } else if (canCaptureNow) {
      isSensorShooting = true
      shutterFlashVisible = true
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
      val tempFile = File(context.cacheDir, "capture_${System.nanoTime()}.jpg")
      val opts = ImageCapture.OutputFileOptions.Builder(tempFile).build()
      cap.takePicture(
        opts,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
          override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
            isSensorShooting = false
            if (!scope.isActive) {
              runCatching { tempFile.delete() }
              return
            }
            scope.launch {
              val bytes =
                withContext(Dispatchers.IO + NonCancellable) {
                  try { runCatching { tempFile.readBytes() }.getOrNull() } finally { runCatching { tempFile.delete() } }
                }
              if (bytes != null && bytes.isNotEmpty()) onCapturedImageBytes(bytes)
              else onCameraError(s.tr("La foto capturada quedó vacía; intenta nuevamente.", "Captured photo was empty; please try again."))
            }
          }

          override fun onError(exception: ImageCaptureException) {
            isSensorShooting = false; runCatching { tempFile.delete() }
            val errTxt = exception.message ?: s.tr("error de cámara", "camera error")
            onCameraError(s.tr("Fallo al capturar ($errTxt). Usa «Galería».", "Capture failed ($errTxt). Use \"Gallery\"."))
          }
        },
      )
    }
  }

  val lastPage = scannedPages.lastOrNull()
  val lastThumb by produceState<Bitmap?>(initialValue = null, lastPage?.processedJpegPath) {
    value = lastPage?.let { thumbnailLoader.loadSampledImage(it.processedJpegPath, sampleSize = 4) }
  }
  val retakingPageNumber = remember(scannedPages, retakingPageId) {
    retakingPageId?.let { id -> scannedPages.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.plus(1) }
  }

  Box(modifier = modifier.fillMaxSize().background(if (hasCameraPermission) Color.Black else MaterialTheme.colorScheme.background)) {
    CameraViewportCard(
      hasCameraPermission = hasCameraPermission,
      batchModeEnabled = batchModeEnabled,
      onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
      onCameraReady = { cam, cap -> activeCamera = cam; imageCapture = cap },
      onCameraError = onCameraError,
      onFocusTap = { pt -> focusPointNorm = pt },
      onAnalyzeLuma =
        liveQuadAnalyzer?.let { analyzer ->
          { luma, width, height, rotationDegrees ->
            val rawQuad = runCatching { analyzer(luma, width, height) }.getOrNull()
            val quad = rawQuad?.let { QuadStabilityTracker.rotateNormalizedQuad(it, rotationDegrees) }
            scope.launch(Dispatchers.Main.immediate) {
              detectedLiveQuad = quad
              val captureReady = autoCaptureEnabled && canCaptureNow && imageCapture != null
              val noModalOpen = !showBatchDialog && inspectingPageId == null && !showExitBatchConfirm
              if (captureReady && noModalOpen) {
                val fired = stabilityTracker.record(quad, requireSceneChangeAfterTrigger = batchModeEnabled)
                stabilityProgress = stabilityTracker.stabilityProgress
                waitingForNextPage = stabilityTracker.isWaitingForNextPage
                if (fired) onCaptureClick()
              } else {
                stabilityTracker.reset()
                stabilityProgress = 0f
                waitingForNextPage = false
              }
            }
          }
        },
      modifier = Modifier.fillMaxSize(),
    )

    if (hasCameraPermission) {
      LiveQuadOverlay(
        quad = detectedLiveQuad, bookModeEnabled = bookModeEnabled, autoCaptureEnabled = autoCaptureEnabled,
        stabilityProgress = stabilityProgress, waitingForNextPage = waitingForNextPage, focusPointNorm = focusPointNorm,
        modifier = Modifier.fillMaxSize(),
      )
    }

    AnimatedVisibility(visible = shutterFlashVisible, enter = fadeIn(), exit = fadeOut()) {
      Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
    }

    ScannerTopFloatingBar(
      opticalAdvice = opticalAdvice, torchEnabled = torchEnabled, onBack = handleExitScanner,
      onToggleTorch = { val next = !torchEnabled; torchEnabled = next; runCatching { activeCamera?.cameraControl?.enableTorch(next) } },
      batchModeEnabled = batchModeEnabled, bookModeEnabled = bookModeEnabled, autoCaptureEnabled = autoCaptureEnabled,
      retakingPageNumber1Based = retakingPageNumber,
      onToggleBatchMode = { stabilityTracker.reset(); onToggleBatchMode() },
      onToggleBookMode = { stabilityTracker.reset(); onToggleBookMode() },
      onToggleAutoCapture = { stabilityTracker.reset(); onToggleAutoCapture() },
      onCancelRetake = { onBatchAction(BatchScanAction.CancelRetake) },
      modifier = Modifier.align(Alignment.TopCenter),
    )

    ScannerBottomControlBar(
      activeFilter = activeFilter, scannedPages = scannedPages, pendingCaptures = pendingBatchCaptures, lastThumb = lastThumb,
      hasCameraPermission = hasCameraPermission, canCaptureNow = canCaptureNow, isBusy = isBusy && pendingBatchCaptures == 0,
      isWideLayout = isWideLayout, thumbnailLoader = thumbnailLoader, onSelectFilter = onSelectFilter,
      onImportFromGallery = onImportFromGallery, onCaptureClick = onCaptureClick,
      onInspectPage = { pageId -> returnToBatchAfterInspect = false; inspectingPageId = pageId },
      onOpenBatchReview = { showBatchDialog = true }, modifier = Modifier.align(Alignment.BottomCenter),
    )
  }

  if (showBatchDialog && scannedPages.isNotEmpty()) {
    ScannerBatchReviewDialog(
      scannedPages = scannedPages,
      activeFilter = activeFilter,
      exportProfile = exportProfile,
      docName = localDocName,
      targetFolder = batchTargetFolder,
      existingFolders = existingFolders,
      isBusy = isBusy,
      thumbnailLoader = thumbnailLoader,
      onDocNameChange = { v -> val c = v.take(48); localDocName = c; onBatchDocNameChange(c) },
      onSelectFolder = onSelectBatchFolder,
      onSelectExportProfile = onSelectExportProfile,
      onInspectPage = { pageId -> showBatchDialog = false; returnToBatchAfterInspect = true; inspectingPageId = pageId },
      onRotatePage = { pageId -> onBatchAction(BatchScanAction.RotatePage90(pageId)) },
      onRetakePage = { pageId -> showBatchDialog = false; onBatchAction(BatchScanAction.StartRetake(pageId)) },
      onApplyFilterToAll = { mode -> onBatchAction(BatchScanAction.ApplyFilterToAll(mode)) },
      onClearBatch = { onBatchAction(BatchScanAction.ClearBatch) },
      onMovePage = onMovePage,
      onRemovePage = onRemovePage,
      onExportPdf = onExportPdf,
      onDismiss = { showBatchDialog = false },
      embedSearchableOcr = embedSearchableOcr,
      onToggleEmbedSearchableOcr = onToggleEmbedSearchableOcr,
    )
  }

  val inspectedIdx = scannedPages.indexOfFirst { it.id == inspectingPageId }
  val inspectedPage = scannedPages.getOrNull(inspectedIdx)
  if (inspectedPage != null) {
    val closePreview: () -> Unit = {
      inspectingPageId = null
      if (returnToBatchAfterInspect && scannedPages.isNotEmpty()) showBatchDialog = true
    }
    ScannedPagePreviewDialog(
      page = inspectedPage,
      pageNumber1Based = inspectedIdx + 1,
      isBusy = isBusy,
      thumbnailLoader = thumbnailLoader,
      onChangeFilter = { filter -> closePreview(); onReprocessPage(inspectedPage.id, filter, null) },
      onApplyQuad = { quad -> closePreview(); onReprocessPage(inspectedPage.id, inspectedPage.filterMode, quad) },
      onRotate90 = { onBatchAction(BatchScanAction.RotatePage90(inspectedPage.id)) },
      onRetakePage = { inspectingPageId = null; returnToBatchAfterInspect = false; onBatchAction(BatchScanAction.StartRetake(inspectedPage.id)) },
      onDismiss = closePreview,
    )
  }

  if (showExitBatchConfirm) {
    AlertDialog(
      onDismissRequest = { showExitBatchConfirm = false },
      title = { Text(tr("Lote con ${scannedPages.size} páginas sin guardar", "Batch with ${scannedPages.size} unsaved pages")) },
      text = {
        Text(
          tr(
            "Puedes revisar y crear el PDF ahora, conservar el lote para volver luego o descartarlo.",
            "You can review and create the PDF now, keep the batch for later, or discard it.",
          ),
        )
      },
      confirmButton = {
        Button(onClick = { showExitBatchConfirm = false; showBatchDialog = true }, modifier = Modifier.testTag("btn_salir_revisar_lote")) {
          Text(tr("Revisar y guardar", "Review & save"))
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(
            onClick = { showExitBatchConfirm = false; onBatchAction(BatchScanAction.ClearBatch); onBack() },
            modifier = Modifier.testTag("btn_salir_descartar_lote"),
          ) { Text(tr("Descartar", "Discard"), color = MaterialTheme.colorScheme.error) }
          TextButton(onClick = { showExitBatchConfirm = false; onBack() }, modifier = Modifier.testTag("btn_salir_conservar_lote")) {
            Text(tr("Salir sin borrar", "Exit & keep"))
          }
        }
      },
    )
  }
}
