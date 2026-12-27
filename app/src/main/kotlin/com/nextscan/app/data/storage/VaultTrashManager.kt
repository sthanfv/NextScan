package com.nextscan.app.data.storage

import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.TrashedDocumentEntry
import java.io.File
import java.io.IOException
import java.util.UUID
import org.json.JSONObject

/**
 * Gestor de papelera temporal local (retención de 30 días) en `filesDir/trash/`.
 * Conserva de forma atómica el nombre, la carpeta y el texto OCR indexado para restauraciones
 * sin pérdida y purga automáticamente las entradas vencidas al consultar la papelera.
 */
class VaultTrashManager(
  private val docsDirProvider: () -> File,
  private val trashDirProvider: () -> File,
  private val metadataStore: VaultMetadataStore,
  private val ocrIndexStore: VaultOcrIndexStore,
  private val clock: () -> Long = System::currentTimeMillis,
) {

  private data class StoredTrashRecord(
    val entry: TrashedDocumentEntry,
    val ocrPages: Map<Int, String>,
  )

  private val lock = Any()

  private val metaFile: File
    get() = File(trashDirProvider(), TRASH_META_FILE)

  /** Mueve un PDF confinado de la biblioteca a la papelera durante 30 días, preservando carpeta y OCR. */
  fun moveToTrash(entry: PdfDocumentEntry): Result<TrashedDocumentEntry> =
    synchronized(lock) {
      runCatching {
        val docsDir = docsDirProvider().apply { mkdirs() }
        val trashDir = trashDirProvider().apply { mkdirs() }
        val src = requireConfined(entry.filePath, docsDir, "Solo se pueden mover a la papelera archivos de NextScan.")
        if (!src.exists()) throw IOException("El documento original ya no existe.")

        val trashId = UUID.randomUUID().toString()
        val dst = File(trashDir, "$trashId.pdf")
        moveFileAtomically(src, dst)

        val prevFolder = metadataStore.loadFolders()[entry.id].orEmpty().ifBlank { entry.folder }
        val prevOcr = ocrIndexStore.removeDocId(entry.id)?.pages.orEmpty()
        metadataStore.removeDocId(entry.id)

        val now = clock()
        val trashed =
          TrashedDocumentEntry(
            trashId = trashId,
            originalFileName = src.name,
            displayName = entry.displayName,
            originalFolder = prevFolder,
            pageCount = entry.pageCount,
            sizeBytes = dst.length(),
            deletedAtMs = now,
            expiresAtMs = now + RETENTION_MILLIS,
          )
        val records = readRecordsLocked().toMutableMap()
        records[trashId] = StoredTrashRecord(trashed, prevOcr)
        writeRecordsLocked(records)
        trashed
      }
    }

  /** Lista los elementos vigentes en papelera y purga automáticamente cualquier entrada vencida (> 30 días). */
  fun listAndPurgeExpired(): List<TrashedDocumentEntry> =
    synchronized(lock) {
      val trashDir = trashDirProvider().apply { mkdirs() }
      val now = clock()
      val records = readRecordsLocked().toMutableMap()
      var mutated = false

      val iterator = records.entries.iterator()
      while (iterator.hasNext()) {
        val (trashId, record) = iterator.next()
        val file = File(trashDir, "$trashId.pdf")
        if (record.entry.expiresAtMs <= now || !file.exists() || !file.isFile) {
          runCatching { if (file.exists()) file.delete() }
          iterator.remove()
          mutated = true
        }
      }

      // Depura cualquier archivo PDF huérfano dentro de trashDir sin registro activo
      trashDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }?.forEach { orphan ->
        val id = orphan.nameWithoutExtension
        if (id !in records) {
          runCatching { orphan.delete() }
        }
      }

      if (mutated) writeRecordsLocked(records)
      records.values.map { it.entry }.sortedByDescending { it.deletedAtMs }
    }

  /** Restaura un documento desde la papelera recuperando su carpeta y texto OCR previo. */
  fun restoreFromTrash(
    trashId: String,
    uniqueTargetResolver: (baseName: String) -> File,
  ): Result<PdfDocumentEntry> =
    synchronized(lock) {
      runCatching {
        val docsDir = docsDirProvider().apply { mkdirs() }
        val trashDir = trashDirProvider().apply { mkdirs() }
        val records = readRecordsLocked().toMutableMap()
        val record = records[trashId] ?: throw IOException("El documento ya no se encuentra en la papelera.")
        val src = requireConfined(File(trashDir, "$trashId.pdf").absolutePath, trashDir, "Ruta inválida en la papelera.")
        if (!src.exists()) {
          records.remove(trashId)
          writeRecordsLocked(records)
          throw IOException("El archivo de papelera ya no existe en el dispositivo.")
        }

        val target = uniqueTargetResolver(record.entry.displayName)
        requireConfined(target.absolutePath, docsDir, "Destino de restauración fuera de la bóveda.")
        moveFileAtomically(src, target)

        val cleanFolder = VaultMetadataStore.sanitizeFolderName(record.entry.originalFolder)
        if (cleanFolder.isNotEmpty()) {
          metadataStore.setFolder(target.name, cleanFolder)
        }
        val restoredPages = record.entry.pageCount.coerceAtLeast(1)
        if (record.ocrPages.isNotEmpty()) {
          ocrIndexStore.upsertDocument(
            target.name,
            VaultOcrIndexStore.fingerprintFor(target.length(), restoredPages),
            record.ocrPages,
          )
        }

        records.remove(trashId)
        writeRecordsLocked(records)

        PdfDocumentEntry(
          id = target.name,
          displayName = target.nameWithoutExtension,
          filePath = target.absolutePath,
          pageCount = record.entry.pageCount.coerceAtLeast(1),
          sizeBytes = target.length(),
          updatedAtMs = target.lastModified(),
          folder = cleanFolder,
        )
      }
    }

  /** Elimina definitivamente un elemento específico de la papelera sin posibilidad de recuperación. */
  fun deletePermanently(trashId: String): Result<Unit> =
    synchronized(lock) {
      runCatching {
        val trashDir = trashDirProvider().apply { mkdirs() }
        val target = requireConfined(File(trashDir, "$trashId.pdf").absolutePath, trashDir, "Ruta inválida en la papelera.")
        if (target.exists() && !target.delete()) {
          throw IOException("No se pudo eliminar definitivamente el archivo de la papelera.")
        }
        val records = readRecordsLocked().toMutableMap()
        if (records.remove(trashId) != null) {
          writeRecordsLocked(records)
        }
      }
    }

  /** Vacía por completo la papelera y devuelve el número de documentos eliminados definitivamente. */
  fun emptyTrash(): Result<Int> =
    synchronized(lock) {
      runCatching {
        val trashDir = trashDirProvider().apply { mkdirs() }
        val records = readRecordsLocked()
        val count = records.size
        trashDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }?.forEach { file ->
          runCatching { file.delete() }
        }
        writeRecordsLocked(emptyMap())
        count
      }
    }

  private fun moveFileAtomically(src: File, dst: File) {
    if (src.renameTo(dst)) return
    val tmp = File(dst.parentFile, "${dst.name}.tmp")
    try {
      src.copyTo(tmp, overwrite = true)
      if (tmp.length() != src.length()) throw IOException("No se completó el traslado seguro del archivo.")
      if (!tmp.renameTo(dst)) {
        tmp.copyTo(dst, overwrite = true)
        tmp.delete()
      }
      if (!src.delete()) throw IOException("No se pudo limpiar la copia original tras el traslado.")
    } catch (err: Throwable) {
      runCatching { tmp.delete() }
      throw err
    }
  }

  private fun requireConfined(path: String, rootDir: File, message: String): File {
    val file = File(path)
    val canonicalRoot = rootDir.canonicalPath + File.separator
    if (!file.canonicalPath.startsWith(canonicalRoot)) {
      throw SecurityException(message)
    }
    return file
  }

  private fun readRecordsLocked(): Map<String, StoredTrashRecord> {
    val file = metaFile
    if (!file.exists() || file.length() == 0L) return emptyMap()
    return runCatching {
      val root = JSONObject(file.readText(Charsets.UTF_8))
      val items = root.optJSONObject(KEY_ITEMS) ?: return@runCatching emptyMap()
      val out = LinkedHashMap<String, StoredTrashRecord>()
      val keys = items.keys()
      while (keys.hasNext()) {
        val trashId = keys.next()
        val obj = items.optJSONObject(trashId) ?: continue
        val ocrObj = obj.optJSONObject(KEY_OCR_PAGES)
        val ocrPages = LinkedHashMap<Int, String>()
        if (ocrObj != null) {
          val pKeys = ocrObj.keys()
          while (pKeys.hasNext()) {
            val pk = pKeys.next()
            val idx = pk.toIntOrNull() ?: continue
            ocrPages[idx] = ocrObj.optString(pk, "")
          }
        }
        val entry =
          TrashedDocumentEntry(
            trashId = trashId,
            originalFileName = obj.optString(KEY_ORIGINAL_FILE, "$trashId.pdf"),
            displayName = obj.optString(KEY_DISPLAY_NAME, trashId),
            originalFolder = VaultMetadataStore.sanitizeFolderName(obj.optString(KEY_FOLDER, "")),
            pageCount = obj.optInt(KEY_PAGE_COUNT, 1).coerceAtLeast(1),
            sizeBytes = obj.optLong(KEY_SIZE_BYTES, 0L).coerceAtLeast(0L),
            deletedAtMs = obj.optLong(KEY_DELETED_AT, 0L),
            expiresAtMs = obj.optLong(KEY_EXPIRES_AT, 0L),
          )
        out[trashId] = StoredTrashRecord(entry, ocrPages)
      }
      out
    }.getOrDefault(emptyMap())
  }

  private fun writeRecordsLocked(records: Map<String, StoredTrashRecord>) {
    val dir = trashDirProvider().apply { mkdirs() }
    val target = File(dir, TRASH_META_FILE)
    val tmp = File(dir, "$TRASH_META_FILE.tmp")
    val itemsJson = JSONObject()
    records.forEach { (trashId, rec) ->
      val ocrJson = JSONObject()
      rec.ocrPages.forEach { (pageIdx, text) -> ocrJson.put(pageIdx.toString(), text) }
      val itemJson =
        JSONObject()
          .put(KEY_ORIGINAL_FILE, rec.entry.originalFileName)
          .put(KEY_DISPLAY_NAME, rec.entry.displayName)
          .put(KEY_FOLDER, rec.entry.originalFolder)
          .put(KEY_PAGE_COUNT, rec.entry.pageCount)
          .put(KEY_SIZE_BYTES, rec.entry.sizeBytes)
          .put(KEY_DELETED_AT, rec.entry.deletedAtMs)
          .put(KEY_EXPIRES_AT, rec.entry.expiresAtMs)
          .put(KEY_OCR_PAGES, ocrJson)
      itemsJson.put(trashId, itemJson)
    }
    val payload = JSONObject().put(KEY_ITEMS, itemsJson).toString()
    runCatching {
      tmp.writeText(payload, Charsets.UTF_8)
      if (!tmp.renameTo(target)) {
        target.writeText(payload, Charsets.UTF_8)
        tmp.delete()
      }
    }.onFailure {
      runCatching { tmp.delete() }
    }
  }

  companion object {
    const val TRASH_META_FILE = ".trash_meta.json"
    private const val RETENTION_MILLIS = TrashedDocumentEntry.RETENTION_DAYS * TrashedDocumentEntry.MILLIS_PER_DAY
    private const val KEY_ITEMS = "items"
    private const val KEY_ORIGINAL_FILE = "originalFile"
    private const val KEY_DISPLAY_NAME = "displayName"
    private const val KEY_FOLDER = "folder"
    private const val KEY_PAGE_COUNT = "pageCount"
    private const val KEY_SIZE_BYTES = "sizeBytes"
    private const val KEY_DELETED_AT = "deletedAtMs"
    private const val KEY_EXPIRES_AT = "expiresAtMs"
    private const val KEY_OCR_PAGES = "ocrPages"
  }
}
