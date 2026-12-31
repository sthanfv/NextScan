package com.nextscan.app

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.ui.components.ComposerRangeSelectionOverlay
import com.nextscan.app.ui.components.LocalRangeHapticSink
import com.nextscan.app.ui.components.RangeSelectionHapticEvent
import com.nextscan.app.ui.components.isRangeHandleInverted
import com.nextscan.app.ui.components.resolveRangeHapticConstant
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.SpanishNextScanStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias y Compose UI para los efectos hápticos progresivos por frontera semántica y el
 * realce visual en vivo de los tiradores táctiles sobre bloques OCR fraccionados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanRangeHapticsAndHighlightTest {
  @get:Rule val composeRule = createComposeRule()

  private fun buildLines(count: Int): List<DetectedPdfTextLine> =
    (0 until count).map { i ->
      DetectedPdfTextLine(
        xNorm = 0.08f,
        yNorm = 0.14f + i * 0.10f,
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
        text = "Párrafo fraccionado línea ${i + 1} del documento oficial",
      )
    }

  @Test
  fun mapeoHapticoRespetaNivelesDeApiYDetectaInversionDeTiradores() {
    // API 34+ (Android 14/15/16): usa constantes modernas SEGMENT_TICK / SEGMENT_FREQUENT_TICK / GESTURE_* / CONFIRM
    assertEquals(
      HapticFeedbackConstants.GESTURE_START,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.DRAG_START, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.SEGMENT_FREQUENT_TICK,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.CHAR_STEP, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.SEGMENT_TICK,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.LINE_CROSS, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.CONFIRM,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.HANDLE_INVERT, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.GESTURE_END,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.DRAG_END, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )

    // API 26 (Android 8.0, minSdk): degradación limpia sin requerir permiso VIBRATE
    assertEquals(
      HapticFeedbackConstants.CLOCK_TICK,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.SELECTION_INIT, Build.VERSION_CODES.O),
    )
    assertEquals(
      HapticFeedbackConstants.VIRTUAL_KEY,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.DRAG_START, Build.VERSION_CODES.O),
    )
    assertEquals(
      HapticFeedbackConstants.CLOCK_TICK,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.LINE_CROSS, Build.VERSION_CODES.O),
    )
    assertEquals(
      HapticFeedbackConstants.CONTEXT_CLICK,
      resolveRangeHapticConstant(RangeSelectionHapticEvent.HANDLE_INVERT, Build.VERSION_CODES.O),
    )

    // Detección exacta de inversión de tiradores
    assertTrue(isRangeHandleInverted(OcrTextAnchor(1, 0), OcrTextAnchor(3, 0), isEndHandle = true))
    assertFalse(isRangeHandleInverted(OcrTextAnchor(4, 0), OcrTextAnchor(3, 0), isEndHandle = true))
    assertTrue(isRangeHandleInverted(OcrTextAnchor(4, 2), OcrTextAnchor(2, 5), isEndHandle = false))
    assertFalse(isRangeHandleInverted(OcrTextAnchor(2, 1), OcrTextAnchor(2, 5), isEndHandle = false))
  }

  @Test
  fun tiradoresEmitenHapticaSemanticaYRealceVisualEnVivoDuranteArrastre() {
    val lines = buildLines(6)
    var activeSelection by mutableStateOf<OcrFragmentSelection?>(null)
    val hapticEvents = ArrayList<RangeSelectionHapticEvent>()
    val readyMatcher = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Listo para arrastrar")
    val draggingMatcher = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Arrastrando tirador")

    composeRule.setContent {
      CompositionLocalProvider(
        LocalRangeHapticSink provides { hapticEvents.add(it) },
        LocalNextScanStrings provides SpanishNextScanStrings,
      ) {
        NextScanTheme {
          Box(modifier = Modifier.fillMaxSize()) {
            ComposerRangeSelectionOverlay(
              detectedLines = lines,
              layers = emptyList(),
              fittedRect = Rect(0f, 0f, 600f, 1000f),
              canvasZoom = 1f,
              primary = Color(0xFF0E7490),
              selection = activeSelection,
              onSelectionChange = { activeSelection = it },
              onEditSelection = {},
              onEraseSelection = {},
              onCopySelection = {},
            )
          }
        }
      }
    }

    // 1. Tocar línea 2 inicializa la selección con háptica SELECTION_INIT y muestra barra contextual
    composeRule.onNodeWithTag("linea_rango_ocr_2").performClick()
    composeRule.waitForIdle()
    assertTrue(RangeSelectionHapticEvent.SELECTION_INIT in hapticEvents)
    composeRule.onNodeWithTag("barra_rango_ocr").assertIsDisplayed()
    composeRule.onNodeWithTag("indicador_rango_activo").assertDoesNotExist()
    composeRule.onNodeWithTag("manija_rango_fin").assert(readyMatcher)

    // 2. Mantener arrastrando hacia abajo sin soltar: activa estado de realce e insignia en vivo
    composeRule.onNodeWithTag("manija_rango_fin").performTouchInput {
      down(center)
      moveBy(Offset(0f, 110f))
      moveBy(Offset(0f, 110f))
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("indicador_rango_activo").assertIsDisplayed()
    composeRule.onNodeWithTag("barra_rango_ocr").assertDoesNotExist()
    composeRule.onNodeWithTag("manija_rango_fin").assert(draggingMatcher)
    assertTrue("Debe emitir DRAG_START al iniciar arrastre", RangeSelectionHapticEvent.DRAG_START in hapticEvents)
    assertTrue("Debe emitir LINE_CROSS al saltar de renglón", RangeSelectionHapticEvent.LINE_CROSS in hapticEvents)

    // 3. Soltar tirador: emite DRAG_END, oculta insignia en vivo y restaura barra contextual
    composeRule.onNodeWithTag("manija_rango_fin").performTouchInput { up() }
    composeRule.waitForIdle()
    assertTrue("Debe emitir DRAG_END al soltar", RangeSelectionHapticEvent.DRAG_END in hapticEvents)
    composeRule.onNodeWithTag("indicador_rango_activo").assertDoesNotExist()
    composeRule.onNodeWithTag("barra_rango_ocr").assertIsDisplayed()
    composeRule.onNodeWithTag("manija_rango_fin").assert(readyMatcher)

    // 4. Arrastre horizontal dentro del renglón -> emite CHAR_STEP
    hapticEvents.clear()
    composeRule.onNodeWithTag("manija_rango_inicio").performTouchInput {
      down(center)
      moveBy(Offset(140f, 0f))
      up()
    }
    composeRule.waitForIdle()
    assertTrue("Arrastre horizontal en renglón debe emitir CHAR_STEP ($hapticEvents)", RangeSelectionHapticEvent.CHAR_STEP in hapticEvents)

    // 5. Cruzar tirador final por encima del inicio -> emite HANDLE_INVERT
    hapticEvents.clear()
    activeSelection = OcrFragmentSelection(OcrTextAnchor(3, 0), OcrTextAnchor(3, lines[3].text.length))
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("manija_rango_fin").performTouchInput {
      down(center)
      moveBy(Offset(0f, -120f))
      moveBy(Offset(0f, -120f))
      up()
    }
    composeRule.waitForIdle()
    assertTrue(
      "Cruzar el tirador por encima del ancla fija debe emitir HANDLE_INVERT ($hapticEvents)",
      RangeSelectionHapticEvent.HANDLE_INVERT in hapticEvents,
    )
  }
}
