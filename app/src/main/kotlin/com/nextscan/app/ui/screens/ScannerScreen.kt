package com.nextscan.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.nextscan.app.ui.components.ScannedPagePreviewDialog
import com.nextscan.app.ui.components.ScannerBatchReviewDialog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Escáner de cámara profesional a pantalla completa (`100 %`): visor inmersivo sin zonas negras
 * muertas, barra superior flotante (`←` + aviso óptico + linterna) y controles inferiores de cámara
 * real (tira de filtros + Galería + obturador circular blanco + miniatura/contador del lote).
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
      torchEnabled = torchEnabled,
      onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
      onToggleTorch = toggleTorch,
      onCameraReady = { cam, cap ->
        activeCamera = cam
        imageCapture = cap
      },
      onCameraError = onCameraError,
      modifier = Modifier.fillMaxSize(),
    )

    // Barra superior flotante sobre la cámara
    Row(
      modifier =
        Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent)))
          .statusBarsPadding()
          .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Surface(shape = CircleShape, color = Color(0x88141418)) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("btn_volver_documentos")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver a Documentos", tint = Color.White)
        }
      }
      if (opticalAdvice.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(50),
          color = Color(0xB81C1C21),
          modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp),
        ) {
          Text(
            text = opticalAdvice,
            color = Color.White,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
      }
      Surface(shape = CircleShape, color = Color(0x88141418)) {
        IconButton(onClick = toggleTorch) {
          Icon(
            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
            contentDescription = "Linterna",
            tint = if (torchEnabled) Color(0xFFFACC15) else Color.White,
          )
        }
      }
    }

    // Panel inferior flotante profesional: filtros + Galería + Obturador circular + Lote
    Column(
      modifier =
        Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000), Color(0xF2000000))))
          .navigationBarsPadding()
          .padding(top = 20.dp, bottom = if (isWideLayout) 16.dp else 18.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(ScanFilterMode.entries.size) { i ->
          val mode = ScanFilterMode.entries[i]
          val selected = activeFilter == mode
          Surface(
            shape = RoundedCornerShape(50),
            color = if (selected) MaterialTheme.colorScheme.primary else Color(0x881C1C21),
            border = if (selected) null else BorderStroke(0.7.dp, Color.White.copy(alpha = 0.20f)),
            modifier =
              Modifier
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.RadioButton) { onSelectFilter(mode) },
          ) {
            Text(
              text = mode.label,
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        // Botón Galería a la izquierda
        Surface(
          shape = CircleShape,
          color = Color(0x991C1C21),
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
          modifier = Modifier.size(52.dp),
        ) {
          IconButton(onClick = onImportFromGallery, enabled = !isBusy, modifier = Modifier.testTag("btn_galeria_escaner")) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Importar de galería", tint = Color.White)
          }
        }

        // Obturador circular profesional con doble anillo al centro
        Box(
          modifier =
            Modifier
              .size(76.dp)
              .clip(CircleShape)
              .border(3.dp, Color.White, CircleShape)
              .padding(6.dp)
              .clip(CircleShape)
              .background(if (isBusy || !hasCameraPermission) Color.White.copy(alpha = 0.45f) else Color.White)
              .clickable(enabled = !isBusy && hasCameraPermission, role = Role.Button, onClick = onCaptureClick)
              .testTag("btn_capturar_camara"),
        )

        // Miniatura del lote + contador + acción "Listo" a la derecha
        if (scannedPages.isEmpty()) {
          Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            Text("0", color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
          }
        } else {
          Box(
            modifier =
              Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                .clickable { showBatchDialog = true }
                .testTag("btn_revisar_lote"),
            contentAlignment = Alignment.Center,
          ) {
            lastThumb?.let { bmp ->
              Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Revisar lote de ${scannedPages.size} páginas",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            }
            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text("${scannedPages.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }
            }
            Surface(
              shape = RoundedCornerShape(topStart = 6.dp),
              color = Color(0xCC0A84FF),
              modifier = Modifier.align(Alignment.BottomEnd),
            ) {
              Icon(Icons.Rounded.Check, contentDescription = "Guardar lote", tint = Color.White, modifier = Modifier.size(16.dp))
            }
          }
        }
      }
    }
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
