package com.nextscan.app.data.storage

import android.content.Context
import com.nextscan.app.domain.model.PageComposerLayer
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONObject

/** Resultado explícito del guardado de borrador para no reportar falsos positivos de éxito. */
sealed interface ComposerDraftSaveOutcome {
  data object Saved : ComposerDraftSaveOutcome

  data class Partial(val skippedBinaryLayers: Int) : ComposerDraftSaveOutcome

  data class Failed(val reason: String) : ComposerDraftSaveOutcome
}

/**
 * Almacén local atómico y endurecido de borradores de capas por página para `DirectPageStudioDialog`
 * (`filesDir/documents/.composer_drafts/`):
 * - Serializa escrituras con bloqueo de proceso y archivos temporales únicos (cero carreras `.tmp`).
 * - Remapea de forma atómica las claves de página en disco al insertar una hoja estructural.
 * - Preserva páginas pendientes cuando se confirma una sola página en una sesión multipágina.
 */
object DirectStudioDraftStore {

  private const val DRAFT_SUBDIR = ".composer_drafts"
  internal const val MAX_DRAFT_BYTES = 1_500_000
  private const val MAX_PAGES = 120
  internal const val MAX_BINARY_LAYER_BYTES = DirectStudioDraftCodec.MAX_BINARY_LAYER_BYTES
  private const val KEY_PRESERVE_ONCE = "preserveAcrossOneCommit"
  private val ioLock = Any()

  private fun draftFileFor(context: Context, docId: String): File? {
    val safeHash = sha256Hex(docId).take(32)
    val baseDir = File(File(context.filesDir, "documents"), DRAFT_SUBDIR).apply { mkdirs() }
    val target = File(baseDir, "$safeHash.json")
    val baseCanon = runCatching { baseDir.canonicalPath }.getOrNull() ?: return null
    val targetCanon = runCatching { target.canonicalPath }.getOrNull() ?: return null
    return if (targetCanon.startsWith(baseCanon + File.separator)) target else null
  }

  private fun writeAtomically(dst: File, payload: ByteArray): Boolean {
    val tmp = File(dst.parentFile, "${dst.name}.${UUID.randomUUID()}.tmp")
    return try {
      tmp.writeBytes(payload)
      if (!tmp.renameTo(dst)) {
        tmp.copyTo(dst, overwrite = true)
        tmp.delete()
      }
      true
    } catch (_: Throwable) {
      runCatching { tmp.delete() }
      false
    }
  }

  /** Guarda de forma atómica y thread-safe las capas editables por página del documento. */
  fun saveDraftDetailed(
    context: Context,
    docId: String,
    sourceUpdatedAtMs: Long,
    layersByPage: Map<Int, List<PageComposerLayer>>,
    preserveAcrossOneCommit: Boolean = false,
  ): ComposerDraftSaveOutcome {
    if (docId.isBlank()) return ComposerDraftSaveOutcome.Failed("Identificador de documento vacío.")
    val dst = draftFileFor(context, docId) ?: return ComposerDraftSaveOutcome.Failed("Ruta de borrador fuera de la bóveda.")
    val nonEmptyPages = layersByPage.filterValues { it.isNotEmpty() }
    if (nonEmptyPages.isEmpty()) {
      clearDraft(context, docId)
      return ComposerDraftSaveOutcome.Saved
    }
    return synchronized(ioLock) {
      runCatching {
        val pagesObj = JSONObject()
        var skippedBinary = 0
        nonEmptyPages.entries.take(MAX_PAGES).forEach { (pageNum, layers) ->
          if (pageNum > 0) {
            val (arr, skipped) = DirectStudioDraftCodec.encodeLayers(layers.take(DirectStudioDraftCodec.MAX_LAYERS_PER_PAGE))
            skippedBinary += skipped
            if (arr.length() > 0) pagesObj.put(pageNum.toString(), arr)
          }
        }
        val root =
          JSONObject().put("version", 1)
            .put("docId", DirectStudioDraftCodec.sanitizeSingleLine(docId, 160))
            .put("sourceUpdatedAtMs", sourceUpdatedAtMs.coerceAtLeast(0L))
            .put("savedAtMs", System.currentTimeMillis())
            .put("pages", pagesObj)
        if (preserveAcrossOneCommit) root.put(KEY_PRESERVE_ONCE, true)
        val payload = root.toString().toByteArray(Charsets.UTF_8)
        if (payload.size > MAX_DRAFT_BYTES) {
          return@synchronized ComposerDraftSaveOutcome.Failed("El borrador supera el límite seguro de 1.5 MB; pulsa Guardar.")
        }
        if (!writeAtomically(dst, payload)) return@synchronized ComposerDraftSaveOutcome.Failed("No se pudo escribir el borrador local.")
        if (skippedBinary > 0) ComposerDraftSaveOutcome.Partial(skippedBinary) else ComposerDraftSaveOutcome.Saved
      }.getOrElse { err -> ComposerDraftSaveOutcome.Failed(err.message ?: "No se pudo escribir el borrador local.") }
    }
  }

  /** Compatibilidad booleana: retorna `true` solo cuando todas las capas se guardaron sin omisiones. */
  fun saveDraft(
    context: Context,
    docId: String,
    sourceUpdatedAtMs: Long,
    layersByPage: Map<Int, List<PageComposerLayer>>,
    preserveAcrossOneCommit: Boolean = false,
  ): Boolean = saveDraftDetailed(context, docId, sourceUpdatedAtMs, layersByPage, preserveAcrossOneCommit) is ComposerDraftSaveOutcome.Saved

