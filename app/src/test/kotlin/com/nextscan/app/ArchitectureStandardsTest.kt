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
 * - Seguridad de red blindada (cero tráfico en texto plano, cero permisos amplios y prohibición de
 *   conexiones de red fuera de `SecureGoogleFontGateway.kt` para impedir «colados»).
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
  fun manifiestoYCodigoConfinanRedAPasarelaSeguraDeFuentesSinColadosNiPermisosAmplios() {
    val root = projectRoot()
    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    val forbidden =
      listOf(
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.READ_CONTACTS",
      )
    forbidden.forEach { perm ->
      assertFalse("El manifiesto no debe solicitar el permiso $perm", manifest.contains(perm))
    }

    // Exige configuración estricta TLS sin tráfico HTTP en texto plano
    assertTrue(
      "AndroidManifest debe activar networkSecurityConfig",
      manifest.contains("android:networkSecurityConfig=\"@xml/network_security_config\""),
    )
    val netConfig = File(root, "app/src/main/res/xml/network_security_config.xml")
    assertTrue("Debe existir res/xml/network_security_config.xml", netConfig.exists())
    val netXml = netConfig.readText()
    assertTrue("Debe prohibir tráfico HTTP sin cifrar", netXml.contains("cleartextTrafficPermitted=\"false\""))

    // Prohibición de «colados» de red: ningún archivo Kotlin/Rust salvo las dos pasarelas manuales puede abrir sockets/HTTP
    val allowedNetworkFiles = setOf("SecureGoogleFontGateway.kt", "SecureAppUpdateChecker.kt", "SecureOcrLanguageGateway.kt")
    val networkApis = listOf("HttpsURLConnection", "HttpURLConnection", ".openConnection(", "java.net.Socket")
    val unauthorizedNetworkFiles = mutableListOf<String>()
    File(root, "app/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
      if (file.name !in allowedNetworkFiles) {
        val content = file.readText()
        if (networkApis.any { content.contains(it) }) {
          unauthorizedNetworkFiles += file.name
        }
      }
    }
    assertTrue(
      "Detectado acceso de red fuera de las pasarelas autorizadas $allowedNetworkFiles: $unauthorizedNetworkFiles",
      unauthorizedNetworkFiles.isEmpty(),
    )
  }

  @Test
  fun manifiestoFileProviderYProguardCumplenEndurecimientoDeBovedaYProduccion() {
    val root = projectRoot()
    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertTrue("Debe desactivar respaldo legacy fullBackupContent", manifest.contains("android:fullBackupContent=\"false\""))
    assertTrue("Debe declarar dataExtractionRules para Android 12+", manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))

    val extractionXml = File(root, "app/src/main/res/xml/data_extraction_rules.xml")
    assertTrue("Debe existir res/xml/data_extraction_rules.xml", extractionXml.exists())
    val extractionText = extractionXml.readText()
    assertTrue("Debe excluir cloud-backup", extractionText.contains("<cloud-backup>") && extractionText.contains("<exclude domain=\"file\""))
    assertTrue("Debe excluir device-transfer", extractionText.contains("<device-transfer>"))

    val filePaths = File(root, "app/src/main/res/xml/file_paths.xml").readText()
    assertTrue("FileProvider debe exponer cacheDir/shared_docs/", filePaths.contains("shared_docs"))
    assertFalse("FileProvider nunca debe exponer filesDir/documents/", filePaths.contains("path=\"documents/\""))

    val proguard = File(root, "app/proguard-rules.pro").readText()
    assertTrue("proguard-rules.pro debe eliminar logs de depuración en release", proguard.contains("-assumenosideeffects class android.util.Log"))
  }

  @Test
  fun interfazUsuarioMantieneCoberturaBilingueSinLiteralesEspanolesSueltos() {
    val root = projectRoot()
    val uiDir = File(root, "app/src/main/kotlin/com/nextscan/app/ui")
    // Palabras claramente en español que jamás deben aparecer como Text("...") crudo sin tr(...) o strings.*
    val spanishOnlyMarker =
      Regex(
        "(?i)\\b(página|guardar|cerrar|cancelar|aplicar|eliminar|descartar|" +
          "carpeta|documento|firmar|recortar|descargar|fuente|tamaño|bóveda|idioma|ajustes)\\b",
      )
    val literalCallRegex = Regex("""(?:Text\(\s*|text\s*=\s*|contentDescription\s*=\s*)"([^"]+)"""")
    val violations = mutableListOf<String>()

    uiDir.walkTopDown()
      .filter { it.isFile && it.extension == "kt" && !it.name.startsWith("NextScanStrings") && it.name != "NextScanI18n.kt" }
      .forEach { file ->
        file.readLines().forEachIndexed { idx, line ->
          if (!line.contains("tr(")) {
            literalCallRegex.findAll(line).forEach { m ->
              val literal = m.groupValues[1]
              if (spanishOnlyMarker.containsMatchIn(literal)) {
                violations += "${file.name}:${idx + 1} -> \"$literal\""
              }
            }
          }
        }
      }
    assertTrue("Literales UI en español sin traducción ES/EN:\n${violations.joinToString("\n")}", violations.isEmpty())
  }
}
