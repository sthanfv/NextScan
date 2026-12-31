package com.nextscan.app.data.storage

import android.content.Context
import android.util.Base64
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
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
 * - Sanea caracteres de control/BiDi, exige flotantes finitos al codificar/decodificar y valida
 *   bytes de imágenes/firmas antes de restaurarlas en memoria.
 * - Reporta de forma honesta si alguna capa binaria superó el límite de borrador.
 */
object DirectStudioDraftStore {

  private const val DRAFT_SUBDIR = ".composer_drafts"
  internal const val MAX_DRAFT_BYTES = 1_500_000
  private const val MAX_PAGES = 120
  private const val MAX_LAYERS_PER_PAGE = 80
  internal const val MAX_BINARY_LAYER_BYTES = 320_000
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
            val (arr, skipped) = encodeLayers(layers.take(MAX_LAYERS_PER_PAGE))
            skippedBinary += skipped
            if (arr.length() > 0) pagesObj.put(pageNum.toString(), arr)
          }
        }
        val root =
          JSONObject().put("version", 1).put("docId", sanitizeSingleLine(docId, 160))
            .put("sourceUpdatedAtMs", sourceUpdatedAtMs.coerceAtLeast(0L))
            .put("savedAtMs", System.currentTimeMillis()).put("pages", pagesObj)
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
    context: Context, docId: String, sourceUpdatedAtMs: Long, layersByPage: Map<Int, List<PageComposerLayer>>,
  ): Boolean = saveDraftDetailed(context, docId, sourceUpdatedAtMs, layersByPage) is ComposerDraftSaveOutcome.Saved

  /** Restaura un borrador local válido únicamente si no es más antiguo que el PDF fuente. */
  fun loadDraft(context: Context, docId: String, sourceUpdatedAtMs: Long): Map<Int, List<PageComposerLayer>>? {
    if (docId.isBlank()) return null
    return synchronized(ioLock) {
      runCatching {
        val file = draftFileFor(context, docId) ?: return@synchronized null
        if (!file.exists() || !file.isFile || file.length() !in 3..MAX_DRAFT_BYTES.toLong()) return@synchronized null
        val root = JSONObject(file.readText(Charsets.UTF_8))
        val draftSourceStamp = root.optLong("sourceUpdatedAtMs", 0L)
        if (sourceUpdatedAtMs > 0L && draftSourceStamp in 1 until sourceUpdatedAtMs) {
          file.delete()
          return@synchronized null
        }
        val pagesObj = root.optJSONObject("pages") ?: return@synchronized null
        val result = LinkedHashMap<Int, List<PageComposerLayer>>()
        val keys = pagesObj.keys()
        while (keys.hasNext() && result.size < MAX_PAGES) {
          val key = keys.next()
          val pageNum = key.toIntOrNull()?.takeIf { it > 0 } ?: continue
          val decoded = decodeLayers(pagesObj.optJSONArray(key))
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
          .put("sourceUpdatedAtMs", newSourceUpdatedAtMs).put("savedAtMs", System.currentTimeMillis())
        val payload = root.toString().toByteArray(Charsets.UTF_8)
        if (payload.size <= MAX_DRAFT_BYTES) writeAtomically(dst, payload)
      }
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

  private fun encodeLayers(layers: List<PageComposerLayer>): Pair<JSONArray, Int> {
    val arr = JSONArray()
    var skippedBinary = 0
    layers.forEach { l ->
      val o =
        JSONObject()
          .put("id", sanitizeSingleLine(l.id, 64))
          .put("x", safeDouble(l.xNorm, 0f, 0.98f, 0.08f))
          .put("y", safeDouble(l.yNorm, 0f, 0.98f, 0.10f))
          .put("w", safeDouble(l.widthNorm, 0.02f, 1f, 0.50f))
          .put("h", safeDouble(l.heightNorm, 0.01f, 1f, 0.08f))
      when (l) {
        is PageComposerLayer.TextBox -> {
          o.put("type", "text")
            .put("text", sanitizeMultiLine(l.text, 60_000))
            .put("fontId", sanitizeSingleLine(l.fontId, 80))
            .put("familyClass", sanitizeSingleLine(l.familyClass, 40))
            .put("sizePt", safeDouble(l.fontSizePt, 6f, 72f, 12f))
            .put("lineSpacing", safeDouble(l.lineSpacingMult, 0.9f, 3.0f, 1.25f))
            .put("charSpacing", safeDouble(l.charSpacingPt, -1f, 8f, 0f))
            .put("wordSpacing", safeDouble(l.wordSpacingPt, -2f, 12f, 0f))
            .put("textRgb", l.textRgb and 0xFFFFFF)
            .put("coverBg", l.coverBackground)
            .put("coverRgb", l.coverRgb and 0xFFFFFF)
            .put("bold", l.isBold)
            .put("italic", l.isItalic)
            .put("align", l.alignment.name)
            .put("erase", l.isErasePatch)
          l.originBounds?.let { r ->
            o.put("ox", safeDouble(r.xNorm, 0f, 1f, l.xNorm))
              .put("oy", safeDouble(r.yNorm, 0f, 1f, l.yNorm))
              .put("ow", safeDouble(r.widthNorm, 0.01f, 1f, l.widthNorm))
              .put("oh", safeDouble(r.heightNorm, 0.01f, 1f, l.heightNorm))
          }
          arr.put(o)
        }
        is PageComposerLayer.HighlightBox -> {
          o.put("type", "highlight")
            .put("colorRgb", l.colorRgb and 0xFFFFFF)
            .put("alpha", safeDouble(l.alpha, 0.05f, 0.95f, 0.35f))
          arr.put(o)
        }
        is PageComposerLayer.ShapeBox -> {
          o.put("type", "shape")
            .put("kind", l.kind.name)
            .put("strokeRgb", l.strokeRgb and 0xFFFFFF)
            .put("strokeWidth", safeDouble(l.strokeWidthPt, 0.5f, 14f, 2.5f))
            .put("filled", l.filled)
            .put("fillAlpha", safeDouble(l.fillAlpha, 0f, 1f, 0.16f))
            .put("opacity", safeDouble(l.opacity, 0.05f, 1f, 1f))
          arr.put(o)
        }
        is PageComposerLayer.StampBox -> {
          o.put("type", "stamp")
            .put("label", sanitizeSingleLine(l.label, 64))
            .put("colorRgb", l.colorRgb and 0xFFFFFF)
            .put("tilted", l.tilted)
            .put("familyClass", sanitizeSingleLine(l.familyClass, 40))
            .put("rot", safeDouble(l.rotationDeg, -180f, 180f, 0f))
          l.dateLabel?.let { o.put("dateLabel", sanitizeSingleLine(it, 64)) }
          l.fontId?.let { o.put("fontId", sanitizeSingleLine(it, 80)) }
          arr.put(o)
        }
        is PageComposerLayer.ImageBox -> {
          if (l.imageBytes.size in 1..MAX_BINARY_LAYER_BYTES) {
            o.put("type", "image")
              .put("img", Base64.encodeToString(l.imageBytes, Base64.NO_WRAP))
              .put("keepRatio", l.keepAspectRatio)
              .put("rot", safeDouble(l.rotationDeg, -180f, 180f, 0f))
            arr.put(o)
          } else {
            skippedBinary += 1
          }
        }
        is PageComposerLayer.SignatureBox -> {
          if (l.signaturePng.size in 1..MAX_BINARY_LAYER_BYTES) {
            o.put("type", "signature")
              .put("png", Base64.encodeToString(l.signaturePng, Base64.NO_WRAP))
              .put("rot", safeDouble(l.rotationDeg, -180f, 180f, 0f))
            l.dateLabel?.let { o.put("dateLabel", sanitizeSingleLine(it, 64)) }
            arr.put(o)
          } else {
            skippedBinary += 1
          }
        }
      }
    }
    return arr to skippedBinary
  }

  private fun decodeLayers(arr: JSONArray?): List<PageComposerLayer> {
    if (arr == null) return emptyList()
    val count = arr.length().coerceAtMost(MAX_LAYERS_PER_PAGE)
    return buildList {
      for (i in 0 until count) {
        val o = arr.optJSONObject(i) ?: continue
        val id = sanitizeSingleLine(o.optString("id"), 64).ifBlank { UUID.randomUUID().toString() }
        val x = finiteRange(o.optDouble("x", 0.08).toFloat(), 0f, 0.98f, 0.08f)
        val y = finiteRange(o.optDouble("y", 0.10).toFloat(), 0f, 0.98f, 0.10f)
        val w = finiteRange(o.optDouble("w", 0.50).toFloat(), 0.02f, 1f, 0.50f)
        val h = finiteRange(o.optDouble("h", 0.08).toFloat(), 0.01f, 1f, 0.08f)
        decodeSingleLayer(o, id, x, y, w, h)?.let(::add)
      }
    }
  }

  private fun decodeSingleLayer(o: JSONObject, id: String, x: Float, y: Float, w: Float, h: Float): PageComposerLayer? =
    when (o.optString("type")) {
      "text" -> {
        val origin =
          if (o.has("ox") && o.has("oy") && o.has("ow") && o.has("oh")) {
            PdfOriginRect(
              xNorm = finiteRange(o.optDouble("ox").toFloat(), 0f, 1f, x),
              yNorm = finiteRange(o.optDouble("oy").toFloat(), 0f, 1f, y),
              widthNorm = finiteRange(o.optDouble("ow").toFloat(), 0.01f, 1f, w),
              heightNorm = finiteRange(o.optDouble("oh").toFloat(), 0.01f, 1f, h),
            )
          } else {
            null
          }
        val align = ComposerTextAlignment.entries.firstOrNull { it.name == o.optString("align") } ?: ComposerTextAlignment.LEFT
        PageComposerLayer.TextBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          text = sanitizeMultiLine(o.optString("text"), 60_000),
          fontId = sanitizeSingleLine(o.optString("fontId", "arimo"), 80).ifBlank { "arimo" },
          familyClass = sanitizeSingleLine(o.optString("familyClass", "sans"), 40).ifBlank { "sans" },
          fontSizePt = finiteRange(o.optDouble("sizePt", 12.0).toFloat(), 6f, 72f, 12f),
          lineSpacingMult = finiteRange(o.optDouble("lineSpacing", 1.25).toFloat(), 0.9f, 3.0f, 1.25f),
          charSpacingPt = finiteRange(o.optDouble("charSpacing", 0.0).toFloat(), -1f, 8f, 0f),
          wordSpacingPt = finiteRange(o.optDouble("wordSpacing", 0.0).toFloat(), -2f, 12f, 0f),
          textRgb = o.optInt("textRgb", 0x111114) and 0xFFFFFF,
          coverBackground = o.optBoolean("coverBg", false),
          coverRgb = o.optInt("coverRgb", 0xFFFFFF) and 0xFFFFFF,
          isBold = o.optBoolean("bold", false),
          isItalic = o.optBoolean("italic", false),
          alignment = align,
          isErasePatch = o.optBoolean("erase", false),
          originBounds = origin,
        )
      }
      "highlight" ->
        PageComposerLayer.HighlightBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          colorRgb = o.optInt("colorRgb", 0xFFE600) and 0xFFFFFF,
          alpha = finiteRange(o.optDouble("alpha", 0.35).toFloat(), 0.05f, 0.95f, 0.35f),
        )
      "shape" -> {
        val kind = ComposerShapeKind.entries.firstOrNull { it.name == o.optString("kind") } ?: ComposerShapeKind.RECTANGLE
        PageComposerLayer.ShapeBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          kind = kind,
          strokeRgb = o.optInt("strokeRgb", 0x0A84FF) and 0xFFFFFF,
          strokeWidthPt = finiteRange(o.optDouble("strokeWidth", 2.5).toFloat(), 0.5f, 14f, 2.5f),
          filled = o.optBoolean("filled", false),
          fillAlpha = finiteRange(o.optDouble("fillAlpha", 0.16).toFloat(), 0f, 1f, 0.16f),
          opacity = finiteRange(o.optDouble("opacity", 1.0).toFloat(), 0.05f, 1f, 1f),
        )
      }
      "stamp" ->
        PageComposerLayer.StampBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          label = sanitizeSingleLine(o.optString("label"), 64),
          colorRgb = o.optInt("colorRgb", 0x16A34A) and 0xFFFFFF,
          dateLabel = if (o.has("dateLabel")) sanitizeSingleLine(o.optString("dateLabel"), 64) else null,
          tilted = o.optBoolean("tilted", true),
          fontId = if (o.has("fontId")) sanitizeSingleLine(o.optString("fontId"), 80).ifBlank { null } else null,
          familyClass = sanitizeSingleLine(o.optString("familyClass", "sans"), 40).ifBlank { "sans" },
          rotationDeg = finiteRange(o.optDouble("rot", 0.0).toFloat(), -180f, 180f, 0f),
        )
      "image" -> decodeBinaryLayer(o.optString("img"))?.let { bytes ->
        PageComposerLayer.ImageBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          imageBytes = bytes,
          keepAspectRatio = o.optBoolean("keepRatio", true),
          rotationDeg = finiteRange(o.optDouble("rot", 0.0).toFloat(), -180f, 180f, 0f),
        )
      }
      "signature" -> decodeBinaryLayer(o.optString("png"))?.let { bytes ->
        PageComposerLayer.SignatureBox(
          id = id, xNorm = x, yNorm = y, widthNorm = w, heightNorm = h,
          signaturePng = bytes,
          dateLabel = if (o.has("dateLabel")) sanitizeSingleLine(o.optString("dateLabel"), 64) else null,
          rotationDeg = finiteRange(o.optDouble("rot", 0.0).toFloat(), -180f, 180f, 0f),
        )
      }
      else -> null
    }

  private fun decodeBinaryLayer(encoded: String): ByteArray? {
    if (encoded.isEmpty() || encoded.length > MAX_BINARY_LAYER_BYTES * 2) return null
    val bytes = runCatching { Base64.decode(encoded, Base64.NO_WRAP) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
    return bytes.takeIf { DocumentSecurityValidator.validateImageBytes(it, maxBytes = MAX_BINARY_LAYER_BYTES).isSuccess }
  }

  private fun isDangerousBidiOrControl(ch: Char): Boolean {
    val code = ch.code
    return ch.isISOControl() || code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F
  }

  internal fun sanitizeSingleLine(raw: String, maxLen: Int): String =
    raw.filter { !isDangerousBidiOrControl(it) }.trim().take(maxLen)

  internal fun sanitizeMultiLine(raw: String, maxLen: Int): String =
    raw.replace("\r\n", "\n").filter { it == '\n' || !isDangerousBidiOrControl(it) }.take(maxLen)

  private fun safeDouble(v: Float, min: Float, max: Float, fallback: Float): Double =
    finiteRange(v, min, max, fallback).toDouble()

  private fun finiteRange(v: Float, min: Float, max: Float, fallback: Float): Float =
    if (v.isFinite()) v.coerceIn(min, max) else fallback

  private fun sha256Hex(raw: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest(raw.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
}
