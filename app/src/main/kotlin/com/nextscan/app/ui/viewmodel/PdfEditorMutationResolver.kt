package com.nextscan.app.ui.viewmodel

import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.data.storage.RecoverableDraftInfo
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfViewerRequest
import java.util.UUID

/**
 * Resolución tipada de mutaciones documentales y de Sesión de Borrador Vivo del Editor PDF
 * para mantener [NextScanViewModel] modular y estrictamente por debajo del límite de 400 líneas.
 */
internal object PdfEditorMutationResolver {

  data class Spec(
    val busyLabel: String,
    val fallbackError: String,
    val reloadEditor: Boolean,
    val isCommittedSave: Boolean = false,
    val execute: suspend () -> Result<PdfDocumentEntry>,
  )

  fun resolve(
    action: PdfEditorToolAction,
    state: NextScanUiState,
    doc: PdfDocumentEntry,
    pdfOps: PdfDocumentOperations,
    repository: DocumentVaultRepository,
    onSignatureSaved: (ByteArray) -> Unit,
  ): Spec? {
    val src = state.editorSourceDocument
    val step = state.draftEditStepCount
    return when (action) {
      PdfEditorToolAction.CommitDraftOverwrite ->
        Spec("Guardando cambios sobre «${(src ?: doc).displayName}»…", "No se pudo guardar el documento.", reloadEditor = true, isCommittedSave = true) {
          pdfOps.commitEditorSessionOverwrite(doc, src ?: doc, state.editorPages)
        }
      is PdfEditorToolAction.CommitDraftAsCopy ->
        Spec("Guardando copia «${action.customDisplayName}»…", "No se pudo guardar la copia.", reloadEditor = true, isCommittedSave = true) {
          pdfOps.commitEditorSessionAsCopy(doc, state.editorPages, action.customDisplayName, (src ?: doc).folder)
        }
      PdfEditorToolAction.StripMetadata ->
        Spec("Limpiando metadatos ocultos…", "No se pudieron limpiar los metadatos.", reloadEditor = src != null) {
          pdfOps.stripMetadata(doc, src, step)
        }
      is PdfEditorToolAction.ExtractRange ->
        Spec(
          "Extrayendo rango ${action.fromPage1Based}–${action.toPage1Based}…",
          "No se pudo extraer el rango.",
          reloadEditor = false,
          isCommittedSave = true,
        ) {
          pdfOps.extractPageRange(doc, action.fromPage1Based, action.toPage1Based)
        }
      is PdfEditorToolAction.AppendExternalPdf ->
        Spec("Verificando y añadiendo páginas…", "No se pudieron añadir las páginas.", reloadEditor = true) {
          repository.readUriBytesBounded(action.uri).fold(
            onSuccess = { (name, bytes) ->
              DocumentSecurityValidator.validatePdfBytes(bytes).fold(
                onSuccess = { pdfOps.appendPdfBytes(doc, bytes, src, step) },
                onFailure = { err -> Result.failure(IllegalArgumentException("«$name»: ${err.message ?: "El archivo no es válido."}", err)) },
              )
            },
            onFailure = { Result.failure(it) },
          )
        }
      is PdfEditorToolAction.StampSignature ->
        Spec("Aplicando firma en la página…", "No se pudo estampar la firma.", reloadEditor = true) {
          if (action.saveAsDefault) {
            repository.saveDefaultSignaturePng(action.signaturePng)
            onSignatureSaved(action.signaturePng)
          }
          pdfOps.stampSignature(doc, action.signaturePng, action.placement, src, step)
        }
      is PdfEditorToolAction.AddTextAnnotation ->
        Spec("Aplicando texto en la página…", "No se pudo insertar el texto.", reloadEditor = true) {
          pdfOps.addTextAnnotation(doc, action.annotation, src, step)
        }
      is PdfEditorToolAction.ApplyRichTextBox ->
        Spec(
          if (action.spec.text.isBlank()) "Aplicando parche corrector…" else "Aplicando edición en página ${action.spec.page1Based}…",
          "No se pudo aplicar la edición sobre la página.",
          reloadEditor = true,
        ) {
          pdfOps.applyRichTextBox(doc, action.spec, src, step)
        }
      is PdfEditorToolAction.StampImageOverlay ->
        Spec("Incrustando imagen en página ${action.spec.page1Based}…", "No se pudo insertar la imagen.", reloadEditor = true) {
          pdfOps.stampImageOverlay(doc, action.uri, action.spec, src, step)
        }
      is PdfEditorToolAction.AddHighlight ->
        Spec("Resaltando área…", "No se pudo resaltar la página.", reloadEditor = true) {
          pdfOps.addHighlightsBatch(doc, listOf(action.highlight), src, step)
        }
      is PdfEditorToolAction.AddHighlightsBatch ->
        Spec("Aplicando ${action.highlights.size} resaltados…", "No se pudo resaltar el documento.", reloadEditor = true) {
          pdfOps.addHighlightsBatch(doc, action.highlights, src, step)
        }
      is PdfEditorToolAction.AppendImagePage ->
        Spec("Insertando imagen como página…", "No se pudo insertar la imagen.", reloadEditor = true) {
          pdfOps.appendFramedImagePage(doc, action.uri, action.scaleFraction, action.preserveOriginalResolution, src, step)
        }
      is PdfEditorToolAction.AddWatermark ->
        Spec("Aplicando marca de agua…", "No se pudo aplicar la marca de agua.", reloadEditor = true) {
          pdfOps.addWatermark(doc, action.text, src, step)
        }
      PdfEditorToolAction.AddPageNumbers ->
        Spec("Numerando páginas del PDF…", "No se pudieron numerar las páginas.", reloadEditor = true) {
          pdfOps.addPageNumbers(doc, src, step)
        }
      is PdfEditorToolAction.CompressPdf ->
        Spec("Comprimiendo PDF (${action.profile.label})…", "No se pudo comprimir el PDF.", reloadEditor = true) {
          pdfOps.compressExistingPdf(doc, action.profile, src, step)
        }
      PdfEditorToolAction.AppendBlankPage ->
        Spec("Añadiendo página en blanco A4…", "No se pudo añadir la página en blanco.", reloadEditor = true) {
          pdfOps.appendBlankA4Page(doc, src, step)
        }
      else -> null
    }
  }

