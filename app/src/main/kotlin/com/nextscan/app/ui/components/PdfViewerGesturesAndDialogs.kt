package com.nextscan.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.nextscan.app.data.pdf.PdfReadAloudState
import com.nextscan.app.domain.model.PdfReadingLayoutMode
import com.nextscan.app.domain.model.PdfSearchHit
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState

/**
 * Aplica gestos multitáctiles al lienzo del Visor PDF Élite: toque simple para ocultar/mostrar
 * controles, doble toque para alternar zoom `1× <-> 2.5×` y pellizco suave (`1×..5×`) con paneo
 * acotado al área visible.
 */
fun Modifier.pdfViewerTouchGestures(
  currentPage0: Int,
  layoutMode: PdfReadingLayoutMode,
  getZoom: () -> Float,
  getOffsetX: () -> Float,
  getOffsetY: () -> Float,
  getViewportSize: () -> IntSize,
  onToggleControls: () -> Unit,
  onTransformChange: (zoom: Float, offsetX: Float, offsetY: Float) -> Unit,
): Modifier =
  this
    .pointerInput(currentPage0, layoutMode) {
      detectTapGestures(
        onTap = { onToggleControls() },
        onDoubleTap = {
          if (getZoom() > 1.05f) onTransformChange(1f, 0f, 0f)
          else onTransformChange(2.5f, getOffsetX(), getOffsetY())
        },
      )
    }
    .pointerInput(currentPage0, layoutMode) {
      awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
          val event = awaitPointerEvent()
          val pressedCount = event.changes.count { it.pressed }
          val curZoom = getZoom()
          if (pressedCount >= 2 || curZoom > 1.02f) {
            val gestureZoom = if (pressedCount >= 2) event.calculateZoom() else 1f
            val gesturePan = event.calculatePan()
            val nextZoom = (curZoom * gestureZoom).coerceIn(1f, 5f)
            if (nextZoom <= 1.02f) {
              onTransformChange(nextZoom, 0f, 0f)
            } else {
              val vp = getViewportSize()
              val maxX = (vp.width * (nextZoom - 1f)) * 0.5f
              val maxY = (vp.height * (nextZoom - 1f)) * 0.5f
              val nextX = (getOffsetX() + gesturePan.x).coerceIn(-maxX, maxX)
              val nextY = (getOffsetY() + gesturePan.y).coerceIn(-maxY, maxY)
              onTransformChange(nextZoom, nextX, nextY)
            }
            if (pressedCount >= 2 || gesturePan.getDistanceSquared() > 1f) {
              event.changes.forEach { it.consume() }
            }
          }
        } while (event.changes.any { it.pressed })
      }
    }

/** Columna superior del visor con la cápsula de acciones, búsqueda interactiva y barra de voz alta. */
@Composable
fun ViewerTopOverlaysStack(
  controlsVisible: Boolean,
  searchVisible: Boolean,
  showReadAloudBar: Boolean,
  title: String,
  currentPage1Based: Int,
  totalPages: Int,
  zoom: Float,
  isExternalQuickView: Boolean,
  isCurrentPageBookmarked: Boolean,
  searchQuery: String,
  searchHits: List<PdfSearchHit>,
  activeSearchHitIdx: Int,
  ttsState: PdfReadAloudState,
  hazeState: HazeState?,
  onResetZoom: () -> Unit,
  onOpenEditor: () -> Unit,
  onShare: () -> Unit,
  onPrint: () -> Unit,
  onDismiss: () -> Unit,
  onExportCurrentPageJpg: () -> Unit,
  onToggleSearch: () -> Unit,
  onToggleBookmark: () -> Unit,
  onOpenOutlineSheet: () -> Unit,
  onToggleReadAloud: () -> Unit,
  onSaveExternalToVault: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onPrevSearchHit: () -> Unit,
  onNextSearchHit: () -> Unit,
  onCloseSearch: () -> Unit,
  onTtsPlayOrResume: () -> Unit,
  onTtsPause: () -> Unit,
  onTtsStop: () -> Unit,
  onTtsSelectRate: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut()) {
      ViewerTopGlassCapsule(
        title = title,
        currentPage1Based = currentPage1Based,
        totalPages = totalPages,
        zoom = zoom,
        onResetZoom = onResetZoom,
        onOpenEditor = onOpenEditor,
        onShare = onShare,
        onPrint = onPrint,
        onDismiss = onDismiss,
        onExportCurrentPageJpg = onExportCurrentPageJpg,
        isExternalQuickView = isExternalQuickView,
        isCurrentPageBookmarked = isCurrentPageBookmarked,
        onToggleSearch = onToggleSearch,
        onToggleBookmark = onToggleBookmark,
        onOpenOutlineSheet = onOpenOutlineSheet,
        onToggleReadAloud = onToggleReadAloud,
        onSaveExternalToVault = onSaveExternalToVault,
        hazeState = hazeState,
      )
    }
    AnimatedVisibility(visible = searchVisible, enter = fadeIn(), exit = fadeOut()) {
      ViewerSearchOverlayBar(
        query = searchQuery,
        hits = searchHits,
        activeHitIndex = activeSearchHitIdx.coerceIn(0, (searchHits.size - 1).coerceAtLeast(0)),
        onQueryChange = onSearchQueryChange,
        onPrevHit = onPrevSearchHit,
        onNextHit = onNextSearchHit,
        onClose = onCloseSearch,
        hazeState = hazeState,
      )
    }
    AnimatedVisibility(visible = showReadAloudBar, enter = fadeIn(), exit = fadeOut()) {
      ViewerReadAloudBar(
        ttsState = ttsState,
        onPlayOrResume = onTtsPlayOrResume,
        onPause = onTtsPause,
        onStop = onTtsStop,
        onSelectRate = onTtsSelectRate,
        hazeState = hazeState,
      )
    }
  }
}

/**
 * Diálogo de confirmación explícita antes de salir hacia el navegador con una URL `https://`
 * encontrada dentro de un PDF (previene apertura silenciosa de enlaces externos).
 */
@Composable
fun PdfExternalLinkConfirmDialog(
  context: Context,
  safeUrl: String,
  onDismiss: () -> Unit,
) {
  val strings = nextScanStrings()
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(strings.tr("Abrir enlace externo", "Open external link")) },
    text = {
      Text(
        strings.tr(
          "Este PDF enlaza a:\n$safeUrl\n\n¿Deseas abrirlo en tu navegador?",
          "This PDF links to:\n$safeUrl\n\nOpen it in your browser?",
        ),
      )
    },
    confirmButton = {
      TextButton(
        onClick = {
          onDismiss()
          val verified = com.nextscan.app.data.pdf.PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl(safeUrl)
          if (verified != null) {
            runCatching {
              context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(verified)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
          }
        },
      ) { Text(strings.tr("Abrir", "Open")) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(strings.cancelButton) }
    },
  )
}
