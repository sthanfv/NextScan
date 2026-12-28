package com.nextscan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.biometric.BiometricManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.BiometricLockHelper
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.PdfExportAndPrintHelper
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.components.QuadStabilityTracker
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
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
 * Pruebas de regresión de la auditoría forense v1.6.0: validan rotación de coordenadas de cámara,
 * biometría por nivel de API, sanitización y herencia de carpetas, guardia anti-OOM al listar PDFs
 * gigantes corruptos, sincronización al renombrar un PDF abierto y permisos del chooser de compartir.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanForensicRemediationTest {

  @get:Rule
  val composeRule = createComposeRule()

  private class ForensicTestEngine : NativeScanEngine {
    override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> =
      Result.success(OpticalDiagnosis(DocumentQuadModel(), 140f, 90f, 80f, false, false, ""))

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
      val count = Regex("%PAGES:(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
      return if (text.startsWith("%PDF-") && count > 0) Result.success(count) else Result.failure(IllegalArgumentException("PDF inválido"))
    }

    override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${pdfs.size}\n%%EOF".toByteArray())

    override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${pages.size}\n%%EOF".toByteArray())

    override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:1\n%%EOF".toByteArray())

    override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> = Result.success(pdfBytes)
    override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement) = Result.success(pdfBytes)
    override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation) = Result.success(pdfBytes)
    override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement) = Result.success(pdfBytes)
    override fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float) = Result.success(pdfBytes)
    override fun addPageNumbersToPdf(pdfBytes: ByteArray) = Result.success(pdfBytes)
    override fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int) = Result.success(pdfBytes)
    override fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? = null
    override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> = Result.success(jpegBytes to jpegBytes)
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
  fun rotacionDeCuadrilateroMapeaSensorA90y180y270GradosConPrecision() {
    val sensorQuad =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0.10f, 0.20f),
        topRight = NormalizedCorner(0.85f, 0.20f),
        bottomRight = NormalizedCorner(0.85f, 0.70f),
        bottomLeft = NormalizedCorner(0.10f, 0.70f),
      )

    assertEquals(sensorQuad, QuadStabilityTracker.rotateNormalizedQuad(sensorQuad, 0))

    val r90 = QuadStabilityTracker.rotateNormalizedQuad(sensorQuad, 90)
    // 90° horario: (x, y) -> (1 - y, x) y reordenado canónico (BL -> TL, TL -> TR, TR -> BR, BR -> BL)
    assertEquals(0.30f, r90.topLeft.x, 0.001f)
    assertEquals(0.10f, r90.topLeft.y, 0.001f)
    assertEquals(0.80f, r90.topRight.x, 0.001f)
    assertEquals(0.10f, r90.topRight.y, 0.001f)
    assertEquals(0.80f, r90.bottomRight.x, 0.001f)
    assertEquals(0.85f, r90.bottomRight.y, 0.001f)
    assertEquals(0.30f, r90.bottomLeft.x, 0.001f)
    assertEquals(0.85f, r90.bottomLeft.y, 0.001f)

    val r180 = QuadStabilityTracker.rotateNormalizedQuad(sensorQuad, 180)
    // 180°: (x, y) -> (1 - x, 1 - y) con BR -> TL
    assertEquals(0.15f, r180.topLeft.x, 0.001f)
    assertEquals(0.30f, r180.topLeft.y, 0.001f)
    assertEquals(0.90f, r180.bottomRight.x, 0.001f)
    assertEquals(0.80f, r180.bottomRight.y, 0.001f)

    val r270 = QuadStabilityTracker.rotateNormalizedQuad(sensorQuad, 270)
    // 270° horario: (x, y) -> (y, 1 - x) con TR -> TL
    assertEquals(0.20f, r270.topLeft.x, 0.001f)
    assertEquals(0.15f, r270.topLeft.y, 0.001f)
    assertEquals(0.70f, r270.topRight.x, 0.001f)
    assertEquals(0.15f, r270.topRight.y, 0.001f)
  }

  @Test
  fun biometriaUsaFuerteEnAndroid11YCompatibilidadEnApi26A29() {
    val api30Mask = BiometricLockHelper.allowedAuthenticators(Build.VERSION_CODES.R)
    assertEquals(
      BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
      api30Mask,
    )

    val api28Mask = BiometricLockHelper.allowedAuthenticators(Build.VERSION_CODES.P)
    assertEquals(
      BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
      api28Mask,
    )
  }

  @Test
  fun sanitizacionCarpetasGuardiaOomListadoYPermisosChooserFuncionan(): Unit = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val repo =
      DocumentVaultRepository(
        context = ctx,
        engine = ForensicTestEngine(),
        shareUriResolver = { file ->
          if (File.separatorChar == '/') {
            androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
          } else {
            Uri.parse("content://${ctx.packageName}.fileprovider/documents/${file.name}")
          }
        },
      )

    // Sanitización de nombres de carpeta: sin caracteres de control ni exceso de longitud
    val dirtyFolder = "  Facturas\u0000\n\t   Empresariales 2026 Muy Larga  "
    val cleanFolder = VaultMetadataStore.sanitizeFolderName(dirtyFolder)
    assertFalse(cleanFolder.contains('\n'))
    assertFalse(cleanFolder.contains('\u0000'))
    assertTrue(cleanFolder.length <= VaultMetadataStore.MAX_FOLDER_NAME_LENGTH)

    val saved = repo.savePdfAtomic("Poliza_Auto", "%PDF-1.4\n%PAGES:2\n%%EOF".toByteArray(), initialFolder = dirtyFolder).getOrThrow()
    assertEquals(cleanFolder, saved.folder)

    // Archivo gigante > 40 MB corrupto dentro de documents/ no debe leerse completo ni provocar OOM al listar
    val giantCorrupt = File(File(ctx.filesDir, "documents"), "gigante_corrupto.pdf")
    RandomAccessFile(giantCorrupt, "rw").use { raf ->
      raf.setLength(DocumentVaultRepository.MAX_SAFE_LOW_RAM_PDF_BYTES + 4096L)
    }
    val docs = repo.listSavedDocuments()
    assertEquals("Solo debe listar el PDF válido e ignorar el gigante corrupto sin OOM", 1, docs.size)
    assertEquals(saved.id, docs.first().id)
    giantCorrupt.delete()

    // Limpia sCache estático de FileProvider (aislamiento entre directorios temporales de Robolectric)
    runCatching {
      val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
      field.isAccessible = true
      (field.get(null) as? MutableMap<*, *>)?.clear()
    }
    // Intent chooser para compartir debe llevar permisos de lectura y clipData
    val shareChooser = repo.createSharePdfIntent(saved).getOrThrow()
    assertTrue(
      "El chooser debe otorgar FLAG_GRANT_READ_URI_PERMISSION",
      (shareChooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0,
    )
    assertNotNull("El chooser debe incluir clipData con la URI segura", shareChooser.clipData)

    // Exportación a galería rechaza rutas fuera de la bóveda privada
    val outsideEntry = PdfDocumentEntry("escape.pdf", "escape", "/etc/hosts", 1, 100L, 1L)
    val exportAttempt = PdfExportAndPrintHelper.exportPdfPagesToGallery(ctx, outsideEntry)
    assertTrue("Debe rechazar rutas fuera de la bóveda privada", exportAttempt.isFailure)
    assertTrue(exportAttempt.exceptionOrNull() is SecurityException)
  }

  @Test
  fun renombrarSincronizaEditorActivoYCopiasEditadasHeredanCarpeta(): Unit = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val repo =
      DocumentVaultRepository(
        context = ctx,
        engine = ForensicTestEngine(),
        shareUriResolver = { file ->
          if (File.separatorChar == '/') {
            androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
          } else {
            Uri.parse("content://${ctx.packageName}.fileprovider/documents/${file.name}")
          }
        },
      )
    val profile = DevicePerformanceProfile(false, 2000, 82, false)
    val vm = NextScanViewModel(ForensicTestEngine(), repo, profile)

    val original = repo.savePdfAtomic("Contrato_Base", "%PDF-1.4\n%PAGES:3\n%%EOF".toByteArray(), initialFolder = "Trámites").getOrThrow()
    vm.openInEditor(original)
    vm.toggleMergeSelection(original.id)

    // Renombrar desde biblioteca debe sincronizar editorDocument y selectedMergeIds
    vm.performLibraryAction(LibraryAction.RenameDocument(original, "Contrato_Vigente"))
    waitUntilIdle(vm)

    val activeEditor = vm.uiState.value.editorDocument
    assertNotNull(activeEditor)
    assertEquals("Contrato_Vigente", activeEditor?.displayName)
    assertTrue("El archivo renombrado debe existir en disco", File(activeEditor!!.filePath).exists())
    assertTrue(vm.uiState.value.selectedMergeIds.contains(activeEditor.id))

    // Comprimir desde el editor debe heredar la carpeta «Trámites» en la copia generada
    vm.performEditorTool(PdfEditorToolAction.CompressPdf(PdfExportProfile.LIGERA))
    waitUntilIdle(vm)
    val compressedDoc = vm.uiState.value.documents.firstOrNull { it.displayName.contains("_comprimido") }
    assertNotNull(compressedDoc)
    assertEquals("La copia comprimida debe conservar la carpeta del original", "Trámites", compressedDoc?.folder)
  }

  @Test
  fun barraCarpetasMuestraYSeleccionaCarpetasPersonalizadas() {
    var selectedFilter = ""

    composeRule.setContent {
      NextScanTheme {
        com.nextscan.app.ui.components.LibraryFilterAndSortBar(
          selectedFolder = selectedFilter,
          sortOrder = com.nextscan.app.domain.model.DocumentSortOrder.RECIENTES,
          onSelectFolder = { selectedFilter = it },
          onSelectSortOrder = {},
          availableFolders = listOf("Personal", "Trabajo", "Trámites", "Facturas 2026"),
        )
      }
    }

    composeRule.onNodeWithTag("chip_carpeta_todos").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_carpeta_personal").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_carpeta_facturas 2026").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertEquals("Facturas 2026", selectedFilter)
  }
}
