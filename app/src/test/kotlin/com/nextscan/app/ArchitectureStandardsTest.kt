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
    val kotlinDirs =
      listOf(
        File(root, "app/src/main/kotlin"),
        File(root, "baselineprofile/src"),
        File(root, "detekt-rules/src"),
      )
    val rustDir = File(root, "rust/nextscan-core/src")

    val violations = mutableListOf<String>()
    kotlinDirs.filter { it.exists() }.forEach { dir ->
      dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
        val lines = file.readLines().size
        if (lines > 400) violations += "${file.name}: $lines líneas (> 400)"
      }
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

  @Test
  fun redPermitidaSoloDeclaraLosSeisDominiosDeLasTresPasarelasManuales() {
    val root = projectRoot()
    val netXml = File(root, "app/src/main/res/xml/network_security_config.xml").readText()
    val expectedDomains =
      listOf(
        "fonts.googleapis.com",
        "fonts.gstatic.com",
        "api.github.com",
        "raw.githubusercontent.com",
        "github.com",
        "objects.githubusercontent.com",
      )
    val missing = expectedDomains.filterNot { netXml.contains(it) }
    assertTrue("Faltan dominios HTTPS autorizados en network_security_config.xml: $missing", missing.isEmpty())
  }

  @Test
  fun funcionesSuspendNoUsanRunCatchingCrudoParaPreservarCancelacionCooperativa() {
    val root = projectRoot()
    val kotlinDir = File(root, "app/src/main/kotlin")
    val suspendFunRegex = Regex("""\bsuspend\s+fun\b""")
    val violations = mutableListOf<String>()

    kotlinDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
      var inSuspend = false
      var awaitingBody = false
      var braceDepth = 0
      file.readLines().forEachIndexed { idx, line ->
        val trimmed = line.trim()
        val isComment = trimmed.startsWith("//") || trimmed.startsWith("*")
        val isTaskSpec = line.contains("VaultTaskSpec(")
        if (!isComment && (suspendFunRegex.containsMatchIn(line) || isTaskSpec)) {
          inSuspend = true
          braceDepth = line.count { it == '{' } - line.count { it == '}' }
          awaitingBody = braceDepth == 0 && !trimmed.endsWith(";")
          if (line.contains("runCatching(") || line.contains("runCatching {") || line.contains("runCatching{")) {
            violations += "${file.name}:${idx + 1}"
          }
          if (!awaitingBody && braceDepth <= 0) inSuspend = false
        } else if (inSuspend) {
          if (!isComment && (line.contains("runCatching(") || line.contains("runCatching {") || line.contains("runCatching{"))) {
            violations += "${file.name}:${idx + 1}"
          }
          val openCount = line.count { it == '{' }
          val closeCount = line.count { it == '}' }
          if (awaitingBody && openCount > 0) awaitingBody = false
          braceDepth += openCount - closeCount
          if (!awaitingBody && braceDepth <= 0) inSuspend = false
        }
      }
    }
    assertTrue(
      "Usa runSuspendCatching/runCancelSafeCatching en funciones suspend para no suprimir CancellationException: $violations",
      violations.isEmpty(),
    )
  }

  @Test
  fun archivosModularizadosNoContienenSentenciasEmpaquetadasConPuntoYComa() {
    val root = projectRoot()
    val targets =
      listOf(
        "app/src/main/kotlin/com/nextscan/app/ui/components/DirectPageStudioDialog.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioStateHolder.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioOverlaysBridge.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioActionBuilders.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioCanvas.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioCanvasGestures.kt",
        "app/src/main/kotlin/com/nextscan/app/data/pdf/PdfRawObjectCodec.kt",
        "app/src/main/kotlin/com/nextscan/app/data/pdf/PdfRawObjectParserHelpers.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/screens/ScannerScreen.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/ScannerDialogsHost.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/EditorToolsBottomSheet.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/DocumentActionsBottomSheet.kt",
        "app/src/main/kotlin/com/nextscan/app/ui/components/LiveQuadOverlay.kt",
      )
    val violations = mutableListOf<String>()
    targets.forEach { rel ->
      val file = File(root, rel)
      assertTrue("Debe existir $rel", file.exists())
      file.readLines().forEachIndexed { idx, line ->
        val trimmed = line.trim()
        if (!trimmed.startsWith("//") && !trimmed.startsWith("*")) {
          // Elimina literales entre comillas para no marcar signos de puntuación dentro de cadenas UI
          val codeOnly = trimmed.replace(Regex("\"([^\"\\\\]|\\\\.)*\""), "")
          if (codeOnly.contains(";")) {
            violations += "${file.name}:${idx + 1} -> $trimmed"
          }
        }
      }
    }
    assertTrue("Sentencias empaquetadas con ';' detectadas:\n${violations.joinToString("\n")}", violations.isEmpty())
  }

  @Test
  fun gradleManifiestoYDetektGarantizanSoporteMultiDensidadYAuditoriaCompose() {
    val root = projectRoot()
    val appGradle = File(root, "app/build.gradle.kts").readText()
    assertTrue("app/build.gradle.kts debe habilitar vectorDrawables", appGradle.contains("useSupportLibrary = true"))
    assertTrue(
      "app/build.gradle.kts debe habilitar split por densidad en AAB",
      Regex("""density\s*\{\s*enableSplit\s*=\s*true\s*\}""").containsMatchIn(appGradle),
    )
    assertTrue(
      "app/build.gradle.kts debe preservar idiomas ES/EN en AAB",
      Regex("""language\s*\{\s*enableSplit\s*=\s*false\s*\}""").containsMatchIn(appGradle),
    )
    assertTrue("app/build.gradle.kts debe exponer ADAPTIVE_MULTI_DENSITY_ENABLED", appGradle.contains("ADAPTIVE_MULTI_DENSITY_ENABLED"))
    assertTrue("app/build.gradle.kts debe configurar source.setFrom en detekt", appGradle.contains("source.setFrom("))

    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertTrue("AndroidManifest debe declarar <supports-screens> con anyDensity=true", manifest.contains("android:anyDensity=\"true\""))
    assertTrue("MainActivity debe declarar density|fontScale en configChanges", manifest.contains("density|fontScale"))

    val detektYml = File(root, "config/detekt/detekt.yml").readText()
    listOf(
      "ComposeTextOverflowGuard:",
      "ComposeFixedHeightClipGuard:",
      "ComposeSelectorTouchAndOverlapGuard:",
    ).forEach { ruleKey ->
      assertTrue("detekt.yml debe activar $ruleKey", detektYml.contains(ruleKey))
    }

    // Verifica verificación de hostname TLS explícita en las 3 pasarelas HTTPS autorizadas
    val gateways =
      listOf(
        "app/src/main/kotlin/com/nextscan/app/data/fonts/SecureGoogleFontGateway.kt",
        "app/src/main/kotlin/com/nextscan/app/data/updates/SecureAppUpdateChecker.kt",
        "app/src/main/kotlin/com/nextscan/app/data/ocr/SecureOcrLanguageGateway.kt",
      )
    gateways.forEach { rel ->
      val text = File(root, rel).readText()
      assertTrue("$rel debe fijar hostnameVerifier por defecto", text.contains("getDefaultHostnameVerifier()"))
      assertTrue("$rel debe desactivar caché HTTP (no-store)", text.contains("no-store"))
    }
  }

  @Test
  fun codigoYDocumentacionMantienenIdentidadPropiaSinMarcasExternas() {
    val root = projectRoot()
    val brandRegex = Regex("(?i)\\bcanva(?![s])")
    val violations = mutableListOf<String>()
    File(root, "app/src/main").walkTopDown()
      .filter { it.isFile && (it.extension == "kt" || it.extension == "md" || it.extension == "xml") }
      .forEach { file ->
        file.readLines().forEachIndexed { idx, line ->
          if (brandRegex.containsMatchIn(line)) violations += "${file.name}:${idx + 1}"
        }
      }
    listOf("README.md", "CHANGELOG.md", "ARCHITECTURE.md").forEach { rel ->
      File(root, rel).readLines().forEachIndexed { idx, line ->
        if (brandRegex.containsMatchIn(line)) violations += "$rel:${idx + 1}"
      }
    }
    assertTrue("No debe haber referencias a marcas externas en NextScan:\n${violations.joinToString("\n")}", violations.isEmpty())
  }
}
