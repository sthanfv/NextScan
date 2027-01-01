package com.nextscan.app.data.storage

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.PdfSecurityClassifier
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.domain.model.DevicePdfEntry
import com.nextscan.app.domain.model.DevicePdfSourceType
import com.nextscan.app.domain.model.LinkedPdfFolder
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfSecurityVerdict
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Resultado tipado de abrir un PDF externo en Modo Lectura Rápida (cero duplicación en bóveda). */
sealed interface QuickViewStageOutcome {
  data class Ready(val tempDocument: PdfDocumentEntry, val sourceUriString: String) : QuickViewStageOutcome
  data class RequiresPassword(val displayName: String, val rawBytes: ByteArray) : QuickViewStageOutcome
  data class RequiresSafeRead(val displayName: String, val rawBytes: ByteArray, val detectedFeatures: List<String>) : QuickViewStageOutcome
}

/**
 * Motor nativo Android de descubrimiento y apertura directa de PDFs del teléfono sin solicitar
 * permisos invasivos (`MANAGE_EXTERNAL_STORAGE` jamás usado):
 * 1. Carpetas enlazadas persistentemente por el usuario vía Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`).
 * 2. PDFs públicos indexados por `MediaStore` (`MediaStore.Downloads` y `MediaStore.Files` con consulta parametrizada).
 * 3. Modo Lectura Rápida en `cacheDir/quick_viewer/` con validación completa de seguridad antes de abrir.
 */
