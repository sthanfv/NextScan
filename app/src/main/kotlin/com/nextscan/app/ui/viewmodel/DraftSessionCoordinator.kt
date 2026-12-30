package com.nextscan.app.ui.viewmodel

import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Coordinador de sesión de borrador vivo y cola secuencial de tareas externas:
 * evita condiciones de carrera al abrir documentos pesados en el editor y protege
 * el historial binario Deshacer/Rehacer.
 */
internal class DraftSessionCoordinator(
  private val scope: CoroutineScope,
  private val draftManager: EditorWorkingDraftManager?,
  private val uiState: MutableStateFlow<NextScanUiState>,
) {
  private val pendingExternalQueue = ArrayDeque<() -> Unit>()
  private var draftInitJob: Job? = null

  /** Abre un documento en el editor preparando el borrador vivo en `Dispatchers.IO`. */
  fun openInEditor(entry: PdfDocumentEntry) {
    val cur = uiState.value
    if (cur.editorDocument != null && (cur.editorDocument.id == entry.id || cur.editorSourceDocument?.id == entry.id)) {
      uiState.update { it.copy(selectedTab = NextScanTab.EDITOR_PDF, viewerRequest = null, errorMessage = null) }
      return
    }
    val now = System.currentTimeMillis()
    val touched = entry.copy(updatedAtMs = now)
    val hadViewer = cur.viewerRequest != null
    uiState.update { PdfEditorMutationResolver.applyEditorOpenedState(it, touched, touched, draftManager != null, clearViewer = !hadViewer) }
    draftInitJob?.cancel()
    draftInitJob =
      scope.launch {
        val draftDoc =
          withContext(Dispatchers.IO) {
            runCatching { File(entry.filePath).setLastModified(now) }
            draftManager?.startSession(touched)?.getOrNull()
          }
        if (hadViewer) yield()
        uiState.update { s ->
          val nextDoc = if (draftDoc != null && s.editorSourceDocument?.id == touched.id) draftDoc else s.editorDocument
          s.copy(editorDocument = nextDoc, viewerRequest = if (hadViewer) null else s.viewerRequest)
        }
      }
  }

  /** Avanza o retrocede un paso en el historial estructural o binario del editor. */
  fun stepEditorHistory(isUndo: Boolean) {
    val s = uiState.value
    if (s.isBusy) return
    if (isUndo && s.editorUndoStack.isNotEmpty()) {
      uiState.update { it.undoEditorPages() }
      return
    }
    if (!isUndo && s.editorRedoStack.isNotEmpty()) {
      uiState.update { it.redoEditorPages() }
      return
    }
    val dm = draftManager ?: return
    val src = s.editorSourceDocument ?: return
    val busyMsg = if (isUndo) "Deshaciendo última edición…" else "Rehaciendo edición…"
    uiState.update { it.copy(isBusy = true, busyMessage = busyMsg, errorMessage = null) }
    scope.launch {
      try {
        val res = if (isUndo) dm.undoBinaryEdit(src, s.draftEditStepCount) else dm.redoBinaryEdit(src, s.draftEditStepCount)
        val msg = if (isUndo) "Edición anterior restaurada." else "Edición rehecha."
        if (res == null) {
          uiState.update { it.copy(isBusy = false, busyMessage = "") }
        } else {
          res.fold(
            onSuccess = { restored ->
              uiState.update { PdfEditorMutationResolver.applyBinaryStepRestoredState(it, restored, dm, if (isUndo) -1 else +1, msg) }
            },
            onFailure = { err ->
              uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = err.message ?: "No se pudo restaurar el historial.") }
            },
          )
        }
      } finally {
        drainNextIfIdle()
      }
    }
  }

  /** Espera a que termine cualquier inicialización pendiente del borrador antes de mutar bytes. */
  suspend fun awaitDraftReady() {
    draftInitJob?.let { if (it.isActive) it.join() }
  }

  /** Encola una tarea externa si ya existe otra en curso (hasta `MAX_QUEUED_TASKS`). */
  fun enqueueIfBusy(task: () -> Unit): Boolean {
    if (pendingExternalQueue.size >= MAX_QUEUED_TASKS) {
      uiState.update {
        it.copy(
          errorMessage = "Cola de tareas llena ($MAX_QUEUED_TASKS). Espera a que termine la operación actual.",
        )
      }
      return false
    }
    pendingExternalQueue.addLast(task)
    val count = pendingExternalQueue.size
    uiState.update { s ->
      val baseBusy = s.busyMessage.substringBefore(" (+").ifBlank { "Procesando…" }
      s.copy(
        busyMessage = "$baseBusy (+$count en cola)",
        statusMessage = "En cola ($count): se procesará al terminar la tarea actual.",
      )
    }
    return true
  }

  /** Añade el indicador de tareas pendientes en cola al mensaje de progreso activo. */
  fun formatBusyWithQueue(baseMessage: String): String {
    val clean = baseMessage.substringBefore(" (+")
    val queued = pendingExternalQueue.size
    return if (queued > 0) "$clean (+$queued en cola)" else clean
  }

  /** Despacha la siguiente tarea en cola cuando la operación actual finaliza. */
  fun drainNextIfIdle() {
    if (!uiState.value.isBusy && pendingExternalQueue.isNotEmpty()) {
      pendingExternalQueue.removeFirst()()
    }
  }

  companion object {
    internal const val MAX_QUEUED_TASKS = 8
  }
}
