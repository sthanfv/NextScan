package com.nextscan.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.domain.model.ScanFilterMode
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel principal de NextScan: coordina escaneo óptico, modo libro, compilación multipágina
 * bajo concurrencia controlada ([ProcessingScheduler]), biblioteca con carpetas, OCR local y editor PDF.
 */
class NextScanViewModel(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val perfProfile: DevicePerformanceProfile,
  private val scheduler: ProcessingScheduler = ProcessingScheduler(perfProfile),
  private val ocrEngine: OfflineOcrEngine? = null,
  initialBiometricLock: Boolean = false,
  ocrPageExtractor: (suspend (String, Int) -> Result<String>)? = null,
) : ViewModel() {

  private val pdfOps = PdfDocumentOperations(engine, repository, scheduler, perfProfile.isLowRamTier)
  private val scanOps = ScanBatchOperations(engine, repository, perfProfile, scheduler)
  private val vaultOps = VaultLibraryOperations(repository, ocrEngine, scheduler, perfProfile.isLowRamTier, ocrPageExtractor)
  private val pendingExternalQueue = ArrayDeque<() -> Unit>()
  private val _uiState = MutableStateFlow(NextScanUiState(biometricLockEnabled = initialBiometricLock))
  val uiState: StateFlow<NextScanUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      val snap = vaultOps.loadSnapshot()
      _uiState.update { it.copy(documents = snap.documents, trashedDocuments = snap.trashedDocuments, ocrIndex = snap.ocrIndex) }
    }
    viewModelScope.launch {
      repository.loadDefaultSignaturePng()?.let { sig -> _uiState.update { it.copy(savedSignature = SignaturePngAsset(sig)) } }
    }
  }

  fun selectTab(tab: NextScanTab) = _uiState.update { it.copy(selectedTab = tab, errorMessage = null) }

  fun updateScanConfig(
    filter: ScanFilterMode? = null,
    exportProfile: PdfExportProfile? = null,
    bookMode: Boolean? = null,
    autoCapture: Boolean? = null,
  ) = _uiState.update {
    it.copy(
      activeFilter = filter ?: it.activeFilter, exportProfile = exportProfile ?: it.exportProfile,
      bookModeEnabled = bookMode ?: it.bookModeEnabled, autoCaptureEnabled = autoCapture ?: it.autoCaptureEnabled,
    )
  }

  fun clearNotifications() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }

  /** Reporta un aviso de estado o un error visible al usuario (cero fallas silenciosas). */
  fun reportNotice(message: String, isError: Boolean = false) {
    val clean = message.trim().ifBlank { "Ocurrió un problema inesperado. Intenta de nuevo." }
    if (isError) _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = clean) }
    else _uiState.update { it.copy(statusMessage = clean, errorMessage = null) }
  }

  /** Procesa una captura normal o en Modo Libro (divide en 2 páginas) bajo presupuesto acotado de CPU/RAM. */
  fun addImageBytesToScanBatch(rawBytes: ByteArray, filterOverride: ScanFilterMode? = null, bookMode: Boolean? = null) {
    val chosenFilter = filterOverride ?: _uiState.value.activeFilter
    val useBookMode = bookMode ?: _uiState.value.bookModeEnabled
    val busy = if (useBookMode) "Dividiendo páginas del libro y mejorando óptica…" else "Analizando óptica y mejorando página…"
    launchBusyTask(busy, "No se pudo procesar la página escaneada.", {
      if (useBookMode) scanOps.processBookSpread(rawBytes, chosenFilter)
      else scanOps.processIncomingImage(rawBytes, chosenFilter).map { listOf(it) }
    }) { added ->
      _uiState.update { s ->
        val msg =
          if (useBookMode) "Modo Libro: 2 páginas añadidas (${chosenFilter.label})."
          else "Página ${s.scannedPages.size + 1} procesada (${added.first().filterMode.label})."
        s.copy(
          isBusy = false, busyMessage = "", scannedPages = s.scannedPages + added,
          opticalAdvice = added.last().adviceEs, errorMessage = null, statusMessage = msg,
        )
      }
    }
  }

  /** Importa y procesa múltiples imágenes de una en una con cola segura si ya hay otra tarea en curso. */
  fun importImageUris(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val chosenFilter = _uiState.value.activeFilter
    launchBusyTask("Verificando fotos seleccionadas…", "No se pudieron importar las fotos seleccionadas.", queueIfBusy = true, block = {
      scanOps.importImageUrisBatch(uris, chosenFilter, onProgress = ::updateBusyProgress)
    }) { added ->
      val unit = if (added.size == 1) "página añadida" else "páginas añadidas"
      _uiState.update {
        it.copy(
          isBusy = false, busyMessage = "", scannedPages = it.scannedPages + added,
          opticalAdvice = added.last().adviceEs, errorMessage = null, statusMessage = "${added.size} $unit al lote.",
        )
      }
    }
  }

  /** Reprocesa una página del lote con un nuevo filtro o recorte manual de 4 esquinas. */
  fun reprocessScannedPage(pageId: String, newFilter: ScanFilterMode, newQuad: DocumentQuadModel? = null) {
    val target = _uiState.value.scannedPages.firstOrNull { it.id == pageId } ?: return
    val busy = if (newQuad != null) "Aplicando recorte y ${newFilter.label}…" else "Aplicando filtro ${newFilter.label}…"
    launchBusyTask(busy, "No se pudo reprocesar la página.", { scanOps.reprocessPage(target, newFilter, newQuad) }) { updated ->
      _uiState.update { s ->
        s.copy(
          isBusy = false, busyMessage = "", errorMessage = null,
          scannedPages = s.scannedPages.map { if (it.id == pageId) updated else it },
          statusMessage = if (newQuad != null) "Recorte y filtro actualizados." else "Filtro actualizado a ${newFilter.label}.",
        )
      }
    }
  }

  fun removeScannedPage(pageId: String) {
    val removed = _uiState.value.scannedPages.firstOrNull { it.id == pageId }
    _uiState.update { it.copy(scannedPages = it.scannedPages.filterNot { p -> p.id == pageId }) }
    if (removed != null) viewModelScope.launch { repository.deleteDraftPaths(listOf(removed.rawImagePath, removed.processedJpegPath)) }
  }

  fun moveScannedPage(index: Int, delta: Int) {
    val list = _uiState.value.scannedPages.toMutableList()
    val dst = index + delta
    if (index !in list.indices || dst !in list.indices) return
    list.add(dst, list.removeAt(index)); _uiState.update { it.copy(scannedPages = list) }
  }

  /** Compila las páginas capturadas en un PDF multipágina A4 (o Modo Cédula) y lo guarda localmente. */
  fun exportScanBatchToPdf(documentName: String, idCardMode: Boolean = false) {
    val pages = _uiState.value.scannedPages
    if (pages.isEmpty()) return
    if (idCardMode && pages.size != 2) { reportNotice("Modo Cédula requiere exactamente 2 páginas (frente y reverso).", isError = true); return }
    val profile = _uiState.value.exportProfile
    val busy = if (idCardMode) "Armando hoja A4 de cédula…" else "Compilando PDF (${profile.label})…"
    launchBusyTask(busy, "No se pudo crear el archivo PDF.", {
      scanOps.exportBatch(pages, documentName, idCardMode, profile, onProgress = ::updateBusyProgress)
    }) { entry ->
      repository.clearDrafts()
      val docs = repository.listSavedDocuments()
      _uiState.update {
        it.copy(
          isBusy = false, busyMessage = "", scannedPages = emptyList(), opticalAdvice = "",
          documents = docs, selectedTab = NextScanTab.DOCUMENTOS,
          statusMessage = "PDF guardado: ${entry.displayName} (${entry.pageCount} pág.).", errorMessage = null,
        )
      }
    }
  }

  /** Compila archivos de imágenes capturadas directamente en un PDF multipágina guardado localmente. */
  fun compileImageFilesToPdf(imageFiles: List<File>, documentName: String) {
    if (imageFiles.isEmpty()) { reportNotice("Selecciona al menos una imagen capturada para compilar el PDF.", isError = true); return }
    val profile = _uiState.value.exportProfile
    runDocumentMutation("Compilando PDF multipágina…", "No se pudo compilar el PDF multipágina.") {
      scanOps.compileCapturedImageFilesToLocalPdf(imageFiles, documentName, profile, onProgress = ::updateBusyProgress)
    }
  }

  /** Importa uno o varios PDFs externos (en cola segura si hay otra tarea en curso) y opcionalmente abre el visor. */
  fun importExternalPdfUris(uris: List<Uri>, openInViewer: Boolean = true) {
    if (uris.isEmpty()) return
    val label = if (uris.size > 1) "Verificando y uniendo ${uris.size} documentos…" else "Verificando documento…"
    runDocumentMutation(label, "No se pudo abrir el documento elegido.", openViewerOnSuccess = openInViewer, queueIfBusy = true) {
      pdfOps.importAndMergeExternalUris(uris, onProgress = ::updateBusyProgress)
    }
  }

  fun openViewer(entry: PdfDocumentEntry, initialPageIndex: Int = 0, previewExtraRotationDeg: Int = 0) {
    val safePage = initialPageIndex.coerceIn(0, (entry.pageCount - 1).coerceAtLeast(0))
    val now = System.currentTimeMillis()
    val touched = entry.copy(updatedAtMs = now)
    _uiState.update { s ->
      s.copy(
        documents = s.documents.map { if (it.id == entry.id) touched else it },
        viewerRequest = PdfViewerRequest(touched, safePage, previewExtraRotationDeg), errorMessage = null,
      )
    }
    viewModelScope.launch { runCatching { File(entry.filePath).setLastModified(now) } }
  }

  fun closeViewer() = _uiState.update { it.copy(viewerRequest = null) }

  fun openInEditor(entry: PdfDocumentEntry) {
    val now = System.currentTimeMillis()
    val touched = entry.copy(updatedAtMs = now)
    _uiState.update { s ->
      s.copy(
        documents = s.documents.map { if (it.id == entry.id) touched else it }, editorDocument = touched,
        editorPages = PdfEditorMutationResolver.buildInitialEditorPages(entry.pageCount),
        editorUndoStack = emptyList(), editorRedoStack = emptyList(), selectedTab = NextScanTab.EDITOR_PDF, errorMessage = null,
      )
    }
    viewModelScope.launch { runCatching { File(entry.filePath).setLastModified(now) } }
  }

  fun moveEditorPage(index: Int, delta: Int) {
    val list = _uiState.value.editorPages.toMutableList()
    val dst = index + delta
    if (index !in list.indices || dst !in list.indices) return
    list.add(dst, list.removeAt(index))
    _uiState.update { it.withEditorPagesChange(list) }
  }

  fun rotateEditorPage(uid: String) = _uiState.update { s ->
    s.withEditorPagesChange(s.editorPages.map { p -> if (p.uid == uid) p.copy(extraRotationDeg = (p.extraRotationDeg + 90) % 360) else p })
  }

  fun removeEditorPage(uid: String) {
    if (_uiState.value.editorPages.size <= 1) {
      reportNotice("El documento debe conservar al menos una página.", isError = true); return
    }
    _uiState.update { s -> s.withEditorPagesChange(s.editorPages.filterNot { p -> p.uid == uid }) }
  }

  /** Guarda los cambios estructurales (orden/rotación/duplicado/eliminación) sin rasterizar el PDF. */
  fun saveEditedPdf() {
    val doc = _uiState.value.editorDocument ?: return
    val specs = _uiState.value.editorPages
    if (specs.isEmpty()) return
    runDocumentMutation("Aplicando cambios estructurales al PDF…", "No se pudieron guardar los cambios.", reloadEditor = true) {
      pdfOps.saveReorderedPdf(doc, specs)
    }
  }

  /** Ejecuta herramientas del Editor PDF: Deshacer/Rehacer, comprimir, OCR, firmar, anotar o extraer. */
  fun performEditorTool(action: PdfEditorToolAction) {
    if (action is PdfEditorToolAction.Undo) { _uiState.update { it.undoEditorPages() }; return }
    if (action is PdfEditorToolAction.Redo) { _uiState.update { it.redoEditorPages() }; return }
    val doc = _uiState.value.editorDocument ?: return
    when (action) {
      is PdfEditorToolAction.DuplicatePage -> duplicateEditorPage(action.uid)
      PdfEditorToolAction.AppendScanBatch -> appendScanBatchToEditor(doc)
      is PdfEditorToolAction.ExtractOcrText -> runOcrOnPage(doc, action.pageIndex0Based)
      else ->
        PdfEditorMutationResolver.resolve(action, doc, pdfOps, repository) { png ->
          _uiState.update { it.copy(savedSignature = SignaturePngAsset(png)) }
        }?.let { spec ->
          runDocumentMutation(spec.busyLabel, spec.fallbackError, reloadEditor = spec.reloadEditor, block = spec.execute)
        }
    }
  }

  /** Ejecuta acciones de biblioteca: carpetas, orden, respaldo ZIP, papelera, biometría e índice OCR. */
  fun performLibraryAction(action: LibraryAction) {
    when (action) {
      is LibraryAction.SelectFolder -> _uiState.update { it.copy(selectedFolder = action.folder) }
      is LibraryAction.SelectSortOrder -> _uiState.update { it.copy(sortOrder = action.sortOrder) }
      is LibraryAction.SetBiometricLockEnabled -> _uiState.update { it.copy(biometricLockEnabled = action.enabled) }
      LibraryAction.DismissOcrDialog -> _uiState.update { it.copy(ocrResultDialog = null) }
      is LibraryAction.ExtractOcrFromDocument -> runOcrOnPage(action.document, action.pageIndex0Based)
      is LibraryAction.MoveToFolder -> viewModelScope.launch {
        repository.setDocumentFolder(action.document.id, action.folder)
        val docs = repository.listSavedDocuments()
        _uiState.update { it.copy(documents = docs, statusMessage = "Movido a: ${action.folder.ifBlank { "Sin carpeta" }}.") }
      }
      else -> {
        vaultOps.resolveVaultTask(action, _uiState.value)?.let { spec ->
          launchBusyTask(spec.busyLabel, spec.fallbackError, { spec.execute(::updateBusyProgress) }, queueIfBusy = spec.queueIfBusy) { reducer ->
            _uiState.update(reducer)
          }
          return
        }
        PdfEditorMutationResolver.resolveLibrary(action, pdfOps, repository)?.let { spec ->
          val renamedFromId = (action as? LibraryAction.RenameDocument)?.document?.id
          runDocumentMutation(spec.busyLabel, spec.fallbackError, renamedFromId = renamedFromId, block = spec.execute)
        }
      }
    }
  }

  fun toggleMergeSelection(docId: String) = _uiState.update { s ->
    s.copy(selectedMergeIds = if (docId in s.selectedMergeIds) s.selectedMergeIds - docId else s.selectedMergeIds + docId)
  }

  /** Une los PDFs marcados en la biblioteca en un solo documento sin perder calidad vectorial. */
  fun mergeSelectedDocuments() {
    val selected = _uiState.value.documents.filter { it.id in _uiState.value.selectedMergeIds }
    if (selected.size < 2) { reportNotice("Selecciona al menos 2 PDFs para unirlos.", isError = true); return }
    runDocumentMutation("Uniendo ${selected.size} documentos PDF…", "No se pudieron unir los archivos PDF.", clearMerge = true) {
      pdfOps.mergeDocuments(selected, onProgress = ::updateBusyProgress)
    }
  }

  /** Mueve el documento seleccionado a la papelera temporal de 30 días. */
  fun deleteDocument(entry: PdfDocumentEntry) {
    viewModelScope.launch {
      vaultOps.moveToTrash(entry).fold(
        onSuccess = { snap ->
          _uiState.update { s ->
            s.copy(
              documents = snap.documents, trashedDocuments = snap.trashedDocuments, ocrIndex = snap.ocrIndex,
              selectedMergeIds = s.selectedMergeIds - entry.id,
              editorDocument = if (s.editorDocument?.id == entry.id) null else s.editorDocument,
              statusMessage = "Movido a la papelera (30 días): ${entry.displayName}.",
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudo mover el documento a la papelera.") },
      )
    }
  }

  fun exportDocumentToSaf(entry: PdfDocumentEntry, destUri: Uri) =
    launchBusyTask("Guardando copia en la carpeta elegida…", "No se pudo guardar el documento en la carpeta elegida.", queueIfBusy = true, block = {
      repository.exportPdfToSafUri(entry.filePath, destUri)
    }) { _uiState.update { it.copy(isBusy = false, busyMessage = "", statusMessage = "Documento guardado correctamente.", errorMessage = null) } }

  private fun runOcrOnPage(doc: PdfDocumentEntry, pageIndex0Based: Int) {
    val ocr = ocrEngine ?: run { reportNotice(OfflineOcrEngine.MISSING_MODEL_MESSAGE, isError = true); return }
    val dialog = { text: String -> OcrResultState(doc.displayName, pageIndex0Based + 1, text) }
    launchBusyTask("Extrayendo texto sin conexión (pág. ${pageIndex0Based + 1})…", "No se pudo extraer texto de esta página.", {
      ocr.extractTextFromPdfPage(doc.filePath, pageIndex0Based)
    }) { text ->
      val updatedIdx = vaultOps.recordExtractedOcrPage(doc, pageIndex0Based, text, _uiState.value.documents)
      _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = null, ocrIndex = updatedIdx, ocrResultDialog = dialog(text)) }
    }
  }

  private fun appendScanBatchToEditor(doc: PdfDocumentEntry) {
    val batch = _uiState.value.scannedPages
    if (batch.isEmpty()) { reportNotice("No hay páginas escaneadas en el lote actual.", isError = true); return }
    runDocumentMutation("Insertando ${batch.size} pág. del escáner…", "No se pudieron añadir las páginas.", reloadEditor = true) {
      scanOps.buildPdfBytesFromBatch(batch, false, _uiState.value.exportProfile, ::updateBusyProgress).fold(
        onSuccess = { extraPdf -> pdfOps.appendPdfBytes(doc, extraPdf) }, onFailure = { Result.failure(it) },
      )
    }
  }

  private fun duplicateEditorPage(uid: String) {
    val list = _uiState.value.editorPages.toMutableList()
    val idx = list.indexOfFirst { it.uid == uid }.takeIf { it >= 0 } ?: return
    list.add(idx + 1, list[idx].copy(uid = UUID.randomUUID().toString()))
    _uiState.update { it.withEditorPagesChange(list, "Página duplicada en el editor.") }
  }

  private fun <T> launchBusyTask(
    busyLabel: String, fallbackError: String, block: suspend () -> Result<T>,
    queueIfBusy: Boolean = false, onSuccess: suspend (T) -> Unit,
  ) {
    if (_uiState.value.isBusy) {
      if (queueIfBusy && pendingExternalQueue.size < MAX_QUEUED_TASKS) {
        pendingExternalQueue.addLast { launchBusyTask(busyLabel, fallbackError, block, true, onSuccess) }
        _uiState.update { it.copy(statusMessage = "En cola: se procesará al terminar la tarea actual.") }
      }
      return
    }
    viewModelScope.launch {
      setBusy(busyLabel)
      try { block().fold(onSuccess = { onSuccess(it) }, onFailure = { err -> reportFailure(err, fallbackError) }) } finally {
        if (!_uiState.value.isBusy && pendingExternalQueue.isNotEmpty()) pendingExternalQueue.removeFirst().invoke()
      }
    }
  }

  private fun runDocumentMutation(
    busyLabel: String, fallbackError: String, reloadEditor: Boolean = false, clearMerge: Boolean = false,
    openViewerOnSuccess: Boolean = false, renamedFromId: String? = null, queueIfBusy: Boolean = false,
    block: suspend () -> Result<PdfDocumentEntry>,
  ) = launchBusyTask(busyLabel, fallbackError, block, queueIfBusy = queueIfBusy) { entry ->
    val docs = repository.listSavedDocuments()
    val validOcr = repository.ocrIndexStore.retainValidEntries(docs)
    _uiState.update {
      PdfEditorMutationResolver.applyMutationResult(it, docs, entry, reloadEditor, clearMerge, openViewerOnSuccess, renamedFromId).copy(ocrIndex = validOcr)
    }
  }

  private fun setBusy(msg: String) = _uiState.update { it.copy(isBusy = true, busyMessage = msg, errorMessage = null) }
  private fun updateBusyProgress(msg: String) = _uiState.update { if (it.isBusy) it.copy(busyMessage = msg) else it }
  private fun reportFailure(err: Throwable, fallback: String) =
    _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = DocumentSecurityValidator.toFriendlyMessage(err, fallback)) }

  companion object { private const val MAX_QUEUED_TASKS = 8 }
}
