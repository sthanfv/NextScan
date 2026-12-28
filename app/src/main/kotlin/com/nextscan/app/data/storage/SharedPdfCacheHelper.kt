package com.nextscan.app.data.storage

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Aísla los archivos PDF destinados a compartirse externamente dentro de `cacheDir/shared_docs/`,
 * evitando exponer el directorio privado `filesDir/documents/` (ni sus metadatos o índice OCR) a
 * través de `FileProvider`.
 */
object SharedPdfCacheHelper {

  private const val SHARED_DIR_NAME = "shared_docs"
  private const val MAX_STAGED_FILES = 10
  private const val STALE_AGE_MS = 6L * 60L * 60L * 1000L

  /** Copia el PDF validado al área efímera `cacheDir/shared_docs/` y depura copias vencidas. */
  fun stagePdfForSharing(context: Context, sourceFile: File, displayName: String): File {
    val sharedDir = File(context.cacheDir, SHARED_DIR_NAME).apply { mkdirs() }
    pruneStaleFiles(sharedDir)
    val safeName =
      displayName
        .trim()
        .removeSuffix(".pdf")
        .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_\\- ]"), "_")
        .replace(Regex("\\s+"), "_")
        .take(44)
        .ifBlank { "documento" }
    val target = File(sharedDir, "$safeName.pdf")
    val canonicalRoot = sharedDir.canonicalPath + File.separator
    if (!target.canonicalPath.startsWith(canonicalRoot)) {
      throw SecurityException("Ruta temporal de compartición fuera de directorio permitido.")
    }
    sourceFile.inputStream().use { input ->
      target.outputStream().use { output ->
        val copied = input.copyTo(output)
        output.flush()
        if (copied != sourceFile.length()) {
          throw IOException("No se pudo preparar la copia temporal del documento para compartir.")
        }
      }
    }
    return target
  }

  private fun pruneStaleFiles(sharedDir: File) {
    val now = System.currentTimeMillis()
    val files = sharedDir.listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
    files.forEachIndexed { idx, file ->
      if (idx >= MAX_STAGED_FILES || (now - file.lastModified()) > STALE_AGE_MS) {
        runCatching { file.delete() }
      }
    }
  }
}
