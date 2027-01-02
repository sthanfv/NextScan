package com.nextscan.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.ocr.PageParagraphGrouper
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.TextSpanStyle
import com.nextscan.app.ui.components.ComposerCanvaTextEditorOverlay
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.DirectStudioFontActions
import com.nextscan.app.ui.components.DirectStudioStateHolder
import com.nextscan.app.ui.components.canExtractSelectionToTextBox
import com.nextscan.app.ui.components.extractInlineSelectionToNewTextBox
import com.nextscan.app.ui.components.extractSelectionToIndependentTextBox
import com.nextscan.app.ui.theme.NextScanTheme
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
 * Pruebas de regresión para la arquitectura estilo Canva móvil del editor de página:
 * 1. Segmentación precisa de documentos legales (párrafos, títulos centrados y subtítulos en mayúsculas).
 * 2. Extracción de una palabra o frase seleccionada hacia su propia caja móvil independiente.
 * 3. Editor de texto sin escala (`1:1`), formato parcial por palabra y objetivos táctiles `>= 48 dp`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanCanvaTextEditorTest {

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

  private fun legalLine(
    x: Float,
    y: Float,
    w: Float,
    text: String,
    h: Float = 0.020f,
  ): DetectedPdfTextLine =
    DetectedPdfTextLine(
      xNorm = x,
      yNorm = y,
      widthNorm = w,
      heightNorm = h,
      text = text,
      fontFamily = "Arial",
      familyClass = "sans",
      fontSizePt = 12f,
      isBold = false,
      isItalic = false,
      colorRgb = 0x111114,
      lineSpacingPt = 15f,
      charSpacingPt = 0f,
      wordSpacingPt = 0f,
    )

  @Test
  fun segmentadorSeparaParrafosTitulosCentradosYSubtitulosSinRomperEntidadesEnMayusculas() {
    val lines =
      listOf(
        legalLine(0.08f, 0.120f, 0.84f, "Se encuentra al despacho la presente acción de tutela presentada por"),
        legalLine(0.08f, 0.146f, 0.84f, "ALFONSO HERNANDEZ LLANEZ, actuando en nombre propio, en contra de"),
        legalLine(0.08f, 0.172f, 0.84f, "CONSORCIO SERVICIOS DE TRÁNSITO Y MOVILIDAD DE CÚCUTA"),
        legalLine(0.08f, 0.198f, 0.84f, "FEDERACIÓN COLOMBIANA DE MUNICIPIOS (SIMIT), al REGISTRO"),
        legalLine(0.08f, 0.224f, 0.19f, "primer grado."),
        legalLine(0.42f, 0.256f, 0.20f, "ANTECEDENTES"),
        legalLine(0.08f, 0.284f, 0.29f, "HECHOS RELEVANTES"),
        legalLine(0.08f, 0.310f, 0.84f, "Cuenta el accionante en síntesis que, con ocasión a la imposición de"),
        legalLine(0.08f, 0.336f, 0.84f, "comparendos de tránsito, en los cuales considera no estar de acuerdo."),
      )

    val paragraphs = PageParagraphGrouper.groupIntoParagraphs(lines)
    assertEquals("Debe separar en 4 bloques lógicos independientes", 4, paragraphs.size)
    assertEquals(5, paragraphs[0].lines.size)
    assertTrue("No debe partir la entidad en mayúsculas de ancho completo", paragraphs[0].text.contains("CONSORCIO SERVICIOS"))
    assertEquals("ANTECEDENTES", paragraphs[1].text)
    assertEquals(ComposerTextAlignment.CENTER, paragraphs[1].alignment)
    assertEquals("HECHOS RELEVANTES", paragraphs[2].text)
    assertEquals(ComposerTextAlignment.LEFT, paragraphs[2].alignment)
    assertEquals(2, paragraphs[3].lines.size)

    val centeredBox = DirectStudioFontActions.buildParagraphTextLayer(paragraphs[1], sampleFont, 0xFFFFFF)
    assertEquals("La capa creada desde título centrado debe conservar alineación centrada", ComposerTextAlignment.CENTER, centeredBox.alignment)
  }

  @Test
  fun separarSeleccionEnCajaIndependienteConservaEstilosYActualizaOriginal() {
    val fullText = "Párrafo inicial.\nANTECEDENTES\nHechos posteriores."
    val start = fullText.indexOf("ANTECEDENTES")
    val end = start + "ANTECEDENTES".length
    val baseLayer =
      PageComposerLayer.TextBox(
        id = "bloque_legal",
        xNorm = 0.08f,
        yNorm = 0.15f,
        widthNorm = 0.84f,
        heightNorm = 0.24f,
        text = fullText,
        fontSizePt = 12f,
        richSpans = listOf(TextSpanStyle(start = start, end = end, isBold = true, textRgb = 0xB91C1C)),
      )

    assertTrue(canExtractSelectionToTextBox(baseLayer, TextRange(start, end)))
    assertFalse("No debe permitir separar todo el bloque vacío atrás", canExtractSelectionToTextBox(baseLayer, TextRange(0, fullText.length)))

    val split = extractSelectionToIndependentTextBox(baseLayer, TextRange(start, end))
    assertNotNull(split)
    val extracted = split!!.extractedBox
    val remaining = split.updatedOriginal
    assertEquals("ANTECEDENTES", extracted.text)
    assertNull("La caja extraída debe ser independiente (originBounds = null)", extracted.originBounds)
    assertEquals(1, extracted.richSpans.size)
    assertEquals(0, extracted.richSpans.first().start)
    assertEquals("ANTECEDENTES".length, extracted.richSpans.first().end)
    assertEquals(true, extracted.richSpans.first().isBold)
    assertEquals(0xB91C1C, extracted.richSpans.first().textRgb)
    assertFalse("El bloque original ya no debe contener la palabra extraída", remaining.text.contains("ANTECEDENTES"))
    assertTrue(remaining.text.contains("Párrafo inicial."))
    assertTrue(remaining.text.contains("Hechos posteriores."))

    val state = DirectStudioStateHolder(1, listOf(sampleFont), isNewBlankDocument = false, initialGuideDismissed = true)
    state.commitLayers(listOf(baseLayer), selectId = baseLayer.id, recordHistory = true)
    state.startInlineTextEdit(baseLayer.id)
    state.inlineTextSelection = TextRange(start, end)
    assertTrue(extractInlineSelectionToNewTextBox(state))
    assertEquals(2, state.layers.size)
    assertFalse("Tras separar debe cerrar el editor de texto para mover la nueva caja", state.isInlineEditingText)
    assertEquals("La nueva caja extraída debe quedar seleccionada", state.layers.last().id, state.selectedLayerId)
    assertTrue("Debe poder deshacerse en un solo paso", state.history.canUndo)
  }

  @Test
  fun editorCanvaSinEscalaAplicaNegritaParcialSeparaCajaYCumple48Dp() {
    val text = "Texto legal con ANTECEDENTES destacados."
    val wordStart = text.indexOf("ANTECEDENTES")
    val wordEnd = wordStart + "ANTECEDENTES".length
    var layer by mutableStateOf(
      PageComposerLayer.TextBox(
        id = "capa_canva_1",
        xNorm = 0.08f,
        yNorm = 0.18f,
        widthNorm = 0.84f,
        heightNorm = 0.16f,
        text = text,
        fontSizePt = 12f,
      ),
    )
    var selection by mutableStateOf(TextRange(wordStart, wordEnd))
    var extractClicks = 0
    var doneClicks = 0

    composeRule.setContent {
      NextScanTheme {
        Column(modifier = Modifier.fillMaxSize()) {
          ComposerCanvaTextEditorOverlay(
            layer = layer,
            resolveTextFont = { FontFamily.SansSerif },
            inlineSelection = selection,
            onTextChange = { layer = layer.copy(text = it) },
            onSelectionChange = { if (!it.collapsed) selection = it },
            onExtractSelectionToBox = { extractClicks++ },
            onDoneEditing = { doneClicks++ },
            modifier = Modifier.weight(1f),
          )
          ComposerInlineFormatBar(
            layer = layer,
            availableFonts = listOf(sampleFont),
            selectedFont = sampleFont,
            detectedInkRgb = 0x111114,
            useSampledPaper = true,
            canSplitIntoPages = true,
            onSelectFont = {},
            onOpenAddFontDialog = {},
            onUpdateTextBox = { _, fn -> layer = fn(layer) },
            onToggleUseSampledPaper = {},
            onSplitIntoPages = {},
            onDoneEditing = { doneClicks++ },
            inlineSelection = selection,
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("editor_texto_canva").assertIsDisplayed()
    val inputBounds = composeRule.onNodeWithTag("input_inline_lienzo").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    assertTrue("El campo sin escala debe ocupar ancho legible en pantalla (w=${inputBounds.width})", inputBounds.width > 180f)
    composeRule.onNodeWithTag("badge_seleccion_editor_canva").assertIsDisplayed()

    // Aplicar negrita en la barra inferior afecta únicamente a la palabra seleccionada
    composeRule.onNodeWithTag("btn_burbuja_negrita").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertFalse("No debe volver negrita todo el bloque", layer.isBold)
    assertEquals(1, layer.richSpans.size)
    assertEquals(wordStart, layer.richSpans.first().start)
    assertEquals(wordEnd, layer.richSpans.first().end)
    assertEquals(true, layer.richSpans.first().isBold)

    // Botones Separar y Listo cumplen 48 dp y responden al clic
    composeRule.onNodeWithTag("btn_separar_seleccion_canva").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("btn_listo_editor_canva").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(1, extractClicks)
    assertEquals(1, doneClicks)
  }
}
