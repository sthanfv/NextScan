package com.nextscan.app.ui.viewmodel

import android.content.Context
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.PdfAcroFormEngine
import com.nextscan.app.data.pdf.PdfReviewAndAnnotationsEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.FrequentProfileStore
import com.nextscan.app.data.storage.StampLibraryStore
import com.nextscan.app.domain.model.FrequentUserProfile
import com.nextscan.app.domain.model.PdfAcroFieldUpdate
import com.nextscan.app.domain.model.PdfAcroFormField
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExtractedImageItem
import com.nextscan.app.domain.model.PdfReviewAnnotationSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.SavedStampAsset
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado reactivo de la **Fase 3 — Revisión, Formularios AcroForm y Estudio de Sellos**. */
data class PdfPhase3UiState(
  val activeDocument: PdfDocumentEntry? = null,
  val showReviewDialog: Boolean = false,
  val showAcroFormDialog: Boolean = false,
  val isLoadingForm: Boolean = false,
  val formFields: List<PdfAcroFormField> = emptyList(),
  val frequentProfile: FrequentUserProfile = FrequentUserProfile(),
  val showStampStudioDialog: Boolean = false,
  val savedStamps: List<SavedStampAsset> = emptyList(),
  val lastExtractedImages: List<PdfExtractedImageItem> = emptyList(),
  val lastExtractedZipFile: File? = null,
)

/**
 * Controlador desacoplado de la Fase 3 para mantener `NextScanViewModel` y
 * `PdfPhase2ToolkitController` concisos y estrictamente `≤ 400` líneas.
 */
