package com.nextscan.app.ui.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado inmutable único de la aplicación NextScan (flujo unidireccional UDF). */
@Immutable
data class NextScanUiState(
  val selectedTab: NextScanTab = NextScanTab.DOCUMENTOS,
  val documents: List<PdfDocumentEntry> = emptyList(),
  val scannedPages: List<ScannedPageItem> = emptyList(),
  val activeFilter: ScanFilterMode = ScanFilterMode.MODO_LENTE_DIFICIL,
  val opticalAdvice: String = "",
  val isBusy: Boolean = false,
  val busyMessage: String = "",
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val viewerDocument: PdfDocumentEntry? = null,
  val editorDocument: PdfDocumentEntry? = null,
  val editorPages: List<EditablePdfPage> = emptyList(),
  val selectedMergeIds: Set<String> = emptySet(),
)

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
  }

  fun selectTab(tab: NextScanTab) {
    _uiState.update { it.copy(selectedTab = tab, errorMessage = null) }
  }

  fun selectFilter(mode: ScanFilterMode) {
    _uiState.update { it.copy(activeFilter = mode) }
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

  /** Procesa una foto capturada o importada usando el motor óptico «Modo Difícil» en Rust. */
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

  /** Importa una imagen desde galería/SAF hacia el lote de escaneo. */
  fun importImageUri(uri: Uri) {
    if (_uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy("Leyendo imagen seleccionada…")
      val read = repository.readUriBytesBounded(uri)
      read.fold(
        onSuccess = { (_, bytes) ->
          _uiState.update { it.copy(isBusy = false, busyMessage = "") }
          addImageBytesToScanBatch(bytes)
        },
        onFailure = { err -> reportFailure(err, "No se pudo leer la imagen elegida.") },
      )
    }
  }

  /** Reprocesa una página del lote con un nuevo filtro o recorte personalizado. */
  fun reprocessScannedPage(pageId: String, newFilter: ScanFilterMode, newQuad: DocumentQuadModel? = null) {
    val target = _uiState.value.scannedPages.firstOrNull { it.id == pageId } ?: return
    if (_uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy("Aplicando filtro ${newFilter.label}…")
      scanOps.reprocessPage(target, newFilter, newQuad).fold(
        onSuccess = { updated ->
          _uiState.update { state ->
            state.copy(
              isBusy = false,
              busyMessage = "",
              scannedPages = state.scannedPages.map { if (it.id == pageId) updated else it },
              statusMessage = "Filtro actualizado a ${newFilter.label}.",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudo reprocesar la página.") },
      )
    }
  }

  fun removeScannedPage(pageId: String) {
    _uiState.update { it.copy(scannedPages = it.scannedPages.filterNot { p -> p.id == pageId }) }
  }

  fun moveScannedPage(index: Int, delta: Int) {
    val list = _uiState.value.scannedPages.toMutableList()
    val dst = index + delta
    if (index !in list.indices || dst !in list.indices) return
    val item = list.removeAt(index)
    list.add(dst, item)
    _uiState.update { it.copy(scannedPages = list) }
  }

  /** Genera y guarda un PDF A4 multipágina (o Modo Cédula si `idCardMode == true` y hay 2 páginas). */
  fun exportScanBatchToPdf(documentName: String, idCardMode: Boolean = false) {
    val pages = _uiState.value.scannedPages
    if (pages.isEmpty() || _uiState.value.isBusy) return
    if (idCardMode && pages.size != 2) {
      _uiState.update { it.copy(errorMessage = "Modo Cédula requiere exactamente 2 páginas (frente y reverso).") }
      return
    }
    viewModelScope.launch {
      setBusy(if (idCardMode) "Armando hoja A4 de cédula…" else "Generando PDF multipágina…")
      scanOps.exportBatch(pages, documentName, idCardMode).fold(
        onSuccess = { entry ->
          repository.clearDrafts()
          val docs = repository.listSavedDocuments()
          _uiState.update {
            it.copy(
              isBusy = false,
              busyMessage = "",
              scannedPages = emptyList(),
              opticalAdvice = "",
              documents = docs,
              selectedTab = NextScanTab.DOCUMENTOS,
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
    if (_uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy("Verificando e importando PDF…")
      val res =
        repository.readUriBytesBounded(uri).fold(
          onSuccess = { (name, bytes) -> repository.savePdfAtomic(name, bytes) },
          onFailure = { Result.failure(it) },
        )
      res.fold(
        onSuccess = { entry ->
          val docs = repository.listSavedDocuments()
          _uiState.update {
            it.copy(
              isBusy = false,
              busyMessage = "",
              documents = docs,
              statusMessage = "PDF importado: ${entry.displayName} (${entry.pageCount} pág.).",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "El archivo seleccionado no es un PDF válido.") },
      )
    }
  }

  fun openViewer(entry: PdfDocumentEntry) {
    _uiState.update { it.copy(viewerDocument = entry, errorMessage = null) }
  }

  fun closeViewer() {
    _uiState.update { it.copy(viewerDocument = null) }
  }

  fun openInEditor(entry: PdfDocumentEntry) {
    val pages = (1..entry.pageCount).map { num -> EditablePdfPage(uid = UUID.randomUUID().toString(), sourcePage1Based = num) }
    _uiState.update {
      it.copy(
        editorDocument = entry,
        editorPages = pages,
        selectedTab = NextScanTab.EDITOR_PDF,
        errorMessage = null,
      )
    }
  }

  fun moveEditorPage(index: Int, delta: Int) {
    val list = _uiState.value.editorPages.toMutableList()
    val dst = index + delta
    if (index !in list.indices || dst !in list.indices) return
    val item = list.removeAt(index)
    list.add(dst, item)
    _uiState.update { it.copy(editorPages = list) }
  }

  fun rotateEditorPage(uid: String) {
    _uiState.update { state ->
      state.copy(
        editorPages =
          state.editorPages.map { p ->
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

  /** Guarda los cambios estructurales (orden/rotación/eliminación) sin rasterizar el PDF. */
  fun saveEditedPdf() {
    val doc = _uiState.value.editorDocument ?: return
    val specs = _uiState.value.editorPages
    if (specs.isEmpty() || _uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy("Aplicando cambios estructurales al PDF…")
      pdfOps.saveReorderedPdf(doc, specs).fold(
        onSuccess = { entry ->
          val docs = repository.listSavedDocuments()
          _uiState.update {
            it.copy(
              isBusy = false,
              busyMessage = "",
              documents = docs,
              editorDocument = entry,
              editorPages = (1..entry.pageCount).map { n -> EditablePdfPage(UUID.randomUUID().toString(), n) },
              statusMessage = "PDF editado guardado: ${entry.displayName} (${entry.pageCount} pág.).",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudieron guardar los cambios del PDF.") },
      )
    }
  }

  /** Limpia metadatos ocultos (`/Info` y XMP) del PDF abierto en el editor. */
  fun stripMetadataOfEditedPdf() {
    val doc = _uiState.value.editorDocument ?: return
    if (_uiState.value.isBusy) return
    viewModelScope.launch {
      setBusy("Limpiando metadatos ocultos del PDF…")
      pdfOps.stripMetadata(doc).fold(
        onSuccess = { entry ->
          val docs = repository.listSavedDocuments()
          _uiState.update {
            it.copy(
              isBusy = false,
              busyMessage = "",
              documents = docs,
              statusMessage = "Metadatos eliminados: ${entry.displayName}.",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudieron limpiar los metadatos del PDF.") },
      )
    }
  }

  fun toggleMergeSelection(docId: String) {
    _uiState.update { state ->
      val next = if (docId in state.selectedMergeIds) state.selectedMergeIds - docId else state.selectedMergeIds + docId
      state.copy(selectedMergeIds = next)
    }
  }

  /** Une los PDFs marcados en la biblioteca en un solo documento sin perder calidad vectorial. */
  fun mergeSelectedDocuments() {
    val selected = _uiState.value.documents.filter { it.id in _uiState.value.selectedMergeIds }
    if (selected.size < 2 || _uiState.value.isBusy) {
      _uiState.update { it.copy(errorMessage = "Selecciona al menos 2 PDFs para unirlos.") }
      return
    }
    viewModelScope.launch {
      setBusy("Uniendo ${selected.size} documentos PDF…")
      pdfOps.mergeDocuments(selected).fold(
        onSuccess = { entry ->
          val docs = repository.listSavedDocuments()
          _uiState.update {
            it.copy(
              isBusy = false,
              busyMessage = "",
              documents = docs,
              selectedMergeIds = emptySet(),
              statusMessage = "PDFs unidos en ${entry.displayName} (${entry.pageCount} pág.).",
              errorMessage = null,
            )
          }
        },
        onFailure = { err -> reportFailure(err, "No se pudieron unir los archivos PDF.") },
      )
    }
  }

  fun deleteDocument(entry: PdfDocumentEntry) {
    viewModelScope.launch {
      repository.deleteDocument(entry).fold(
        onSuccess = {
          val docs = repository.listSavedDocuments()
          _uiState.update { state ->
            state.copy(
              documents = docs,
              selectedMergeIds = state.selectedMergeIds - entry.id,
              editorDocument = if (state.editorDocument?.id == entry.id) null else state.editorDocument,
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

  private fun setBusy(msg: String) {
    _uiState.update { it.copy(isBusy = true, busyMessage = msg, errorMessage = null) }
  }

  private fun reportFailure(err: Throwable, fallback: String) {
    val msg = err.message?.takeIf { it.isNotBlank() } ?: fallback
    _uiState.update { it.copy(isBusy = false, busyMessage = "", errorMessage = msg) }
  }
}
