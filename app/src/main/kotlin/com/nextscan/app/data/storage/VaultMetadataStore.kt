package com.nextscan.app.data.storage

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Almacén atómico de metadatos ligeros de la biblioteca (carpetas locales y documentos fijados)
 * en `.vault_meta.json`. Mantiene persistencia 100 % local sin requerir bases de datos pesadas.
 */
class VaultMetadataStore(
  private val docsDirProvider: () -> File,
) {

  private data class VaultMetaSnapshot(
    val folders: Map<String, String>,
    val pinnedIds: Set<String>,
  )

  private val lock = Any()

  private val metaFile: File
    get() = File(docsDirProvider(), META_FILE_NAME)

  /** Devuelve el mapa `docId -> nombreCarpeta` persistido localmente. */
  fun loadFolders(): Map<String, String> =
    synchronized(lock) {
      readSnapshotLocked().folders
    }

  /** Devuelve el conjunto de identificadores de documentos fijados arriba. */
  fun loadPinnedIds(): Set<String> =
    synchronized(lock) {
      readSnapshotLocked().pinnedIds
    }

  /** Asigna o quita (si `folder` está vacío) la carpeta de un documento de forma atómica. */
  fun setFolder(docId: String, folder: String) {
    synchronized(lock) {
      val snap = readSnapshotLocked()
      val map = snap.folders.toMutableMap()
      val clean = sanitizeFolderName(folder)
      if (clean.isEmpty()) {
        map.remove(docId)
      } else {
        map[docId] = clean
      }
      writeSnapshotLocked(VaultMetaSnapshot(map, snap.pinnedIds))
    }
  }

  /** Marca o desmarca un documento como fijado/favorito de forma atómica. */
  fun setPinned(docId: String, pinned: Boolean) {
    synchronized(lock) {
      val snap = readSnapshotLocked()
      val nextPinned = snap.pinnedIds.toMutableSet()
      val changed = if (pinned) nextPinned.add(docId) else nextPinned.remove(docId)
      if (changed) {
        writeSnapshotLocked(VaultMetaSnapshot(snap.folders, nextPinned))
      }
    }
  }

  /** Alterna el estado fijado/favorito de un documento y devuelve el nuevo estado. */
  fun togglePinned(docId: String): Boolean =
    synchronized(lock) {
      val snap = readSnapshotLocked()
      val nextPinned = snap.pinnedIds.toMutableSet()
      val nowPinned =
        if (docId in nextPinned) {
          nextPinned.remove(docId)
          false
        } else {
          nextPinned.add(docId)
          true
        }
      writeSnapshotLocked(VaultMetaSnapshot(snap.folders, nextPinned))
      nowPinned
    }

  /** Migra la carpeta y el estado fijado cuando el usuario renombra un documento. */
  fun renameDocId(oldId: String, newId: String) {
    if (oldId == newId) return
    synchronized(lock) {
      val snap = readSnapshotLocked()
      val map = snap.folders.toMutableMap()
      val pinned = snap.pinnedIds.toMutableSet()
      val existingFolder = map.remove(oldId)
      var mutated = false
      if (!existingFolder.isNullOrBlank()) {
        map[newId] = existingFolder
        mutated = true
      }
      if (pinned.remove(oldId)) {
        pinned.add(newId)
        mutated = true
      }
      if (mutated) {
        writeSnapshotLocked(VaultMetaSnapshot(map, pinned))
      }
    }
  }

  /** Limpia la entrada de metadatos (carpeta y fijado) cuando se elimina un documento. */
  fun removeDocId(docId: String) {
    synchronized(lock) {
      val snap = readSnapshotLocked()
      val map = snap.folders.toMutableMap()
      val pinned = snap.pinnedIds.toMutableSet()
      val removedFolder = map.remove(docId) != null
      val removedPinned = pinned.remove(docId)
      if (removedFolder || removedPinned) {
        writeSnapshotLocked(VaultMetaSnapshot(map, pinned))
      }
    }
  }

  private fun readSnapshotLocked(): VaultMetaSnapshot {
    val file = metaFile
    if (!file.exists() || file.length() == 0L) return VaultMetaSnapshot(emptyMap(), emptySet())
    return runCatching {
      val root = JSONObject(file.readText(Charsets.UTF_8))
      val folders = LinkedHashMap<String, String>()
      root.optJSONObject(KEY_FOLDERS)?.let { foldersObj ->
        val keys = foldersObj.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val v = sanitizeFolderName(foldersObj.optString(k, ""))
          if (v.isNotEmpty()) folders[k] = v
        }
      }
      val pinned = LinkedHashSet<String>()
      root.optJSONArray(KEY_PINNED)?.let { arr ->
        for (i in 0 until arr.length()) {
          val id = arr.optString(i, "").trim()
          if (id.isNotEmpty()) pinned.add(id)
        }
      }
      VaultMetaSnapshot(folders, pinned)
    }.getOrDefault(VaultMetaSnapshot(emptyMap(), emptySet()))
  }

  private fun writeSnapshotLocked(snapshot: VaultMetaSnapshot) {
    val dir = docsDirProvider().apply { mkdirs() }
    val target = File(dir, META_FILE_NAME)
    val tmp = File(dir, "$META_FILE_NAME.tmp")
    val foldersJson = JSONObject()
    snapshot.folders.forEach { (k, v) -> foldersJson.put(k, v) }
    val pinnedJson = JSONArray()
    snapshot.pinnedIds.forEach { pinnedJson.put(it) }
    val root =
      JSONObject()
        .put(KEY_FOLDERS, foldersJson)
        .put(KEY_PINNED, pinnedJson)
    runCatching {
      tmp.writeText(root.toString(), Charsets.UTF_8)
      if (!tmp.renameTo(target)) {
        target.writeText(root.toString(), Charsets.UTF_8)
        tmp.delete()
      }
    }.onFailure {
      runCatching { tmp.delete() }
    }
  }

  companion object {
    const val META_FILE_NAME = ".vault_meta.json"
    const val MAX_FOLDER_NAME_LENGTH = 28
    private const val KEY_FOLDERS = "folders"
    private const val KEY_PINNED = "pinned"
    private val CONTROL_CHARS_REGEX = Regex("[\\p{Cntrl}]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    /** Limpia caracteres de control, colapsa espacios y acota la longitud del nombre de carpeta. */
    fun sanitizeFolderName(raw: String): String =
      raw
        .replace(CONTROL_CHARS_REGEX, " ")
        .trim()
        .replace(MULTI_SPACE_REGEX, " ")
        .take(MAX_FOLDER_NAME_LENGTH)
  }
}
