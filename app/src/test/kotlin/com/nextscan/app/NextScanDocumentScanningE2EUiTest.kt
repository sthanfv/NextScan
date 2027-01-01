package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Prueba de interfaz de usuario de extremo a extremo (E2E) con Compose UI Test para el
 * **flujo principal de escaneo de documentos** en NextScan:
 * 1. Navegación desde Biblioteca → Menú Crear → Escáner, selección de filtro óptico, captura
 *    multipágina en Modo Lote con tira viva, filtro masivo en el panel de revisión, nombrado,
 *    compilación a PDF real en bóveda (validado bit a bit) y apertura en el Visor PDF.
 * 2. Retoma de una hoja en su lugar desde el panel de lote + exportación en **Modo Cédula A4**.
 * 3. Guardia de salida segura cuando existen páginas escaneadas sin guardar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanDocumentScanningE2EUiTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var engine: AndroidLocalFallbackEngine
  private lateinit var repository: DocumentVaultRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "documents").deleteRecursively()
    File(context.filesDir, "drafts").deleteRecursively()
    File(context.filesDir, "signatures").deleteRecursively()
    engine = AndroidLocalFallbackEngine(context.cacheDir)
    repository = DocumentVaultRepository(context, engine)
  }

  @Test
  fun flujoPrincipalEscaneoMultipaginaFiltrosLoteExportacionYVisor() {
    val vm = createRealViewModel()
    val pageJpeg = createRealDocumentJpeg(accentColor = Color.rgb(32, 64, 140))

    composeRule.setContent {
      NextScanTheme {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }
    composeRule.waitForIdle()

    // 1. Desde Biblioteca, abrir el menú Crear y entrar al Escáner de documentos
    composeRule.onNodeWithTag("cabecera_cristal_biblioteca").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_crear_menu").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_nuevo_escaneo").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(NextScanTab.ESCANEAR, vm.uiState.value.selectedTab)

    // 2. Verificar controles principales del escáner y cambiar el filtro óptico desde la UI
    composeRule.onNodeWithTag("btn_volver_documentos").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_modo_lote").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_capturar_camara").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_galeria_escaner").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_filtro_documento_color").performClick()
    composeRule.waitForIdle()
    assertEquals(ScanFilterMode.DOCUMENTO_COLOR, vm.uiState.value.activeFilter)

    // 3. Escanear 2 páginas reales en Modo Lote y comprobar la tira viva de miniaturas
    vm.addImageBytesToScanBatch(pageJpeg)
    waitForBatchCondition(vm) { it.scannedPages.size == 1 && !it.isBusy && it.pendingBatchCaptures == 0 }
    vm.addImageBytesToScanBatch(pageJpeg)
    waitForBatchCondition(vm) { it.scannedPages.size == 2 && !it.isBusy && it.pendingBatchCaptures == 0 }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("tira_lote_vivo").assertIsDisplayed()
    composeRule.onNodeWithTag("filmstrip_page_1").assertIsDisplayed()
    composeRule.onNodeWithTag("filmstrip_page_2").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_lote_listo_pdf").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    // 4. En el panel de revisión del lote: aplicar filtro masivo, nombrar el PDF y compilarlo
    composeRule.onNodeWithTag("btn_lote_filtro_masivo").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chip_lote_masivo_escala_grises").performClick()
    waitForBatchCondition(vm) {
      !it.isBusy && it.scannedPages.size == 2 && it.scannedPages.all { p -> p.filterMode == ScanFilterMode.ESCALA_GRISES }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("input_nombre_pdf_lote").performScrollTo().performTextInput("Contrato_Escaneado_E2E")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_guardar_pdf").performScrollTo().performClick()

    // 5. Esperar a que el PDF real se compile y guarde atómicamente en la biblioteca
    waitForBatchCondition(vm) {
      !it.isBusy && it.selectedTab == NextScanTab.DOCUMENTOS && it.documents.isNotEmpty()
    }
    composeRule.waitForIdle()

    assertTrue("El lote debe vaciarse tras exportar el PDF.", vm.uiState.value.scannedPages.isEmpty())
    val savedDoc = vm.uiState.value.documents.firstOrNull { it.displayName == "Contrato_Escaneado_E2E" }
    assertNotNull("El PDF escaneado debe existir en la biblioteca.", savedDoc)
    assertEquals(2, savedDoc!!.pageCount)
    val savedFile = File(savedDoc.filePath)
    assertTrue("El archivo PDF debe existir en disco.", savedFile.isFile && savedFile.length() > 128L)
    assertTrue("El PDF exportado debe pasar validación de seguridad.", DocumentSecurityValidator.validatePdfBytes(savedFile.readBytes()).isSuccess)

    // 6. Abrir el PDF recién escaneado desde su tarjeta en la Biblioteca y navegar a la página 2
    composeRule.onNodeWithTag("doc_card_${savedDoc.id}").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_dialog").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_page_counter").assertTextEquals("1/2")
    composeRule.onNodeWithTag("visor_btn_next").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_page_counter").assertTextEquals("2/2")
  }

  @Test
  fun flujoEscaneoModoCedulaYRetomaEnSuLugarDesdeInterfaz() {
    val vm = createRealViewModel()
    val frontJpeg = createRealDocumentJpeg(accentColor = Color.rgb(20, 90, 160))
    val backJpeg = createRealDocumentJpeg(accentColor = Color.rgb(160, 45, 45))

    composeRule.setContent {
      NextScanTheme {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }
    composeRule.waitForIdle()

    // Ir al escáner y capturar frente y reverso
    composeRule.onNodeWithTag("btn_crear_menu").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_nuevo_escaneo").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    vm.addImageBytesToScanBatch(frontJpeg)
    waitForBatchCondition(vm) { it.scannedPages.size == 1 && !it.isBusy && it.pendingBatchCaptures == 0 }
    vm.addImageBytesToScanBatch(backJpeg)
    waitForBatchCondition(vm) { it.scannedPages.size == 2 && !it.isBusy && it.pendingBatchCaptures == 0 }
    composeRule.waitForIdle()

    val firstPageId = vm.uiState.value.scannedPages.first().id

    // Abrir revisión del lote y pulsar Retomar sobre la primera página
    composeRule.onNodeWithTag("btn_revisar_lote").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_lote_retomar_$firstPageId").performClick()
    composeRule.waitForIdle()

    assertEquals(firstPageId, vm.uiState.value.retakingPageId)
    composeRule.onNodeWithTag("banner_retomar_pagina").assertIsDisplayed()

    // Capturar reemplazo: sustituye la página 1 sin agregar una tercera hoja
    vm.addImageBytesToScanBatch(frontJpeg)
    waitForBatchCondition(vm) { it.retakingPageId == null && it.scannedPages.size == 2 && !it.isBusy && it.pendingBatchCaptures == 0 }
    composeRule.waitForIdle()

    assertNull(vm.uiState.value.retakingPageId)
    assertEquals(2, vm.uiState.value.scannedPages.size)
    composeRule.onNodeWithTag("banner_retomar_pagina").assertDoesNotExist()

    // Exportar como Cédula A4 (combina frente y reverso en 1 sola hoja A4)
    composeRule.onNodeWithTag("btn_revisar_lote").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("input_nombre_pdf_lote").performScrollTo().performTextInput("Cedula_E2E")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_modo_cedula").performScrollTo().assertIsDisplayed().performClick()

    waitForBatchCondition(vm) {
      !it.isBusy && it.selectedTab == NextScanTab.DOCUMENTOS && it.documents.isNotEmpty()
    }
    composeRule.waitForIdle()

    val idCardDoc = vm.uiState.value.documents.firstOrNull { it.displayName == "Cedula_E2E" }
    assertNotNull("El PDF de Cédula A4 debe aparecer en la biblioteca.", idCardDoc)
    assertEquals(1, idCardDoc!!.pageCount)
    assertTrue(DocumentSecurityValidator.validatePdfBytes(File(idCardDoc.filePath).readBytes()).isSuccess)
    composeRule.onNodeWithTag("doc_card_${idCardDoc.id}").assertIsDisplayed()
  }

  @Test
  fun flujoSalidaSeguraConLoteActivoProtegePaginasYPermiteDescartar() {
    val vm = createRealViewModel()
    val sampleJpeg = createRealDocumentJpeg(accentColor = Color.rgb(40, 120, 75))

    composeRule.setContent {
      NextScanTheme {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("btn_crear_menu").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_nuevo_escaneo").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    vm.addImageBytesToScanBatch(sampleJpeg)
    waitForBatchCondition(vm) { it.scannedPages.size == 1 && !it.isBusy && it.pendingBatchCaptures == 0 }
    composeRule.waitForIdle()

    // Intentar salir con 1 página sin exportar muestra diálogo de confirmación
    composeRule.onNodeWithTag("btn_volver_documentos").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_salir_revisar_lote").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_salir_conservar_lote").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_salir_descartar_lote").assertIsDisplayed().performClick()

    waitForBatchCondition(vm) { it.selectedTab == NextScanTab.DOCUMENTOS && it.scannedPages.isEmpty() && !it.isBusy }
    composeRule.waitForIdle()

    assertEquals(NextScanTab.DOCUMENTOS, vm.uiState.value.selectedTab)
    assertTrue(vm.uiState.value.scannedPages.isEmpty())
    composeRule.onNodeWithTag("cabecera_cristal_biblioteca").assertIsDisplayed()
  }

  private fun createRealViewModel(): NextScanViewModel {
    val profile =
      DevicePerformanceProfile(
        isLowRamTier = false,
        recommendedMaxScanSidePx = 1200,
        recommendedJpegQuality = 80,
        enableGpuGlassEffect = false,
      )
    return NextScanViewModel(engine = engine, repository = repository, perfProfile = profile)
  }

  private fun waitForBatchCondition(
    vm: NextScanViewModel,
    timeoutMs: Long = 8_000L,
    predicate: (com.nextscan.app.ui.viewmodel.NextScanUiState) -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (predicate(vm.uiState.value)) return
      Thread.sleep(30L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue("El flujo asíncrono de escaneo no alcanzó el estado esperado a tiempo.", predicate(vm.uiState.value))
  }

  private fun createRealDocumentJpeg(accentColor: Int): ByteArray {
    val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(Color.rgb(225, 225, 225))
    for (y in 24 until 296) {
      for (x in 20 until 220) {
        val isHeaderBand = y in 44..68 && x in 36..204
        bmp.setPixel(x, y, if (isHeaderBand) accentColor else Color.WHITE)
      }
    }
    return ByteArrayOutputStream().use { out ->
      bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
      bmp.recycle()
      out.toByteArray()
    }
  }
}
