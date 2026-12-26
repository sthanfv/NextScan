package com.nextscan.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.domain.model.PdfViewerRequest
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

/**
 * Visor PDF HD a pantalla completa con zoom fluido `1×–5×`, desplazamiento (`pan`) al ampliar,
 * página y rotación inicial configurables, modos Normal/Nocturno/Sepia y cierre determinista seguro.
 */
@Composable
fun PdfViewerDialog(
  document: PdfDocumentEntry,
  onDismiss: () -> Unit,
  initialPageIndex: Int = 0,
  previewExtraRotationDeg: Int = 0,
) {
  var session by remember(document.filePath) { mutableStateOf<PdfViewerSession?>(null) }
  var pageIndex by remember(document.filePath, initialPageIndex) {
    mutableIntStateOf(initialPageIndex.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0)))
  }
  var totalPages by remember(document.filePath) { mutableIntStateOf(document.pageCount) }
  var pageBitmap by remember(document.filePath) { mutableStateOf<Bitmap?>(null) }
  var errorText by remember(document.filePath) { mutableStateOf<String?>(null) }
  var readerTheme by remember { mutableStateOf(PdfReaderTheme.NORMAL) }
  var zoom by remember { mutableFloatStateOf(1f) }
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }
  var viewportSize by remember { mutableStateOf(IntSize.Zero) }

  // Cierre determinista en NonCancellable al salir de composición (cero fugas de descriptores nativos)
  LaunchedEffect(document.filePath) {
    val opened =
      PdfViewerSession.open(File(document.filePath)).fold(
        onSuccess = { it },
        onFailure = { err ->
          errorText = err.message ?: "No se pudo abrir el PDF."
          return@LaunchedEffect
        },
      )
    session = opened
    totalPages = opened.pageCount
    pageIndex = initialPageIndex.coerceIn(0, (opened.pageCount - 1).coerceAtLeast(0))
    try {
      awaitCancellation()
    } finally {
      session = null
      withContext(NonCancellable) { opened.close() }
    }
  }

  LaunchedEffect(session, pageIndex) {
    val active = session ?: return@LaunchedEffect
    zoom = 1f
    offsetX = 0f
    offsetY = 0f
    active.renderPage(pageIndex, targetWidthPx = 1400).fold(
      onSuccess = { bmp ->
        pageBitmap = bmp
        errorText = null
      },
      onFailure = { err -> errorText = err.message ?: "Error al dibujar la página." },
    )
  }

  val colorFilter =
    remember(readerTheme) {
      when (readerTheme) {
        PdfReaderTheme.NORMAL -> null
        PdfReaderTheme.NOCTURNO ->
          ColorFilter.colorMatrix(
            ColorMatrix(
              floatArrayOf(
                -1f, 0f, 0f, 0f, 245f,
                0f, -1f, 0f, 0f, 245f,
                0f, 0f, -1f, 0f, 245f,
                0f, 0f, 0f, 1f, 0f,
              ),
            ),
          )
        PdfReaderTheme.SEPIA ->
          ColorFilter.colorMatrix(
            ColorMatrix(
              floatArrayOf(
                0.96f, 0f, 0f, 0f, 10f,
                0f, 0.90f, 0f, 0f, 5f,
                0f, 0f, 0.78f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
              ),
            ),
          )
      }
    }

  val appliedRotation = if (pageIndex == initialPageIndex) previewExtraRotationDeg.toFloat() else 0f

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.fillMaxSize().testTag("visor_pdf_dialog"),
      color = MaterialTheme.colorScheme.background,
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_visor")) {
            Icon(Icons.Rounded.Close, contentDescription = "Cerrar visor")
          }
          Text(
            text = "${document.displayName} (${pageIndex + 1}/$totalPages)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              zoom = (zoom - 0.5f).coerceAtLeast(1f)
              if (zoom <= 1f) {
                offsetX = 0f
                offsetY = 0f
              }
            },
          ) {
            Icon(Icons.Rounded.ZoomOut, contentDescription = "Alejar")
          }
          IconButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(5f) }) {
            Icon(Icons.Rounded.ZoomIn, contentDescription = "Acercar")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PdfReaderTheme.entries.forEach { mode ->
            FilterChip(
              selected = readerTheme == mode,
              onClick = { readerTheme = mode },
              label = { Text(mode.label) },
            )
          }
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .background(Color(0xFF0F172A))
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
              detectTransformGestures { _, pan, gestureZoom, _ ->
                val nextZoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                zoom = nextZoom
                if (nextZoom <= 1.01f) {
                  offsetX = 0f
                  offsetY = 0f
                } else {
                  val maxX = (viewportSize.width * (nextZoom - 1f)) * 0.5f
                  val maxY = (viewportSize.height * (nextZoom - 1f)) * 0.5f
                  offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                  offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                }
              }
            },
          contentAlignment = Alignment.Center,
        ) {
          when {
            errorText != null -> Text(errorText!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            pageBitmap != null ->
              Image(
                bitmap = pageBitmap!!.asImageBitmap(),
                contentDescription = "Página ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                  scaleX = zoom
                  scaleY = zoom
                  translationX = offsetX
                  translationY = offsetY
                  rotationZ = appliedRotation
                },
              )
            else -> CircularProgressIndicator()
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Página anterior")
          }
          Text("Página ${pageIndex + 1} de $totalPages", style = MaterialTheme.typography.labelLarge)
          IconButton(onClick = { if (pageIndex < totalPages - 1) pageIndex++ }, enabled = pageIndex < totalPages - 1) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Página siguiente")
          }
        }
      }
    }
  }
}

/** Sobrecarga práctica que recibe directamente un [PdfViewerRequest]. */
@Composable
fun PdfViewerDialog(
  request: PdfViewerRequest,
  onDismiss: () -> Unit,
) {
  PdfViewerDialog(
    document = request.document,
    onDismiss = onDismiss,
    initialPageIndex = request.initialPageIndex,
    previewExtraRotationDeg = request.previewExtraRotationDeg,
  )
}
