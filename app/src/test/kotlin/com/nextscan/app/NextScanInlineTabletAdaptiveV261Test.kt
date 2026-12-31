package com.nextscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.components.ComposerFloatingActionPill
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.computeInlineFocusCamera
import com.nextscan.app.ui.theme.NextScanTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas adaptativas para tablet / pantalla ancha (`840 dp`): garantiza anchos máximos
 * equilibrados en barra de formato y cabecera, zoom moderado y objetivos táctiles `>= 48 dp`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w840dp-h1080dp-xhdpi")
class NextScanInlineTabletAdaptiveV261Test {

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
  fun barraFormatoYCabeceraRespetanAnchoMaximoCentradoEnTablet840Dp() {
    val layer = PageComposerLayer.TextBox(text = "Contrato en tablet", fontSizePt = 12f)
    var densityValue = 2f
    var showInlineBar by mutableStateOf(false)

    composeRule.setContent {
      densityValue = LocalDensity.current.density
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          if (!showInlineBar) {
            PageComposerHeaderBar(
              documentName = "Contrato_Corporativo.pdf",
              detectedLineCount = 18,
              detectedParagraphCount = 4,
              selectionMode = PageSelectionMode.PARAGRAPHS,
              page = 1,
              totalPages = 5,
              onDismiss = {}, onSelectMode = {}, onSelectAllPageText = {}, onChangePage = {},
              canUndo = true, canRedo = true, onUndo = {}, onRedo = {},
              applicableCount = 1, onConfirmApply = {}, onOpenQuickGuide = {},
            )
          } else {
            ComposerInlineFormatBar(
              layer = layer,
              availableFonts = listOf(sampleFont),
              selectedFont = sampleFont,
              detectedInkRgb = 0x111114,
              useSampledPaper = true,
              canSplitIntoPages = true,
              onSelectFont = {}, onOpenAddFontDialog = {}, onUpdateTextBox = { _, _ -> },
              onToggleUseSampledPaper = {}, onSplitIntoPages = {}, onDoneEditing = {},
            )
          }
        }
      }
    }
    composeRule.waitForIdle()
    val headerWidthDp = composeRule.onNodeWithTag("cabecera_cristal_compositor").fetchSemanticsNode().boundsInRoot.width / densityValue
    assertTrue("La cabecera en tablet debe acotarse a <= 1040 dp (actual=$headerWidthDp)", headerWidthDp <= 1041f)
    composeRule.onNodeWithText("Párrafos", substring = true).assertIsDisplayed()

    showInlineBar = true
    composeRule.waitForIdle()
    val barNode = composeRule.onNodeWithTag("barra_formato_inline").assertIsDisplayed().fetchSemanticsNode()
    val barWidthDp = barNode.boundsInRoot.width / densityValue
    assertTrue("La barra de formato en tablet debe acotarse a <= 860 dp (actual=$barWidthDp)", barWidthDp <= 861f)
    composeRule.onNodeWithTag("btn_listo_inline_texto").assertHeightIsAtLeast(48.dp)
  }

  @Test
  fun tabletUsaZoomModeradoYCapsulaConObjetivosCompletos48Dp() {
    val body = PageComposerLayer.TextBox(text = "Párrafo", fontSizePt = 16f, xNorm = 0.1f, yNorm = 0.35f, widthNorm = 0.8f, heightNorm = 0.08f)
    val cam = computeInlineFocusCamera(
      layer = body,
      fittedRect = Rect(240f, 40f, 1440f, 1740f),
      viewport = IntSize(1680, 1800),
      cursorLocalCenterY = 20f,
      currentZoom = 1f,
      isCompactWidth = false,
    )
    assertTrue("En tablet con letra >= 14 pt no debe sobre-acercar (zoom=${cam.zoom})", cam.zoom <= 1.05f)

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          ComposerFloatingActionPill(
            selectedLayer = body,
            isInteracting = false,
            isLocked = false,
            hasDetectedText = true,
            selectionMode = PageSelectionMode.PARAGRAPHS,
            canBringForward = true,
            canSendBackward = true,
            targetLeftPx = 300f, targetTopPx = 300f, targetWidthPx = 600f, targetHeightPx = 120f,
            containerWidthPx = 1680f, containerHeightPx = 1800f,
            onEditText = {}, onOpenStyle = {}, onSelectMode = {}, onSelectAllPageText = {},
            onDuplicate = {}, onDelete = {}, onToggleLock = {}, onBringForward = {}, onSendBackward = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    listOf("btn_pill_editar", "btn_pill_estilo", "btn_pill_alcance", "btn_pill_duplicar", "btn_pill_eliminar", "btn_pill_mas").forEach { tag ->
      composeRule.onNodeWithTag(tag)
        .assertIsDisplayed()
        .assertWidthIsAtLeast(48.dp)
        .assertHeightIsAtLeast(48.dp)
    }
  }
}