  /** Restaura un borrador local válido; sobrevive a un único commit de otra página si fue marcado. */
  fun loadDraft(context: Context, docId: String, sourceUpdatedAtMs: Long): Map<Int, List<PageComposerLayer>>? {
    if (docId.isBlank()) return null
    return synchronized(ioLock) {
      runCatching {
        val file = draftFileFor(context, docId) ?: return@synchronized null
        if (!file.exists() || !file.isFile || file.length() !in 3..MAX_DRAFT_BYTES.toLong()) return@synchronized null
        val root = JSONObject(file.readText(Charsets.UTF_8))
        val draftSourceStamp = root.optLong("sourceUpdatedAtMs", 0L)
        val preserveOnce = root.optBoolean(KEY_PRESERVE_ONCE, false)
        if (sourceUpdatedAtMs > 0L && draftSourceStamp in 1 until sourceUpdatedAtMs) {
          if (preserveOnce) {
            root.put("sourceUpdatedAtMs", sourceUpdatedAtMs).remove(KEY_PRESERVE_ONCE)
            val rebound = root.toString().toByteArray(Charsets.UTF_8)
            if (rebound.size <= MAX_DRAFT_BYTES) writeAtomically(file, rebound)
          } else {
            file.delete()
            return@synchronized null
          }
        }
        val pagesObj = root.optJSONObject("pages") ?: return@synchronized null
        val result = LinkedHashMap<Int, List<PageComposerLayer>>()
        val keys = pagesObj.keys()
        while (keys.hasNext() && result.size < MAX_PAGES) {
          val key = keys.next()
          val pageNum = key.toIntOrNull()?.takeIf { it > 0 } ?: continue
          val decoded = DirectStudioDraftCodec.decodeLayers(pagesObj.optJSONArray(key))
          if (decoded.isNotEmpty()) result[pageNum] = decoded
        }
        result.takeIf { it.isNotEmpty() }
      }.getOrNull()
    }
  }

  /** Elimina el borrador local al confirmar el PDF definitivo o al borrar el documento. */
  fun clearDraft(context: Context, docId: String) {
    if (docId.isBlank()) return
    synchronized(ioLock) { runCatching { draftFileFor(context, docId)?.delete() } }
  }

  /** Re-vincula atómicamente `sourceUpdatedAtMs` tras insertar una hoja estructural sin perder el borrador. */
  fun rebindDraftSourceStamp(context: Context, docId: String, newSourceUpdatedAtMs: Long) {
    if (docId.isBlank() || newSourceUpdatedAtMs <= 0L) return
    synchronized(ioLock) {
      runCatching {
        val dst = draftFileFor(context, docId)?.takeIf { it.exists() && it.isFile } ?: return@synchronized
        val root = JSONObject(dst.readText(Charsets.UTF_8))
          .put("sourceUpdatedAtMs", newSourceUpdatedAtMs)
          .put("savedAtMs", System.currentTimeMillis())
        root.remove(KEY_PRESERVE_ONCE)
        val payload = root.toString().toByteArray(Charsets.UTF_8)
        if (payload.size <= MAX_DRAFT_BYTES) writeAtomically(dst, payload)
      }
    }
  }

  /**
   * Desplaza `+1` las claves de página `>= insertAt1Based` directamente en el archivo JSON de
   * borrador y actualiza `sourceUpdatedAtMs` de forma atómica para evitar pérdida si la app se cierra.
   */
  fun remapDraftPagesAfterInsert(
    context: Context,
    docId: String,
    newSourceUpdatedAtMs: Long,
    insertAt1Based: Int,
  ): Boolean {
    if (docId.isBlank() || insertAt1Based <= 0) return false
    return synchronized(ioLock) {
      runCatching {
        val dst = draftFileFor(context, docId)?.takeIf { it.exists() && it.isFile } ?: return@synchronized false
        val root = JSONObject(dst.readText(Charsets.UTF_8))
        val oldPages = root.optJSONObject("pages") ?: return@synchronized false
        val shifted = JSONObject()
        val keys = oldPages.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val pageNum = k.toIntOrNull() ?: continue
          if (pageNum <= 0) continue
          val nextNum = if (pageNum >= insertAt1Based) pageNum + 1 else pageNum
          shifted.put(nextNum.toString(), oldPages.get(k))
        }
        if (newSourceUpdatedAtMs > 0L) root.put("sourceUpdatedAtMs", newSourceUpdatedAtMs)
        root.put("savedAtMs", System.currentTimeMillis()).put("pages", shifted).remove(KEY_PRESERVE_ONCE)
        val payload = root.toString().toByteArray(Charsets.UTF_8)
        payload.size <= MAX_DRAFT_BYTES && writeAtomically(dst, payload)
      }.getOrDefault(false)
    }
  }

  /** Elimina únicamente una página ya confirmada en el PDF conservando el resto del borrador multipágina. */
  fun removePageFromDraft(
    context: Context,
    docId: String,
    sourceUpdatedAtMs: Long,
    pageToRemove: Int,
  ): Boolean {
    if (docId.isBlank() || pageToRemove <= 0) return false
    val existing = loadDraft(context, docId, sourceUpdatedAtMs) ?: return true
    val remaining = existing.filterKeys { it != pageToRemove }.filterValues { it.isNotEmpty() }
    return if (remaining.isEmpty()) {
      clearDraft(context, docId)
      true
    } else {
      saveDraft(context, docId, sourceUpdatedAtMs, remaining)
    }
  }

  internal fun sanitizeSingleLine(raw: String, maxLen: Int): String = DirectStudioDraftCodec.sanitizeSingleLine(raw, maxLen)

  internal fun sanitizeMultiLine(raw: String, maxLen: Int): String = DirectStudioDraftCodec.sanitizeMultiLine(raw, maxLen)

  private fun sha256Hex(raw: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest(raw.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
}
