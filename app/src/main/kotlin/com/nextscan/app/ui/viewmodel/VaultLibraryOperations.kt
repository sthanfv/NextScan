package com.nextscan.app.ui.viewmodel

import android.net.Uri
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.ocr.OcrBatchIndexResult
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.ocr.VaultOcrIndexer
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.IndexedDocumentText
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.domain.model.TrashedDocumentEntry
import com.nextscan.app.domain.model.ZipRestoreSummary

/** Instantánea coherente de documentos activos, papelera temporal e índice OCR vigente. */
internal data class VaultLibrarySnapshot(
  val documents: List<PdfDocumentEntry>,
  val trashedDocuments: List<TrashedDocumentEntry>,
  val ocrIndex: Map<String, IndexedDocumentText>,
)

/**
 * Operaciones coordinadas de bóveda inteligente (índice OCR offline, papelera de 30 días y
 * respaldo ZIP bidireccional) extraídas de [NextScanViewModel] para mantener modularidad ≤ 400 líneas.
 */
internal class VaultLibraryOperations(
  private val repository: DocumentVaultRepository,
  private val ocrEngine: OfflineOcrEngine?,
  private val scheduler: ProcessingScheduler?,
  private val isLowRamTier: Boolean,
  private val customOcrPageExtractor: (suspend (String, Int) -> Result<String>)? = null,
) {

  private fun buildIndexer(): VaultOcrIndexer? {
    val extractor: (suspend (String, Int) -> Result<String>)? =
      customOcrPageExtractor
        ?: ocrEngine?.let { engine -> { path, page -> engine.extractTextFromPdfPage(path, page) } }
    val batchExtractor: (suspend (String, Int, (Int, Int) -> Unit) -> Result<Map<Int, Result<String>>>)? =
      if (customOcrPageExtractor == null) {
        ocrEngine?.let { engine ->
          { path, maxPages, onPageStarting -> engine.extractDocumentPages(path, maxPages, onPageStarting) }
        }
      } else {
        null
      }
    return extractor?.let {
      VaultOcrIndexer(
        indexStore = repository.ocrIndexStore,
        pageExtractor = it,
        scheduler = scheduler,
        isLowRamTier = isLowRamTier,
        documentBatchExtractor = batchExtractor,
      )
    }
  }

  /** Carga la biblioteca, purga papelera vencida (> 30 días) y sincroniza el índice OCR vigente. */
  suspend fun loadSnapshot(): VaultLibrarySnapshot {
    val docs = repository.listSavedDocuments()
    val trash = repository.listTrashedDocuments()
    val validIndex = repository.ocrIndexStore.retainValidEntries(docs)
    return VaultLibrarySnapshot(docs, trash, validIndex)
  }

  /** Registra el texto extraído manualmente en el Visor/Editor para que sea buscable de inmediato. */
  fun recordExtractedOcrPage(
    doc: PdfDocumentEntry,
    pageIndex0Based: Int,
    extractedText: String,
    activeDocs: List<PdfDocumentEntry>,
  ): Map<String, IndexedDocumentText> {
    repository.ocrIndexStore.upsertPage(
      docId = doc.id,
      fingerprint = VaultOcrIndexStore.fingerprintFor(doc),
      pageIndex0Based = pageIndex0Based,
      text = extractedText,
    )
    return repository.ocrIndexStore.retainValidEntries(activeDocs)
  }

  /** Indexa el contenido OCR de un único documento y devuelve `(páginasConTexto, índiceActualizado)`. */
  suspend fun indexSingleDocument(
    doc: PdfDocumentEntry,
    activeDocs: List<PdfDocumentEntry>,
    onProgress: (String) -> Unit,
  ): Result<Pair<Int, Map<String, IndexedDocumentText>>> {
    val indexer = buildIndexer() ?: return Result.failure(IllegalStateException(OfflineOcrEngine.MISSING_MODEL_MESSAGE))
    return indexer.indexDocument(doc, onProgress).map { readablePages ->
      readablePages to repository.ocrIndexStore.retainValidEntries(activeDocs)
    }
  }

  /** Indexa todos los documentos pendientes y devuelve `(resumenLote, índiceActualizado)`. */
  suspend fun indexPendingDocuments(
    activeDocs: List<PdfDocumentEntry>,
    onProgress: (String) -> Unit,
  ): Result<Pair<OcrBatchIndexResult, Map<String, IndexedDocumentText>>> {
    val indexer = buildIndexer() ?: return Result.failure(IllegalStateException(OfflineOcrEngine.MISSING_MODEL_MESSAGE))
    return indexer.indexPendingDocuments(activeDocs, onProgress).map { batch ->
      batch to repository.ocrIndexStore.retainValidEntries(activeDocs)
    }
  }

  /** Restaura un respaldo ZIP en la bóveda y devuelve `(resumen, instantáneaActualizada)`. */
  suspend fun restoreZipBackup(
    zipUri: Uri,
    onProgress: (String) -> Unit,
  ): Result<Pair<ZipRestoreSummary, VaultLibrarySnapshot>> =
    repository.restoreVaultFromZipUri(zipUri, onProgress).map { summary ->
      summary to loadSnapshot()
    }

  /** Mueve un PDF a la papelera de 30 días y devuelve la instantánea actualizada. */
  suspend fun moveToTrash(entry: PdfDocumentEntry): Result<VaultLibrarySnapshot> =
    repository.moveDocumentToTrash(entry).map { loadSnapshot() }

  /** Restaura un documento desde la papelera devolviendo `(documentoRestaurado, instantánea)`. */
  suspend fun restoreFromTrash(trashId: String): Result<Pair<PdfDocumentEntry, VaultLibrarySnapshot>> =
    repository.restoreDocumentFromTrash(trashId).map { restored -> restored to loadSnapshot() }

  /** Elimina definitivamente un elemento de la papelera y devuelve la lista actualizada. */
  suspend fun deleteTrashedPermanently(trashId: String): Result<List<TrashedDocumentEntry>> =
    repository.deleteTrashedPermanently(trashId).map { repository.listTrashedDocuments() }

  /** Vacía la papelera completa devolviendo `(eliminados, listaVacía)`. */
  suspend fun emptyTrash(): Result<Pair<Int, List<TrashedDocumentEntry>>> =
    repository.emptyTrash().map { count -> count to repository.listTrashedDocuments() }

  /** Resuelve acciones asíncronas de bóveda (ZIP, OCR, papelera) en transformaciones puras de estado. */
  fun resolveVaultTask(action: LibraryAction, currentState: NextScanUiState): VaultTaskSpec? =
    when (action) {
      is LibraryAction.TogglePinDocument ->
        VaultTaskSpec("Actualizando fijado…", "No se pudo actualizar el estado fijado.", queueIfBusy = true) {
          runCancelSafeCatching {
            val nowPinned = repository.toggleDocumentPinned(action.document.id)
            nowPinned to loadSnapshot()
          }.map { (nowPinned, snap) ->
            val msg =
              if (nowPinned) "Fijado arriba: «${action.document.displayName}»."
              else "Quitado de fijados: «${action.document.displayName}»."
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", documents = snap.documents, trashedDocuments = snap.trashedDocuments,
                ocrIndex = snap.ocrIndex, statusMessage = msg, errorMessage = null,
              )
            }
          }
        }
      is LibraryAction.MoveSelectedToFolder ->
        VaultTaskSpec("Moviendo documentos…", "No se pudieron mover los documentos seleccionados.", queueIfBusy = true) {
          runCancelSafeCatching {
            val targets = currentState.documents.filter { it.id in action.docIds }
            if (targets.isEmpty()) throw IllegalArgumentException("Selecciona al menos un documento para mover.")
            targets.forEach { doc -> repository.setDocumentFolder(doc.id, action.folder) }
            targets.size to loadSnapshot()
          }.map { (count, snap) ->
            val label = action.folder.ifBlank { "Sin carpeta" }
            val msg =
              if (count == 1) "1 documento movido a: $label."
              else "$count documentos movidos a: $label."
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", documents = snap.documents, trashedDocuments = snap.trashedDocuments,
                ocrIndex = snap.ocrIndex, selectedMergeIds = emptySet(), statusMessage = msg, errorMessage = null,
              )
            }
          }
        }
      is LibraryAction.DeleteSelectedToTrash ->
        VaultTaskSpec("Moviendo a la papelera…", "No se pudieron mover los documentos a la papelera.", queueIfBusy = true) {
          runCancelSafeCatching {
            val targets = currentState.documents.filter { it.id in action.docIds }
            if (targets.isEmpty()) throw IllegalArgumentException("Selecciona al menos un documento para eliminar.")
            targets.forEach { doc -> repository.moveDocumentToTrash(doc).getOrThrow() }
            targets.mapTo(HashSet()) { it.id } to loadSnapshot()
          }.map { (removedIds, snap) ->
            val msg =
              if (removedIds.size == 1) "1 documento movido a la papelera."
              else "${removedIds.size} documentos movidos a la papelera."
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", documents = snap.documents, trashedDocuments = snap.trashedDocuments,
                ocrIndex = snap.ocrIndex, selectedMergeIds = emptySet(),
                viewerRequest = s.viewerRequest?.takeUnless { it.document.id in removedIds },
                editorDocument = s.editorDocument?.takeUnless { it.id in removedIds },
                editorSourceDocument = s.editorSourceDocument?.takeUnless { it.id in removedIds },
                editorPages = if (s.editorDocument?.id in removedIds) emptyList() else s.editorPages,
                statusMessage = msg, errorMessage = null,
              )
            }
          }
        }
      is LibraryAction.ExportZipBackup ->
        VaultTaskSpec("Creando respaldo local ZIP…", "No se pudo exportar el respaldo ZIP.") {
          repository.exportVaultToZipUri(action.destUri).map { count ->
            { s: NextScanUiState -> s.copy(isBusy = false, busyMessage = "", statusMessage = "Respaldo ZIP guardado ($count PDFs).", errorMessage = null) }
          }
        }
      is LibraryAction.RestoreZipBackup ->
        VaultTaskSpec("Verificando respaldo ZIP…", "No se pudo restaurar el respaldo ZIP.", queueIfBusy = true) { onProgress ->
          restoreZipBackup(action.zipUri, onProgress).map { (summary, snap) ->
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", documents = snap.documents, trashedDocuments = snap.trashedDocuments,
                ocrIndex = snap.ocrIndex, statusMessage = formatZipRestoreMessage(summary), errorMessage = null,
              )
            }
          }
        }
      is LibraryAction.IndexDocumentOcr ->
        VaultTaskSpec("Indexando texto OCR…", "No se pudo indexar el documento.") { onProgress ->
          indexSingleDocument(action.document, currentState.documents, onProgress).map { (pages, idx) ->
            val msg =
              if (pages > 0) "Indexado «${action.document.displayName}» ($pages pág. buscables)."
              else "Revisado «${action.document.displayName}» (sin texto legible)."
            { s: NextScanUiState -> s.copy(isBusy = false, busyMessage = "", ocrIndex = idx, statusMessage = msg, errorMessage = null) }
          }
        }
      LibraryAction.IndexPendingOcr ->
        VaultTaskSpec("Indexando documentos pendientes…", "No se pudo completar la indexación OCR.") { onProgress ->
          indexPendingDocuments(currentState.documents, onProgress).map { (batch, idx) ->
            { s: NextScanUiState ->
              s.copy(isBusy = false, busyMessage = "", ocrIndex = idx, statusMessage = formatBatchIndexMessage(batch), errorMessage = null)
            }
          }
        }
      is LibraryAction.RestoreFromTrash ->
        VaultTaskSpec("Restaurando documento…", "No se pudo restaurar el documento.") {
          restoreFromTrash(action.trashId).map { (restored, snap) ->
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", documents = snap.documents, trashedDocuments = snap.trashedDocuments,
                ocrIndex = snap.ocrIndex, statusMessage = "Restaurado: ${restored.displayName}.", errorMessage = null,
              )
            }
          }
        }
      is LibraryAction.DeleteTrashedPermanently ->
        VaultTaskSpec("Eliminando definitivamente…", "No se pudo eliminar definitivamente.") {
          deleteTrashedPermanently(action.trashId).map { list ->
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", trashedDocuments = list,
                statusMessage = "Eliminado definitivamente.", errorMessage = null,
              )
            }
          }
        }
      LibraryAction.EmptyTrash ->
        VaultTaskSpec("Vaciando papelera…", "No se pudo vaciar la papelera.") {
          emptyTrash().map { (count, list) ->
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", trashedDocuments = list,
                statusMessage = "Papelera vaciada ($count).", errorMessage = null,
              )
            }
          }
        }
      is LibraryAction.SaveCompiledRichPdf ->
        VaultTaskSpec("Guardando documento PDF…", "No se pudo guardar el documento redactado.") {
          repository.savePdfAtomic(action.title, action.pdfBytes, action.folder).map { saved ->
            val snap = loadSnapshot()
            val unit = if (saved.pageCount == 1) "página" else "páginas"
            { s: NextScanUiState ->
              s.copy(
                isBusy = false, busyMessage = "", documents = snap.documents, trashedDocuments = snap.trashedDocuments,
                ocrIndex = snap.ocrIndex, viewerRequest = PdfViewerRequest(saved),
                statusMessage = "Documento «${saved.displayName}» creado (${saved.pageCount} $unit).", errorMessage = null,
              )
            }
          }
        }
      else -> null
    }

  companion object {
    /** Traduce el resumen técnico de restauración ZIP a un aviso breve y claro en español. */
    fun formatZipRestoreMessage(summary: ZipRestoreSummary): String {
      val parts = mutableListOf<String>()
      if (summary.restoredCount > 0) {
        val unit = if (summary.restoredCount == 1) "PDF restaurado" else "PDFs restaurados"
        parts += "${summary.restoredCount} $unit"
      }
      if (summary.skippedDuplicates > 0) {
        val unit = if (summary.skippedDuplicates == 1) "ya existía" else "ya existían"
        parts += "${summary.skippedDuplicates} $unit"
      }
      if (summary.restoredOcrCount > 0) {
        parts += "${summary.restoredOcrCount} con índice OCR"
      }
      return if (parts.isEmpty()) "Respaldo ZIP procesado." else "Respaldo: ${parts.joinToString(" • ")}."
    }

    /** Traduce el resultado de indexación por lote a un mensaje claro en español. */
    fun formatBatchIndexMessage(result: OcrBatchIndexResult): String =
      when {
        result.indexedDocuments == 0 -> "Todos los documentos ya están indexados para búsqueda."
        result.extractedPages == 0 ->
          "${result.indexedDocuments} ${if (result.indexedDocuments == 1) "PDF revisado" else "PDFs revisados"} (sin texto legible)."
        else ->
          "${result.indexedDocuments} ${if (result.indexedDocuments == 1) "PDF indexado" else "PDFs indexados"} (${result.extractedPages} pág. con texto)."
      }
  }
}

/** Especificación tipada de una tarea de bóveda con progreso cooperativo y reductor de estado. */
internal data class VaultTaskSpec(
  val busyLabel: String,
  val fallbackError: String,
  val queueIfBusy: Boolean = false,
  val onDropped: () -> Unit = {},
  val execute: suspend ((String) -> Unit) -> Result<(NextScanUiState) -> NextScanUiState>,
)

