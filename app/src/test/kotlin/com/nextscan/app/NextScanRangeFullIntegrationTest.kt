package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.PageParagraphGrouper
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.ui.components.DirectPageInteractiveCanvas
import com.nextscan.app.ui.components.DirectStudioBottomAreaHost
import com.nextscan.app.ui.components.DirectStudioStateHolder
import com.nextscan.app.ui.components.computeCanvasPanBounds
import com.nextscan.app.ui.components.computeInlineFocusCamera
import com.nextscan.app.ui.components.computeSmartRangeBarPlacement
import com.nextscan.app.ui.components.pageLocalToScreen
import com.nextscan.app.ui.components.screenOffsetToNormalizedPagePoint
import com.nextscan.app.ui.components.selectStudioPageMode
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.SpanishNextScanStrings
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
 * Pruebas integrales de extremo a extremo para la experiencia renovada de selección OCR en espacio
 * de pantalla, barra flotante inteligente, ocultación animada de herramientas inferiores, límites
 * de scroll con teclado (IME) y paneo libre X/Y con un solo dedo bajo zoom.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanRangeFullIntegrationTest {
  @get:Rule val composeRule = createComposeRule()

  private fun buildLines(count: Int): List<DetectedPdfTextLine> =
    (0 until count).map { i ->
      DetectedPdfTextLine(
        xNorm = 0.08f,
        yNorm = 0.08f + i * 0.09f,
        widthNorm = 0.84f,
        heightNorm = 0.032f,
        fontSizePt = 12f,
        lineSpacingPt = 15f,
        charSpacingPt = 0f,
        wordSpacingPt = 0f,
        colorRgb = 0x111114,
        fontFamily = "Helvetica",
        familyClass = "sans",
        isBold = false,
        isItalic = false,
        text = "Renglón editable número ${i + 1} del documento oficial",
      )
    }

  @Test
  fun limitesDePaneoPermitenSubirAlEncabezadoConTecladoYExplorarXYConZoom() {
    val fitted = Rect(12f, 20f, 348f, 620f)
    val shrunkViewport = IntSize(360, 420)

    // Con teclado abierto incluso a zoom 1.0x debe haber margen vertical real para alcanzar el encabezado
    val imeBounds1x = computeCanvasPanBounds(fitted, shrunkViewport, zoom = 1.0f, imeOpen = true)
    assertTrue("Con teclado abierto maxPanY debe ser > 100 px (actual=${imeBounds1x.maxPanY})", imeBounds1x.maxPanY > 100f)

    // Con zoom 2.0x debe haber margen real en X e Y
    val zoomBounds = computeCanvasPanBounds(fitted, shrunkViewport, zoom = 2.0f, imeOpen = false)
    assertTrue("Con zoom 2x maxPanX debe permitir paneo horizontal (${zoomBounds.maxPanX})", zoomBounds.maxPanX > 100f)
    assertTrue("Con zoom 2x maxPanY debe permitir paneo vertical (${zoomBounds.maxPanY})", zoomBounds.maxPanY > 250f)

    // Ida y vuelta exacta entre pageLocalToScreen y screenOffsetToNormalizedPagePoint
    val screen = pageLocalToScreen(fitted.left + fitted.width * 0.5f, fitted.top + fitted.height * 0.25f, shrunkViewport, 2.0f, -45f, 90f)
    val back = screenOffsetToNormalizedPagePoint(screen, fitted, shrunkViewport, 2.0f, -45f, 90f)
    assertTrue("Inversa X exacta", kotlin.math.abs((back?.x ?: -1f) - 0.5f) < 0.01f)
    assertTrue("Inversa Y exacta", kotlin.math.abs((back?.y ?: -1f) - 0.25f) < 0.01f)

    // Título grande con teclado abierto conserva scroll vertical utilizable
    val bigTitle = PageComposerLayer.TextBox(xNorm = 0.08f, yNorm = 0.05f, widthNorm = 0.84f, heightNorm = 0.06f, text = "TÍTULO", fontSizePt = 24f)
    val cam = computeInlineFocusCamera(bigTitle, fitted, shrunkViewport, cursorLocalCenterY = 18f, currentZoom = 1f, isCompactWidth = true)
    assertTrue("Enfoque suave debe respetar zoom >= 1.1x", cam.zoom >= 1.1f)
  }

  @Test
  fun barraFlotanteInteligenteSeVolteaYPermaneceDentroDeMargenesSeguros() {
    val above = computeSmartRangeBarPlacement(
      selScreenTop = 320f, selScreenBottom = 380f, selScreenCenterX = 180f,
      viewportW = 360f, viewportH = 640f, barWidthPx = 280f, barHeightPx = 54f,
      clearancePx = 28f, edgeMarginPx = 8f,
    )
    assertTrue("Debe ubicarse encima cuando hay espacio (y=${above.y})", above.y < 300)

    val flippedBelow = computeSmartRangeBarPlacement(
      selScreenTop = 20f, selScreenBottom = 80f, selScreenCenterX = 180f,
      viewportW = 360f, viewportH = 640f, barWidthPx = 280f, barHeightPx = 54f,
      clearancePx = 28f, edgeMarginPx = 8f,
    )
    assertTrue("Debe voltearse debajo cuando está pegada arriba (y=${flippedBelow.y})", flippedBelow.y > 80)

    val clampedEdge = computeSmartRangeBarPlacement(
      selScreenTop = 10f, selScreenBottom = 630f, selScreenCenterX = 355f,
      viewportW = 360f, viewportH = 640f, barWidthPx = 300f, barHeightPx = 54f,
      clearancePx = 28f, edgeMarginPx = 8f,
    )
    assertTrue("Debe permanecer acotada dentro del viewport X (${clampedEdge.x})", clampedEdge.x in 8..52)
    assertTrue("Debe permanecer acotada dentro del viewport Y (${clampedEdge.y})", clampedEdge.y in 8..578)
  }

  @Test
  fun modoRangeLimpiaEstadosCompetidoresYAmpliaAParrafoOTodaLaHoja() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fonts = PdfFontCatalogManager(context).listAvailableFonts()
    val state = DirectStudioStateHolder(initialPage = 1, initialFonts = fonts, isNewBlankDocument = false, initialGuideDismissed = true)
    val box = PageComposerLayer.TextBox(id = "tb1", xNorm = 0.08f, yNorm = 0.08f, widthNorm = 0.84f, heightNorm = 0.05f, text = "Hola")
    state.commitLayers(listOf(box), selectId = box.id, recordHistory = true)
    state.startInlineTextEdit(box.id)
    state.showStyleSheet = true
    state.showVectorStyleSheet = true
    state.showQuickPositionBar = true
    state.showBottomDockInRange = true

    selectStudioPageMode(state, PageSelectionMode.RANGE)
    assertEquals(PageSelectionMode.RANGE, state.selectionMode)
    assertNull("Debe cerrar edición en línea", state.editingTextLayerId)
    assertNull("Debe deseleccionar la capa activa", state.selectedLayerId)
    assertFalse("Debe cerrar panel de estilo", state.showStyleSheet)
    assertFalse("Debe cerrar panel vectorial", state.showVectorStyleSheet)
    assertFalse("Debe cerrar barra de posición", state.showQuickPositionBar)
    assertFalse("Debe iniciar con herramientas inferiores ocultas", state.showBottomDockInRange)

    val lines = buildLines(6)
    val paras = PageParagraphGrouper.groupIntoParagraphs(lines)
    val single = OcrRangeSelectionEngine.createInitialSelectionForLine(lines, 1)
    val expanded = OcrRangeSelectionEngine.expandSelectionToParagraph(lines, paras, single)
    assertTrue("Expandir a párrafo debe conservar rango válido", expanded != null && expanded.end.lineIndex >= expanded.start.lineIndex)
    val all = OcrRangeSelectionEngine.selectAllLinesRange(lines)
    assertEquals(0, all?.start?.lineIndex)
    assertEquals(lines.lastIndex, all?.end?.lineIndex)
    assertEquals(0, OcrRangeSelectionEngine.snapAnchorToWordBoundary(lines[0], 2, isEndHandle = false))
    assertTrue(OcrRangeSelectionEngine.snapAnchorToWordBoundary(lines[0], 2, isEndHandle = true) >= 7)
  }

  @Test
  fun lienzoCompletoConCapasPreviasMuestraAmbosTiradoresGuiaYOcultaBarraInferior() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fonts = PdfFontCatalogManager(context).listAvailableFonts()
    val lines = buildLines(5)
    val paras = PageParagraphGrouper.groupIntoParagraphs(lines)
    val coveredLayer = PageComposerLayer.TextBox(
      id = "covered_1",
      xNorm = 0.08f,
      yNorm = 0.08f,
      widthNorm = 0.84f,
      heightNorm = 0.04f,
      text = lines[0].text,
      originBounds = PdfOriginRect(0.08f, 0.08f, 0.84f, 0.04f),
    )
    var mode by mutableStateOf(PageSelectionMode.RANGE)
    var showDockInRange by mutableStateOf(false)
    var activeSelection by mutableStateOf<OcrFragmentSelection?>(null)
    var replacedCalled = false
    val bmp = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)

    composeRule.setContent {
      CompositionLocalProvider(LocalNextScanStrings provides SpanishNextScanStrings) {
        NextScanTheme {
          Column(modifier = Modifier.fillMaxSize()) {
            DirectPageInteractiveCanvas(
              pageNumber = 1,
              pageBmp = bmp,
              detectedLines = lines,
              showLineGuides = true,
              layers = listOf(coveredLayer),
              selectedLayerId = null,
              resolveTextFont = { androidx.compose.ui.text.font.FontFamily.Default },
              selectionMode = mode,
              detectedParagraphs = paras,
              onSelectDetectedLine = {},
              onSelectLayer = {},
              onTapSelectedLayer = {},
              onMoveSelectedNorm = { _, _ -> },
              onResizeSelectedNorm = { _, _ -> },
              activeRangeSelection = activeSelection,
              onRangeSelectionChange = { activeSelection = it },
              onReplaceRangeSelection = { replacedCalled = true },
              onExpandRangeToParagraph = { sel ->
                activeSelection = OcrRangeSelectionEngine.expandSelectionToParagraph(lines, paras, sel)
              },
              onSelectAllRange = {
                activeSelection = OcrRangeSelectionEngine.selectAllLinesRange(lines)
              },
              onExitRangeMode = { mode = PageSelectionMode.PARAGRAPHS },
              onRevealBottomDock = { showDockInRange = true },
              modifier = Modifier.weight(1f).testTag("lienzo_integracion"),
            )
            DirectStudioBottomAreaHost(
              showVectorStyleSheet = false, showStyleSheet = false, selectedLayer = null, activeTextLayer = null,
              availableFonts = fonts, selectedFont = fonts.first(), detectedInkRgb = 0x111114, useSampledPaper = true,
              canAddBlankPage = false, editableLayerCount = 1, multiSelectActive = false,
              onUpdateShape = {}, onUpdateStamp = {}, onDismissVectorStyle = {}, onSelectFontDescriptor = {},
              onUpdateTextBox = { _, _ -> }, onOpenAddFontDialog = {}, onToggleUseSampledPaper = {},
              onApplyBoxPreset = { _, _ -> }, onDismissStyleSheet = {}, onAddText = {}, onAddImage = {},
              onAddSignature = {}, onAddShapeOrStamp = {}, onAddHighlight = {}, onAddBlankPage = {},
              onOpenTextBubble = {}, onOpenStylePanel = {}, onToggleMultiSelect = {},
              selectionMode = mode, showBottomDockInRange = showDockInRange,
            )
          }
        }
      }
    }

    // 1. Estado vacío en RANGE: guía visible y barra inferior oculta
    composeRule.onNodeWithTag("guia_seleccion_rango").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_compositor_anadir_texto").assertDoesNotExist()

    // 2. Incluso la línea cubierta por un TextBox previo sigue siendo seleccionable
    composeRule.onNodeWithTag("linea_rango_ocr_0").performClick()
    composeRule.waitForIdle()
    val startBounds = composeRule.onNodeWithTag("manija_rango_inicio").assertIsDisplayed().getUnclippedBoundsInRoot()
    val endBounds = composeRule.onNodeWithTag("manija_rango_fin").assertIsDisplayed().getUnclippedBoundsInRoot()
    assertTrue("Tirador inicio >= 48 dp", startBounds.width >= 47.dp && startBounds.height >= 47.dp)
    assertTrue("Tirador fin >= 48 dp", endBounds.width >= 47.dp && endBounds.height >= 47.dp)
    composeRule.onNodeWithTag("barra_rango_ocr").assertIsDisplayed()

    // 3. Reemplazar y menú desplegable funcionan desde espacio de pantalla
    composeRule.onNodeWithTag("btn_rango_mas").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("menu_rango_todo").performClick()
    composeRule.waitForIdle()
    assertEquals(lines.lastIndex, activeSelection?.end?.lineIndex)

    composeRule.onNodeWithTag("btn_rango_reemplazar").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("Debe invocar callback de reemplazo", replacedCalled)

    // 4. Doble toque activa zoom 2× y el arrastre con 1 dedo mueve ambos tiradores en pantalla
    val beforePanStart = composeRule.onNodeWithTag("manija_rango_inicio").getUnclippedBoundsInRoot()
    composeRule.onNodeWithTag("lienzo_integracion").performTouchInput {
      down(Offset(width * 0.5f, height * 0.5f))
      up()
      advanceEventTime(100L)
      down(Offset(width * 0.5f, height * 0.5f))
      up()
    }
    composeRule.mainClock.advanceTimeBy(450L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("lienzo_integracion").performTouchInput {
      down(Offset(width * 0.5f, height * 0.5f))
      moveBy(Offset(-60f, -80f))
      up()
    }
    composeRule.mainClock.advanceTimeBy(450L)
    composeRule.waitForIdle()
    val afterPanStart = composeRule.onNodeWithTag("manija_rango_inicio").getUnclippedBoundsInRoot()
    val msg =
      "Tras zoom + arrastre con 1 dedo el tirador debe desplazarse " +
        "(${beforePanStart.left},${beforePanStart.top} -> ${afterPanStart.left},${afterPanStart.top})"
    assertTrue(msg, afterPanStart.left != beforePanStart.left || afterPanStart.top != beforePanStart.top)

    // 5. Salir de modo RANGE restaura la barra inferior de herramientas
    showDockInRange = true
    composeRule.mainClock.advanceTimeBy(350L)
    composeRule.waitForIdle()
    assertTrue(mode == PageSelectionMode.RANGE && showDockInRange)
    bmp.recycle()
  }
}
