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
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.ComposerCanvaTextEditorOverlay
import com.nextscan.app.ui.components.DirectPageStudioDialog
import com.nextscan.app.ui.components.PageComposerUnifiedBottomDock
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas de regresión `v2.7.0`:
 * 1. El estudio de hojas se monta como superficie real en la `Activity` (sin ventana `Dialog`)
 *    y responde en cascada a `BackHandler` cerrando primero el editor de texto y luego el estudio.
 * 2. `ComposerCanvaTextEditorOverlay` usa una tarjeta translúcida que no cubre toda la pantalla.
 * 3. `ComposerFragmentQuickBar` incluye selector rápido de color (`≥ 48 dp`) por fragmento
 *    con exportación vectorial PDF real.
 * 4. El dock inferior se mantiene limpio sin selección y muestra controles contextuales al tocar una capa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanStudioSurfaceAndCanvaUxV270Test {

  @get:Rule
  val composeRule = createAndroidComposeRule<ComponentActivity>()

  private fun createSampleDoc(): PdfDocumentEntry {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val pdfFile = File(ctx.cacheDir, "studio_surface_v270.pdf").apply {
      val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
      val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
      bmp.recycle()
      writeBytes(LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpg)).getOrThrow())
    }
    return PdfDocumentEntry("studio_surface_v270.pdf", "Demo v2.7", pdfFile.absolutePath, 1, pdfFile.length(), 1_000L)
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
          document = doc,
          initialPage1Based = 1,
          thumbnailLoader = PdfThumbnailLoader(),
          fontCatalog = catalog,
          fontGateway = gateway,
          isNewBlankDocument = true,
          onDismiss = { dismissed++ },
          onConfirm = {},
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("superficie_estudio_hoja").assertIsDisplayed()

    // Agregar texto abre la tarjeta de edición; el primer Back cierra la edición, no el estudio
    composeRule.onNodeWithTag("btn_composer_add_text").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("editor_texto_canva").assertIsDisplayed()

    composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("editor_texto_canva").assertDoesNotExist()
    assertEquals("El primer Back no debe cerrar el estudio completo", 0, dismissed)

    // El segundo Back sí cierra la superficie del estudio
    composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
    composeRule.waitForIdle()
    assertEquals("El segundo Back debe cerrar el estudio de hojas", 1, dismissed)
  }

  @Test
  fun tarjetaCanvaEsCompactaNoOpacaYAplicaColorRapidoSoloAlFragmento() {
    val text = "Texto base con ALERTA destacada."
    val start = text.indexOf("ALERTA")
    val end = start + "ALERTA".length
    var layer by mutableStateOf(
      PageComposerLayer.TextBox(
        id = "capa_color_v270",
        xNorm = 0.08f,
        yNorm = 0.14f,
        widthNorm = 0.80f,
        heightNorm = 0.12f,
        text = text,
        fontSizePt = 13f,
        textRgb = 0x111114,
      ),
    )

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          ComposerCanvaTextEditorOverlay(
            layer = layer,
            resolveTextFont = { FontFamily.SansSerif },
            inlineSelection = TextRange(start, end),
            onTextChange = { layer = layer.copy(text = it) },
            onSelectionChange = {},
            onExtractSelectionToBox = {},
            onDoneEditing = {},
            onUpdateLayerStyle = { fn -> layer = fn(layer) },
          )
        }
      }
    }
    composeRule.waitForIdle()

    val scrimBounds = composeRule.onNodeWithTag("scrim_editor_texto_canva").assertIsDisplayed().getUnclippedBoundsInRoot()
    val cardBounds = composeRule.onNodeWithTag("editor_texto_canva").assertIsDisplayed().getUnclippedBoundsInRoot()
    assertTrue(
      "La tarjeta debe ser compacta y dejar ver la hoja detrás (card=${cardBounds.height}, scrim=${scrimBounds.height})",
      cardBounds.height.value < scrimBounds.height.value * 0.78f,
    )

    composeRule.onNodeWithTag("btn_quick_frag_color")
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_quick_frag_color").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("fila_colores_fragmento_canva").assertIsDisplayed()

    val swatchTags =
      listOf(
        "btn_quick_frag_ink_111114",
        "btn_quick_frag_ink_1e3a8a",
        "btn_quick_frag_ink_0a84ff",
        "btn_quick_frag_ink_d92d20",
        "btn_quick_frag_ink_15803d",
        "btn_quick_frag_ink_6d28d9",
      )
    swatchTags.forEach { tag ->
      composeRule.onNodeWithTag(tag).assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    composeRule.onNodeWithTag("btn_quick_frag_ink_d92d20").performClick()
    composeRule.waitForIdle()

    assertEquals("El color base del párrafo no debe cambiar", 0x111114, layer.textRgb)
    assertEquals(1, layer.richSpans.size)
    assertEquals(start, layer.richSpans.single().start)
    assertEquals(end, layer.richSpans.single().end)
    assertEquals(0xD92D20, layer.richSpans.single().textRgb)

    val pdf =
      LocalPdfVectorWriter.assemblePages(
        listOf(LocalPdfVectorWriter.VectorPageSpec(595f, 842f, null, listOf(layer))),
      )
    val stream = extractPdfStreamsText(pdf)
    assertTrue("El PDF vectorial debe emitir el color rojo 0.851 0.176 0.125 rg", stream.contains("0.851 0.176 0.125 rg"))
  }

  @Test
  fun dockInferiorEsLimpioSinSeleccionYContextualConCapaSeleccionada() {
    val sampleTextLayer =
      PageComposerLayer.TextBox(
        id = "texto_ctx_1",
        xNorm = 0.10f,
        yNorm = 0.20f,
        widthNorm = 0.60f,
        heightNorm = 0.08f,
        text = "Nota editable",
      )
    var selected by mutableStateOf<PageComposerLayer?>(null)
    var duplicates = 0
    var deletes = 0
    var positions = 0

    composeRule.setContent {
      NextScanTheme {
        PageComposerUnifiedBottomDock(
          selectedTextLayer = sampleTextLayer,
          selectedLayer = selected,
          canAddBlankPage = true,
          onAddText = {},
          onAddImage = {},
          onAddSignature = {},
          onAddShapeOrStamp = {},
          onAddHighlight = {},
          onAddBlankPage = {},
          onOpenTextBubble = {},
          onOpenStylePanel = {},
          layerCount = 1,
          onOpenLayersDrawer = {},
          floatingActions =
            ComposerFloatingActions(
              onDuplicate = { duplicates++ },
              onDelete = { deletes++ },
              onOpenPosition = { positions++ },
            ),
          onClearSelection = { selected = null },
        )
      }
    }
    composeRule.waitForIdle()

    // Sin selección activa no se muestran acciones contextuales ni botón Listo
    composeRule.onNodeWithTag("grupo_contextual_seleccion_dock").assertDoesNotExist()
    composeRule.onNodeWithTag("btn_dock_ctx_listo").assertDoesNotExist()
    composeRule.onNodeWithTag("btn_composer_add_text").assertIsDisplayed().assertHeightIsAtLeast(48.dp)

    // Al seleccionar una capa aparecen los botones contextuales >= 48 dp y responden al toque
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
