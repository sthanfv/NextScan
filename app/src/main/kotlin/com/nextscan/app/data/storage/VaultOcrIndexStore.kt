package com.nextscan.app.data.storage

import com.nextscan.app.domain.model.OcrSearchMatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import java.io.File
import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

/** Texto OCR indexado localmente por página (0-based) vinculado a la huella de versión de un PDF. */
data class IndexedDocumentText(
  val fingerprint: String,
  val pages: Map<Int, String>,
) {
  /** Devuelve true si al menos una página contiene texto legible indexado. */
  fun hasReadableText(): Boolean = pages.values.any { it.isNotBlank() }
}

/**
 * Índice local atómico de texto OCR (`.vault_ocr_index.json`) para buscar contenido dentro de PDFs
 * 100 % sin conexión, sin permisos ni bases de datos pesadas.
 */
class VaultOcrIndexStore(
  private val docsDirProvider: () -> File,
) {

  private val lock = Any()

  private val indexFile: File
    get() = File(docsDirProvider(), INDEX_FILE_NAME)

  /** Carga el mapa completo `docId -> IndexedDocumentText` desde disco. */
  fun loadAll(): Map<String, IndexedDocumentText> =
    synchronized(lock) {
      readAllLocked()
    }

  /** Devuelve la entrada indexada de un documento si existe. */
  fun getDocument(docId: String): IndexedDocumentText? =
    synchronized(lock) {
      readAllLocked()[docId]
    }

  /** Inserta o actualiza el texto OCR de una página específica conservando las demás páginas vigentes. */
  fun upsertPage(
    docId: String,
    fingerprint: String,
    pageIndex0Based: Int,
    text: String,
  ) {
    if (docId.isBlank() || pageIndex0Based < 0 || pageIndex0Based >= MAX_PAGES_PER_DOC) return
    val sanitized = sanitizeExtractedText(text)
    synchronized(lock) {
      val map = readAllLocked().toMutableMap()
      val existing = map[docId]
      val basePages =
        if (existing != null && existing.fingerprint == fingerprint) {
          existing.pages.toMutableMap()
        } else {
          LinkedHashMap()
        }
      basePages[pageIndex0Based] = sanitized
      map[docId] = IndexedDocumentText(fingerprint = fingerprint, pages = basePages)
      writeAllLocked(map)
    }
  }

  /** Guarda en una sola escritura atómica todas las páginas indexadas de un documento. */
  fun upsertDocument(
    docId: String,
    fingerprint: String,
    pages: Map<Int, String>,
  ) {
    if (docId.isBlank()) return
    val cleanPages = LinkedHashMap<Int, String>()
    pages.entries
      .filter { it.key in 0 until MAX_PAGES_PER_DOC }
      .sortedBy { it.key }
      .forEach { (idx, raw) -> cleanPages[idx] = sanitizeExtractedText(raw) }
    synchronized(lock) {
      val map = readAllLocked().toMutableMap()
      map[docId] = IndexedDocumentText(fingerprint = fingerprint, pages = cleanPages)
      writeAllLocked(map)
    }
  }

  /** Migra el índice OCR cuando el usuario renombra un documento sin exigir re-indexación. */
  fun renameDocId(oldId: String, newId: String, newFingerprint: String? = null) {
    if (oldId == newId) return
    synchronized(lock) {
      val map = readAllLocked().toMutableMap()
      val prev = map.remove(oldId) ?: return
      val updated = if (newFingerprint != null) prev.copy(fingerprint = newFingerprint) else prev
      map[newId] = updated
      writeAllLocked(map)
    }
  }

  /** Elimina y devuelve la entrada indexada del documento (útil al mover a papelera o borrar). */
  fun removeDocId(docId: String): IndexedDocumentText? =
    synchronized(lock) {
      val map = readAllLocked().toMutableMap()
      val removed = map.remove(docId)
      if (removed != null) writeAllLocked(map)
      removed
    }

  /** Depura entradas huérfanas o cuya huella de archivo cambió tras editar el PDF y devuelve el mapa vigente. */
  fun retainValidEntries(activeDocs: List<PdfDocumentEntry>): Map<String, IndexedDocumentText> =
    synchronized(lock) {
      val map = readAllLocked()
      if (map.isEmpty()) return@synchronized emptyMap()
      val activeFingerprints = activeDocs.associate { it.id to fingerprintFor(it) }
      val cleaned = LinkedHashMap<String, IndexedDocumentText>()
      for ((docId, entry) in map) {
        val expectedFp = activeFingerprints[docId]
        if (expectedFp != null && entry.fingerprint == expectedFp) {
          cleaned[docId] = entry
        }
      }
      if (cleaned.size != map.size) {
        writeAllLocked(cleaned)
      }
      cleaned
    }

  /** Serializa el índice actual a `JSONObject` para incrustarlo en respaldos ZIP locales. */
  fun exportAsJson(): JSONObject =
    synchronized(lock) {
      encodeToJson(readAllLocked())
    }

  /** Fusiona entradas restauradas (p. ej. desde respaldo ZIP o papelera) sin perder las existentes. */
  fun mergeEntries(entries: Map<String, IndexedDocumentText>) {
    if (entries.isEmpty()) return
    synchronized(lock) {
      val map = readAllLocked().toMutableMap()
      entries.forEach { (docId, entry) ->
        if (docId.isNotBlank() && entry.fingerprint.isNotBlank()) {
          val boundedPages =
            entry.pages.entries
              .filter { it.key in 0 until MAX_PAGES_PER_DOC }
              .associate { (k, v) -> k to sanitizeExtractedText(v) }
          map[docId] = IndexedDocumentText(entry.fingerprint, boundedPages)
        }
      }
      writeAllLocked(map)
    }
  }

  private fun readAllLocked(): Map<String, IndexedDocumentText> {
    val file = indexFile
    if (!file.exists() || file.length() == 0L) return emptyMap()
    return runCatching {
      decodeFromJson(JSONObject(file.readText(Charsets.UTF_8)))
    }.getOrDefault(emptyMap())
  }

  private fun writeAllLocked(entries: Map<String, IndexedDocumentText>) {
    val dir = docsDirProvider().apply { mkdirs() }
    val target = File(dir, INDEX_FILE_NAME)
    val tmp = File(dir, "$INDEX_FILE_NAME.tmp")
    val payload = encodeToJson(entries).toString()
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
    const val INDEX_FILE_NAME = ".vault_ocr_index.json"
    private const val SCHEMA_VERSION = 1
    private const val MAX_CHARS_PER_PAGE = 8_000
    private const val MAX_PAGES_PER_DOC = 60
    private const val SNIPPET_RADIUS_CHARS = 38
    private const val KEY_VERSION = "version"
    private const val KEY_DOCS = "docs"
    private const val KEY_FINGERPRINT = "fingerprint"
    private const val KEY_PAGES = "pages"
    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    /** Calcula una huella determinista inmune al toque de `lastModified` al abrir el visor y portable en ZIP. */
    fun fingerprintFor(entry: PdfDocumentEntry): String = fingerprintFor(entry.sizeBytes, entry.pageCount)

    /** Calcula la huella de vigencia a partir de tamaño en bytes y número de páginas. */
    fun fingerprintFor(sizeBytes: Long, pageCount: Int): String = "$sizeBytes:$pageCount"

    /** Limpia caracteres de control, colapsa espacios y acota el texto almacenado por página. */
    fun sanitizeExtractedText(raw: String): String =
      raw
        .replace(Regex("[\\p{Cntrl}&&[^\\n\\t]]"), " ")
        .replace(WHITESPACE_REGEX, " ")
        .trim()
        .take(MAX_CHARS_PER_PAGE)

    /** Normaliza una cadena eliminando tildes y convirtiendo a minúsculas para búsqueda tolerante en español. */
    fun normalizeForSearch(raw: String): String {
      val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
      return DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
    }

    /**
     * Busca la consulta en el índice OCR vigente de los documentos provistos y devuelve el mejor
     * fragmento contextual (`snippet`) con la página exacta (0-based) para cada coincidencia.
     */
    fun searchMatches(
      query: String,
      documents: List<PdfDocumentEntry>,
      index: Map<String, IndexedDocumentText>,
    ): Map<String, OcrSearchMatch> {
      val tokens =
        normalizeForSearch(query)
          .split(WHITESPACE_REGEX)
          .filter { it.length >= 2 }
          .distinct()
      if (tokens.isEmpty() || index.isEmpty()) return emptyMap()

      val matches = LinkedHashMap<String, OcrSearchMatch>()
      for (doc in documents) {
        val indexed = index[doc.id] ?: continue
        if (indexed.fingerprint != fingerprintFor(doc)) continue
        findBestPageMatch(doc.id, indexed.pages, tokens)?.let { matches[doc.id] = it }
      }
      return matches
    }

    /** Decodifica un bloque JSON de índice OCR (usado tanto en disco como al restaurar respaldos ZIP). */
    fun decodeFromJson(root: JSONObject): Map<String, IndexedDocumentText> {
      val docsObj = root.optJSONObject(KEY_DOCS) ?: return emptyMap()
      val out = LinkedHashMap<String, IndexedDocumentText>()
      val docKeys = docsObj.keys()
      while (docKeys.hasNext()) {
        val docId = docKeys.next()
        val item = docsObj.optJSONObject(docId) ?: continue
        val fp = item.optString(KEY_FINGERPRINT, "").trim()
        val pagesObj = item.optJSONObject(KEY_PAGES) ?: JSONObject()
        val pages = LinkedHashMap<Int, String>()
        val pageKeys = pagesObj.keys()
        while (pageKeys.hasNext()) {
          val pKey = pageKeys.next()
          val pageIdx = pKey.toIntOrNull() ?: continue
          if (pageIdx in 0 until MAX_PAGES_PER_DOC) {
            pages[pageIdx] = sanitizeExtractedText(pagesObj.optString(pKey, ""))
          }
        }
        if (fp.isNotEmpty()) {
          out[docId] = IndexedDocumentText(fingerprint = fp, pages = pages)
        }
      }
      return out
    }

    /** Serializa el mapa de documentos indexados a formato JSON compacto. */
    fun encodeToJson(entries: Map<String, IndexedDocumentText>): JSONObject {
      val docsJson = JSONObject()
      entries.forEach { (docId, item) ->
        val pagesJson = JSONObject()
        item.pages.entries.sortedBy { it.key }.forEach { (idx, text) ->
          pagesJson.put(idx.toString(), text)
        }
        val docJson =
          JSONObject()
            .put(KEY_FINGERPRINT, item.fingerprint)
            .put(KEY_PAGES, pagesJson)
        docsJson.put(docId, docJson)
      }
      return JSONObject()
        .put(KEY_VERSION, SCHEMA_VERSION)
        .put(KEY_DOCS, docsJson)
    }

    private fun findBestPageMatch(
      docId: String,
      pages: Map<Int, String>,
      tokens: List<String>,
    ): OcrSearchMatch? {
      if (pages.isEmpty()) return null
      val sortedPages = pages.entries.sortedBy { it.key }
      // 1. Prioriza una página que contenga todos los términos buscados
      for ((pageIdx, rawText) in sortedPages) {
        if (rawText.isBlank()) continue
        val norm = normalizeForSearch(rawText)
        if (tokens.all { norm.contains(it) }) {
          val hitIdx = norm.indexOf(tokens.first()).coerceAtLeast(0)
          return OcrSearchMatch(docId, pageIdx, buildSnippet(rawText, hitIdx, tokens.first().length))
        }
      }
      // 2. Si los términos se reparten entre varias páginas del mismo PDF, valida cobertura global
      val combinedNorm = sortedPages.joinToString(" ") { normalizeForSearch(it.value) }
      if (!tokens.all { combinedNorm.contains(it) }) return null
      for ((pageIdx, rawText) in sortedPages) {
        val norm = normalizeForSearch(rawText)
        val matchedToken = tokens.firstOrNull { norm.contains(it) } ?: continue
        val hitIdx = norm.indexOf(matchedToken).coerceAtLeast(0)
        return OcrSearchMatch(docId, pageIdx, buildSnippet(rawText, hitIdx, matchedToken.length))
      }
      return null
    }

    private fun buildSnippet(rawText: String, approxIndex: Int, matchLen: Int): String {
      val safeIdx = approxIndex.coerceIn(0, (rawText.length - 1).coerceAtLeast(0))
      val start = (safeIdx - SNIPPET_RADIUS_CHARS).coerceAtLeast(0)
      val end = (safeIdx + matchLen + SNIPPET_RADIUS_CHARS).coerceAtMost(rawText.length)
      val prefix = if (start > 0) "…" else ""
      val suffix = if (end < rawText.length) "…" else ""
      return "$prefix${rawText.substring(start, end).trim()}$suffix"
    }
  }
}
