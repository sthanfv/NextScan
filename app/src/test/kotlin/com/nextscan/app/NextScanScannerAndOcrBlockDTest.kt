package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.SobelEdgeDetector
import com.nextscan.app.data.ocr.OcrLanguageManager
import com.nextscan.app.data.ocr.SecureOcrLanguageGateway
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.OcrLanguagePack
import com.nextscan.app.ui.components.OcrLanguagesManagerSheet
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.provideNextScanStrings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite real del **Bloque D: Escáner más inteligente y descarga OCR en 1 toque**:
 * - Detección de bordes en mesas claras con bajo contraste (`SobelEdgeDetector`).
 * - Seguridad *fail-closed* de `SecureOcrLanguageGateway` (URLs, redirecciones y validación binaria).
 * - UI de descarga OCR en 1 toque con progreso y filtrado de paquetes ya instalados (`360 dp`, EN).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanScannerAndOcrBlockDTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun validTessdataStub(sizeBytes: Int, entryCount: Int = 4): ByteArray {
    val buf = ByteArray(sizeBytes)
    ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN).putInt(entryCount)
    return buf
  }

  @Test
  fun sobelDetectaHojaBlancaSobreMesaClaraYDescartaMesaLisaSinHoja() {
    val w = 240
    val h = 180
    // Caso 1: hoja blanca (242) sobre mesa clara (218) — diferencia de solo 24 niveles
    val luma = ByteArray(w * h) { 218.toByte() }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    for (y in 0 until h) {
      for (x in 0 until w) {
        val inside = x in 42..196 && y in 24..154
        val v = if (inside) 242 else 218
        luma[y * w + x] = v.toByte()
        bmp.setPixel(x, y, Color.rgb(v, v, v))
      }
    }
    val quadLuma = SobelEdgeDetector.detectQuadLuma(luma, w, h)
    assertNotNull("Debe detectar una hoja blanca sobre una mesa clara en plano Y", quadLuma)
    assertTrue(SobelEdgeDetector.isStrictlyConvexQuad(quadLuma!!))
    assertTrue("topLeft.x=${quadLuma.topLeft.x}", quadLuma.topLeft.x in 0.08f..0.28f)
    assertTrue("bottomRight.x=${quadLuma.bottomRight.x}", quadLuma.bottomRight.x in 0.72f..0.92f)

    val quadBmp = SobelEdgeDetector.detectQuadBitmap(bmp)
    assertNotNull("Debe detectar una hoja blanca sobre una mesa clara en Bitmap", quadBmp)
    assertTrue(SobelEdgeDetector.isStrictlyConvexQuad(quadBmp!!))

    // Caso 2: mesa completamente lisa sin documento → null
    val flatLuma = ByteArray(w * h) { 218.toByte() }
    assertNull("En una superficie completamente lisa no debe inventar un recorte", SobelEdgeDetector.detectQuadLuma(flatLuma, w, h))
  }

  @Test
  fun pasarelaOcrAplicaValidacionFailClosedDeUrlsRedireccionesYPayload() {
    val mgr = OcrLanguageManager(context())
    val commit = SecureOcrLanguageGateway.PINNED_TESSDATA_COMMIT

    // URLs canónicas ancladas al commit inmutable vs rechazadas
    assertEquals(
      "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$commit/eng.traineddata",
      SecureOcrLanguageGateway.canonicalUrlForCode("eng"),
    )
    assertNull(SecureOcrLanguageGateway.canonicalUrlForCode("spa"))
    assertNull(SecureOcrLanguageGateway.canonicalUrlForCode("../etc"))
    assertNull(SecureOcrLanguageGateway.canonicalUrlForCode("xyz"))

    // Reglas estrictas de URL (rechaza rama móvil main, HTTP plano y query strings)
    assertTrue(
      SecureOcrLanguageGateway.isAllowedDownloadUrl(
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$commit/por.traineddata",
      ),
    )
    assertFalse(
      SecureOcrLanguageGateway.isAllowedDownloadUrl(
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/por.traineddata",
      ),
    )
    assertFalse(
      SecureOcrLanguageGateway.isAllowedDownloadUrl(
        "http://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$commit/por.traineddata",
      ),
    )
    assertFalse(SecureOcrLanguageGateway.isAllowedDownloadUrl("https://evil.example.com/por.traineddata"))
    assertFalse(
      SecureOcrLanguageGateway.isAllowedDownloadUrl(
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$commit/por.traineddata?x=1",
      ),
    )
    assertTrue(
      SecureOcrLanguageGateway.isAllowedDownloadUrl(
        "https://objects.githubusercontent.com/file/eng.traineddata",
        isRedirect = true,
      ),
    )
    assertFalse(SecureOcrLanguageGateway.isAllowedDownloadUrl("https://evil.example.com/eng.traineddata", isRedirect = true))

    // Validación de payload binario y huella SHA-256 exacta (fail-closed)
    assertTrue(SecureOcrLanguageGateway.validateDownloadedPayload("<html>404</html>".toByteArray(), mgr).isFailure)
    assertTrue(SecureOcrLanguageGateway.validateDownloadedPayload("{\"err\":true}".toByteArray(), mgr).isFailure)
    assertTrue(SecureOcrLanguageGateway.validateDownloadedPayload(validTessdataStub(1024), mgr).isFailure)
    assertTrue(SecureOcrLanguageGateway.validateDownloadedPayload(validTessdataStub(120 * 1024, entryCount = 0), mgr).isFailure)
    assertTrue(SecureOcrLanguageGateway.validateDownloadedPayload(validTessdataStub(120 * 1024, entryCount = 99), mgr).isFailure)

    val validPayload = validTessdataStub(120 * 1024, entryCount = 4)
    val expectedHash = SecureOcrLanguageGateway.computeSha256Hex(validPayload)
    assertTrue(
      SecureOcrLanguageGateway.validateDownloadedPayload(validPayload, mgr, expectedSha256 = expectedHash).isSuccess,
    )
    val tampered = validPayload.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
    assertTrue(
      "Cualquier byte alterado debe fallar la verificación SHA-256",
      SecureOcrLanguageGateway.validateDownloadedPayload(tampered, mgr, expectedSha256 = expectedHash).isFailure,
    )
    // Todos los idiomas del catálogo deben declarar SHA-256 hexadecimal de 64 caracteres
    val hex64 = Regex("^[0-9A-F]{64}$")
    SecureOcrLanguageGateway.OFFICIAL_CATALOG.forEach { option ->
      assertTrue("SHA-256 inválido para ${option.code}", hex64.matches(option.expectedSha256))
    }
  }

  @Test
  fun hojaOcrMuestraDescargaUnToqueProgresoYOcultaPaquetesInstalados() {
    val installed =
      listOf(
        OcrLanguagePack("spa", "Español (incluido)", isBundled = true, isActive = true, sizeBytes = 2_000_000L, displayNameEn = "Spanish (bundled)"),
        OcrLanguagePack("por", "Portugués (Português)", isBundled = false, isActive = false, sizeBytes = 1_900_000L, displayNameEn = "Portuguese"),
      )
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(AppLanguageOption.ENGLISH)) {
          OcrLanguagesManagerSheet(
            packs = installed,
            onTogglePack = {},
            onImportDictionary = {},
            onDeletePack = {},
            onDismiss = {},
            downloadingCode = "eng",
            downloadProgressPct = 62,
            onDownloadOfficialPack = {},
          )
        }
      }
    }

    composeRule.onNodeWithText("Download official packs (1 tap)").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("btn_descargar_ocr_eng").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("progreso_descarga_ocr_eng").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("62%").performScrollTo().assertIsDisplayed()
    // `por` ya está instalado, así que no debe aparecer como descargable
    composeRule.onNodeWithTag("btn_descargar_ocr_por").assertDoesNotExist()
  }
}
