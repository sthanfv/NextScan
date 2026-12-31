package com.nextscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.updates.AppUpdateCheckResult
import com.nextscan.app.data.updates.SecureAppUpdateChecker
import com.nextscan.app.ui.components.AppUpdateCheckDialog
import com.nextscan.app.ui.theme.NextScanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de seguridad de ida y vuelta del verificador manual de actualizaciones
 * (`SecureAppUpdateChecker`) y del diálogo Material 3 (`AppUpdateCheckDialog`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NextScanUpdateCheckerTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun parseaYComparaSemVerCorrectamente() {
    assertEquals(Triple(2, 2, 0), SecureAppUpdateChecker.parseSemVer("v2.2.0"))
    assertEquals(Triple(2, 2, 0), SecureAppUpdateChecker.parseSemVer("2.2.0"))
    assertNull(SecureAppUpdateChecker.parseSemVer("2.2"))
    assertNull(SecureAppUpdateChecker.parseSemVer("2.2.0-beta.1"))
    assertNull(SecureAppUpdateChecker.parseSemVer("malformado"))

    assertTrue(SecureAppUpdateChecker.compareSemVer(Triple(2, 1, 1), Triple(2, 2, 0)) < 0)
    assertEquals(0, SecureAppUpdateChecker.compareSemVer(Triple(2, 2, 0), Triple(2, 2, 0)))
    assertTrue(SecureAppUpdateChecker.compareSemVer(Triple(2, 2, 0), Triple(2, 1, 9)) > 0)
  }

  @Test
  fun detectaNuevaVersionExtraeSha256YActivoOficialYSanitizaBiDiYUrls() {
    val fakeHash = "AB90CE967BB854C56B81B4CDAD1352EC6E32996151C78E4BAC21913F18706DAD"
    val json =
      """
      {
        "tag_name": "v2.3.0",
        "name": "NextScan\u202E v2.3.0",
        "author": { "login": "sthanfv" },
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v2.3.0",
        "draft": false,
        "prerelease": false,
        "assets": [
          {
            "name": "NextScan-v2.3.0-R8-instalable.apk",
            "browser_download_url": "https://github.com/sthanfv/NextScan/releases/download/v2.3.0/NextScan-v2.3.0-R8-instalable.apk"
          }
        ],
        "body": "### Novedades\n- Mejora en **escaneo**. Visita https://phishing.example.com\n- SHA-256: `$fakeHash`"
      }
      """.trimIndent()

    val res = SecureAppUpdateChecker.parseLatestReleaseResponse("2.2.0", json)
    assertTrue(res is AppUpdateCheckResult.UpdateAvailable)
    val avail = res as AppUpdateCheckResult.UpdateAvailable
    assertEquals("2.2.0", avail.currentVersion)
    assertEquals("2.3.0", avail.latestVersion)
    assertEquals("https://github.com/sthanfv/NextScan/releases/tag/v2.3.0", avail.releaseUrl)
    assertEquals(fakeHash, avail.expectedApkSha256)
    assertEquals("NextScan-v2.3.0-R8-instalable.apk", avail.verifiedAssetName)
    assertFalse(avail.releaseTitle.contains('\u202E'))
    assertFalse(avail.releaseNotesSummary.contains("phishing.example.com"))
    assertFalse(avail.releaseNotesSummary.contains("###"))
  }

  @Test
  fun bloqueaAutorNoOficialYUrlsSuplantadasOConQueryParams() {
    val spoofAuthorJson =
      """
      {
        "tag_name": "v9.9.9",
        "author": { "login": "atacante" },
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v9.9.9",
        "draft": false,
        "prerelease": false
      }
      """.trimIndent()
    assertTrue(SecureAppUpdateChecker.parseLatestReleaseResponse("2.2.0", spoofAuthorJson) is AppUpdateCheckResult.Error)

    val spoofUrlJson =
      """
      {
        "tag_name": "v2.3.0",
        "author": { "login": "sthanfv" },
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v2.3.0?redirect=https://evil.example",
        "draft": false,
        "prerelease": false,
        "body": "Prueba"
      }
      """.trimIndent()
    val res = SecureAppUpdateChecker.parseLatestReleaseResponse("2.2.0", spoofUrlJson) as AppUpdateCheckResult.UpdateAvailable
    assertEquals("https://github.com/sthanfv/NextScan/releases/tag/v2.3.0", res.releaseUrl)

    assertFalse(SecureAppUpdateChecker.isAllowedReleaseUrl("https://evil.example.com/fake-apk"))
    assertFalse(SecureAppUpdateChecker.isAllowedReleaseUrl("http://github.com/sthanfv/NextScan/releases/tag/v2.3.0"))
    assertFalse(SecureAppUpdateChecker.isAllowedReleaseUrl("https://github.com/sthanfv/NextScan/releases/tag/v2.3.0#x"))
    assertTrue(SecureAppUpdateChecker.isAllowedReleaseUrl("https://github.com/sthanfv/NextScan/releases/tag/v2.3.0"))
    assertFalse(SecureAppUpdateChecker.isAllowedApkDownloadUrl("https://evil.example/NextScan-v2.3.0-R8.apk"))
    assertTrue(
      SecureAppUpdateChecker.isAllowedApkDownloadUrl(
        "https://github.com/sthanfv/NextScan/releases/download/v2.3.0/NextScan-v2.3.0-R8-instalable.apk",
      ),
    )
  }

  @Test
  fun ignoraBorradoresYPrereleasesYRechazaJsonCorruptoOEnorme() {
    val preJson =
      """{"tag_name":"v3.0.0","draft":false,"prerelease":true,"html_url":"https://github.com/sthanfv/NextScan/releases/tag/v3.0.0"}"""
    assertTrue(SecureAppUpdateChecker.parseLatestReleaseResponse("2.2.0", preJson) is AppUpdateCheckResult.UpToDate)
    assertTrue(SecureAppUpdateChecker.parseLatestReleaseResponse("2.2.0", "{no-json") is AppUpdateCheckResult.Error)
    assertTrue(SecureAppUpdateChecker.parseLatestReleaseResponse("2.2.0", "a".repeat(140 * 1024)) is AppUpdateCheckResult.Error)
  }

  @Test
  fun dialogoDeActualizacionMuestraComparacionSha256YBotonesAccesiblesEn360Dp() {
    val mockUpdate =
      AppUpdateCheckResult.UpdateAvailable(
        currentVersion = "2.2.0",
        latestVersion = "2.3.0",
        releaseUrl = "https://github.com/sthanfv/NextScan/releases/tag/v2.3.0",
        releaseTitle = "NextScan v2.3.0",
        releaseNotesSummary = "Mejoras de estabilidad y lectura.",
        expectedApkSha256 = "AB90CE967BB854C56B81B4CDAD1352EC6E32996151C78E4BAC21913F18706DAD",
      )
    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        Box(modifier = Modifier.width(360.dp)) {
          AppUpdateCheckDialog(onDismiss = {}, overrideResult = mockUpdate)
        }
      }
    }

    composeRule.onNodeWithText("Nueva versión disponible: v2.3.0").assertIsDisplayed()
    composeRule.onNodeWithText("Versión instalada: v2.2.0").assertIsDisplayed()
    composeRule.onNodeWithTag("hash_sha256_actualizacion").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_descargar_actualizacion_github").assertIsDisplayed()
    val h = composeRule.onNodeWithTag("btn_descargar_actualizacion_github").fetchSemanticsNode().boundsInRoot.height
    assertTrue("El botón debe tener >= 48 dp ($h px)", h >= 48f)
  }

  @Test
  fun notasDeVersionLargasSePreservanYSeExpandendenDentroDelDialogo() {
    val tailMarker = "FINAL DEL REGISTRO DE CAMBIOS VISIBLE"
    val longBody = buildString {
      appendLine("### Añadido")
      repeat(10) { idx -> appendLine("- Mejora importante número ${idx + 1}: mayor claridad, estabilidad y respuesta táctil en toda la app.") }
      appendLine("- Cierre verificable: $tailMarker")
    }
    val json =
      """
      {
        "tag_name": "v2.7.0",
        "name": "NextScan v2.7.0",
        "author": { "login": "sthanfv" },
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v2.7.0",
        "draft": false,
        "prerelease": false,
        "body": ${org.json.JSONObject.quote(longBody)}
      }
      """.trimIndent()

    val res = SecureAppUpdateChecker.parseLatestReleaseResponse("2.6.2", json) as AppUpdateCheckResult.UpdateAvailable
    assertTrue(res.releaseNotesSummary.endsWith("…"))
    assertFalse(res.releaseNotesSummary.contains(tailMarker))
    assertTrue(res.fullReleaseNotes.contains(tailMarker))
    assertTrue(res.fullReleaseNotes.contains("\n"))

    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        Box(modifier = Modifier.width(360.dp)) {
          AppUpdateCheckDialog(onDismiss = {}, overrideResult = res)
        }
      }
    }

    composeRule.onNodeWithTag("btn_expandir_notas_version").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("texto_notas_actualizacion", useUnmergedTree = true).assertExists()
    assertTrue(
      composeRule.onNodeWithTag("texto_notas_actualizacion", useUnmergedTree = true)
        .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text]
        .joinToString("") { it.text }.contains(tailMarker),
    )
  }
}
