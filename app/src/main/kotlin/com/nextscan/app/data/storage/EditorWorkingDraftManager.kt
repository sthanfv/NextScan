package com.nextscan.app.data.storage

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.Immutable
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Metadatos de una sesión de edición autoguardada recuperable tras un cierre inesperado. */
@Immutable
data class RecoverableDraftInfo(
  val sourceDocId: String,
  val sourceDisplayName: String,
  val sourceFilePath: String,
  val sourceFolder: String,
  val draftFilePath: String,
  val pageCount: Int,
  val sizeBytes: Long,
  val updatedAtMs: Long,
  val editStepCount: Int,
  val isNewDocument: Boolean = false,
) {
  fun toDraftDocumentEntry(): PdfDocumentEntry =
    PdfDocumentEntry(
      id = DRAFT_ACTIVE_FILE,
      displayName = sourceDisplayName,
      filePath = draftFilePath,
      pageCount = pageCount,
      sizeBytes = sizeBytes,
      updatedAtMs = updatedAtMs,
      folder = sourceFolder,
    )

  companion object {
    const val DRAFT_ACTIVE_FILE = "active_working_draft.pdf"
  }
}

/**
 * Gestor transaccional de **Sesión de Borrador Vivo** (`filesDir/documents/.draft_session/`):
 * - Evita contaminar la biblioteca con múltiples copias (`_editado`, `_resaltado`, `_firmado`) en
 *   cada toque: todas las herramientas mutan un único borrador atómico con **autoguardado en disco**.
 * - Mantiene una pila binaria **Deshacer / Rehacer real** (hasta `8` estados completos del PDF,
 *   permitiendo deshacer firmas, correctores, textos, imágenes y páginas).
 * - Si la batería se agota o el sistema cierra la app con cambios pendientes, ofrece recuperar el
 *   trabajo exacto al volver a abrir NextScan.
 */
