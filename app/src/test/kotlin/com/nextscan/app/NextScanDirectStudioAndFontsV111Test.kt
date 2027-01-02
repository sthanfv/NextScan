package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.fonts.SfntFontValidator
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.ui.components.DirectPageStudioDialog
import com.nextscan.app.ui.components.ViewerTopGlassCapsule
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite integral `v1.11.0` («Estudio Directo sobre la Página, Motor Tipográfico y Pasarela Segura»):
 * 1. Validación binaria SFNT de las 4 familias métricas de fábrica y rechazo de binarios maliciosos.
 * 2. Blindaje bidireccional (ida y vuelta) de `SecureGoogleFontGateway` (lista blanca HTTPS, rechazo
 *    de dominios infiltrados en CSS, rechazo de binarios falsos y registro atómico verificado).
 * 3. Muestreo real de color de papel crema/escaneado y detección de renglones HOCR.
 * 4. Flujo UI Compose *Tap-to-Edit* en `360 dp`: corrector elástico puro sin texto, toque sobre
 *    renglón copiando fuente/tamaño/negrita y menú explícito de exportación JPG en el Visor HD.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class NextScanDirectStudioAndFontsV111Test {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun catalogoDeFabricaValidaLas4FamiliasMetricasYMapeaFuentesDeOficinaYExternas() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "fonts_cache").deleteRecursively()
    val catalog = PdfFontCatalogManager(ctx)

    // Todas las fuentes empaquetadas en assets/fonts/ deben pasar validación SFNT real
    PdfFontCatalogManager.BUNDLED_FONTS.forEach { desc ->
      val bytes = ctx.assets.open(desc.regularAssetPath!!).use { it.readBytes() }
      val validName = SfntFontValidator.validateStructure(bytes).getOrThrow()
      assertTrue("Fuente ${desc.id} debe tener nombre SFNT válido ($validName)", validName.length >= 2)
    }

    // Rechazo estricto de HTML, ejecutables y tablas truncadas
    assertTrue(SfntFontValidator.validateStructure("<html>404</html>".toByteArray()).isFailure)
    assertTrue(SfntFontValidator.validateStructure(ByteArray(512) { 0x4D }).isFailure)

    // Mapeo automático de fuentes estándar de PDFs legales/oficina
    val (timesMatch, timesMissing) = catalog.matchDetectedPdfFont("Times New Roman", "serif")
    assertEquals("tinos", timesMatch.id)
    assertNull(timesMissing)

    val (calibriMatch, calibriMissing) = catalog.matchDetectedPdfFont("Calibri", "sans")
    assertEquals("carlito", calibriMatch.id)
    assertNull(calibriMissing)

    // Fuente externa no instalada -> usa equivalente por clase y expone nombre seguro para descarga opcional
    val (extFallback, extMissing) = catalog.matchDetectedPdfFont("Montserrat", "sans")
    assertEquals("arimo", extFallback.id)
    assertEquals("Montserrat", extMissing)
  }

  @Test
  fun pasarelaGoogleFontsBloqueaAtaquesDeIdaYVueltaYRegistraFuenteVerificada() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "fonts_cache").deleteRecursively()
    val catalog = PdfFontCatalogManager(ctx)
    val realTinosBytes = ctx.assets.open("fonts/Tinos-Regular.ttf").use { it.readBytes() }

    // 1. Bloqueo de ida: inyección de parámetros, path traversal y hosts no autorizados
    assertTrue(SecureGoogleFontGateway.sanitizeQueryableFamilyName("Montserrat&evil=1").isFailure)
    assertTrue(SecureGoogleFontGateway.sanitizeQueryableFamilyName("../Lora").isFailure)
    assertTrue(SecureGoogleFontGateway.enforcePinnedHttpsUrl("http://fonts.googleapis.com/css2").isFailure)
    assertTrue(SecureGoogleFontGateway.enforcePinnedHttpsUrl("https://evil.example.com/font.ttf").isFailure)

    // 2. Bloqueo de vuelta: CSS que intenta redirigir la descarga a un dominio infiltrado
    val poisonedCssGateway =
      SecureGoogleFontGateway(catalog) { _, _, _ ->
        """@font-face { font-weight: 400; src: url(https://malicious.cdn.example/Lora.ttf); }""".toByteArray()
      }
    assertTrue(
      "Debe bloquear URLs en CSS fuera de fonts.gstatic.com",
      poisonedCssGateway.downloadAndVerifyFontFamily("Lora", "serif").isFailure,
    )

    // 3. Bloqueo de vuelta: dominio legítimo pero payload corrupto/ejecutable en vez de SFNT válido
    val corruptPayloadGateway =
      SecureGoogleFontGateway(catalog) { url, _, _ ->
        if (url.contains("googleapis.com")) {
          """@font-face { font-weight: 400; src: url(https://fonts.gstatic.com/s/lora/v35/0QI6MX1D_JOuGQbT0gvTJPa787weuxJBkqg.ttf); }""".toByteArray()
        } else {
          "MZ_FAKE_EXECUTABLE_PAYLOAD_NOT_A_TTF_FONT".repeat(20).toByteArray()
        }
      }
    assertTrue(
      "Debe rechazar bytes que no superen la validación binaria de tablas SFNT",
      corruptPayloadGateway.downloadAndVerifyFontFamily("Lora", "serif").isFailure,
    )

    // 4. Descarga legítima verificada de ida y vuelta
    val validGateway =
      SecureGoogleFontGateway(catalog) { url, _, _ ->
        if (url.contains("googleapis.com")) {
          """@font-face { font-weight: 400; src: url(https://fonts.gstatic.com/s/lora/v35/0QI6MX1D_JOuGQbT0gvTJPa787weuxJBkqg.ttf); }""".toByteArray()
        } else {
          realTinosBytes
        }
      }
    val installed = validGateway.downloadAndVerifyFontFamily("Lora", "serif").getOrThrow()
    assertEquals("Lora", installed.displayName)
    val (matchedAfterInstall, missingAfterInstall) = catalog.matchDetectedPdfFont("Lora", "serif")
    assertEquals(installed.id, matchedAfterInstall.id)
    assertNull("Tras instalar Lora ya no debe marcarse como faltante", missingAfterInstall)
  }

  @Test
  fun muestreoDePapelCremaYParserHocrDetectanTonoRealYRenglonesEscaneados() {
    val w = 600
    val h = 842
    val creamColor = AndroidColor.rgb(245, 241, 228)
    val inkColor = AndroidColor.rgb(24, 42, 98)
    val pixels = IntArray(w * h) { creamColor }
    for (y in 152..168) {
      for (x in 80..420) {
        if ((x + y) % 2 == 0) pixels[y * w + x] = inkColor
      }
    }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, w, 0, 0, w, h) }

    val sampledPaper = PageLayoutAnalyzer.samplePaperBackgroundRgb(bmp, 0.13f, 0.18f, 0.57f, 0.022f)
    assertEquals(245, (sampledPaper shr 16) and 0xFF)
    assertEquals(241, (sampledPaper shr 8) and 0xFF)
    assertEquals(228, sampledPaper and 0xFF)

    val hocr =
      """<div class='ocr_page'><p class='ocr_par'><span class='ocr_line' title='bbox 80 150 420 168; baseline 0 -4'><span class='ocrx_word'>Juzgado</span> <span class='ocrx_word'>Cuarto</span></span></p></div>"""
    val lines = PageLayoutAnalyzer.parseHocrLines(hocr, bmp)
    bmp.recycle()

    assertEquals(1, lines.size)
    assertEquals("Juzgado Cuarto", lines.first().text)
    assertTrue("Tamaño estimado (${lines.first().fontSizePt}) debe caer en rango de lectura normal", lines.first().fontSizePt in 10f..22f)
  }

  @Test
  fun estudioDirectoPermiteCorrectorPuroSinTextoYTapToEditCopiaFuenteTamanoYMenuVisorJpg() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val pdfFile = File(ctx.cacheDir, "studio_v111.pdf").apply {
      val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
      val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
      bmp.recycle()
      writeBytes(LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpg)).getOrThrow())
    }
    val doc = PdfDocumentEntry("studio_v111.pdf", "Tutela", pdfFile.absolutePath, 1, pdfFile.length(), 2000L)
    val catalog = PdfFontCatalogManager(ctx)
    val gateway = SecureGoogleFontGateway(catalog)

    // Motor simulado que devuelve un renglón detectado en fuente externa «Montserrat» 13.5 pt Negrita
    val fakeEngine: NativeScanEngine =
      object : NativeScanEngine by NextScanNativeBridge {
        override fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
          Result.success(
            listOf(
              DetectedPdfTextLine(
                xNorm = 0.12f,
                yNorm = 0.22f,
                widthNorm = 0.65f,
                heightNorm = 0.025f,
                fontSizePt = 13.5f,
                lineSpacingPt = 16.5f,
                charSpacingPt = 0.1f,
                wordSpacingPt = 0.2f,
                colorRgb = 0x182848,
                fontFamily = "Montserrat",
                familyClass = "sans",
                isBold = true,
                isItalic = false,
                text = "SECRETARÍA DE MOVILIDAD DE CÚCUTA",
              ),
            ),
          )
      }
    val analyzer = PageLayoutAnalyzer(ctx, fakeEngine)
    val confirmedSpecs = mutableListOf<PdfRichTextBoxSpec>()
    var exportedJpg = false

    // Confinar temporalmente el PDF en filesDir/documents para que PageLayoutAnalyzer lo inspeccione
    val vaultDir = File(ctx.filesDir, "documents").apply { mkdirs() }
    val confinedPdf = File(vaultDir, "studio_v111.pdf").apply { pdfFile.copyTo(this, overwrite = true) }
    val confinedDoc = doc.copy(filePath = confinedPdf.absolutePath)

    composeRule.setContent {
      var showStudio by remember { mutableStateOf(true) }
      NextScanTheme(darkTheme = true) {
        ViewerTopGlassCapsule(
          title = "Tutela",
          currentPage1Based = 1,
          totalPages = 1,
          zoom = 1f,
          onResetZoom = {},
          onOpenEditor = {},
          onShare = {},
          onPrint = {},
          onDismiss = {},
          onExportCurrentPageJpg = { exportedJpg = true },
        )
        if (showStudio) {
          DirectPageStudioDialog(
            document = confinedDoc,
            initialPage1Based = 1,
            thumbnailLoader = PdfThumbnailLoader(),
            fontCatalog = catalog,
            fontGateway = gateway,
            layoutAnalyzer = analyzer,
            onDismiss = { showStudio = false },
            onConfirm = { confirmedSpecs += it },
          )
        }
      }
    }
    composeRule.waitForIdle()

    // 1. La hoja inicia limpia (sin parche corrector automático); al agregar texto vacío con corrector activo,
    //    aparece la manija y el botón DEBE habilitarse para tapar una línea sin escribir
    composeRule.onNodeWithTag("manija_estirar_corrector").assertDoesNotExist()
    composeRule.mainClock.autoAdvance = false
    composeRule.onNodeWithTag("btn_composer_add_text").performClick()
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.onNodeWithTag("btn_listo_inline_texto").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.mainClock.autoAdvance = true
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("manija_estirar_corrector").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_aplicar_texto_pdf").assertIsEnabled().performClick()
    composeRule.waitForIdle()
    assertEquals(1, confirmedSpecs.size)
    assertTrue("Debe permitir aplicar solo parche corrector sin texto", confirmedSpecs[0].text.isEmpty() && confirmedSpecs[0].coverBackground)

    // 2. Tocar el renglón detectado copia su texto, tamaño 13.5 pt, negrita y detecta fuente externa Montserrat
    composeRule.onNodeWithTag("linea_detectada_0").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_descargar_fuente_detectada").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_aplicar_texto_pdf").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000L) { confirmedSpecs.size >= 2 }

    assertEquals(2, confirmedSpecs.size)
    val tappedSpec = confirmedSpecs[1]
    assertEquals("SECRETARÍA DE MOVILIDAD DE CÚCUTA", tappedSpec.text)
    assertEquals(13.5f, tappedSpec.fontSizePt, 0.05f)
    assertTrue(tappedSpec.isBold)
    assertNotNull("Debe adjuntar bytes TTF verificados de fábrica para el texto", tappedSpec.customTtfBytes)

    // 3. Cerrar la superficie real del estudio antes de verificar el menú del visor subyacente
    composeRule.onNodeWithTag("btn_cerrar_estudio_compositor").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_btn_mas").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_menu_guardar_jpg").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertTrue("Debe ejecutar la exportación JPG desde el menú etiquetado", exportedJpg)
  }
}