  fun resolveLibrary(
    action: LibraryAction,
    pdfOps: PdfDocumentOperations,
    repository: DocumentVaultRepository,
  ): Spec? =
    when (action) {
      is LibraryAction.RenameDocument ->
        Spec("Renombrando documento…", "No se pudo renombrar el documento.", reloadEditor = false) {
          repository.renameDocument(action.document, action.newName)
        }
      is LibraryAction.CompressDocument ->
        Spec("Comprimiendo PDF (${action.profile.label})…", "No se pudo comprimir el PDF.", reloadEditor = false) {
          pdfOps.compressExistingPdf(action.document, action.profile)
        }
      else -> null
    }

  fun buildInitialEditorPages(pageCount: Int): List<EditablePdfPage> =
    (1..pageCount).map { n -> EditablePdfPage(uid = UUID.randomUUID().toString(), sourcePage1Based = n) }

  fun applyEditorOpenedState(
    state: NextScanUiState,
    touchedSource: PdfDocumentEntry,
    activeDoc: PdfDocumentEntry,
    hasDraftSession: Boolean,
  ): NextScanUiState =
    state.copy(
      documents = state.documents.map { if (it.id == touchedSource.id) touchedSource else it },
      editorDocument = activeDoc,
      editorSourceDocument = if (hasDraftSession) touchedSource else null,
      editorPages = buildInitialEditorPages(activeDoc.pageCount),
      editorUndoStack = emptyList(),
      editorRedoStack = emptyList(),
      canUndoBinaryDraft = false,
      canRedoBinaryDraft = false,
      draftEditStepCount = 0,
      recoverableDraft = null,
      selectedTab = com.nextscan.app.domain.model.NextScanTab.EDITOR_PDF,
      errorMessage = null,
    )

  fun applyBinaryStepRestoredState(
    state: NextScanUiState,
    restoredDoc: PdfDocumentEntry,
    draftManager: EditorWorkingDraftManager,
    stepDelta: Int,
    notice: String,
  ): NextScanUiState =
    state.copy(
      editorDocument = restoredDoc,
      editorPages = buildInitialEditorPages(restoredDoc.pageCount),
      canUndoBinaryDraft = draftManager.canUndoBinary,
      canRedoBinaryDraft = draftManager.canRedoBinary,
      draftEditStepCount = (state.draftEditStepCount + stepDelta).coerceAtLeast(0),
      statusMessage = notice,
    )

