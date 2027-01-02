package com.nextscan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.domain.model.TextSpanStyleEngine
import com.nextscan.app.ui.components.ComposerFocusedTextCard
import com.nextscan.app.ui.components.DirectStudioFontActions
import com.nextscan.app.ui.components.DirectStudioStateHolder
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.applyOcrRangeQuickStyle
import com.nextscan.app.ui.components.computeFloatingPillPlacement
import com.nextscan.app.ui.components.computeOffsetHandlePlacement
import com.nextscan.app.ui.components.computeRotationHandleBounds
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
 * Suite de pruebas `v2.7.2` que valida:
 * 1. Familias tipográficas multi-peso reales (`FontListFontFamily`) para negrita/cursiva y botón `Aa`.
 * 2. Posicionamiento inteligente libre de colisiones entre barra flotante, sujetador y rotación.
 * 3. Transparencia al reubicar párrafos, cabecera `360 dp` (`?` >= 48 dp) y apertura PDF `octet-stream`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanSmartControlsAndBoldV272Test {
  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun familiasMultiPesoYFormatoParcialNegritaYMayusculasFuncionan() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val catalog = PdfFontCatalogManager(ctx)

    // Arimo, Tinos y Carlito exponen Regular + Bold reales; Cousine solo Regular (para síntesis automática)
    listOf(
      PdfFontCatalogManager.BUNDLED_ARIMO,
      PdfFontCatalogManager.BUNDLED_TINOS,
      PdfFontCatalogManager.BUNDLED_CARLITO,
    ).forEach { desc ->
      val fam = catalog.loadComposeFontFamily(desc, bold = false)
      assertTrue("${desc.displayName} debe ser FontListFontFamily", fam is FontListFontFamily)
      val weights = (fam as FontListFontFamily).fonts.map { it.weight }
      assertTrue("${desc.displayName} debe incluir peso Normal", weights.contains(FontWeight.Normal))
      assertTrue("${desc.displayName} debe incluir peso Bold", weights.contains(FontWeight.Bold))
    }
    val cousineFam = catalog.loadComposeFontFamily(PdfFontCatalogManager.BUNDLED_COUSINE, bold = false)
    assertTrue("Cousine debe ser FontListFontFamily", cousineFam is FontListFontFamily)
    assertEquals(
      "Cousine debe registrar solo Normal para que Compose sintetice Bold sin anularlo",
      listOf(FontWeight.Normal),
      (cousineFam as FontListFontFamily).fonts.map { it.weight },
    )

    val initialText = "cláusula clave del contrato"
    val selStart = initialText.indexOf("clave")
    val selEnd = selStart + "clave".length
    var selection by mutableStateOf(TextRange(selStart, selEnd))
    var layer by mutableStateOf(
      PageComposerLayer.TextBox(
        id = "capa_v272_bold", xNorm = 0.08f, yNorm = 0.14f, widthNorm = 0.80f, heightNorm = 0.12f,
        text = initialText, fontId = PdfFontCatalogManager.BUNDLED_ARIMO.id, fontSizePt = 13f, textRgb = 0x111114,
      ),
    )

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          ComposerFocusedTextCard(
            layer = layer, resolveTextFont = { catalog.loadComposeFontFamily(PdfFontCatalogManager.BUNDLED_ARIMO) },
            inlineSelection = selection,
            onTextChange = { layer = layer.copy(text = it) },
            onSelectionChange = { selection = it },
            onExtractSelectionToBox = {}, onDoneEditing = {},
            onUpdateLayerStyle = { fn -> layer = fn(layer) },
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("btn_quick_frag_bold").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("btn_quick_frag_case").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    composeRule.waitForIdle()
    assertEquals("Primer toque en 'clave' debe aplicar Tipo Título", "cláusula Clave del contrato", layer.text)

    composeRule.onNodeWithTag("btn_quick_frag_case").performClick()
    composeRule.waitForIdle()
    assertEquals("Segundo toque en 'Clave' debe pasar a MAYÚSCULAS", "cláusula CLAVE del contrato", layer.text)
    val annotated =
      TextSpanStyleEngine.toAnnotatedString(layer.text, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb, 14f)
    assertTrue(
      "El tramo seleccionado debe llevar SpanStyle con FontWeight.Bold",
      annotated.spanStyles.any { it.start == selStart && it.end == selEnd && it.item.fontWeight == FontWeight.Bold },
    )
    assertEquals("La selección debe permanecer activa tras cambiar mayúsculas", TextRange(selStart, selEnd), selection)

    // También valida applyOcrRangeQuickStyle sobre una palabra parcial: activa negrita y ensancha la caja (+14 %)
    val line =
      DetectedPdfTextLine(
        xNorm = 0.10f, yNorm = 0.25f, widthNorm = 0.50f, heightNorm = 0.03f,
        fontSizePt = 12f, lineSpacingPt = 14.5f, charSpacingPt = 0f, wordSpacingPt = 0f,
        colorRgb = 0x111114, fontFamily = "Arimo", familyClass = "sans",
        isBold = false, isItalic = false, text = "Estimado cliente presente",
      )
    val state =
      DirectStudioStateHolder(
        initialPage = 1,
        initialFonts = PdfFontCatalogManager.BUNDLED_FONTS,
        isNewBlankDocument = false,
        initialGuideDismissed = true,
      )
    val range = OcrFragmentSelection(OcrTextAnchor(0, 9), OcrTextAnchor(0, 16))
    val expectedSliceW = 0.50f * (7f / line.text.length.toFloat())
    applyOcrRangeQuickStyle(state, catalog, listOf(line), range, forceBold = null)
    val created = state.layers.filterIsInstance<PageComposerLayer.TextBox>().firstOrNull { !it.isErasePatch }
    assertNotNull(created)
    assertTrue("Debe alternar negrita a true", created!!.isBold)
    assertTrue("Debe ensanchar la caja parcial para no partir la palabra en negrita", created.widthNorm > expectedSliceW * 1.10f)
  }

  @Test
  fun posicionamientoInteligenteEvitaColisionesConSujetadorYRotacion() {
    val scenarios =
      listOf(
        // (left, top, width, height, rotatable)
        Triple(Rect(100f, 220f, 220f, 270f), true, "centro_rotable"),
        Triple(Rect(100f, 10f, 220f, 60f), true, "borde_superior_rotable"),
        Triple(Rect(100f, 560f, 220f, 610f), true, "borde_inferior_rotable"),
        Triple(Rect(10f, 10f, 110f, 55f), false, "esquina_sup_izq"),
        Triple(Rect(240f, 570f, 350f, 620f), false, "esquina_inf_der"),
      )
    val containerW = 360f
    val containerH = 640f
    val pillW = 260f
    val pillH = 52f
    val gap = 12f
    val edge = 8f
    val touchR = 24f

    scenarios.forEach { (box, rotatable, label) ->
      val rotRect =
        if (rotatable) {
          computeRotationHandleBounds(
            boxLeftPx = box.left, boxTopPx = box.top, boxWidthPx = box.width, boxHeightPx = box.height,
            containerWidthPx = containerW, currentAngleDeg = 0f,
            hitHalfPx = touchR, stemGapPx = 30f, badgeOffsetX = 26f, badgeWidthPx = 54f,
          )
        } else null

      val handlePlacement =
        computeOffsetHandlePlacement(
          targetLeftPx = box.left, targetTopPx = box.top, targetWidthPx = box.width, targetHeightPx = box.height,
          containerWidthPx = containerW, containerHeightPx = containerH,
          touchRadiusPx = touchR, stemGapPx = 48f, edgeMarginPx = 6f, avoidRects = listOfNotNull(rotRect),
        )
      if (rotRect != null) {
        assertFalse("[$label] El sujetador no debe solapar la manija de rotación", handlePlacement.occupiedRect.overlaps(rotRect))
      }

      val forbidden = listOfNotNull(rotRect, handlePlacement.occupiedRect)
      val pillPos =
        computeFloatingPillPlacement(
          targetLeftPx = box.left, targetTopPx = box.top, targetWidthPx = box.width, targetHeightPx = box.height,
          pillWidthPx = pillW, pillHeightPx = pillH, containerWidthPx = containerW, containerHeightPx = containerH,
          gapPx = gap, edgeMarginPx = edge, preferBelow = rotatable, forbiddenRects = forbidden,
        )
      val pillRect = Rect(pillPos.xPx, pillPos.yPx, pillPos.xPx + pillW, pillPos.yPx + pillH)
      assertTrue("[$label] La barra debe permanecer dentro del ancho", pillRect.left >= edge - 0.5f && pillRect.right <= containerW - edge + 0.5f)
      assertTrue("[$label] La barra debe permanecer dentro del alto", pillRect.top >= edge - 0.5f && pillRect.bottom <= containerH - edge + 0.5f)
      assertFalse("[$label] La barra no debe tapar el sujetador desplazado", pillRect.overlaps(handlePlacement.occupiedRect))
      if (rotRect != null) {
        assertFalse("[$label] La barra no debe tapar la manija de rotación", pillRect.overlaps(rotRect))
      }
    }
  }

  @Test
  fun parrafoReubicadoUsaFondoTransparenteCabeceraRespeta48DpYParserAceptaPdfOctetStream() {
    val origin = PdfOriginRect(0.10f, 0.20f, 0.60f, 0.08f)
    val movedBox =
      PageComposerLayer.TextBox(
        id = "movido", xNorm = 0.22f, yNorm = 0.42f, widthNorm = 0.60f, heightNorm = 0.08f,
        text = "Párrafo movido", coverBackground = true, coverRgb = 0xFFFFFF, originBounds = origin,
      )
    assertTrue(DirectStudioFontActions.hasMovedFromOriginBounds(movedBox))
    val expanded = DirectStudioFontActions.expandOriginEraseLayers(listOf(movedBox))
    assertEquals(2, expanded.size)
    val patch = expanded[0] as PageComposerLayer.TextBox
    val content = expanded[1] as PageComposerLayer.TextBox
    assertTrue("El parche en originBounds debe cubrir con tono papel", patch.isErasePatch && patch.coverBackground)
    assertFalse("El párrafo reubicado debe exportarse con fondo transparente", content.coverBackground)

    // Verifica que IncomingIntentParser acepte PDFs con octet-stream pero siga rechazando HTML y binarios
    val octetPdf = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://descargas/escrito.pdf"), "application/octet-stream")
    val parsedPdf = IncomingIntentParser.parse(octetPdf)
    assertTrue("Debe aceptar .pdf con application/octet-stream", parsedPdf is IncomingSharePayload.PdfUris)

    val htmlIntent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://ejemplo/index.html"), "text/html")
    assertNull("Debe rechazar text/html", IncomingIntentParser.parse(htmlIntent))
    assertEquals(Intent.ACTION_VIEW, htmlIntent.action)

    val binIntent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://descargas/datos.bin"), "application/octet-stream")
    assertNull("Debe rechazar .bin con application/octet-stream", IncomingIntentParser.parse(binIntent))
    assertEquals(Intent.ACTION_VIEW, binIntent.action)

    // Cabecera 360 dp: el botón '?' debe tener >= 48 dp y quedar accesible
    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.width(360.dp)) {
          PageComposerHeaderBar(
            documentName = "Contrato.pdf", detectedLineCount = 4, detectedParagraphCount = 2,
            selectionMode = PageSelectionMode.PARAGRAPHS, page = 1, totalPages = 3,
            onDismiss = {}, onSelectMode = {}, onSelectAllPageText = {}, onChangePage = {},
            onOpenQuickGuide = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    val guideBounds = composeRule.onNodeWithTag("btn_composer_guia").assertIsDisplayed().getUnclippedBoundsInRoot()
    assertTrue("btn_composer_guia debe tener ancho >= 48 dp", (guideBounds.right - guideBounds.left) >= 48.dp)
    assertTrue("btn_composer_guia debe tener alto >= 48 dp", (guideBounds.bottom - guideBounds.top) >= 48.dp)
    val dummyFont = FontFamily.SansSerif
    assertNotNull(dummyFont)
  }
}
