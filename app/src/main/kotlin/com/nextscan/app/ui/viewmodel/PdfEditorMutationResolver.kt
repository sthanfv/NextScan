package com.nextscan.app.ui.viewmodel

import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfViewerRequest

/**
 * Resolución tipada de mutaciones documentales del Editor PDF para mantener [NextScanViewModel]
 * modular y estrictamente por debajo del límite de 400 líneas.
 */
internal object PdfEditorMutationResolver {

  data class Spec(
    val busyLabel: String,
    val fallbackError: String,
    val reloadEditor: Boolean,
    val execute: suspend () -> Result<PdfDocumentEntry>,
  )

  fun resolve(
    action: PdfEditorToolAction,
    doc: PdfDocumentEntry,
    pdfOps: PdfDocumentOperations,
    repository: DocumentVaultRepository,
    onSignatureSaved: (ByteArray) -> Unit,
  ): Spec? =
    when (action) {
      PdfEditorToolAction.StripMetadata ->
        Spec("Limpiando metadatos ocultos…", "No se pudieron limpiar los metadatos.", reloadEditor = false) {
          pdfOps.stripMetadata(doc)
        }
      is PdfEditorToolAction.ExtractRange ->
        Spec(
          "Extrayendo rango ${action.fromPage1Based}–${action.toPage1Based}…",
          "No se pudo extraer el rango.",
          reloadEditor = false,
        ) {
          pdfOps.extractPageRange(doc, action.fromPage1Based, action.toPage1Based)
        }
      is PdfEditorToolAction.AppendExternalPdf ->
        Spec("Verificando y añadiendo páginas…", "No se pudieron añadir las páginas.", reloadEditor = true) {
          repository.readUriBytesBounded(action.uri).fold(
            onSuccess = { (name, bytes) ->
              DocumentSecurityValidator.validatePdfBytes(bytes).fold(
                onSuccess = { pdfOps.appendPdfBytes(doc, bytes) },
                onFailure = { err ->
                  Result.failure(IllegalArgumentException("«$name»: ${err.message ?: "El archivo no es válido."}", err))
                },
              )
            },
            onFailure = { Result.failure(it) },
          )
        }
      is PdfEditorToolAction.StampSignature ->
        Spec("Estampando firma en el PDF…", "No se pudo estampar la firma.", reloadEditor = true) {
          if (action.saveAsDefault) {
            repository.saveDefaultSignaturePng(action.signaturePng)
            onSignatureSaved(action.signaturePng)
          }
          pdfOps.stampSignature(doc, action.signaturePng, action.placement)
        }
      is PdfEditorToolAction.AddTextAnnotation ->
        Spec("Aplicando texto al PDF…", "No se pudo insertar el texto.", reloadEditor = true) {
          pdfOps.addTextAnnotation(doc, action.annotation)
        }
      is PdfEditorToolAction.ApplyRichTextBox ->
        Spec(
          if (action.spec.text.isBlank()) "Aplicando parche corrector al PDF…" else "Aplicando edición tipográfica en página ${action.spec.page1Based}…",
          "No se pudo aplicar la edición sobre la página.",
          reloadEditor = true,
        ) {
          pdfOps.applyRichTextBox(doc, action.spec)
        }
      is PdfEditorToolAction.StampImageOverlay ->
        Spec(
          "Insertando imagen en página ${action.spec.page1Based}…",
          "No se pudo insertar la imagen sobre la página.",
          reloadEditor = true,
        ) {
          pdfOps.stampImageOverlay(doc, action.uri, action.spec)
        }
      is PdfEditorToolAction.AddHighlight ->
        Spec("Resaltando área en el PDF…", "No se pudo resaltar la página.", reloadEditor = true) {
          pdfOps.addHighlight(doc, action.highlight)
        }
      is PdfEditorToolAction.AddHighlightsBatch ->
        Spec("Aplicando ${action.highlights.size} resaltados al PDF…", "No se pudo resaltar el documento.", reloadEditor = true) {
          pdfOps.addHighlightsBatch(doc, action.highlights)
        }
      is PdfEditorToolAction.AppendImagePage ->
        Spec("Insertando imagen como página PDF…", "No se pudo insertar la imagen en el PDF.", reloadEditor = true) {
          pdfOps.appendFramedImagePage(doc, action.uri, action.scaleFraction, action.preserveOriginalResolution)
        }
      is PdfEditorToolAction.AddWatermark ->
        Spec("Aplicando marca de agua…", "No se pudo aplicar la marca de agua.", reloadEditor = true) {
          pdfOps.addWatermark(doc, action.text)
        }
      PdfEditorToolAction.AddPageNumbers ->
        Spec("Numerando páginas del PDF…", "No se pudieron numerar las páginas.", reloadEditor = true) {
          pdfOps.addPageNumbers(doc)
        }
      is PdfEditorToolAction.CompressPdf ->
        Spec("Comprimiendo PDF (${action.profile.label})…", "No se pudo comprimir el PDF.", reloadEditor = true) {
          pdfOps.compressExistingPdf(doc, action.profile)
        }
      PdfEditorToolAction.AppendBlankPage ->
        Spec("Añadiendo página en blanco A4…", "No se pudo añadir la página en blanco.", reloadEditor = true) {
          pdfOps.appendBlankA4Page(doc)
        }
      else -> null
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

  fun buildInitialEditorPages(pageCount: Int): List<com.nextscan.app.domain.model.EditablePdfPage> =
    (1..pageCount).map { n ->
      com.nextscan.app.domain.model.EditablePdfPage(uid = java.util.UUID.randomUUID().toString(), sourcePage1Based = n)
    }

  fun applyMutationResult(
    state: NextScanUiState,
    docs: List<PdfDocumentEntry>,
    entry: PdfDocumentEntry,
    reloadEditor: Boolean,
    clearMerge: Boolean,
    openViewerOnSuccess: Boolean,
    renamedFromId: String?,
  ): NextScanUiState {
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
    return state.copy(
      isBusy = false, busyMessage = "", documents = docs, selectedMergeIds = nextMerge,
      editorDocument = if (syncEditor) entry else state.editorDocument,
      editorPages = if (reloadEditor) buildInitialEditorPages(entry.pageCount) else state.editorPages,
      editorUndoStack = if (reloadEditor) emptyList() else state.editorUndoStack,
      editorRedoStack = if (reloadEditor) emptyList() else state.editorRedoStack,
      viewerRequest = nextViewer,
      statusMessage = "Guardado: ${entry.displayName} (${entry.pageCount} pág.).", errorMessage = null,
    )
  }
}
