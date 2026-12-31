package com.nextscan.app.ui.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.nextscan.app.data.storage.IndexedDocumentText
import com.nextscan.app.data.storage.RecoverableDraftInfo
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.domain.model.TrashedDocumentEntry

/** Contenedor inmutable de firma PNG con igualdad por contenido segura para Compose y data classes. */
@Immutable
class SignaturePngAsset(val bytes: ByteArray) {
  override fun equals(other: Any?): Boolean =
    this === other || (other is SignaturePngAsset && bytes.contentEquals(other.bytes))

  override fun hashCode(): Int = bytes.contentHashCode()
}

/** Resultado del motor OCR local listo para mostrarse, copiarse o compartirse en texto plano. */
@Immutable
data class OcrResultState(
  val documentTitle: String,
  val page1Based: Int,
  val extractedText: String,
)

/** Importación PDF detenida a la espera de la contraseña del usuario (nunca persistida en disco). */
@Immutable
class PendingPasswordPdfImport(
  val displayName: String,
  val rawBytes: ByteArray,
  val openInViewer: Boolean,
  val errorMessage: String? = null,
) {
  fun withError(msg: String?): PendingPasswordPdfImport =
    PendingPasswordPdfImport(displayName, rawBytes, openInViewer, msg)
}

/** Importación PDF con contenido activo saneable a la espera de confirmación del Modo Seguro. */
@Immutable
class PendingSafeReadPdfImport(
  val displayName: String,
  val rawBytes: ByteArray,
  val detectedFeatures: List<String>,
  val openInViewer: Boolean,
)

/** Estado inmutable único de la aplicación NextScan (flujo unidireccional UDF). */
@Immutable
data class NextScanUiState(
  val selectedTab: NextScanTab = NextScanTab.DOCUMENTOS,
  val documents: List<PdfDocumentEntry> = emptyList(),
  val selectedFolder: String = "",
  val sortOrder: DocumentSortOrder = DocumentSortOrder.RECIENTES,
  val scannedPages: List<ScannedPageItem> = emptyList(),
  val activeFilter: ScanFilterMode = ScanFilterMode.MODO_LENTE_DIFICIL,
  val exportProfile: PdfExportProfile = PdfExportProfile.EQUILIBRADA,
  val batchModeEnabled: Boolean = true,
  val pendingBatchCaptures: Int = 0,
  val retakingPageId: String? = null,
  val batchDocumentName: String = "",
  val batchTargetFolder: String = "",
  val bookModeEnabled: Boolean = false,
  val autoCaptureEnabled: Boolean = false,
  val biometricLockEnabled: Boolean = false,
  val opticalAdvice: String = "",
  val isBusy: Boolean = false,
  val busyMessage: String = "",
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val viewerRequest: PdfViewerRequest? = null,
  val editorDocument: PdfDocumentEntry? = null,
  val editorSourceDocument: PdfDocumentEntry? = null,
  val editorPages: List<EditablePdfPage> = emptyList(),
  val editorUndoStack: List<List<EditablePdfPage>> = emptyList(),
  val editorRedoStack: List<List<EditablePdfPage>> = emptyList(),
  val canUndoBinaryDraft: Boolean = false,
  val canRedoBinaryDraft: Boolean = false,
  val draftEditStepCount: Int = 0,
  val isNewEditorDocument: Boolean = false,
  val autoOpenPageComposer: Boolean = false,
  val recoverableDraft: RecoverableDraftInfo? = null,
  val selectedMergeIds: Set<String> = emptySet(),
  val savedSignature: SignaturePngAsset? = null,
  val ocrResultDialog: OcrResultState? = null,
  val trashedDocuments: List<TrashedDocumentEntry> = emptyList(),
  val ocrIndex: Map<String, IndexedDocumentText> = emptyMap(),
  val embedSearchableOcrOnBatch: Boolean = false,
  val pendingPasswordImport: PendingPasswordPdfImport? = null,
  val pendingSafeReadImport: PendingSafeReadPdfImport? = null,
) {
  val viewerDocument: PdfDocumentEntry?
    get() = viewerRequest?.document

  val canUndoEditor: Boolean
    get() = editorUndoStack.isNotEmpty() || canUndoBinaryDraft

  val canRedoEditor: Boolean
    get() = editorRedoStack.isNotEmpty() || canRedoBinaryDraft

  /** Indica si la sesión actual del editor tiene cambios estructurales, binarios o documento nuevo por guardar. */
  val hasPendingEditorChanges: Boolean
    get() = draftEditStepCount > 0 || editorUndoStack.isNotEmpty() || isNewEditorDocument

  /** Número de documentos activos que ya poseen un índice OCR vigente para búsqueda por contenido. */
  val indexedDocumentCount: Int
    get() = documents.count { doc -> ocrIndex[doc.id]?.fingerprint == VaultOcrIndexStore.fingerprintFor(doc) }

  /** Registra una mutación de páginas del editor guardando hasta 20 pasos en la pila Undo. */
  fun withEditorPagesChange(
    newPages: List<EditablePdfPage>,
    notice: String? = statusMessage,
  ): NextScanUiState =
    copy(
      editorUndoStack = (editorUndoStack + listOf(editorPages)).takeLast(MAX_UNDO_STEPS),
      editorRedoStack = emptyList(),
      editorPages = newPages,
      statusMessage = notice,
      errorMessage = null,
    )

  /** Deshace el último cambio en el orden/rotación/duplicado/eliminación del editor. */
  fun undoEditorPages(): NextScanUiState {
    val previous = editorUndoStack.lastOrNull() ?: return this
    return copy(
      editorPages = previous,
      editorUndoStack = editorUndoStack.dropLast(1),
      editorRedoStack = (editorRedoStack + listOf(editorPages)).takeLast(MAX_UNDO_STEPS),
      statusMessage = "Cambio deshecho en el editor.",
      errorMessage = null,
    )
  }

  /** Rehace el último cambio deshecho en el editor. */
  fun redoEditorPages(): NextScanUiState {
    val next = editorRedoStack.lastOrNull() ?: return this
    return copy(
      editorPages = next,
      editorRedoStack = editorRedoStack.dropLast(1),
      editorUndoStack = (editorUndoStack + listOf(editorPages)).takeLast(MAX_UNDO_STEPS),
      statusMessage = "Cambio rehecho en el editor.",
      errorMessage = null,
    )
  }

  companion object {
    const val MAX_UNDO_STEPS = 20
  }
}

