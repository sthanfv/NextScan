package com.nextscan.app

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.NextScanViewModel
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
 * validan el comportamiento real de escaneo, exportación PDF, Modo Cédula, edición, unión y manejo de errores.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanEndToEndFlowTest {

  @get:Rule
  val composeRule = createComposeRule()

  private class TestableScanEngine(private val failNextScan: Boolean = false) : NativeScanEngine {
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
          adviceEs = "Poca luz detectada: enciende la linterna.",
        ),
      )
    }

    override fun processDocumentPage(
      inputBytes: ByteArray,
      quad: DocumentQuadModel,
      filterMode: ScanFilterMode,
      maxSidePx: Int,
      jpegQuality: Int,
    ): Result<ByteArray> = Result.success(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))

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

    override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${pages.size}\n%%EOF".toByteArray())

    override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${(toPage1Based - fromPage1Based + 1).coerceAtLeast(1)}\n%%EOF".toByteArray())

    override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> = Result.success(pdfBytes)
  }

  private fun createViewModel(engine: NativeScanEngine = TestableScanEngine()): NextScanViewModel {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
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

    // 1. Escanear 2 páginas y verificar consejo óptico
    vm.addImageBytesToScanBatch(samplePhoto)
    waitUntilIdle(vm)
    vm.addImageBytesToScanBatch(samplePhoto)
    waitUntilIdle(vm)
    assertEquals(2, vm.uiState.value.scannedPages.size)
    assertTrue(vm.uiState.value.opticalAdvice.contains("Poca luz"))

    // 2. Exportar lote a PDF multipágina (2 páginas)
    vm.exportScanBatchToPdf("Contrato_Test", idCardMode = false)
    waitUntilIdle(vm)
    assertEquals(1, vm.uiState.value.documents.size)
    val doc1 = vm.uiState.value.documents.first()
    assertEquals(2, doc1.pageCount)

    // 3. Abrir en Editor, rotar página 1, eliminar página 2 y guardar copia -> 1 página
    vm.openInEditor(doc1)
    val p1Uid = vm.uiState.value.editorPages[0].uid
    val p2Uid = vm.uiState.value.editorPages[1].uid
    vm.rotateEditorPage(p1Uid)
    assertEquals(90, vm.uiState.value.editorPages[0].extraRotationDeg)
    vm.removeEditorPage(p2Uid)
    vm.saveEditedPdf()
    waitUntilIdle(vm)
    assertEquals(2, vm.uiState.value.documents.size)

    // 4. Seleccionar los 2 PDFs (2 + 1 páginas) y unirlos -> 3 páginas
    vm.uiState.value.documents.forEach { vm.toggleMergeSelection(it.id) }
    vm.mergeSelectedDocuments()
    waitUntilIdle(vm)
    val merged = vm.uiState.value.documents.firstOrNull { it.displayName.startsWith("Unido_") }
    assertNotNull("Debe existir el documento unido en la biblioteca", merged)
    assertEquals(3, merged!!.pageCount)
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
  fun interfazComposeRenderizaBibliotecaYNavegaAlEscanerYEditor() {
    val vm = createViewModel()
    composeRule.setContent {
      NextScanTheme {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }

    composeRule.onNodeWithText("NextScan").assertIsDisplayed()
    composeRule.onNodeWithText("Sin documentos guardados todavía").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_nuevo_escaneo").performClick()
    composeRule.waitForIdle()
    assertEquals(NextScanTab.ESCANEAR, vm.uiState.value.selectedTab)
  }
}
