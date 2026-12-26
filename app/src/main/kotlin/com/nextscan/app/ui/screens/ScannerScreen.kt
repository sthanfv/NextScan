package com.nextscan.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.NextScanGlassCard
import java.io.File

/**
 * Pantalla de escaneo preparada para lentes difíciles: cámara CameraX con linterna,
 * respaldo automático a galería, diagnóstico óptico en vivo, filtros Rust y exportación A4 / Cédula.
 */
@Composable
fun ScannerScreen(
  scannedPages: List<ScannedPageItem>,
  activeFilter: ScanFilterMode,
  opticalAdvice: String,
  isBusy: Boolean,
  onSelectFilter: (ScanFilterMode) -> Unit,
  onCapturedImageBytes: (ByteArray) -> Unit,
  onImportFromGallery: () -> Unit,
  onReprocessPage: (String, ScanFilterMode) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (String) -> Unit,
  onExportPdf: (String, Boolean) -> Unit,
  onCameraError: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
    )
  }
  var torchEnabled by remember { mutableStateOf(false) }
  var docName by remember { mutableStateOf("") }
  var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
  var activeCamera by remember { mutableStateOf<Camera?>(null) }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasCameraPermission = granted
      if (!granted) {
        onCameraError("Sin permiso de cámara. Puedes seguir escaneando fotos desde «Galería».")
      }
    }

  // Libera linterna y cámara al salir a segundo plano (cero consumo en 2º plano)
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

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Visor de cámara o tarjeta de permiso / respaldo galería
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(270.dp)
        .clip(MaterialTheme.shapes.large)
        .background(Color(0xFF0F172A)),
    ) {
      if (hasCameraPermission) {
        CameraPreviewSurface(
          onReady = { cam, cap ->
            activeCamera = cam
            imageCapture = cap
          },
          onError = onCameraError,
        )
        // Cápsula de cristal superior con control de linterna
        Surface(
          shape = MaterialTheme.shapes.small,
          color = Color.Black.copy(alpha = 0.45f),
          modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
        ) {
          IconButton(
            onClick = {
              val next = !torchEnabled
              torchEnabled = next
              runCatching { activeCamera?.cameraControl?.enableTorch(next) }
            },
          ) {
            Icon(
              imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
              contentDescription = "Linterna",
              tint = Color.White,
            )
          }
        }
      } else {
        Column(
          modifier = Modifier.fillMaxSize().padding(20.dp),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = "Activa la cámara para escanear documentos",
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
          )
          Spacer(modifier = Modifier.height(10.dp))
          Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
            Text("Permitir cámara")
          }
        }
      }
    }

    if (opticalAdvice.isNotBlank()) {
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = opticalAdvice,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
          modifier = Modifier.padding(10.dp),
        )
      }
    }

    // Selector de filtro óptico «Modo Difícil»
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(ScanFilterMode.entries.size) { idx ->
        val mode = ScanFilterMode.entries[idx]
        FilterChip(
          selected = activeFilter == mode,
          onClick = { onSelectFilter(mode) },
          label = { Text(mode.label, maxLines = 1) },
        )
      }
    }

    // Acciones principales: Capturar o Galería
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Button(
        onClick = {
          val cap = imageCapture
          if (cap == null) {
            onCameraError("La cámara aún no está lista. Usa «Galería» o reintenta en un segundo.")
            return@Button
          }
          val tempFile = File(context.cacheDir, "capture_${System.nanoTime()}.jpg")
          val opts = ImageCapture.OutputFileOptions.Builder(tempFile).build()
          cap.takePicture(
            opts,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
              override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val bytes = runCatching { tempFile.readBytes() }.getOrNull()
                runCatching { tempFile.delete() }
                if (bytes != null && bytes.isNotEmpty()) {
                  onCapturedImageBytes(bytes)
                } else {
                  onCameraError("La foto capturada quedó vacía; intenta nuevamente.")
                }
              }

              override fun onError(exception: ImageCaptureException) {
                runCatching { tempFile.delete() }
                onCameraError("Fallo al capturar (${exception.message ?: "error de cámara"}). Puedes usar «Galería».")
              }
            },
          )
        },
        enabled = !isBusy && hasCameraPermission,
        modifier = Modifier.weight(1.1f).testTag("btn_capturar"),
      ) {
        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Capturar", maxLines = 1)
      }
      OutlinedButton(
        onClick = onImportFromGallery,
        enabled = !isBusy,
        modifier = Modifier.weight(0.9f).testTag("btn_galeria"),
      ) {
        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Galería", maxLines = 1)
      }
    }

    // Lote de páginas escaneadas + exportación PDF / Modo Cédula
    if (scannedPages.isNotEmpty()) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Páginas en lote (${scannedPages.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(scannedPages, key = { _, p -> p.id }) { index, page ->
              Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text("Pág. ${index + 1} • ${page.filterMode.label}", style = MaterialTheme.typography.labelMedium)
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onMovePage(index, -1) }, enabled = index > 0) {
                      Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Mover atrás", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { onMovePage(index, 1) }, enabled = index < scannedPages.lastIndex) {
                      Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Mover adelante", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { onRemovePage(page.id) }) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = "Quitar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    }
                  }
                  if (page.filterMode != activeFilter) {
                    OutlinedButton(
                      onClick = { onReprocessPage(page.id, activeFilter) },
                      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) { Text("Aplicar ${activeFilter.label}", style = MaterialTheme.typography.labelSmall) }
                  }
                }
              }
            }
          }

          OutlinedTextField(
            value = docName,
            onValueChange = { docName = it.take(48) },
            label = { Text("Nombre del documento (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { onExportPdf(docName, false) },
              enabled = !isBusy,
              modifier = Modifier.weight(1f).testTag("btn_guardar_pdf"),
            ) {
              Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Crear PDF", maxLines = 1)
            }
            if (scannedPages.size == 2) {
              FilledTonalButton(
                onClick = { onExportPdf(docName.ifBlank { "Cedula" }, true) },
                enabled = !isBusy,
                modifier = Modifier.weight(1f).testTag("btn_modo_cedula"),
              ) {
                Icon(Icons.Rounded.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Modo Cédula", maxLines = 1)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CameraPreviewSurface(
  onReady: (Camera, ImageCapture) -> Unit,
  onError: (String) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  AndroidView(
    modifier = Modifier.fillMaxSize(),
    factory = { ctx ->
      val previewView = PreviewView(ctx)
      val providerFuture = ProcessCameraProvider.getInstance(ctx)
      providerFuture.addListener(
        {
          runCatching {
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
            val selector =
              when {
                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                else -> throw IllegalStateException("No se detectó ninguna cámara disponible en este equipo.")
              }
            provider.unbindAll()
            val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            onReady(cam, capture)
          }.onFailure { err ->
            onError(err.message ?: "No se pudo iniciar la cámara; usa «Galería» como respaldo.")
          }
        },
        ContextCompat.getMainExecutor(context),
      )
      previewView
    },
  )
}
