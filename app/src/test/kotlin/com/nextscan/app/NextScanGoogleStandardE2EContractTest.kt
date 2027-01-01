package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.NextScanDebugStrictMode
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.PdfCompareEngine
import com.nextscan.app.data.storage.DevicePdfDiscoveryRepository
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.FrequentProfileStore
import com.nextscan.app.data.storage.StampLibraryStore
import com.nextscan.app.domain.model.FrequentUserProfile
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.StampStudioDialog
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.viewmodel.DevicePdfExplorerController
import com.nextscan.app.ui.viewmodel.NextScanUiState
import com.nextscan.app.ui.viewmodel.PdfPhase2ToolkitController
import com.nextscan.app.ui.viewmodel.PdfPhase3Controller
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de contrato comportamental bajo estándares oficiales de calidad Android (Google):
 * verifica estados reales tras flujos asíncronos, cancelación limpia de tareas en vuelo,
 * prevención de bloqueos en el hilo visual (`StrictMode`), y acotamiento de memoria/recursos nativos.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanGoogleStandardE2EContractTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var engine: AndroidLocalFallbackEngine
  private lateinit var vaultRepo: DocumentVaultRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "documents").deleteRecursively()
    File(context.filesDir, "stamps").deleteRecursively()
    File(context.filesDir, "frequent_profile.json").delete()
    File(context.cacheDir, "compare_contract_tests").deleteRecursively()
    engine = AndroidLocalFallbackEngine(context.cacheDir)
    vaultRepo = DocumentVaultRepository(context, engine)
  }

  @Test
  fun `NextScanDebugStrictMode se activa solo en debug y nunca en release`() {
    assertFalse(NextScanDebugStrictMode.installIfDebug(isDebugBuild = false))
    assertTrue(NextScanDebugStrictMode.installIfDebug(isDebugBuild = true))
  }

  @Test
  fun `PdfCompareEngine respeta cancelacion cooperativa y limite estricto de vistas previas`() {
    assertTrue(PdfCompareEngine.MAX_VISUAL_PREVIEW_PAGES in 1..16)
    val pdfA = buildMinimalPdf("Clausula uno original")
    val pdfB = buildMinimalPdf("Clausula uno modificada")

    var threwCancellation = false
    try {
      PdfCompareEngine.compareBytes(
        firstBytes = pdfA,
        firstName = "A",
        secondBytes = pdfB,
        secondName = "B",
        ensureActiveCheck = { throw CancellationException("Cancelado por cierre de dialogo") },
      )
    } catch (_: CancellationException) {
      threwCancellation = true
    }
    assertTrue("El motor debe abortar al instante si la tarea fue cancelada.", threwCancellation)

    val tmpDir = File(context.cacheDir, "compare_contract_tests").apply { mkdirs() }
    val validFile = File(tmpDir, "valido.pdf").apply { writeBytes(pdfA) }
    val corruptSecond = File(tmpDir, "roto.pdf").apply { writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D)) }

    val report =
      PdfCompareEngine.compareBytes(
        firstBytes = pdfA,
        firstName = "A",
        secondBytes = pdfB,
        secondName = "B",
        visualFiles = validFile to corruptSecond,
      )
    assertEquals(1, report.pages.size)
    assertFalse("Con segundo archivo corrupto debe degradar sin fugas ni fallo.", report.visualComparisonUsed)
  }

  @Test
  fun `PdfPhase2ToolkitController cancela comparacion en vuelo al cerrar dialogo`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val docA = vaultRepo.savePdfAtomic("Contrato_v1", buildMinimalPdf("Contrato v1")).getOrThrow()
      val docB = vaultRepo.savePdfAtomic("Contrato_v2", buildMinimalPdf("Contrato v2")).getOrThrow()
      val controller =
        PdfPhase2ToolkitController(
          scope = scope,
          engine = engine,
          repository = vaultRepo,
          cacheDir = context.cacheDir,
          scheduler = null,
          isLowRamTier = true,
          onVaultChanged = {},
          onNotice = { _, _ -> },
          onBusyChanged = { _, _ -> },
        )

      controller.openCompare(docA)
      controller.runComparison(docA, docB)
      controller.dismissCompare()
      delay(150L)

      val state = controller.state.value
      assertFalse(state.showCompareDialog)
      assertFalse(state.isComparing)
      assertNull("Un resultado tardio nunca debe sobrescribir un dialogo ya cerrado.", state.comparisonReport)
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `PdfPhase3Controller persiste perfil y sellos en IO y cancela AcroForm al cerrar`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val doc = vaultRepo.savePdfAtomic("Form_Test", buildMinimalPdf("Formulario contrato")).getOrThrow()
      val notices = mutableListOf<Pair<String, Boolean>>()
      val controller =
        PdfPhase3Controller(
          scope = scope,
          engine = engine,
          repository = vaultRepo,
          cacheDir = context.cacheDir,
          scheduler = null,
          isLowRamTier = true,
          onVaultChanged = {},
          onNotice = { msg, err -> notices += msg to err },
          onBusyChanged = { _, _ -> },
        )
      val profileStore = FrequentProfileStore(context)
      val stampStore = StampLibraryStore(context)
      controller.attachStoresForTest(profileStore, stampStore)

      controller.openAcroForm(doc)
      controller.dismissAcroForm()
      delay(120L)
      assertFalse(controller.state.value.showAcroFormDialog)
      assertFalse(controller.state.value.isLoadingForm)

      controller.saveFrequentProfile(FrequentUserProfile(fullName = "Lucia Mendez", email = "lucia@nextscan.local"))
      controller.saveStampAsset("Aprobado", createTinyPngBytes())
      waitUntilCondition {
        controller.state.value.frequentProfile.fullName == "Lucia Mendez" &&
          controller.state.value.savedStamps.size == 1
      }
      assertEquals("Lucia Mendez", profileStore.load().fullName)
      val savedId = controller.state.value.savedStamps.first().id

      controller.deleteStampAsset(savedId)
      waitUntilCondition { controller.state.value.savedStamps.isEmpty() }
      assertTrue(stampStore.listStamps().isEmpty())
      assertTrue(notices.none { it.second })
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `DevicePdfExplorerController soporta recargas seguidas sin quedarse cargando`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val discoveryRepo = DevicePdfDiscoveryRepository(context, engine)
      val uiState = MutableStateFlow(NextScanUiState())
      val controller =
        DevicePdfExplorerController(
          scope = scope,
          discoveryRepo = discoveryRepo,
          vaultRepository = vaultRepo,
          uiStateFlow = uiState,
          onReloadVaultDocuments = { emptyList() },
          onNotice = { _, _ -> },
        )

      controller.refreshDevicePdfs()
      controller.refreshDevicePdfs()
      controller.refreshDevicePdfs()
      waitUntilCondition { !controller.explorerState.value.isLoading }

      assertFalse(controller.explorerState.value.isLoading)
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `StampStudioDialog responde fluido a cambios de tinta sin congelar UI ni habilitar guardar vacio`() {
    val doc = PdfDocumentEntry("s1", "Recibo", "/tmp/recibo.pdf", 2, 12_000L, 1_700_000_000_000L)
    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          StampStudioDialog(
            document = doc,
            savedStamps = emptyList(),
            onSaveStamp = { _, _ -> },
            onDeleteStamp = {},
            onStampOntoPdf = { _, _ -> },
            onDismiss = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dialogo_estudio_sellos_fase3").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_guardar_sello_biblioteca").assertIsNotEnabled()
    composeRule.onNodeWithTag("chip_tinta_sello_1").performClick()
    composeRule.onNodeWithTag("chip_tinta_sello_2").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_guardar_sello_biblioteca").assertIsNotEnabled()
  }

  private suspend fun waitUntilCondition(timeoutMs: Long = 2_500L, predicate: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      if (predicate()) return
      delay(25L)
    }
    assertTrue("La operacion asincrona no convergio dentro de ${timeoutMs}ms.", predicate())
  }

  private fun createTinyPngBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(Color.WHITE)
    for (x in 6..18) {
      for (y in 8..16) bmp.setPixel(x, y, Color.BLUE)
    }
    return ByteArrayOutputStream().use { out ->
      bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
      bmp.recycle()
      out.toByteArray()
    }
  }

  private fun buildMinimalPdf(text: String): ByteArray {
    val stream = "BT /F1 12 Tf 72 720 Td ($text) Tj ET"
    val objects =
      listOf(
        "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
        "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
        "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
        "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
        "5 0 obj\n<< /Length ${stream.length} >>\nstream\n$stream\nendstream\nendobj\n",
      )
    val sb = StringBuilder("%PDF-1.4\n")
    val offsets = mutableListOf(0)
    for (obj in objects) {
      offsets += sb.length
      sb.append(obj)
    }
    val xrefStart = sb.length
    sb.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
    for (i in 1..objects.size) {
      sb.append(offsets[i].toString().padStart(10, '0')).append(" 00000 n \n")
    }
    sb.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
    return sb.toString().toByteArray(Charsets.US_ASCII)
  }
}
