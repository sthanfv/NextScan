package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.PdfSecurityClassifier
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runSuspendCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.pdf.PdfPasswordCryptoEngine
import com.nextscan.app.data.pdf.SearchablePdfComposer
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.PdfSecurityVerdict
import com.nextscan.app.domain.model.PdfViewerRequest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Resultado tipado de la importación de PDFs externos con soporte de contraseña y Modo Seguro. */
internal sealed interface ClassifiedImportOutcome {
  data class Imported(val entry: PdfDocumentEntry, val openInViewer: Boolean) : ClassifiedImportOutcome
  data class RequiresPassword(val pending: PendingPasswordPdfImport) : ClassifiedImportOutcome
  data class RequiresSafeRead(val pending: PendingSafeReadPdfImport) : ClassifiedImportOutcome
}

/**
 * Operaciones v2.0.0 de seguridad documental, cifrado AES-128, Modo de Lectura Segura,
 * censura irreversible y PDF buscable (`3 Tr`), desacopladas de [NextScanViewModel].
 */
internal class V2SecurityAndOcrOperations(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val scheduler: ProcessingScheduler? = null,
  private val isLowRamTier: Boolean = false,
  private val draftManager: EditorWorkingDraftManager? = null,
  private val searchableComposer: SearchablePdfComposer? = null,
) {
  private suspend fun <T> runCpu(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runCpuTask(block) else withContext(Dispatchers.Default) { block() }

  /** Clasifica e importa uno o varios PDFs externos soportando contraseña y Modo Seguro. */
  suspend fun importExternalUrisClassified(
    uris: List<Uri>,
    openInViewer: Boolean,
    onProgress: (String) -> Unit = {},
  ): Result<ClassifiedImportOutcome> {
    if (uris.size > DocumentSecurityValidator.MAX_IMPORT_PDF_BATCH) {
      return Result.failure(
        IllegalArgumentException("Puedes importar hasta ${DocumentSecurityValidator.MAX_IMPORT_PDF_BATCH} documentos a la vez."),
      )
    }
    val validPairs = ArrayList<Pair<String, ByteArray>>(uris.size)
    for ((idx, uri) in uris.withIndex()) {
      onProgress(if (uris.size > 1) "Verificando documento ${idx + 1} de ${uris.size}…" else "Verificando seguridad del PDF…")
      val pair = repository.readUriBytesBounded(uri).getOrElse { return Result.failure(it) }
      when (val verdict = PdfSecurityClassifier.classifyPdfBytes(pair.second)) {
        PdfSecurityVerdict.Valid -> validPairs.add(pair)
        is PdfSecurityVerdict.EncryptedRequiresPassword -> {
          if (uris.size == 1) {
            return Result.success(
              ClassifiedImportOutcome.RequiresPassword(PendingPasswordPdfImport(pair.first, pair.second, openInViewer)),
            )
          }
          return Result.failure(IllegalArgumentException("«${pair.first}»: ${verdict.detailEs}"))
        }
        is PdfSecurityVerdict.SanitizableActiveContent -> {
          if (uris.size == 1) {
            return Result.success(
              ClassifiedImportOutcome.RequiresSafeRead(
                PendingSafeReadPdfImport(pair.first, pair.second, verdict.detectedFeatures, openInViewer),
              ),
            )
          }
          val clean = engine.sanitizeActivePdfContent(pair.second).getOrElse { return Result.failure(it) }
          DocumentSecurityValidator.validatePdfBytes(clean).onFailure { return Result.failure(it) }
          validPairs.add(pair.first to clean)
        }
        is PdfSecurityVerdict.RejectedUnsafe ->
          return Result.failure(IllegalArgumentException("«${pair.first}»: ${verdict.reasonEs}"))
      }
      if (idx + 1 < uris.size) scheduler?.breatheBetweenHeavySteps()
    }
    if (validPairs.size == 1) {
      val (name, bytes) = validPairs.first()
      return repository.savePdfAtomic(name, bytes).map { ClassifiedImportOutcome.Imported(it, openInViewer) }
    }
    onProgress("Uniendo ${validPairs.size} documentos…")
    val merged = runCpu { engine.mergePdfs(validPairs.map { it.second }) }.getOrElse { return Result.failure(it) }
    return repository.savePdfAtomic("Unido_${validPairs.first().first}", merged)
      .map { ClassifiedImportOutcome.Imported(it, openInViewer) }
  }

  /** Descifra en memoria un PDF protegido con contraseña y continúa el flujo seguro de importación. */
  suspend fun unlockPendingPasswordPdf(
    pending: PendingPasswordPdfImport,
    passwordChars: CharArray,
  ): Result<ClassifiedImportOutcome> =
    runCpu {
      try {
        val decrypted = PdfPasswordCryptoEngine.decryptPdfWithPassword(pending.rawBytes, passwordChars)
          .getOrElse { return@runCpu Result.failure(it) }
        when (val verdict = PdfSecurityClassifier.classifyPdfBytes(decrypted)) {
          PdfSecurityVerdict.Valid ->
            repository.savePdfAtomic(pending.displayName, decrypted)
              .map { ClassifiedImportOutcome.Imported(it, pending.openInViewer) }
          is PdfSecurityVerdict.SanitizableActiveContent ->
            Result.success(
              ClassifiedImportOutcome.RequiresSafeRead(
                PendingSafeReadPdfImport(pending.displayName, decrypted, verdict.detectedFeatures, pending.openInViewer),
              ),
            )
          is PdfSecurityVerdict.EncryptedRequiresPassword ->
            Result.failure(IllegalArgumentException("El documento aún presenta cifrado no compatible."))
          is PdfSecurityVerdict.RejectedUnsafe ->
            Result.failure(IllegalArgumentException(verdict.reasonEs))
        }
      } finally {
        passwordChars.fill('\u0000')
      }
    }

  /** Neutraliza scripts/acciones activas y guarda una copia segura del PDF en la bóveda local. */
  suspend fun confirmSafeReadImport(pending: PendingSafeReadPdfImport): Result<PdfDocumentEntry> =
    runCpu {
      val clean = engine.sanitizeActivePdfContent(pending.rawBytes).getOrElse { return@runCpu Result.failure(it) }
      DocumentSecurityValidator.validatePdfBytes(clean).onFailure { return@runCpu Result.failure(it) }
      repository.savePdfAtomic("${pending.displayName}_seguro", clean)
    }

  /** Convierte un PDF existente en PDF Buscable (capa OCR invisible `3 Tr`) y actualiza el índice OCR. */
  suspend fun makeDocumentSearchableOcr(
    doc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
    onProgress: (String) -> Unit = {},
  ): Result<Pair<PdfDocumentEntry, Int>> {
    val composer = searchableComposer
      ?: return Result.failure(IllegalStateException(OfflineOcrEngine.MISSING_MODEL_MESSAGE))
    val baseBytes = readMaterializedBytes(doc, pendingPages).getOrElse { return Result.failure(it) }
    val result =
      composer.makeExistingPdfSearchable(baseBytes) { p, total ->
        onProgress("Reconociendo texto OCR (pág. $p de $total)…")
      }.getOrElse { return Result.failure(it) }
    val saved =
      if (draftManager != null && sourceDoc != null) {
        draftManager.recordBinaryEdit(sourceDoc, result.pdfBytes, stepCount)
      } else {
        repository.savePdfAtomic("${doc.displayName}_buscable", result.pdfBytes, initialFolder = doc.folder)
      }.getOrElse { return Result.failure(it) }
    if (result.extractedText.isNotBlank()) {
      repository.ocrIndexStore.upsertPage(saved.id, VaultOcrIndexStore.fingerprintFor(saved), 0, result.extractedText)
    }
    return Result.success(saved to result.totalWordsEmbedded)
  }

  /** Aplica OCR invisible `3 Tr` al PDF recién escaneado en lote si el usuario activó el interruptor. */
  suspend fun enrichBatchPdfWithOcrIfEnabled(
    basePdfBytes: ByteArray,
    jpegPages: List<ByteArray>,
    onProgress: (String) -> Unit,
  ): Result<Pair<ByteArray, String>> {
    val composer = searchableComposer ?: return Result.success(basePdfBytes to "")
    return composer.enrichScannedPdfWithOcr(basePdfBytes, jpegPages) { p, tot ->
      onProgress("Incrustando texto buscable OCR ($p de $tot)…")
    }.map { it.pdfBytes to it.extractedText }
  }

  /** Aplica censura destructiva real eliminando texto subyacente, quemando bloques negros y purgando Undo/OCR previos. */
  suspend fun applyDestructiveRedaction(
    doc: PdfDocumentEntry,
    page1Based: Int,
    rects: List<PdfRedactionRect>,
    sourceDoc: PdfDocumentEntry? = null,
    stepCount: Int = 0,
    pendingPages: List<EditablePdfPage> = emptyList(),
  ): Result<PdfDocumentEntry> =
    runCpu {
      val baseBytes = readMaterializedBytes(doc, pendingPages).getOrElse { return@runCpu Result.failure(it) }
      val redacted = engine.redactRegionsDestructivelyOnPdf(baseBytes, page1Based, rects)
        .getOrElse { return@runCpu Result.failure(it) }
      val saved =
        if (draftManager != null && sourceDoc != null) {
          draftManager.recordIrreversibleBinaryEdit(sourceDoc, redacted, stepCount)
        } else {
          repository.savePdfAtomic("${doc.displayName}_censurado", redacted, initialFolder = doc.folder)
        }
      saved.onSuccess { entry ->
        repository.ocrIndexStore.removeDocId(doc.id)
        sourceDoc?.let { repository.ocrIndexStore.removeDocId(it.id) }
        repository.ocrIndexStore.removeDocId(entry.id)
      }
    }

  /** Cifra el PDF con AES-128 en memoria y lo guarda en la ubicación SAF elegida por el usuario. */
  suspend fun exportProtectedPdfToSaf(
    doc: PdfDocumentEntry,
    passwordChars: CharArray,
    destUri: Uri,
  ): Result<Unit> =
    runCpu {
      try {
        val raw =
          if (File(doc.filePath).exists()) {
            withContext(Dispatchers.IO) { File(doc.filePath).readBytes() }
          } else {
            repository.readDocumentBytes(doc, isLowRamTier).getOrElse { return@runCpu Result.failure(it) }
          }
        val encrypted = PdfPasswordCryptoEngine.encryptPdfAes128(raw, passwordChars)
          .getOrElse { return@runCpu Result.failure(it) }
        repository.writeBytesToSafUri(encrypted, destUri)
      } finally {
        passwordChars.fill('\u0000')
      }
    }

  private suspend fun readMaterializedBytes(
    doc: PdfDocumentEntry,
    pendingPages: List<EditablePdfPage>,
  ): Result<ByteArray> {
    val raw =
      if (doc.filePath.contains("editor_draft")) {
        runSuspendCatching { withContext(Dispatchers.IO) { File(doc.filePath).readBytes() } }
      } else {
        repository.readDocumentBytes(doc, isLowRamTier)
      }.getOrElse { return Result.failure(it) }
    val isIdentity =
      pendingPages.isEmpty() ||
        (pendingPages.size == doc.pageCount &&
          pendingPages.withIndex().all { (i, p) -> p.sourcePage1Based == i + 1 && p.extraRotationDeg == 0 })
    return if (isIdentity) Result.success(raw) else engine.reorderAndTransformPdf(raw, pendingPages)
  }

  /** Resuelve acciones v2.0.0 de biblioteca (PDF buscable, desbloqueo, modo seguro, cifrado AES-128). */
  fun resolveLibraryV2Task(
    action: LibraryAction,
    state: NextScanUiState,
    loadSnapshot: suspend () -> VaultLibrarySnapshot,
  ): VaultTaskSpec? =
    when (action) {
      is LibraryAction.MakeDocumentSearchableOcr ->
        VaultTaskSpec("Generando PDF buscable (OCR)…", "No se pudo incrustar la capa OCR.") { onProgress ->
          makeDocumentSearchableOcr(action.document, onProgress = onProgress).map { (saved, words) ->
            val snap = loadSnapshot()
            val msg = if (words > 0) "PDF buscable guardado: «${saved.displayName}» ($words palabras OCR)." else "PDF revisado sin texto adicional."
            val reducer: (NextScanUiState) -> NextScanUiState = { s ->
              s.copy(isBusy = false, busyMessage = "", documents = snap.documents, ocrIndex = snap.ocrIndex, statusMessage = msg, errorMessage = null)
            }
            reducer
          }
        }
      is LibraryAction.SubmitPendingPdfPassword -> {
        val pending = state.pendingPasswordImport ?: return null
        VaultTaskSpec("Descifrando PDF en memoria…", "Contraseña incorrecta o cifrado no compatible.") {
          unlockPendingPasswordPdf(pending, action.passwordChars).fold(
            onSuccess = { outcome ->
              val snap = loadSnapshot()
              Result.success { s: NextScanUiState -> applyImportOutcome(s, outcome, snap) }
            },
            onFailure = { err ->
              val msg = err.message ?: "Contraseña incorrecta."
              Result.success { s: NextScanUiState ->
                s.copy(isBusy = false, busyMessage = "", pendingPasswordImport = pending.withError(msg), errorMessage = null)
              }
            },
          )
        }
      }
      LibraryAction.ConfirmPendingSafeReadImport -> {
        val pending = state.pendingSafeReadImport ?: return null
        VaultTaskSpec("Abriendo copia segura sin scripts…", "No se pudo sanear el documento PDF.") {
          confirmSafeReadImport(pending).map { saved ->
            val snap = loadSnapshot()
            val reducer: (NextScanUiState) -> NextScanUiState = { s ->
              s.copy(
                isBusy = false, busyMessage = "", documents = snap.documents, trashedDocuments = snap.trashedDocuments,
                ocrIndex = snap.ocrIndex, pendingSafeReadImport = null,
                viewerRequest = if (pending.openInViewer) PdfViewerRequest(saved) else s.viewerRequest,
                statusMessage = "Abierto en Modo Seguro: «${saved.displayName}».", errorMessage = null,
              )
            }
            reducer
          }
        }
      }
      is LibraryAction.ExportProtectedPdf ->
        VaultTaskSpec(
          busyLabel = "Cifrando PDF con AES-128…",
          fallbackError = "No se pudo exportar el PDF protegido.",
          queueIfBusy = true,
          onDropped = { action.passwordChars.fill('\u0000') },
        ) {
          exportProtectedPdfToSaf(action.document, action.passwordChars, action.destUri).map {
            { s: NextScanUiState -> s.copy(isBusy = false, busyMessage = "", statusMessage = "PDF protegido con contraseña guardado.", errorMessage = null) }
          }
        }
      else -> null
    }

  /** Resuelve herramientas v2.0.0 del Editor PDF (PDF buscable y censura irreversible). */
  fun resolveEditorV2Task(
    action: PdfEditorToolAction,
    state: NextScanUiState,
    doc: PdfDocumentEntry,
    onProgress: (String) -> Unit,
  ): PdfEditorMutationResolver.Spec? =
    when (action) {
      PdfEditorToolAction.MakeEditorPdfSearchableOcr ->
        PdfEditorMutationResolver.Spec("Generando PDF buscable (OCR)…", "No se pudo incrustar la capa OCR.", reloadEditor = true) {
          makeDocumentSearchableOcr(doc, state.editorSourceDocument, state.draftEditStepCount, state.editorPages, onProgress).map { it.first }
        }
      is PdfEditorToolAction.ApplyDestructiveRedaction ->
        PdfEditorMutationResolver.Spec("Aplicando censura irreversible (pág. ${action.page1Based})…", "No se pudo censurar la página.", reloadEditor = true) {
          applyDestructiveRedaction(doc, action.page1Based, action.rects, state.editorSourceDocument, state.draftEditStepCount, state.editorPages)
        }
      else -> null
    }

  /** Enriquecimiento opcional post-compilación del lote escaneado con capa OCR invisible `3 Tr`. */
  suspend fun exportBatchWithOptionalOcr(
    scanOps: ScanBatchOperations,
    pages: List<com.nextscan.app.domain.model.ScannedPageItem>,
    documentName: String,
    idCardMode: Boolean,
    exportProfile: com.nextscan.app.domain.model.PdfExportProfile,
    targetFolder: String,
    embedSearchableOcr: Boolean,
    onProgress: (String) -> Unit,
  ): Result<PdfDocumentEntry> {
    if (!embedSearchableOcr || searchableComposer == null) {
      return scanOps.exportBatch(pages, documentName, idCardMode, exportProfile, targetFolder, onProgress)
    }
    val baseBytes = scanOps.buildPdfBytesFromBatch(pages, idCardMode, exportProfile, onProgress).getOrElse { return Result.failure(it) }
    val enriched = searchableComposer.makeExistingPdfSearchable(baseBytes) { p, tot ->
      onProgress("Incrustando texto OCR buscable ($p de $tot)…")
    }.getOrElse { SearchablePdfComposer.SearchablePdfResult(baseBytes, "", 0) }
    onProgress("Guardando PDF buscable…")
    val saved = repository.savePdfAtomic(documentName, enriched.pdfBytes, initialFolder = targetFolder).getOrElse { return Result.failure(it) }
    if (enriched.extractedText.isNotBlank()) {
      repository.ocrIndexStore.upsertPage(saved.id, VaultOcrIndexStore.fingerprintFor(saved), 0, enriched.extractedText)
    }
    return Result.success(saved)
  }

  companion object {
    /** Reduce el estado tras concluir una importación clasificada. */
    fun applyImportOutcome(
      state: NextScanUiState,
      outcome: ClassifiedImportOutcome,
      snap: VaultLibrarySnapshot,
    ): NextScanUiState =
      when (outcome) {
        is ClassifiedImportOutcome.Imported ->
          state.copy(
            isBusy = false,
            busyMessage = "",
            documents = snap.documents,
            trashedDocuments = snap.trashedDocuments,
            ocrIndex = snap.ocrIndex,
            pendingPasswordImport = null,
            pendingSafeReadImport = null,
            viewerRequest = if (outcome.openInViewer) PdfViewerRequest(outcome.entry) else state.viewerRequest,
            statusMessage = "Guardado: ${outcome.entry.displayName} (${outcome.entry.pageCount} pág.).",
            errorMessage = null,
          )
        is ClassifiedImportOutcome.RequiresPassword ->
          state.copy(
            isBusy = false,
            busyMessage = "",
            pendingPasswordImport = outcome.pending,
            errorMessage = null,
          )
        is ClassifiedImportOutcome.RequiresSafeRead ->
          state.copy(
            isBusy = false,
            busyMessage = "",
            pendingPasswordImport = null,
            pendingSafeReadImport = outcome.pending,
            errorMessage =
              "Este PDF contiene código activo (${outcome.pending.detectedFeatures.joinToString(", ")}) " +
                "y fue bloqueado por seguridad. Puedes abrir una copia en Modo Seguro.",
          )
      }
  }
}
