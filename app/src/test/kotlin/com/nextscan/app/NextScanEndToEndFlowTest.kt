package com.nextscan.app

import android.content.Context
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Pruebas reales de flujo completo (ViewModel + Repositorio en disco real + Compose UI Test):
 * validan escaneo, recorte, perfiles de compresión, exportación PDF, Modo Cédula, toque directo en
 * tarjeta, extracción de rango, reordenamiento real, firma manuscrita, unión y reporte de errores.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanEndToEndFlowTest {

  @get:Rule
  val composeRule = createComposeRule()

  private class TestableScanEngine(private val failNextScan: Boolean = false) : NativeScanEngine {
    var lastMaxSideRequested: Int = 0
    var lastJpegQualityRequested: Int = 0
    var lastReorderSourceOrder: List<Int> = emptyList()
    var lastSignaturePlacement: PdfSignaturePlacement? = null
    var lastTextAnnotation: PdfTextAnnotation? = null
    var lastHighlight: PdfHighlightPlacement? = null
    var lastWatermark: String? = null
    var pageNumbersApplied: Boolean = false

    override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> {
      if (failNextScan) return Result.failure(IllegalStateException("Imagen dañada: prueba de error visible."))
      return Result.success(
        OpticalDiagnosis(
          suggestedQuad = DocumentQuadModel(),
          meanBrightness = 60f,
          effectiveContrast = 45f,
          sharpnessScore = 30f,
          isLowLight = true,
          isHazyOrBlurry = true,
          adviceEs = "Poca luz detectada: enciende la linterna o prueba el filtro «Realce Pro».",
        ),
      )
    }

    override fun processDocumentPage(
      inputBytes: ByteArray,
      quad: DocumentQuadModel,
      filterMode: ScanFilterMode,
      maxSidePx: Int,
      jpegQuality: Int,
    ): Result<ByteArray> {
      lastMaxSideRequested = maxSidePx
      lastJpegQualityRequested = jpegQuality
      return Result.success(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
    }

    override fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${jpegPages.size}\n%%EOF".toByteArray())

    override fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:1\n%%EOF".toByteArray())

    override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> {
      val text = String(pdfBytes)
      val match = Regex("%PAGES:(\\d+)").find(text)
      return if (text.startsWith("%PDF-") && match != null) {
        Result.success(match.groupValues[1].toInt())
      } else {
        Result.failure(IllegalArgumentException("PDF inválido"))
      }
    }

    override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> {
      val total = pdfs.sumOf { inspectPdfPageCount(it).getOrDefault(0) }
      return Result.success("%PDF-1.4\n%PAGES:$total\n%%EOF".toByteArray())
    }

    override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> {
      lastReorderSourceOrder = pages.map { it.sourcePage1Based }
      return Result.success("%PDF-1.4\n%PAGES:${pages.size}\n%%EOF".toByteArray())
    }

    override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${(toPage1Based - fromPage1Based + 1).coerceAtLeast(1)}\n%%EOF".toByteArray())

    override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> = Result.success(pdfBytes)

    override fun stampSignatureOnPdf(
      pdfBytes: ByteArray,
      signaturePng: ByteArray,
      placement: PdfSignaturePlacement,
    ): Result<ByteArray> {
      lastSignaturePlacement = placement
      return Result.success(pdfBytes)
    }

    override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation): Result<ByteArray> {
      lastTextAnnotation = annotation
      return Result.success(pdfBytes)
    }

    override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> {
      lastHighlight = highlight
      return Result.success(pdfBytes)
    }

    override fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float): Result<ByteArray> {
      lastWatermark = text
      return Result.success(pdfBytes)
    }

    override fun addPageNumbersToPdf(pdfBytes: ByteArray): Result<ByteArray> {
      pageNumbersApplied = true
      return Result.success(pdfBytes)
    }

    override fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int): Result<ByteArray> {
      lastMaxSideRequested = maxSidePx
      lastJpegQualityRequested = jpegQuality
      return Result.success(pdfBytes)
    }

    override fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? =
      if (lumaBytes.isNotEmpty() && width > 0 && height > 0) DocumentQuadModel() else null

    override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> =
      Result.success(jpegBytes to jpegBytes)
  }

  private fun createViewModel(engine: NativeScanEngine = TestableScanEngine()): NextScanViewModel {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    File(ctx.filesDir, "signatures").deleteRecursively()
    val repo = DocumentVaultRepository(ctx, engine)
    val profile = DevicePerformanceProfile(false, 2000, 82, false)
    return NextScanViewModel(engine, repo, profile)
  }

  private fun waitUntilIdle(vm: NextScanViewModel) {
    repeat(120) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.isBusy) {
        Thread.sleep(20)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!vm.uiState.value.isBusy) return
      }
      Thread.sleep(25)
    }
  }

  @Test
  fun flujoCompletoEscanearExportarEditarYUnirPdfsFuncionaDeExtremoAExtremo() {
    val vm = createViewModel()
    val samplePhoto = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)

    vm.addImageBytesToScanBatch(samplePhoto)
    waitUntilIdle(vm)
    vm.addImageBytesToScanBatch(samplePhoto)
    waitUntilIdle(vm)
    assertEquals(2, vm.uiState.value.scannedPages.size)
    assertTrue(vm.uiState.value.opticalAdvice.contains("Realce Pro"))

    vm.exportScanBatchToPdf("Contrato_Test", idCardMode = false)
    waitUntilIdle(vm)
    assertEquals(1, vm.uiState.value.documents.size)
    val doc1 = vm.uiState.value.documents.first()
    assertEquals(2, doc1.pageCount)

    vm.openInEditor(doc1)
    val p1Uid = vm.uiState.value.editorPages[0].uid
    val p2Uid = vm.uiState.value.editorPages[1].uid
    vm.rotateEditorPage(p1Uid)
    assertEquals(90, vm.uiState.value.editorPages[0].extraRotationDeg)
    vm.removeEditorPage(p2Uid)
    vm.saveEditedPdf()
    waitUntilIdle(vm)
    assertEquals(2, vm.uiState.value.documents.size)

    vm.uiState.value.documents.forEach { vm.toggleMergeSelection(it.id) }
    vm.mergeSelectedDocuments()
    waitUntilIdle(vm)
    val merged = vm.uiState.value.documents.firstOrNull { it.displayName.startsWith("Unido_") }
    assertNotNull("Debe existir el documento unido en la biblioteca", merged)
    assertEquals(3, merged!!.pageCount)
  }

  @Test
  fun editorExtraeRangoMuevePaginasEnOrdenRealEstampaFirmaYComprimeLigero() {
    val engine = TestableScanEngine()
    val vm = createViewModel(engine)
    val samplePhoto = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)

    // Escanear 3 páginas, aplicar recorte 4 esquinas y exportar con perfil Ligero (< 2 MB)
    repeat(3) {
      vm.addImageBytesToScanBatch(samplePhoto)
      waitUntilIdle(vm)
    }
    val customQuad = DocumentQuadModel(
      topLeft = NormalizedCorner(0.1f, 0.1f),
      topRight = NormalizedCorner(0.9f, 0.1f),
      bottomRight = NormalizedCorner(0.9f, 0.9f),
      bottomLeft = NormalizedCorner(0.1f, 0.9f),
    )
    vm.reprocessScannedPage(vm.uiState.value.scannedPages.first().id, ScanFilterMode.DOCUMENTO_COLOR, customQuad)
    waitUntilIdle(vm)
    assertEquals(customQuad, vm.uiState.value.scannedPages.first().quad)

    vm.updateScanConfig(exportProfile = PdfExportProfile.LIGERA)
    vm.exportScanBatchToPdf("Expediente", idCardMode = false)
    waitUntilIdle(vm)
    assertEquals(PdfExportProfile.LIGERA.maxSidePx, engine.lastMaxSideRequested)
    assertEquals(PdfExportProfile.LIGERA.jpegQuality, engine.lastJpegQualityRequested)

    val doc = vm.uiState.value.documents.first()
    assertEquals(3, doc.pageCount)

    // Abrir en Editor, mover página 1 al final -> orden real [2, 3, 1] y guardar
    vm.openInEditor(doc)
    vm.moveEditorPage(0, 1)
    vm.moveEditorPage(1, 1)
    assertEquals(listOf(2, 3, 1), vm.uiState.value.editorPages.map { it.sourcePage1Based })
    vm.saveEditedPdf()
    waitUntilIdle(vm)
    assertEquals(listOf(2, 3, 1), engine.lastReorderSourceOrder)

    // Extraer rango [2..3] -> nuevo PDF de 2 páginas
    vm.performEditorTool(PdfEditorToolAction.ExtractRange(2, 3))
    waitUntilIdle(vm)
    val extracted = vm.uiState.value.documents.firstOrNull { it.displayName.contains("_p2_3") }
    assertNotNull("Debe haberse guardado el rango extraído", extracted)
    assertEquals(2, extracted!!.pageCount)

    // Estampar firma manuscrita con sello de fecha
    val placement = PdfSignaturePlacement(page1Based = 1, xNorm = 0.5f, yNorm = 0.7f, widthNorm = 0.3f, heightNorm = 0.12f, dateLabel = "Firmado 25/12/2026")
    vm.performEditorTool(PdfEditorToolAction.StampSignature(byteArrayOf(1, 2, 3, 4), placement))
    waitUntilIdle(vm)
    assertEquals(placement, engine.lastSignaturePlacement)
    assertNotNull("La firma debe guardarse localmente para reutilizarla", vm.uiState.value.savedSignature)

    // Escribir texto con corrector blanco, resaltar, marca de agua y numerar páginas
    val ann = PdfTextAnnotation(1, 0.2f, 0.3f, 14f, 0x0A84FF, true, "Aprobado")
    vm.performEditorTool(PdfEditorToolAction.AddTextAnnotation(ann))
    waitUntilIdle(vm)
    assertEquals(ann, engine.lastTextAnnotation)

    val hi = PdfHighlightPlacement(1, 0.1f, 0.4f, 0.7f, 0.05f, 0xFFEB3B)
    vm.performEditorTool(PdfEditorToolAction.AddHighlight(hi))
    waitUntilIdle(vm)
    assertEquals(hi, engine.lastHighlight)

    vm.performEditorTool(PdfEditorToolAction.AddWatermark("CONFIDENCIAL"))
    waitUntilIdle(vm)
    assertEquals("CONFIDENCIAL", engine.lastWatermark)

    vm.performEditorTool(PdfEditorToolAction.AddPageNumbers)
    waitUntilIdle(vm)
    assertTrue(engine.pageNumbersApplied)
  }

  @Test
  fun erroresRealesYModoCedulaInvalidoSeReportanSiempreSinFallasSilenciosas() {
    val failingVm = createViewModel(TestableScanEngine(failNextScan = true))
    failingVm.addImageBytesToScanBatch(byteArrayOf(1, 2, 3))
    waitUntilIdle(failingVm)
    assertTrue(
      "El error real debe ser visible en uiState.errorMessage",
      failingVm.uiState.value.errorMessage?.contains("Imagen dañada") == true,
    )

    val normalVm = createViewModel()
    normalVm.addImageBytesToScanBatch(byteArrayOf(1, 2, 3))
    waitUntilIdle(normalVm)
    normalVm.exportScanBatchToPdf("Cedula", idCardMode = true)
    assertTrue(
      "Modo Cédula con 1 página debe avisar que requiere exactamente 2 páginas",
      normalVm.uiState.value.errorMessage?.contains("exactamente 2 páginas") == true,
    )
  }

  @Test
  fun interfazComposeRenderizaBibliotecaToqueEnTarjetaAbreVisorYNavegaAlEscaner() {
    val vm = createViewModel()
    val samplePhoto = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
    vm.addImageBytesToScanBatch(samplePhoto)
    waitUntilIdle(vm)
    vm.exportScanBatchToPdf("Factura_Toque", idCardMode = false)
    waitUntilIdle(vm)
    val savedDoc = vm.uiState.value.documents.first()

    composeRule.setContent {
      NextScanTheme {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }

    composeRule.onNodeWithText("Documentos").assertIsDisplayed()
    composeRule.onNodeWithTag("doc_card_${savedDoc.id}").performClick()
    composeRule.waitForIdle()
    assertEquals(savedDoc.id, vm.uiState.value.viewerRequest?.document?.id)

    vm.closeViewer()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_crear_menu").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_nuevo_escaneo").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(NextScanTab.ESCANEAR, vm.uiState.value.selectedTab)

    composeRule.onNodeWithTag("btn_volver_documentos").performClick()
    composeRule.waitForIdle()
    assertEquals(NextScanTab.DOCUMENTOS, vm.uiState.value.selectedTab)
  }

  @Test
  fun cuadriculaEditorReordenaHojasYVisorHorizontalPagerAbreYAvanzaPaginas() {
    val vm = createViewModel()
    val samplePhoto = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
    repeat(3) {
      vm.addImageBytesToScanBatch(samplePhoto)
      waitUntilIdle(vm)
    }
    vm.exportScanBatchToPdf("Manual_3Pags", idCardMode = false)
    waitUntilIdle(vm)
    val doc = vm.uiState.value.documents.first()
    vm.openInEditor(doc)

    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassEnabled = true) {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }

    composeRule.onNodeWithTag("editor_pages_grid").assertIsDisplayed()
    assertEquals(listOf(1, 2, 3), vm.uiState.value.editorPages.map { it.sourcePage1Based })
    composeRule.onNodeWithTag("btn_editor_pagina_orden").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_editor_down").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(listOf(2, 1, 3), vm.uiState.value.editorPages.map { it.sourcePage1Based })

    // Abre el visor directamente en la página 2 (índice 1) y avanza a la página 3 con el control del pager
    vm.openViewer(doc, initialPageIndex = 1)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_pager").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_page_counter").assertTextEquals("2/3")
    composeRule.onNodeWithTag("visor_btn_next").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_page_counter").assertTextEquals("3/3")
  }
}
