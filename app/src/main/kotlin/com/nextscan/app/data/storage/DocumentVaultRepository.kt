package com.nextscan.app.data.storage

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.TrashedDocumentEntry
import com.nextscan.app.domain.model.ZipRestoreSummary
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Repositorio de documentos y firmas locales de NextScan con escrituras atómicas (`.tmp` → `rename`),
 * confinamiento estricto de rutas, caché ligera de conteo de páginas y exportación segura SAF/FileProvider.
 */
class DocumentVaultRepository(
  private val context: Context,
  private val engine: NativeScanEngine,
  private val scheduler: ProcessingScheduler? = null,
  private val shareUriResolver: (File) -> Uri = { file ->
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
  },
) {

  private val pageCountCache = ConcurrentHashMap<String, Int>()
  private val metadataStore = VaultMetadataStore { docsDir }
  val ocrIndexStore: VaultOcrIndexStore = VaultOcrIndexStore { docsDir }
  private val trashManager = VaultTrashManager({ docsDir }, { trashDir }, metadataStore, ocrIndexStore)
  private val backupManager = VaultBackupManager(context, { docsDir }, metadataStore, ocrIndexStore)

  private val docsDir: File
    get() = File(context.filesDir, "documents").apply { mkdirs() }

  private val trashDir: File
    get() = File(context.filesDir, "trash").apply { mkdirs() }

  private val signaturesDir: File
    get() = File(context.filesDir, "signatures").apply { mkdirs() }

  private val draftDir: File
    get() = File(context.cacheDir, "scan_drafts").apply { mkdirs() }

  private suspend fun <T> runIo(block: suspend () -> T): T =
    if (scheduler != null) scheduler.runIoTask(block) else withContext(Dispatchers.IO) { block() }

  /** Lista los PDFs locales con caché de páginas por versión y cesión cooperativa para no saturar E/S. */
  suspend fun listSavedDocuments(): List<PdfDocumentEntry> =
    runIo {
      val files = docsDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }
        ?.sortedByDescending { it.lastModified() }
        .orEmpty()
      val folderMap = metadataStore.loadFolders()
      val activeKeys = HashSet<String>(files.size)
      val entries = ArrayList<PdfDocumentEntry>(files.size)
      for (file in files) {
        currentCoroutineContext().ensureActive()
        val metaKey = "${file.absolutePath}#${file.lastModified()}#${file.length()}"
        activeKeys.add(metaKey)
        val cached = pageCountCache[metaKey]
        val pages =
          if (cached != null) {
            cached
          } else {
            val counted = countPdfPagesLightweight(file)
            if (counted > 0) pageCountCache[metaKey] = counted
            yield()
            counted
          }
        if (pages <= 0) continue
        entries.add(
          PdfDocumentEntry(
            id = file.name,
            displayName = file.nameWithoutExtension,
            filePath = file.absolutePath,
            pageCount = pages,
            sizeBytes = file.length(),
            updatedAtMs = file.lastModified(),
            folder = folderMap[file.name].orEmpty(),
          ),
        )
      }
      pageCountCache.keys.retainAll(activeKeys)
      entries
    }

  /** Guarda un PDF de forma atómica validando seguridad de entrada e integridad post-escritura. */
  suspend fun savePdfAtomic(
    suggestedName: String,
    pdfBytes: ByteArray,
    initialFolder: String = "",
  ): Result<PdfDocumentEntry> =
    runIo {
      DocumentSecurityValidator.validatePdfBytes(pdfBytes).onFailure { return@runIo Result.failure(it) }
      val pageCount = engine.inspectPdfPageCount(pdfBytes).getOrElse { return@runIo Result.failure(it) }
      if (pageCount <= 0) {
        return@runIo Result.failure(IllegalArgumentException("El documento no contiene páginas válidas."))
      }
      val safeBase = sanitizeFileName(suggestedName).ifBlank { "Documento_${System.currentTimeMillis() / 1000}" }
      val target = uniquePdfFile(safeBase)
      val tmp = File(docsDir, "${target.name}.tmp")
      val cleanFolder = VaultMetadataStore.sanitizeFolderName(initialFolder)
      runCatching {
        tmp.writeBytes(pdfBytes)
        if (!tmp.renameTo(target)) { target.writeBytes(pdfBytes); tmp.delete() }
        DocumentSecurityValidator.validateOutputPdfFile(target, pdfBytes.size.toLong()).getOrThrow()
        if (cleanFolder.isNotEmpty()) metadataStore.setFolder(target.name, cleanFolder)
        pageCountCache["${target.absolutePath}#${target.lastModified()}#${target.length()}"] = pageCount
        PdfDocumentEntry(
          id = target.name, displayName = target.nameWithoutExtension, filePath = target.absolutePath,
          pageCount = pageCount, sizeBytes = target.length(), updatedAtMs = target.lastModified(), folder = cleanFolder,
        )
      }.onFailure {
        runCatching { tmp.delete() }
        runCatching { if (target.exists() && target.length() != pdfBytes.size.toLong()) target.delete() }
      }
    }

  /** Guarda una imagen temporal del lote de escaneo en `cacheDir/scan_drafts/`. */
  suspend fun saveDraftBytes(prefix: String, ext: String, bytes: ByteArray): Result<File> =
    withContext(Dispatchers.IO) { runCatching { File(draftDir, "${prefix}_${UUID.randomUUID()}.$ext").apply { writeBytes(bytes) } } }

  /** Elimina archivos temporales específicos confinados a `cacheDir/scan_drafts/`. */
  suspend fun deleteDraftPaths(paths: List<String>) =
    withContext(Dispatchers.IO) {
      val canonicalRoot = draftDir.canonicalPath + File.separator
      paths.forEach { path -> runCatching { File(path).takeIf { it.canonicalPath.startsWith(canonicalRoot) && it.exists() }?.delete() } }
    }

  /** Limpia todos los borradores temporales de escaneo al finalizar o cancelar. */
  suspend fun clearDrafts() = withContext(Dispatchers.IO) { runCatching { draftDir.listFiles()?.forEach { it.delete() } } }

  /** Guarda la firma manuscrita transparente en PNG dentro de `filesDir/signatures/` de forma atómica. */
  suspend fun saveDefaultSignaturePng(pngBytes: ByteArray): Result<File> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (pngBytes.isEmpty()) throw IllegalArgumentException("La firma está vacía.")
        val target = File(signaturesDir, DEFAULT_SIGNATURE_FILE)
        val tmp = File(signaturesDir, "$DEFAULT_SIGNATURE_FILE.tmp")
        tmp.writeBytes(pngBytes)
        if (!tmp.renameTo(target)) { target.writeBytes(pngBytes); tmp.delete() }
        target
      }
    }

  /** Carga la firma manuscrita guardada en el dispositivo si existe. */
  suspend fun loadDefaultSignaturePng(): ByteArray? =
    withContext(Dispatchers.IO) {
      val file = File(signaturesDir, DEFAULT_SIGNATURE_FILE)
      if (!file.exists() || file.length() == 0L) return@withContext null
      runCatching { file.readBytes() }.getOrNull()
    }

  /** Lee los bytes de un PDF confinado a la biblioteca, protegiendo equipos con poca RAM ante >40 MB. */
  suspend fun readDocumentBytes(entry: PdfDocumentEntry, isLowRamTier: Boolean = false): Result<ByteArray> =
    withContext(Dispatchers.IO) {
      runCatching {
        val file = requireConfinedDocumentFile(entry.filePath)
        if (!file.exists()) throw IOException("El documento original ya no existe.")
        if (file.length() > MAX_SAFE_LOW_RAM_PDF_BYTES && (isLowRamTier || MemoryGuard.isHeapPressureHigh())) {
          throw IllegalStateException(GIANT_FILE_LOW_RAM_MESSAGE)
        }
        file.readBytes()
      }
    }

  /** Asigna o quita una carpeta local para un documento de la biblioteca. */
  suspend fun setDocumentFolder(docId: String, folder: String) =
    withContext(Dispatchers.IO) {
      metadataStore.setFolder(docId, folder)
    }

  /** Renombra de forma atómica y segura un documento PDF conservando su carpeta y caché de páginas. */
  suspend fun renameDocument(entry: PdfDocumentEntry, newName: String): Result<PdfDocumentEntry> =
    runIo {
      runCatching {
        val src = requireConfinedDocumentFile(entry.filePath)
        if (!src.exists()) throw IOException("El documento original ya no existe.")
        val safeBase = sanitizeFileName(newName)
        if (safeBase.isBlank()) throw IllegalArgumentException("Escribe un nombre válido para el documento.")
        if (safeBase.equals(src.nameWithoutExtension, ignoreCase = false)) return@runCatching entry
        val target = uniquePdfFile(safeBase)
        if (!src.renameTo(target)) throw IOException("No se pudo renombrar el archivo en almacenamiento local.")
        metadataStore.renameDocId(entry.id, target.name)
        ocrIndexStore.renameDocId(entry.id, target.name, VaultOcrIndexStore.fingerprintFor(target.length(), entry.pageCount))
        val metaKey = "${target.absolutePath}#${target.lastModified()}#${target.length()}"
        pageCountCache[metaKey] = entry.pageCount
        entry.copy(
          id = target.name,
          displayName = target.nameWithoutExtension,
          filePath = target.absolutePath,
          updatedAtMs = target.lastModified(),
        )
      }
    }

  /** Exporta todos los PDFs, carpetas e índice OCR en streaming a un ZIP elegido vía SAF. */
  suspend fun exportVaultToZipUri(destUri: Uri): Result<Int> =
    runIo {
      runCatching {
        val rawOut = context.contentResolver.openOutputStream(destUri)
          ?: throw IOException("No se pudo abrir el destino para guardar el respaldo ZIP.")
        backupManager.writeVaultBackupToStream(rawOut)
      }
    }

  /** Restaura PDFs, carpetas e índice OCR desde un respaldo ZIP sin sobrescribir archivos existentes. */
  suspend fun restoreVaultFromZipUri(
    zipUri: Uri,
    onProgress: (String) -> Unit = {},
  ): Result<ZipRestoreSummary> =
    runIo {
      backupManager.restoreVaultFromZipUri(zipUri, ::savePdfAtomic, onProgress)
    }

  /** Mueve un documento a la papelera local por 30 días preservando carpeta y texto OCR. */
  suspend fun moveDocumentToTrash(entry: PdfDocumentEntry): Result<TrashedDocumentEntry> = runIo { trashManager.moveToTrash(entry) }

  /** Lista documentos recuperables en la papelera y purga automáticamente los vencidos (> 30 días). */
  suspend fun listTrashedDocuments(): List<TrashedDocumentEntry> = runIo { trashManager.listAndPurgeExpired() }

  /** Restaura un documento de la papelera recuperando su archivo, carpeta y texto OCR. */
  suspend fun restoreDocumentFromTrash(trashId: String): Result<PdfDocumentEntry> =
    runIo {
      trashManager.restoreFromTrash(trashId) { baseName ->
        uniquePdfFile(sanitizeFileName(baseName).ifBlank { "Documento_${System.currentTimeMillis() / 1000}" })
      }
    }

  /** Elimina definitivamente un elemento de la papelera o la vacía por completo. */
  suspend fun deleteTrashedPermanently(trashId: String): Result<Unit> = runIo { trashManager.deletePermanently(trashId) }

  suspend fun emptyTrash(): Result<Int> = runIo { trashManager.emptyTrash() }

  /** Elimina definitivamente un PDF guardado de la biblioteca local validando confinamiento estricto. */
  suspend fun deleteDocument(entry: PdfDocumentEntry): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val file = requireConfinedDocumentFile(entry.filePath)
        if (file.exists() && !file.delete()) {
          throw IOException("No se pudo eliminar el documento del almacenamiento.")
        }
        metadataStore.removeDocId(entry.id)
        ocrIndexStore.removeDocId(entry.id)
        Unit
      }
    }

  /** Lee de forma acotada y validada una URI compartida o elegida por el usuario (máx. 45 MB). */
  suspend fun readUriBytesBounded(uri: Uri, maxBytes: Int = MAX_URI_BYTES): Result<Pair<String, ByteArray>> =
    withContext(Dispatchers.IO) {
      runCatching {
        DocumentSecurityValidator.validateIncomingUris(context, listOf(uri), maxCount = 1, allowPrivateFileScheme = true).getOrThrow()
        val name = queryDisplayName(uri) ?: "archivo_${System.currentTimeMillis() / 1000}"
        val input = context.contentResolver.openInputStream(uri)
          ?: throw IOException("No fue posible leer el archivo elegido. Verifica que siga disponible en tu teléfono.")
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var total = 0
        input.use { stream ->
          while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
              throw IllegalArgumentException("El archivo supera el límite seguro de ${maxBytes / (1024 * 1024)} MB.")
            }
            out.write(buf, 0, read)
          }
        }
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) throw IOException("El archivo elegido está vacío.")
        name to bytes
      }
    }

  /** Exporta un PDF guardado validando integridad hacia la carpeta elegida por el usuario. */
  suspend fun exportPdfToSafUri(sourcePath: String, destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val src = requireConfinedDocumentFile(sourcePath)
        DocumentSecurityValidator.validatePdfFile(src).getOrThrow()
        val out = context.contentResolver.openOutputStream(destUri)
          ?: throw IOException("No se pudo guardar en la carpeta elegida. Prueba con otra ubicación.")
        val copied =
          out.use { stream ->
            val n = src.inputStream().use { input -> input.copyTo(stream) }
            stream.flush()
            n
          }
        if (copied != src.length()) throw IOException("La copia no se guardó completa. Verifica el espacio libre.")
      }
    }

  /** Escribe bytes ya preparados (ej. PDF cifrado AES-128) hacia una ubicación SAF del usuario. */
  suspend fun writeBytesToSafUri(bytes: ByteArray, destUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val out = context.contentResolver.openOutputStream(destUri) ?: throw IOException("No se pudo guardar en la carpeta elegida.")
      out.use { it.write(bytes); it.flush() }
    }
  }

  /** Construye un Intent seguro con `FileProvider` y `FLAG_GRANT_READ_URI_PERMISSION` validando integridad. */
  fun createSharePdfIntent(entry: PdfDocumentEntry): Result<Intent> =
    runCatching {
      val file = requireConfinedDocumentFile(entry.filePath)
      DocumentSecurityValidator.validatePdfFile(file).getOrThrow()
      val contentUri = shareUriResolver(SharedPdfCacheHelper.stagePdfForSharing(context, file, entry.displayName))
      val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, contentUri)
        putExtra(Intent.EXTRA_SUBJECT, entry.displayName)
        clipData = ClipData.newRawUri(entry.displayName, contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      Intent.createChooser(send, "Compartir PDF").apply {
        clipData = ClipData.newRawUri(entry.displayName, contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }

  private fun countPdfPagesLightweight(file: File): Int {
    val viaRenderer =
      runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { it.pageCount }
        }
      }.getOrDefault(0)
    if (viaRenderer > 0) return viaRenderer
    if (file.length() > MAX_SAFE_LOW_RAM_PDF_BYTES) return 0
    val bytes = runCatching { file.readBytes() }.getOrNull() ?: return 0
    return engine.inspectPdfPageCount(bytes).getOrDefault(0)
  }

  private fun requireConfinedDocumentFile(filePath: String): File {
    val file = File(filePath)
    val canonicalRoot = docsDir.canonicalPath + File.separator
    if (!file.canonicalPath.startsWith(canonicalRoot)) {
      throw SecurityException("Por tu seguridad, solo se pueden abrir archivos guardados dentro de NextScan.")
    }
    return file
  }

  private fun queryDisplayName(uri: Uri): String? =
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      }
    }.getOrNull()

  private fun uniquePdfFile(baseName: String): File {
    var candidate = File(docsDir, "$baseName.pdf")
    var suffix = 2
    while (candidate.exists() && suffix < 1000) {
      candidate = File(docsDir, "${baseName}_$suffix.pdf")
      suffix++
    }
    return if (candidate.exists()) File(docsDir, "${baseName}_${UUID.randomUUID().toString().take(8)}.pdf") else candidate
  }

  private fun sanitizeFileName(raw: String): String =
    raw.trim()
      .removeSuffix(".pdf")
      .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_\\- ]"), "_")
      .replace(Regex("\\s+"), " ")
      .take(48)

  companion object {
    const val MAX_URI_BYTES = 45 * 1024 * 1024
    const val MAX_SAFE_LOW_RAM_PDF_BYTES = 40L * 1024 * 1024
    const val GIANT_FILE_LOW_RAM_MESSAGE =
      "Este PDF supera 40 MB y la memoria disponible es ajustada. Puedes leerlo en el visor HD o dividirlo en partes más pequeñas."
    private const val DEFAULT_SIGNATURE_FILE = "firma_local.png"

    /** Verifica de forma canónica que `filePath` pertenezca al directorio privado `filesDir/documents/`. */
    fun isPathConfinedToVault(context: Context, filePath: String): Boolean =
      runCatching {
        val docsRoot = File(context.filesDir, "documents").canonicalPath + File.separator
        File(filePath).canonicalPath.startsWith(docsRoot)
      }.getOrDefault(false)
  }
}