class EditorWorkingDraftManager(
  private val context: Context,
  private val isLowRamTier: Boolean = false,
  private val maxSnapshotBudgetBytes: Long = if (isLowRamTier) LOW_RAM_BUDGET_BYTES else STANDARD_BUDGET_BYTES,
  private val pageCounter: (ByteArray) -> Int,
) {
  private val mutex = Mutex()

  // Ubicado dentro de filesDir/documents/.draft_session para cumplir confinamiento canónico del visor/OCR
  private val draftDir: File
    get() = File(File(context.filesDir, "documents"), DRAFT_SUBDIR).apply { mkdirs() }

  private val activePdfFile: File
    get() = File(draftDir, RecoverableDraftInfo.DRAFT_ACTIVE_FILE)

  private val metaFile: File
    get() = File(draftDir, META_FILE_NAME)

  private val undoHistory = ArrayDeque<File>()
  private val redoHistory = ArrayDeque<File>()

  val canUndoBinary: Boolean
    get() = undoHistory.isNotEmpty()

  val canRedoBinary: Boolean
    get() = redoHistory.isNotEmpty()

  /** Devuelve el espacio total real ocupado por el borrador activo y sus instantáneas en disco. */
  fun currentDraftDiskUsageBytes(): Long =
    draftDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

  /** Inicia una sesión limpia sobre un documento existente de la bóveda sin crear copias visibles. */
  suspend fun startSession(source: PdfDocumentEntry): Result<PdfDocumentEntry> =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        runCancelSafeCatching {
          clearSnapshotsInternal()
          val srcFile = File(source.filePath)
          require(srcFile.exists() && srcFile.length() > 0L) { "No se encontró el documento original." }
          copyAtomic(srcFile, activePdfFile)
          writeSessionMeta(
            sourceDocId = source.id,
            sourceDisplayName = source.displayName,
            sourceFilePath = source.filePath,
            sourceFolder = source.folder,
            pageCount = source.pageCount,
            dirty = false,
            editSteps = 0,
            isNewDocument = false,
          )
          buildActiveEntry(source.displayName, source.folder, source.pageCount)
        }
      }
    }

  /** Inicia una sesión de borrador vivo para un nuevo PDF en blanco recién creado desde cero. */
  suspend fun startNewBlankSession(
    displayName: String,
    folder: String,
    blankPdfBytes: ByteArray,
    pageCount: Int,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        runCancelSafeCatching {
          clearSnapshotsInternal()
          writeBytesAtomic(activePdfFile, blankPdfBytes)
          DocumentSecurityValidator.validateOutputPdfFile(
            activePdfFile,
            expectedSizeBytes = blankPdfBytes.size.toLong(),
          ).getOrThrow()
          val cleanTitle = displayName.trim().ifBlank { "Documento_Nuevo" }
          val safePages = pageCount.coerceAtLeast(1)
          writeSessionMeta(
            sourceDocId = NEW_DRAFT_SOURCE_ID,
            sourceDisplayName = cleanTitle,
            sourceFilePath = "",
            sourceFolder = folder,
            pageCount = safePages,
            dirty = true,
            editSteps = 1,
            isNewDocument = true,
          )
          buildActiveEntry(cleanTitle, folder, safePages)
        }
      }
    }

  /** Registra un nuevo estado binario del PDF en el borrador vivo con autoguardado y pila Undo. */
  suspend fun recordBinaryEdit(
    source: PdfDocumentEntry,
    newPdfBytes: ByteArray,
    currentStepCount: Int,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        runCancelSafeCatching {
          val pages = pageCounter(newPdfBytes).coerceAtLeast(1)
          if (activePdfFile.exists() && activePdfFile.length() > 0L) {
            val snap = File(draftDir, "undo_${System.nanoTime()}_${UUID.randomUUID()}.pdf")
            copyAtomic(activePdfFile, snap)
            undoHistory.addLast(snap)
          }
          clearQueueFiles(redoHistory)
          writeBytesAtomic(activePdfFile, newPdfBytes)
          DocumentSecurityValidator.validateOutputPdfFile(activePdfFile, newPdfBytes.size.toLong()).getOrThrow()
          enforceSnapshotBudget()

          val nextSteps = currentStepCount + 1
          val isNew = source.filePath.isBlank() || source.id == NEW_DRAFT_SOURCE_ID
          writeSessionMeta(
            sourceDocId = source.id,
            sourceDisplayName = source.displayName,
            sourceFilePath = source.filePath,
            sourceFolder = source.folder,
            pageCount = pages,
            dirty = true,
            editSteps = nextSteps,
            isNewDocument = isNew,
          )
          buildActiveEntry(source.displayName, source.folder, pages)
        }
      }
    }

  /**
   * Registra una mutación destructiva irreversible (ej. censura definitiva) purgando por completo
   * todo el historial Undo/Redo en disco para que el contenido censurado no pueda recuperarse.
   */
  suspend fun recordIrreversibleBinaryEdit(
    source: PdfDocumentEntry,
    newPdfBytes: ByteArray,
    currentStepCount: Int,
  ): Result<PdfDocumentEntry> =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        runCancelSafeCatching {
          clearSnapshotsInternal()
          val pages = pageCounter(newPdfBytes).coerceAtLeast(1)
          writeBytesAtomic(activePdfFile, newPdfBytes)
          DocumentSecurityValidator.validateOutputPdfFile(
            activePdfFile,
            expectedSizeBytes = newPdfBytes.size.toLong(),
          ).getOrThrow()
          val nextSteps = currentStepCount + 1
          val isNew = source.filePath.isBlank() || source.id == NEW_DRAFT_SOURCE_ID
          writeSessionMeta(
            sourceDocId = source.id,
            sourceDisplayName = source.displayName,
            sourceFilePath = source.filePath,
            sourceFolder = source.folder,
            pageCount = pages,
            dirty = true,
            editSteps = nextSteps,
            isNewDocument = isNew,
          )
          buildActiveEntry(source.displayName, source.folder, pages)
        }
      }
    }

  /** Deshace la última edición binaria aplicada al PDF (firma, texto, corrector, resaltado, imagen). */
  suspend fun undoBinaryEdit(source: PdfDocumentEntry, currentStepCount: Int): Result<PdfDocumentEntry>? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        if (undoHistory.isEmpty()) return@withContext null
        runCancelSafeCatching {
          val prevSnap = undoHistory.removeLast()
          if (activePdfFile.exists()) {
            val redoSnap = File(draftDir, "redo_${System.nanoTime()}.pdf")
            copyAtomic(activePdfFile, redoSnap)
            redoHistory.addLast(redoSnap)
          }
          copyAtomic(prevSnap, activePdfFile)
          runCancelSafeCatching { prevSnap.delete() }
          enforceSnapshotBudget()
          val pages = countActivePdfPagesLightweight()
          val steps = (currentStepCount - 1).coerceAtLeast(0)
          val isNew = source.filePath.isBlank() || source.id == NEW_DRAFT_SOURCE_ID
          writeSessionMeta(source.id, source.displayName, source.filePath, source.folder, pages, steps > 0 || isNew, steps, isNew)
          buildActiveEntry(source.displayName, source.folder, pages)
        }
      }
    }

  /** Rehace la última edición binaria deshecha en el borrador activo. */
  suspend fun redoBinaryEdit(source: PdfDocumentEntry, currentStepCount: Int): Result<PdfDocumentEntry>? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        if (redoHistory.isEmpty()) return@withContext null
        runCancelSafeCatching {
          val nextSnap = redoHistory.removeLast()
          if (activePdfFile.exists()) {
            val undoSnap = File(draftDir, "undo_${System.nanoTime()}.pdf")
            copyAtomic(activePdfFile, undoSnap)
            undoHistory.addLast(undoSnap)
          }
          copyAtomic(nextSnap, activePdfFile)
          runCancelSafeCatching { nextSnap.delete() }
          enforceSnapshotBudget()
          val pages = countActivePdfPagesLightweight()
          val steps = currentStepCount + 1
          val isNew = source.filePath.isBlank() || source.id == NEW_DRAFT_SOURCE_ID
          writeSessionMeta(source.id, source.displayName, source.filePath, source.folder, pages, true, steps, isNew)
          buildActiveEntry(source.displayName, source.folder, pages)
        }
      }
    }

  private fun countActivePdfPagesLightweight(): Int {
    val viaRenderer =
      runCatching {
        ParcelFileDescriptor.open(activePdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { it.pageCount }
        }
      }.getOrDefault(0)
    if (viaRenderer > 0) return viaRenderer
    return pageCounter(activePdfFile.readBytes()).coerceAtLeast(1)
  }

  /** Verifica si quedó un borrador con cambios sin guardar tras un cierre inesperado de la app. */
  suspend fun peekRecoverableSession(): RecoverableDraftInfo? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        runCancelSafeCatching {
          if (!metaFile.exists() || !activePdfFile.exists()) return@runCancelSafeCatching null
          val validOut =
            DocumentSecurityValidator.validateOutputPdfFile(activePdfFile, expectedSizeBytes = activePdfFile.length())
          if (validOut.isFailure) return@runCancelSafeCatching null
          val obj = JSONObject(metaFile.readText())
          if (!obj.optBoolean("dirty", false)) return@runCancelSafeCatching null
          RecoverableDraftInfo(
            sourceDocId = obj.getString("sourceId"),
            sourceDisplayName = obj.getString("displayName"),
            sourceFilePath = obj.optString("sourcePath", ""),
            sourceFolder = obj.optString("folder", ""),
            draftFilePath = activePdfFile.absolutePath,
            pageCount = obj.optInt("pages", 1).coerceAtLeast(1),
            sizeBytes = activePdfFile.length(),
            updatedAtMs = activePdfFile.lastModified(),
            editStepCount = obj.optInt("steps", 1).coerceAtLeast(1),
            isNewDocument = obj.optBoolean("isNewDocument", false),
          )
        }.getOrNull()
      }
    }

  /** Limpia por completo el borrador temporal al guardar definitivamente o descartar cambios. */
  suspend fun discardSession() =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        clearSnapshotsInternal()
        runCancelSafeCatching { activePdfFile.delete() }
        runCancelSafeCatching { metaFile.delete() }
      }
    }

  private fun buildActiveEntry(displayName: String, folder: String, pageCount: Int): PdfDocumentEntry =
    PdfDocumentEntry(
      id = RecoverableDraftInfo.DRAFT_ACTIVE_FILE,
      displayName = displayName,
      filePath = activePdfFile.absolutePath,
      pageCount = pageCount,
      sizeBytes = activePdfFile.length(),
      updatedAtMs = System.currentTimeMillis(),
      folder = folder,
    )

  private fun writeSessionMeta(
    sourceDocId: String, sourceDisplayName: String, sourceFilePath: String, sourceFolder: String,
    pageCount: Int, dirty: Boolean, editSteps: Int, isNewDocument: Boolean,
  ) {
    val json =
      JSONObject()
        .put("sourceId", sourceDocId).put("displayName", sourceDisplayName)
        .put("sourcePath", sourceFilePath).put("folder", sourceFolder)
        .put("pages", pageCount).put("dirty", dirty)
        .put("steps", editSteps).put("isNewDocument", isNewDocument)
        .put("savedAt", System.currentTimeMillis())
    writeTempAndCommit(metaFile) { it.writeText(json.toString()) }
  }

  /** Poda instantáneas antiguas por cantidad y presupuesto máximo de bytes en disco. */
  private fun enforceSnapshotBudget() {
    val activeLen = activePdfFile.length().coerceAtLeast(0L)
    val maxCount = if (isLowRamTier || activeLen >= HEAVY_PDF_BYTES) MAX_HEAVY_SNAPSHOTS else MAX_BINARY_SNAPSHOTS
    while (undoHistory.size > maxCount) runCatching { undoHistory.removeFirst().delete() }
    while (redoHistory.size > maxCount) runCatching { redoHistory.removeFirst().delete() }
    var total = activeLen + undoHistory.sumOf { it.length() } + redoHistory.sumOf { it.length() }
    fun pruneQueue(q: ArrayDeque<File>) {
      while (total > maxSnapshotBudgetBytes && q.isNotEmpty()) {
        val removed = q.removeFirst()
        total -= removed.length()
        runCatching { removed.delete() }
      }
    }
    pruneQueue(redoHistory)
    pruneQueue(undoHistory)
  }

  private fun clearSnapshotsInternal() {
    clearQueueFiles(undoHistory)
    clearQueueFiles(redoHistory)
    draftDir.listFiles()?.forEach { f ->
      if (f.name.startsWith("undo_") || f.name.startsWith("redo_") || f.name.endsWith(".tmp")) runCatching { f.delete() }
    }
  }

  private fun clearQueueFiles(queue: ArrayDeque<File>) {
    while (queue.isNotEmpty()) runCatching { queue.removeFirst().delete() }
  }

  private fun copyAtomic(src: File, dst: File) =
    writeTempAndCommit(dst) { tmp -> src.inputStream().use { input -> tmp.outputStream().use { out -> input.copyTo(out) } } }

  private fun writeBytesAtomic(dst: File, bytes: ByteArray) =
    writeTempAndCommit(dst) { it.writeBytes(bytes) }

  private fun writeTempAndCommit(dst: File, writer: (File) -> Unit) {
    val tmp = File(dst.parentFile, "${dst.name}.tmp")
    writer(tmp)
    if (!tmp.renameTo(dst)) {
      tmp.copyTo(dst, overwrite = true)
      tmp.delete()
    }
  }

  companion object {
    const val DRAFT_SUBDIR = ".draft_session"
    const val NEW_DRAFT_SOURCE_ID = "__new_blank_pdf__"
    private const val META_FILE_NAME = "session_meta.json"
    private const val MAX_BINARY_SNAPSHOTS = 8
    private const val MAX_HEAVY_SNAPSHOTS = 4
    private const val HEAVY_PDF_BYTES = 10L * 1024L * 1024L
    private const val LOW_RAM_BUDGET_BYTES = 32L * 1024L * 1024L
    private const val STANDARD_BUDGET_BYTES = 64L * 1024L * 1024L
  }
}
