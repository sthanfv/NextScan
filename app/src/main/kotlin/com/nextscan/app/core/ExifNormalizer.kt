package com.nextscan.app.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Normaliza la orientación EXIF de fotos capturadas o importadas desde la galería para evitar
 * documentos acostados o invertidos antes de enviarlos al motor óptico.
 * Si la orientación ya es normal o indefinida, devuelve el arreglo original sin costo adicional.
 */
object ExifNormalizer {

  private const val MAX_DECODE_SIDE_PX = 2800
  private const val REENCODE_QUALITY = 92

  /** Lee `TAG_ORIENTATION` y rota/espeja la imagen solo si es necesario, reciclando bitmaps en `finally`. */
  fun normalizeIfNeeded(rawBytes: ByteArray): ByteArray {
    if (rawBytes.size < 12) return rawBytes
    val orientation = readExifOrientation(rawBytes)
    val matrix = buildTransformMatrix(orientation) ?: return rawBytes

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return rawBytes

    val opts = BitmapFactory.Options().apply {
      inSampleSize = computeSafeSampleSize(bounds.outWidth, bounds.outHeight)
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return rawBytes
    return try {
      val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
      try {
        val out = ByteArrayOutputStream()
        rotated.compress(Bitmap.CompressFormat.JPEG, REENCODE_QUALITY, out)
        val result = out.toByteArray()
        if (result.isNotEmpty()) result else rawBytes
      } finally {
        if (rotated !== decoded) rotated.recycle()
      }
    } catch (_: Throwable) {
      rawBytes
    } finally {
      decoded.recycle()
    }
  }

  /** Devuelve el ángulo de rotación EXIF en grados (`0`, `90`, `180`, `270`) para diagnóstico o pruebas. */
  fun readRotationDegrees(rawBytes: ByteArray): Int =
    when (readExifOrientation(rawBytes)) {
      ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
      ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
      ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
      else -> 0
    }

  private fun readExifOrientation(rawBytes: ByteArray): Int =
    runCatching {
      ExifInterface(ByteArrayInputStream(rawBytes))
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

  private fun buildTransformMatrix(orientation: Int): Matrix? =
    when (orientation) {
      ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_UNDEFINED -> null
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { postScale(-1f, 1f) }
      ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { postRotate(180f) }
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply { postScale(1f, -1f) }
      ExifInterface.ORIENTATION_TRANSPOSE -> Matrix().apply {
        postRotate(90f)
        postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { postRotate(90f) }
      ExifInterface.ORIENTATION_TRANSVERSE -> Matrix().apply {
        postRotate(270f)
        postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { postRotate(270f) }
      else -> null
    }

  private fun computeSafeSampleSize(width: Int, height: Int): Int {
    val longest = maxOf(width, height).coerceAtLeast(1)
    var sample = 1
    while (longest / (sample * 2) >= MAX_DECODE_SIDE_PX) {
      sample *= 2
    }
    return sample
  }
}
