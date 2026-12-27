package com.nextscan.app.ui.viewmodel

import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinador del **Modo Lote** en segundo plano:
 * - Mantiene una cola secuencial no bloqueante (`Channel`) para ráfagas continuas de cámara sin
 *   descartar fotogramas ni congelar el obturador, conservando el orden FIFO exacto.
 * - Ejecuta acciones de lote (`rotar 90°`, `filtro masivo`, `retoma en su lugar`, `limpiar`).
 */
internal class ScanBatchQueueCoordinator(
  private val scope: CoroutineScope,
  private val scanOps: ScanBatchOperations,
  private val repository: DocumentVaultRepository,
  private val uiState: MutableStateFlow<NextScanUiState>,
  private val onFailure: (Throwable, String) -> Unit,
) {
  private data class CaptureJob(
    val rawBytes: ByteArray,
    val filter: ScanFilterMode,
    val isBook: Boolean,
    val replacePageId: String?,
  )

  private val channel = Channel<CaptureJob>(capacity = MAX_PENDING_QUEUE)
  private val pendingCount = AtomicInteger(0)

  init {
    scope.launch {
      // Limpia temporales huérfanos de sesiones previas antes de procesar el primer trabajo (sin carreras de E/S).
      if (uiState.value.scannedPages.isEmpty()) repository.clearDrafts()
      for (job in channel) {
        try {
          val res =
            if (job.isBook && job.replacePageId == null) {
              scanOps.processBookSpread(job.rawBytes, job.filter)
            } else {
              scanOps.processIncomingImage(job.rawBytes, job.filter).map { listOf(it) }
            }
          res.fold(
            onSuccess = { added ->
              val oldReplaced = job.replacePageId?.let { id -> uiState.value.scannedPages.firstOrNull { it.id == id } }
              uiState.update { ScanBatchOperations.applyCapturedPages(it, added, job.isBook, job.filter, job.replacePageId) }
              if (oldReplaced != null) {
                repository.deleteDraftPaths(listOf(oldReplaced.rawImagePath, oldReplaced.processedJpegPath))
              }
            },
            onFailure = { err -> onFailure(err, "No se pudo procesar la página escaneada.") },
          )
        } finally {
          val left = pendingCount.decrementAndGet().coerceAtLeast(0)
          publishPendingCount(left)
        }
      }
    }
  }

  /** Encola una captura sin bloquear el obturador; devuelve un aviso de error si excede los límites seguros. */
  fun enqueueCapture(
    rawBytes: ByteArray,
    filterOverride: ScanFilterMode?,
    bookModeOverride: Boolean?,
  ): String? {
    val cur = uiState.value
    val replaceId = cur.retakingPageId
    val totalPlanned = cur.scannedPages.size + pendingCount.get()
    if (replaceId == null && totalPlanned >= ScanBatchOperations.MAX_BATCH_PAGES) {
      return "El lote alcanzó el máximo seguro de ${ScanBatchOperations.MAX_BATCH_PAGES} páginas. Guarda el PDF para continuar."
    }
    if (pendingCount.get() >= MAX_PENDING_QUEUE) {
      return "Espera un instante: hay demasiadas fotos pendientes en la cola del escáner."
    }
    val chosen = filterOverride ?: cur.activeFilter
    val isBook = (bookModeOverride ?: cur.bookModeEnabled) && replaceId == null
    val queued = channel.trySend(CaptureJob(rawBytes, chosen, isBook, replaceId)).isSuccess
    if (!queued) return "Espera un instante: hay demasiadas fotos pendientes en la cola del escáner."
    publishPendingCount(pendingCount.incrementAndGet())
    return null
  }

  /** Devuelve cuántas capturas siguen pendientes en la cola óptica. */
  fun currentPendingCount(): Int = pendingCount.get()

  /** Elimina una página del lote y borra sus archivos temporales en disco. */
  fun removePage(pageId: String) {
    val removed = uiState.value.scannedPages.firstOrNull { it.id == pageId }
    uiState.update { s ->
      s.copy(
        scannedPages = s.scannedPages.filterNot { p -> p.id == pageId },
        retakingPageId = if (s.retakingPageId == pageId) null else s.retakingPageId,
      )
    }
    if (removed != null) scope.launch { repository.deleteDraftPaths(listOf(removed.rawImagePath, removed.processedJpegPath)) }
  }

  /** Reordena una página dentro del lote activo. */
  fun movePage(index: Int, delta: Int) {
    val list = uiState.value.scannedPages.toMutableList()
    val dst = index + delta
    if (index !in list.indices || dst !in list.indices) return
    list.add(dst, list.removeAt(index))
    uiState.update { it.copy(scannedPages = list) }
  }

  /** Limpia el canal al cerrar el ViewModel para evitar fugas de corrutinas. */
  fun close() = channel.close()

  /** Resuelve acciones de lote locales o devuelve una especificación de tarea pesada para `launchBusyTask`. */
  fun resolveBatchTask(
    action: BatchScanAction,
  ): BatchHeavyTaskSpec? =
    when (action) {
      is BatchScanAction.StartRetake -> {
        uiState.update { it.copy(retakingPageId = action.pageId, statusMessage = "Enfoca y captura para reemplazar la página.") }
        null
      }
      BatchScanAction.CancelRetake -> {
        uiState.update { it.copy(retakingPageId = null) }
        null
      }
      BatchScanAction.ClearBatch -> {
        uiState.update {
          it.copy(scannedPages = emptyList(), retakingPageId = null, opticalAdvice = "", batchDocumentName = "", statusMessage = "Lote descartado.")
        }
        scope.launch { repository.clearDrafts() }
        null
      }
      is BatchScanAction.RotatePage90 -> {
        val target = uiState.value.scannedPages.firstOrNull { it.id == action.pageId } ?: return null
        BatchHeavyTaskSpec(
          busyLabel = "Rotando página 90°…",
          fallbackError = "No se pudo rotar la página.",
          execute = { _ ->
            scanOps.rotatePage90(target).map { rotated ->
              { s: NextScanUiState ->
                s.copy(
                  isBusy = false, busyMessage = "", errorMessage = null,
                  scannedPages = s.scannedPages.map { if (it.id == action.pageId) rotated else it },
                  statusMessage = "Página rotada 90°.",
                )
              }
            }
          },
        )
      }
      is BatchScanAction.ApplyFilterToAll -> {
        val pages = uiState.value.scannedPages.ifEmpty { return null }
        BatchHeavyTaskSpec(
          busyLabel = "Aplicando ${action.filter.label} a ${pages.size} hojas…",
          fallbackError = "No se pudo aplicar el filtro al lote.",
          execute = { onProgress ->
            scanOps.reprocessAllPagesFilter(pages, action.filter, onProgress = onProgress).map { updated ->
              { s: NextScanUiState ->
                s.copy(
                  isBusy = false, busyMessage = "", errorMessage = null,
                  activeFilter = action.filter, scannedPages = updated,
                  statusMessage = "Filtro ${action.filter.label} aplicado a todo el lote.",
                )
              }
            }
          },
        )
      }
    }

  private fun publishPendingCount(pending: Int) {
    uiState.update { s ->
      val msg =
        when {
          pending > 1 -> "Procesando lote ($pending fotos en cola)…"
          pending == 1 -> "Mejorando óptica de página…"
          else -> ""
        }
      s.copy(
        pendingBatchCaptures = pending,
        isBusy = pending > 0,
        busyMessage = if (pending > 0) msg else "",
      )
    }
  }

  companion object {
    const val MAX_PENDING_QUEUE = 12
  }
}

/** Especificación de operación pesada del Modo Lote (rotación o filtro masivo). */
internal data class BatchHeavyTaskSpec(
  val busyLabel: String,
  val fallbackError: String,
  val execute: suspend ((String) -> Unit) -> Result<(NextScanUiState) -> NextScanUiState>,
)
