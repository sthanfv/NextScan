package com.nextscan.app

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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.data.pdf.PageTextOverflowPlanner
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.ui.components.ComposerOverflowAssistantDialog
import com.nextscan.app.ui.components.ComposerRangeSelectionOverlay
import com.nextscan.app.ui.theme.NextScanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas Compose UI de gestos táctiles reales sobre los tiradores de arrastre de selección OCR
 * (`manija_rango_inicio`, `manija_rango_fin`) y accesibilidad/anti-doble clic del asistente de
 * desbordamiento (ejecutadas con Compose UI Test sobre Robolectric JVM sin requerir emulador ADB).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanRangeDragGestureUiTest {
  @get:Rule val composeRule = createComposeRule()

  private fun buildLines(count: Int, startY: Float = 0.12f, stepY: Float = 0.10f): List<DetectedPdfTextLine> =
    (0 until count).map { i ->
      DetectedPdfTextLine(
        xNorm = 0.08f,
        yNorm = (startY + i * stepY).coerceAtMost(0.90f),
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
        text = "Cláusula número ${i + 1} del contrato revisado en hoja",
      )
    }

  @Test
  fun arrastreTiradorFinHaciaAbajoExpandeSeleccionMultiRenglonEnTiempoReal() {
    val lines = buildLines(count = 6, startY = 0.12f, stepY = 0.10f)
    var activeSelection by mutableStateOf<OcrFragmentSelection?>(null)

    composeRule.setContent {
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

    composeRule.onNodeWithTag("linea_rango_ocr_1").performClick()
    composeRule.waitForIdle()
    assertEquals(1, activeSelection?.start?.lineIndex)
    assertEquals(1, activeSelection?.end?.lineIndex)
    val initialEndBounds = composeRule.onNodeWithTag("manija_rango_fin").getUnclippedBoundsInRoot()

    composeRule.onNodeWithTag("manija_rango_fin").performTouchInput {
      down(center)
      moveBy(Offset(0f, 100f))
      moveBy(Offset(0f, 100f))
      moveBy(Offset(0f, 100f))
      up()
    }
    composeRule.waitForIdle()

    val updated = activeSelection
    assertNotNull(updated)
    assertEquals("El ancla inicial debe permanecer en línea 1", 1, updated!!.start.lineIndex)
    assertTrue("Arrastrar hacia abajo debe incluir al menos hasta línea 3 (actual=${updated.end.lineIndex})", updated.end.lineIndex >= 3)

    composeRule.onNodeWithTag("resaltado_rango_ocr_0").assertIsDisplayed()
    composeRule.onNodeWithTag("resaltado_rango_ocr_1").assertIsDisplayed()
    composeRule.onNodeWithTag("resaltado_rango_ocr_2").assertIsDisplayed()

    val movedEndBounds = composeRule.onNodeWithTag("manija_rango_fin").getUnclippedBoundsInRoot()
    assertTrue(
      "El tirador final debe desplazarse visualmente hacia abajo (${initialEndBounds.top} -> ${movedEndBounds.top})",
      movedEndBounds.top > initialEndBounds.top,
    )
  }

  @Test
  fun arrastreHorizontalEnUnaSolaLineaSeleccionaFragmentoParcialExacto() {
    val lines = buildLines(count = 4, startY = 0.20f, stepY = 0.12f)
    var activeSelection by mutableStateOf<OcrFragmentSelection?>(
      OcrRangeSelectionEngine.createInitialSelectionForLine(lines, 1),
    )

    composeRule.setContent {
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

    composeRule.onNodeWithTag("manija_rango_inicio").performTouchInput {
      down(center)
      moveBy(Offset(75f, 0f))
      moveBy(Offset(75f, 0f))
      up()
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("manija_rango_fin").performTouchInput {
      down(center)
      moveBy(Offset(-75f, 0f))
      moveBy(Offset(-75f, 0f))
      up()
    }
    composeRule.waitForIdle()

    val updated = activeSelection
    assertNotNull(updated)
    assertEquals(1, updated!!.start.lineIndex)
    assertEquals(1, updated.end.lineIndex)
    assertTrue("El inicio debe avanzar dentro de la línea (char=${updated.start.charIndex})", updated.start.charIndex >= 6)
    assertTrue(
      "El fin debe retroceder antes del cierre de línea (char=${updated.end.charIndex}/${lines[1].text.length})",
      updated.end.charIndex <= lines[1].text.length - 6,
    )

    val slices = OcrRangeSelectionEngine.computeSelectedSlices(lines, updated)
    assertEquals(1, slices.size)
    assertFalse("La selección horizontal debe marcarse como fragmento parcial", slices.first().isFullLine)
    assertTrue("El ancho resaltado debe ser menor que la línea completa", slices.first().widthNorm < lines[1].widthNorm * 0.75f)
    assertTrue("El texto extraído debe ser una subcadena real", lines[1].text.contains(slices.first().sliceText))
  }

  @Test
  fun cruzarTiradorFinPorEncimaDelInicioConservaAnclaEstacionariaSinColapsar() {
    val lines = buildLines(count = 6, startY = 0.12f, stepY = 0.10f)
    var activeSelection by mutableStateOf<OcrFragmentSelection?>(
      OcrFragmentSelection(
        start = OcrTextAnchor(lineIndex = 3, charIndex = 0),
        end = OcrTextAnchor(lineIndex = 3, charIndex = lines[3].text.length),
      ),
    )

    composeRule.setContent {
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

    // PoC de auditoría: arrastrar el tirador final hacia arriba cruzando el inicio en línea 3 hasta línea 1
    composeRule.onNodeWithTag("manija_rango_fin").performTouchInput {
      down(center)
      moveBy(Offset(0f, -90f))
      moveBy(Offset(0f, -90f))
      moveBy(Offset(0f, -90f))
      up()
    }
    composeRule.waitForIdle()

    val updated = activeSelection
    assertNotNull(updated)
    assertTrue("El nuevo inicio debe haber subido a línea 0 o 1 (actual=${updated!!.start.lineIndex})", updated.start.lineIndex <= 1)
    assertEquals("El ancla estacionaria original en línea 3 NO debe perderse al cruzar tiradores", 3, updated.end.lineIndex)
    val slices = OcrRangeSelectionEngine.computeSelectedSlices(lines, updated)
    assertTrue("Debe mantener al menos 3 renglones seleccionados tras cruzar (actual=${slices.size})", slices.size >= 3)
  }

  @Test
  fun arrastreTiradorBajoZoom2xMantienePrecision1a1SinDeriva() {
    val lines = buildLines(count = 6, startY = 0.08f, stepY = 0.10f)
    var activeSelection by mutableStateOf<OcrFragmentSelection?>(
      OcrRangeSelectionEngine.createInitialSelectionForLine(lines, 1),
    )

    composeRule.setContent {
      NextScanTheme {
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .graphicsLayer {
                scaleX = 2f
                scaleY = 2f
                transformOrigin = TransformOrigin(0f, 0f)
              },
        ) {
          ComposerRangeSelectionOverlay(
            detectedLines = lines,
            layers = emptyList(),
            fittedRect = Rect(0f, 0f, 320f, 600f),
            canvasZoom = 2f,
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

    // 240 px de pantalla bajo zoom 2× equivalen a 120 px locales = 0.20 de hoja (600 px) = +2 renglones exactos (1 -> 3)
    composeRule.onNodeWithTag("manija_rango_fin").performTouchInput {
      down(center)
      moveBy(Offset(0f, 120f))
      moveBy(Offset(0f, 120f))
      up()
    }
    composeRule.waitForIdle()

    val updated = activeSelection
    assertNotNull(updated)
    assertEquals(1, updated!!.start.lineIndex)
    assertTrue(
      "Bajo zoom 2× el arrastre de 240 px de pantalla debe avanzar 2 líneas hasta >= 3 (actual=${updated.end.lineIndex})",
      updated.end.lineIndex >= 3,
    )
  }

  @Test
  fun asistenteDesbordamientoBloqueaDobleClicYEsDesplazableConFuenteGrande() {
    val ocrLines = buildLines(count = 14, startY = 0.10f, stepY = 0.05f)
    val overflowBody = (1..44).joinToString("\n") { "Párrafo extenso línea $it que excede la sección y activa reflujo." }
    val box =
      PageComposerLayer.TextBox(
        xNorm = 0.08f,
        yNorm = 0.20f,
        widthNorm = 0.84f,
        heightNorm = 0.14f,
        text = overflowBody,
        fontSizePt = 12f,
        lineSpacingMult = 1.25f,
        originBounds = PdfOriginRect(0.08f, 0.20f, 0.84f, 0.14f),
      )
    val analysis = PageTextOverflowPlanner.analyze(box, ocrLines, listOf(box))
    var reflowClicks = 0

    composeRule.setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density = baseDensity.density, fontScale = 1.3f)) {
        NextScanTheme {
          ComposerOverflowAssistantDialog(
            analysis = analysis,
            fontSizePt = 12f,
            canSplitIntoPages = true,
            onContinueWithReflow = { reflowClicks++ },
            onContinueNewPagesDirect = {},
            onTrimToAvailableSpace = {},
            onDismiss = {},
          )
        }
      }
    }

    composeRule.onNodeWithTag("sheet_asistente_desbordamiento").assertIsDisplayed()
    val reflowBtn = composeRule.onNodeWithTag("btn_overflow_reflow_paginas").performScrollTo().assertIsDisplayed()
    val directBtn = composeRule.onNodeWithTag("btn_overflow_continuar_paginas").performScrollTo().assertIsDisplayed()
    val trimBtn = composeRule.onNodeWithTag("btn_overflow_recortar_espacio").performScrollTo().assertIsDisplayed()
    val keepBtn = composeRule.onNodeWithTag("btn_overflow_seguir_editando").performScrollTo().assertIsDisplayed()

    assertTrue("Botón reflujo >= 48 dp con fontScale 1.3x", reflowBtn.getUnclippedBoundsInRoot().height >= 47.dp)
    assertTrue("Botón páginas directas >= 48 dp", directBtn.getUnclippedBoundsInRoot().height >= 47.dp)
    assertTrue("Botón recortar >= 48 dp", trimBtn.getUnclippedBoundsInRoot().height >= 47.dp)
    assertTrue("Botón seguir editando >= 48 dp", keepBtn.getUnclippedBoundsInRoot().height >= 47.dp)
    assertTrue("Ancho de diálogo utilizable", reflowBtn.getUnclippedBoundsInRoot().width >= 200.dp)

    // PoC de auditoría: doble activación semántica rápida no puede duplicar la mutación multipágina
    reflowBtn.performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    reflowBtn.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("La guardia anti-doble clic debe impedir ejecuciones duplicadas", 1, reflowClicks)
  }
}
