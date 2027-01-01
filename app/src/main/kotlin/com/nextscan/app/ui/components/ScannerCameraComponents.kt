package com.nextscan.app.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextscan.app.core.CameraHardwareProfile
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier
import com.nextscan.app.ui.theme.tr
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Visor de cámara CameraX con enfoque táctil (`FocusMeteringAction`), modo de baja latencia para
 * ráfagas en Modo Lote y desvinculación segura (`unbindAll`) en `onDispose`.
 */
@Composable
fun CameraViewportCard(
  hasCameraPermission: Boolean,
  batchModeEnabled: Boolean = true,
  onRequestPermission: () -> Unit,
  onCameraReady: (Camera, ImageCapture) -> Unit,
  onCameraError: (String) -> Unit,
  onFocusTap: (Offset) -> Unit = {},
  onAnalyzeLuma: ((ByteArray, Int, Int, Int) -> Unit)? = null,
  deferCameraActivation: Boolean = false,
  preferCompatiblePreview: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val bgColor = if (hasCameraPermission) Color.Black else MaterialTheme.colorScheme.background
  val motionTier = rememberMotionPerformanceTier()
  Box(modifier = modifier.background(bgColor).clipToBounds()) {
    AnimatedContent(
      targetState = hasCameraPermission,
      transitionSpec = {
        NextScanMotion.sharedAxisZTransform(targetState, performanceTier = motionTier, clipContent = true, useSizeTransform = false)
      },
      label = "transicion_permiso_camara",
      modifier = Modifier.fillMaxSize(),
    ) { granted ->
      if (granted) {
        CameraPreviewSurface(
          batchModeEnabled = batchModeEnabled, deferCameraActivation = deferCameraActivation,
          preferCompatiblePreview = preferCompatiblePreview, onReady = onCameraReady,
          onError = onCameraError, onFocusTap = onFocusTap, onAnalyzeLuma = onAnalyzeLuma,
        )
      } else {
        Column(
          modifier = Modifier.fillMaxSize().padding(20.dp),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          val prompt = tr("Activa la cámara para escanear documentos", "Enable camera to scan documents")
          Text(prompt, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
          Spacer(modifier = Modifier.height(10.dp))
          Button(onClick = onRequestPermission, modifier = Modifier.testTag("btn_permitir_camara")) { Text(tr("Permitir cámara", "Allow camera")) }
        }
      }
    }
  }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun CameraPreviewSurface(
  batchModeEnabled: Boolean,
  deferCameraActivation: Boolean,
  preferCompatiblePreview: Boolean,
  onReady: (Camera, ImageCapture) -> Unit,
  onError: (String) -> Unit,
  onFocusTap: (Offset) -> Unit,
  onAnalyzeLuma: ((ByteArray, Int, Int, Int) -> Unit)? = null,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val latestReady by rememberUpdatedState(onReady)
  val latestError by rememberUpdatedState(onError)
  val latestFocusTap by rememberUpdatedState(onFocusTap)
  val latestAnalyzeLuma by rememberUpdatedState(onAnalyzeLuma)
  val latestBatchMode by rememberUpdatedState(batchModeEnabled)
  val latestDefer by rememberUpdatedState(deferCameraActivation)
  var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
  var boundCamera by remember { mutableStateOf<Camera?>(null) }
  var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
  var lastBoundBatchMode by remember { mutableStateOf<Boolean?>(null) }
  var providerLoaded by remember { mutableStateOf(false) }
  val isDisposed = remember { AtomicBoolean(false) }
  val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
  val lastFrameAtMs = remember { AtomicLong(0L) }
  val lumaBuffers = remember { LumaScratchBuffers() }

  fun bindUseCases(provider: ProcessCameraProvider, previewView: PreviewView, useBatchMode: Boolean) {
    if (isDisposed.get() || latestDefer || lifecycleOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return
    runCatching {
      val hwProfile = CameraHardwareProfile.inspectBackCamera(context)
      val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
      val captureBuilder = ImageCapture.Builder().setCaptureMode(hwProfile.captureModeFor(useBatchMode))
      hwProfile.applyDocumentCaptureTuning(captureBuilder)
      val capture = captureBuilder.build()
      val selector =
        when {
          provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
          provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
          else -> throw IllegalStateException("No se detectó ninguna cámara disponible en este equipo.")
        }
      provider.unbindAll()
      val cam =
        if (latestAnalyzeLuma != null) {
          val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
          analysis.setAnalyzer(analysisExecutor) { imageProxy ->
            val activeCallback = if (isDisposed.get() || latestDefer) null else latestAnalyzeLuma
            if (activeCallback != null) analyzeLumaFrameThrottled(imageProxy, lastFrameAtMs, lumaBuffers, activeCallback)
            else imageProxy.close()
          }
          provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analysis)
        } else {
          provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
        }
      boundProvider = provider
      boundCamera = cam
      lastBoundBatchMode = useBatchMode
      latestReady(cam, capture)
    }.onFailure { err ->
      latestError(err.message ?: "No se pudo iniciar la cámara; usa «Galería» como respaldo.")
    }
  }

  LaunchedEffect(deferCameraActivation, batchModeEnabled, previewViewRef) {
    val view = previewViewRef ?: return@LaunchedEffect
    if (deferCameraActivation) return@LaunchedEffect
    val existing = boundProvider
    if (existing != null) {
      if (lastBoundBatchMode == null || lastBoundBatchMode != batchModeEnabled) {
        bindUseCases(existing, view, batchModeEnabled)
      }
      return@LaunchedEffect
    }
    if (!providerLoaded) {
      providerLoaded = true
      val providerFuture = ProcessCameraProvider.getInstance(context)
      providerFuture.addListener(
        {
          if (isDisposed.get()) return@addListener
          runCatching { providerFuture.get() }
            .onSuccess { provider ->
              boundProvider = provider
              if (!latestDefer) bindUseCases(provider, view, latestBatchMode)
            }
            .onFailure { err ->
              providerLoaded = false
              latestError(err.message ?: "No se pudo iniciar la cámara; usa «Galería» como respaldo.")
            }
        },
        ContextCompat.getMainExecutor(context),
      )
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      isDisposed.set(true)
      runCatching { boundProvider?.unbindAll() }
      boundProvider = null
      boundCamera = null
      previewViewRef = null
      runCatching { analysisExecutor.shutdownNow() }
    }
  }

  AndroidView(
    modifier = Modifier.fillMaxSize(),
    factory = { ctx ->
      val previewView =
        PreviewView(ctx).apply {
          // TextureView en gama baja evita el hueco negro / parpadeo de SurfaceView al animar Shared Axis X
          if (preferCompatiblePreview) implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
      previewViewRef = previewView
      previewView.setOnTouchListener { view, event ->
        if (event.action == MotionEvent.ACTION_UP && view.width > 0 && view.height > 0) {
          val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
          val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
          runCatching { boundCamera?.cameraControl?.startFocusAndMetering(action) }
          latestFocusTap(Offset((event.x / view.width).coerceIn(0f, 1f), (event.y / view.height).coerceIn(0f, 1f)))
        }
        true
      }
      previewView
    },
  )
}

private const val LIVE_ANALYSIS_MIN_INTERVAL_MS = 250L

private class LumaScratchBuffers {
  var luma: ByteArray = ByteArray(0)
  var row: ByteArray = ByteArray(0)

  fun obtainLuma(size: Int): ByteArray {
    if (luma.size != size) luma = ByteArray(size)
    return luma
  }

  fun obtainRow(size: Int): ByteArray {
    if (row.size < size) row = ByteArray(size)
    return row
  }
}

private fun analyzeLumaFrameThrottled(
  imageProxy: ImageProxy,
  lastFrameAtMs: AtomicLong,
  buffers: LumaScratchBuffers,
  onAnalyzeLuma: (ByteArray, Int, Int, Int) -> Unit,
) {
  try {
    val now = System.currentTimeMillis()
    val prev = lastFrameAtMs.get()
    if (now - prev < LIVE_ANALYSIS_MIN_INTERVAL_MS || !lastFrameAtMs.compareAndSet(prev, now)) return
    val plane = imageProxy.planes.firstOrNull() ?: return
    val width = imageProxy.width
    val height = imageProxy.height
    if (width <= 0 || height <= 0) return
    val rotationDeg = imageProxy.imageInfo.rotationDegrees
    val buffer = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val out = buffers.obtainLuma(width * height)
    if (pixelStride == 1 && rowStride == width) {
      buffer.rewind()
      buffer.get(out, 0, minOf(out.size, buffer.remaining()))
    } else {
      val rowBytes = buffers.obtainRow(rowStride)
      buffer.rewind()
      for (y in 0 until height) {
        val toRead = minOf(rowStride, buffer.remaining())
        if (toRead <= 0) break
        buffer.get(rowBytes, 0, toRead)
        val dstRow = y * width
        for (x in 0 until width) {
          val srcIdx = x * pixelStride
          if (srcIdx < toRead) out[dstRow + x] = rowBytes[srcIdx]
        }
      }
    }
    onAnalyzeLuma(out, width, height, rotationDeg)
  } finally {
    imageProxy.close()
  }
}

/** Tarjeta de miniatura con acciones accesibles (`≥ 48 dp`) para cada página del lote escaneado. */
@Composable
fun ScannedBatchThumbCard(
  index: Int,
  total: Int,
  page: ScannedPageItem,
  thumbnailLoader: PdfThumbnailLoader,
  onInspect: () -> Unit,
  onRotate: () -> Unit = {},
  onRetake: () -> Unit = {},
  onMove: (Int) -> Unit,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val thumb by produceState<Bitmap?>(initialValue = null, page.processedJpegPath) {
    value = thumbnailLoader.loadSampledImage(page.processedJpegPath, sampleSize = 4)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = modifier.width(172.dp),
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier.fillMaxWidth().height(98.dp).clip(RoundedCornerShape(10.dp))
          .background(MaterialTheme.colorScheme.surface)
          .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
          .clickable(onClick = onInspect).testTag("thumb_scan_${page.id}"),
        contentAlignment = Alignment.Center,
      ) {
        val bmp = thumb
        if (bmp != null) {
          val thumbDesc = tr("Miniatura página escaneada ${index + 1}", "Scanned page ${index + 1} thumbnail")
          Image(bmp.asImageBitmap(), thumbDesc, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
          Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
      }
      val filterLabel = when (page.filterMode) {
        ScanFilterMode.MODO_LENTE_DIFICIL -> tr(page.filterMode.label, "Pro Enhance")
        ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> tr(page.filterMode.label, "B&W")
        ScanFilterMode.ESCALA_GRISES -> tr(page.filterMode.label, "Grayscale")
        else -> page.filterMode.label
      }
      val pageTitle = tr("Pág. ${index + 1} • $filterLabel", "P. ${index + 1} • $filterLabel")
      Text(pageTitle, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = { onMove(-1) }, enabled = index > 0, modifier = Modifier.testTag("btn_lote_izq_${page.id}")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Mover atrás", "Move earlier"), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onRotate, modifier = Modifier.testTag("btn_lote_rotar_${page.id}")) {
          Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = tr("Rotar 90°", "Rotate 90°"), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = { onMove(1) }, enabled = index < total - 1, modifier = Modifier.testTag("btn_lote_der_${page.id}")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = tr("Mover adelante", "Move later"), modifier = Modifier.size(18.dp))
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = onRetake, modifier = Modifier.testTag("btn_lote_retomar_${page.id}")) {
          Icon(Icons.Rounded.CameraAlt, contentDescription = tr("Retomar página ${index + 1}", "Retake page ${index + 1}"), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onRemove, modifier = Modifier.testTag("btn_lote_quitar_${page.id}")) {
          val rmDesc = tr("Quitar página ${index + 1}", "Remove page ${index + 1}")
          Icon(Icons.Rounded.DeleteOutline, rmDesc, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}
