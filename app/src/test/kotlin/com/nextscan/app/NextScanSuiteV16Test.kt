package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.BiometricLockHelper
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.components.QuadStabilityTracker
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanUiState
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite real v1.6.0 (Fases 1, 2 y 3): valida EXIF automático, guardia >40 MB en RAM baja,
 * carpetas locales, renombrado atómico, respaldo ZIP streaming, Undo/Redo del editor (20 pasos),
 * bloqueo biométrico local, visión en vivo sobre plano Y, estabilidad 3 frames, Modo Libro y OCR.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanSuiteV16Test {

  @get:Rule
  val composeRule = createComposeRule()

  private class SuiteV16Engine : NativeScanEngine {
    var compressCalls: Int = 0
    var lastCompressMaxSide: Int = 0
    var lastCompressQuality: Int = 0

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
      Result.success("%PDF-1.4\n%PAGES:${(toPage1Based - fromPage1Based + 1).coerceAtLeast(1)}\n%%EOF".toByteArray())

    override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> = Result.success(pdfBytes)
    override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement) = Result.success(pdfBytes)
    override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation) = Result.success(pdfBytes)
    override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement) = Result.success(pdfBytes)
    override fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float) = Result.success(pdfBytes)
    override fun addPageNumbersToPdf(pdfBytes: ByteArray) = Result.success(pdfBytes)

    override fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int): Result<ByteArray> {
      compressCalls++
      lastCompressMaxSide = maxSidePx
      lastCompressQuality = jpegQuality
      return Result.success(pdfBytes)
    }

    override fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? = DocumentQuadModel()
    override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> = Result.success(jpegBytes to jpegBytes)
  }

  private fun createJpegBytes(width: Int, height: Int, color: Int): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    Canvas(bmp).drawColor(color)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
    bmp.recycle()
    return out.toByteArray()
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
  fun exifNormalizerConservaBytesSinRotacionYRotaRealmenteExif90Grados() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val normalBytes = createJpegBytes(240, 120, Color.WHITE)
    val untouched = ExifNormalizer.normalizeIfNeeded(normalBytes)
    assertSame("Sin etiqueta EXIF rotada debe devolver los mismos bytes sin costo", normalBytes, untouched)

    val tmp = File(ctx.cacheDir, "exif_rot90.jpg")
    tmp.writeBytes(normalBytes)
    val exif = ExifInterface(tmp)
    exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
    exif.saveAttributes()
    val rotatedRaw = tmp.readBytes()
    tmp.delete()

    assertEquals(90, ExifNormalizer.readRotationDegrees(rotatedRaw))
    val normalized = ExifNormalizer.normalizeIfNeeded(rotatedRaw)
    val decoded = BitmapFactory.decodeByteArray(normalized, 0, normalized.size)
    assertNotNull(decoded)
    assertEquals("Una imagen 240x120 con EXIF 90° debe quedar 120x240", 120, decoded.width)
    assertEquals(240, decoded.height)
    decoded.recycle()
  }

  @Test
  fun carpetasRenombradoAtomicoRespaldoZipYGuardiaArchivoGiganteFuncionan(): Unit = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = SuiteV16Engine()
    val repo = DocumentVaultRepository(ctx, engine)

    val docA = repo.savePdfAtomic("Recibo_Luz", "%PDF-1.4\n%PAGES:2\n%%EOF".toByteArray()).getOrThrow()
    val docB = repo.savePdfAtomic("Contrato_Arriendo", "%PDF-1.4\n%PAGES:4\n%%EOF".toByteArray()).getOrThrow()

    repo.setDocumentFolder(docA.id, "Personal")
    repo.setDocumentFolder(docB.id, "Trabajo")
    val renamed = repo.renameDocument(docA, "Recibo_Energia_2026").getOrThrow()
    assertEquals("Recibo_Energia_2026", renamed.displayName)
    assertTrue(File(renamed.filePath).exists())
    assertFalse(File(docA.filePath).exists())

    val listed = repo.listSavedDocuments()
    val foundRenamed = listed.first { it.id == renamed.id }
    assertEquals("La carpeta debe conservarse tras renombrar el PDF", "Personal", foundRenamed.folder)

    // Respaldo ZIP real en streaming verificable con ZipInputStream
    val zipFile = File(ctx.cacheDir, "vault_backup_test.zip").apply { delete() }
    val zipCount = repo.exportVaultToZipUri(Uri.fromFile(zipFile)).getOrThrow()
    assertEquals(2, zipCount)
    val namesInZip = mutableListOf<String>()
    ZipInputStream(zipFile.inputStream()).use { zis ->
      while (true) {
        val entry = zis.nextEntry ?: break
        namesInZip.add(entry.name)
        zis.closeEntry()
      }
    }
    assertTrue(namesInZip.contains(renamed.id))
    assertTrue(namesInZip.contains(docB.id))
    zipFile.delete()

    // Guardia de archivo gigante > 40 MB en dispositivos con poca RAM
    val giantFile = File(File(ctx.filesDir, "documents"), "gigante_test.pdf")
    RandomAccessFile(giantFile, "rw").use { raf -> raf.setLength(DocumentVaultRepository.MAX_SAFE_LOW_RAM_PDF_BYTES + 2048L) }
    val giantEntry = docB.copy(id = giantFile.name, filePath = giantFile.absolutePath, sizeBytes = giantFile.length())
    val guarded = repo.readDocumentBytes(giantEntry, isLowRamTier = true)
    assertTrue("Debe rechazar lectura completa >40 MB en RAM baja", guarded.isFailure)
    assertTrue(guarded.exceptionOrNull()?.message?.contains("40 MB") == true)
    giantFile.delete()
  }

  @Test
  fun editorUndoRedoHasta20PasosCompresionModoLibroYAccionesBiblioteca() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = SuiteV16Engine()
    val repo = DocumentVaultRepository(ctx, engine)
    val profile = DevicePerformanceProfile(false, 2000, 82, false)
    val ocrEngine = OfflineOcrEngine(ctx)
    val vm = NextScanViewModel(engine, repo, profile, ocrEngine = ocrEngine)

    // Modo Libro genera 2 páginas en una sola captura
    vm.updateScanConfig(bookMode = true)
    vm.addImageBytesToScanBatch(createJpegBytes(300, 150, Color.WHITE))
    waitUntilIdle(vm)
    assertEquals("Modo Libro debe añadir 2 páginas (izquierda y derecha)", 2, vm.uiState.value.scannedPages.size)

    // Agregar 1 página más en modo normal para probar Undo/Redo con 3 hojas
    vm.addImageBytesToScanBatch(createJpegBytes(150, 200, Color.LTGRAY), bookMode = false)
    waitUntilIdle(vm)
    vm.exportScanBatchToPdf("Libro_Prueba", idCardMode = false)
    waitUntilIdle(vm)
    val doc = vm.uiState.value.documents.first()

    // Undo / Redo en Editor PDF
    vm.openInEditor(doc)
    assertFalse(vm.uiState.value.canUndoEditor)
    vm.moveEditorPage(0, 1) // [2, 1, 3]
    val p2Uid = vm.uiState.value.editorPages[0].uid
    vm.rotateEditorPage(p2Uid)
    assertEquals(listOf(2, 1, 3), vm.uiState.value.editorPages.map { it.sourcePage1Based })
    assertEquals(90, vm.uiState.value.editorPages[0].extraRotationDeg)
    assertTrue(vm.uiState.value.canUndoEditor)

    vm.performEditorTool(PdfEditorToolAction.Undo)
    assertEquals(0, vm.uiState.value.editorPages[0].extraRotationDeg)
    assertTrue(vm.uiState.value.canRedoEditor)

    vm.performEditorTool(PdfEditorToolAction.Undo)
    assertEquals(listOf(1, 2, 3), vm.uiState.value.editorPages.map { it.sourcePage1Based })

    vm.performEditorTool(PdfEditorToolAction.Redo)
    assertEquals(listOf(2, 1, 3), vm.uiState.value.editorPages.map { it.sourcePage1Based })

    // Verificar tope estricto de 20 pasos de historial
    repeat(25) { vm.rotateEditorPage(vm.uiState.value.editorPages[0].uid) }
    assertEquals(NextScanUiState.MAX_UNDO_STEPS, vm.uiState.value.editorUndoStack.size)

    // Compresión existente (< 2 MB) y OCR sin modelo empaquetado (error honesto en español)
    vm.performEditorTool(PdfEditorToolAction.CompressPdf(PdfExportProfile.LIGERA))
    waitUntilIdle(vm)
    assertEquals(1, engine.compressCalls)
    assertEquals(PdfExportProfile.LIGERA.jpegQuality, engine.lastCompressQuality)

    vm.performEditorTool(PdfEditorToolAction.ExtractOcrText(0))
    waitUntilIdle(vm)
    assertTrue(
      "Sin diccionario OCR debe mostrar mensaje claro en español cotidiano",
      vm.uiState.value.errorMessage?.contains("diccionario de español") == true,
    )

    // Ordenación y filtro de carpetas
    vm.performLibraryAction(LibraryAction.SelectFolder("Trámites"))
    vm.performLibraryAction(LibraryAction.SelectSortOrder(DocumentSortOrder.NOMBRE_AZ))
    assertEquals("Trámites", vm.uiState.value.selectedFolder)
    assertEquals(DocumentSortOrder.NOMBRE_AZ, vm.uiState.value.sortOrder)
  }

  @Test
  fun visionEnVivoEstabilidad3FramesModoLibroFallbackYBiometriaLocal() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val fallback = AndroidLocalFallbackEngine(ctx.cacheDir)

    // Hoja blanca centrada sobre escritorio oscuro -> detecta cuadrilátero válido
    val w = 160
    val h = 120
    val luma = ByteArray(w * h) { 35.toByte() }
    for (y in 20 until 100) {
      for (x in 30 until 130) {
        luma[y * w + x] = 230.toByte()
      }
    }
    val detected = fallback.detectLiveQuadLuma(luma, w, h)
    assertNotNull("Debe detectar hoja brillante sobre fondo oscuro", detected)
    assertNull("Un fotograma uniforme no debe dar falsos positivos", fallback.detectLiveQuadLuma(ByteArray(w * h) { 90.toByte() }, w, h))

    // División de libro abierto 400x200 -> 2 imágenes 200x200
    val spread = createJpegBytes(400, 200, Color.WHITE)
    val (left, right) = fallback.splitBookSpreadJpeg(spread).getOrThrow()
    val leftBmp = BitmapFactory.decodeByteArray(left, 0, left.size)
    val rightBmp = BitmapFactory.decodeByteArray(right, 0, right.size)
    assertEquals(200, leftBmp.width)
    assertEquals(200, rightBmp.width)
    leftBmp.recycle()
    rightBmp.recycle()

    // Estabilidad de 3 fotogramas consecutivos (delta < 0.025) + cooldown
    val tracker = QuadStabilityTracker(requiredFrames = 3, maxCornerDelta = 0.025f, cooldownMs = 1500L)
    val q1 = DocumentQuadModel(NormalizedCorner(0.10f, 0.10f), NormalizedCorner(0.90f, 0.10f), NormalizedCorner(0.90f, 0.90f), NormalizedCorner(0.10f, 0.90f))
    val q2 = DocumentQuadModel(NormalizedCorner(0.11f, 0.10f), NormalizedCorner(0.90f, 0.11f), NormalizedCorner(0.89f, 0.90f), NormalizedCorner(0.10f, 0.89f))
    assertFalse(tracker.record(q1, nowMs = 2000L))
    assertFalse(tracker.record(q2, nowMs = 2300L))
    assertTrue("El tercer fotograma estable debe disparar auto-captura", tracker.record(q1, nowMs = 2600L))
    assertFalse("Durante el cooldown no debe disparar de nuevo", tracker.record(q1, nowMs = 2900L))

    // Preferencia de bloqueo biométrico local (apagado por defecto)
    BiometricLockHelper.setLockEnabled(ctx, false)
    assertFalse(BiometricLockHelper.isLockEnabled(ctx))
    BiometricLockHelper.setLockEnabled(ctx, true)
    assertTrue(BiometricLockHelper.isLockEnabled(ctx))
    BiometricLockHelper.setLockEnabled(ctx, false)
  }

  @Test
  fun uiComposeMuestraCarpetasUndoRedoYChipsDeModoLibroYAuto() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = SuiteV16Engine()
    val repo = DocumentVaultRepository(ctx, engine)
    val profile = DevicePerformanceProfile(false, 2000, 82, false)
    val vm = NextScanViewModel(engine, repo, profile)

    vm.addImageBytesToScanBatch(createJpegBytes(200, 260, Color.WHITE))
    waitUntilIdle(vm)
    vm.addImageBytesToScanBatch(createJpegBytes(200, 260, Color.LTGRAY))
    waitUntilIdle(vm)
    vm.exportScanBatchToPdf("Doc_UI_V16", idCardMode = false)
    waitUntilIdle(vm)
    val doc = vm.uiState.value.documents.first()

    composeRule.setContent {
      NextScanTheme {
        NextScanRootScreen(viewModel = vm, onSharePdf = {})
      }
    }

    composeRule.onNodeWithTag("btn_candado_biometrico").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_respaldo_zip").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_carpeta_personal").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertEquals("Personal", vm.uiState.value.selectedFolder)

    // Abrir Editor, rotar y deshacer desde el botón Undo en la cabecera
    vm.openInEditor(doc)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_editor_rotate").performClick()
    composeRule.waitForIdle()
    assertEquals(90, vm.uiState.value.editorPages[0].extraRotationDeg)
    composeRule.onNodeWithTag("btn_editor_deshacer").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertEquals(0, vm.uiState.value.editorPages[0].extraRotationDeg)

    // Navegar al Escáner y verificar chips de Auto-captura y Modo Libro
    vm.selectTab(com.nextscan.app.domain.model.NextScanTab.ESCANEAR)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chip_modo_libro").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("chip_autocaptura").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertTrue(vm.uiState.value.bookModeEnabled)
    assertTrue(vm.uiState.value.autoCaptureEnabled)
  }
}
