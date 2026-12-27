package com.nextscan.app.data.ocr

import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.storage.IndexedDocumentText
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.PdfDocumentEntry
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield

/** Resultado de una corrida de indexación OCR sobre uno o varios documentos de la biblioteca. */
data class OcrBatchIndexResult(
  val indexedDocuments: Int,
  val extractedPages: Int,
  val skippedDocuments: Int,
)

/**
 * Indexador cooperativo de contenido OCR offline: extrae texto página por página bajo cotas de RAM,
 * guarda resultados atómicamente en [VaultOcrIndexStore] y soporta cancelación inmediata.
 */
class VaultOcrIndexer(
  private val indexStore: VaultOcrIndexStore,
  private val pageExtractor: suspend (filePath: String, pageIndex0Based: Int) -> Result<String>,
  private val scheduler: ProcessingScheduler? = null,
  private val isLowRamTier: Boolean = false,
) {

  /** Indexa hasta `maxPagesPerDocument` páginas de un documento PDF y guarda el resultado en disco. */
  suspend fun indexDocument(
    document: PdfDocumentEntry,
    onProgress: (String) -> Unit = {},
  ): Result<Int> {
    val maxPages = (if (isLowRamTier) MAX_PAGES_LOW_RAM else MAX_PAGES_STANDARD).coerceAtMost(document.pageCount)
    if (maxPages <= 0) {
      return Result.failure(IllegalArgumentException("El documento no contiene páginas para indexar."))
    }
    val extractedPages = LinkedHashMap<Int, String>(maxPages)
    var readablePages = 0
    for (pageIdx in 0 until maxPages) {
      currentCoroutineContext().ensureActive()
      onProgress("Indexando «${document.displayName}» (pág. ${pageIdx + 1}/$maxPages)…")
      val res = pageExtractor(document.filePath, pageIdx)
      if (res.isFailure) {
        val err = res.exceptionOrNull()
        val msg = err?.message.orEmpty()
        if (isFatalOcrFailure(err, msg)) {
          return Result.failure(err ?: IllegalStateException(OfflineOcrEngine.MISSING_MODEL_MESSAGE))
        }
        // Página puramente gráfica o sin texto legible: se registra vacía para evitar bucles futuros
        extractedPages[pageIdx] = ""
      } else {
        val clean = VaultOcrIndexStore.sanitizeExtractedText(res.getOrDefault(""))
        extractedPages[pageIdx] = clean
        if (clean.isNotBlank()) readablePages++
      }
      if (scheduler != null) {
        scheduler.breatheBetweenHeavySteps()
      } else {
        yield()
      }
    }
    val fingerprint = VaultOcrIndexStore.fingerprintFor(document)
    indexStore.upsertDocument(document.id, fingerprint, extractedPages)
    return Result.success(readablePages)
  }

  /** Indexa todos los documentos de la biblioteca cuya versión actual aún no figure en el índice OCR. */
  suspend fun indexPendingDocuments(
    documents: List<PdfDocumentEntry>,
    onProgress: (String) -> Unit = {},
  ): Result<OcrBatchIndexResult> {
    val existing = indexStore.loadAll()
    val pending = findPendingDocuments(documents, existing)
    if (pending.isEmpty()) {
      return Result.success(OcrBatchIndexResult(indexedDocuments = 0, extractedPages = 0, skippedDocuments = documents.size))
    }

    var indexedDocs = 0
    var totalReadablePages = 0
    for ((idx, doc) in pending.withIndex()) {
      currentCoroutineContext().ensureActive()
      val prefix = "Indexando ${idx + 1}/${pending.size}: «${doc.displayName}»"
      val res =
        indexDocument(doc) { pageStatus ->
          onProgress("$prefix · ${pageStatus.substringAfter('(').trimEnd('…', ')').let { "($it)" }}")
        }
      if (res.isFailure) {
        val err = res.exceptionOrNull()
        if (indexedDocs == 0) return Result.failure(err ?: IllegalStateException("No se pudo indexar el contenido OCR."))
        break
      }
      indexedDocs++
      totalReadablePages += res.getOrDefault(0)
    }
    return Result.success(
      OcrBatchIndexResult(
        indexedDocuments = indexedDocs,
        extractedPages = totalReadablePages,
        skippedDocuments = documents.size - pending.size,
      ),
    )
  }

  private fun isFatalOcrFailure(err: Throwable?, msg: String): Boolean {
    if (err is SecurityException) return true
    if (msg.contains("diccionario de español", ignoreCase = true)) return true
    if (msg.contains("contraseña", ignoreCase = true)) return true
    return false
  }

  companion object {
    const val MAX_PAGES_LOW_RAM = 10
    const val MAX_PAGES_STANDARD = 25

    /** Devuelve los documentos que todavía no poseen un índice OCR vigente para su huella actual. */
    fun findPendingDocuments(
      documents: List<PdfDocumentEntry>,
      index: Map<String, IndexedDocumentText>,
    ): List<PdfDocumentEntry> =
      documents.filter { doc ->
        val cached = index[doc.id]
        cached == null || cached.fingerprint != VaultOcrIndexStore.fingerprintFor(doc)
      }
  }
}
