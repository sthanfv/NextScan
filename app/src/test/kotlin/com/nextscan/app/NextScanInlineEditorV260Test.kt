package com.nextscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.components.ComposerCanvaTextEditorOverlay
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.computeInlineFocusCamera
import com.nextscan.app.ui.theme.NextScanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias y de interfaz Compose para la edición directa WYSIWYG en la hoja,
 * barra adaptativa acoplada al teclado, cámara de enfoque automático y cabecera adaptativa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class NextScanInlineEditorV260Test {

  @get:Rule
  val composeRule = createComposeRule()

  private val sampleFont =
    EditorFontDescriptor(
      id = "sans_arimo",
      displayName = "Arimo (Arial)",
      metricEquivalentEs = "Equivalente a Arial",
      familyClass = "sans",
      isBundled = true,
    )

  @Test
  fun barraInlineMuestraControlesYAreasTactilesDe48DpEnPantallaEstrecha() {
    var layer by mutableStateOf(
      PageComposerLayer.TextBox(
        text = "Texto de prueba en hoja",
        fontSizePt = 12f,
        xNorm = 0.08f,
        yNorm = 0.20f,
        widthNorm = 0.84f,
        heightNorm = 0.14f,
      ),
    )
    var doneClicked = false

    composeRule.setContent {
      NextScanTheme {
        ComposerInlineFormatBar(
          layer = layer,
          availableFonts = listOf(sampleFont),
          selectedFont = sampleFont,
          detectedInkRgb = 0x111114,
          useSampledPaper = true,
          canSplitIntoPages = true,
          onSelectFont = {},
          onOpenAddFontDialog = {},
          onUpdateTextBox = { _, transform -> layer = transform(layer) },
          onToggleUseSampledPaper = {},
          onSplitIntoPages = {},
          onDoneEditing = { doneClicked = true },
        )
      }
    }

    composeRule.onNodeWithTag("barra_formato_inline").assertIsDisplayed()
    val justifyBtn = composeRule.onNodeWithTag("btn_burbuja_align_justify")
    justifyBtn.performScrollTo().assertHeightIsAtLeast(48.dp)
    composeRule.waitForIdle()
    justifyBtn.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    val boldBtn = composeRule.onNodeWithTag("btn_burbuja_negrita")
    boldBtn.performScrollTo().assertHeightIsAtLeast(48.dp)
    composeRule.waitForIdle()
    boldBtn.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    val sizeChip = composeRule.onNodeWithTag("btn_inline_tamano")
    sizeChip.performScrollTo().assertHeightIsAtLeast(48.dp)
    sizeChip.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    composeRule.mainClock.advanceTimeBy(500L)
    composeRule.waitForIdle()
    val sliderNode = composeRule.onNodeWithTag("slider_inline_tamano")
    val sliderBounds = sliderNode.fetchSemanticsNode().boundsInRoot
    assertTrue("slider_inline_tamano debe tener altura visible (bounds=$sliderBounds)", sliderBounds.height > 10f)
    composeRule.onNodeWithTag("btn_inline_tamano_mas")
      .assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_listo_inline_texto")
      .assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    composeRule.waitForIdle()

    assertEquals(ComposerTextAlignment.JUSTIFY, layer.alignment)
    assertTrue(layer.isBold)
    assertTrue("El botón + debe aumentar el tamaño de fuente (actual=${layer.fontSizePt})", layer.fontSizePt > 12f)
    assertTrue(doneClicked)
  }

  @Test
  fun barraInlineMuestraChipDeDivisionCuandoTextoDesbordaHoja() {
    val longText = List(160) { "Línea legal número ${it + 1} con contenido extenso para desbordar la hoja." }.joinToString("\n")
    val layer =
      PageComposerLayer.TextBox(
        text = longText,
        fontSizePt = 12f,
        xNorm = 0.08f,
        yNorm = 0.25f,
        widthNorm = 0.84f,
        heightNorm = 0.45f,
      )
    var splitPages = 0

    composeRule.setContent {
      NextScanTheme {
        ComposerInlineFormatBar(
          layer = layer,
          availableFonts = listOf(sampleFont),
          selectedFont = sampleFont,
          detectedInkRgb = 0x111114,
          useSampledPaper = true,
          canSplitIntoPages = true,
          onSelectFont = {},
          onOpenAddFontDialog = {},
          onUpdateTextBox = { _, _ -> },
          onToggleUseSampledPaper = {},
          onSplitIntoPages = { splitPages = it.chunks.size },
          onDoneEditing = {},
        )
      }
    }

    val splitNode = composeRule.onNodeWithTag("btn_inline_dividir_hojas")
    val bounds = splitNode.performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    splitNode.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("Debe proponer al menos 2 hojas al desbordar (actual=$splitPages, bounds=$bounds)", splitPages >= 2)
  }

  @Test
  fun camaraInlineAcercaYLlevaElCursorSobreElTecladoSinSalirseDelLienzo() {
    val layer =
      PageComposerLayer.TextBox(
        text = "Párrafo largo",
        fontSizePt = 11f,
        xNorm = 0.1f,
        yNorm = 0.72f,
        widthNorm = 0.8f,
        heightNorm = 0.16f,
      )
    val viewport = IntSize(width = 1080, height = 900)
    val fitted = Rect(left = 180f, top = 20f, right = 900f, bottom = 880f)

    val cam = computeInlineFocusCamera(layer, fitted, viewport, cursorLocalCenterY = 90f, currentZoom = 1f)
    val maxPanX = viewport.width * (cam.zoom - 1f) * 0.5f
    val maxPanY = viewport.height * (cam.zoom - 1f) * 0.5f

    assertTrue("Debe acercar al editar texto pequeño (<= 13.5 pt)", cam.zoom > 1.25f)
    assertTrue("panX debe mantenerse dentro del borde", cam.panX in -maxPanX..maxPanX)
    assertTrue("panY debe mantenerse dentro del borde", cam.panY in -maxPanY..maxPanY)
  }

  @Test
  fun nodoTextoEntraEnModoCursorEnVivoYEmiteCambiosSinDialogo() {
    var updatedText = ""
    var box by mutableStateOf(
      PageComposerLayer.TextBox(
        text = "",
        fontSizePt = 12f,
        xNorm = 0.1f,
        yNorm = 0.2f,
        widthNorm = 0.75f,
        heightNorm = 0.15f,
      ),
    )

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          ComposerCanvaTextEditorOverlay(
            layer = box,
            resolveTextFont = { FontFamily.SansSerif },
            inlineSelection = androidx.compose.ui.text.TextRange.Zero,
            onTextChange = {
              updatedText = it
              box = box.copy(text = it)
            },
            onSelectionChange = {},
            onExtractSelectionToBox = {},
            onDoneEditing = {},
          )
        }
      }
    }

    composeRule.onNodeWithTag("input_inline_lienzo").assertIsDisplayed().performTextInput("Hola sobre la hoja")
    assertEquals("Hola sobre la hoja", updatedText)
  }

  @Test
  fun cabeceraAdaptativaMuestraModoFocoYEvitaRecorteEn360Dp() {
    var isEditing by mutableStateOf(false)
    var doneCount = 0

    composeRule.setContent {
      NextScanTheme {
        PageComposerHeaderBar(
          documentName = "Accion_Tutela_2026.pdf",
          detectedLineCount = 24,
          detectedParagraphCount = 6,
          selectionMode = PageSelectionMode.PARAGRAPHS,
          page = 2,
          totalPages = 8,
          onDismiss = {},
          onSelectMode = {},
          onSelectAllPageText = {},
          onChangePage = {},
          onConfirmApply = {},
          onOpenQuickGuide = {},
          isInlineEditingText = isEditing,
          onDoneInlineEdit = { doneCount++ },
        )
      }
    }

    // En 360 dp fuera de edición inline, el chip "Párrafos (6)" debe verse completo en su propia fila
    composeRule.onNodeWithText("Párrafos", substring = true).assertIsDisplayed()

    isEditing = true
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Editando en la hoja").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_listo_inline_header").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(1, doneCount)
  }
}
