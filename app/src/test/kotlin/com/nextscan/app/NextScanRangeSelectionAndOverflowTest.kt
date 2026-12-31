package com.nextscan.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.data.ocr.PageSelectionMode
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
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.ComposerRangeSelectionOverlay
import com.nextscan.app.ui.components.PageSelectionModeMenuChip
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.PdfDocumentOperations
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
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
 * Pruebas adversariales, de regresión y de interfaz Compose (360 dp) para:
 * - Selección táctil precisa por rango/fragmento sobre bloques OCR con tiradores de arrastre.
 * - Planificador de capacidad, colisión con texto inferior y reflujo multipágina sin encoger la tipografía.
 * - Accesos rápidos de portapapeles y estampa atómica con parches de borrado en PDF real.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanRangeSelectionAndOverflowTest {
  @get:Rule val composeRule = createComposeRule()

  private val sampleFont =
    EditorFontDescriptor(
      id = "sans_arimo",
      displayName = "Arimo (Arial)",
      metricEquivalentEs = "Equivalente a Arial",
      familyClass = "sans",
      isBundled = true,
    )

  private fun buildOcrLines(count: Int, startY: Float = 0.08f, stepY: Float = 0.028f): List<DetectedPdfTextLine> =
    (0 until count).map { i ->
      DetectedPdfTextLine(
        xNorm = 0.08f,
        yNorm = (startY + i * stepY).coerceAtMost(0.92f),
        widthNorm = 0.84f,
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
        text = "Renglón número ${i + 1} del documento oficial analizado",
      )
    }

  @Test
  fun motorRangoOcrResisteEntradasExtremasTiradoresInvertidosYFragmentoParcial() {
    assertNull(OcrRangeSelectionEngine.createInitialSelectionForLine(emptyList(), 0))
    assertNull(OcrRangeSelectionEngine.resolveAnchorAtNormPoint(emptyList(), Float.NaN, Float.POSITIVE_INFINITY, true))

    val lines = buildOcrLines(12)
    // Tiradores invertidos (fin antes de inicio) y coordenadas fuera de rango / NaN
    val inverted = OcrFragmentSelection(OcrTextAnchor(9, 10), OcrTextAnchor(3, 5))
    val normalized = OcrRangeSelectionEngine.normalizeSelection(inverted, lines)
    assertNotNull(normalized)
    assertEquals(3, normalized!!.start.lineIndex)
    assertEquals(9, normalized.end.lineIndex)

    val safeNan = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(lines, Float.NaN, Float.NEGATIVE_INFINITY, false)
    val safeInf = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(lines, 99f, 99f, true)
    assertNotNull(safeNan)
    assertNotNull(safeInf)
    assertEquals(0, safeNan!!.lineIndex)
    assertEquals(lines.lastIndex, safeInf!!.lineIndex)

    // Fragmento parcial dentro de una sola línea: no debe borrar el resto del renglón
    val partial = OcrFragmentSelection(OcrTextAnchor(2, 8), OcrTextAnchor(2, 20))
    val slices = OcrRangeSelectionEngine.computeSelectedSlices(lines, partial)
    assertEquals(1, slices.size)
    assertFalse("Debe marcarse como fragmento parcial", slices.first().isFullLine)
    assertTrue("El ancho del fragmento debe ser menor al renglón completo", slices.first().widthNorm < lines[2].widthNorm)

    val plan = OcrRangeSelectionEngine.buildRangeEditPlan(lines, partial, sampleFont, coverRgb = 0xF7F5EE)
    assertNotNull(plan)
    assertEquals(1, plan!!.erasePatches.size)
    assertTrue(plan.erasePatches.first().isErasePatch)
    assertEquals(0xF7F5EE, plan.erasePatches.first().coverRgb)
    assertEquals(12f, plan.textBox.fontSizePt, 0.01f)
    assertEquals(1.25f, plan.textBox.lineSpacingMult, 0.01f)

    // Selección multi-renglón (líneas 2..7 = 6 renglones exactos)
    val multi = OcrFragmentSelection(OcrTextAnchor(2, 0), OcrTextAnchor(7, lines[7].text.length))
    val erasePatches = OcrRangeSelectionEngine.buildRangeErasePatches(lines, multi, coverRgb = 0xFFFFFF)
    assertEquals(6, erasePatches.size)
    assertTrue(erasePatches.all { it.isErasePatch && it.coverBackground })
  }

  @Test
  fun planificadorDesbordamientoDetectaColisionInferiorYPreservaEsteticaSinEncogerFuente() {
    val ocrLines = buildOcrLines(16, startY = 0.10f, stepY = 0.045f)
    // Escenario 1: colisión en mitad de hoja que todavía cabe reacomodando texto inferior en la misma hoja
    val mediumBody = (1..18).joinToString("\n") { "Texto intermedio línea $it desplazando el bloque inferior." }
    val boxMedium =
      PageComposerLayer.TextBox(
        xNorm = 0.08f,
        yNorm = 0.235f,
        widthNorm = 0.84f,
        heightNorm = 0.155f,
        text = mediumBody,
        fontId = sampleFont.id,
        fontSizePt = 12f,
        lineSpacingMult = 1.25f,
        originBounds = PdfOriginRect(0.08f, 0.235f, 0.84f, 0.155f),
      )
    val localShift = PageTextOverflowPlanner.analyze(boxMedium, ocrLines, listOf(boxMedium))
    assertEquals(TextOverflowSeverity.COLLIDES_LOWER_TEXT, localShift.severity)
    assertTrue("Debe detectar colisión con texto inferior", localShift.collidesWithLowerText)
    assertEquals("Si B+C caben en la misma hoja no crea páginas extra innecesarias", 0, localShift.reflowPlan?.extraPagesNeeded)

    // Escenario 2: bloque B muy largo que excede la hoja actual y crea página(s) nueva(s) con B2 + C
    val expandedBody = (1..44).joinToString("\n") { "Nuevo texto extenso línea $it reemplazando la sección central." }
    val boxB = boxMedium.copy(text = expandedBody)
    val analysis = PageTextOverflowPlanner.analyze(boxB, ocrLines, listOf(boxB))
    val reflow = analysis.reflowPlan
    assertEquals(TextOverflowSeverity.COLLIDES_LOWER_TEXT, analysis.severity)
    assertTrue("Debe detectar renglones inferiores originales", analysis.lowerLines.size >= 8)
    assertNotNull("Debe generar plan de reflujo con texto inferior", reflow)
    assertTrue("El reflujo extenso debe solicitar páginas adicionales", reflow!!.extraPagesNeeded >= 1)
    assertEquals("Nunca debe encoger fontSizePt", 12f, reflow.fontSizePt, 0.001f)

    // Orden de lectura preservado: B aparece antes que los renglones C desplazados
    val mergedReflow = reflow.chunks.joinToString("\n")
    val idxEdited = mergedReflow.indexOf("reemplazando la sección central")
    val idxLower = mergedReflow.indexOf("Renglón número 16")
    assertTrue("El texto editado y el inferior deben conservar orden B -> C ($idxEdited vs $idxLower)", idxEdited in 0 until idxLower)

    // Recorte limpio al espacio disponible sin modificar tipografía
    val trimmed = PageTextOverflowPlanner.trimTextToFitLines(boxB, analysis.slotCapacityLines)
    val recheck = PageTextOverflowPlanner.analyze(boxB.copy(text = trimmed), ocrLines, listOf(boxB))
    assertFalse("Tras recortar al hueco ya no debe colisionar", recheck.collidesWithLowerText)
    assertEquals(12f, boxB.fontSizePt, 0.001f)

    // Límite de seguridad del sistema (> 60 000 caracteres)
    val hugeText = "A".repeat(AutoPaginationLimits.MAX_TOTAL_CHARS + 500)
    val limitCheck = PageTextOverflowPlanner.analyze(boxB.copy(text = hugeText), ocrLines, listOf(boxB))
    assertEquals(TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT, limitCheck.severity)
    assertNotNull(limitCheck.limitMessage)
  }

  @Test
  fun paginadoConReflujoInsertaHojaIntermediaYAplicaParchesDeBorradoEnPdfReal() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val jpegBytes = ByteArrayOutputStream().use { out ->
      Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        .compress(Bitmap.CompressFormat.JPEG, 88, out)
      out.toByteArray()
    }
    val initialPdf = LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpegBytes, jpegBytes)).getOrThrow()
    val scheduler = ProcessingScheduler(com.nextscan.app.core.MemoryGuard.evaluateProfile(context))
    val engine = AndroidLocalFallbackEngine(context.cacheDir)
    val repo = DocumentVaultRepository(context, engine, scheduler)
    val saved = repo.savePdfAtomic("reflow_real_test", initialPdf).getOrThrow()
    val ops = PdfDocumentOperations(engine, repo, scheduler)

    val lowerLines = buildOcrLines(3, startY = 0.72f, stepY = 0.04f)
    val erasePatches = PageTextOverflowPlanner.buildLowerTextErasePatches(lowerLines, coverRgb = 0xFFFFFF)
    val batch =
      AutoPaginatedTextBatch(
        startPage1Based = 1,
        templateTextBox = PageComposerLayer.TextBox(
          xNorm = 0.08f,
          yNorm = 0.20f,
          widthNorm = 0.84f,
          heightNorm = 0.50f,
          text = "Bloque parte 1",
          fontSizePt = 12f,
          coverBackground = true,
        ),
        chunks = listOf("Bloque parte 1 en hoja inicial", "Bloque parte 2 + texto inferior desplazado"),
        linkStyleAcrossPages = true,
        firstPageErasePatches = erasePatches,
      )

    val mutated = ops.applyAutoPaginatedText(saved, batch).getOrThrow()
    val resultBytes = java.io.File(mutated.filePath).readBytes()
    assertTrue("El PDF resultante debe superar DocumentSecurityValidator", DocumentSecurityValidator.validatePdfBytes(resultBytes).isSuccess)
    assertEquals("Debe insertar exactamente 1 hoja intermedia (2 -> 3 páginas)", 3, engine.inspectPdfPageCount(resultBytes).getOrThrow())
  }

  @Test
  fun selectorSeccionYOverlayConTiradoresCumplenObjetivos48DpYDisparanAcciones() {
    val lines = buildOcrLines(5, startY = 0.12f, stepY = 0.07f)
    var mode by mutableStateOf(PageSelectionMode.PARAGRAPHS)
    var activeSelection by mutableStateOf<OcrFragmentSelection?>(null)
    var editedCount = 0
    var erasedCount = 0
    var copiedCount = 0

    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          PageSelectionModeMenuChip(
            selectionMode = mode,
            paragraphCount = 2,
            lineCount = lines.size,
            onSelectMode = { mode = it },
            onSelectAllPageText = {},
          )
          if (mode == PageSelectionMode.RANGE) {
            ComposerRangeSelectionOverlay(
              detectedLines = lines,
              layers = emptyList(),
              fittedRect = Rect(0f, 120f, 680f, 1020f),
              canvasZoom = 1f,
              primary = Color(0xFF0E7490),
              selection = activeSelection,
              onSelectionChange = { activeSelection = it },
              onEditSelection = { editedCount++ },
              onEraseSelection = { erasedCount++ },
              onCopySelection = { copiedCount++ },
            )
          }
        }
      }
    }

    composeRule.onNodeWithTag("chip_guias_renglones").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("menu_modo_seccion").performClick()
    composeRule.waitForIdle()
    assertEquals(PageSelectionMode.RANGE, mode)

    composeRule.onNodeWithTag("linea_rango_ocr_1").performClick()
    composeRule.waitForIdle()
    assertNotNull("Tocar una línea en modo Sección debe inicializar el rango", activeSelection)

    val startHandle = composeRule.onNodeWithTag("manija_rango_inicio").assertIsDisplayed().getUnclippedBoundsInRoot()
    val endHandle = composeRule.onNodeWithTag("manija_rango_fin").assertIsDisplayed().getUnclippedBoundsInRoot()
    assertTrue("Tirador inicio >= 48 dp (w=${startHandle.width}, h=${startHandle.height})", startHandle.width >= 47.dp && startHandle.height >= 47.dp)
    assertTrue("Tirador fin >= 48 dp (w=${endHandle.width}, h=${endHandle.height})", endHandle.width >= 47.dp && endHandle.height >= 47.dp)

    val editBtn = composeRule.onNodeWithTag("btn_rango_editar").assertIsDisplayed()
    assertTrue("Botón editar rango >= 48 dp", editBtn.getUnclippedBoundsInRoot().height >= 47.dp)
    editBtn.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.onNodeWithTag("btn_rango_borrar").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.onNodeWithTag("btn_rango_copiar").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    assertEquals(1, editedCount)
    assertEquals(1, erasedCount)
    assertEquals(1, copiedCount)
  }

  @Test
  fun barraInlinePortapapelesYAsistenteDesbordamientoFuncionanEn360Dp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("test", "Texto pegado desde portapapeles de prueba"))

    val ocrLines = buildOcrLines(14, startY = 0.12f, stepY = 0.05f)
    val overflowText = (1..44).joinToString("\n") { "Línea larga de reemplazo número $it en el cuerpo del documento." }
    var currentLayer by mutableStateOf(
      PageComposerLayer.TextBox(
        xNorm = 0.08f,
        yNorm = 0.22f,
        widthNorm = 0.84f,
        heightNorm = 0.15f,
        text = overflowText,
        fontId = sampleFont.id,
        fontSizePt = 12f,
        lineSpacingMult = 1.25f,
        originBounds = PdfOriginRect(0.08f, 0.22f, 0.84f, 0.15f),
      ),
    )
    var reflowChunksCount = 0
    var reflowPatchesCount = 0

    composeRule.setContent {
      NextScanTheme {
        ComposerInlineFormatBar(
          layer = currentLayer,
          availableFonts = listOf(sampleFont),
          selectedFont = sampleFont,
          detectedInkRgb = 0x111114,
          useSampledPaper = true,
          canSplitIntoPages = true,
          onSelectFont = {},
          onOpenAddFontDialog = {},
          onUpdateTextBox = { _, fn -> currentLayer = fn(currentLayer) },
          onToggleUseSampledPaper = {},
          onSplitIntoPages = {},
          onDoneEditing = {},
          detectedLines = ocrLines,
          allPageLayers = listOf(currentLayer),
          onSplitWithReflow = { ch, p ->
            reflowChunksCount = ch.size
            reflowPatchesCount = p.size
          },
        )
      }
    }

    // 1. Abrir asistente desde chip vivo de capacidad y probar reflujo con texto inferior
    val capChip = composeRule.onNodeWithTag("chip_capacidad_lineas").performScrollTo().assertIsDisplayed()
    assertTrue("Chip de capacidad >= 48 dp", capChip.getUnclippedBoundsInRoot().height >= 47.dp)
    capChip.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("sheet_asistente_desbordamiento").assertIsDisplayed()
    val reflowBtn = composeRule.onNodeWithTag("btn_overflow_reflow_paginas").assertIsDisplayed()
    assertTrue("Botón reflujo >= 48 dp", reflowBtn.getUnclippedBoundsInRoot().height >= 47.dp)
    reflowBtn.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("Reflujo debe generar >= 2 páginas (actual=$reflowChunksCount)", reflowChunksCount >= 2)
    assertTrue("Reflujo debe incluir parches limpiadores de texto inferior", reflowPatchesCount > 0)

    // 2. Probar recorte sin distorsionar fontSizePt ni lineSpacingMult
    capChip.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_overflow_recortar_espacio").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(12f, currentLayer.fontSizePt, 0.001f)
    assertEquals(1.25f, currentLayer.lineSpacingMult, 0.001f)
    assertTrue("El texto recortado debe ser más corto que el original", currentLayer.text.length < overflowText.length)

    // 3. Probar atajos de portapapeles (Vaciar y Pegar reemplazando) en bandeja Texto+
    composeRule.onNodeWithTag("btn_inline_utilidades").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_inline_vaciar").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("", currentLayer.text)

    composeRule.onNodeWithTag("btn_inline_pegar_reemplazar").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("Texto pegado desde portapapeles de prueba", currentLayer.text)
  }
}
