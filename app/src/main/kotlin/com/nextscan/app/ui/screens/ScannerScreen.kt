package com.nextscan.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.nextscan.app.ui.components.ScannedBatchThumbCard
import com.nextscan.app.ui.components.ScannedPagePreviewDialog
import com.nextscan.app.ui.theme.NextScanGlassCard
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pantalla de escaneo profesional con diseño dividido responsivo, miniaturas reales con animación
 * `animateItem()`, vista previa + recorte 4 esquinas y perfiles de compresión (`< 2 MB`).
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
  onSelectFilter: (ScanFilterMode) -> Unit,
  onSelectExportProfile: (PdfExportProfile) -> Unit,
  onCapturedImageBytes: (ByteArray) -> Unit,
  onImportFromGallery: () -> Unit,
  onReprocessPage: (String, ScanFilterMode, DocumentQuadModel?) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (String) -> Unit,
  onExportPdf: (String, Boolean) -> Unit,
  onCameraError: (String) -> Unit,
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
  var inspectingPageId by remember { mutableStateOf<String?>(null) }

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
            onCameraError("Fallo al capturar (${exception.message ?: "error de cámara"}). Puedes usar «Galería».")
          }
        },
      )
    }
  }

  val controlsContent: @Composable (Modifier) -> Unit = { colMod ->
    ScannerControlsPanel(
      scannedPages = scannedPages,
      activeFilter = activeFilter,
      exportProfile = exportProfile,
      opticalAdvice = opticalAdvice,
      isBusy = isBusy,
      hasCameraPermission = hasCameraPermission,
      docName = docName,
      thumbnailLoader = thumbnailLoader,
      onDocNameChange = { docName = it.take(48) },
      onSelectFilter = onSelectFilter,
      onSelectExportProfile = onSelectExportProfile,
      onCapture = onCaptureClick,
      onImportFromGallery = onImportFromGallery,
      onInspectPage = { inspectingPageId = it },
      onMovePage = onMovePage,
      onRemovePage = onRemovePage,
      onExportPdf = onExportPdf,
      modifier = colMod,
    )
  }

  if (isWideLayout) {
    Row(
      modifier = modifier.fillMaxSize().padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      CameraViewportCard(
        hasCameraPermission = hasCameraPermission,
        torchEnabled = torchEnabled,
        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
        onToggleTorch = {
          val next = !torchEnabled
          torchEnabled = next
          runCatching { activeCamera?.cameraControl?.enableTorch(next) }
        },
        onCameraReady = { cam, cap ->
          activeCamera = cam
          imageCapture = cap
        },
        onCameraError = onCameraError,
        modifier = Modifier.weight(1.2f).fillMaxHeight(),
      )
      controlsContent(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()))
    }
  } else {
    Column(
      modifier = modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      CameraViewportCard(
        hasCameraPermission = hasCameraPermission,
        torchEnabled = torchEnabled,
        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
        onToggleTorch = {
          val next = !torchEnabled
          torchEnabled = next
          runCatching { activeCamera?.cameraControl?.enableTorch(next) }
        },
        onCameraReady = { cam, cap ->
          activeCamera = cam
          imageCapture = cap
        },
        onCameraError = onCameraError,
        modifier = Modifier.fillMaxWidth().height(260.dp),
      )
      controlsContent(Modifier.fillMaxWidth())
    }
  }

  val inspectedIndex = inspectingPageId?.let { id -> scannedPages.indexOfFirst { it.id == id } } ?: -1
  if (inspectedIndex in scannedPages.indices) {
    val page = scannedPages[inspectedIndex]
    ScannedPagePreviewDialog(
      page = page,
      pageNumber1Based = inspectedIndex + 1,
      thumbnailLoader = thumbnailLoader,
      isBusy = isBusy,
      onDismiss = { inspectingPageId = null },
      onChangeFilter = { newFilter -> onReprocessPage(page.id, newFilter, null) },
      onApplyQuad = { newQuad -> onReprocessPage(page.id, page.filterMode, newQuad) },
    )
  }
}

@Composable
private fun ScannerControlsPanel(
  scannedPages: List<ScannedPageItem>,
  activeFilter: ScanFilterMode,
  exportProfile: PdfExportProfile,
  opticalAdvice: String,
  isBusy: Boolean,
  hasCameraPermission: Boolean,
  docName: String,
  thumbnailLoader: PdfThumbnailLoader,
  onDocNameChange: (String) -> Unit,
  onSelectFilter: (ScanFilterMode) -> Unit,
  onSelectExportProfile: (PdfExportProfile) -> Unit,
  onCapture: () -> Unit,
  onImportFromGallery: () -> Unit,
  onInspectPage: (String) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (String) -> Unit,
  onExportPdf: (String, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Button(
        onClick = onCapture,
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

    if (scannedPages.isNotEmpty()) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Páginas en lote (${scannedPages.size}) • Toca una miniatura para recortar",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(scannedPages, key = { _, p -> p.id }) { index, page ->
              ScannedBatchThumbCard(
                index = index,
                total = scannedPages.size,
                page = page,
                thumbnailLoader = thumbnailLoader,
                onInspect = { onInspectPage(page.id) },
                onMove = { delta -> onMovePage(index, delta) },
                onRemove = { onRemovePage(page.id) },
                modifier = Modifier.animateItem(),
              )
            }
          }

          Text("Calidad / peso de exportación", style = MaterialTheme.typography.labelMedium)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PdfExportProfile.entries.size) { idx ->
              val prof = PdfExportProfile.entries[idx]
              FilterChip(
                selected = exportProfile == prof,
                onClick = { onSelectExportProfile(prof) },
                label = { Text(prof.label, maxLines = 1) },
              )
            }
          }

          OutlinedTextField(
            value = docName,
            onValueChange = onDocNameChange,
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
