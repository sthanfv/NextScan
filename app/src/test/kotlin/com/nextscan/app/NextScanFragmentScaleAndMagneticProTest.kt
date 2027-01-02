package com.nextscan.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.storage.DirectStudioDraftCodec
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.TextSpanStyleEngine
import com.nextscan.app.ui.components.ComposerCanvaTextEditorOverlay
import com.nextscan.app.ui.components.ComposerInlineSpanActions
import com.nextscan.app.ui.components.DirectStudioAutoSaveController
import com.nextscan.app.ui.components.NormalizedBounds
import com.nextscan.app.ui.components.PrecisionPageMagnifier
import com.nextscan.app.ui.components.SmartGuideKind
import com.nextscan.app.ui.components.snapMoveToMagneticGuides
import com.nextscan.app.ui.components.snapResizeToMagneticGuides
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de escala por fragmento (modelo, borrador, autoguardado y PDF vectorial),
 * barra flotante rápida de formato en el editor visual, guías magnéticas entre bloques y
 * lupa + HUD de ubicación en el lienzo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanFragmentScaleAndMagneticProTest {
  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun fragmentFontScalePersistsAndExportsScaledVectorPdf() {
    val base =
      PageComposerLayer.TextBox(
        id = "tb_scale_1",
        xNorm = 0.08f,
        yNorm = 0.12f,
        widthNorm = 0.78f,
        heightNorm = 0.14f,
        text = "Resaltar ANTECEDENTES importantes",
        fontSizePt = 12f,
      )
    val wordRange = TextRange(9, 21) // "ANTECEDENTES"
    val sigBefore = DirectStudioAutoSaveController.computeLayersSignature(listOf(base))

    val styled =
      ComposerInlineSpanActions.stepFontScale(
        ComposerInlineSpanActions.toggleBold(base, wordRange),
        wordRange,
        delta = 0.30f,
      )
    val sigAfter = DirectStudioAutoSaveController.computeLayersSignature(listOf(styled))
    assertNotEquals("Cambiar fontScale debe invalidar la firma SHA-256 de autoguardado", sigBefore, sigAfter)
    assertEquals(1.30f, ComposerInlineSpanActions.effectiveFontScale(styled, wordRange), 0.01f)
    assertEquals(1.00f, ComposerInlineSpanActions.effectiveFontScale(styled, TextRange(0, 8)), 0.01f)

    // Ida y vuelta por borrador JSON
    val (encoded, skipped) = DirectStudioDraftCodec.encodeLayers(listOf(styled))
    assertEquals(0, skipped)
    val decoded = DirectStudioDraftCodec.decodeLayers(encoded).single() as PageComposerLayer.TextBox
    assertEquals(1, decoded.richSpans.size)
    assertEquals(1.30f, decoded.richSpans.single().fontScale ?: 0f, 0.01f)
    assertEquals(true, decoded.richSpans.single().isBold)

    // AnnotatedString con baseFontSp aplica tamaño proporcional al tramo
    val annotated =
      TextSpanStyleEngine.toAnnotatedString(
        text = decoded.text,
        spans = decoded.richSpans,
        baseBold = decoded.isBold,
        baseItalic = decoded.isItalic,
        baseRgb = decoded.textRgb,
        baseFontSp = 16f,
      )
    assertTrue("AnnotatedString debe emitir tamaño escalado para el tramo", annotated.spanStyles.any { it.item.fontSize.value > 20f })

    // Exportación vectorial PDF real con tamaños distintos (12.00 Tf y 15.60 Tf)
    val composedPdf =
      LocalPdfVectorWriter.assemblePages(
        listOf(
          LocalPdfVectorWriter.VectorPageSpec(
            widthPt = 595f,
            heightPt = 842f,
            backgroundJpeg = null,
            layers = listOf(decoded),
          ),
        ),
      )
    val streamText = extractAllPdfStreamsText(composedPdf)
    assertTrue("El flujo PDF debe contener el tamaño base 12.00 Tf", streamText.contains("12.00 Tf"))
    assertTrue("El flujo PDF debe contener el tamaño escalado 15.60 Tf", streamText.contains("15.60 Tf"))
  }

  @Test
  fun floatingQuickFragmentBarFormatsOnlySelectedRangeAndMeets48dp() {
    var activeBox by mutableStateOf(
      PageComposerLayer.TextBox(
        id = "tb_quick_ui",
        xNorm = 0.08f,
        yNorm = 0.14f,
        widthNorm = 0.80f,
        heightNorm = 0.12f,
        text = "ANTECEDENTES del caso",
        fontSizePt = 13f,
      ),
    )
    val selectedWord = TextRange(0, 12)

    composeRule.setContent {
      NextScanTheme {
        ComposerCanvaTextEditorOverlay(
          layer = activeBox,
          resolveTextFont = { FontFamily.SansSerif },
          inlineSelection = selectedWord,
          onTextChange = { next -> activeBox = activeBox.copy(text = next) },
          onSelectionChange = {},
          onExtractSelectionToBox = {},
          onDoneEditing = {},
          onUpdateLayerStyle = { fn -> activeBox = fn(activeBox) },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("barra_rapida_fragmento_canva").assertIsDisplayed()
    val quickTags =
      listOf(
        "btn_quick_frag_bold",
        "btn_quick_frag_italic",
        "btn_quick_frag_scale_down",
        "btn_quick_frag_scale_reset",
        "btn_quick_frag_scale_up",
      )
    quickTags.forEach { tag ->
      val bounds = composeRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
      assertTrue("Control $tag debe medir >= 48 dp de ancho (actual ${bounds.width})", bounds.width.value >= 47.5f)
      assertTrue("Control $tag debe medir >= 48 dp de alto (actual ${bounds.height})", bounds.height.value >= 47.5f)
    }

    composeRule.onNodeWithTag("btn_quick_frag_bold").performClick()
    composeRule.onNodeWithTag("btn_quick_frag_italic").performClick()
    composeRule.onNodeWithTag("btn_quick_frag_scale_up").performClick()
    composeRule.onNodeWithTag("btn_quick_frag_scale_up").performClick()
    composeRule.waitForIdle()

    assertFalse("El cuadro completo no debe volverse negrita al formatear solo el fragmento", activeBox.isBold)
    assertFalse("El cuadro completo no debe volverse cursiva al formatear solo el fragmento", activeBox.isItalic)
    val span = activeBox.richSpans.single()
    assertEquals(0, span.start)
    assertEquals(12, span.end)
    assertEquals(true, span.isBold)
    assertEquals(true, span.isItalic)
    assertEquals(1.20f, span.fontScale ?: 0f, 0.01f)
    composeRule.onNodeWithText("120%").assertIsDisplayed()

    // Restablecer escala a 100 % preservando negrita y cursiva
    composeRule.onNodeWithTag("btn_quick_frag_scale_reset").performClick()
    composeRule.waitForIdle()
    val afterReset = activeBox.richSpans.single()
    assertNull("Restablecer escala debe limpiar fontScale a null (100 %)", afterReset.fontScale)
    assertEquals(true, afterReset.isBold)
    assertEquals(true, afterReset.isItalic)
  }

  @Test
  fun magneticGuidesSnapToPeerBlocksAndResizeEdgesWithFreedomOutsideBand() {
    val peer = NormalizedBounds(xNorm = 0.20f, yNorm = 0.25f, widthNorm = 0.42f, heightNorm = 0.10f)

    // Imantar borde izquierdo y tope superior a otro bloque vecino
    val snappedPeer =
      snapMoveToMagneticGuides(
        rawX = 0.205f,
        rawY = 0.252f,
        widthNorm = 0.30f,
        heightNorm = 0.08f,
        referenceBounds = listOf(peer),
      )
    assertEquals(0.20f, snappedPeer.xNorm, 0.0005f)
    assertEquals(0.25f, snappedPeer.yNorm, 0.0005f)
    assertTrue(snappedPeer.snappedPeerX)
    assertTrue(snappedPeer.snappedPeerY)
    assertTrue(snappedPeer.hasAnySnap)
    assertEquals("Alineado", snappedPeer.snapLabelEs)
    assertTrue(snappedPeer.verticalGuides.any { it.kind == SmartGuideKind.PEER_EDGE })
    assertTrue(snappedPeer.horizontalGuides.any { it.kind == SmartGuideKind.PEER_EDGE })

    // Imantar centros verticales (peer centerY = 0.30 -> targetY = 0.26 para h = 0.08)
    val snappedCenterPeer =
      snapMoveToMagneticGuides(
        rawX = 0.205f,
        rawY = 0.258f,
        widthNorm = 0.30f,
        heightNorm = 0.08f,
        referenceBounds = listOf(peer),
      )
    assertEquals(0.26f, snappedCenterPeer.yNorm, 0.0005f)
    assertTrue(snappedCenterPeer.horizontalGuides.any { it.kind == SmartGuideKind.PEER_CENTER })

    // Fuera de la banda de atracción conserva libertad total
    val freeMove =
      snapMoveToMagneticGuides(
        rawX = 0.28f,
        rawY = 0.42f,
        widthNorm = 0.22f,
        heightNorm = 0.07f,
        referenceBounds = listOf(peer),
      )
    assertEquals(0.28f, freeMove.xNorm, 0.0005f)
    assertEquals(0.42f, freeMove.yNorm, 0.0005f)
    assertFalse(freeMove.hasAnySnap)

    // Redimensionar el borde derecho se imanta al borde derecho del bloque vecino (0.62)
    val resizedPeer =
      snapResizeToMagneticGuides(
        xNorm = 0.20f,
        yNorm = 0.44f,
        rawWidth = 0.413f,
        rawHeight = 0.08f,
        referenceBounds = listOf(peer),
      )
    assertEquals(0.42f, resizedPeer.widthNorm, 0.0005f)
    assertTrue(resizedPeer.snappedPeerX)
    assertTrue(resizedPeer.verticalGuides.any { it.kind == SmartGuideKind.PEER_EDGE })
  }

  @Test
  fun precisionMagnifierDisplaysLiveSnapHudAndAvoidsTopOverlap() {
    val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
    var focusY by mutableStateOf(0.50f)

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          PrecisionPageMagnifier(
            pageBitmap = bmp,
            focusXNorm = 0.50f,
            focusYNorm = focusY,
            accentColor = Color(0xFF0A84FF),
            snapLabel = "Centrado H",
            isSnapped = true,
            snappedAccentColor = Color(0xFF7C3AED),
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("lupa_precision_lienzo").assertIsDisplayed()
    val hudCenterBounds = composeRule.onNodeWithTag("hud_ubicacion_lienzo").assertIsDisplayed().getUnclippedBoundsInRoot()
    composeRule.onNodeWithText("Centrado H · X 50% · Y 50%").assertIsDisplayed()

    // Al subir el elemento cerca del borde superior, el HUD baja automáticamente para no taparlo
    focusY = 0.10f
    composeRule.waitForIdle()
    val hudTopDragBounds = composeRule.onNodeWithTag("hud_ubicacion_lienzo").assertIsDisplayed().getUnclippedBoundsInRoot()
    assertTrue(
      "Cuando el usuario arrastra arriba, el HUD debe bajar (centerTop=${hudCenterBounds.top}, topDragTop=${hudTopDragBounds.top})",
      hudTopDragBounds.top > hudCenterBounds.top,
    )
    bmp.recycle()
  }

  private fun extractAllPdfStreamsText(pdfBytes: ByteArray): String {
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
