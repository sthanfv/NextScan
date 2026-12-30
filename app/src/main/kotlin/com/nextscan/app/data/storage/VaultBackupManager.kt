package com.nextscan.app.data.storage

import android.content.Context
import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.ZipRestoreSummary
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gestor de respaldo ZIP bidireccional seguro de la bóveda local:
 * - Exporta todos los PDFs en *streaming* junto con un manifiesto ligero (`nextscan_manifest.json`)
 *   con carpetas e índice OCR (100 % retrocompatible con lectores ZIP estándar).
 * - Restaura respaldos ZIP vía SAF aplicando defensas contra *Zip Slip*, *Zip Bomb*, archivos no-PDF
 *   y sobrescritura destructiva (deduplicación por huella SHA-256).
 */
class VaultBackupManager(
  private val context: Context,
  private val docsDirProvider: () -> File,
  private val metadataStore: VaultMetadataStore,
  private val ocrIndexStore: VaultOcrIndexStore,
) {

  private data class ParsedManifest(
    val folders: Map<String, String>,
    val pinnedIds: Set<String>,
    val ocrDocs: Map<String, IndexedDocumentText>,
  )

  /** Escribe todos los PDFs vigentes y el manifiesto de metadatos/OCR en el flujo ZIP destino. */
  suspend fun writeVaultBackupToStream(outputStream: OutputStream): Int {
    val docsDir = docsDirProvider().apply { mkdirs() }
    val pdfs =
      docsDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }
        ?.sortedBy { it.name.lowercase() }
        .orEmpty()
    if (pdfs.isEmpty()) throw IllegalStateException("No hay documentos PDF para respaldar todavía.")

    val buffer = ByteArray(STREAM_BUFFER_BYTES)
    ZipOutputStream(outputStream).use { zip ->
      for (file in pdfs) {
        currentCoroutineContext().ensureActive()
        zip.putNextEntry(ZipEntry(file.name))
        file.inputStream().use { input ->
          while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            zip.write(buffer, 0, n)
          }
        }
        zip.closeEntry()
        yield()
      }

      val manifestBytes = buildManifestJson(pdfs).toString().toByteArray(Charsets.UTF_8)
      zip.putNextEntry(ZipEntry(MANIFEST_FILE_NAME))
      zip.write(manifestBytes)
      zip.closeEntry()
      zip.finish()
    }
    return pdfs.size
  }

  /**
   * Restaura PDFs, carpetas e índice OCR desde un archivo ZIP elegido vía SAF sin borrar ni
   * sobrescribir los documentos ya existentes en la bóveda.
   */
  suspend fun restoreVaultFromZipUri(
    zipUri: Uri,
    savePdfAtomic: suspend (suggestedName: String, pdfBytes: ByteArray, initialFolder: String) -> Result<PdfDocumentEntry>,
    onProgress: (String) -> Unit = {},
  ): Result<ZipRestoreSummary> =
    runCancelSafeCatching {
      DocumentSecurityValidator
        .validateIncomingUris(context, listOf(zipUri), maxCount = 1, allowPrivateFileScheme = true)
        .getOrThrow()

      val rawStream =
        context.contentResolver.openInputStream(zipUri)
          ?: throw IOException("No se pudo abrir el respaldo ZIP seleccionado.")

      val existingHashes = computeExistingVaultHashes()
      val restoredByOriginalName = LinkedHashMap<String, PdfDocumentEntry>()
      var manifest: ParsedManifest? = null
      var entriesProcessed = 0
      var totalUncompressed = 0L
      var skippedDuplicates = 0
      var rejectedEntries = 0

      rawStream.use { stream ->
        ZipInputStream(stream).use { zip ->
          while (true) {
            currentCoroutineContext().ensureActive()
            val entry = zip.nextEntry ?: break
            entriesProcessed++
            if (entriesProcessed > MAX_ZIP_ENTRIES) {
              throw IllegalArgumentException("El respaldo ZIP supera el límite seguro de $MAX_ZIP_ENTRIES archivos.")
            }
            if (entry.isDirectory) {
              zip.closeEntry()
              continue
            }
            val rawName = entry.name.orEmpty()
            if (!isSafeRootEntryName(rawName)) {
              rejectedEntries++
              zip.closeEntry()
              continue
            }

            when {
              rawName.equals(MANIFEST_FILE_NAME, ignoreCase = true) -> {
                val bytes = readBoundedEntry(zip, MAX_MANIFEST_BYTES, totalUncompressed)
                totalUncompressed += bytes.size
                manifest = parseManifest(bytes)
              }
              rawName.endsWith(".pdf", ignoreCase = true) -> {
                val bytes = readBoundedEntry(zip, DocumentVaultRepository.MAX_URI_BYTES, totalUncompressed)
                totalUncompressed += bytes.size
                if (DocumentSecurityValidator.validatePdfBytes(bytes).isFailure) {
                  rejectedEntries++
                } else {
                  val hash = sha256Hex(bytes)
                  if (hash in existingHashes) {
                    skippedDuplicates++
                  } else {
                    onProgress("Restaurando «${rawName.removeSuffix(".pdf")}»…")
                    val saved = savePdfAtomic(rawName.removeSuffix(".pdf"), bytes, "")
                    saved.fold(
                      onSuccess = { doc ->
                        existingHashes.add(hash)
                        restoredByOriginalName[rawName] = doc
                      },
                      onFailure = { rejectedEntries++ },
                    )
                  }
                }
              }
              else -> rejectedEntries++
            }
            zip.closeEntry()
            yield()
          }
        }
      }

      if (restoredByOriginalName.isEmpty() && skippedDuplicates == 0) {
        throw IllegalArgumentException("El archivo ZIP no contiene documentos PDF válidos de NextScan.")
      }

      val (restoredFoldersCount, restoredOcrCount) = applyManifestToRestoredDocs(manifest, restoredByOriginalName)
      ZipRestoreSummary(
        restoredCount = restoredByOriginalName.size,
        skippedDuplicates = skippedDuplicates,
        rejectedEntries = rejectedEntries,
        restoredFoldersCount = restoredFoldersCount,
        restoredOcrCount = restoredOcrCount,
      )
    }

  private fun buildManifestJson(pdfs: List<File>): JSONObject {
    val activeIds = pdfs.mapTo(HashSet()) { it.name }
    val foldersJson = JSONObject()
    metadataStore.loadFolders().forEach { (docId, folder) ->
      if (docId in activeIds && folder.isNotBlank()) foldersJson.put(docId, folder)
    }
    val pinnedJson = JSONArray()
    metadataStore.loadPinnedIds().forEach { docId ->
      if (docId in activeIds) pinnedJson.put(docId)
    }
    val activeOcr = ocrIndexStore.loadAll().filterKeys { it in activeIds }
    return JSONObject()
      .put(KEY_SCHEMA_VERSION, MANIFEST_SCHEMA_VERSION)
      .put(KEY_FOLDERS, foldersJson)
      .put(KEY_PINNED, pinnedJson)
      .put(KEY_OCR_INDEX, VaultOcrIndexStore.encodeToJson(activeOcr))
  }

  private fun parseManifest(bytes: ByteArray): ParsedManifest? =
    runCatching {
      val root = JSONObject(bytes.toString(Charsets.UTF_8))
      val folders = LinkedHashMap<String, String>()
      root.optJSONObject(KEY_FOLDERS)?.let { obj ->
        val keys = obj.keys()
        while (keys.hasNext() && folders.size < MAX_ZIP_ENTRIES) {
          val k = keys.next()
          if (!isSafeRootEntryName(k)) continue
          val v = VaultMetadataStore.sanitizeFolderName(obj.optString(k, ""))
          if (v.isNotEmpty()) folders[k] = v
        }
      }
      val pinnedIds = LinkedHashSet<String>()
      root.optJSONArray(KEY_PINNED)?.let { arr ->
        val limit = minOf(arr.length(), MAX_ZIP_ENTRIES)
        for (i in 0 until limit) {
          val id = arr.optString(i, "").trim()
          if (id.isNotEmpty() && isSafeRootEntryName(id)) pinnedIds.add(id)
        }
      }
      val ocrDocs = root.optJSONObject(KEY_OCR_INDEX)?.let { VaultOcrIndexStore.decodeFromJson(it) }.orEmpty()
      ParsedManifest(folders = folders, pinnedIds = pinnedIds, ocrDocs = ocrDocs)
    }.getOrNull()

  private fun applyManifestToRestoredDocs(
    manifest: ParsedManifest?,
    restoredByOriginalName: Map<String, PdfDocumentEntry>,
  ): Pair<Int, Int> {
    if (manifest == null || restoredByOriginalName.isEmpty()) return 0 to 0
    var foldersApplied = 0
    var ocrApplied = 0
    val ocrToMerge = LinkedHashMap<String, IndexedDocumentText>()

    restoredByOriginalName.forEach { (originalName, savedDoc) ->
      val folder = manifest.folders[originalName]
      if (!folder.isNullOrBlank()) {
        metadataStore.setFolder(savedDoc.id, folder)
        foldersApplied++
      }
      if (originalName in manifest.pinnedIds) {
        metadataStore.setPinned(savedDoc.id, true)
      }
      val indexed = manifest.ocrDocs[originalName]
      if (indexed != null && indexed.pages.isNotEmpty()) {
        val freshFp = VaultOcrIndexStore.fingerprintFor(savedDoc)
        ocrToMerge[savedDoc.id] = IndexedDocumentText(fingerprint = freshFp, pages = indexed.pages)
        ocrApplied++
      }
    }
    if (ocrToMerge.isNotEmpty()) ocrIndexStore.mergeEntries(ocrToMerge)
    return foldersApplied to ocrApplied
  }

  private fun computeExistingVaultHashes(): MutableSet<String> {
    val hashes = HashSet<String>()
    val files =
      docsDirProvider().listFiles { f ->
        f.isFile && f.name.endsWith(".pdf", ignoreCase = true) && f.length() <= DocumentVaultRepository.MAX_URI_BYTES
      }.orEmpty()
    for (file in files) {
      runCatching { sha256Hex(file.inputStream()) }.getOrNull()?.let { hashes.add(it) }
    }
    return hashes
  }

  private fun readBoundedEntry(
    input: InputStream,
    maxEntryBytes: Int,
    alreadyReadTotal: Long,
  ): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(STREAM_BUFFER_BYTES)
    var entryBytes = 0
    while (true) {
      val n = input.read(buf)
      if (n <= 0) break
      entryBytes += n
      if (entryBytes > maxEntryBytes) {
        throw IllegalArgumentException("Un archivo dentro del ZIP supera el límite seguro de ${maxEntryBytes / (1024 * 1024)} MB.")
      }
      if (alreadyReadTotal + entryBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
        throw IllegalArgumentException("El respaldo ZIP supera el tamaño total seguro permitido (${MAX_TOTAL_UNCOMPRESSED_BYTES / (1024 * 1024)} MB).")
      }
      out.write(buf, 0, n)
    }
    return out.toByteArray()
  }

  private fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }

  private fun sha256Hex(stream: InputStream): String {
    val md = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(STREAM_BUFFER_BYTES)
    stream.use { input ->
      while (true) {
        val n = input.read(buf)
        if (n <= 0) break
        md.update(buf, 0, n)
      }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
  }

  companion object {
    const val MANIFEST_FILE_NAME = "nextscan_manifest.json"
    const val MAX_ZIP_ENTRIES = 500
    const val MAX_MANIFEST_BYTES = 5 * 1024 * 1024
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 350L * 1024 * 1024
    private const val STREAM_BUFFER_BYTES = 32 * 1024
    private const val MANIFEST_SCHEMA_VERSION = 1
    private const val KEY_SCHEMA_VERSION = "schemaVersion"
    private const val KEY_FOLDERS = "folders"
    private const val KEY_PINNED = "pinned"
    private const val KEY_OCR_INDEX = "ocrIndex"

    /** Bloquea intentos de *Zip Slip*, rutas anidadas, caracteres nulos y prefijos de unidad. */
    fun isSafeRootEntryName(rawName: String): Boolean {
      val trimmed = rawName.trim()
      if (trimmed.isEmpty() || trimmed.length > 160) return false
      if (trimmed.contains('\u0000') || trimmed.contains("..")) return false
      if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains(':')) return false
      return true
    }
  }
}
