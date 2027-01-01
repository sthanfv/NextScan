package com.nextscan.app.ui.viewmodel

import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.PdfCompareEngine
import com.nextscan.app.data.pdf.PdfLayoutAndPrintEngine
import com.nextscan.app.data.pdf.PdfRepairEngine
import com.nextscan.app.data.pdf.PdfSmartSplitAndMergeEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.PdfComparisonReport
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfImpositionMode
import com.nextscan.app.domain.model.PdfStandardPageSize
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado reactivo de las herramientas avanzadas de manipulación PDF (Fase 2). */
data class PdfPhase2UiState(
  val activeDocument: PdfDocumentEntry? = null,
  val showToolkitSheet: Boolean = false,
  val showCompareDialog: Boolean = false,
  val compareTargetDocument: PdfDocumentEntry? = null,
  val isComparing: Boolean = false,
  val comparisonReport: PdfComparisonReport? = null,
  val comparisonError: String? = null,
)

/**
 * Controlador desacoplado de la **Fase 2 — Arsenal Avanzado PDF** para mantener
 * [NextScanViewModel] ligero y estrictamente por debajo de 400 líneas.
 */
class PdfPhase2ToolkitController(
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
  private val _state = MutableStateFlow(PdfPhase2UiState())
  val state: StateFlow<PdfPhase2UiState> = _state.asStateFlow()
  private var compareJob: kotlinx.coroutines.Job? = null

  /** Controlador de Fase 3 (anotaciones, formularios AcroForm, extracción de imágenes y Mis sellos). */
  val phase3: PdfPhase3Controller =
    PdfPhase3Controller(scope, engine, repository, cacheDir, scheduler, isLowRamTier, onVaultChanged, onNotice, onBusyChanged)

  fun openToolkit(document: PdfDocumentEntry) {
    _state.update { it.copy(activeDocument = document, showToolkitSheet = true) }
  }

  fun dismissToolkit() {
    _state.update { it.copy(showToolkitSheet = false) }
  }

  fun openCompare(document: PdfDocumentEntry) {
    compareJob?.cancel()
    _state.update {
      it.copy(
        activeDocument = document,
        showToolkitSheet = false,
        showCompareDialog = true,
        compareTargetDocument = null,
        isComparing = false,
        comparisonReport = null,
        comparisonError = null,
      )
    }
  }

  fun dismissCompare() {
    compareJob?.cancel()
    compareJob = null
    _state.update { it.copy(showCompareDialog = false, comparisonReport = null, comparisonError = null, isComparing = false) }
  }

  fun runComparison(first: PdfDocumentEntry, second: PdfDocumentEntry) {
    compareJob?.cancel()
    _state.update { it.copy(compareTargetDocument = second, isComparing = true, comparisonReport = null, comparisonError = null) }
    compareJob =
      scope.launch {
        val res =
          runCpu {
            PdfCompareEngine.compareFiles(
              firstFile = File(first.filePath),
              firstName = first.displayName,
              secondFile = File(second.filePath),
              secondName = second.displayName,
              includeVisualPreviews = !isLowRamTier,
            )
          }
        if (!_state.value.showCompareDialog) return@launch
        res.fold(
          onSuccess = { report ->
            _state.update { it.copy(isComparing = false, comparisonReport = report, comparisonError = null) }
          },
          onFailure = { err ->
            val msg = err.message ?: "No se pudieron comparar los documentos."
            _state.update { it.copy(isComparing = false, comparisonError = msg) }
          },
        )
      }
  }

  fun flattenDocument(doc: PdfDocumentEntry) =
    runTransform(doc, "Aplanando firmas, sellos y campos…", "aplanado") { raw ->
      PdfLayoutAndPrintEngine.flattenPdf(cacheDir, raw)
    }

  fun convertToGrayscale(doc: PdfDocumentEntry) =
    runTransform(doc, "Convirtiendo a escala de grises…", "grises") { raw ->
      PdfLayoutAndPrintEngine.convertToGrayscale(cacheDir, raw)
    }

  fun normalizePageSize(doc: PdfDocumentEntry, target: PdfStandardPageSize) =
    runTransform(doc, "Unificando páginas a ${target.labelEs}…", if (target == PdfStandardPageSize.A4) "A4" else "Carta") { raw ->
      PdfLayoutAndPrintEngine.normalizePageSizes(cacheDir, raw, target)
    }

  fun imposeDocument(doc: PdfDocumentEntry, mode: PdfImpositionMode, sheet: PdfStandardPageSize) =
    runTransform(doc, "Preparando impresión (${mode.labelEs})…", mode.name.lowercase()) { raw ->
      PdfLayoutAndPrintEngine.imposeForPrint(cacheDir, raw, mode, sheet)
    }

  fun repairDocument(doc: PdfDocumentEntry) {
    onBusyChanged(true, "Analizando y reparando estructura PDF…")
    scope.launch {
      try {
        val result =
          runCpu {
            val raw = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
            val report = PdfRepairEngine.repairPdfBytes(raw).getOrElse { return@runCpu Result.failure(it) }
            val saved = repository.savePdfAtomic("${doc.displayName}_reparado", report.repairedBytes, initialFolder = doc.folder)
              .getOrElse { return@runCpu Result.failure(it) }
            Result.success(saved to report)
          }
        result.fold(
          onSuccess = { (saved, report) ->
            onVaultChanged()
            onNotice("Reparado «${saved.displayName}» (${report.recoveredPages} págs., ${report.recoveredObjects} objetos).", false)
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudo reparar el archivo PDF.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
    }
  }

  fun splitByMaxSizeMb(doc: PdfDocumentEntry, maxMb: Int) {
    val budgetBytes = maxMb.coerceIn(1, 50) * 1024L * 1024L
    runSplitOperation(doc, "Dividiendo PDF en partes < $maxMb MB…") { raw, pageCount ->
      PdfSmartSplitAndMergeEngine.splitByMaxSizeBytes(engine, raw, pageCount, budgetBytes)
    }
  }

  fun splitEveryNPages(doc: PdfDocumentEntry, pagesPerPart: Int) =
    runSplitOperation(doc, "Dividiendo cada $pagesPerPart página(s)…") { raw, pageCount ->
      PdfSmartSplitAndMergeEngine.splitEveryNPages(engine, raw, pageCount, pagesPerPart)
    }

  fun splitOddEven(doc: PdfDocumentEntry) =
    runSplitOperation(doc, "Separando páginas impares y pares…") { raw, pageCount ->
      PdfSmartSplitAndMergeEngine.splitOddEven(engine, raw, pageCount)
    }

  fun mergeWithOutlines(selected: List<PdfDocumentEntry>) {
    if (selected.size < 2) {
      onNotice("Selecciona al menos 2 PDFs para unir con índice.", true)
      return
    }
    onBusyChanged(true, "Uniendo ${selected.size} PDFs con índice automático…")
    scope.launch {
      try {
        val result =
          runCpu {
            val pairs = ArrayList<Pair<String, ByteArray>>(selected.size)
            for (doc in selected) {
              val bytes = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
              pairs += doc.displayName to bytes
            }
            val merged = PdfSmartSplitAndMergeEngine.mergeWithOutlines(engine, pairs).getOrElse { return@runCpu Result.failure(it) }
            val sharedFolder = selected.map { it.folder }.distinct().singleOrNull().orEmpty()
            repository.savePdfAtomic("Unido_Indice_${selected.first().displayName}", merged, initialFolder = sharedFolder)
          }
        result.fold(
          onSuccess = { saved ->
            onVaultChanged()
            onNotice("Guardado «${saved.displayName}» con Tabla de Contenidos (${selected.size} capítulos).", false)
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudieron unir los PDFs con índice.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
    }
  }

  private fun runTransform(
    doc: PdfDocumentEntry,
    busyMsg: String,
    suffix: String,
    transform: (ByteArray) -> Result<ByteArray>,
  ) {
    onBusyChanged(true, busyMsg)
    scope.launch {
      try {
        val res =
          runCpu {
            val raw = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
            val out = transform(raw).getOrElse { return@runCpu Result.failure(it) }
            repository.savePdfAtomic("${doc.displayName}_$suffix", out, initialFolder = doc.folder)
          }
        res.fold(
          onSuccess = { saved ->
            onVaultChanged()
            onNotice("Guardado: ${saved.displayName} (${saved.pageCount} pág.).", false)
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudo completar la operación PDF.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
    }
  }

  private fun runSplitOperation(
    doc: PdfDocumentEntry,
    busyMsg: String,
    splitter: (ByteArray, Int) -> Result<List<com.nextscan.app.domain.model.PdfSplitPart>>,
  ) {
    onBusyChanged(true, busyMsg)
    scope.launch {
      try {
        val res =
          runCpu {
            val raw = readBytesSafe(doc).getOrElse { return@runCpu Result.failure(it) }
            val count = engine.inspectPdfPageCount(raw).getOrDefault(doc.pageCount).coerceAtLeast(1)
            val parts = splitter(raw, count).getOrElse { return@runCpu Result.failure(it) }
            var savedCount = 0
            var oversizedCount = 0
            for (part in parts) {
              repository.savePdfAtomic("${doc.displayName}_${part.suffix}", part.pdfBytes, initialFolder = doc.folder)
                .getOrElse { return@runCpu Result.failure(it) }
              savedCount++
              if (part.exceedsTargetSize) oversizedCount++
            }
            Result.success(savedCount to oversizedCount)
          }
        res.fold(
          onSuccess = { (count, oversized) ->
            onVaultChanged()
            val extra = if (oversized > 0) " ($oversized hoja(s) ya superan el límite por sí solas)" else ""
            onNotice("División completada: $count archivo(s) guardados en la bóveda$extra.", false)
          },
          onFailure = { err -> onNotice(err.message ?: "No se pudo dividir el documento.", true) },
        )
      } finally {
        onBusyChanged(false, "")
      }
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
