package com.nextscan.app

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.ui.components.ComposerShapesAndStampsSheet
import com.nextscan.app.ui.components.PageComposerLayerActionStrip
import com.nextscan.app.ui.components.bringComposerLayerForward
import com.nextscan.app.ui.components.createAddedShapeLayer
import com.nextscan.app.ui.components.createAddedStampLayer
import com.nextscan.app.ui.components.duplicateComposerLayer
import com.nextscan.app.ui.components.sendComposerLayerBackward
import com.nextscan.app.ui.screens.PdfEditorScreen
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite real de verificación `v1.15.0` (`Compilación 20`):
 * 1. Motor vectorial PDF (Kotlin + respaldo automático de [ResilientScanEngine] ante
 *    `UnsatisfiedLinkError`): estampa las 7 formas/casillas (`□ ○ ─ → ✓ ✗ ☑`) y sellos rápidos
 *    inclinados con fecha produciendo PDFs 1.4 válidos y seguros.
 * 2. Orden Z (*Traer al frente* / *Enviar atrás*) y duplicado exacto de capas vectoriales.
 * 3. Editor PDF: reordenamiento atómico por arrastre (`ReorderPage`) con 1 paso Undo/Redo,
 *    operaciones por lote (`RotatePagesBatch`, `DuplicatePagesBatch`, `RemovePagesBatch` con
 *    guarda de última página) y extracción de páginas no contiguas (`ExtractSelectedPages`).
 * 4. Flujo Compose UI en `360 dp`: selección múltiple con objetivos táctiles `≥ 48 dp` y
 *    galería de formas/sellos + barra Z-order del Compositor Visual.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanComposerAndEditorV115Test {

  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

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
  fun compositorVectorialEstampaTodasLasFormasFlechasCasillasYSellosConParidadYResiliencia() {
    val fallback = AndroidLocalFallbackEngine(context.cacheDir)
    val basePdf = fallback.buildBlankPdf(PdfPageFormat.A4.widthPt, PdfPageFormat.A4.heightPt, pageCount = 1).getOrThrow()

    val shapeLayers =
      ComposerShapeKind.entries.mapIndexed { idx, kind ->
        PageComposerLayer.ShapeBox(
          xNorm = 0.08f + idx * 0.11f,
          yNorm = 0.16f,
          widthNorm = 0.10f,
          heightNorm = 0.08f,
          kind = kind,
          strokeRgb = 0x0A84FF,
          strokeWidthPt = 2.5f,
          filled = kind.supportsFill,
        )
      }
    val stampLayer =
      PageComposerLayer.StampBox(
        xNorm = 0.42f,
        yNorm = 0.56f,
        widthNorm = 0.36f,
        heightNorm = 0.12f,
        label = "APROBADO",
        colorRgb = 0x15803D,
        dateLabel = "27/12/2026",
        tilted = true,
      )

    val composed =
      fallback.composePageLayersOnPdf(
        pdfBytes = basePdf,
        batch = PageCompositionBatch(page1Based = 1, layers = shapeLayers + stampLayer),
      ).getOrThrow()

    assertTrue("El PDF compuesto debe pasar validación estricta de seguridad", DocumentSecurityValidator.validatePdfBytes(composed).isSuccess)
    assertEquals(1, fallback.inspectPdfPageCount(composed).getOrThrow())
    val pdfAscii = String(composed, Charsets.ISO_8859_1)
    assertTrue("Debe registrar estado gráfico translúcido /GSFill", pdfAscii.contains("/GSFill"))
    assertTrue("Debe contener operadores vectoriales de rectángulo y Bézier", pdfAscii.contains(" re ") && pdfAscii.contains(" c "))
    assertTrue("Debe incluir la etiqueta del sello rápido", pdfAscii.contains("(APROBADO)"))
    assertTrue("Debe incluir la fecha del sello rápido", pdfAscii.contains("(27/12/2026)"))

    // Simula un binario nativo antiguo sin los símbolos JNI nuevos (UnsatisfiedLinkError)
    val outdatedNative =
      object : NativeScanEngine by fallback {
        override fun stampShapeOnPdf(pdfBytes: ByteArray, page1Based: Int, shape: PageComposerLayer.ShapeBox): Result<ByteArray> =
          throw UnsatisfiedLinkError("Símbolo nativeStampShapeOnPdf ausente en binario previo")

        override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> =
          throw UnsatisfiedLinkError("Símbolo nativeStampQuickStampOnPdf ausente en binario previo")
      }
    val resilient = ResilientScanEngine(primaryRust = outdatedNative, fallbackAndroid = fallback, isNativeAvailable = { true })
    val recoveredShape = resilient.stampShapeOnPdf(basePdf, 1, shapeLayers.first()).getOrThrow()
    val recoveredStamp = resilient.stampQuickStampOnPdf(recoveredShape, 1, stampLayer).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(recoveredStamp).isSuccess)
    assertTrue(String(recoveredStamp, Charsets.ISO_8859_1).contains("(APROBADO)"))
  }

  @Test
  fun ordenZTraerAlFrenteEnviarAtrasYDuplicadoFuncionanEnCapasVectoriales() {
    val s1 = createAddedShapeLayer(layerCount = 0, kind = ComposerShapeKind.ARROW, colorRgb = 0xDC2626, filled = false)
    val s2 = createAddedShapeLayer(layerCount = 1, kind = ComposerShapeKind.CHECKBOX_CHECKED, colorRgb = 0x15803D, filled = false)
    val st = createAddedStampLayer(layerCount = 2, label = "PAGADO", colorRgb = 0x0A84FF, includeDate = true, tilted = true)
    val initial = listOf<PageComposerLayer>(s1, s2, st)

    val brought = bringComposerLayerForward(initial, s1.id)
    assertEquals(listOf(s2.id, s1.id, st.id), brought.map { it.id })

    val sentBack = sendComposerLayerBackward(brought, st.id)
    assertEquals(listOf(s2.id, st.id, s1.id), sentBack.map { it.id })

    val dupStamp = duplicateComposerLayer(st) as PageComposerLayer.StampBox
    assertNotEquals(st.id, dupStamp.id)
    assertEquals("PAGADO", dupStamp.label)
    assertTrue(dupStamp.dateLabel?.isNotBlank() == true)

    val dupShape = duplicateComposerLayer(s1) as PageComposerLayer.ShapeBox
    assertNotEquals(s1.id, dupShape.id)
    assertEquals(ComposerShapeKind.ARROW, dupShape.kind)
  }

  @Test
  fun editorPdfSoportaArrastreAtomicoLotesYExtraccionNoContiguaConGuardaUltimaPagina() {
    val vm = createViewModel()
    vm.performLibraryAction(
      LibraryAction.CreateBlankPdf(
        BlankPdfCreationSpec(title = "Contrato_Lote", format = PdfPageFormat.A4, initialPages = 4),
      ),
    )
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.editorPages.size == 4 }
    assertEquals(listOf(1, 2, 3, 4), vm.uiState.value.editorPages.map { it.sourcePage1Based })

    // 1. Reordenamiento por arrastre (0 -> 3) como 1 único paso Undo/Redo
    vm.performEditorTool(PdfEditorToolAction.ReorderPage(fromIndex = 0, toIndex = 3))
    assertEquals(listOf(2, 3, 4, 1), vm.uiState.value.editorPages.map { it.sourcePage1Based })
    assertEquals(1, vm.uiState.value.editorUndoStack.size)

    vm.performEditorTool(PdfEditorToolAction.Undo)
    assertEquals(listOf(1, 2, 3, 4), vm.uiState.value.editorPages.map { it.sourcePage1Based })

    vm.performEditorTool(PdfEditorToolAction.Redo)
    assertEquals(listOf(2, 3, 4, 1), vm.uiState.value.editorPages.map { it.sourcePage1Based })

    // 2. Rotar lote (páginas en posiciones 0 y 2 -> orig 2 y 4)
    val pagesAfterReorder = vm.uiState.value.editorPages
    val pairUids = setOf(pagesAfterReorder[0].uid, pagesAfterReorder[2].uid)
    vm.performEditorTool(PdfEditorToolAction.RotatePagesBatch(pairUids))
    assertEquals(listOf(90, 0, 90, 0), vm.uiState.value.editorPages.map { it.extraRotationDeg })

    // 3. Extraer páginas NO contiguas (posiciones 0 y 2) a un nuevo PDF en bóveda
    val docsBeforeExtract = vm.uiState.value.documents.size
    vm.performEditorTool(PdfEditorToolAction.ExtractSelectedPages(pairUids))
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.documents.size > docsBeforeExtract }
    val extractedDoc = vm.uiState.value.documents.firstOrNull { it.displayName.contains("_sel_2p") }
    assertNotNull("Debe haberse guardado el PDF extraído con páginas no contiguas", extractedDoc)
    assertEquals(2, extractedDoc?.pageCount)
    assertTrue(DocumentSecurityValidator.validatePdfBytes(File(extractedDoc!!.filePath).readBytes()).isSuccess)

    // 4. Duplicar lote (2 páginas seleccionadas -> pasa de 4 a 6 páginas en 1 paso)
    vm.performEditorTool(PdfEditorToolAction.DuplicatePagesBatch(pairUids))
    assertEquals(6, vm.uiState.value.editorPages.size)

    // 5. Bloqueo de eliminación total (guarda de última página)
    val allUids = vm.uiState.value.editorPages.map { it.uid }.toSet()
    vm.performEditorTool(PdfEditorToolAction.RemovePagesBatch(allUids))
    assertEquals(6, vm.uiState.value.editorPages.size)
    assertTrue(vm.uiState.value.errorMessage?.contains("al menos una página") == true)

    // 6. Eliminación por lote segura (borra 2 páginas -> quedan 4)
    vm.performEditorTool(PdfEditorToolAction.RemovePagesBatch(pairUids))
    assertEquals(4, vm.uiState.value.editorPages.size)
  }

  @Test
  fun uiCompose360dpValidaMultiSeleccionEditorYGaleriaFormasSellosConAccesibilidad48dp() {
    val engine = AndroidLocalFallbackEngine(context.cacheDir)
    val samplePdf = engine.buildBlankPdf(595f, 842f, pageCount = 3).getOrThrow()
    val pdfFile = File(context.cacheDir, "editor_ui_v115.pdf").apply { writeBytes(samplePdf) }
    val doc = PdfDocumentEntry("doc_v115", "Informe_V115", pdfFile.absolutePath, 3, samplePdf.size.toLong(), 1L)
    val pages = listOf(EditablePdfPage("u1", 1), EditablePdfPage("u2", 2), EditablePdfPage("u3", 3))
    var rotatedBatch: Set<String> = emptySet()

    composeRule.setContent {
      NextScanTheme {
        PdfEditorScreen(
          document = doc,
          pages = pages,
          isBusy = false,
          hasScannedBatch = false,
          savedSignaturePng = null,
          thumbnailLoader = PdfThumbnailLoader(),
          isWideLayout = false,
          onGoToLibrary = {},
          onOpenPageInViewer = { _, _ -> },
          onMovePage = { _, _ -> },
          onRotatePage = {},
          onDuplicatePage = {},
          onRemovePage = {},
          onSaveEdited = {},
          onExtractRange = { _, _ -> },
          onAppendExternalPdf = {},
          onAppendScanBatch = {},
          onStampSignature = { _, _ -> },
          onAddTextAnnotation = {},
          onAddHighlightsBatch = {},
          onAddWatermark = {},
          onAddPageNumbers = {},
          onExportImages = {},
          onPrintPdf = {},
          onStripMetadata = {},
          onRotatePagesBatch = { rotatedBatch = it },
        )
      }
    }

    composeRule.onNodeWithTag("btn_editor_seleccion_multiple").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("header_editor_seleccion_multiple").assertIsDisplayed()
    composeRule.onNodeWithTag("barra_editor_lote").assertIsDisplayed()

    // Verifica objetivos táctiles accesibles >= 48 dp en la barra flotante de lote
    listOf("btn_lote_rotar", "btn_lote_duplicar", "btn_lote_extraer", "btn_lote_borrar").forEach { tag ->
      composeRule.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
    }

    // Al entrar se marca la página activa (u1); marcamos también u3 y rotamos el lote
    composeRule.onNodeWithTag("editor_page_thumb_u3").performClick()
    composeRule.onNodeWithTag("btn_lote_rotar").performClick()
    assertEquals(setOf("u1", "u3"), rotatedBatch)
  }

  @Test
  fun galeriaFormasYSellosYBarraOrdenZDelCompositorRespondenEn360dp() {
    var insertedKind: ComposerShapeKind? = null
    var insertedStampLabel: String? = null
    var broughtFront = false
    var sentBack = false

    val sampleShape = createAddedShapeLayer(layerCount = 0, kind = ComposerShapeKind.RECTANGLE, colorRgb = 0x0A84FF, filled = false)

    composeRule.setContent {
      var showSheet by remember { mutableStateOf(false) }
      NextScanTheme {
        PageComposerLayerActionStrip(
          layerCount = 3,
          selectedLayer = sampleShape,
          canUndoLayer = true,
          canRedoLayer = false,
          canAddBlankPage = true,
          canBringForward = true,
          canSendBackward = true,
          onAddText = {},
          onAddImage = {},
          onAddSignature = {},
          onAddShapeOrStamp = { showSheet = true },
          onAddHighlight = {},
          onAddBlankPage = {},
          onBringForward = { broughtFront = true },
          onSendBackward = { sentBack = true },
          onDuplicateSelected = {},
          onDeleteSelected = {},
          onUndoLayer = {},
          onRedoLayer = {},
        )
        if (showSheet) {
          ComposerShapesAndStampsSheet(
            onInsertShape = { kind, _, _ -> insertedKind = kind },
            onInsertStamp = { label, _, _, _ -> insertedStampLabel = label },
            onDismiss = { showSheet = false },
          )
        }
      }
    }

    composeRule.onNodeWithTag("btn_composer_bring_front").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("btn_composer_send_back").assertIsDisplayed().performClick()
    assertTrue(broughtFront)
    assertTrue(sentBack)

    // Abre la galería desde el chip «+ Formas» e inserta una flecha
    composeRule.onNodeWithTag("btn_composer_add_shape").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("sheet_formas_y_sellos").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_add_shape_arrow").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(ComposerShapeKind.ARROW, insertedKind)

    // Vuelve a abrir la galería, cambia a «Sellos rápidos» e inserta «APROBADO»
    composeRule.onNodeWithTag("btn_composer_add_shape").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("tab_galeria_sellos").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_add_stamp_aprobado").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("APROBADO", insertedStampLabel)
  }
}
