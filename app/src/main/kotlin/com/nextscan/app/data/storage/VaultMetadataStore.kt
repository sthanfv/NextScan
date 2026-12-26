package com.nextscan.app.data.storage

import java.io.File
import org.json.JSONObject

/**
 * Almacén atómico de metadatos ligeros de la biblioteca (carpetas locales) en `.vault_meta.json`.
 * Mantiene persistencia 100 % local sin requerir bases de datos pesadas ni permisos externos.
 */
class VaultMetadataStore(
  private val docsDirProvider: () -> File,
) {

  private val lock = Any()

  private val metaFile: File
    get() = File(docsDirProvider(), META_FILE_NAME)

  /** Devuelve el mapa `docId -> nombreCarpeta` persistido localmente. */
  fun loadFolders(): Map<String, String> =
    synchronized(lock) {
      readFoldersLocked()
    }

  /** Asigna o quita (si `folder` está vacío) la carpeta de un documento de forma atómica. */
  fun setFolder(docId: String, folder: String) {
    synchronized(lock) {
      val map = readFoldersLocked().toMutableMap()
      val clean = sanitizeFolderName(folder)
      if (clean.isEmpty()) {
        map.remove(docId)
      } else {
        map[docId] = clean
      }
      writeFoldersLocked(map)
    }
  }

  /** Migra la carpeta asignada cuando el usuario renombra un documento. */
  fun renameDocId(oldId: String, newId: String) {
    if (oldId == newId) return
    synchronized(lock) {
      val map = readFoldersLocked().toMutableMap()
      val existing = map.remove(oldId)
      if (!existing.isNullOrBlank()) {
        map[newId] = existing
        writeFoldersLocked(map)
      }
    }
  }

  /** Limpia la entrada de metadatos cuando se elimina un documento. */
  fun removeDocId(docId: String) {
    synchronized(lock) {
      val map = readFoldersLocked().toMutableMap()
      if (map.remove(docId) != null) {
        writeFoldersLocked(map)
      }
    }
  }

  private fun readFoldersLocked(): Map<String, String> {
    val file = metaFile
    if (!file.exists() || file.length() == 0L) return emptyMap()
    return runCatching {
      val root = JSONObject(file.readText(Charsets.UTF_8))
      val foldersObj = root.optJSONObject(KEY_FOLDERS) ?: return@runCatching emptyMap()
      val out = LinkedHashMap<String, String>()
      val keys = foldersObj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = sanitizeFolderName(foldersObj.optString(k, ""))
        if (v.isNotEmpty()) out[k] = v
      }
      out
    }.getOrDefault(emptyMap())
  }

  private fun writeFoldersLocked(folders: Map<String, String>) {
    val dir = docsDirProvider().apply { mkdirs() }
    val target = File(dir, META_FILE_NAME)
    val tmp = File(dir, "$META_FILE_NAME.tmp")
    val foldersJson = JSONObject()
    folders.forEach { (k, v) -> foldersJson.put(k, v) }
    val root = JSONObject().put(KEY_FOLDERS, foldersJson)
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
