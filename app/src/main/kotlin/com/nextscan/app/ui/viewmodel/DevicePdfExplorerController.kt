package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.storage.DevicePdfDiscoveryRepository
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.QuickViewStageOutcome
import com.nextscan.app.domain.model.DevicePdfEntry
import com.nextscan.app.domain.model.LinkedPdfFolder
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfViewerOrigin
import com.nextscan.app.domain.model.PdfViewerRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado observable del explorador «PDFs en tu teléfono» desacoplado de [NextScanViewModel]. */
data class DevicePdfExplorerUiState(
  val devicePdfs: List<DevicePdfEntry> = emptyList(),
  val linkedFolders: List<LinkedPdfFolder> = emptyList(),
  val isLoading: Boolean = false,
)

/**
 * Coordinador dedicado para explorar PDFs del dispositivo vía SAF persistente + `MediaStore`,
 * abrirlos al instante en Modo Lectura Rápida sin duplicar bytes y promoverlos a la bóveda
 * privada solo cuando el usuario decide guardarlos o editarlos.
 */
class DevicePdfExplorerController(
  private val scope: CoroutineScope,
  private val discoveryRepo: DevicePdfDiscoveryRepository,
  private val vaultRepository: DocumentVaultRepository,
  private val uiStateFlow: MutableStateFlow<NextScanUiState>,
  private val onReloadVaultDocuments: suspend () -> List<PdfDocumentEntry>,
  private val onNotice: (String, Boolean) -> Unit,
) {

  private val _explorerState = MutableStateFlow(DevicePdfExplorerUiState())
  val explorerState: StateFlow<DevicePdfExplorerUiState> = _explorerState.asStateFlow()
  private var refreshJob: kotlinx.coroutines.Job? = null
  private var quickViewJob: kotlinx.coroutines.Job? = null

  init {
    scope.launch {
      val folders = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { discoveryRepo.listLinkedFolders() }
      _explorerState.update { it.copy(linkedFolders = folders) }
    }
  }

  /** Actualiza la lista de PDFs del teléfono desde carpetas SAF enlazadas y `MediaStore`. */
  fun refreshDevicePdfs() {
    refreshJob?.cancel()
    _explorerState.update { it.copy(isLoading = true) }
    refreshJob =
      scope.launch {
        val (folders, items) =
          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val linked = discoveryRepo.listLinkedFolders()
            val found = runCancelSafeCatching { discoveryRepo.discoverDevicePdfs() }.getOrDefault(emptyList())
            linked to found
          }
        _explorerState.update { it.copy(devicePdfs = items, linkedFolders = folders, isLoading = false) }
      }
  }

  /** Registra una carpeta SAF elegida por el usuario y recarga de inmediato sus PDFs. */
  fun connectSafFolder(treeUri: Uri) {
    scope.launch {
      val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { discoveryRepo.registerLinkedFolder(treeUri) }
      res.fold(
        onSuccess = { folder ->
          onNotice("Carpeta «${folder.displayLabel}» conectada.", false)
          refreshDevicePdfs()
        },
        onFailure = { err -> onNotice(err.message ?: "No se pudo conectar la carpeta elegida.", true) },
      )
    }
  }

  /** Desvincula una carpeta SAF y libera el permiso persistente de lectura. */
  fun unlinkSafFolder(treeUriString: String) {
    scope.launch {
      val updated = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { discoveryRepo.unlinkFolder(treeUriString) }
      _explorerState.update { it.copy(linkedFolders = updated) }
      refreshDevicePdfs()
    }
  }

  /**
   * Abre cualquier PDF externo (`ACTION_VIEW` o del explorador del dispositivo) en Modo Lectura
   * Rápida sin duplicarlo en la bóveda, manteniendo la clasificación de contraseña y Modo Seguro.
   */
  fun openExternalPdfQuickView(uri: Uri) {
    quickViewJob?.cancel()
    uiStateFlow.update { it.copy(isBusy = true, busyMessage = "Abriendo PDF de forma segura…", errorMessage = null) }
    quickViewJob =
      scope.launch {
        discoveryRepo.stageExternalPdfForQuickView(uri).fold(
          onSuccess = { outcome ->
            when (outcome) {
              is QuickViewStageOutcome.Ready ->
                uiStateFlow.update {
                  it.copy(
                    isBusy = false,
                    busyMessage = "",
                    errorMessage = null,
                    viewerRequest =
                      PdfViewerRequest(
                        document = outcome.tempDocument,
                        initialPageIndex = 0,
                        origin = PdfViewerOrigin.EXTERNAL_QUICK_VIEW,
                        sourceUriString = outcome.sourceUriString,
                      ),
                  )
                }
              is QuickViewStageOutcome.RequiresPassword ->
                uiStateFlow.update {
                  it.copy(
                    isBusy = false,
                    busyMessage = "",
                    pendingPasswordImport = PendingPasswordPdfImport(outcome.displayName, outcome.rawBytes, openInViewer = true),
                  )
                }
              is QuickViewStageOutcome.RequiresSafeRead ->
                uiStateFlow.update {
                  it.copy(
                    isBusy = false,
                    busyMessage = "",
                    pendingSafeReadImport =
                      PendingSafeReadPdfImport(outcome.displayName, outcome.rawBytes, outcome.detectedFeatures, openInViewer = true),
                  )
                }
            }
          },
          onFailure = { err ->
            uiStateFlow.update { it.copy(isBusy = false, busyMessage = "") }
            onNotice(err.message ?: "No se pudo abrir el PDF seleccionado.", true)
          },
        )
      }
  }

  /** Promueve el PDF abierto en Lectura Rápida hacia la bóveda privada (y opcionalmente abre el editor). */
  fun promoteQuickViewToVault(
    tempDoc: PdfDocumentEntry,
    openEditorAfter: Boolean = false,
    onOpenEditor: (PdfDocumentEntry) -> Unit = {},
  ) {
    uiStateFlow.update { it.copy(isBusy = true, busyMessage = "Guardando copia en bóveda…", errorMessage = null) }
    scope.launch {
      discoveryRepo.promoteQuickViewToVault(tempDoc, vaultRepository).fold(
        onSuccess = { saved ->
          val docs = onReloadVaultDocuments()
          uiStateFlow.update { s ->
            s.copy(
              isBusy = false,
              busyMessage = "",
              documents = docs,
              viewerRequest =
                if (openEditorAfter) null
                else s.viewerRequest?.copy(document = saved, origin = PdfViewerOrigin.VAULT),
              statusMessage = "Guardado en tu bóveda: «${saved.displayName}».",
              errorMessage = null,
            )
          }
          if (openEditorAfter) onOpenEditor(saved)
        },
        onFailure = { err ->
          uiStateFlow.update { it.copy(isBusy = false, busyMessage = "") }
          onNotice(err.message ?: "No se pudo guardar el PDF en la bóveda.", true)
        },
      )
    }
  }

  /** Limpia el caché efímero del visor rápido al bloquear la bóveda por seguridad. */
  fun purgeQuickViewerCache() {
    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
      discoveryRepo.purgeQuickViewerCache()
    }
  }
}
