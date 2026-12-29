package com.nextscan.app

import android.content.Context
import android.hardware.camera2.CameraMetadata
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.CameraHardwareProfile
import com.nextscan.app.core.CameraOpticsTier
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DocumentSmartDiagnosis
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PdfDocumentEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas quirúrgicas de inteligencia adaptativa (`v2.3.0`):
 * - Herencia granular de estilo documental (`DocumentSmartDiagnosis`: interlineado mediano,
 *   tinta dominante, tracking y jerarquía Título vs. Cuerpo).
 * - Clasificación real de sensores de cámara (`CameraHardwareProfile.opticsTier`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NextScanAdaptiveIntelligenceV230Test {

  @Test
  fun diagnosticoDocumentalExtraeInterlineadoTintaYJerarquiaTituloCuerpo() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val catalog = PdfFontCatalogManager(ctx)
    val doc = PdfDocumentEntry("fallo.pdf", "Fallo", "/tmp/fallo.pdf", 3, 250_000L, 1L)
    val navyInk = 0x1E3A8A
    val lines =
      listOf(
        DetectedPdfTextLine(
          xNorm = 0.08f, yNorm = 0.08f, widthNorm = 0.80f, heightNorm = 0.03f,
          text = "DERECHO DE PETICIÓN", fontFamily = "Verdana", familyClass = "sans",
          fontSizePt = 15.0f, isBold = true, isItalic = false, colorRgb = navyInk,
          lineSpacingPt = 20.25f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
        DetectedPdfTextLine(
          xNorm = 0.08f, yNorm = 0.14f, widthNorm = 0.84f, heightNorm = 0.02f,
          text = "Cuerpo del escrito jurídico con datos completos y detalle normativo.",
          fontFamily = "Verdana", familyClass = "sans",
          fontSizePt = 11.0f, isBold = false, isItalic = false, colorRgb = navyInk,
          lineSpacingPt = 15.4f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
        DetectedPdfTextLine(
          xNorm = 0.08f, yNorm = 0.18f, widthNorm = 0.84f, heightNorm = 0.02f,
          text = "Segundo párrafo de hechos verificables y fundamento constitucional.",
          fontFamily = "Verdana", familyClass = "sans",
          fontSizePt = 11.0f, isBold = false, isItalic = false, colorRgb = navyInk,
          lineSpacingPt = 15.4f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
      )

    val profile = DocumentSmartDiagnosis.analyzePage(doc, lines, isDigitalLayer = true, fontCatalog = catalog)
    assertEquals(11.0f, profile.dominantFontSizePt, 0.05f)
    assertEquals(1.40f, profile.dominantLineSpacingMult, 0.05f)
    assertEquals(navyInk, profile.dominantInkRgb)
    assertNotNull("Debe detectar jerarquía Título vs. Cuerpo", profile.detectedHierarchyHintEs)
    assertTrue(profile.detectedHierarchyHintEs.orEmpty().contains("15"))
    assertTrue(profile.detectedHierarchyHintEs.orEmpty().contains("11"))
  }

  @Test
  fun perfiladoHardwareClasificaCorrectamenteSensoresProEstandarYBasico() {
    val pro =
      CameraHardwareProfile(
        maxMegapixels = 64f,
        supportsContinuousAutoFocus = true,
        supportsStabilization = true,
        captureMode = 0,
        minIso = 50,
        maxIso = 6400,
        minAperture = 1.8f,
        hardwareLevel = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
      )
    assertEquals(CameraOpticsTier.PRO_SENSOR, pro.opticsTier)

    val legacy =
      CameraHardwareProfile(
        maxMegapixels = 5f,
        supportsContinuousAutoFocus = false,
        supportsStabilization = false,
        captureMode = 1,
        minIso = 100,
        maxIso = 800,
        hardwareLevel = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY,
      )
    assertEquals(CameraOpticsTier.LEGACY_LOW_LIGHT, legacy.opticsTier)

    val standard =
      CameraHardwareProfile(
        maxMegapixels = 10f,
        supportsContinuousAutoFocus = true,
        supportsStabilization = false,
        captureMode = 1,
      )
    assertEquals(CameraOpticsTier.STANDARD_SENSOR, standard.opticsTier)
  }

  @Test
  fun seleccionarTodoUnificaRenglonesEnOrdenDeLecturaYHeredaEstilo() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val catalog = PdfFontCatalogManager(ctx)
    val doc = PdfDocumentEntry("hoja.pdf", "Hoja", "/tmp/hoja.pdf", 1, 80_000L, 1L)
    val lines =
      listOf(
        DetectedPdfTextLine(
          xNorm = 0.10f, yNorm = 0.25f, widthNorm = 0.70f, heightNorm = 0.03f,
          text = "Segunda línea", fontFamily = "Verdana", familyClass = "sans",
          fontSizePt = 11f, isBold = false, isItalic = false, colorRgb = 0x1E3A8A,
          lineSpacingPt = 15.4f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
        DetectedPdfTextLine(
          xNorm = 0.10f, yNorm = 0.10f, widthNorm = 0.60f, heightNorm = 0.04f,
          text = "Primera línea", fontFamily = "Verdana", familyClass = "sans",
          fontSizePt = 14f, isBold = true, isItalic = false, colorRgb = 0x1E3A8A,
          lineSpacingPt = 18.0f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
      )
    val prof = DocumentSmartDiagnosis.analyzePage(doc, lines, true, catalog)
    val box = com.nextscan.app.ui.components.DirectStudioFontActions.buildSelectAllTextLayer(lines, prof.matchedFont, prof, 0xFFFDF8)
    assertNotNull(box)
    assertEquals("Primera línea\nSegunda línea", box!!.text)
    assertEquals(0.096f, box.xNorm, 0.005f)
    assertEquals(0.096f, box.yNorm, 0.005f)
    assertNotNull(box.originBounds)
    assertTrue(box.coverBackground)
    assertEquals(0x1E3A8A, box.textRgb)
  }

  @Test
  fun agrupadorDeParrafosSeparaBloquesYMovimientoOBorradoNoDuplicaTextoOriginal() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val catalog = PdfFontCatalogManager(ctx)
    val font = catalog.listAvailableFonts().first()
    val lines =
      listOf(
        DetectedPdfTextLine(
          xNorm = 0.10f, yNorm = 0.10f, widthNorm = 0.70f, heightNorm = 0.022f,
          text = "Párrafo 1 línea 1", fontFamily = "Arial", familyClass = "sans",
          fontSizePt = 12f, isBold = false, isItalic = false, colorRgb = 0x111114,
          lineSpacingPt = 15f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
        DetectedPdfTextLine(
          xNorm = 0.10f, yNorm = 0.128f, widthNorm = 0.68f, heightNorm = 0.022f,
          text = "Párrafo 1 línea 2", fontFamily = "Arial", familyClass = "sans",
          fontSizePt = 12f, isBold = false, isItalic = false, colorRgb = 0x111114,
          lineSpacingPt = 15f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
        // Salto vertical grande -> inicia párrafo 2
        DetectedPdfTextLine(
          xNorm = 0.10f, yNorm = 0.24f, widthNorm = 0.72f, heightNorm = 0.022f,
          text = "Párrafo 2 único", fontFamily = "Arial", familyClass = "sans",
          fontSizePt = 12f, isBold = false, isItalic = false, colorRgb = 0x111114,
          lineSpacingPt = 15f, charSpacingPt = 0f, wordSpacingPt = 0f,
        ),
      )

    val paragraphs = com.nextscan.app.data.ocr.PageParagraphGrouper.groupIntoParagraphs(lines)
    assertEquals(2, paragraphs.size)
    assertEquals("Párrafo 1 línea 1\nPárrafo 1 línea 2", paragraphs[0].text)
    assertEquals("Párrafo 2 único", paragraphs[1].text)

    // Al mover el párrafo 1 hacia la derecha, expandOriginEraseLayers DEBE anteponer un parche limpiador en originBounds
    val paraBox = com.nextscan.app.ui.components.DirectStudioFontActions.buildParagraphTextLayer(paragraphs[0], font, 0xFFFFFF)
    val moved = paraBox.copy(xNorm = paraBox.xNorm + 0.15f)
    val expanded = com.nextscan.app.ui.components.DirectStudioFontActions.expandOriginEraseLayers(listOf(moved))
    assertEquals(2, expanded.size)
    val erasePatch = expanded[0] as com.nextscan.app.domain.model.PageComposerLayer.TextBox
    val movedOut = expanded[1] as com.nextscan.app.domain.model.PageComposerLayer.TextBox
    assertTrue(erasePatch.isErasePatch && erasePatch.coverBackground && erasePatch.text.isEmpty())
    assertEquals(paraBox.originBounds!!.xNorm, erasePatch.xNorm, 0.001f)
    assertEquals(moved.xNorm, movedOut.xNorm, 0.001f)

    // Al eliminar el párrafo capturado del PDF, queda un parche limpiador real sobre su posición original
    val (afterDelete, nextSel) =
      com.nextscan.app.ui.components.DirectStudioFontActions.deleteLayerWithOriginCleanup(listOf(paraBox), paraBox.id, 0xFFFDF8)
    assertEquals(null, nextSel)
    assertEquals(1, afterDelete.size)
    val deletedPatch = afterDelete[0] as com.nextscan.app.domain.model.PageComposerLayer.TextBox
    assertTrue(deletedPatch.isErasePatch && deletedPatch.coverBackground && deletedPatch.text.isEmpty())
    assertEquals(0xFFFDF8, deletedPatch.coverRgb)
    // La guía del párrafo borrado debe ocultarse automáticamente para dejar la hoja limpia
    assertTrue(
      com.nextscan.app.ui.components.DirectStudioFontActions.isGuideCoveredByLayers(
        paragraphs[0].xNorm,
        paragraphs[0].yNorm,
        paragraphs[0].widthNorm,
        paragraphs[0].heightNorm,
        afterDelete,
      ),
    )
    assertFalse(
      com.nextscan.app.ui.components.DirectStudioFontActions.isGuideCoveredByLayers(
        paragraphs[1].xNorm,
        paragraphs[1].yNorm,
        paragraphs[1].widthNorm,
        paragraphs[1].heightNorm,
        afterDelete,
      ),
    )
  }
}
