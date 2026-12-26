package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.ScannedPageItem

/**
 * Visor de cámara CameraX con desvinculación segura (`unbindAll`) en `onDispose`
 * para evitar avisos `BufferQueue has been abandoned` al cambiar de pestaña.
 */
@Composable
fun CameraViewportCard(
  hasCameraPermission: Boolean,
  torchEnabled: Boolean,
  onRequestPermission: () -> Unit,
  onToggleTorch: () -> Unit,
  onCameraReady: (Camera, ImageCapture) -> Unit,
  onCameraError: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .clip(MaterialTheme.shapes.large)
      .background(Color(0xFF0F172A)),
  ) {
    if (hasCameraPermission) {
      CameraPreviewSurface(onReady = onCameraReady, onError = onCameraError)
      Surface(
        shape = MaterialTheme.shapes.small,
        color = Color.Black.copy(alpha = 0.45f),
        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
      ) {
        IconButton(onClick = onToggleTorch) {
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
        Button(onClick = onRequestPermission) { Text("Permitir cámara") }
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
  var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      runCatching { boundProvider?.unbindAll() }
      boundProvider = null
    }
  }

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
            boundProvider = provider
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

/** Tarjeta de miniatura real para una página capturada dentro del lote del escáner. */
@Composable
fun ScannedBatchThumbCard(
  index: Int,
  total: Int,
  page: ScannedPageItem,
  thumbnailLoader: PdfThumbnailLoader,
  onInspect: () -> Unit,
  onMove: (Int) -> Unit,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val thumb by produceState<Bitmap?>(initialValue = null, page.processedJpegPath) {
    value = thumbnailLoader.loadSampledImage(page.processedJpegPath, sampleSize = 4)
  }

  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = modifier.width(156.dp),
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(92.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surface)
          .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
          .clickable(onClick = onInspect)
          .testTag("thumb_scan_${page.id}"),
        contentAlignment = Alignment.Center,
      ) {
        val bmp = thumb
        if (bmp != null) {
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Miniatura página escaneada ${index + 1}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
      }
      Text("Pág. ${index + 1} • ${page.filterMode.label}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = { onMove(-1) }, enabled = index > 0) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Mover atrás", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = { onMove(1) }, enabled = index < total - 1) {
          Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Mover adelante", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onRemove) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = "Quitar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}
