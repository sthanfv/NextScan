package com.nextscan.app

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.data.storage.DirectStudioDraftCodec
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.TextSpanStyle
import com.nextscan.app.domain.model.TextSpanStyleEngine
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.ComposerLayersSideDrawer
import com.nextscan.app.ui.components.DirectStudioAutoSaveController
import com.nextscan.app.ui.components.DirectStudioStateHolder
import com.nextscan.app.ui.components.RangeSelectionActionBar
import com.nextscan.app.ui.components.applyOcrRangeQuickStyle
import com.nextscan.app.ui.components.computeActiveLayerScreenRect
import com.nextscan.app.ui.components.moveVisibleLayerTopDown
import com.nextscan.app.ui.components.reorderLayerById
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassPalette
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite integral que valida las 4 mejoras técnicas del editor directo y la interfaz Cristal Vivo:
 * 1. Aislamiento táctil del cuadro en edición inline y barra de formato parcial por rango.
 * 2. Motor de tramos `TextSpanStyle`, persistencia de borradores, SHA-256 y exportación PDF multi-estilo.
 * 3. Reordenamiento de capas por arrastre vertical (`DragHandle >= 48 dp`), parches debajo y 1 solo paso Undo.
 * 4. Mayor translucidez «Cristal Vivo» y hojas emergentes translúcidas cumpliendo WCAG 2.1 AA (`>= 4.5:1`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanDirectEditorRichAndGlassTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val defaultFont =
    EditorFontDescriptor(id = "arimo", displayName = "Arimo", metricEquivalentEs = "Arial", familyClass = "sans", isBundled = true)

  @Test
  fun motorTramosParcialesAplicaReajustaSerializaYComponeAnnotatedString() {
    val text = "Hola mundo crucial para firma"
    val withBold =
      TextSpanStyleEngine.applyStyleToRange(text.length, emptyList(), 5, 18, false, false, 0x111114, setBold = true)
    assertTrue(TextSpanStyleEngine.isRangeBold(text, withBold, 5, 18, false, false, 0x111114))
    assertFalse(TextSpanStyleEngine.isRangeBold(text, withBold, 0, 4, false, false, 0x111114))

    val withColor =
      TextSpanStyleEngine.applyStyleToRange(text.length, withBold, 11, 18, false, false, 0x111114, setRgb = 0xDC2626)
    assertEquals(0xDC2626, TextSpanStyleEngine.effectiveRangeRgb(text, withColor, 11, 18, false, false, 0x111114))
    assertEquals(0x111114, TextSpanStyleEngine.effectiveRangeRgb(text, withColor, 5, 10, false, false, 0x111114))

    val editedText = ">>>$text"
    val shifted = TextSpanStyleEngine.adjustSpansForTextEdit(text, editedText, withColor, false, false, 0x111114)
    assertTrue(TextSpanStyleEngine.isRangeBold(editedText, shifted, 8, 21, false, false, 0x111114))
    assertEquals(0xDC2626, TextSpanStyleEngine.effectiveRangeRgb(editedText, shifted, 14, 21, false, false, 0x111114))

    val annotated = TextSpanStyleEngine.toAnnotatedString(editedText, shifted, false, false, 0x111114)
    assertTrue(annotated.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 8 })
    assertTrue(annotated.spanStyles.any { it.item.color == Color(0xFFDC2626) && it.start == 14 && it.end == 21 })

    val compact = TextSpanStyleEngine.encodeSpansCompactJson(shifted)
    assertTrue(compact.contains("\"b\":true") && compact.contains("\"c\":14427686"))

    val wrapped =
      TextSpanStyleEngine.wrapStyledLines(editedText, shifted, false, false, 0x111114, 90f) { seg, bold, _ ->
        seg.length * if (bold) 7f else 6f
      }
    assertTrue("El ajuste de línea multi-estilo debe partir en >= 2 líneas", wrapped.size >= 2)
  }

  @Test
  fun codecBorradorYAutoguardadoPreservanRichSpansYExportadorPdfEmiteMultiEstiloReal() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val spanBoldRed = TextSpanStyle(start = 6, end = 16, isBold = true, textRgb = 0xDC2626)
    val spanItalic = TextSpanStyle(start = 17, end = 24, isItalic = true)
    val boxPlain =
      PageComposerLayer.TextBox(
        id = "tb_rich_1", xNorm = 0.10f, yNorm = 0.18f, widthNorm = 0.76f, heightNorm = 0.14f,
        text = "Texto IMPORTANTE cursivo normal", fontSizePt = 12f, textRgb = 0x111827,
      )
    val boxRich = boxPlain.copy(richSpans = listOf(spanBoldRed, spanItalic))

    val sigPlain = DirectStudioAutoSaveController.computeLayersSignature(listOf(boxPlain))
    val sigRich = DirectStudioAutoSaveController.computeLayersSignature(listOf(boxRich))
    assertNotEquals("El hash SHA-256 debe detectar cambios en richSpans", sigPlain, sigRich)

    val (encodedArr, _) = DirectStudioDraftCodec.encodeLayers(listOf(boxRich))
    val restored = DirectStudioDraftCodec.decodeLayers(encodedArr).firstOrNull() as? PageComposerLayer.TextBox
    assertEquals(boxRich.richSpans, restored?.richSpans)

    val engine = AndroidLocalFallbackEngine(cacheDir = context.cacheDir)
    val blankPdf = engine.buildBlankA4Pdf().getOrThrow()
    val exported =
      engine.applyRichTextBoxOnPdf(
        blankPdf,
        PdfRichTextBoxSpec(
          page1Based = 1, xNorm = 0.10f, yNorm = 0.20f, widthNorm = 0.76f, heightNorm = 0.16f,
          fontSizePt = 12f, textRgb = 0x111827, text = "Texto IMPORTANTE cursivo normal",
          richSpans = listOf(spanBoldRed, spanItalic),
        ),
      ).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(exported).isSuccess)
    val pdfText = String(exported, Charsets.ISO_8859_1)
    assertTrue(pdfText.contains("/FReg") && pdfText.contains("/FBold") && pdfText.contains("/FItal"))
    assertTrue("Debe emitir tinta roja RGB parcial", pdfText.contains("0.863 0.149 0.149 rg"))
  }

  @Test
  fun aislamientoTactilYBarraInlineAplicanFormatoSoloAlRangoSeleccionado() {
    val box =
      PageComposerLayer.TextBox(
        id = "tb_sel_1", xNorm = 0.15f, yNorm = 0.25f, widthNorm = 0.65f, heightNorm = 0.16f,
        text = "Contrato vigente en 2026", fontSizePt = 12f, textRgb = 0x111114,
      )
    val rect =
      computeActiveLayerScreenRect(
        layer = box,
        fittedRect = Rect(0f, 0f, 1000f, 1400f),
        viewport = IntSize(1000, 1400),
        zoom = 1.5f,
        panX = 0f,
        panY = 0f,
      )
    assertNotNull(rect)
    assertTrue("El toque dentro de la caja activa debe quedar aislado del paneo", rect!!.contains(Offset(500f, 460f)))
    assertFalse("El toque lejos de la caja debe seguir fuera del rectángulo activo", rect.contains(Offset(20f, 1380f)))

    var currentBox by mutableStateOf(box)
    var quickBoldFired = false
    var pickedRangeColor: Int? = null
    composeRule.setContent {
      NextScanTheme(darkTheme = false, glassTier = GlassTier.REAL) {
        val haze = remember { HazeState() }
        CompositionLocalProvider(LocalBackdropHazeState provides haze) {
          ComposerInlineFormatBar(
            layer = currentBox,
            availableFonts = listOf(defaultFont),
            selectedFont = defaultFont,
            detectedInkRgb = 0x111114,
            useSampledPaper = false,
            canSplitIntoPages = false,
            onSelectFont = {},
            onOpenAddFontDialog = {},
            onUpdateTextBox = { _, transform -> currentBox = transform(currentBox) },
            onToggleUseSampledPaper = {},
            onSplitIntoPages = {},
            onDoneEditing = {},
            inlineSelection = TextRange(9, 16),
          )
          RangeSelectionActionBar(
            lineCount = 1,
            offset = IntOffset(0, 180),
            maxWidth = 340.dp,
            onEdit = {},
            onErase = {},
            onCopy = {},
            onQuickBold = { quickBoldFired = true },
            onQuickColor = { pickedRangeColor = it },
            onCancel = {},
          )
        }
      }
    }

    composeRule.onNodeWithTag("badge_seleccion_parcial_inline").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_burbuja_negrita").performClick()
    composeRule.waitForIdle()
    assertFalse("La negrita global de la caja no debe alterarse al formatear un tramo", currentBox.isBold)
    assertTrue(TextSpanStyleEngine.isRangeBold(currentBox.text, currentBox.richSpans, 9, 16, false, false, 0x111114))

    composeRule.onNodeWithTag("btn_burbuja_cursiva").performClick()
    composeRule.waitForIdle()
    assertFalse("La cursiva global no debe alterarse al formatear un tramo", currentBox.isItalic)
    assertTrue(TextSpanStyleEngine.isRangeItalic(currentBox.text, currentBox.richSpans, 9, 16, false, false, 0x111114))

    composeRule.onNodeWithTag("btn_rango_negrita").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("btn_rango_color").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("menu_rango_color_rojo").performClick()
    composeRule.waitForIdle()
    assertTrue(quickBoldFired)
    assertEquals(0xDC2626, pickedRangeColor)
  }

  @Test
  fun accionRapidaRangoOcrCreaCajaEstilizadaConParcheDebajo() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val catalog = PdfFontCatalogManager(context)
    val state = DirectStudioStateHolder(1, listOf(defaultFont), false, true)
    val line =
      DetectedPdfTextLine(
        text = "Cláusula importante de prueba",
        xNorm = 0.10f, yNorm = 0.22f, widthNorm = 0.68f, heightNorm = 0.03f,
        fontSizePt = 12f, lineSpacingPt = 14.4f, charSpacingPt = 0f, wordSpacingPt = 0f,
        colorRgb = 0x111114, isBold = false, isItalic = false, fontFamily = "Helvetica", familyClass = "sans",
      )
    applyOcrRangeQuickStyle(
      state = state, fontCatalog = catalog, detectedLines = listOf(line),
      selection = OcrFragmentSelection(OcrTextAnchor(0, 9), OcrTextAnchor(0, 19)),
      forceBold = true, forceTextRgb = 0x1D4ED8,
    )
    val created = state.layers.filterIsInstance<PageComposerLayer.TextBox>().firstOrNull { !it.isErasePatch }
    assertNotNull(created)
    assertTrue(created!!.isBold)
    assertEquals(0x1D4ED8, created.textRgb)
    assertTrue(state.layers.any { it is PageComposerLayer.TextBox && it.isErasePatch })
  }

  @Test
  fun panelCapasMuestraTiradorArrastre48DpYReordenaConUnSoloPasoUndo() {
    val state = DirectStudioStateHolder(1, listOf(defaultFont), false, true)
    val patch = PageComposerLayer.TextBox("erase_1", 0.1f, 0.1f, 0.3f, 0.05f, "", coverBackground = true, isErasePatch = true)
    val layerA = PageComposerLayer.TextBox("layer_a", 0.1f, 0.2f, 0.4f, 0.08f, "Capa A")
    val layerB = PageComposerLayer.TextBox("layer_b", 0.1f, 0.35f, 0.4f, 0.08f, "Capa B")
    val layerC = PageComposerLayer.TextBox("layer_c", 0.1f, 0.50f, 0.4f, 0.08f, "Capa C")
    state.commitLayers(listOf(layerA, patch, layerB, layerC), selectId = "layer_c", recordHistory = false)
    val undoBefore = state.history.canUndo

    state.beginHistoryGesture()
    assertTrue(moveVisibleLayerTopDown(state, 0, 1))
    assertTrue(moveVisibleLayerTopDown(state, 1, 2))
    state.commitHistoryGesture()
    assertEquals(listOf("erase_1", "layer_c", "layer_a", "layer_b"), state.layers.map { it.id })
    assertTrue(state.history.canUndo)
    state.history = requireNotNull(state.history.undo())
    assertEquals(listOf("layer_a", "erase_1", "layer_b", "layer_c"), state.layers.map { it.id })
    assertEquals(undoBefore, state.history.canUndo)

    reorderLayerById(state, "layer_a", +1)
    assertEquals(listOf("erase_1", "layer_b", "layer_a", "layer_c"), state.layers.map { it.id })

    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassTier = GlassTier.REAL) {
        ComposerLayersSideDrawer(
          visible = true, layers = state.layers, selectedLayerId = "layer_a",
          lockedLayerIds = emptySet(), hiddenLayerIds = emptySet(), detectedLineCount = 4, detectedImageCount = 1,
          onSelectLayer = {}, onToggleVisibility = {}, onToggleLock = {}, onBringForward = {},
          onSendBackward = {}, onDuplicate = {}, onReplace = {}, onDelete = {},
          onStartMultiSelect = {}, onDismiss = {},
        )
      }
    }
    composeRule.onNodeWithTag("tirador_arrastre_capa_layer_a").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("tirador_arrastre_capa_layer_b").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("btn_capa_subir").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("btn_capa_bajar").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
  }

  @Test
  fun cristalVivoEsMasTranslucidoEnRealLiteYSheetCumpliendoWcag21Aa() {
    assertTrue(NextScanGlassPalette.windowsLiquidTint(true).alpha <= 0.60f)
    assertTrue(NextScanGlassPalette.windowsLiquidTint(false).alpha <= 0.58f)
    assertTrue(NextScanGlassPalette.DARK_TINT_REAL.alpha <= 0.62f)
    assertTrue(NextScanGlassPalette.LIGHT_TINT_REAL.alpha <= 0.60f)
    assertTrue(NextScanGlassPalette.DARK_FALLBACK_LITE.alpha <= 0.80f)
    assertTrue(NextScanGlassPalette.LIGHT_FALLBACK_LITE.alpha <= 0.82f)

    val darkRealWorst = NextScanGlassPalette.compositeOver(NextScanGlassPalette.DARK_TINT_REAL, Color.White)
    val darkWinWorst = NextScanGlassPalette.compositeOver(NextScanGlassPalette.windowsLiquidTint(true), Color.White)
    val lightRealWorst = NextScanGlassPalette.compositeOver(NextScanGlassPalette.LIGHT_TINT_REAL, Color.Black)
    val lightWinWorst = NextScanGlassPalette.compositeOver(NextScanGlassPalette.windowsLiquidTint(false), Color.Black)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_PRIMARY, darkRealWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_SECONDARY, darkRealWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_PRIMARY, darkWinWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_SECONDARY, darkWinWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_PRIMARY, lightRealWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_SECONDARY, lightRealWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_PRIMARY, lightWinWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_SECONDARY, lightWinWorst) >= 4.5)

    var realSheetColor = Color.Unspecified
    var flatSheetColor = Color.Unspecified
    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassTier = GlassTier.REAL) {
        realSheetColor = nextScanSheetContainerColor()
        CompositionLocalProvider(LocalGlassTier provides GlassTier.FLAT) {
          flatSheetColor = nextScanSheetContainerColor()
        }
      }
    }
    composeRule.waitForIdle()
    assertTrue("ModalBottomSheet en REAL debe ser translúcido (< 0.85f)", realSheetColor.alpha < 0.85f)
    assertEquals("ModalBottomSheet en FLAT debe mantenerse 100 % opaco", 1f, flatSheetColor.alpha, 0.001f)
  }
}