class PdfPhase3Controller(
  private val scope: CoroutineScope,
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val cacheDir: File,
  private val scheduler: ProcessingScheduler?,
  private val isLowRamTier: Boolean,
  private val onVaultChanged: suspend () -> Unit,
  private val onNotice: (String, Boolean) -> Unit,
  private val onBusyChanged: (Boolean, String) -> Unit,
) {
  private val _state = MutableStateFlow(PdfPhase3UiState())
  val state: StateFlow<PdfPhase3UiState> = _state.asStateFlow()

  private var profileStore: FrequentProfileStore? = null
  private var stampStore: StampLibraryStore? = null
  private var acroFormJob: kotlinx.coroutines.Job? = null
  private var storeRefreshJob: kotlinx.coroutines.Job? = null

  /** Enlaza almacenes locales al recibir un `Context` de aplicación sin retener `Activity` ni bloquear el hilo UI. */
  fun attachContext(context: Context) {
    if (profileStore != null && stampStore != null) return
    val appCtx = context.applicationContext
    profileStore = FrequentProfileStore(appCtx)
    stampStore = StampLibraryStore(appCtx)
    refreshStoresAsync()
  }

  /** Permite inyectar almacenes específicos desde pruebas unitarias e integración. */
  internal fun attachStoresForTest(profile: FrequentProfileStore, stamps: StampLibraryStore) {
    profileStore = profile
    stampStore = stamps
    val prof = profile.load()
    val saved = stamps.listStamps()
    _state.update { it.copy(frequentProfile = prof, savedStamps = saved) }
  }

  fun openReview(doc: PdfDocumentEntry) {
    _state.update { it.copy(activeDocument = doc, showReviewDialog = true) }
  }

  fun dismissReview() {
    _state.update { it.copy(showReviewDialog = false) }
  }

  fun openAcroForm(doc: PdfDocumentEntry) {
    acroFormJob?.cancel()
    _state.update {
      it.copy(
        activeDocument = doc,
        showAcroFormDialog = true,
        isLoadingForm = true,
        formFields = emptyList(),
      )
    }
    acroFormJob =
      scope.launch {
        val loadedProfile = withContext(Dispatchers.IO) { profileStore?.load() }
        val fields =
          runCpu {
            val bytes = readBytesSafe(doc).getOrNull() ?: return@runCpu emptyList()
            PdfAcroFormEngine.inspectFormFields(bytes)
          }
        if (!_state.value.showAcroFormDialog) return@launch
        _state.update {
          it.copy(
            isLoadingForm = false,
            formFields = fields,
            frequentProfile = loadedProfile ?: it.frequentProfile,
          )
        }
      }
  }

  fun dismissAcroForm() {
    acroFormJob?.cancel()
    acroFormJob = null
    _state.update { it.copy(showAcroFormDialog = false, isLoadingForm = false) }
  }

  fun openStampStudio(doc: PdfDocumentEntry) {
    _state.update { it.copy(activeDocument = doc, showStampStudioDialog = true) }
    refreshStoresAsync()
  }

  fun dismissStampStudio() {
    _state.update { it.copy(showStampStudioDialog = false) }
  }

  fun saveFrequentProfile(profile: FrequentUserProfile) {
    val store = profileStore
    if (store == null) {
      onNotice("Almacén de datos frecuentes no inicializado.", true)
      return
    }
    scope.launch {
      val saved = withContext(Dispatchers.IO) { store.save(profile) }
      saved.fold(
        onSuccess = { clean ->
          _state.update { it.copy(frequentProfile = clean) }
          onNotice("Datos frecuentes guardados de forma local.", false)
        },
        onFailure = { err -> onNotice(err.message ?: "No se pudieron guardar los datos frecuentes.", true) },
      )
    }
  }

  fun saveStampAsset(label: String, pngBytes: ByteArray) {
    val store = stampStore ?: return onNotice("Biblioteca de sellos no inicializada.", true)
    scope.launch {
      val res = withContext(Dispatchers.IO) { store.saveStamp(label, pngBytes).map { it to store.listStamps() } }
      res.fold(
        onSuccess = { (entry, updatedList) ->
          _state.update { it.copy(savedStamps = updatedList) }
          onNotice("Sello «${entry.label}» guardado en Mis sellos.", false)
        },
        onFailure = { err -> onNotice(err.message ?: "No se pudo guardar el sello.", true) },
      )
    }
  }

  fun deleteStampAsset(id: String) {
    val store = stampStore ?: return
    scope.launch {
      val updated = withContext(Dispatchers.IO) { store.deleteStamp(id) }
      _state.update { it.copy(savedStamps = updated) }
    }
  }

  fun stampAssetOntoDocument(doc: PdfDocumentEntry, stamp: SavedStampAsset, page1Based: Int) {
    val store = stampStore ?: return
    onBusyChanged(true, "Estampando «${stamp.label}» en el PDF…")
    scope.launch {
      try {
        val res =
          runCpu {
            val stampBytes = store.readStampBytes(stamp).getOrElse { return@runCpu Result.failure(it) }
            val pdfBytes = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
            val placement =
              PdfSignaturePlacement(
                page1Based = page1Based.coerceAtLeast(1),
                xNorm = 0.62f,
                yNorm = 0.72f,
                widthNorm = 0.24f,
                heightNorm = 0.12f,
                dateLabel = null,
              )
            val stamped =
              engine.stampSignatureOnPdf(
                pdfBytes = pdfBytes,
                signaturePng = stampBytes,
                placement = placement,
              ).getOrElse { return@runCpu Result.failure(it) }
            repository.savePdfAtomic("${doc.displayName}_sellado", stamped, initialFolder = doc.folder)
          }
        res.fold(
          onSuccess = { saved ->
            onVaultChanged()
            _state.update { it.copy(showStampStudioDialog = false) }
            onNotice("Guardado «${saved.displayName}» con el sello aplicado.", false)
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudo aplicar el sello al PDF.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
    }
  }

  fun applyReviewAnnotation(doc: PdfDocumentEntry, spec: PdfReviewAnnotationSpec) {
    onBusyChanged(true, "Aplicando ${spec.type.labelEs.lowercase()}…")
    scope.launch {
      try {
        val res =
          runCpu {
            val pdfBytes = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
            val out = PdfReviewAndAnnotationsEngine.applyReviewAnnotation(pdfBytes, spec)
              .getOrElse { return@runCpu Result.failure(it) }
            repository.savePdfAtomic("${doc.displayName}_revisado", out, initialFolder = doc.folder)
          }
        res.fold(
          onSuccess = { saved ->
            onVaultChanged()
            _state.update { it.copy(showReviewDialog = false) }
            onNotice("Guardado «${saved.displayName}» con la anotación estándar PDF.", false)
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudo aplicar la anotación.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
    }
  }

  fun saveFilledForm(doc: PdfDocumentEntry, updates: List<PdfAcroFieldUpdate>) {
    onBusyChanged(true, "Guardando formulario rellenado…")
    scope.launch {
      try {
        val res =
          runCpu {
            val pdfBytes = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
            val out = PdfAcroFormEngine.fillFormFields(pdfBytes, updates).getOrElse { return@runCpu Result.failure(it) }
            repository.savePdfAtomic("${doc.displayName}_rellenado", out, initialFolder = doc.folder)
          }
        res.fold(
          onSuccess = { saved ->
            onVaultChanged()
            _state.update { it.copy(showAcroFormDialog = false) }
            onNotice("Guardado «${saved.displayName}» con ${updates.size} campo(s) actualizado(s).", false)
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudo guardar el formulario.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
    }
  }

  fun extractAllImages(doc: PdfDocumentEntry) {
    onBusyChanged(true, "Extrayendo imágenes incrustadas…")
    scope.launch {
      try {
        val res =
          runCpu {
            val pdfBytes = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
            val images = PdfReviewAndAnnotationsEngine.extractAllEmbeddedImages(pdfBytes)
              .getOrElse { return@runCpu Result.failure(it) }
            if (images.isEmpty()) return@runCpu Result.success(images to null)
            val zipBytes = PdfReviewAndAnnotationsEngine.buildImagesZipBytes(images)
              .getOrElse { return@runCpu Result.failure(it) }
            val outDir = File(cacheDir, "extracted_images").apply { mkdirs() }
            val safeName =
              com.nextscan.app.data.storage.VaultPdfFileIo.sanitizeFileName(doc.displayName).take(32).ifBlank { "documento" }
            val unique = java.util.UUID.randomUUID().toString().replace("-", "").take(6)
            val zipFile = File(outDir, "imagenes_${safeName}_$unique.zip")
            val tmpZip = File(outDir, "${zipFile.name}.tmp")
            val canonRoot = outDir.canonicalPath + File.separator
            if (!zipFile.canonicalPath.startsWith(canonRoot) || !tmpZip.canonicalPath.startsWith(canonRoot)) {
              throw SecurityException("Ruta de exportación ZIP fuera del área temporal permitida.")
            }
            tmpZip.writeBytes(zipBytes)
            if (!tmpZip.renameTo(zipFile)) {
              zipFile.writeBytes(zipBytes)
              runCatching { tmpZip.delete() }
            }
            Result.success(images to zipFile)
          }
        res.fold(
          onSuccess = { (images, zipFile) ->
            _state.update { it.copy(lastExtractedImages = images, lastExtractedZipFile = zipFile) }
            if (images.isEmpty()) {
              onNotice("No se encontraron imágenes incrustadas extraíbles en este PDF.", false)
            } else {
              onNotice("Extraídas ${images.size} imagen(es) en paquete ZIP local.", false)
            }
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudieron extraer las imágenes del PDF.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
    }
  }

  private fun refreshStoresAsync() {
    val pStore = profileStore
    val sStore = stampStore
    if (pStore == null && sStore == null) return
    storeRefreshJob?.cancel()
    storeRefreshJob =
      scope.launch {
        val (prof, stamps) =
          withContext(Dispatchers.IO) {
            (pStore?.load() ?: FrequentUserProfile()) to sStore?.listStamps().orEmpty()
          }
        _state.update { it.copy(frequentProfile = prof, savedStamps = stamps) }
      }
  }

  private suspend fun readBytesSafe(doc: PdfDocumentEntry): Result<ByteArray> =
    runCancelSafeCatching {
      val fromVault = repository.readDocumentBytes(doc, isLowRamTier)
      if (fromVault.isSuccess) return@runCancelSafeCatching fromVault.getOrThrow()
      val quickRoot = File(cacheDir, com.nextscan.app.data.storage.DevicePdfDiscoveryRepository.QUICK_VIEWER_DIR).canonicalPath + File.separator
      val f = File(doc.filePath)
      val maxBytes =
        if (isLowRamTier) DocumentVaultRepository.MAX_SAFE_LOW_RAM_PDF_BYTES
        else DocumentVaultRepository.MAX_URI_BYTES.toLong()
      if (f.isFile && f.canonicalPath.startsWith(quickRoot) && f.length() in 1L..maxBytes) {
        withContext(Dispatchers.IO) { f.readBytes() }
      } else {
        throw fromVault.exceptionOrNull() ?: SecurityException("El documento solicitado está fuera del almacenamiento seguro.")
      }
    }

  private suspend fun <T> runCpu(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runCpuTask(block) else withContext(Dispatchers.Default) { block() }
}
