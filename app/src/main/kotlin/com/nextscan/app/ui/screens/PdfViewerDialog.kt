package com.nextscan.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.ui.components.ViewerBottomGlassCapsule
import com.nextscan.app.ui.components.ViewerTopGlassCapsule
import com.nextscan.app.ui.components.buildReaderColorFilter
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Visor PDF HD a pantalla completa con swipe lateral fluido (`HorizontalPager`), precarga de hoja
 * vecina sin parpadeos, doble toque `1× ↔ 2.5×`, pellizco/pan hasta `5×`, toque simple inmersivo
 * y cápsulas flotantes Liquid Glass con cierre determinista seguro de `PdfViewerSession`.
 */
@Composable
fun PdfViewerDialog(
  document: PdfDocumentEntry,
  onDismiss: () -> Unit,
  onOpenEditor: () -> Unit = {},
  onShare: () -> Unit = {},
  onPrint: () -> Unit = {},
  onExportPageJpg: (Int) -> Unit = {},
  onExtractPageOcr: (Int) -> Unit = {},
  initialPageIndex: Int = 0,
  previewExtraRotationDeg: Int = 0,
) {
  val context = LocalContext.current
  val strings = nextScanStrings()
  val scope = rememberCoroutineScope()
  var session by remember(document.filePath) { mutableStateOf<PdfViewerSession?>(null) }
  var totalPages by remember(document.filePath) { mutableIntStateOf(document.pageCount.coerceAtLeast(1)) }
  val pageBitmaps = remember(document.filePath) { mutableStateMapOf<Int, Bitmap>() }
  val pageErrors = remember(document.filePath) { mutableStateMapOf<Int, String>() }
  var sessionError by remember(document.filePath) { mutableStateOf<String?>(null) }
  var readerTheme by remember { mutableStateOf(PdfReaderTheme.NORMAL) }
  var controlsVisible by remember { mutableStateOf(true) }
  var zoom by remember { mutableFloatStateOf(1f) }
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }
  var viewportSize by remember { mutableStateOf(IntSize.Zero) }

  val safeInitialPage = initialPageIndex.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
  val pagerState = rememberPagerState(initialPage = safeInitialPage, pageCount = { totalPages.coerceAtLeast(1) })

  // Cierre determinista en NonCancellable al salir de composición (cero fugas de descriptores nativos)
  LaunchedEffect(document.filePath) {
    if (!DocumentVaultRepository.isPathConfinedToVault(context, document.filePath)) {
      sessionError = "Ruta fuera de la biblioteca privada de NextScan."
      return@LaunchedEffect
    }
    val opened =
      PdfViewerSession.open(File(document.filePath)).fold(
        onSuccess = { it },
        onFailure = { err ->
          sessionError = err.message ?: "No se pudo abrir el PDF."
          return@LaunchedEffect
        },
      )
    session = opened
    sessionError = null
    totalPages = opened.pageCount.coerceAtLeast(1)
    try {
      awaitCancellation()
    } finally {
      session = null
      pageBitmaps.clear()
      pageErrors.clear()
      withContext(NonCancellable) { opened.close() }
    }
  }

  LaunchedEffect(pagerState.currentPage) {
    zoom = 1f
    offsetX = 0f
    offsetY = 0f
    val current = pagerState.currentPage
    pageBitmaps.keys.filter { abs(it - current) > 2 }.forEach { pageBitmaps.remove(it) }
  }

  val colorFilter = remember(readerTheme) { buildReaderColorFilter(readerTheme) }
  val glassTier = LocalGlassTier.current
  val viewerHazeState = rememberHazeState(blurEnabled = glassTier == GlassTier.REAL)

  LaunchedEffect(glassTier) {
    viewerHazeState.blurEnabled = (glassTier == GlassTier.REAL)
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    ProvideNextScanDisplayProfile {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0D))
            .testTag("visor_pdf_dialog"),
      ) {
      HorizontalPager(
        state = pagerState,
        userScrollEnabled = zoom <= 1.02f,
        beyondViewportPageCount = 1,
        modifier =
          Modifier
            .fillMaxSize()
            .then(if (glassTier == GlassTier.REAL) Modifier.hazeSource(state = viewerHazeState) else Modifier)
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(pagerState.currentPage) {
              detectTapGestures(
                onTap = { controlsVisible = !controlsVisible },
                onDoubleTap = {
                  if (zoom > 1.05f) {
                    zoom = 1f
                    offsetX = 0f
                    offsetY = 0f
                  } else {
                    zoom = 2.5f
                  }
                },
              )
            }
            .pointerInput(pagerState.currentPage) {
              awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                  val event = awaitPointerEvent()
                  val pressedCount = event.changes.count { it.pressed }
                  if (pressedCount >= 2 || zoom > 1.02f) {
                    val gestureZoom = if (pressedCount >= 2) event.calculateZoom() else 1f
                    val gesturePan = event.calculatePan()
                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                    zoom = nextZoom
                    if (nextZoom <= 1.02f) {
                      offsetX = 0f
                      offsetY = 0f
                    } else {
                      val maxX = (viewportSize.width * (nextZoom - 1f)) * 0.5f
                      val maxY = (viewportSize.height * (nextZoom - 1f)) * 0.5f
                      offsetX = (offsetX + gesturePan.x).coerceIn(-maxX, maxX)
                      offsetY = (offsetY + gesturePan.y).coerceIn(-maxY, maxY)
                    }
                    if (pressedCount >= 2 || gesturePan.getDistanceSquared() > 1f) {
                      event.changes.forEach { it.consume() }
                    }
                  }
                } while (event.changes.any { it.pressed })
              }
            }
            .testTag("visor_pdf_pager"),
      ) { pageIdx ->
        LaunchedEffect(session, pageIdx) {
          val active = session ?: return@LaunchedEffect
          if (pageBitmaps[pageIdx] != null) return@LaunchedEffect
          active.renderPage(pageIdx, targetWidthPx = 1400).fold(
            onSuccess = { bmp ->
              pageBitmaps[pageIdx] = bmp
              pageErrors.remove(pageIdx)
            },
            onFailure = { err -> pageErrors[pageIdx] = err.message ?: strings.tr("Error al dibujar la página.", "Error rendering page.") },
          )
        }

        val isCurrent = pageIdx == pagerState.currentPage
        val appliedRotation = if (pageIdx == safeInitialPage) previewExtraRotationDeg.toFloat() else 0f
        val bmp = pageBitmaps[pageIdx]

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          val activeError = sessionError ?: pageErrors[pageIdx]
          when {
            bmp != null ->
              Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = strings.tr("Página ${pageIdx + 1}", "Page ${pageIdx + 1}"),
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier =
                  Modifier.fillMaxSize().graphicsLayer {
                    scaleX = if (isCurrent) zoom else 1f
                    scaleY = if (isCurrent) zoom else 1f
                    translationX = if (isCurrent) offsetX else 0f
                    translationY = if (isCurrent) offsetY else 0f
                    rotationZ = appliedRotation
                  },
              )
            activeError != null ->
              Text(text = activeError, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(20.dp))
            else ->
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Text(
                  text = if (strings.isEnglish) "Rendering page ${pageIdx + 1}…" else "Renderizando página ${pageIdx + 1}…",
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White.copy(alpha = 0.82f),
                )
              }
          }
        }
      }

      AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter),
      ) {
        ViewerTopGlassCapsule(
          title = document.displayName,
          currentPage1Based = pagerState.currentPage + 1,
          totalPages = totalPages,
          zoom = zoom,
          onResetZoom = {
            zoom = 1f
            offsetX = 0f
            offsetY = 0f
          },
          onOpenEditor = {
            onOpenEditor()
          },
          onShare = onShare,
          onPrint = onPrint,
          onDismiss = onDismiss,
          onExportCurrentPageJpg = { onExportPageJpg(pagerState.currentPage) },
          hazeState = if (glassTier == GlassTier.REAL) viewerHazeState else null,
        )
      }

      AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter),
      ) {
        ViewerBottomGlassCapsule(
          readerTheme = readerTheme,
          currentPage0Based = pagerState.currentPage,
          totalPages = totalPages,
          onSelectTheme = { readerTheme = it },
          onJumpToPage = { idx -> scope.launch { pagerState.scrollToPage(idx) } },
          onExportCurrentPageJpg = { onExportPageJpg(pagerState.currentPage) },
          onPrevPage = {
            if (pagerState.currentPage > 0) {
              scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
            }
          },
          onNextPage = {
            if (pagerState.currentPage < totalPages - 1) {
              scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
            }
          },
          onExtractPageOcr = { onExtractPageOcr(pagerState.currentPage) },
          hazeState = if (glassTier == GlassTier.REAL) viewerHazeState else null,
        )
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
  onOpenEditor: () -> Unit = {},
  onShare: () -> Unit = {},
  onPrint: () -> Unit = {},
  onExportPageJpg: (Int) -> Unit = {},
  onExtractPageOcr: (Int) -> Unit = {},
) {
  PdfViewerDialog(
    document = request.document,
    onDismiss = onDismiss,
    onOpenEditor = onOpenEditor,
    onShare = onShare,
    onPrint = onPrint,
    onExportPageJpg = onExportPageJpg,
    onExtractPageOcr = onExtractPageOcr,
    initialPageIndex = request.initialPageIndex,
    previewExtraRotationDeg = request.previewExtraRotationDeg,
  )
}
