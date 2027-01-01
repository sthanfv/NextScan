package com.nextscan.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.pdf.SearchablePdfComposer
import com.nextscan.app.data.storage.DevicePdfDiscoveryRepository
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.domain.model.ScanFilterMode
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** ViewModel principal de NextScan: escaneo óptico, PDF buscable, seguridad AES-128 y borrador vivo. */
@Suppress("TooManyFunctions")
class NextScanViewModel(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val perfProfile: DevicePerformanceProfile,
  private val scheduler: ProcessingScheduler = ProcessingScheduler(perfProfile),
  private val ocrEngine: OfflineOcrEngine? = null,
  initialBiometricLock: Boolean = false,
  ocrPageExtractor: (suspend (String, Int) -> Result<String>)? = null,
  private val draftManager: EditorWorkingDraftManager? = null,
  searchableComposer: SearchablePdfComposer? = null,
  devicePdfRepository: DevicePdfDiscoveryRepository? = null,
  phase2CacheDir: File? = null,
) : ViewModel() {

  private val pdfOps = PdfDocumentOperations(engine, repository, scheduler, perfProfile.isLowRamTier, draftManager)
  private val scanOps = ScanBatchOperations(engine, repository, perfProfile, scheduler)
  private val vaultOps = VaultLibraryOperations(repository, ocrEngine, scheduler, perfProfile.isLowRamTier, ocrPageExtractor)
  private val v2Ops = V2SecurityAndOcrOperations(engine, repository, scheduler, perfProfile.isLowRamTier, draftManager, searchableComposer)
  private val _uiState = MutableStateFlow(NextScanUiState(biometricLockEnabled = initialBiometricLock))
  val uiState: StateFlow<NextScanUiState> = _uiState.asStateFlow()

  private val draftCoordinator = DraftSessionCoordinator(viewModelScope, draftManager, _uiState)
  private val batchQueue = ScanBatchQueueCoordinator(viewModelScope, scanOps, repository, _uiState, ::reportFailure)
  val safStaging: SafExportStagingHolder = SafExportStagingHolder()
  val deviceExplorer: DevicePdfExplorerController? = devicePdfRepository?.let { repo ->
    DevicePdfExplorerController(viewModelScope, repo, repository, _uiState, repository::listSavedDocuments, ::reportNotice)
  }
  val phase2Toolkit: PdfPhase2ToolkitController? = phase2CacheDir?.let { dir ->
    PdfPhase2ToolkitController(
      viewModelScope, engine, repository, dir, scheduler, perfProfile.isLowRamTier,
      ::reloadVaultSnapshotIntoState, ::reportNotice, ::setPhase2Busy,
    )
  }

  /** Estado efímero de sesión biométrica solo en RAM (muere al terminar el proceso). */
  @Volatile var isSessionUnlockedInProcess: Boolean = false

  init {
    viewModelScope.launch {
      val snap = vaultOps.loadSnapshot()
      val rec = draftManager?.peekRecoverableSession()
      _uiState.update { it.copy(documents = snap.documents, trashedDocuments = snap.trashedDocuments, ocrIndex = snap.ocrIndex, recoverableDraft = rec) }
    }
    viewModelScope.launch { repository.loadDefaultSignaturePng()?.let { sig -> _uiState.update { it.copy(savedSignature = SignaturePngAsset(sig)) } } }
  }

  override fun onCleared() {
    isSessionUnlockedInProcess = false
    safStaging.clearAll()
    batchQueue.close()
    super.onCleared()
  }

  fun selectTab(tab: NextScanTab) = _uiState.update { it.copy(selectedTab = tab, errorMessage = null) }

  fun updateScanConfig(
    filter: ScanFilterMode? = null, exportProfile: PdfExportProfile? = null,
    bookMode: Boolean? = null, autoCapture: Boolean? = null,
    batchMode: Boolean? = null, batchDocName: String? = null, batchFolder: String? = null,
    embedSearchableOcr: Boolean? = null,
  ) = _uiState.update {
    it.copy(
      activeFilter = filter ?: it.activeFilter, exportProfile = exportProfile ?: it.exportProfile,
      bookModeEnabled = bookMode ?: it.bookModeEnabled, autoCaptureEnabled = autoCapture ?: it.autoCaptureEnabled,
      batchModeEnabled = batchMode ?: it.batchModeEnabled, batchDocumentName = batchDocName ?: it.batchDocumentName,
      batchTargetFolder = batchFolder ?: it.batchTargetFolder,
      embedSearchableOcrOnBatch = embedSearchableOcr ?: it.embedSearchableOcrOnBatch,
    )
  }

  fun clearNotifications() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
  /** Reporta un aviso de estado o un error visible al usuario (cero fallas silenciosas). */
  fun reportNotice(message: String, isError: Boolean = false) {
    val clean = message.trim().ifBlank { "Ocurrió un problema inesperado. Intenta de nuevo." }
    if (isError) _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = clean) }
    else _uiState.update { it.copy(statusMessage = clean, errorMessage = null) }
  }
  private fun rejectIf(condition: Boolean, message: String): Boolean {
    if (condition) reportNotice(message, isError = true)
    return condition
  }

  /** Encola capturas sin bloquear el obturador (soporta ráfaga en Modo Lote, Modo Libro y retoma en su lugar). */
  fun addImageBytesToScanBatch(rawBytes: ByteArray, filterOverride: ScanFilterMode? = null, bookMode: Boolean? = null) {
    batchQueue.enqueueCapture(rawBytes, filterOverride, bookMode)?.let { err -> reportNotice(err, isError = true) }
  }

  /** Importa y procesa múltiples imágenes de una en una con cola segura si ya hay otra tarea en curso. */
  fun importImageUris(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val cur = _uiState.value
    launchBusyTask(
      "Verificando fotos seleccionadas…", "No se pudieron importar las fotos seleccionadas.",
      queueIfBusy = true,
      block = { scanOps.importImageUrisBatch(uris, cur.activeFilter, cur.scannedPages.size, onProgress = ::updateBusyProgress) },
    ) { added -> _uiState.update { ScanBatchOperations.applyImportedPages(it, added) } }
  }

  /** Reprocesa una página del lote con un nuevo filtro o recorte manual de 4 esquinas. */
  fun reprocessScannedPage(pageId: String, newFilter: ScanFilterMode, newQuad: DocumentQuadModel? = null) {
    val target = _uiState.value.scannedPages.firstOrNull { it.id == pageId } ?: return
    val busy = if (newQuad != null) "Aplicando recorte y ${newFilter.label}…" else "Aplicando ${newFilter.label}…"
    launchBusyTask(busy, "No se pudo reprocesar la página.", { scanOps.reprocessPage(target, newFilter, newQuad) }) { updated ->
      _uiState.update { ScanBatchOperations.applyReprocessedPage(it, pageId, updated, newQuad != null) }
    }
  }

  /** Ejecuta acciones del Modo Lote: rotar 90°, unificar filtro en todas las hojas, retomar o limpiar. */
  fun performBatchAction(action: BatchScanAction) {
    val spec = batchQueue.resolveBatchTask(action) ?: return
    launchBusyTask(spec.busyLabel, spec.fallbackError, { spec.execute(::updateBusyProgress) }) { reducer -> _uiState.update(reducer) }
  }
  fun removeScannedPage(pageId: String) = batchQueue.removePage(pageId)
  fun moveScannedPage(index: Int, delta: Int) = batchQueue.movePage(index, delta)

  /** Compila las páginas capturadas en un PDF multipágina A4 (o Modo Cédula) con capa OCR opcional. */
  fun exportScanBatchToPdf(
    documentName: String, idCardMode: Boolean = false,
    targetFolder: String = _uiState.value.batchTargetFolder,
    embedSearchableOcr: Boolean = _uiState.value.embedSearchableOcrOnBatch,
  ) {
    val s = _uiState.value
    if (rejectIf(s.pendingBatchCaptures > 0, "Aguarda un segundo mientras terminan ${s.pendingBatchCaptures} fotos en cola.")) return
    val pages = s.scannedPages.ifEmpty { return }
    if (rejectIf(idCardMode && pages.size != 2, "Modo Cédula requiere exactamente 2 páginas (frente y reverso).")) return
    val busy = if (idCardMode) "Armando hoja A4 de cédula…" else "Compilando PDF (${s.exportProfile.label})…"
    launchBusyTask(busy, "No se pudo crear el archivo PDF.", {
      v2Ops.exportBatchWithOptionalOcr(scanOps, pages, documentName, idCardMode, s.exportProfile, targetFolder, embedSearchableOcr, ::updateBusyProgress)
    }) { entry ->
      batchQueue.invalidatePendingBatch()
      repository.clearDrafts()
      val snap = vaultOps.loadSnapshot()
      _uiState.update { ScanBatchOperations.applyExportedPdf(it, snap.documents, entry).copy(ocrIndex = snap.ocrIndex) }
    }
  }

  /** Compila archivos de imágenes capturadas directamente en un PDF multipágina guardado localmente. */
  fun compileImageFilesToPdf(imageFiles: List<File>, documentName: String) {
    if (rejectIf(imageFiles.isEmpty(), "Selecciona al menos una imagen capturada para compilar el PDF.")) return
    runDocumentMutation("Compilando PDF multipágina…", "No se pudo compilar el PDF multipágina.") {
      scanOps.compileCapturedImageFilesToLocalPdf(imageFiles, documentName, _uiState.value.exportProfile, onProgress = ::updateBusyProgress)
    }
  }

  /** Importa uno o varios PDFs externos soportando desbloqueo con contraseña y Modo Seguro. */
  fun importExternalPdfUris(uris: List<Uri>, openInViewer: Boolean = true) {
    if (uris.isEmpty()) return
    val label = if (uris.size > 1) "Verificando y uniendo ${uris.size} documentos…" else "Verificando documento…"
    launchBusyTask(label, "No se pudo abrir el documento elegido.", queueIfBusy = true, block = {
      v2Ops.importExternalUrisClassified(uris, openInViewer, onProgress = ::updateBusyProgress)
    }) { outcome ->
      val snap = vaultOps.loadSnapshot()
      _uiState.update { V2SecurityAndOcrOperations.applyImportOutcome(it, outcome, snap) }
    }
  }

  fun openViewer(entry: PdfDocumentEntry, initialPageIndex: Int = 0, previewExtraRotationDeg: Int = 0) {
    val safePage = initialPageIndex.coerceIn(0, (entry.pageCount - 1).coerceAtLeast(0))
    val now = System.currentTimeMillis()
    val touched = entry.copy(updatedAtMs = now)
    val req = PdfViewerRequest(touched, safePage, previewExtraRotationDeg, explicitPageRequested = initialPageIndex > 0)
    _uiState.update { s -> s.copy(documents = s.documents.map { if (it.id == entry.id) touched else it }, viewerRequest = req, errorMessage = null) }
    viewModelScope.launch { runCatching { File(entry.filePath).setLastModified(now) } }
  }
  fun closeViewer() = _uiState.update { it.copy(viewerRequest = null) }
  fun openInEditor(entry: PdfDocumentEntry) = draftCoordinator.openInEditor(entry)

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
    if (rejectIf(_uiState.value.editorPages.size <= 1, "El documento debe conservar al menos una página.")) return
    _uiState.update { s -> s.withEditorPagesChange(s.editorPages.filterNot { p -> p.uid == uid }) }
  }
  /** Guarda los cambios estructurales (orden/rotación/duplicado/eliminación) sin rasterizar el PDF. */
  fun saveEditedPdf() {
    val doc = _uiState.value.editorDocument ?: return
    val specs = _uiState.value.editorPages.ifEmpty { return }
    runDocumentMutation("Aplicando cambios estructurales al PDF…", "No se pudieron guardar los cambios.", true) {
      pdfOps.saveReorderedPdf(doc, specs)
    }
  }

  /** Ejecuta herramientas del Editor PDF: Deshacer/Rehacer (estructural y binario), componer, firmar o guardar. */
  fun performEditorTool(action: PdfEditorToolAction) {
    when (action) {
      PdfEditorToolAction.Undo -> return draftCoordinator.stepEditorHistory(isUndo = true)
      PdfEditorToolAction.Redo -> return draftCoordinator.stepEditorHistory(isUndo = false)
      PdfEditorToolAction.ConsumeAutoOpenComposer -> return _uiState.update { it.copy(autoOpenPageComposer = false) }
      PdfEditorToolAction.DiscardEditorSession -> {
        launchBusyTask("Descartando borrador…", "No se pudo descartar el borrador.", { runCatching { draftManager?.discardSession() } }, true) {
          _uiState.update { PdfEditorMutationResolver.applyDiscardedEditorState(it).copy(isBusy = false, busyMessage = "") }
        }
        return
      }
      else -> Unit
    }
    val stateNow = _uiState.value
    val doc = stateNow.editorDocument ?: return
    PdfEditorMutationResolver.applyBatchPageAction(stateNow, action)?.let { (nextState, err) ->
      if (err != null) reportNotice(err, isError = true) else _uiState.value = nextState
      return
    }
    when (action) {
      PdfEditorToolAction.AppendScanBatch -> appendScanBatchToEditor(doc)
      is PdfEditorToolAction.ExtractOcrText -> runOcrOnPage(doc, action.pageIndex0Based)
      else -> {
        val spec =
          v2Ops.resolveEditorV2Task(action, stateNow, doc, ::updateBusyProgress)
            ?: PdfEditorMutationResolver.resolve(action, stateNow, doc, pdfOps, repository) { png ->
              _uiState.update { it.copy(savedSignature = SignaturePngAsset(png)) }
            }
        spec?.let {
          runDocumentMutation(it.busyLabel, it.fallbackError, it.reloadEditor, isCommittedSave = it.isCommittedSave, onResult = it.onResult, block = it.execute)
        }
      }
    }
  }

  /** Ejecuta acciones de biblioteca: carpetas, orden, respaldo ZIP, papelera, biometría e índice OCR. */
  fun performLibraryAction(action: LibraryAction) {
    when (action) {
      is LibraryAction.SelectFolder -> _uiState.update { it.copy(selectedFolder = action.folder) }
      is LibraryAction.SelectSortOrder -> _uiState.update { it.copy(sortOrder = action.sortOrder) }
      LibraryAction.ClearBatchSelection -> _uiState.update { it.copy(selectedMergeIds = emptySet()) }
      is LibraryAction.SelectAllVisible -> _uiState.update { it.copy(selectedMergeIds = action.docIds) }
      is LibraryAction.SetBiometricLockEnabled -> _uiState.update { it.copy(biometricLockEnabled = action.enabled) }
      LibraryAction.ResumeRecoverableDraft ->
        _uiState.value.recoverableDraft?.let { info -> _uiState.update { PdfEditorMutationResolver.applyRecoveredDraftState(it, info) } }
      LibraryAction.DiscardRecoverableDraft -> viewModelScope.launch {
        draftManager?.discardSession()
        _uiState.update { it.copy(recoverableDraft = null, statusMessage = "Borrador descartado.") }
      }
      LibraryAction.DismissOcrDialog -> _uiState.update { it.copy(ocrResultDialog = null) }
      LibraryAction.CancelPendingPdfPassword -> _uiState.update { it.copy(pendingPasswordImport = null) }
      LibraryAction.CancelPendingSafeReadImport -> _uiState.update { it.copy(pendingSafeReadImport = null) }
      is LibraryAction.CreateBlankPdf ->
        launchBusyTask("Creando PDF en blanco (${action.spec.format.label})…", "No se pudo crear el nuevo PDF.", {
          pdfOps.createNewBlankPdfSession(action.spec)
        }) { activeDoc ->
          val docs = repository.listSavedDocuments()
          _uiState.update { PdfEditorMutationResolver.applyNewBlankSessionState(it, docs, activeDoc, action.spec, draftManager != null) }
        }
      is LibraryAction.ExtractOcrFromDocument -> runOcrOnPage(action.document, action.pageIndex0Based)
      is LibraryAction.MoveToFolder ->
        launchBusyTask("Moviendo documento…", "No se pudo mover el documento de carpeta.", {
          runCatching {
            repository.setDocumentFolder(action.document.id, action.folder)
            repository.listSavedDocuments()
          }
        }, queueIfBusy = true) { docs ->
          val label = action.folder.ifBlank { "Sin carpeta" }
          _uiState.update { it.copy(isBusy = false, busyMessage = "", documents = docs, statusMessage = "Movido a: $label.") }
        }
      else -> {
        val task = v2Ops.resolveLibraryV2Task(action, _uiState.value, vaultOps::loadSnapshot) ?: vaultOps.resolveVaultTask(action, _uiState.value)
        if (task != null) {
          launchBusyTask(task.busyLabel, task.fallbackError, { task.execute(::updateBusyProgress) }, task.queueIfBusy, task.onDropped) {
            _uiState.update(it)
          }
          return
        }
        PdfEditorMutationResolver.resolveLibrary(action, pdfOps, repository)?.let { spec ->
          runDocumentMutation(spec.busyLabel, spec.fallbackError, renamedFromId = (action as? LibraryAction.RenameDocument)?.document?.id, block = spec.execute)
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
    if (rejectIf(selected.size < 2, "Selecciona al menos 2 PDFs para unirlos.")) return
    runDocumentMutation("Uniendo ${selected.size} documentos PDF…", "No se pudieron unir los PDFs.", clearMerge = true) {
      pdfOps.mergeDocuments(selected, onProgress = ::updateBusyProgress)
    }
  }

  /** Mueve el documento seleccionado a la papelera temporal de 30 días de forma serializada. */
  fun deleteDocument(entry: PdfDocumentEntry) {
    launchBusyTask("Moviendo a la papelera…", "No se pudo mover el documento a la papelera.", { vaultOps.moveToTrash(entry) }, queueIfBusy = true) {
      snap -> _uiState.update { PdfEditorMutationResolver.applyTrashedDocumentState(it, entry, snap).copy(isBusy = false, busyMessage = "") }
    }
  }

  fun exportDocumentToSaf(entry: PdfDocumentEntry, destUri: Uri) =
    launchBusyTask("Guardando copia en carpeta…", "No se pudo guardar el documento.", queueIfBusy = true, block = {
      repository.exportPdfToSafUri(entry.filePath, destUri)
    }) { _uiState.update { it.copy(isBusy = false, busyMessage = "", statusMessage = "Documento guardado correctamente.", errorMessage = null) } }

  private fun runOcrOnPage(doc: PdfDocumentEntry, pageIndex0Based: Int) {
    val ocr = ocrEngine ?: return reportNotice(OfflineOcrEngine.MISSING_MODEL_MESSAGE, isError = true)
    launchBusyTask("Extrayendo texto sin conexión (pág. ${pageIndex0Based + 1})…", "No se pudo extraer texto.", {
      ocr.extractTextFromPdfPage(doc.filePath, pageIndex0Based)
    }) { text ->
      val updatedIdx = vaultOps.recordExtractedOcrPage(doc, pageIndex0Based, text, _uiState.value.documents)
      val dlg = OcrResultState(doc.displayName, pageIndex0Based + 1, text)
      _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = null, ocrIndex = updatedIdx, ocrResultDialog = dlg) }
    }
  }

  private fun appendScanBatchToEditor(doc: PdfDocumentEntry) {
    val batch = _uiState.value.scannedPages
    if (rejectIf(batch.isEmpty(), "No hay páginas escaneadas en el lote actual.")) return
    runDocumentMutation("Insertando ${batch.size} pág. del escáner…", "No se pudieron añadir páginas.", true) {
      scanOps.buildPdfBytesFromBatch(batch, false, _uiState.value.exportProfile, ::updateBusyProgress).fold(
        onSuccess = { extraPdf -> pdfOps.appendPdfBytes(doc, extraPdf) }, onFailure = { Result.failure(it) },
      )
    }
  }

  private fun <T> launchBusyTask(
    busyLabel: String, fallbackError: String, block: suspend () -> Result<T>, queueIfBusy: Boolean = false,
    onDropped: () -> Unit = {}, onError: (Throwable) -> Unit = {}, onSuccess: suspend (T) -> Unit,
  ) {
    if (_uiState.value.isBusy) {
      val accepted = queueIfBusy && draftCoordinator.enqueueIfBusy { launchBusyTask(busyLabel, fallbackError, block, true, onDropped, onError, onSuccess) }
      if (!accepted) onDropped()
      return
    }
    setBusy(busyLabel)
    viewModelScope.launch {
      draftCoordinator.awaitDraftReady()
      try {
        block().onSuccess { onSuccess(it) }.onFailure { err ->
          reportFailure(err, fallbackError)
          onError(err)
        }
      } finally { draftCoordinator.drainNextIfIdle() }
    }
  }
  private fun runDocumentMutation(
    busyLabel: String, fallbackError: String, reloadEditor: Boolean = false, clearMerge: Boolean = false,
    openViewerOnSuccess: Boolean = false, renamedFromId: String? = null, queueIfBusy: Boolean = false,
    isCommittedSave: Boolean = false, onResult: ((Result<PdfDocumentEntry>) -> Unit)? = null, block: suspend () -> Result<PdfDocumentEntry>,
  ) = launchBusyTask(
    busyLabel, fallbackError, block, queueIfBusy = queueIfBusy,
    onDropped = { onResult?.invoke(Result.failure(IllegalStateException("Hay otra operación en curso."))) },
    onError = { err -> onResult?.invoke(Result.failure(err)) },
  ) { entry ->
    val s = vaultOps.loadSnapshot()
    _uiState.update {
      PdfEditorMutationResolver.applyMutationResult(
        it, s.documents, s.trashedDocuments, entry, reloadEditor, clearMerge, openViewerOnSuccess, renamedFromId, draftManager, isCommittedSave,
      ).copy(ocrIndex = s.ocrIndex)
    }
    onResult?.invoke(Result.success(entry))
  }
  private fun setBusy(msg: String) = _uiState.update { it.copy(isBusy = true, busyMessage = draftCoordinator.formatBusyWithQueue(msg), errorMessage = null) }
  private fun setPhase2Busy(busy: Boolean, msg: String) = if (busy) setBusy(msg) else _uiState.update { it.copy(isBusy = false, busyMessage = "") }
  private suspend fun reloadVaultSnapshotIntoState() = vaultOps.loadSnapshot().let { s ->
    _uiState.update { it.copy(documents = s.documents, trashedDocuments = s.trashedDocuments, ocrIndex = s.ocrIndex) }
  }
  private fun updateBusyProgress(msg: String) = _uiState.update { if (it.isBusy) it.copy(busyMessage = draftCoordinator.formatBusyWithQueue(msg)) else it }
  private fun reportFailure(err: Throwable, fallback: String) =
    _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = DocumentSecurityValidator.toFriendlyMessage(err, fallback)) }
}
