package com.nextscan.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceSnapshot
import com.nextscan.app.data.pdf.PdfViewerPageSource
import com.nextscan.app.data.storage.DocumentVaultRepository
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Controlador de ciclo de vida y caché de renderizado del Visor PDF Élite.
 * Centraliza la apertura asíncrona de [PdfViewerPageSource], control generacional anti-carreras
 * al alternar recorte de márgenes, purga de bitmaps fuera de ventana en lectura continua y
 * seguimiento del análisis de texto en segundo plano para TTS/Reflow.
 */
@Stable
class PdfViewerRenderController(
  initialPageCount: Int,
  private val scope: CoroutineScope,
  private val onBitmapCacheKeysChanged: ((Set<Int>) -> Unit)? = null,
) {
  var session by mutableStateOf<PdfViewerPageSource?>(null)
    internal set
  var totalPages by mutableIntStateOf(initialPageCount.coerceAtLeast(1))
    internal set
  val pageBitmaps = mutableStateMapOf<Int, Bitmap>()
  val pageErrors = mutableStateMapOf<Int, String>()
  var renderGeneration by mutableIntStateOf(0)
    internal set
  var sessionError by mutableStateOf<String?>(null)
    internal set
  var intelligence by mutableStateOf(PdfDocumentIntelligenceSnapshot(initialPageCount))
    internal set
  var isAnalyzingIntelligence by mutableStateOf(true)
    internal set

  val isSessionReady: Boolean
    get() = session != null

  private val renderJobs = mutableMapOf<Int, Job>()

  /** Solicita el renderizado de [pageIdx] descartando resultados de generaciones previas. */
  fun requestRender(pageIdx: Int, autoCropMargins: Boolean, fallbackError: String) {
    val active = session ?: return
    if (pageBitmaps[pageIdx] != null || renderJobs[pageIdx]?.isActive == true) return
    val reqGeneration = renderGeneration
    val job =
      scope.launch {
        active.renderPage(pageIdx, targetWidthPx = 1400, autoCropMargins = autoCropMargins).fold(
          onSuccess = { bmp ->
            if (renderGeneration == reqGeneration && session === active) {
              pageBitmaps[pageIdx] = bmp
              pageErrors.remove(pageIdx)
              onBitmapCacheKeysChanged?.invoke(pageBitmaps.keys.toSet())
            }
          },
          onFailure = { err ->
            if (renderGeneration == reqGeneration && session === active) {
              pageErrors[pageIdx] = err.message ?: fallbackError
            }
          },
        )
      }
    renderJobs[pageIdx] = job
    job.invokeOnCompletion { if (renderJobs[pageIdx] === job) renderJobs.remove(pageIdx) }
  }

  /**
   * Cancela trabajos en vuelo y limpia los bitmaps de forma síncrona antes de cambiar
   * `autoCropMargins`, eliminando cualquier condición de carrera con los `LaunchedEffect` hijos.
   */
  fun invalidateForAutoCropChange() {
    cancelAllJobs()
    pageBitmaps.clear()
    pageErrors.clear()
    renderGeneration++
    onBitmapCacheKeysChanged?.invoke(emptySet())
  }

  /** Purga bitmaps y trabajos en vuelo fuera de la ventana activa para evitar fugas de RAM. */
  fun pruneDistantPages(currentPage0: Int, keepRadius: Int = 3) {
    val staleJobs = renderJobs.keys.filter { abs(it - currentPage0) > keepRadius }
    staleJobs.forEach { key -> renderJobs.remove(key)?.cancel() }
    pruneDistantPageBitmaps(pageBitmaps, currentPage0, keepRadius)
    onBitmapCacheKeysChanged?.invoke(pageBitmaps.keys.toSet())
  }

  internal fun clearAllState() {
    session = null
    cancelAllJobs()
    pageBitmaps.clear()
    pageErrors.clear()
    onBitmapCacheKeysChanged?.invoke(emptySet())
  }

  private fun cancelAllJobs() {
    renderJobs.values.forEach { it.cancel() }
    renderJobs.clear()
  }
}

/** Recuerda y vincula el ciclo de vida de [PdfViewerRenderController] al archivo PDF abierto. */
@Composable
fun rememberPdfViewerRenderController(
  context: Context,
  filePath: String,
  initialPageCount: Int,
  sessionOpener: suspend (File) -> Result<PdfViewerPageSource>,
  intelligenceAnalyzer: suspend (File) -> Result<PdfDocumentIntelligenceSnapshot>,
  onBitmapCacheKeysChanged: ((Set<Int>) -> Unit)? = null,
): PdfViewerRenderController {
  val scope = rememberCoroutineScope()
  val controller = remember(filePath) {
    PdfViewerRenderController(initialPageCount, scope, onBitmapCacheKeysChanged)
  }

  // Apertura segura, análisis de texto/enlaces en paralelo y cierre determinista en NonCancellable
  LaunchedEffect(filePath) {
    controller.isAnalyzingIntelligence = true
    if (!DocumentVaultRepository.isPathAllowedForViewer(context, filePath)) {
      controller.sessionError = "Ruta fuera de la biblioteca privada de NextScan."
      controller.isAnalyzingIntelligence = false
      return@LaunchedEffect
    }
    val pdfFile = File(filePath)
    val opened =
      sessionOpener(pdfFile).fold(
        onSuccess = { it },
        onFailure = { err ->
          controller.sessionError = err.message ?: "No se pudo abrir el PDF."
          controller.isAnalyzingIntelligence = false
          return@LaunchedEffect
        },
      )
    controller.session = opened
    controller.sessionError = null
    controller.totalPages = opened.pageCount.coerceAtLeast(1)
    controller.renderGeneration++
    launch {
      try {
        intelligenceAnalyzer(pdfFile).onSuccess { snap -> controller.intelligence = snap }
      } finally {
        controller.isAnalyzingIntelligence = false
      }
    }
    try {
      awaitCancellation()
    } finally {
      controller.clearAllState()
      withContext(NonCancellable) { opened.close() }
    }
  }

  return controller
}
