package com.nextscan.app.data.storage

import android.content.Context
import com.nextscan.app.domain.model.LinkedPdfFolder
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.domain.model.PdfReadingLayoutMode
import com.nextscan.app.domain.model.PdfReadingProgress
import com.nextscan.app.domain.model.PdfUserBookmark
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Almacén local atómico (`.tmp` → `rename`) para el estado persistente del Visor PDF Élite y
 * carpetas SAF enlazadas por el usuario:
 * - Progreso de lectura por documento (última página, zoom, modo de lectura, recorte y tema).
 * - Marcadores personales por documento con saneamiento estricto contra caracteres de control/BiDi.
 * - Carpetas del teléfono conectadas mediante `ACTION_OPEN_DOCUMENT_TREE`.
 */
class PdfReadingStateStore(private val stateFileProvider: () -> File) {

  constructor(context: Context) : this({ File(context.filesDir, STATE_FILE_NAME) })

  private val lock = Any()

  /** Devuelve el progreso de lectura guardado para [docKey], o `null` si nunca se leyó. */
  fun getProgress(docKey: String): PdfReadingProgress? =
    synchronized(lock) {
      val root = readRootJson()
      val obj = root.optJSONObject(KEY_PROGRESS)?.optJSONObject(docKey) ?: return null
      val page = obj.optInt("page", 0).coerceAtLeast(0)
      val zoom = obj.optDouble("zoom", 1.0).toFloat().let { if (it.isFinite()) it.coerceIn(1f, 5f) else 1f }
      val layout =
        runCatching { PdfReadingLayoutMode.valueOf(obj.optString("layout", PdfReadingLayoutMode.SINGLE_PAGE.name)) }
          .getOrDefault(PdfReadingLayoutMode.SINGLE_PAGE)
      val theme =
        runCatching { PdfReaderTheme.valueOf(obj.optString("theme", PdfReaderTheme.NORMAL.name)) }
          .getOrDefault(PdfReaderTheme.NORMAL)
      PdfReadingProgress(
        docKey = docKey,
        lastPage0Based = page,
        zoom = zoom,
        layoutMode = layout,
        autoCropMargins = obj.optBoolean("crop", false),
        readerTheme = theme,
        updatedAtMs = obj.optLong("ts", 0L).coerceAtLeast(0L),
      )
    }

  /** Guarda atómicamente el progreso de lectura con poda LRU automática para no inflar el JSON. */
  fun saveProgress(progress: PdfReadingProgress) {
    synchronized(lock) {
      val root = readRootJson()
      val map = root.optJSONObject(KEY_PROGRESS) ?: JSONObject().also { root.put(KEY_PROGRESS, it) }
      val safeZoom = if (progress.zoom.isFinite()) progress.zoom.coerceIn(1f, 5f) else 1f
      val entry =
        JSONObject()
          .put("page", progress.lastPage0Based.coerceAtLeast(0))
          .put("zoom", safeZoom.toDouble())
          .put("layout", progress.layoutMode.name)
          .put("crop", progress.autoCropMargins)
          .put("theme", progress.readerTheme.name)
          .put("ts", progress.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis())
      map.put(progress.docKey, entry)
      pruneOldestProgressEntries(map)
      writeRootJsonAtomic(root)
    }
  }

  /** Lista los marcadores personales ordenados por número de página para [docKey]. */
  fun getBookmarks(docKey: String): List<PdfUserBookmark> =
    synchronized(lock) {
      val arr = readRootJson().optJSONObject(KEY_BOOKMARKS)?.optJSONArray(docKey) ?: return emptyList()
      buildList(arr.length()) {
        for (i in 0 until arr.length()) {
          val o = arr.optJSONObject(i) ?: continue
          val id = o.optString("id", "").trim()
          val page = o.optInt("page", -1)
          if (id.isEmpty() || page < 0) continue
          add(
            PdfUserBookmark(
              id = id,
              page0Based = page,
              label = sanitizeLabel(o.optString("label", "")),
              createdAtMs = o.optLong("ts", 0L).coerceAtLeast(0L),
            ),
          )
        }
      }.sortedBy { it.page0Based }
    }

  /** Crea o actualiza el marcador de [page0Based] para [docKey] y devuelve la lista actualizada. */
  fun upsertBookmark(docKey: String, page0Based: Int, rawLabel: String): List<PdfUserBookmark> =
    synchronized(lock) {
      val safePage = page0Based.coerceAtLeast(0)
      val cleanLabel = sanitizeLabel(rawLabel).ifBlank { "Página ${safePage + 1}" }
      val current = getBookmarks(docKey).filterNot { it.page0Based == safePage }.toMutableList()
      if (current.size >= MAX_BOOKMARKS_PER_DOC) {
        current.sortBy { it.createdAtMs }
        current.removeAt(0)
      }
      current.add(
        PdfUserBookmark(
          id = UUID.randomUUID().toString().replace("-", "").take(12),
          page0Based = safePage,
          label = cleanLabel,
          createdAtMs = System.currentTimeMillis(),
        ),
      )
      val sorted = current.sortedBy { it.page0Based }
      saveBookmarksListLocked(docKey, sorted)
      sorted
    }

  /** Elimina el marcador de [page0Based] en [docKey] y devuelve la lista restante. */
  fun removeBookmarkAtPage(docKey: String, page0Based: Int): List<PdfUserBookmark> =
    synchronized(lock) {
      val remaining = getBookmarks(docKey).filterNot { it.page0Based == page0Based }
      saveBookmarksListLocked(docKey, remaining)
      remaining
    }