class DevicePdfDiscoveryRepository(
  private val context: Context,
  private val engine: NativeScanEngine,
  private val readingStateStore: PdfReadingStateStore = PdfReadingStateStore(context),
  private val scheduler: ProcessingScheduler? = null,
) {

  private val quickViewerDir: File
    get() = File(context.cacheDir, QUICK_VIEWER_DIR).apply { mkdirs() }

  private suspend fun <T> runIo(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runIoTask(block) else withContext(Dispatchers.IO) { block() }

  /** Devuelve las carpetas SAF actualmente conectadas por el usuario. */
  fun listLinkedFolders(): List<LinkedPdfFolder> = readingStateStore.getLinkedFolders()

  /**
   * Valida y enlaza persistentemente una carpeta SAF (`ACTION_OPEN_DOCUMENT_TREE`) con permiso
   * estrictamente de solo lectura (`FLAG_GRANT_READ_URI_PERMISSION`).
   */
  fun registerLinkedFolder(treeUri: Uri): Result<LinkedPdfFolder> =
    runCatching {
      validateTreeUri(treeUri)
      runCatching {
        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val label = deriveFriendlyFolderLabel(treeUri)
      readingStateStore.addLinkedFolder(treeUri.toString(), label)
        .firstOrNull { it.treeUriString == treeUri.toString() }
        ?: LinkedPdfFolder(treeUri.toString(), label, System.currentTimeMillis())
    }

  /** Desvincula una carpeta SAF y libera su permiso persistente en el sistema Android. */
  fun unlinkFolder(treeUriString: String): List<LinkedPdfFolder> {
    runCatching {
      val uri = Uri.parse(treeUriString)
      context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return readingStateStore.removeLinkedFolder(treeUriString)
  }

  /**
   * Descubre en vivo todos los PDFs accesibles del dispositivo combinando carpetas SAF conectadas
   * y `MediaStore`, deduplicando resultados por nombre y tamaño exacto.
   */
  suspend fun discoverDevicePdfs(): List<DevicePdfEntry> =
    runIo {
      val discovered = ArrayList<DevicePdfEntry>(64)
      val seenSignatures = HashSet<String>(64)
      val linkedFolders = readingStateStore.getLinkedFolders()
      for (folder in linkedFolders) {
        currentCoroutineContext().ensureActive()
        val treeUri = runCancelSafeCatching { Uri.parse(folder.treeUriString) }.getOrNull() ?: continue
        val items = scanSafTreeFolder(treeUri, folder.displayLabel, MAX_DISCOVERED_PDFS - discovered.size)
        for (item in items) {
          val sig = "${item.displayName.lowercase()}#${item.sizeBytes}"
          if (seenSignatures.add(sig)) discovered.add(item)
        }
        if (discovered.size >= MAX_DISCOVERED_PDFS) break
      }
      if (discovered.size < MAX_DISCOVERED_PDFS) {
        val mediaItems = scanMediaStorePdfs(MAX_DISCOVERED_PDFS - discovered.size)
        for (item in mediaItems) {
          val sig = "${item.displayName.lowercase()}#${item.sizeBytes}"
          if (seenSignatures.add(sig)) discovered.add(item)
        }
      }
      discovered.sortedByDescending { it.modifiedAtMs }
    }

  /**
   * Valida de forma estricta un PDF externo (`ACTION_VIEW` o lista del dispositivo) y lo prepara
   * en el área efímera `cacheDir/quick_viewer/` para abrirlo al instante sin duplicarlo en la bóveda.
   */
  suspend fun stageExternalPdfForQuickView(uri: Uri): Result<QuickViewStageOutcome> =
    runIo {
      val (displayName, rawBytes) =
        VaultPdfFileIo.readUriBytesBounded(context, uri, DocumentVaultRepository.MAX_URI_BYTES).getOrElse {
          return@runIo Result.failure(it)
        }
      when (val verdict = PdfSecurityClassifier.classifyPdfBytes(rawBytes)) {
        PdfSecurityVerdict.Valid -> {
          val pages = engine.inspectPdfPageCount(rawBytes).getOrElse { return@runIo Result.failure(it) }
          if (pages <= 0) {
            return@runIo Result.failure(IllegalArgumentException("El PDF no contiene páginas válidas."))
          }
          writeQuickViewTempFile(displayName, rawBytes, pages).map { entry ->
            QuickViewStageOutcome.Ready(entry, uri.toString())
          }
        }
        is PdfSecurityVerdict.EncryptedRequiresPassword ->
          Result.success(QuickViewStageOutcome.RequiresPassword(displayName, rawBytes))
        is PdfSecurityVerdict.SanitizableActiveContent ->
          Result.success(QuickViewStageOutcome.RequiresSafeRead(displayName, rawBytes, verdict.detectedFeatures))
        is PdfSecurityVerdict.RejectedUnsafe ->
          Result.failure(IllegalArgumentException("«$displayName»: ${verdict.reasonEs}"))
      }
    }

  /** Promueve un PDF abierto en Lectura Rápida hacia la bóveda privada validando confinamiento estricto. */
  suspend fun promoteQuickViewToVault(
    tempDocument: PdfDocumentEntry,
    vaultRepository: DocumentVaultRepository,
  ): Result<PdfDocumentEntry> =
    runIo {
      if (!isPathConfinedToQuickViewer(context, tempDocument.filePath)) {
        return@runIo Result.failure(SecurityException("Ruta temporal fuera del área permitida del visor."))
      }
      val file = File(tempDocument.filePath)
      if (!file.isFile || file.length() <= 0L) {
        return@runIo Result.failure(IllegalStateException("La copia temporal del visor ya no está disponible."))
      }
      val bytes = runCancelSafeCatching { file.readBytes() }.getOrElse { return@runIo Result.failure(it) }
      vaultRepository.savePdfAtomic(tempDocument.displayName, bytes)
    }

  /** Elimina inmediatamente todos los archivos efímeros del visor rápido (ej. al bloquear la bóveda). */
  fun purgeQuickViewerCache(): Int {
    val dir = File(context.cacheDir, QUICK_VIEWER_DIR)
    if (!dir.isDirectory) return 0
    var removed = 0
    dir.listFiles { f -> f.isFile }?.forEach { file ->
      if (runCatching { file.delete() }.getOrDefault(false)) removed++
    }
    return removed
  }

  private fun writeQuickViewTempFile(displayName: String, bytes: ByteArray, pageCount: Int): Result<PdfDocumentEntry> =
    runCatching {
      val dir = quickViewerDir
      pruneQuickViewerDir(dir)
      val safeBase = VaultPdfFileIo.sanitizeFileName(displayName).ifBlank { "Documento" }
      val unique = UUID.randomUUID().toString().replace("-", "").take(8)
      val target = File(dir, "${safeBase}_$unique.pdf")
      val tmp = File(dir, "${target.name}.tmp")
      val rootCanonical = dir.canonicalPath + File.separator
      if (!target.canonicalPath.startsWith(rootCanonical) || !tmp.canonicalPath.startsWith(rootCanonical)) {
        throw SecurityException("Ruta temporal del visor fuera de directorio permitido.")
      }
      tmp.writeBytes(bytes)
      if (!tmp.renameTo(target)) {
        target.writeBytes(bytes)
        tmp.delete()
      }
      DocumentSecurityValidator.validateOutputPdfFile(target, bytes.size.toLong()).getOrThrow()
      PdfDocumentEntry(
        id = "qv_${target.name}",
        displayName = safeBase,
        filePath = target.absolutePath,
        pageCount = pageCount,
        sizeBytes = target.length(),
        updatedAtMs = target.lastModified(),
        folder = "",
        isPinned = false,
      )
    }

  private suspend fun scanSafTreeFolder(treeUri: Uri, folderLabel: String, remainingBudget: Int): List<DevicePdfEntry> {
    if (remainingBudget <= 0) return emptyList()
    val rootDocId = runCancelSafeCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
    val out = ArrayList<DevicePdfEntry>()
    val visitedDirs = HashSet<String>()
    val queue = ArrayDeque<Pair<String, Int>>()
    queue.addLast(rootDocId to 0)
    visitedDirs.add(rootDocId)
    val projection =
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
      )
    while (queue.isNotEmpty() && out.size < remainingBudget) {
      currentCoroutineContext().ensureActive()
      val (dirId, depth) = queue.removeFirst()
      val childrenUri =
        runCancelSafeCatching { DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId) }.getOrNull() ?: continue
      val cursor =
        runCancelSafeCatching { context.contentResolver.query(childrenUri, projection, null, null, null) }.getOrNull() ?: continue
      cursor.use { c ->
        val idxId = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val idxName = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val idxMime = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        val idxSize = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
        val idxMod = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        while (c.moveToNext() && out.size < remainingBudget) {
          val docId = if (idxId >= 0) c.getString(idxId).orEmpty() else ""
          val rawName = if (idxName >= 0) c.getString(idxName).orEmpty() else ""
          val mime = if (idxMime >= 0) c.getString(idxMime).orEmpty() else ""
          val size = if (idxSize >= 0 && !c.isNull(idxSize)) c.getLong(idxSize).coerceAtLeast(0L) else 0L
          val mod = if (idxMod >= 0 && !c.isNull(idxMod)) c.getLong(idxMod).coerceAtLeast(0L) else 0L
          if (docId.isEmpty()) continue
          if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
            if (depth < MAX_SCAN_DEPTH && visitedDirs.add(docId)) queue.addLast(docId to (depth + 1))
          } else if (mime.equals("application/pdf", ignoreCase = true) || rawName.endsWith(".pdf", ignoreCase = true)) {
            val docUri = runCancelSafeCatching { DocumentsContract.buildDocumentUriUsingTree(treeUri, docId) }.getOrNull() ?: continue
            val cleanName = PdfReadingStateStore.sanitizeLabel(rawName.removeSuffix(".pdf").removeSuffix(".PDF")).ifBlank { "Documento" }
            out.add(DevicePdfEntry(docUri.toString(), cleanName, folderLabel, size, mod, DevicePdfSourceType.LINKED_FOLDER))
          }
        }
      }
    }
    return out
  }

  private suspend fun scanMediaStorePdfs(remainingBudget: Int): List<DevicePdfEntry> {
    if (remainingBudget <= 0) return emptyList()
    val urisToQuery =
      buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          add(MediaStore.Downloads.EXTERNAL_CONTENT_URI to "Descargas")
        }
        add(MediaStore.Files.getContentUri("external") to "Teléfono")
      }
    val out = ArrayList<DevicePdfEntry>()
    val projection =
      arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.DISPLAY_NAME,
        MediaStore.Files.FileColumns.SIZE,
        MediaStore.Files.FileColumns.DATE_MODIFIED,
      )
    val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ?"
    val args = arrayOf("application/pdf")
    val sortOrder = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
    for ((collectionUri, fallbackFolder) in urisToQuery) {
      currentCoroutineContext().ensureActive()
      val cursor =
        runCancelSafeCatching { context.contentResolver.query(collectionUri, projection, selection, args, sortOrder) }.getOrNull()
          ?: continue
      cursor.use { c ->
        val idxId = c.getColumnIndex(MediaStore.Files.FileColumns._ID)
        val idxName = c.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
        val idxSize = c.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
        val idxMod = c.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
        while (c.moveToNext() && out.size < remainingBudget) {
          if (idxId < 0) break
          val id = c.getLong(idxId)
          val rawName = if (idxName >= 0) c.getString(idxName).orEmpty() else ""
          if (rawName.isBlank()) continue
          val size = if (idxSize >= 0 && !c.isNull(idxSize)) c.getLong(idxSize).coerceAtLeast(0L) else 0L
          val modSec = if (idxMod >= 0 && !c.isNull(idxMod)) c.getLong(idxMod).coerceAtLeast(0L) else 0L
          val itemUri = ContentUris.withAppendedId(collectionUri, id)
          val cleanName = PdfReadingStateStore.sanitizeLabel(rawName.removeSuffix(".pdf").removeSuffix(".PDF")).ifBlank { "Documento" }
          out.add(DevicePdfEntry(itemUri.toString(), cleanName, fallbackFolder, size, modSec * 1000L, DevicePdfSourceType.MEDIA_STORE))
        }
      }
    }
    return out
  }

  private fun validateTreeUri(uri: Uri) {
    val scheme = uri.scheme?.lowercase().orEmpty()
    require(scheme == "content") { "Solo se pueden conectar carpetas del selector oficial de Android." }
    val ownAuthority = "${context.packageName}.fileprovider"
    require(!uri.authority.equals(ownAuthority, ignoreCase = true)) { "Carpeta interna no válida para enlace externo." }
  }

  private fun pruneQuickViewerDir(dir: File) {
    val existing = dir.listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
    existing.drop(MAX_QUICK_VIEW_FILES - 1).forEach { runCatching { it.delete() } }
  }

  companion object {
    const val QUICK_VIEWER_DIR = "quick_viewer"
    private const val MAX_SCAN_DEPTH = 3
    private const val MAX_DISCOVERED_PDFS = 400
    private const val MAX_QUICK_VIEW_FILES = 6

    /** Verifica canónicamente si [filePath] pertenece al área efímera `cacheDir/quick_viewer/`. */
    fun isPathConfinedToQuickViewer(context: Context, filePath: String): Boolean =
      runCatching {
        val root = File(context.cacheDir, QUICK_VIEWER_DIR).canonicalPath + File.separator
        File(filePath).canonicalPath.startsWith(root)
      }.getOrDefault(false)

    /** Extrae un nombre corto legible desde el URI de una carpeta SAF (`primary:Download` → `Download`). */
    fun deriveFriendlyFolderLabel(treeUri: Uri): String {
      val docId =
        runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
          ?: treeUri.lastPathSegment.orEmpty()
      val tail = docId.substringAfterLast(':').substringAfterLast('/').trim()
      val friendly =
        when (tail.lowercase()) {
          "download", "downloads" -> "Descargas"
          "documents" -> "Documentos"
          "" -> "Carpeta PDF"
          else -> tail
        }
      return PdfReadingStateStore.sanitizeLabel(friendly).ifBlank { "Carpeta PDF" }
    }
  }
}
