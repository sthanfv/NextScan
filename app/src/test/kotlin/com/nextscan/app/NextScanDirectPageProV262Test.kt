package com.nextscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.ComposerFloatingActions
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.components.COMPOSER_NUDGE_STEP_NORM
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.ComposerInlineLiveHandles
import com.nextscan.app.ui.components.ComposerQuickPositionBar
import com.nextscan.app.ui.components.ComposerSelectionOverlay
import com.nextscan.app.ui.components.DirectStudioStateHolder
import com.nextscan.app.ui.components.LayerPageAlignMode
import com.nextscan.app.ui.components.LayerResizeHandle
import com.nextscan.app.ui.components.NormalizedBounds
import com.nextscan.app.ui.components.alignSelectedLayerOnPage
import com.nextscan.app.ui.components.computeEdgeOrCornerResize
import com.nextscan.app.ui.components.createTextBoxAtNormPoint
import com.nextscan.app.ui.components.cycleTextCase
import com.nextscan.app.ui.components.formatTodayDateLabel
import com.nextscan.app.ui.components.nudgeSelectedLayer
import com.nextscan.app.ui.components.screenOffsetToNormalizedPagePoint
import com.nextscan.app.ui.components.toggleBulletLines
import com.nextscan.app.ui.components.toggleNumberedLines
import com.nextscan.app.ui.components.updateInlineLayerText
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
 * Pruebas rigurosas unitarias y de integración Compose para las herramientas profesionales
 * de edición directa en hoja (`v2.6.2`): 6 manijas reales, pulsación larga con zoom, manijas
 * vivas durante escritura, deshacer continuo, espaciado/tracking, listas, fecha, copiar/pegar
 * estilo, microajuste de posición y selector de color de resaltado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class NextScanDirectPageProV262Test {

  @get:Rule
  val composeRule = createComposeRule()

  private val arimoFont =
    EditorFontDescriptor(
      id = "sans_arimo",
      displayName = "Arimo (Arial)",
      metricEquivalentEs = "Equivalente a Arial",
      familyClass = "sans",
      isBundled = true,
    )

  private val tinosFont =
    EditorFontDescriptor(
      id = "serif_tinos",
      displayName = "Tinos (Times)",
      metricEquivalentEs = "Equivalente a Times",
      familyClass = "serif",
      isBundled = true,
    )

  @Test
  fun redimensionDesdeSeisManijasMantieneBordeOpuestoAncladoYAcotaLimites() {
    val start = NormalizedBounds(xNorm = 0.20f, yNorm = 0.30f, widthNorm = 0.40f, heightNorm = 0.20f)
    val tl = computeEdgeOrCornerResize(start, LayerResizeHandle.TOP_LEFT, dxNorm = 0.05f, dyNorm = 0.04f)
    assertEquals(0.25f, tl.xNorm, 0.001f)
    assertEquals(0.34f, tl.yNorm, 0.001f)
    assertEquals(0.60f, tl.xNorm + tl.widthNorm, 0.001f)
    assertEquals(0.50f, tl.yNorm + tl.heightNorm, 0.001f)

    val tr = computeEdgeOrCornerResize(start, LayerResizeHandle.TOP_RIGHT, dxNorm = 0.10f, dyNorm = -0.05f)
    assertEquals(0.20f, tr.xNorm, 0.001f)
    assertEquals(0.50f, tr.widthNorm, 0.001f)
    assertEquals(0.25f, tr.yNorm, 0.001f)
    assertEquals(0.50f, tr.yNorm + tr.heightNorm, 0.001f)

    val bl = computeEdgeOrCornerResize(start, LayerResizeHandle.BOTTOM_LEFT, dxNorm = -0.05f, dyNorm = 0.08f)
    assertEquals(0.15f, bl.xNorm, 0.001f)
    assertEquals(0.60f, bl.xNorm + bl.widthNorm, 0.001f)
    assertEquals(0.30f, bl.yNorm, 0.001f)
    assertEquals(0.28f, bl.heightNorm, 0.001f)

    val left = computeEdgeOrCornerResize(start, LayerResizeHandle.LEFT_EDGE, dxNorm = 0.60f, dyNorm = 0.20f)
    assertEquals(0.30f, left.yNorm, 0.001f)
    assertEquals(0.20f, left.heightNorm, 0.001f)
    assertTrue("El ancho mínimo debe preservarse", left.widthNorm >= 0.08f)

    val right = computeEdgeOrCornerResize(start, LayerResizeHandle.RIGHT_EDGE, dxNorm = 0.50f, dyNorm = -0.10f)
    assertEquals(0.20f, right.xNorm, 0.001f)
    assertTrue("No debe salirse del borde derecho", right.xNorm + right.widthNorm <= 0.995f)
  }

  @Test
  fun mapeoDeToqueConZoomYPaneoConvierteCoordenadaExactaODevuelveNullFueraDeHoja() {
    val fitted = Rect(left = 100f, top = 50f, right = 500f, bottom = 650f)
    val boxSize = IntSize(width = 600, height = 700)

    val center1x = screenOffsetToNormalizedPagePoint(Offset(300f, 350f), fitted, boxSize, zoom = 1f, panX = 0f, panY = 0f)
    assertNotNull(center1x)
    assertEquals(0.50f, center1x!!.x, 0.002f)
    assertEquals(0.50f, center1x.y, 0.002f)

    val zoomed = screenOffsetToNormalizedPagePoint(Offset(400f, 350f), fitted, boxSize, zoom = 2f, panX = 100f, panY = 0f)
    assertNotNull(zoomed)
    assertEquals(0.50f, zoomed!!.x, 0.002f)
    assertEquals(0.50f, zoomed.y, 0.002f)

    val outside = screenOffsetToNormalizedPagePoint(Offset(20f, 20f), fitted, boxSize, zoom = 1f, panX = 0f, panY = 0f)
    assertNull(outside)
  }

  @Test
  fun pulsacionLargaCreaTextoEnCoordenadaExactaYDeshacerMantieneCursorActivo() {
    val state = DirectStudioStateHolder(1, listOf(arimoFont, tinosFont), isNewBlankDocument = true, initialGuideDismissed = true)
    createTextBoxAtNormPoint(state, xNorm = 0.42f, yNorm = 0.35f, smartProfile = null, isNewBlankDocument = true)

    assertTrue("Debe iniciar edición directa al mantener pulsado", state.isInlineEditingText)
    val created = state.selectedLayer as PageComposerLayer.TextBox
    assertEquals(0.42f, created.xNorm, 0.01f)
    assertTrue("El cuadro debe quedar anclado cerca de la Y tocada", created.yNorm in 0.32f..0.36f)

    updateInlineLayerText(state, created.id, "Cláusula primera del contrato")
    updateInlineLayerText(state, created.id, "Cláusula primera del contrato actualizada hoy")
    assertEquals("Cláusula primera del contrato actualizada hoy", (state.selectedLayer as PageComposerLayer.TextBox).text)

    state.undoLayer()
    assertTrue("Deshacer un texto mientras la capa sigue existiendo conserva el cursor activo", state.isInlineEditingText)
    assertEquals("Cláusula primera del contrato", (state.selectedLayer as PageComposerLayer.TextBox).text)

    state.redoLayer()
    assertTrue("Rehacer mantiene el cursor activo", state.isInlineEditingText)
    assertEquals("Cláusula primera del contrato actualizada hoy", (state.selectedLayer as PageComposerLayer.TextBox).text)

    state.undoLayer()
    state.undoLayer()
    state.undoLayer()
    assertFalse("Al deshacer la creación completa de la caja sale de edición limpia", state.isInlineEditingText)
  }

  @Test
  fun utilidadesDeListasMayusculasFechaYCopiarPegarEstiloFuncionanEnEspanol() {
    assertEquals("• ", toggleBulletLines(""))
    val bullets = toggleBulletLines("Uno\n\nDos")
    assertEquals("• Uno\n\n• Dos", bullets)
    assertEquals("Uno\n\nDos", toggleBulletLines(bullets))

    val numbered = toggleNumberedLines(bullets)
    assertEquals("1. Uno\n\n2. Dos", numbered)
    assertEquals("Uno\n\nDos", toggleNumberedLines(numbered))

    assertEquals("Hola Mundo Ñandú", cycleTextCase("hola mundo ñandú"))
    assertEquals("HOLA MUNDO ÑANDÚ", cycleTextCase("Hola Mundo Ñandú"))
    assertEquals("hola mundo ñandú", cycleTextCase("HOLA MUNDO ÑANDÚ"))
    assertTrue(Regex("^\\d{2}/\\d{2}/\\d{4}$").matches(formatTodayDateLabel()))

    val state = DirectStudioStateHolder(1, listOf(arimoFont, tinosFont), isNewBlankDocument = true, initialGuideDismissed = true)
    val src =
      PageComposerLayer.TextBox(
        id = "src",
        text = "Título",
        fontId = "serif_tinos",
        familyClass = "serif",
        fontSizePt = 16f,
        lineSpacingMult = 1.45f,
        charSpacingPt = 0.75f,
        textRgb = 0x1E3A8A,
        isBold = true,
        isItalic = true,
        alignment = ComposerTextAlignment.CENTER,
      )
    val dst = PageComposerLayer.TextBox(id = "dst", text = "Párrafo destino", fontSizePt = 11f)
    state.commitLayers(listOf(src, dst), selectId = src.id, recordHistory = true)

    assertTrue(state.copyActiveTextStyle())
    state.selectedLayerId = dst.id
    assertTrue(state.pasteStyleToSelectedText())

    val styledDst = state.selectedLayer as PageComposerLayer.TextBox
    assertEquals("Párrafo destino", styledDst.text)
    assertEquals("serif_tinos", styledDst.fontId)
    assertEquals(16f, styledDst.fontSizePt, 0.01f)
    assertEquals(1.45f, styledDst.lineSpacingMult, 0.01f)
    assertEquals(0.75f, styledDst.charSpacingPt, 0.01f)
    assertEquals(0x1E3A8A, styledDst.textRgb)
    assertTrue(styledDst.isBold && styledDst.isItalic)
    assertEquals(ComposerTextAlignment.CENTER, styledDst.alignment)
  }

  @Test
  fun microajusteYAlineacionEnHojaRespetanBloqueoDeCapa() {
    val state = DirectStudioStateHolder(1, listOf(arimoFont), isNewBlankDocument = true, initialGuideDismissed = true)
    val box = PageComposerLayer.TextBox(id = "b1", xNorm = 0.25f, yNorm = 0.30f, widthNorm = 0.40f, heightNorm = 0.10f)
    state.commitLayers(listOf(box), selectId = box.id, recordHistory = true)

    nudgeSelectedLayer(state, COMPOSER_NUDGE_STEP_NORM, -COMPOSER_NUDGE_STEP_NORM)
    val moved = state.selectedLayer!!
    assertEquals(0.255f, moved.xNorm, 0.001f)
    assertEquals(0.295f, moved.yNorm, 0.001f)

    alignSelectedLayerOnPage(state, LayerPageAlignMode.CENTER_H)
    assertEquals(0.30f, state.selectedLayer!!.xNorm, 0.002f)

    alignSelectedLayerOnPage(state, LayerPageAlignMode.FULL_WIDTH)
    assertEquals(0.08f, state.selectedLayer!!.xNorm, 0.002f)
    assertEquals(0.84f, state.selectedLayer!!.widthNorm, 0.002f)

    state.toggleSelectedLock()
    val lockedX = state.selectedLayer!!.xNorm
    nudgeSelectedLayer(state, 0.05f, 0f)
    assertEquals("Una capa bloqueada no debe moverse con microajuste", lockedX, state.selectedLayer!!.xNorm, 0.0001f)
  }

  @Test
  fun barraEnLineaExponeEspaciadoUtilidadesYManijasVivasConTouchTargetsAccesibles() {
    var box by mutableStateOf(
      PageComposerLayer.TextBox(id = "t1", text = "Primera línea\nSegunda línea", fontId = "sans_arimo", fontSizePt = 12f),
    )
    var alignedMode by mutableStateOf<LayerPageAlignMode?>(null)
    var copiedStyle by mutableStateOf(false)
    var pastedCount by mutableStateOf(0)

    composeRule.setContent {
      NextScanTheme {
        Column(modifier = Modifier.fillMaxSize()) {
          Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            ComposerInlineLiveHandles(
              layer = box,
              fittedRect = Rect(left = 20f, top = 40f, right = 340f, bottom = 540f),
              primary = androidx.compose.ui.graphics.Color(0xFF0A84FF),
              onBeginMove = {},
              onMoveDeltaPx = { _, _ -> },
              onBeginRightResize = {},
              onRightResizeDeltaPx = {},
              onEndGesture = {},
            )
          }
          ComposerInlineFormatBar(
            layer = box,
            availableFonts = listOf(arimoFont, tinosFont),
            selectedFont = arimoFont,
            detectedInkRgb = 0x111114,
            useSampledPaper = true,
            canSplitIntoPages = false,
            onSelectFont = {},
            onOpenAddFontDialog = {},
            onUpdateTextBox = { _, fn -> box = fn(box) },
            onToggleUseSampledPaper = {},
            onSplitIntoPages = {},
            onDoneEditing = {},
            hasCopiedStyle = copiedStyle,
            onAlignBoxOnPage = { alignedMode = it },
            onCopyStyle = { copiedStyle = true },
            onPasteStyle = { pastedCount++ },
          )
        }
      }
    }

    composeRule.onNodeWithTag("manija_mover_inline").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("manija_ancho_inline").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

    composeRule.onNodeWithTag("btn_inline_espaciado").performScrollTo().assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chip_inline_interlineado_145").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.onNodeWithTag("btn_inline_tracking_mas").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.onNodeWithTag("btn_inline_ancho_hoja").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(1.45f, box.lineSpacingMult, 0.01f)
    assertEquals(0.25f, box.charSpacingPt, 0.01f)
    assertEquals(LayerPageAlignMode.FULL_WIDTH, alignedMode)

    composeRule.onNodeWithTag("btn_inline_utilidades").performScrollTo().assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_inline_vinetas").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue(box.text.startsWith("• Primera"))
    composeRule.onNodeWithTag("btn_inline_copiar_estilo").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue(copiedStyle)
    composeRule.onNodeWithTag("btn_inline_pegar_estilo").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(1, pastedCount)
  }

  @Test
  fun barraPosicionRapidaYOverlaySeisManijasCumplenAccesibilidadYColorResaltado() {
    var highlight by mutableStateOf(
      PageComposerLayer.HighlightBox(id = "h1", xNorm = 0.15f, yNorm = 0.20f, widthNorm = 0.55f, heightNorm = 0.30f, colorRgb = 0xFFE600, alpha = 0.35f),
    )
    var nudgeCount by mutableStateOf(0)
    var positionClicked by mutableStateOf(false)

    composeRule.setContent {
      NextScanTheme {
        Column(modifier = Modifier.size(width = 360.dp, height = 740.dp)) {
          Box(modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            ComposerSelectionOverlay(
              selectedLayer = highlight,
              fittedRect = Rect(left = 40f, top = 60f, right = 960f, bottom = 1260f),
              containerWidthPx = 1080f,
              containerHeightPx = 1400f,
              canvasZoom = 1f,
              primary = androidx.compose.ui.graphics.Color(0xFF0A84FF),
              isInteracting = false,
              hasDetectedText = false,
              selectionMode = PageSelectionMode.HIDDEN,
              floatingActions = ComposerFloatingActions(onOpenPosition = { positionClicked = true }),
              onBeginResize = {},
              onEndGesture = {},
              onResizeHandleDeltaPx = { _, _, _ -> },
              onMoveDragStateChange = {},
              onMoveDeltaPx = { _, _ -> },
            )
          }
          ComposerQuickPositionBar(
            selectedLayer = highlight,
            hasCopiedStyle = false,
            onNudge = { _, _, _ -> nudgeCount++ },
            onAlignOnPage = {},
            onUpdateHighlight = { highlight = it },
            onCopyStyle = {},
            onPasteStyle = {},
            onDismiss = {},
          )
        }
      }
    }

    listOf(
      "manija_esquina_sup_izq",
      "manija_esquina_sup_der",
      "manija_esquina_inf_izq",
      "manija_estirar_corrector",
      "manija_ancho_izquierdo",
      "manija_ancho_derecho",
    ).forEach { tag ->
      composeRule.onNodeWithTag(tag).assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    composeRule.onNodeWithTag("btn_pill_posicion").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue(positionClicked)

    composeRule.onNodeWithTag("btn_nudge_der").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(1, nudgeCount)

    composeRule.onNodeWithTag("color_resaltado_4ade80").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(0x4ADE80, highlight.colorRgb)

    composeRule.onNodeWithTag("btn_resaltado_opacidad").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(0.55f, highlight.alpha, 0.01f)
  }
}
