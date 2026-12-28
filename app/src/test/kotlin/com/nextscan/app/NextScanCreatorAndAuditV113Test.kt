package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.LocalPdfStreamBuilder
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.ui.components.EditorFloatingActionBar
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite integral de verificación real `v1.13.0` (`Compilación 18`):
 * 1. Creación de PDFs desde cero (A4, Carta, Oficio, Horizontal, multipágina) validados por seguridad.
 * 2. Paridad completa del motor de respaldo puro Kotlin sin librería `.so` (composición multi-capa
 *    texto/imagen/firma/resaltado, unión, rotación/reordenamiento, rango, marca de agua y numeración).
 * 3. Preservación de cambios estructurales pendientes (rotación/orden) al aplicar capas binarias
 *    y guardado limpio de PDF nuevo sin mover archivos a Papelera.
 * 4. Flujo Compose UI en `360 dp`: FAB unificado «Crear» → «Nuevo PDF en blanco» → Compositor
 *    Multi-Capa, más auditoría de objetivos táctiles `≥ 48 dp` en la barra flotante del Editor.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanCreatorAndAuditV113Test {

  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun createValidPng(width: Int = 40, height: Int = 24, withAlpha: Boolean = false): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(if (withAlpha) Color.argb(120, 20, 90, 220) else Color.rgb(32, 110, 210))
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun settleUntil(maxRounds: Int = 160, condition: () -> Boolean) {
    repeat(maxRounds) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(20)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
  }

  private fun createViewModel(engine: NativeScanEngine = AndroidLocalFallbackEngine(context.cacheDir)): NextScanViewModel {
    File(context.filesDir, "documents").deleteRecursively()
    File(context.filesDir, "trash").deleteRecursively()
    val vault = DocumentVaultRepository(context, engine)
    val draftMgr = EditorWorkingDraftManager(context) { bytes -> engine.inspectPdfPageCount(bytes).getOrDefault(1) }
    val profile = DevicePerformanceProfile(false, 1800, 85, false)
    return NextScanViewModel(engine, vault, profile, draftManager = draftMgr)
  }

  @Test
  fun creacionDePdfEnBlancoGeneraDocumentosValidosEnTodosLosFormatosYOrientaciones() {
    val engine = AndroidLocalFallbackEngine(context.cacheDir)

    val a4Three = engine.buildBlankPdf(PdfPageFormat.A4.widthPt, PdfPageFormat.A4.heightPt, pageCount = 3).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(a4Three).isSuccess)
    assertEquals(3, engine.inspectPdfPageCount(a4Three).getOrThrow())
    val a4Ascii = String(a4Three, Charsets.ISO_8859_1)
    assertTrue(a4Ascii.contains("/MediaBox [0 0 595.00 842.00]"))

    val letterLandscape =
      engine.buildBlankPdf(PdfPageFormat.CARTA.heightPt, PdfPageFormat.CARTA.widthPt, pageCount = 2).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(letterLandscape).isSuccess)
    assertEquals(2, engine.inspectPdfPageCount(letterLandscape).getOrThrow())
    assertTrue(String(letterLandscape, Charsets.ISO_8859_1).contains("/MediaBox [0 0 792.00 612.00]"))

    val winAnsi = LocalPdfStreamBuilder.pdfWinAnsiLiteral("Español: áéíóú ñÑ ¿¡ €")
    assertTrue(winAnsi.startsWith("(") && winAnsi.endsWith(")"))
    assertFalse(winAnsi.contains("?"))
  }

  @Test
  fun motorRespaldoKotlinPuroEjecutaParidadCompletaDeEdicionYComposicionMultiCapa() {
    val engine = AndroidLocalFallbackEngine(context.cacheDir)
    val base = engine.buildBlankPdf(595f, 842f, pageCount = 2).getOrThrow()
    val pngImage = createValidPng(64, 48, withAlpha = false)
    val sigPng = createValidPng(80, 32, withAlpha = true)

    val composed =
      engine.composePageLayersOnPdf(
        pdfBytes = base,
        batch =
          PageCompositionBatch(
            page1Based = 1,
            layers =
              listOf(
                PageComposerLayer.HighlightBox(xNorm = 0.10f, yNorm = 0.10f, widthNorm = 0.50f, heightNorm = 0.04f),
                PageComposerLayer.TextBox(
                  xNorm = 0.12f,
                  yNorm = 0.12f,
                  widthNorm = 0.72f,
                  heightNorm = 0.10f,
                  text = "Cotización Técnica\nDiseño en español",
                  fontSizePt = 14f,
                  isBold = true,
                  alignment = ComposerTextAlignment.CENTER,
                  coverBackground = false,
                ),
                PageComposerLayer.ImageBox(xNorm = 0.15f, yNorm = 0.30f, widthNorm = 0.40f, heightNorm = 0.20f, imageBytes = pngImage),
                PageComposerLayer.SignatureBox(
                  xNorm = 0.55f,
                  yNorm = 0.75f,
                  widthNorm = 0.30f,
                  heightNorm = 0.12f,
                  signaturePng = sigPng,
                  dateLabel = "2026-12-27",
                ),
              ),
          ),
      ).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(composed).isSuccess)
    assertEquals(2, engine.inspectPdfPageCount(composed).getOrThrow())
    val composedText = String(composed, Charsets.ISO_8859_1)
    assertTrue(composedText.contains("/SMask"))
    assertTrue(composedText.contains("/GSHi gs"))

    val extra = engine.buildBlankPdf(595f, 842f, pageCount = 1).getOrThrow()
    val merged = engine.mergePdfs(listOf(composed, extra)).getOrThrow()
    assertEquals(3, engine.inspectPdfPageCount(merged).getOrThrow())

    val reordered =
      engine.reorderAndTransformPdf(
        merged,
        listOf(
          EditablePdfPage(uid = "p1", sourcePage1Based = 3, extraRotationDeg = 90),
          EditablePdfPage(uid = "p2", sourcePage1Based = 1, extraRotationDeg = 0),
        ),
      ).getOrThrow()
    assertEquals(2, engine.inspectPdfPageCount(reordered).getOrThrow())

    val split = engine.splitPdfRange(merged, fromPage1Based = 2, toPage1Based = 3).getOrThrow()
    assertEquals(2, engine.inspectPdfPageCount(split).getOrThrow())

    val watermarked = engine.addWatermarkToPdf(split, "CONFIDENCIAL").getOrThrow()
    val numbered = engine.addPageNumbersToPdf(watermarked).getOrThrow()
    val cleaned = engine.stripPdfMetadata(numbered).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(cleaned).isSuccess)
    assertEquals(2, engine.inspectPdfPageCount(cleaned).getOrThrow())
  }

  @Test
  fun borradorDePdfNuevoPreservaGirosPendientesAlComponerYGuardaSinMoverAPapelera() {
    val vm = createViewModel()
    val spec = BlankPdfCreationSpec(title = "Carta_Presentacion", format = PdfPageFormat.A4, landscape = false, initialPages = 2)

    vm.performLibraryAction(LibraryAction.CreateBlankPdf(spec))
    settleUntil { vm.uiState.value.editorDocument != null && !vm.uiState.value.isBusy }

    val stateAfterCreate = vm.uiState.value
    assertEquals(NextScanTab.EDITOR_PDF, stateAfterCreate.selectedTab)
    assertTrue(stateAfterCreate.isNewEditorDocument)
    assertTrue(stateAfterCreate.autoOpenPageComposer)
    assertEquals(2, stateAfterCreate.editorPages.size)
    assertTrue(stateAfterCreate.documents.isEmpty())

    // Rotamos y reordenamos antes de aplicar una capa binaria para comprobar que no se pierden
    val firstUid = stateAfterCreate.editorPages.first().uid
    vm.rotateEditorPage(firstUid)
    vm.moveEditorPage(0, +1)
    assertEquals(listOf(2, 1), vm.uiState.value.editorPages.map { it.sourcePage1Based })
    assertEquals(90, vm.uiState.value.editorPages.last().extraRotationDeg)

    vm.performEditorTool(
      PdfEditorToolAction.ApplyPageComposition(
        PageCompositionBatch(
          page1Based = 1,
          layers =
            listOf(
              PageComposerLayer.TextBox(
                xNorm = 0.12f,
                yNorm = 0.14f,
                widthNorm = 0.70f,
                heightNorm = 0.08f,
                text = "Contenido compuesto desde cero",
                coverBackground = false,
              ),
            ),
        ),
      ),
    )
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.editorPages.all { it.extraRotationDeg == 0 } }
    assertEquals(2, vm.uiState.value.editorPages.size)
    assertTrue(vm.uiState.value.editorPages.all { it.extraRotationDeg == 0 })

    // Guardar por primera vez debe crear el archivo final en biblioteca sin enviar nada a Papelera
    vm.performEditorTool(PdfEditorToolAction.CommitDraftOverwrite)
    settleUntil { vm.uiState.value.documents.isNotEmpty() && !vm.uiState.value.isBusy }

    val finalState = vm.uiState.value
    assertEquals(1, finalState.documents.size)
    assertTrue(finalState.documents.first().displayName.contains("Carta_Presentacion"))
    assertTrue(finalState.trashedDocuments.isEmpty())
    assertFalse(finalState.isNewEditorDocument)
  }

  @Test
  fun flujoUi360dpCreaPdfDesdeCeroYAbreCompositorConBarraAccesible48dp() {
    val vm = createViewModel()
    composeRule.setContent {
      NextScanTheme {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }

    composeRule.onNodeWithTag("btn_crear_menu").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_crear_pdf_blanco").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("input_titulo_nuevo_pdf")
      .assertIsDisplayed()
      .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Informe_2026")) }
    composeRule.onNodeWithTag("btn_confirmar_crear_pdf")
      .assertIsDisplayed()
      .performSemanticsAction(SemanticsActions.OnClick)
    settleUntil { vm.uiState.value.editorDocument != null && !vm.uiState.value.isBusy }
    composeRule.waitForIdle()

    assertNotNull(vm.uiState.value.editorDocument)
    assertTrue(vm.uiState.value.editorDocument?.displayName.orEmpty().contains("Informe_2026"))
    composeRule.onNodeWithTag("btn_composer_add_text").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_composer_add_highlight").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_aplicar_texto_pdf").assertIsDisplayed()
  }

  @Test
  fun barraFlotanteEditorGarantizaObjetivosTactilesMinimos48dpEn360dp() {
    composeRule.setContent {
      NextScanTheme {
        EditorFloatingActionBar(
          canMoveUp = true,
          canMoveDown = true,
          canDelete = true,
          onOpenViewer = {},
          onMoveUp = {},
          onMoveDown = {},
          onRotate = {},
          onDuplicate = {},
          onDelete = {},
          onOpenDirectStudio = {},
          onExtractOcr = {},
        )
      }
    }

    listOf(
      "btn_editor_direct_studio",
      "btn_editor_view",
      "btn_editor_rotate",
      "btn_editor_pagina_orden",
      "btn_editor_del",
    ).forEach { tag ->
      composeRule.onNodeWithTag(tag)
        .assertIsDisplayed()
        .assertWidthIsAtLeast(48.dp)
        .assertHeightIsAtLeast(48.dp)
    }
  }
}