/** Acciones de biblioteca, respaldo ZIP, bloqueo biométrico y extracción OCR despachadas de forma tipada. */
sealed interface LibraryAction {
  data class SelectFolder(val folder: String) : LibraryAction
  data class SelectSortOrder(val sortOrder: DocumentSortOrder) : LibraryAction
  data class RenameDocument(val document: PdfDocumentEntry, val newName: String) : LibraryAction
  data class MoveToFolder(val document: PdfDocumentEntry, val folder: String) : LibraryAction
  data class TogglePinDocument(val document: PdfDocumentEntry) : LibraryAction
  data object ClearBatchSelection : LibraryAction
  data class SelectAllVisible(val docIds: Set<String>) : LibraryAction
  data class MoveSelectedToFolder(val docIds: Set<String>, val folder: String) : LibraryAction
  data class DeleteSelectedToTrash(val docIds: Set<String>) : LibraryAction
  data class CompressDocument(
    val document: PdfDocumentEntry,
    val profile: PdfExportProfile = PdfExportProfile.LIGERA,
  ) : LibraryAction
  data class ExportZipBackup(val destUri: Uri) : LibraryAction
  data class RestoreZipBackup(val zipUri: Uri) : LibraryAction
  data class SetBiometricLockEnabled(val enabled: Boolean) : LibraryAction
  data class ExtractOcrFromDocument(val document: PdfDocumentEntry, val pageIndex0Based: Int) : LibraryAction
  data class IndexDocumentOcr(val document: PdfDocumentEntry) : LibraryAction
  data object IndexPendingOcr : LibraryAction
  data class RestoreFromTrash(val trashId: String) : LibraryAction
  data class DeleteTrashedPermanently(val trashId: String) : LibraryAction
  data object EmptyTrash : LibraryAction
  data object ResumeRecoverableDraft : LibraryAction
  data object DiscardRecoverableDraft : LibraryAction
  data object DismissOcrDialog : LibraryAction
  data class CreateBlankPdf(val spec: BlankPdfCreationSpec) : LibraryAction
  data class SaveCompiledRichPdf(
    val title: String,
    val folder: String,
    val pdfBytes: ByteArray,
    val pageCount: Int,
  ) : LibraryAction {
    override fun equals(other: Any?): Boolean =
      this === other || (
        other is SaveCompiledRichPdf && title == other.title && folder == other.folder &&
          pageCount == other.pageCount && pdfBytes.contentEquals(other.pdfBytes)
        )

    override fun hashCode(): Int = 31 * (31 * title.hashCode() + folder.hashCode()) + pdfBytes.contentHashCode()
  }
  data class MakeDocumentSearchableOcr(val document: PdfDocumentEntry) : LibraryAction
  class SubmitPendingPdfPassword(val passwordChars: CharArray) : LibraryAction
  data object CancelPendingPdfPassword : LibraryAction
  data object ConfirmPendingSafeReadImport : LibraryAction
  data object CancelPendingSafeReadImport : LibraryAction
  class ExportProtectedPdf(val document: PdfDocumentEntry, val passwordChars: CharArray, val destUri: Uri) : LibraryAction
}

