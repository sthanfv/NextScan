package com.nextscan.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.domain.model.SavedStampAsset
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject

/**
 * Biblioteca local **«Mis sellos»** (`filesDir/stamps/`) y procesador interactivo de fondo blanco
 * a PNG transparente con deslizador de umbral (`60..245`). Todas las rutas se confinan al sandbox.
 */
class StampLibraryStore(context: Context) {

  private val stampsDir = File(context.filesDir, "stamps")
  private val metaFile = File(stampsDir, ".stamps_meta.json")
  private val unsafeNameChars = Regex("""[\u0000-\u001F\u007F/\\:*?"<>|]""")

  /** Lista todos los sellos válidos guardados localmente ordenados del más reciente al más antiguo. */
  fun listStamps(): List<SavedStampAsset> =
    runCatching {
      if (!metaFile.isFile) return@runCatching emptyList()
      val dirCanon = stampsDir.canonicalPath
      val arr = JSONArray(metaFile.readText(Charsets.UTF_8))
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("id").trim()
          val path = obj.optString("filePath").trim()
          if (id.isEmpty() || path.isEmpty()) continue
          val f = File(path)
          if (!f.isFile || !f.canonicalPath.startsWith(dirCanon + File.separator)) continue
          add(
            SavedStampAsset(
              id = id,
              label = obj.optString("label").ifBlank { "Sello" },
              filePath = f.absolutePath,
              updatedAtMs = obj.optLong("updatedAtMs", f.lastModified()),
            ),
          )
        }
      }.sortedByDescending { it.updatedAtMs }
    }.getOrDefault(emptyList())

  /** Guarda un sello PNG validado de forma atómica y actualiza el índice de la biblioteca. */
  fun saveStamp(label: String, pngBytes: ByteArray): Result<SavedStampAsset> =
    runCatching {
      DocumentSecurityValidator.validateImageBytes(pngBytes).getOrThrow()
      stampsDir.mkdirs()
      val safeLabel = unsafeNameChars.replace(label, "").trim().ifBlank { "Sello" }.take(40)
      val id = UUID.randomUUID().toString().replace("-", "").take(12)
      val target = File(stampsDir, "stamp_$id.png")
      val tmp = File(stampsDir, "stamp_$id.png.tmp")
      tmp.writeBytes(pngBytes)
      check(tmp.renameTo(target) || (target.delete() && tmp.renameTo(target))) {
        "No se pudo guardar el sello."
      }
      val entry = SavedStampAsset(id = id, label = safeLabel, filePath = target.absolutePath, updatedAtMs = System.currentTimeMillis())
      val updated = (listStamps().filterNot { it.id == id } + entry).take(MAX_STAMPS)
      persistIndex(updated)
      entry
    }

  /** Elimina un sello de la biblioteca y borra su archivo PNG del sandbox. */
  fun deleteStamp(id: String): List<SavedStampAsset> {
    val current = listStamps()
    val removed = current.firstOrNull { it.id == id }
    if (removed != null) runCatching { File(removed.filePath).delete() }
    val remaining = current.filterNot { it.id == id }
    runCatching { persistIndex(remaining) }
    return remaining
  }

  /** Lee los bytes PNG de un sello confinado al directorio `filesDir/stamps/`. */
  fun readStampBytes(stamp: SavedStampAsset): Result<ByteArray> =
    runCatching {
      val dirCanon = stampsDir.canonicalPath
      val f = File(stamp.filePath)
      require(f.isFile && f.canonicalPath.startsWith(dirCanon + File.separator)) {
        "El sello solicitado no está disponible en el almacenamiento seguro."
      }
      f.readBytes()
    }

  private fun persistIndex(items: List<SavedStampAsset>) {
    stampsDir.mkdirs()
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject()
          .put("id", item.id)
          .put("label", item.label)
          .put("filePath", item.filePath)
          .put("updatedAtMs", item.updatedAtMs),
      )
    }
    val tmp = File(stampsDir, ".stamps_meta.json.tmp")
    tmp.writeText(arr.toString(), Charsets.UTF_8)
    check(tmp.renameTo(metaFile) || (metaFile.delete() && tmp.renameTo(metaFile))) {
      "No se pudo actualizar el índice de sellos."
    }
  }

  companion object {
    private const val MAX_STAMPS = 40
    private const val MAX_SIDE_PX = 1200

    /**
     * Elimina el fondo claro/blanco usando [threshold] (`60..245`) con borde suave anti-alias,
     * recorta automáticamente al contorno de la tinta y devuelve un PNG transparente.
     */
    fun extractTransparentStampPng(
      rawBytes: ByteArray,
      threshold: Int = 205,
      tintArgb: Int? = null,
    ): Result<ByteArray> =
      runCatching {
        DocumentSecurityValidator.validateImageBytes(rawBytes).getOrThrow()
        val normalized = ExifNormalizer.normalizeIfNeeded(rawBytes)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(normalized, 0, normalized.size, bounds)
        var sample = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= MAX_SIDE_PX) sample *= 2
        val src =
          BitmapFactory.decodeByteArray(
            normalized,
            0,
            normalized.size,
            BitmapFactory.Options().apply {
              inSampleSize = sample
              inPreferredConfig = Bitmap.Config.ARGB_8888
            },
          ) ?: throw IllegalArgumentException("No se pudo abrir la imagen del sello.")
        try {
          val w = src.width
          val h = src.height
          val px = IntArray(w * h)
          src.getPixels(px, 0, w, 0, 0, w, h)
          val cutHigh = threshold.coerceIn(60, 245)
          val cutLow = (cutHigh - 42).coerceAtLeast(10)
          val span = (cutHigh - cutLow).coerceAtLeast(10)
          val out = IntArray(w * h)
          val tR = tintArgb?.let { (it ushr 16) and 0xFF }
          val tG = tintArgb?.let { (it ushr 8) and 0xFF }
          val tB = tintArgb?.let { it and 0xFF }
          var minX = w
          var minY = h
          var maxX = -1
          var maxY = -1
          for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
              val idx = row + x
              val c = px[idx]
              val a = (c ushr 24) and 0xFF
              if (a < 24) continue
              val r = (c ushr 16) and 0xFF
              val g = (c ushr 8) and 0xFF
              val b = c and 0xFF
              val luma = (r * 77 + g * 150 + b * 29) ushr 8
              val alpha =
                when {
                  luma >= cutHigh -> 0
                  luma <= cutLow -> a
                  else -> (((cutHigh - luma) * a) / span).coerceIn(0, 255)
                }
              if (alpha >= 20) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                val oR = tR ?: r
                val oG = tG ?: g
                val oB = tB ?: b
                out[idx] = (alpha shl 24) or (oR shl 16) or (oG shl 8) or oB
              }
            }
          }
          require(maxX >= minX && maxY >= minY) {
            "No quedaron trazos visibles con el umbral actual. Prueba subirlo un poco."
          }
          val pad = 8
          val cl = (minX - pad).coerceAtLeast(0)
          val ct = (minY - pad).coerceAtLeast(0)
          val cw = ((maxX + pad).coerceAtMost(w - 1) - cl + 1).coerceAtLeast(1)
          val ch = ((maxY + pad).coerceAtMost(h - 1) - ct + 1).coerceAtLeast(1)
          val cropped = IntArray(cw * ch)
          for (ry in 0 until ch) System.arraycopy(out, (ct + ry) * w + cl, cropped, ry * cw, cw)
          val resultBmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
          try {
            resultBmp.setPixels(cropped, 0, cw, 0, 0, cw, ch)
            ByteArrayOutputStream().also { resultBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
          } finally {
            resultBmp.recycle()
          }
        } finally {
          src.recycle()
        }
      }
  }
}