  /** Lista las carpetas del teléfono conectadas por el usuario mediante SAF persistente. */
  fun getLinkedFolders(): List<LinkedPdfFolder> =
    synchronized(lock) {
      val arr = readRootJson().optJSONArray(KEY_LINKED_FOLDERS) ?: return emptyList()
      buildList(arr.length()) {
        for (i in 0 until arr.length()) {
          val o = arr.optJSONObject(i) ?: continue
          val uri = o.optString("uri", "").trim()
          if (uri.isEmpty()) continue
          add(
            LinkedPdfFolder(
              treeUriString = uri,
              displayLabel = sanitizeLabel(o.optString("label", "")).ifBlank { "Carpeta PDF" },
              linkedAtMs = o.optLong("ts", 0L).coerceAtLeast(0L),
            ),
          )
        }
      }
    }

  /** Registra una carpeta SAF enlazada evitando duplicados y aplicando el tope defensivo. */
  fun addLinkedFolder(treeUriString: String, displayLabel: String): List<LinkedPdfFolder> =
    synchronized(lock) {
      val cleanUri = treeUriString.trim()
      if (cleanUri.isEmpty()) return getLinkedFolders()
      val cleanLabel = sanitizeLabel(displayLabel).ifBlank { "Carpeta PDF" }
      val current = getLinkedFolders().filterNot { it.treeUriString == cleanUri }.toMutableList()
      current.add(0, LinkedPdfFolder(cleanUri, cleanLabel, System.currentTimeMillis()))
      val trimmed = current.take(MAX_LINKED_FOLDERS)
      saveLinkedFoldersLocked(trimmed)
      trimmed
    }

  /** Elimina una carpeta SAF enlazada del registro local y devuelve la lista actualizada. */
  fun removeLinkedFolder(treeUriString: String): List<LinkedPdfFolder> =
    synchronized(lock) {
      val remaining = getLinkedFolders().filterNot { it.treeUriString == treeUriString }
      saveLinkedFoldersLocked(remaining)
      remaining
    }

  private fun saveBookmarksListLocked(docKey: String, items: List<PdfUserBookmark>) {
    val root = readRootJson()
    val map = root.optJSONObject(KEY_BOOKMARKS) ?: JSONObject().also { root.put(KEY_BOOKMARKS, it) }
    if (items.isEmpty()) {
      map.remove(docKey)
    } else {
      val arr = JSONArray()
      items.forEach { b ->
        arr.put(JSONObject().put("id", b.id).put("page", b.page0Based).put("label", b.label).put("ts", b.createdAtMs))
      }
      map.put(docKey, arr)
    }
    writeRootJsonAtomic(root)
  }

  private fun saveLinkedFoldersLocked(folders: List<LinkedPdfFolder>) {
    val root = readRootJson()
    val arr = JSONArray()
    folders.forEach { f ->
      arr.put(JSONObject().put("uri", f.treeUriString).put("label", f.displayLabel).put("ts", f.linkedAtMs))
    }
    root.put(KEY_LINKED_FOLDERS, arr)
    writeRootJsonAtomic(root)
  }

  private fun pruneOldestProgressEntries(map: JSONObject) {
    if (map.length() <= MAX_PROGRESS_DOCS) return
    val keys = ArrayList<Pair<String, Long>>(map.length())
    val iter = map.keys()
    while (iter.hasNext()) {
      val k = iter.next()
      val ts = map.optJSONObject(k)?.optLong("ts", 0L) ?: 0L
      keys.add(k to ts)
    }
    keys.sortBy { it.second }
    val excess = keys.size - MAX_PROGRESS_DOCS
    for (i in 0 until excess) {
      map.remove(keys[i].first)
    }
  }

  private fun readRootJson(): JSONObject {
    val file = stateFileProvider()
    if (!file.isFile || file.length() == 0L || file.length() > MAX_STATE_FILE_BYTES) return JSONObject()
    return runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
  }

  private fun writeRootJsonAtomic(root: JSONObject) {
    val target = stateFileProvider()
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, "${target.name}.tmp")
    runCatching {
      tmp.writeText(root.toString(), Charsets.UTF_8)
      if (!tmp.renameTo(target)) {
        target.writeText(root.toString(), Charsets.UTF_8)
        tmp.delete()
      }
    }.onFailure { runCatching { tmp.delete() } }
  }

  companion object {
    private const val STATE_FILE_NAME = "pdf_reader_state.json"
    private const val KEY_PROGRESS = "progress"
    private const val KEY_BOOKMARKS = "bookmarks"
    private const val KEY_LINKED_FOLDERS = "linked_folders"
    private const val MAX_PROGRESS_DOCS = 250
    private const val MAX_BOOKMARKS_PER_DOC = 80
    private const val MAX_LINKED_FOLDERS = 12
    private const val MAX_LABEL_CHARS = 64
    private const val MAX_STATE_FILE_BYTES = 2 * 1024 * 1024L

    /** Genera una clave determinista SHA-256 corta para identificar un documento sin exponer su ruta. */
    fun documentStateKey(identifier: String): String {
      val digest = MessageDigest.getInstance("SHA-256").digest(identifier.trim().toByteArray(Charsets.UTF_8))
      return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    /** Elimina caracteres de control, BiDi spoofing y saltos de línea de cualquier etiqueta visible. */
    fun sanitizeLabel(raw: String): String =
      buildString(raw.length.coerceAtMost(MAX_LABEL_CHARS)) {
        for (ch in raw) {
          val code = ch.code
          val isControl = code < 0x20 || code == 0x7F
          val isBidi = code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F
          if (!isControl && !isBidi) append(ch)
          if (length >= MAX_LABEL_CHARS) break
        }
      }.trim()
  }
}
