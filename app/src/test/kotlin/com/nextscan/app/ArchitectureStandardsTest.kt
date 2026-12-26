package com.nextscan.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guardia arquitectónica única de NextScan:
 * - Todo archivo `.kt` en `app/src/main/kotlin` y `.rs` en `rust/nextscan-core/src` cumple `≤ 400` líneas.
 * - Cero `.unwrap()` / `.expect()` en el código de producción Rust (`rust/nextscan-core/src`).
 */
class ArchitectureStandardsTest {

  private fun projectRoot(): File {
    val current = File(".").canonicalFile
    return if (File(current, "settings.gradle.kts").exists()) current else current.parentFile
  }

  @Test
  fun todosLosArchivosFuenteKotlinYRustCumplenLimiteDe400LineasYCeroUnwrapEnRust() {
    val root = projectRoot()
    val kotlinDir = File(root, "app/src/main/kotlin")
    val rustDir = File(root, "rust/nextscan-core/src")

    val violations = mutableListOf<String>()
    kotlinDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
      val lines = file.readLines().size
      if (lines > 400) violations += "${file.name}: $lines líneas (> 400)"
    }
    rustDir.walkTopDown().filter { it.isFile && it.extension == "rs" }.forEach { file ->
      val text = file.readText()
      val lines = text.lines().size
      if (lines > 400) violations += "${file.name}: $lines líneas (> 400)"
      if (text.contains(".unwrap(") || text.contains(".expect(")) {
        violations += "${file.name}: contiene .unwrap() o .expect() en código de producción Rust"
      }
    }
    assertTrue("Incumplimientos arquitectónicos:\n${violations.joinToString("\n")}", violations.isEmpty())
  }
}
