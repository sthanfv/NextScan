package com.nextscan.app.data.storage

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Aísla los archivos PDF destinados a compartirse externamente dentro de `cacheDir/shared_docs/`,
 * evitando exponer el directorio privado `filesDir/documents/` (ni sus metadatos o índice OCR) a
 * través de `FileProvider`.
 */
object SharedPdfCacheHelper {

  private const val SHARED_DIR_NAME = "shared_docs"
  private const val MAX_STAGED_FILES = 10
  private const val STALE_AGE_MS = 30L * 60L * 1000L

  /** Copia el PDF validado al área efímera `cacheDir/shared_docs/` de forma atómica y única. */
  fun stagePdfForSharing(context: Context, sourceFile: File, displayName: String): File {
    val sharedDir = File(context.cacheDir, SHARED_DIR_NAME).apply { mkdirs() }
    pruneStaleFiles(sharedDir)
    val safeName =
      displayName
        .trim()
        .removeSuffix(".pdf")
        .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_\\- ]"), "_")
        .replace(Regex("\\s+"), "_")
        .take(36)
        .ifBlank { "documento" }
    val uniqueSuffix = UUID.randomUUID().toString().replace("-", "").take(8)
    val target = File(sharedDir, "${safeName}_$uniqueSuffix.pdf")
    val tmp = File(sharedDir, "${target.name}.tmp")
    val canonicalRoot = sharedDir.canonicalPath + File.separator
    if (!target.canonicalPath.startsWith(canonicalRoot) || !tmp.canonicalPath.startsWith(canonicalRoot)) {
      throw SecurityException("Ruta temporal de compartición fuera de directorio permitido.")
    }
    try {
      sourceFile.inputStream().use { input ->
        tmp.outputStream().use { output ->
          val copied = input.copyTo(output)
          output.flush()
          if (copied != sourceFile.length()) {
            throw IOException("No se pudo preparar la copia temporal del documento para compartir.")
          }
        }
      }
      if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
      }
      return target
    } catch (err: Throwable) {
      runCatching { tmp.delete() }
      runCatching { target.delete() }
      throw err
    }
  }

  /** Elimina de inmediato todas las copias efímeras compartidas (ej. al borrar o mover a papelera). */
  fun purgeAllSharedCopies(context: Context): Int {
    val sharedDir = File(context.cacheDir, SHARED_DIR_NAME)
    if (!sharedDir.isDirectory) return 0
    var deleted = 0
    sharedDir.listFiles { f -> f.isFile }?.forEach { file ->
      if (runCatching { file.delete() }.getOrDefault(false)) deleted++
    }
    return deleted
  }

  /** Elimina inmediatamente los paquetes ZIP temporales de imágenes extraídas (ej. al bloquear la bóveda). */
  fun purgeExtractedImages(cacheDir: File): Int {
    val dir = File(cacheDir, "extracted_images")
    if (!dir.isDirectory) return 0
    var deleted = 0
    dir.listFiles { f -> f.isFile }?.forEach { file ->
      if (runCatching { file.delete() }.getOrDefault(false)) deleted++
    }
    return deleted
  }

  /**
   * Depura copias temporales vencidas de compartición, imágenes extraídas y capturas huérfanas
   * (`capture_*.jpg`, `camera_*.jpg`, `*.tmp`) en `cacheDir`. Pensado para ejecutarse una sola vez al inicio en IO.
   */
  fun cleanupOrphanedTempFiles(context: Context, maxAgeMs: Long = STALE_AGE_MS): Int {
    var deleted = 0
    val now = System.currentTimeMillis()
    val sharedDir = File(context.cacheDir, SHARED_DIR_NAME)
    if (sharedDir.isDirectory) {
      deleted += pruneStaleFiles(sharedDir, maxAgeMs)
    }
    val extractedDir = File(context.cacheDir, "extracted_images")
    if (extractedDir.isDirectory) {
      deleted += pruneStaleFiles(extractedDir, maxAgeMs)
    }
    context.cacheDir.listFiles { f -> f.isFile }?.forEach { file ->
      val name = file.name.lowercase()
      val isTempArtifact =
        (name.startsWith("capture_") && name.endsWith(".jpg")) ||
          (name.startsWith("camera_") && name.endsWith(".jpg")) ||
          name.endsWith(".tmp")
      if (isTempArtifact && (now - file.lastModified()) > maxAgeMs) {
        if (runCatching { file.delete() }.getOrDefault(false)) deleted++
      }
    }
    return deleted
  }

  private fun pruneStaleFiles(sharedDir: File, maxAgeMs: Long = STALE_AGE_MS): Int {
    val now = System.currentTimeMillis()
    var deleted = 0
    val files = sharedDir.listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
    files.forEachIndexed { idx, file ->
      if (idx >= MAX_STAGED_FILES || (now - file.lastModified()) > maxAgeMs) {
        if (runCatching { file.delete() }.getOrDefault(false)) deleted++
      }
    }
    return deleted
  }
}
