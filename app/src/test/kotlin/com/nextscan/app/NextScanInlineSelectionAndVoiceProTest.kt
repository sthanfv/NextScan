package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.speech.tts.Voice
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.pdf.PdfReadAloudController
import com.nextscan.app.data.pdf.PdfReadAloudState
import com.nextscan.app.data.pdf.PdfTtsVoiceOption
import com.nextscan.app.data.pdf.RawTtsVoiceInfo
import com.nextscan.app.data.pdf.rankOfflineTtsVoices
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.components.DirectPageInteractiveCanvas
import com.nextscan.app.ui.components.ViewerReadAloudBar
import com.nextscan.app.ui.components.ViewerTtsProActions
import com.nextscan.app.ui.components.buildHighlightedTtsSentence
import com.nextscan.app.ui.theme.NextScanTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas de regresión para:
 * 1. Aislamiento táctil de las 2 gotas azules nativas de Android al pasar a edición en línea en el editor.
 * 2. Motor y barra de Lectura en Voz Alta modo audiolibro offline (voces, tono, frases y resaltado vivo).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanInlineSelectionAndVoiceProTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `al entrar en edicion en linea el lienzo no roba pulsacion larga ni doble toque ni arrastre de las 2 gotas`() {
    val pageBmp = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
    val textLayer =
      PageComposerLayer.TextBox(
        id = "capa_texto_1",
        xNorm = 0.10f,
        yNorm = 0.18f,
        widthNorm = 0.80f,
        heightNorm = 0.16f,
        text = "Contrato de servicios profesionales firmado hoy en la ciudad.",
        fontSizePt = 14f,
      )
    var editingId by mutableStateOf<String?>(null)
    var selectedId by mutableStateOf<String?>(textLayer.id)
    var longPressCalls = 0
    var clearedSelectionCalls = 0

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.size(width = 390.dp, height = 640.dp)) {
          DirectPageInteractiveCanvas(
            pageNumber = 1,
            pageBmp = pageBmp,
            detectedLines = emptyList(),
            showLineGuides = false,
            layers = listOf(textLayer),
            selectedLayerId = selectedId,
            resolveTextFont = { FontFamily.SansSerif },
            onSelectDetectedLine = {},
            onSelectLayer = { next ->
              if (next == null) clearedSelectionCalls++
              selectedId = next
              if (next == null) editingId = null
            },
            onTapSelectedLayer = { editingId = it.id },
            onMoveSelectedNorm = { _, _ -> },
            onResizeSelectedNorm = { _, _ -> },
            editingLayerId = editingId,
            onLongPressPageNorm = { _, _ -> longPressCalls++ },
            autoFocusZoomEnabled = false,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }
    composeRule.waitForIdle()

    // Transición real: primero la hoja abre sin edición activa y luego el usuario entra a editar el párrafo
    composeRule.runOnIdle { editingId = textLayer.id }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("input_inline_lienzo").assertIsDisplayed()
    // Pulsación larga, doble toque y arrastre con 1 dedo dentro del texto NO deben disparar acciones del lienzo
    composeRule.onNodeWithTag("input_inline_lienzo").performTouchInput { longClick(center) }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("input_inline_lienzo").performTouchInput { doubleClick(center) }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("input_inline_lienzo").performTouchInput {
      swipeRight(startX = width * 0.25f, endX = width * 0.75f, durationMillis = 150)
    }
    composeRule.waitForIdle()

    assertEquals("El lienzo no debe robar la pulsación larga mientras se edita texto", 0, longPressCalls)
    assertEquals("Las gestos sobre el texto/gotas no deben cerrar la edición", 0, clearedSelectionCalls)
    composeRule.onNodeWithTag("input_inline_lienzo").assertIsDisplayed()

    // Tocar una zona vacía muy abajo fuera del párrafo sí debe salir de edición limpiamente
    composeRule.onNodeWithTag("input_inline_lienzo").performTouchInput {
      click(Offset(x = center.x, y = height + 360f))
    }
    composeRule.waitForIdle()
    assertTrue("Tocar fuera del cuadro debe permitir cerrar la edición en línea", clearedSelectionCalls >= 1)
    pageBmp.recycle()
  }

  @Test
  fun `clasificador de voces offline prioriza alta calidad sin red y controlador navega frases y tono`() {
    val rawVoices =
      listOf(
        RawTtsVoiceInfo("es-net-hd", Locale.forLanguageTag("es-ES"), Voice.QUALITY_VERY_HIGH, requiresNetwork = true),
        RawTtsVoiceInfo("es-mx-std", Locale.forLanguageTag("es-MX"), Voice.QUALITY_NORMAL, requiresNetwork = false),
        RawTtsVoiceInfo("es-es-hd", Locale.forLanguageTag("es-ES"), Voice.QUALITY_VERY_HIGH, requiresNetwork = false),
        RawTtsVoiceInfo("es-co-hi", Locale.forLanguageTag("es-CO"), Voice.QUALITY_HIGH, requiresNetwork = false),
        RawTtsVoiceInfo("en-us-hd", Locale.US, Voice.QUALITY_VERY_HIGH, requiresNetwork = false),
      )
    val ranked = rankOfflineTtsVoices(rawVoices, preferEnglish = false)
    assertEquals(3, ranked.size)
    assertEquals("es-es-hd", ranked[0].name)
    assertTrue(ranked[0].isHighQuality)
    assertEquals("es-co-hi", ranked[1].name)
    assertEquals("es-mx-std", ranked[2].name)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val controller = PdfReadAloudController(context, preferEnglish = false)
    try {
      controller.setSpeechPitch(0.3f)
      assertEquals(PdfReadAloudController.MIN_PITCH, controller.state.value.speechPitch, 0.001f)
      controller.setSpeechPitch(2.5f)
      assertEquals(PdfReadAloudController.MAX_PITCH, controller.state.value.speechPitch, 0.001f)
      controller.setSpeechPitch(Float.NaN)
      assertEquals(1.0f, controller.state.value.speechPitch, 0.001f)

      controller.startReadingText("Primera oración clara. Segunda oración importante. Tercera oración final.")
      assertEquals(3, controller.state.value.totalSentences)
      assertEquals(0, controller.state.value.currentSentenceIndex)
      controller.nextSentence()
      assertEquals(1, controller.state.value.currentSentenceIndex)
      assertTrue(controller.state.value.activeSentencePreview.contains("Segunda"))
      controller.nextSentence()
      controller.nextSentence()
      assertEquals(2, controller.state.value.currentSentenceIndex)
      controller.previousSentence()
      assertEquals(1, controller.state.value.currentSentenceIndex)
    } finally {
      controller.close()
    }

    val okSpan = buildHighlightedTtsSentence("Hola mundo libre", 5, 10, Color.Blue, Color.White)
    assertEquals(1, okSpan.spanStyles.size)
    assertEquals(5, okSpan.spanStyles.first().start)
    assertEquals(10, okSpan.spanStyles.first().end)
    val safeInvalid = buildHighlightedTtsSentence("Hola", -1, 99, Color.Blue, Color.White)
    assertTrue(safeInvalid.spanStyles.isEmpty())
  }

  @Test
  fun `barra audiolibro TTS expone controles de frases voces tono y objetivos tactiles de 48 dp`() {
    var prevClicks = 0
    var nextClicks = 0
    var selectedPitch = 1.0f
    var selectedVoice = ""
    val voices =
      listOf(
        PdfTtsVoiceOption("es-es-1", "Voz 1 (ES · HD)", "es-ES", true),
        PdfTtsVoiceOption("es-mx-2", "Voz 2 (MX · HD)", "es-MX", true),
      )
    val state =
      PdfReadAloudState(
        isReady = true,
        isSpeaking = true,
        speechRate = 1.25f,
        speechPitch = 1.0f,
        availableVoices = voices,
        selectedVoiceName = "es-es-1",
        currentSentenceIndex = 1,
        totalSentences = 3,
        activeSentencePreview = "Esta oración resalta la palabra activa en tiempo real.",
        activeWordStart = 5,
        activeWordEnd = 12,
      )

    composeRule.setContent {
      NextScanTheme {
        ViewerReadAloudBar(
          ttsState = state,
          onPlayOrResume = {},
          onPause = {},
          onStop = {},
          onSelectRate = {},
          proActions =
            ViewerTtsProActions(
              onPrevSentence = { prevClicks++ },
              onNextSentence = { nextClicks++ },
              onSelectPitch = { selectedPitch = it },
              onSelectVoice = { selectedVoice = it },
            ),
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("visor_tts_frase_activa").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_tts_prev").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("visor_tts_next").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(1, prevClicks)
    assertEquals(1, nextClicks)

    // Desplegar panel de tono y voces offline
    composeRule.onNodeWithTag("visor_tts_btn_voces").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_tts_panel_voces").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_tts_tono_0.85").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("visor_tts_voz_1").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(0.85f, selectedPitch, 0.001f)
    assertEquals("es-mx-2", selectedVoice)
  }
}
