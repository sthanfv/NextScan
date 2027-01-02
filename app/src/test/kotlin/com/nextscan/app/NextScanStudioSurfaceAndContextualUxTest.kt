package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.ComposerFocusedTextCard
import com.nextscan.app.ui.components.DirectPageStudioDialog
import com.nextscan.app.ui.components.FLOATING_PILL_BG_COLOR
import com.nextscan.app.ui.components.FLOATING_PILL_CONTENT_COLOR
import com.nextscan.app.ui.components.LiveOpticalHint
import com.nextscan.app.ui.components.PageComposerUnifiedBottomDock
import com.nextscan.app.ui.components.evaluateLiveLumaCondition
import com.nextscan.app.ui.theme.NextScanGlassPalette
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas de regresión `v2.7.0` / `v2.7.1`:
 * 1. Estudio de hojas en superficie real de la `Activity` (sin `Dialog`) con `BackHandler` en cascada.
 * 2. Tarjeta de edición directa compacta y translúcida + color rápido por fragmento (`≥ 48 dp`).
 * 3. Cápsula flotante con contraste garantizado `≥ 11:1` sobre papel blanco y negro y botón «Editar».
 * 4. Inspección digital única (`inspectDigitalPageOnce`) y detector óptico en vivo (`LOW_LIGHT`/`GLARE_HOTSPOT`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanStudioSurfaceAndContextualUxTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<ComponentActivity>()

  private fun createSampleDoc(inVault: Boolean = false): PdfDocumentEntry {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val dir = if (inVault) File(ctx.filesDir, "documents").apply { mkdirs() } else ctx.cacheDir
    val pdfFile = File(dir, "studio_surface_v271.pdf").apply {
      val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
      val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
      bmp.recycle()
      writeBytes(LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpg)).getOrThrow())
    }
    return PdfDocumentEntry("studio_surface_v271.pdf", "Demo v2.7.1", pdfFile.absolutePath, 1, pdfFile.length(), 1_000L)
  }

  @Test
  fun estudioDeHojasNoUsaDialogYCierraEnCascadaConBackHandler() {
    val srcFile = File("src/main/kotlin/com/nextscan/app/ui/components/DirectPageStudioDialog.kt")
    assertTrue("Debe existir DirectPageStudioDialog.kt", srcFile.exists())
    val source = srcFile.readText()
    assertFalse("No debe importar androidx.compose.ui.window.Dialog", source.contains("import androidx.compose.ui.window.Dialog"))
    assertFalse("No debe invocar Dialog(...)", Regex("""\bDialog\(""").containsMatchIn(source))
    assertTrue("Debe registrar BackHandler real", source.contains("BackHandler("))

    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val doc = createSampleDoc()
    val catalog = PdfFontCatalogManager(ctx)
    val gateway = SecureGoogleFontGateway(catalog)
    var dismissed = 0

    composeRule.setContent {
      NextScanTheme {
        DirectPageStudioDialog(
          document = doc, initialPage1Based = 1, thumbnailLoader = PdfThumbnailLoader(),
          fontCatalog = catalog, fontGateway = gateway, isNewBlankDocument = true,
          onDismiss = { dismissed++ }, onConfirm = {},
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("superficie_estudio_hoja").assertIsDisplayed()

    composeRule.onNodeWithTag("btn_composer_add_text").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("editor_texto_directo").assertIsDisplayed()

    composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("editor_texto_directo").assertDoesNotExist()
    assertEquals("El primer Back no debe cerrar el estudio completo", 0, dismissed)

    composeRule.onNodeWithTag("capsula_flotante_capa").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_pill_editar").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("btn_pill_editar").assert(hasText("Editar"))

    composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
    composeRule.waitUntil(timeoutMillis = 5_000L) { dismissed == 1 }
    assertEquals("El segundo Back debe cerrar el estudio de hojas", 1, dismissed)
  }

  @Test
  fun tarjetaEdicionEsCompactaYAplicaColorRapidoSoloAlFragmento() {
    val text = "Texto base con ALERTA destacada."
    val start = text.indexOf("ALERTA")
    val end = start + "ALERTA".length
    var layer by mutableStateOf(
      PageComposerLayer.TextBox(
        id = "capa_color_v271", xNorm = 0.08f, yNorm = 0.14f, widthNorm = 0.80f, heightNorm = 0.12f,
        text = text, fontSizePt = 13f, textRgb = 0x111114,
      ),
    )

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          ComposerFocusedTextCard(
            layer = layer, resolveTextFont = { FontFamily.SansSerif }, inlineSelection = TextRange(start, end),
            onTextChange = { layer = layer.copy(text = it) }, onSelectionChange = {},
            onExtractSelectionToBox = {}, onDoneEditing = {}, onUpdateLayerStyle = { fn -> layer = fn(layer) },
          )
        }
      }
    }
    composeRule.waitForIdle()

    val scrimBounds = composeRule.onNodeWithTag("scrim_editor_texto_directo").assertIsDisplayed().getUnclippedBoundsInRoot()
    val cardBounds = composeRule.onNodeWithTag("editor_texto_directo").assertIsDisplayed().getUnclippedBoundsInRoot()
    assertTrue(
      "La tarjeta debe ser compacta (card=${cardBounds.height}, scrim=${scrimBounds.height})",
      cardBounds.height.value < scrimBounds.height.value * 0.78f,
    )

    composeRule.onNodeWithTag("btn_quick_frag_color").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_quick_frag_color").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("fila_colores_fragmento_texto").assertIsDisplayed()

    listOf(
      "btn_quick_frag_ink_111114", "btn_quick_frag_ink_1e3a8a", "btn_quick_frag_ink_0a84ff",
      "btn_quick_frag_ink_d92d20", "btn_quick_frag_ink_15803d", "btn_quick_frag_ink_6d28d9",
    ).forEach { tag ->
      composeRule.onNodeWithTag(tag).assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    composeRule.onNodeWithTag("btn_quick_frag_ink_d92d20").performClick()
    composeRule.waitForIdle()

    assertEquals("El color base del párrafo no debe cambiar", 0x111114, layer.textRgb)
    assertEquals(1, layer.richSpans.size)
    assertEquals(0xD92D20, layer.richSpans.single().textRgb)

    val pdf = LocalPdfVectorWriter.assemblePages(listOf(LocalPdfVectorWriter.VectorPageSpec(595f, 842f, null, listOf(layer))))
    assertTrue("Debe emitir el color rojo 0.851 0.176 0.125 rg", extractPdfStreamsText(pdf).contains("0.851 0.176 0.125 rg"))
  }

  @Test
  fun capsulaFlotanteCumpleContraste11A1YDockEsContextual() {
    val overWhite = NextScanGlassPalette.compositeOver(FLOATING_PILL_BG_COLOR, Color.White)
    val overBlack = NextScanGlassPalette.compositeOver(FLOATING_PILL_BG_COLOR, Color.Black)
    assertTrue("Contraste sobre blanco >= 11:1", NextScanGlassPalette.contrastRatio(FLOATING_PILL_CONTENT_COLOR, overWhite) >= 11.0)
    assertTrue("Contraste sobre negro >= 11:1", NextScanGlassPalette.contrastRatio(FLOATING_PILL_CONTENT_COLOR, overBlack) >= 11.0)

    val sampleTextLayer =
      PageComposerLayer.TextBox(id = "texto_ctx_1", xNorm = 0.10f, yNorm = 0.20f, widthNorm = 0.60f, heightNorm = 0.08f, text = "Nota editable")
    var selected by mutableStateOf<PageComposerLayer?>(null)
    var duplicates = 0
    var deletes = 0
    var positions = 0

    composeRule.setContent {
      NextScanTheme {
        PageComposerUnifiedBottomDock(
          selectedTextLayer = sampleTextLayer, selectedLayer = selected, canAddBlankPage = true,
          onAddText = {}, onAddImage = {}, onAddSignature = {}, onAddShapeOrStamp = {}, onAddHighlight = {},
          onAddBlankPage = {}, onOpenTextBubble = {}, onOpenStylePanel = {}, layerCount = 1, onOpenLayersDrawer = {},
          floatingActions = ComposerFloatingActions(onDuplicate = { duplicates++ }, onDelete = { deletes++ }, onOpenPosition = { positions++ }),
          onClearSelection = { selected = null },
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("grupo_contextual_seleccion_dock").assertDoesNotExist()

    selected = sampleTextLayer
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("grupo_contextual_seleccion_dock").assertIsDisplayed()
    listOf("btn_dock_ctx_posicion", "btn_dock_ctx_duplicar", "btn_dock_ctx_borrar", "btn_dock_ctx_listo").forEach { tag ->
      composeRule.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }
    composeRule.onNodeWithTag("btn_dock_ctx_posicion").performClick()
    composeRule.onNodeWithTag("btn_dock_ctx_duplicar").performClick()
    composeRule.onNodeWithTag("btn_dock_ctx_borrar").performClick()
    assertEquals(1, positions)
    assertEquals(1, duplicates)
    assertEquals(1, deletes)

    composeRule.onNodeWithTag("btn_dock_ctx_listo").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("grupo_contextual_seleccion_dock").assertDoesNotExist()
  }

  @Test
  fun avisoOpticoEnVivoEInspeccionDigitalUnicaFuncionanCorrectamente() = runBlocking {
    val w = 240
    val h = 240
    val dark = ByteArray(w * h) { 28 }
    assertEquals(LiveOpticalHint.LOW_LIGHT, evaluateLiveLumaCondition(dark, w, h, torchEnabled = false))
    assertEquals(LiveOpticalHint.CLEAR, evaluateLiveLumaCondition(dark, w, h, torchEnabled = true))

    val glare = ByteArray(w * h) { 120.toByte() }
    for (y in 80 until 130) {
      for (x in 80 until 150) {
        glare[y * w + x] = 252.toByte()
      }
    }
    assertEquals(LiveOpticalHint.GLARE_HOTSPOT, evaluateLiveLumaCondition(glare, w, h, torchEnabled = false))
    val normal = ByteArray(w * h) { 185.toByte() }
    assertEquals(LiveOpticalHint.CLEAR, evaluateLiveLumaCondition(normal, w, h, torchEnabled = false))

    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val vaultDoc = createSampleDoc(inVault = true)
    val analyzer = PageLayoutAnalyzer(ctx, AndroidLocalFallbackEngine(ctx.cacheDir))
    val result = analyzer.inspectDigitalPageOnce(vaultDoc.filePath, 1)
    assertTrue("Debe marcar inspectedDigital = true tras una sola lectura", result.inspectedDigital)
  }

  private fun extractPdfStreamsText(pdfBytes: ByteArray): String {
    val latin = String(pdfBytes, Charsets.ISO_8859_1)
    val sb = StringBuilder(latin)
    var pos = 0
    while (true) {
      val sIdx = latin.indexOf("stream\n", pos)
      if (sIdx < 0) break
      val dataStart = sIdx + "stream\n".length
      val eIdx = latin.indexOf("\nendstream", dataStart)
      if (eIdx < 0) break
      val raw = pdfBytes.copyOfRange(dataStart, eIdx)
      runCatching {
        val inflater = Inflater()
        try {
          inflater.setInput(raw)
          val out = ByteArrayOutputStream()
          val buf = ByteArray(1024)
          while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
          }
          sb.append('\n').append(String(out.toByteArray(), Charsets.ISO_8859_1))
        } finally {
          inflater.end()
        }
      }
      pos = eIdx + "\nendstream".length
    }
    return sb.toString()
  }
}
