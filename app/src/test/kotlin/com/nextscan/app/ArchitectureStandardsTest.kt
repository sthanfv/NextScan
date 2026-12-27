package com.nextscan.app

import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guardia arquitectónica y de gobernanza de NextScan:
 * - Todo archivo `.kt` en `app/src/main/kotlin` y `.rs` en `rust/nextscan-core/src` cumple `≤ 400` líneas.
 * - Cero `.unwrap()` / `.expect()` en el código de producción Rust (`rust/nextscan-core/src`).
 * - Sistema de versionado aislado en `version.properties` sincronizado con `Cargo.toml` y `CHANGELOG.md`.
 * - Manifiesto 100 % offline y sin permisos amplios de almacenamiento.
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

  @Test
  fun sistemaDeVersionAisladoCumpleSemVerYEstaSincronizadoConRustYChangelog() {
    val root = projectRoot()
    val versionFile = File(root, "version.properties")
    assertTrue("Debe existir version.properties en la raíz como fuente única de versión", versionFile.exists())

    val props = Properties().apply { versionFile.inputStream().use { load(it) } }
    val major = props.getProperty("VERSION_MAJOR")?.toIntOrNull() ?: -1
    val minor = props.getProperty("VERSION_MINOR")?.toIntOrNull() ?: -1
    val patch = props.getProperty("VERSION_PATCH")?.toIntOrNull() ?: -1
    val code = props.getProperty("VERSION_CODE")?.toIntOrNull() ?: -1
    assertTrue("SemVer inválido en version.properties", major >= 0 && minor >= 0 && patch >= 0 && code > 0)

    val semVer = "$major.$minor.$patch"
    val buildGradleText = File(root, "app/build.gradle.kts").readText()
    assertTrue("app/build.gradle.kts debe leer version.properties", buildGradleText.contains("version.properties"))

    val cargoText = File(root, "rust/nextscan-core/Cargo.toml").readText()
    val cargoVersion = Regex("""(?m)^version\s*=\s*"([^"]+)"""").find(cargoText)?.groupValues?.get(1)
    assertEquals("Cargo.toml debe coincidir con version.properties", semVer, cargoVersion)

    val changelogText = File(root, "CHANGELOG.md").readText()
    assertTrue("CHANGELOG.md debe documentar [$semVer] con fecha ISO", changelogText.contains("## [$semVer] - "))
    val compareLink = "[$semVer]: https://github.com/sthanfv/NextScan/compare/"
    assertTrue("CHANGELOG.md debe incluir enlaces GitHub compare", changelogText.contains(compareLink))

    val assetChangelog = File(root, "app/src/main/assets/CHANGELOG.md")
    assertTrue("Debe existir app/src/main/assets/CHANGELOG.md para el visor local", assetChangelog.exists())
    assertEquals("assets/CHANGELOG.md debe estar sincronizado con CHANGELOG.md raíz", changelogText, assetChangelog.readText())
  }

  @Test
  fun manifiestoMantienePrivacidadOfflineYSinPermisosAmpliosDeAlmacenamiento() {
    val manifest = File(projectRoot(), "app/src/main/AndroidManifest.xml").readText()
    val forbidden =
      listOf(
        "android.permission.INTERNET",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
      )
    forbidden.forEach { perm ->
      assertFalse("El manifiesto no debe solicitar el permiso $perm", manifest.contains(perm))
    }
  }
}
