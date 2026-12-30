package com.nextscan.detekt

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtFile

/**
 * Impide que cualquier archivo Kotlin supere el límite máximo de líneas definido por arquitectura.
 * El conteo sigue la convención de `wc -l` (un salto de línea final no añade una línea fantasma).
 */
class MaxFileLines(config: Config) :
  Rule(
    config = config,
    description = "Limita el tamaño máximo de cada archivo Kotlin para preservar modularidad y legibilidad.",
  ) {

  @Configuration("Cantidad máxima de líneas permitidas por archivo Kotlin.")
  private val maxLines: Int by config(defaultValue = DEFAULT_MAX_LINES)

  override fun visitKtFile(file: KtFile) {
    val lineCount = countSourceLines(file.text)
    if (lineCount > maxLines) {
      report(
        Finding(
          entity = Entity.atPackageOrFirstDecl(file),
          message =
            "El archivo '${file.name}' tiene $lineCount líneas y supera el máximo permitido de $maxLines. " +
              "Modularízalo en componentes más pequeños.",
        ),
      )
    }
  }

  private fun countSourceLines(content: String): Int {
    if (content.isEmpty()) return 0
    val normalized = content.replace("\r\n", "\n").removeSuffix("\n")
    if (normalized.isEmpty()) return 0
    return normalized.count { it == '\n' } + 1
  }

  private companion object {
    const val DEFAULT_MAX_LINES = 400
  }
}