  fun applyRecoveredDraftState(state: NextScanUiState, info: RecoverableDraftInfo): NextScanUiState {
    val src =
      PdfDocumentEntry(
        info.sourceDocId, info.sourceDisplayName, info.sourceFilePath,
        info.pageCount, info.sizeBytes, info.updatedAtMs, info.sourceFolder,
      )
    val draftEntry = info.toDraftDocumentEntry()
    return state.copy(
      editorDocument = draftEntry,
      editorSourceDocument = src,
      editorPages = buildInitialEditorPages(draftEntry.pageCount),
      draftEditStepCount = info.editStepCount,
      recoverableDraft = null,
      selectedTab = com.nextscan.app.domain.model.NextScanTab.EDITOR_PDF,
      statusMessage = "Borrador recuperado: «${info.sourceDisplayName}».",
    )
  }

  fun applyTrashedDocumentState(
    state: NextScanUiState,
    entry: PdfDocumentEntry,
    snap: VaultLibrarySnapshot,
  ): NextScanUiState =
    state.copy(
      documents = snap.documents,
      trashedDocuments = snap.trashedDocuments,
      ocrIndex = snap.ocrIndex,
      selectedMergeIds = state.selectedMergeIds - entry.id,
      editorDocument = if (state.editorDocument?.id == entry.id) null else state.editorDocument,
      statusMessage = "Movido a la papelera (30 días): ${entry.displayName}.",
    )

  fun applyMutationResult(
    state: NextScanUiState,
    docs: List<PdfDocumentEntry>,
    trashed: List<com.nextscan.app.domain.model.TrashedDocumentEntry>,
    entry: PdfDocumentEntry,
    reloadEditor: Boolean,
    clearMerge: Boolean,
    openViewerOnSuccess: Boolean,
    renamedFromId: String?,
    draftManager: EditorWorkingDraftManager? = null,
    isCommittedSave: Boolean = false,
  ): NextScanUiState {
    val isDraftEntry = entry.id == RecoverableDraftInfo.DRAFT_ACTIVE_FILE
    val syncEditor = reloadEditor || (renamedFromId != null && state.editorDocument?.id == renamedFromId)
    val nextMerge =
      when {
        clearMerge -> emptySet()
        renamedFromId != null && renamedFromId in state.selectedMergeIds -> (state.selectedMergeIds - renamedFromId) + entry.id
        else -> state.selectedMergeIds
      }
    val nextViewer =
      when {
        openViewerOnSuccess -> PdfViewerRequest(entry, 0, 0)
        renamedFromId != null && state.viewerRequest?.document?.id == renamedFromId -> state.viewerRequest.copy(document = entry)
        else -> state.viewerRequest
      }
    val msg =
      if (isDraftEntry) "Cambio autoguardado en borrador (${entry.pageCount} pág.). Pulsa «Guardar» al finalizar."
      else "Guardado: ${entry.displayName} (${entry.pageCount} pág.)."
    val nextSource =
      when {
        isCommittedSave && reloadEditor -> entry
        else -> state.editorSourceDocument
      }
    return state.copy(
      isBusy = false, busyMessage = "", documents = docs, trashedDocuments = trashed, selectedMergeIds = nextMerge,
      editorDocument = if (syncEditor) entry else state.editorDocument,
      editorSourceDocument = nextSource,
      editorPages = if (reloadEditor) buildInitialEditorPages(entry.pageCount) else state.editorPages,
      editorUndoStack = if (reloadEditor) emptyList() else state.editorUndoStack,
      editorRedoStack = if (reloadEditor) emptyList() else state.editorRedoStack,
      canUndoBinaryDraft = if (isDraftEntry) (draftManager?.canUndoBinary == true) else false,
      canRedoBinaryDraft = if (isDraftEntry) (draftManager?.canRedoBinary == true) else false,
      draftEditStepCount = if (isDraftEntry) state.draftEditStepCount + 1 else if (isCommittedSave) 0 else state.draftEditStepCount,
      recoverableDraft = if (isCommittedSave) null else state.recoverableDraft,
      viewerRequest = nextViewer,
      statusMessage = msg, errorMessage = null,
    )
  }
}