/** Acciones avanzadas del editor estructural PDF despachadas de forma tipada. */
sealed interface PdfEditorToolAction {
  data object Undo : PdfEditorToolAction
  data object Redo : PdfEditorToolAction
  data object StripMetadata : PdfEditorToolAction
  data class DuplicatePage(val uid: String) : PdfEditorToolAction
  data class ReorderPage(val fromIndex: Int, val toIndex: Int) : PdfEditorToolAction
  data class RotatePagesBatch(val uids: Set<String>) : PdfEditorToolAction
  data class DuplicatePagesBatch(val uids: Set<String>) : PdfEditorToolAction
  data class RemovePagesBatch(val uids: Set<String>) : PdfEditorToolAction
  data class ExtractSelectedPages(val uids: Set<String>) : PdfEditorToolAction
  data class ExtractRange(val fromPage1Based: Int, val toPage1Based: Int) : PdfEditorToolAction
  data class AppendExternalPdf(val uri: Uri) : PdfEditorToolAction
  data object AppendScanBatch : PdfEditorToolAction
  data object AppendBlankPage : PdfEditorToolAction
  data class InsertBlankPageAt(
    val position: BlankPageInsertPosition,
    val referencePage1Based: Int,
    val onResult: ((Result<PdfDocumentEntry>) -> Unit)? = null,
  ) : PdfEditorToolAction
  data class AppendImagePage(
    val uri: Uri,
    val scaleFraction: Float = 0.94f,
    val preserveOriginalResolution: Boolean = true,
  ) : PdfEditorToolAction
  data class StampSignature(
    val signaturePng: ByteArray,
    val placement: PdfSignaturePlacement,
    val saveAsDefault: Boolean = true,
  ) : PdfEditorToolAction
  data class AddTextAnnotation(val annotation: PdfTextAnnotation) : PdfEditorToolAction
  data class ApplyRichTextBox(val spec: PdfRichTextBoxSpec) : PdfEditorToolAction
  data class ApplyPageComposition(val batch: PageCompositionBatch) : PdfEditorToolAction
  data class ApplyAutoPaginatedText(val batch: AutoPaginatedTextBatch) : PdfEditorToolAction
  data class StampImageOverlay(val uri: Uri, val spec: PdfImageOverlaySpec) : PdfEditorToolAction
  data class AddHighlight(val highlight: PdfHighlightPlacement) : PdfEditorToolAction
  data class AddHighlightsBatch(val highlights: List<PdfHighlightPlacement>) : PdfEditorToolAction
  data class AddWatermark(val text: String) : PdfEditorToolAction
  data object AddPageNumbers : PdfEditorToolAction
  data class CompressPdf(val profile: PdfExportProfile = PdfExportProfile.LIGERA) : PdfEditorToolAction
  data class ExtractOcrText(val pageIndex0Based: Int) : PdfEditorToolAction
  data object CommitDraftOverwrite : PdfEditorToolAction
  data class CommitDraftAsCopy(val customDisplayName: String) : PdfEditorToolAction
  data object DiscardEditorSession : PdfEditorToolAction
  data object ConsumeAutoOpenComposer : PdfEditorToolAction
  data object MakeEditorPdfSearchableOcr : PdfEditorToolAction
  data class ApplyDestructiveRedaction(val page1Based: Int, val rects: List<PdfRedactionRect>) : PdfEditorToolAction
}

/** Acciones tipadas del flujo de escaneo por lotes (rotar, filtro masivo, retoma y limpieza). */
sealed interface BatchScanAction {
  data class RotatePage90(val pageId: String) : BatchScanAction
  data class ApplyFilterToAll(val filter: ScanFilterMode) : BatchScanAction
  data class StartRetake(val pageId: String) : BatchScanAction
  data object CancelRetake : BatchScanAction
  data object ClearBatch : BatchScanAction
}
