package com.nextscan.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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
import com.nextscan.app.ui.components.LiveOpticalHint
import com.nextscan.app.ui.components.LiveQuadOverlay
import com.nextscan.app.ui.components.QuadStabilityTracker
import com.nextscan.app.ui.components.evaluateLiveLumaCondition
import com.nextscan.app.ui.components.ScannerBottomControlBar
import com.nextscan.app.ui.components.ScannerDialogsHost
import com.nextscan.app.ui.components.ScannerTopFloatingBar
import com.nextscan.app.ui.components.captureScannerPhotoToBytes
import com.nextscan.app.ui.theme.MotionPerformanceTier
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier
import com.nextscan.app.ui.viewmodel.BatchScanAction
import com.nextscan.app.ui.viewmodel.ScanBatchQueueCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
  isActiveTab: Boolean = true,
  isTransitionSettled: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val s = nextScanStrings()
  val lifecycleOwner = LocalLifecycleOwner.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val motionTier = rememberMotionPerformanceTier()
  val reducedMotion = motionTier == MotionPerformanceTier.INSTANT
  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
    )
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
  var liveOpticalHint by remember { mutableStateOf(LiveOpticalHint.CLEAR) }
  var prevPageCount by remember { mutableIntStateOf(scannedPages.size) }
  val stabilityTracker = remember { QuadStabilityTracker() }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasCameraPermission = granted
      if (!granted) {
        onCameraError(
          s.tr(
            "Sin permiso de cámara. Puedes seguir escaneando fotos desde «Galería».",
            "Camera permission denied. You can still scan photos from \"Gallery\".",
          ),
        )
      }
    }

  LaunchedEffect(focusPointNorm) {
    if (focusPointNorm != null) {
      delay(1200)
      focusPointNorm = null
    }
  }
  LaunchedEffect(shutterFlashVisible) {
    if (shutterFlashVisible) {
      delay(130)
      shutterFlashVisible = false
    }
  }
  LaunchedEffect(scannedPages.size, batchModeEnabled) {
    if (!batchModeEnabled && scannedPages.size > prevPageCount && scannedPages.isNotEmpty() && retakingPageId == null) {
      showBatchDialog = true
    }
    prevPageCount = scannedPages.size
  }

  LaunchedEffect(isActiveTab) {
    if (!isActiveTab) {
      torchEnabled = false
      runCatching { activeCamera?.cameraControl?.enableTorch(false) }
      stabilityTracker.reset()
      stabilityProgress = 0f
      waitingForNextPage = false
      detectedLiveQuad = null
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
      torchEnabled = false
      runCatching { activeCamera?.cameraControl?.enableTorch(false) }
      activeCamera = null
      imageCapture = null
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  val handleExitScanner: () -> Unit = {
    if (scannedPages.isNotEmpty()) showExitBatchConfirm = true else onBack()
  }
  BackHandler(enabled = isActiveTab && scannedPages.isNotEmpty()) { showExitBatchConfirm = true }

  val canCaptureNow =
    isActiveTab &&
      !isSensorShooting &&
      pendingBatchCaptures < ScanBatchQueueCoordinator.MAX_PENDING_QUEUE &&
      (batchModeEnabled || !isBusy)

  val onCaptureClick: () -> Unit = {
    val cap = imageCapture
    if (cap == null) {
      onCameraError(
        s.tr(
          "La cámara aún no está lista. Usa «Galería» o reintenta en un segundo.",
          "Camera is not ready yet. Use \"Gallery\" or retry in a second.",
        ),
      )
    } else if (canCaptureNow) {
      isSensorShooting = true
      shutterFlashVisible = true
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
      captureScannerPhotoToBytes(
        context = context,
        imageCapture = cap,
        scope = scope,
        strings = s,
        onShootingFinished = { isSensorShooting = false },
        onBytesCaptured = onCapturedImageBytes,
        onError = onCameraError,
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
      deferCameraActivation = !isActiveTab || !isTransitionSettled,
      preferCompatiblePreview = motionTier == MotionPerformanceTier.LOW_END,
      onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
      onCameraReady = { cam, cap ->
        if (isActiveTab) {
          activeCamera = cam
          imageCapture = cap
        } else {
          runCatching { cam.cameraControl.enableTorch(false) }
        }
      },
      onCameraError = onCameraError,
      onFocusTap = { pt -> focusPointNorm = pt },
      onAnalyzeLuma =
        if (!isActiveTab || !isTransitionSettled) {
          null
        } else {
          liveQuadAnalyzer?.let { analyzer ->
            { luma, width, height, rotationDegrees ->
              val rawQuad = runCatching { analyzer(luma, width, height) }.getOrNull()
              val quad = rawQuad?.let { QuadStabilityTracker.rotateNormalizedQuad(it, rotationDegrees) }
              val hint = evaluateLiveLumaCondition(luma, width, height, torchEnabled)
              scope.launch(Dispatchers.Main.immediate) {
                detectedLiveQuad = quad
                liveOpticalHint = hint
                val captureReady = isActiveTab && autoCaptureEnabled && canCaptureNow && imageCapture != null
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
          }
        },
      modifier = Modifier.fillMaxSize(),
    )

    AnimatedVisibility(
      visible = hasCameraPermission && isActiveTab && isTransitionSettled,
      enter = NextScanMotion.sharedAxisZEnter(performanceTier = motionTier),
      exit = NextScanMotion.sharedAxisZExit(performanceTier = motionTier),
    ) {
      LiveQuadOverlay(
        quad = detectedLiveQuad,
        bookModeEnabled = bookModeEnabled,
        autoCaptureEnabled = autoCaptureEnabled,
        stabilityProgress = stabilityProgress,
        waitingForNextPage = waitingForNextPage,
        focusPointNorm = focusPointNorm,
        opticalHint = liveOpticalHint,
        modifier = Modifier.fillMaxSize(),
      )
    }

    val flashMs = if (reducedMotion) 0 else if (motionTier == MotionPerformanceTier.LOW_END) 60 else 90
    AnimatedVisibility(
      visible = shutterFlashVisible && isActiveTab,
      enter = fadeIn(animationSpec = tween(durationMillis = flashMs)),
      exit = fadeOut(animationSpec = tween(durationMillis = flashMs)),
    ) {
      Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
    }

    val toggleWithReset: (() -> Unit) -> () -> Unit = { action ->
      {
        if (isActiveTab) {
          stabilityTracker.reset()
          action()
        }
      }
    }
    ScannerTopFloatingBar(
      opticalAdvice = opticalAdvice, torchEnabled = torchEnabled,
      onBack = { if (isActiveTab) handleExitScanner() },
      onToggleTorch = {
        if (!isActiveTab) return@ScannerTopFloatingBar
        torchEnabled = !torchEnabled
        runCatching { activeCamera?.cameraControl?.enableTorch(torchEnabled) }
      },
      batchModeEnabled = batchModeEnabled, bookModeEnabled = bookModeEnabled,
      autoCaptureEnabled = autoCaptureEnabled, retakingPageNumber1Based = retakingPageNumber,
      onToggleBatchMode = toggleWithReset(onToggleBatchMode),
      onToggleBookMode = toggleWithReset(onToggleBookMode),
      onToggleAutoCapture = toggleWithReset(onToggleAutoCapture),
      onCancelRetake = { if (isActiveTab) onBatchAction(BatchScanAction.CancelRetake) },
      modifier = Modifier.align(Alignment.TopCenter),
    )

    ScannerBottomControlBar(
      activeFilter = activeFilter, scannedPages = scannedPages, pendingCaptures = pendingBatchCaptures,
      lastThumb = lastThumb, hasCameraPermission = hasCameraPermission, canCaptureNow = canCaptureNow,
      isBusy = isBusy && pendingBatchCaptures == 0, isWideLayout = isWideLayout, thumbnailLoader = thumbnailLoader,
      onSelectFilter = { if (isActiveTab) onSelectFilter(it) },
      onImportFromGallery = { if (isActiveTab) onImportFromGallery() },
      onCaptureClick = onCaptureClick,
      onInspectPage = { pageId ->
        if (isActiveTab) {
          returnToBatchAfterInspect = false
          inspectingPageId = pageId
        }
      },
      onOpenBatchReview = { if (isActiveTab) showBatchDialog = true },
      modifier = Modifier.align(Alignment.BottomCenter),
    )
  }

  ScannerDialogsHost(
    scannedPages = scannedPages, activeFilter = activeFilter, exportProfile = exportProfile,
    localDocName = localDocName, batchTargetFolder = batchTargetFolder, existingFolders = existingFolders,
    isBusy = isBusy, thumbnailLoader = thumbnailLoader, embedSearchableOcr = embedSearchableOcr,
    showBatchDialog = showBatchDialog, inspectingPageId = inspectingPageId,
    returnToBatchAfterInspect = returnToBatchAfterInspect, showExitBatchConfirm = showExitBatchConfirm,
    onDocNameChange = { v ->
      val clean = v.take(48)
      localDocName = clean
      onBatchDocNameChange(clean)
    },
    onSelectFolder = onSelectBatchFolder, onSelectExportProfile = onSelectExportProfile,
    onInspectFromBatch = { pageId ->
      showBatchDialog = false
      returnToBatchAfterInspect = true
      inspectingPageId = pageId
    },
    onCloseBatchDialog = { showBatchDialog = false },
    onRetakeFromBatch = { pageId ->
      showBatchDialog = false
      onBatchAction(BatchScanAction.StartRetake(pageId))
    },
    onCloseInspectPreview = { inspectingPageId = null },
    onRetakeFromPreview = { pageId ->
      inspectingPageId = null
      returnToBatchAfterInspect = false
      onBatchAction(BatchScanAction.StartRetake(pageId))
    },
    onReprocessPage = onReprocessPage, onBatchAction = onBatchAction,
    onMovePage = onMovePage, onRemovePage = onRemovePage, onExportPdf = onExportPdf,
    onToggleEmbedSearchableOcr = onToggleEmbedSearchableOcr,
    onDismissExitConfirm = { showExitBatchConfirm = false },
    onReviewFromExitConfirm = { showBatchDialog = true },
    onDiscardAndExit = {
      onBatchAction(BatchScanAction.ClearBatch)
      onBack()
    },
    onKeepAndExit = onBack,
  )
}
