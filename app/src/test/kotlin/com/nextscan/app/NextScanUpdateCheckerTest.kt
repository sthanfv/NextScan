package com.nextscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
 * Pruebas reales de seguridad y comportamiento del verificador manual de actualizaciones
 * (`SecureAppUpdateChecker`) y del diálogo Material 3 (`AppUpdateCheckDialog`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NextScanUpdateCheckerTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun parseaYComparaSemVerCorrectamente() {
    assertEquals(Triple(2, 1, 0), SecureAppUpdateChecker.parseSemVer("v2.1.0"))
    assertEquals(Triple(2, 1, 0), SecureAppUpdateChecker.parseSemVer("2.1.0"))
    assertNull(SecureAppUpdateChecker.parseSemVer("2.1"))
    assertNull(SecureAppUpdateChecker.parseSemVer("2.1.0-beta.1"))
    assertNull(SecureAppUpdateChecker.parseSemVer("malformado"))

    assertTrue(SecureAppUpdateChecker.compareSemVer(Triple(2, 0, 2), Triple(2, 1, 0)) < 0)
    assertTrue(SecureAppUpdateChecker.compareSemVer(Triple(2, 0, 2), Triple(2, 0, 3)) < 0)
    assertEquals(0, SecureAppUpdateChecker.compareSemVer(Triple(2, 1, 0), Triple(2, 1, 0)))
    assertTrue(SecureAppUpdateChecker.compareSemVer(Triple(2, 1, 0), Triple(2, 0, 9)) > 0)
  }

  @Test
  fun detectaNuevaVersionYSanitizaNotasYUrlOficial() {
    val json =
      """
      {
        "tag_name": "v2.2.0",
        "name": "NextScan v2.2.0",
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v2.2.0",
        "draft": false,
        "prerelease": false,
        "body": "### Novedades\n- Mejor velocidad en **escaneo** y `OCR`."
      }
      """.trimIndent()

    val res = SecureAppUpdateChecker.parseLatestReleaseResponse("2.1.0", json)
    assertTrue(res is AppUpdateCheckResult.UpdateAvailable)
    val avail = res as AppUpdateCheckResult.UpdateAvailable
    assertEquals("2.1.0", avail.currentVersion)
    assertEquals("2.2.0", avail.latestVersion)
    assertEquals("https://github.com/sthanfv/NextScan/releases/tag/v2.2.0", avail.releaseUrl)
    assertFalse(avail.releaseNotesSummary.contains("###"))
    assertFalse(avail.releaseNotesSummary.contains("**"))
  }

  @Test
  fun rechazaUrlMaliciosaReemplazandolaPorEnlaceOficial() {
    val json =
      """
      {
        "tag_name": "v2.2.0",
        "name": "NextScan v2.2.0",
        "html_url": "https://evil.example.com/fake-apk",
        "draft": false,
        "prerelease": false,
        "body": "Prueba"
      }
      """.trimIndent()

    val res = SecureAppUpdateChecker.parseLatestReleaseResponse("2.1.0", json) as AppUpdateCheckResult.UpdateAvailable
    assertEquals("https://github.com/sthanfv/NextScan/releases/tag/v2.2.0", res.releaseUrl)
    assertFalse(SecureAppUpdateChecker.isAllowedReleaseUrl("https://evil.example.com/fake-apk"))
    assertFalse(SecureAppUpdateChecker.isAllowedReleaseUrl("http://github.com/sthanfv/NextScan/releases/tag/v2.2.0"))
    assertTrue(SecureAppUpdateChecker.isAllowedReleaseUrl("https://github.com/sthanfv/NextScan/releases/tag/v2.2.0"))
  }

  @Test
  fun ignoraBorradoresYPrereleasesYReportaAlDia() {
    val preJson =
      """
      {
        "tag_name": "v3.0.0",
        "draft": false,
        "prerelease": true,
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v3.0.0"
      }
      """.trimIndent()
    val resPre = SecureAppUpdateChecker.parseLatestReleaseResponse("2.1.0", preJson)
    assertTrue(resPre is AppUpdateCheckResult.UpToDate)

    val sameJson =
      """
      {
        "tag_name": "v2.1.0",
        "draft": false,
        "prerelease": false,
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v2.1.0"
      }
      """.trimIndent()
    val resSame = SecureAppUpdateChecker.parseLatestReleaseResponse("2.1.0", sameJson)
    assertTrue(resSame is AppUpdateCheckResult.UpToDate)
  }

  @Test
  fun rechazaJsonCorruptoYRespuestaSobredimensionada() {
    assertTrue(SecureAppUpdateChecker.parseLatestReleaseResponse("2.1.0", "{no-json") is AppUpdateCheckResult.Error)
    val huge = "a".repeat(140 * 1024)
    assertTrue(SecureAppUpdateChecker.parseLatestReleaseResponse("2.1.0", huge) is AppUpdateCheckResult.Error)
  }

  @Test
  fun dialogoDeActualizacionMuestraComparacionYObjetivosAccesiblesEn360Dp() {
    val mockUpdate =
      AppUpdateCheckResult.UpdateAvailable(
        currentVersion = "2.1.0",
        latestVersion = "2.2.0",
        releaseUrl = "https://github.com/sthanfv/NextScan/releases/tag/v2.2.0",
        releaseTitle = "NextScan v2.2.0",
        releaseNotesSummary = "Mejoras de estabilidad y lectura.",
      )
    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        Box(modifier = Modifier.width(360.dp)) {
          AppUpdateCheckDialog(onDismiss = {}, overrideResult = mockUpdate)
        }
      }
    }

    composeRule.onNodeWithText("Nueva versión disponible: v2.2.0").assertIsDisplayed()
    composeRule.onNodeWithText("Versión instalada: v2.1.0").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_descargar_actualizacion_github").assertIsDisplayed()
    val h = composeRule.onNodeWithTag("btn_descargar_actualizacion_github").fetchSemanticsNode().boundsInRoot.height
    assertTrue("El botón debe tener >= 48 dp ($h px)", h >= 48f)
  }
}
