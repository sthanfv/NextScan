package com.nextscan.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.PageTextOverflowPlanner
import com.nextscan.app.data.pdf.TextOverflowSeverity
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.ui.components.collectFirstPageErasePatches
import com.nextscan.app.ui.components.readSanitizedClipboardText
import com.nextscan.app.ui.components.sanitizeClipboardPlainText
import com.nextscan.app.ui.components.writePlainTextToClipboard
import com.nextscan.app.ui.viewmodel.PdfDocumentOperations
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias en Kotlin y pruebas de concepto (PoC) de auditoría forense para:
 * - Gestión automática de saltos de página y desbordamiento sobre bloques OCR fraccionados.
 * - Paginación exacta cerca del margen inferior sin encoger tipografía ni distorsionar otras hojas.
 * - Preservación de parches de borrado previos/originBounds y blindaje de portapapeles (BiDi + EXTRA_IS_SENSITIVE).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanPageBreakAndAuditUnitTest {
  private val sampleFont =
    EditorFontDescriptor(
      id = "sans_arimo",
      displayName = "Arimo (Arial)",
      metricEquivalentEs = "Equivalente a Arial",
      familyClass = "sans",
      isBundled = true,
    )

  private fun ocrLine(y: Float, text: String, x: Float = 0.08f, width: Float = 0.84f): DetectedPdfTextLine =
    DetectedPdfTextLine(
      xNorm = x,
      yNorm = y,
      widthNorm = width,
      heightNorm = 0.020f,
      fontSizePt = 12f,
      lineSpacingPt = 15f,
      charSpacingPt = 0f,
      wordSpacingPt = 0f,
      colorRgb = 0x111114,
      fontFamily = "Helvetica",
      familyClass = "sans",
      isBold = false,
      isItalic = false,
      text = text,
    )

  @Test
  fun matrizSeveridadesPlanificadorCubreFitsAtLimitColisionExcedeHojaYLimiteSistema() {
    val lowerLines =
      listOf(
        ocrLine(0.35f, "Bloque inferior renglón 1"),
        ocrLine(0.39f, "Bloque inferior renglón 2"),
        ocrLine(0.43f, "Bloque inferior renglón 3"),
      )
    val baseBox =
      PageComposerLayer.TextBox(
        xNorm = 0.08f,
        yNorm = 0.16f,
        widthNorm = 0.84f,
        heightNorm = 0.16f,
        text = "",
        fontSizePt = 12f,
        lineSpacingMult = 1.25f,
        originBounds = PdfOriginRect(0.08f, 0.16f, 0.84f, 0.16f),
      )

    // 1. Vacío y texto corto -> FITS
    val emptyAnalysis = PageTextOverflowPlanner.analyze(baseBox, lowerLines, listOf(baseBox))
    assertEquals(0, emptyAnalysis.usedLines)
    assertEquals(TextOverflowSeverity.FITS, emptyAnalysis.severity)
    assertFalse(emptyAnalysis.hasOverflowOrCollision)

    val fitsAnalysis = PageTextOverflowPlanner.analyze(baseBox.copy(text = "Línea 1\nLínea 2"), lowerLines, listOf(baseBox))
    assertEquals(TextOverflowSeverity.FITS, fitsAnalysis.severity)
    assertFalse(fitsAnalysis.collidesWithLowerText)

    // 2. Exactamente igual a la capacidad del hueco -> AT_LIMIT (sin colisión)
    val exactSlotText = (1..fitsAnalysis.slotCapacityLines).joinToString("\n") { "Renglón exacto $it" }
    val atLimit = PageTextOverflowPlanner.analyze(baseBox.copy(text = exactSlotText), lowerLines, listOf(baseBox))
    assertEquals(TextOverflowSeverity.AT_LIMIT, atLimit.severity)
    assertEquals(0, atLimit.excessSlotLines)

    // 3. Una línea más del hueco con texto inferior presente -> COLLIDES_LOWER_TEXT
    val collideText = (1..(fitsAnalysis.slotCapacityLines + 2)).joinToString("\n") { "Renglón extra $it" }
    val collision = PageTextOverflowPlanner.analyze(baseBox.copy(text = collideText), lowerLines, listOf(baseBox))
    assertEquals(TextOverflowSeverity.COLLIDES_LOWER_TEXT, collision.severity)
    assertTrue(collision.collidesWithLowerText)
    assertEquals(2, collision.excessSlotLines)
    assertEquals(3, collision.lowerLines.size)

    // 4. Si los renglones inferiores ya están cubiertos por un parche de borrado, no reporta falsa colisión
    val coveredPatches = PageTextOverflowPlanner.buildLowerTextErasePatches(lowerLines, coverRgb = 0xFFFFFF)
    val noCollision = PageTextOverflowPlanner.analyze(baseBox.copy(text = collideText), lowerLines, listOf(baseBox) + coveredPatches)
    assertFalse("Renglones ya borrados no deben disparar colisión", noCollision.collidesWithLowerText)
    assertEquals(TextOverflowSeverity.FITS, noCollision.severity)

    // 5. Sin texto inferior pero superando la hoja A4 completa -> EXCEEDS_PAGE
    val longBody = (1..60).joinToString("\n") { "Línea larga de página completa número $it" }
    val exceedsPage = PageTextOverflowPlanner.analyze(baseBox.copy(text = longBody), emptyList(), listOf(baseBox))
    assertEquals(TextOverflowSeverity.EXCEEDS_PAGE, exceedsPage.severity)
    assertTrue(exceedsPage.directPlan.requiresExtraPages)
    assertTrue(exceedsPage.excessPageLines > 0)

    // 6. Tope de páginas extra (> 40 páginas con tipografía gigante 96 pt) -> EXCEEDS_SYSTEM_LIMIT
    val giantOverflow = (1..360).joinToString("\n") { "TÍTULO GIGANTE $it" }
    val pageLimit = PageTextOverflowPlanner.analyze(baseBox.copy(text = giantOverflow, fontSizePt = 96f), emptyList(), listOf(baseBox))
    assertEquals(TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT, pageLimit.severity)
    assertNotNull(pageLimit.limitMessage)
    assertFalse(pageLimit.directPlan.isWithinLimits)

    // 7. Tope de caracteres (> 60 000) -> EXCEEDS_SYSTEM_LIMIT
    val charLimit = PageTextOverflowPlanner.analyze(baseBox.copy(text = "X".repeat(AutoPaginationLimits.MAX_TOTAL_CHARS + 10)), emptyList())
    assertEquals(TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT, charLimit.severity)
    assertNotNull(charLimit.limitMessage)
  }

  @Test
  fun bloqueCercaDelMargenInferiorPaginaConExactitudSinOcultarBotonDeSalto() {
    // PoC Hallazgo 4: bloque iniciando en yNorm = 0.86f (quedan 0.08 * 842 = 67.36 pt -> 4 líneas a 12 pt * 1.25)
    val nearBottomBox =
      PageComposerLayer.TextBox(
        xNorm = 0.08f,
        yNorm = 0.86f,
        widthNorm = 0.84f,
        heightNorm = 0.06f,
        text = (1..7).joinToString("\n") { "Cláusula final al pie de página $it" },
        fontSizePt = 12f,
        lineSpacingMult = 1.25f,
      )

    val analysis = PageTextOverflowPlanner.analyze(nearBottomBox)
    assertEquals(4, analysis.pageRemainingLines)
    assertEquals(7, analysis.usedLines)
    assertEquals(TextOverflowSeverity.EXCEEDS_PAGE, analysis.severity)
    assertTrue("El plan directo debe solicitar hoja nueva al exceder las 4 líneas restantes", analysis.directPlan.requiresExtraPages)
    assertEquals(1, analysis.directPlan.extraPagesNeeded)
    assertEquals(2, analysis.directPlan.chunks.size)
    assertEquals(4, analysis.directPlan.chunks[0].lines().size)
    assertEquals(3, analysis.directPlan.chunks[1].lines().size)
    assertEquals("No debe encoger la fuente al paginar cerca del pie", 12f, analysis.directPlan.fontSizePt, 0.001f)

    // También cuando hay texto inferior cerca del pie (yNorm = 0.83f + 3 líneas debajo -> reflowPlan exige hoja nueva)
    val footerLines = listOf(ocrLine(0.89f, "Pie 1"), ocrLine(0.91f, "Pie 2"), ocrLine(0.93f, "Pie 3"))
    val footerBox =
      nearBottomBox.copy(
        yNorm = 0.83f,
        heightNorm = 0.04f,
        text = (1..5).joinToString("\n") { "Nota legal final $it" },
        originBounds = PdfOriginRect(0.08f, 0.83f, 0.84f, 0.04f),
      )
    val footerAnalysis = PageTextOverflowPlanner.analyze(footerBox, footerLines, listOf(footerBox))
    assertEquals(TextOverflowSeverity.COLLIDES_LOWER_TEXT, footerAnalysis.severity)
    assertNotNull(footerAnalysis.reflowPlan)
    assertTrue("El reflujo cerca del pie debe continuar en hoja nueva", footerAnalysis.reflowPlan!!.requiresExtraPages)
  }

  @Test
  fun sensibilidadTipograficaYAnchoConservaInvarianteCeroEncogimiento() {
    val paragraph = List(30) { "Palabra extensa de verificación tipográfica número ${it + 1}" }.joinToString(" ")
    val wideBox = PageComposerLayer.TextBox(xNorm = 0.08f, yNorm = 0.10f, widthNorm = 0.84f, heightNorm = 0.20f, text = paragraph, fontSizePt = 12f)
    val narrowBox = wideBox.copy(widthNorm = 0.42f)
    val boldBox = wideBox.copy(isBold = true)
    val tallSpacingBox = wideBox.copy(lineSpacingMult = 1.8f)

    val wideRes = PageTextOverflowPlanner.analyze(wideBox)
    val narrowRes = PageTextOverflowPlanner.analyze(narrowBox)
    val boldRes = PageTextOverflowPlanner.analyze(boldBox)
    val tallRes = PageTextOverflowPlanner.analyze(tallSpacingBox)

    assertTrue("Un bloque más estrecho debe producir más renglones (${narrowRes.usedLines} > ${wideRes.usedLines})", narrowRes.usedLines > wideRes.usedLines)
    assertTrue("Negrita debe requerir igual o más renglones (${boldRes.usedLines} >= ${wideRes.usedLines})", boldRes.usedLines >= wideRes.usedLines)
    assertTrue(
      "Mayor interlineado debe reducir la capacidad disponible de la hoja (${tallRes.pageRemainingLines} < ${wideRes.pageRemainingLines})",
      tallRes.pageRemainingLines < wideRes.pageRemainingLines,
    )
    assertEquals(12f, wideRes.directPlan.fontSizePt, 0.001f)
    assertEquals(12f, narrowRes.directPlan.fontSizePt, 0.001f)
    assertEquals(12f, tallRes.directPlan.fontSizePt, 0.001f)

    val trimmed = PageTextOverflowPlanner.trimTextToFitLines(narrowBox, maxLines = 5)
    assertEquals(5, PageTextOverflowPlanner.analyze(narrowBox.copy(text = trimmed)).usedLines)
  }

  @Test
  fun collectFirstPageErasePatchesConservaParchesParcialesYOriginBoundsSinDuplicados() {
    val lines = listOf(ocrLine(0.20f, "Estimado cliente remitimos el contrato vigente"), ocrLine(0.28f, "Párrafo inferior original"))
    val partialSel = OcrFragmentSelection(OcrTextAnchor(0, 9), OcrTextAnchor(0, 26))
    val rangePlan = OcrRangeSelectionEngine.buildRangeEditPlan(lines, partialSel, sampleFont, coverRgb = 0xF8F5EE)
    assertNotNull(rangePlan)
    assertEquals(1, rangePlan!!.erasePatches.size)

    // El usuario mueve un bloque con originBounds y además desplaza una línea inferior
    val movedBox =
      PageComposerLayer.TextBox(
        xNorm = 0.14f,
        yNorm = 0.22f,
        widthNorm = 0.78f,
        heightNorm = 0.08f,
        text = "Bloque movido",
        coverRgb = 0xF8F5EE,
        originBounds = PdfOriginRect(0.08f, 0.20f, 0.84f, 0.08f),
      )
    val lowerPatches = PageTextOverflowPlanner.buildLowerTextErasePatches(listOf(lines[1]), coverRgb = 0xF8F5EE)
    val pageLayers = rangePlan.erasePatches + movedBox

    // Incluimos duplicado deliberado para verificar deduplicación exacta
    val merged = collectFirstPageErasePatches(pageLayers, movedBox, lowerPatches + lowerPatches)
    assertEquals("Debe conservar parche parcial + originBounds + parche inferior sin duplicar", 3, merged.size)
    assertTrue(merged.all { it.isErasePatch && it.coverBackground })
    assertTrue(merged.any { kotlin.math.abs(it.xNorm - rangePlan.erasePatches.first().xNorm) < 0.001f })
    assertTrue(merged.any { kotlin.math.abs(it.xNorm - 0.08f) < 0.001f && kotlin.math.abs(it.yNorm - 0.20f) < 0.001f })
    assertTrue(merged.any { kotlin.math.abs(it.yNorm - (lines[1].yNorm - 0.003f)) < 0.001f })
  }

  @Test
  fun portapapelesSaneaBiDiYMarcaExtraIsSensitiveEnAndroid13() {
    // PoC Hallazgo 3: inyección de caracteres BiDi override/isolate, ancho cero y control ISO
    val hostileInput = "Pagar \u202E005$\u202C\u2066\u2069\u200B\u200E\u061C\u0007\uFEFF hoy\r\nSegunda línea"
    val (sanitized, truncated) = sanitizeClipboardPlainText(hostileInput)
    assertEquals("Pagar 005$ hoy\nSegunda línea", sanitized)
    assertFalse(truncated)

    val oversized = "A".repeat(AutoPaginationLimits.MAX_TOTAL_CHARS + 40)
    val (clamped, wasTruncated) = sanitizeClipboardPlainText(oversized)
    assertEquals(AutoPaginationLimits.MAX_TOTAL_CHARS, clamped.length)
    assertTrue(wasTruncated)

    // Verificación real sobre ClipboardManager en API 35 (EXTRA_IS_SENSITIVE = true)
    val context = ApplicationProvider.getApplicationContext<Context>()
    writePlainTextToClipboard(context, "Documento confidencial 98765")
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = cm.primaryClip
    assertNotNull(clip)
    val isSensitive = clip!!.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) ?: false
    assertTrue("El texto copiado desde hojas escaneadas debe marcarse como EXTRA_IS_SENSITIVE en API 33+", isSensitive)

    // Lectura saneada desde portapapeles con texto BiDi hostil
    cm.setPrimaryClip(ClipData.newPlainText("ext", hostileInput))
    val (readClean, readTrunc) = readSanitizedClipboardText(context)
    assertEquals("Pagar 005$ hoy\nSegunda línea", readClean)
    assertFalse(readTrunc)
  }

  @Test
  fun paginadoAutomaticoMultipleHojasPreservaIntegridadPdfYOrdenDePaginas() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val jpegBytes =
      ByteArrayOutputStream().use { out ->
        Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
          .compress(Bitmap.CompressFormat.JPEG, 88, out)
        out.toByteArray()
      }
    val initialPdf = LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpegBytes, jpegBytes)).getOrThrow()
    val scheduler = ProcessingScheduler(MemoryGuard.evaluateProfile(context))
    val engine = AndroidLocalFallbackEngine(context.cacheDir)
    val repo = DocumentVaultRepository(context, engine, scheduler)
    val saved = repo.savePdfAtomic("multipage_overflow_audit", initialPdf).getOrThrow()
    val ops = PdfDocumentOperations(engine, repo, scheduler)

    val batch =
      AutoPaginatedTextBatch(
        startPage1Based = 1,
        templateTextBox =
          PageComposerLayer.TextBox(
            xNorm = 0.08f,
            yNorm = 0.16f,
            widthNorm = 0.84f,
            heightNorm = 0.72f,
            text = "Hoja 1",
            fontSizePt = 12f,
            coverBackground = true,
          ),
        chunks = listOf("Sección parte 1", "Sección parte 2 (nueva hoja A)", "Sección parte 3 (nueva hoja B)"),
        linkStyleAcrossPages = true,
        firstPageErasePatches = listOf(
          PageComposerLayer.TextBox(
            xNorm = 0.08f,
            yNorm = 0.70f,
            widthNorm = 0.84f,
            heightNorm = 0.10f,
            text = "",
            coverBackground = true,
            coverRgb = 0xFFFFFF,
            isErasePatch = true,
          ),
        ),
      )

    val mutated = ops.applyAutoPaginatedText(saved, batch).getOrThrow()
    val bytes = File(mutated.filePath).readBytes()
    assertTrue("El PDF multipágina resultante debe pasar validación estructural estricta", DocumentSecurityValidator.validatePdfBytes(bytes).isSuccess)
    assertEquals("Debe insertar exactamente 2 hojas nuevas tras la página 1 (2 -> 4 páginas)", 4, engine.inspectPdfPageCount(bytes).getOrThrow())
  }
}
