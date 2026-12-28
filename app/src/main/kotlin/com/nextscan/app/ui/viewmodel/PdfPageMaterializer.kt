package com.nextscan.app.ui.viewmodel

import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry

/**
 * Helper de materialización y persistencia de mutaciones PDF del editor:
 * aplica rotaciones/reordenamientos pendientes antes de modificar bytes y delega
 * el guardado al borrador vivo o a la bóveda atómica.
 */
internal class PdfPageMaterializer(
  private val engine: NativeScanEngine,
  private val repository: DocumentVaultRepository,
  private val isLowRamTier: Boolean,
  private val draftManager: EditorWorkingDraftManager?,
) {
  suspend fun readPdf(doc: PdfDocumentEntry): Result<ByteArray> =
    repository.readDocumentBytes(doc, isLowRamTier = isLowRamTier)

  fun isIdentityPageOrder(doc: PdfDocumentEntry, specs: List<EditablePdfPage>): Boolean =
    specs.size == doc.pageCount &&
      specs.withIndex().all { (idx, p) -> p.sourcePage1Based == idx + 1 && p.extraRotationDeg == 0 }

  /**
   * Lee el PDF activo y materializa cualquier rotación o reordenamiento estructural pendiente
   * antes de ejecutar una mutación binaria, evitando pérdida silenciosa de cambios de página.
   */
  suspend fun readPdfMaterialized(
    doc: PdfDocumentEntry,
    pendingPages: List<EditablePdfPage>,
  ): Result<ByteArray> {
    val raw = readPdf(doc).getOrElse { return Result.failure(it) }
    if (pendingPages.isEmpty() || isIdentityPageOrder(doc, pendingPages)) return Result.success(raw)
    return engine.reorderAndTransformPdf(raw, pendingPages)
  }

  suspend fun persistEditorMutation(
    activeDoc: PdfDocumentEntry,
    sourceDoc: PdfDocumentEntry?,
    editedBytes: ByteArray,
    legacySuffix: String,
    stepCount: Int = 0,
  ): Result<PdfDocumentEntry> {
    if (draftManager != null && sourceDoc != null) {
      return draftManager.recordBinaryEdit(sourceDoc, editedBytes, stepCount)
    }
    return repository.savePdfAtomic("${activeDoc.displayName}_$legacySuffix", editedBytes, initialFolder = activeDoc.folder)
  }
}
