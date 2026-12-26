package com.nextscan.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.domain.model.ScanFilterMode
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel principal de NextScan: coordina escaneo óptico Rust, biblioteca local, visor HD
 * y editor estructural PDF garantizando cero fallas silenciosas.
 */
class NextScanViewModel(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val perfProfile: DevicePerformanceProfile,
) : ViewModel() {

  private val pdfOps = PdfDocumentOperations(engine, repository)
  private val scanOps = ScanBatchOperations(engine, repository, perfProfile)
  private val _uiState = MutableStateFlow(NextScanUiState())
  val uiState: StateFlow<NextScanUiState> = _uiState.asStateFlow()

  init {
    refreshDocuments()
    viewModelScope.launch {
      repository.loadDefaultSignaturePng()?.let { sig ->
        _uiState.update { it.copy(savedSignature = SignaturePngAsset(sig)) }
      }
    }
  }

  fun selectTab(tab: NextScanTab) {
    _uiState.update { it.copy(selectedTab = tab, errorMessage = null) }
  }

  fun updateScanConfig(filter: ScanFilterMode? = null, exportProfile: PdfExportProfile? = null) {
    _uiState.update {
      it.copy(
        activeFilter = filter ?: it.activeFilter,
        exportProfile = exportProfile ?: it.exportProfile,
      )
    }
  }

  fun clearNotifications() {
    _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
  }

  /** Reporta un error visible al usuario desde cualquier pantalla o lanzador (cero fallas silenciosas). */
  fun reportUserError(message: String) {
    val clean = message.trim().ifBlank { "Ocurrió un problema inesperado. Intenta de nuevo." }
    _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = clean) }
  }

  fun refreshDocuments() {
    viewModelScope.launch {
      val docs = repository.listSavedDocuments()
      _uiState.update { it.copy(documents = docs) }
    }
  }

  /** Procesa una foto capturada o importada usando el motor óptico en Rust. */
  fun addImageBytesToScanBatch(rawBytes: ByteArray, filterOverride: ScanFilterMode? = null) {
    if (_uiState.value.isBusy) return
    val chosenFilter = filterOverride ?: _uiState.value.activeFilter
    viewModelScope.launch {
      setBusy("Analizando óptica y mejorando página…")
      scanOps.processIncomingImage(rawBytes, chosenFilter).fold(
        onSuccess = { item ->
          _uiState.update {
            it.copy(
              isBusy = false,
              busyMessage = "",
              scannedPages = it.scannedPages + item,
              opticalAdvice = item.adviceEs,
              statusMessage = "Página ${it.scannedPages.size + 1} procesada (${item.filterMode.label}).",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudo procesar la página escaneada.") },
      )
    }
  }

  /** Importa una imagen desde galería/Photo Picker hacia el lote de escaneo. */
  fun importImageUri(uri: Uri) {
    if (_uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy("Leyendo imagen seleccionada…")
      repository.readUriBytesBounded(uri).fold(
        onSuccess = { (_, bytes) ->
          _uiState.update { it.copy(isBusy = false, busyMessage = "") }
          addImageBytesToScanBatch(bytes)
        },
        onFailure = { err -> reportFailure(err, "No se pudo leer la imagen elegida.") },
      )
    }
  }

  /** Reprocesa una página del lote con un nuevo filtro o recorte manual de 4 esquinas. */
  fun reprocessScannedPage(pageId: String, newFilter: ScanFilterMode, newQuad: DocumentQuadModel? = null) {
    val target = _uiState.value.scannedPages.firstOrNull { it.id == pageId } ?: return
    if (_uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy(if (newQuad != null) "Aplicando recorte y ${newFilter.label}…" else "Aplicando filtro ${newFilter.label}…")
      scanOps.reprocessPage(target, newFilter, newQuad).fold(
        onSuccess = { updated ->
          _uiState.update { state ->
            state.copy(
              isBusy = false,
              busyMessage = "",
              scannedPages = state.scannedPages.map { if (it.id == pageId) updated else it },
              statusMessage = if (newQuad != null) "Recorte y filtro actualizados." else "Filtro actualizado a ${newFilter.label}.",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudo reprocesar la página.") },
      )
    }
  }

  fun removeScannedPage(pageId: String) {
    val removed = _uiState.value.scannedPages.firstOrNull { it.id == pageId }
    _uiState.update { it.copy(scannedPages = it.scannedPages.filterNot { p -> p.id == pageId }) }
    if (removed != null) {
      viewModelScope.launch { repository.deleteDraftPaths(listOf(removed.rawImagePath, removed.processedJpegPath)) }
    }
  }

  fun moveScannedPage(index: Int, delta: Int) {
    val list = _uiState.value.scannedPages.toMutableList()
    val dst = index + delta
    if (index !in list.indices || dst !in list.indices) return
    list.add(dst, list.removeAt(index))
    _uiState.update { it.copy(scannedPages = list) }
  }

  /** Genera y guarda un PDF A4 multipágina (o Modo Cédula) con el perfil de compresión elegido. */
  fun exportScanBatchToPdf(documentName: String, idCardMode: Boolean = false) {
    val pages = _uiState.value.scannedPages
    if (pages.isEmpty() || _uiState.value.isBusy) return
    if (idCardMode && pages.size != 2) {
      _uiState.update { it.copy(errorMessage = "Modo Cédula requiere exactamente 2 páginas (frente y reverso).") }
      return
    }
    val profile = _uiState.value.exportProfile
    viewModelScope.launch {
      setBusy(if (idCardMode) "Armando hoja A4 de cédula…" else "Generando PDF (${profile.label})…")
      scanOps.exportBatch(pages, documentName, idCardMode, profile).fold(
        onSuccess = { entry ->
          repository.clearDrafts()
          val docs = repository.listSavedDocuments()
          _uiState.update {
            it.copy(
              isBusy = false, busyMessage = "", scannedPages = emptyList(), opticalAdvice = "",
              documents = docs, selectedTab = NextScanTab.DOCUMENTOS,
              statusMessage = "PDF guardado: ${entry.displayName} (${entry.pageCount} pág.).",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudo crear el archivo PDF.") },
      )
    }
  }

  /** Importa un PDF externo a la biblioteca local verificando su validez con Rust. */
  fun importExternalPdfUri(uri: Uri) {
    runDocumentMutation("Verificando e importando PDF…", "El archivo seleccionado no es un PDF válido.") {
      repository.readUriBytesBounded(uri).fold(
        onSuccess = { (name, bytes) -> repository.savePdfAtomic(name, bytes) },
        onFailure = { Result.failure(it) },
      )
    }
  }

  fun openViewer(entry: PdfDocumentEntry, initialPageIndex: Int = 0, previewExtraRotationDeg: Int = 0) {
    val safePage = initialPageIndex.coerceIn(0, (entry.pageCount - 1).coerceAtLeast(0))
    _uiState.update { it.copy(viewerRequest = PdfViewerRequest(entry, safePage, previewExtraRotationDeg), errorMessage = null) }
  }

  fun closeViewer() = _uiState.update { it.copy(viewerRequest = null) }

  fun openInEditor(entry: PdfDocumentEntry) {
    _uiState.update {
      it.copy(
        editorDocument = entry,
        editorPages = buildInitialEditorPages(entry.pageCount),
        selectedTab = NextScanTab.EDITOR_PDF,
        errorMessage = null,
      )
    }
  }

  fun moveEditorPage(index: Int, delta: Int) {
    val list = _uiState.value.editorPages.toMutableList()
    val dst = index + delta
    if (index !in list.indices || dst !in list.indices) return
    list.add(dst, list.removeAt(index))
    _uiState.update { it.copy(editorPages = list) }
  }

  fun rotateEditorPage(uid: String) {
    _uiState.update { state ->
      state.copy(
        editorPages = state.editorPages.map { p ->
          if (p.uid == uid) p.copy(extraRotationDeg = (p.extraRotationDeg + 90) % 360) else p
        },
      )
    }
  }

  fun removeEditorPage(uid: String) {
    if (_uiState.value.editorPages.size <= 1) {
      _uiState.update { it.copy(errorMessage = "El documento debe conservar al menos una página.") }
      return
    }
    _uiState.update { it.copy(editorPages = it.editorPages.filterNot { p -> p.uid == uid }) }
  }

  /** Guarda los cambios estructurales (orden/rotación/duplicado/eliminación) sin rasterizar el PDF. */
  fun saveEditedPdf() {
    val doc = _uiState.value.editorDocument ?: return
    val specs = _uiState.value.editorPages
    if (specs.isEmpty() || _uiState.value.isBusy) return
    runDocumentMutation("Aplicando cambios estructurales al PDF…", "No se pudieron guardar los cambios.", reloadEditor = true) {
      pdfOps.saveReorderedPdf(doc, specs)
    }
  }

  /** Ejecuta herramientas del Editor PDF: extraer rango, añadir páginas, duplicar, firmar o limpiar metadatos. */
  fun performEditorTool(action: PdfEditorToolAction) {
    val doc = _uiState.value.editorDocument ?: return
    when (action) {
      PdfEditorToolAction.StripMetadata ->
        runDocumentMutation("Limpiando metadatos ocultos…", "No se pudieron limpiar los metadatos.") {
          pdfOps.stripMetadata(doc)
        }
      is PdfEditorToolAction.DuplicatePage -> duplicateEditorPage(action.uid)
      is PdfEditorToolAction.ExtractRange ->
        runDocumentMutation("Extrayendo rango ${action.fromPage1Based}–${action.toPage1Based}…", "No se pudo extraer el rango.") {
          pdfOps.extractPageRange(doc, action.fromPage1Based, action.toPage1Based)
        }
      is PdfEditorToolAction.AppendExternalPdf ->
        runDocumentMutation("Añadiendo páginas al PDF…", "No se pudieron añadir las páginas.", reloadEditor = true) {
          repository.readUriBytesBounded(action.uri).fold(
            onSuccess = { (_, bytes) -> pdfOps.appendPdfBytes(doc, bytes) },
            onFailure = { Result.failure(it) },
          )
        }
      PdfEditorToolAction.AppendScanBatch -> appendScanBatchToEditor(doc)
      is PdfEditorToolAction.StampSignature ->
        runDocumentMutation("Estampando firma en el PDF…", "No se pudo estampar la firma.", reloadEditor = true) {
          if (action.saveAsDefault) {
            repository.saveDefaultSignaturePng(action.signaturePng)
            _uiState.update { it.copy(savedSignature = SignaturePngAsset(action.signaturePng)) }
          }
          pdfOps.stampSignature(doc, action.signaturePng, action.placement)
        }
    }
  }

  fun toggleMergeSelection(docId: String) {
    _uiState.update { s ->
      val next = if (docId in s.selectedMergeIds) s.selectedMergeIds - docId else s.selectedMergeIds + docId
      s.copy(selectedMergeIds = next)
    }
  }

  /** Une los PDFs marcados en la biblioteca en un solo documento sin perder calidad vectorial. */
  fun mergeSelectedDocuments() {
    val selected = _uiState.value.documents.filter { it.id in _uiState.value.selectedMergeIds }
    if (selected.size < 2 || _uiState.value.isBusy) {
      _uiState.update { it.copy(errorMessage = "Selecciona al menos 2 PDFs para unirlos.") }
      return
    }
    runDocumentMutation("Uniendo ${selected.size} documentos PDF…", "No se pudieron unir los archivos PDF.", clearMerge = true) {
      pdfOps.mergeDocuments(selected)
    }
  }

  fun deleteDocument(entry: PdfDocumentEntry) {
    viewModelScope.launch {
      repository.deleteDocument(entry).fold(
        onSuccess = {
          val docs = repository.listSavedDocuments()
          _uiState.update { s ->
            s.copy(
              documents = docs,
              selectedMergeIds = s.selectedMergeIds - entry.id,
              editorDocument = if (s.editorDocument?.id == entry.id) null else s.editorDocument,
              statusMessage = "Documento eliminado: ${entry.displayName}.",
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudo eliminar el documento.") },
      )
    }
  }

  fun exportDocumentToSaf(entry: PdfDocumentEntry, destUri: Uri) {
    viewModelScope.launch {
      repository.exportPdfToSafUri(entry.filePath, destUri).fold(
        onSuccess = { _uiState.update { it.copy(statusMessage = "PDF exportado correctamente.") } },
        onFailure = { err -> reportFailure(err, "No se pudo exportar el PDF al destino elegido.") },
      )
    }
  }

  private fun appendScanBatchToEditor(doc: PdfDocumentEntry) {
    val batch = _uiState.value.scannedPages
    if (batch.isEmpty()) {
      reportUserError("No hay páginas escaneadas en el lote actual para añadir.")
      return
    }
    val profile = _uiState.value.exportProfile
    runDocumentMutation("Insertando ${batch.size} pág. del escáner…", "No se pudieron añadir las páginas.", reloadEditor = true) {
      scanOps.buildPdfBytesFromBatch(batch, idCardMode = false, exportProfile = profile).fold(
        onSuccess = { extraPdf -> pdfOps.appendPdfBytes(doc, extraPdf) },
        onFailure = { Result.failure(it) },
      )
    }
  }

  private fun duplicateEditorPage(uid: String) {
    val list = _uiState.value.editorPages.toMutableList()
    val idx = list.indexOfFirst { it.uid == uid }
    if (idx < 0) return
    list.add(idx + 1, list[idx].copy(uid = UUID.randomUUID().toString()))
    _uiState.update { it.copy(editorPages = list, statusMessage = "Página duplicada en el editor.") }
  }

  private fun runDocumentMutation(
    busyLabel: String,
    fallbackError: String,
    reloadEditor: Boolean = false,
    clearMerge: Boolean = false,
    block: suspend () -> Result<PdfDocumentEntry>,
  ) {
    if (_uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy(busyLabel)
      block().fold(
        onSuccess = { entry ->
          val docs = repository.listSavedDocuments()
          _uiState.update { s ->
            s.copy(
              isBusy = false, busyMessage = "", documents = docs,
              selectedMergeIds = if (clearMerge) emptySet() else s.selectedMergeIds,
              editorDocument = if (reloadEditor) entry else s.editorDocument,
              editorPages = if (reloadEditor) buildInitialEditorPages(entry.pageCount) else s.editorPages,
              statusMessage = "Guardado: ${entry.displayName} (${entry.pageCount} pág.).",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, fallbackError) },
      )
    }
  }

  private fun buildInitialEditorPages(pageCount: Int): List<EditablePdfPage> =
    (1..pageCount).map { n -> EditablePdfPage(uid = UUID.randomUUID().toString(), sourcePage1Based = n) }

  private fun setBusy(msg: String) = _uiState.update { it.copy(isBusy = true, busyMessage = msg, errorMessage = null) }

  private fun reportFailure(err: Throwable, fallback: String) {
    val msg = err.message?.takeIf { it.isNotBlank() } ?: fallback
    _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = msg) }
  }
}
