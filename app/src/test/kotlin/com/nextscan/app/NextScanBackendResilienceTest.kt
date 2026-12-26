package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import androidx.compose.ui.geometry.Size
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.components.computeFittedContentRect
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Pruebas reales del backend controlado y la compilación multipágina PDF en disco local:
 * - Limita concurrencia CPU real para evitar saturación de núcleos en Android.
 * - Compila imágenes capturadas en disco hacia un PDF multipágina guardado localmente.
 * - Verifica caché de conteo de páginas y confinamiento estricto de rutas en bóveda.
 * - Valida proyección 1:1 de coordenadas dentro de `ContentScale.Fit`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanBackendResilienceTest {

  private fun createSampleImageFile(dir: File, name: String, color: Int): File {
    val file = File(dir, name)
    val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
    Canvas(bmp).drawColor(color)
    FileOutputStream(file).use { out ->
      bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
    }
    bmp.recycle()
    return file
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
  fun schedulerLimitaConcurrenciaCpuRealYPreservaOrdenSecuencialConProgreso() = runBlocking {
    val profile = DevicePerformanceProfile(
      isLowRamTier = true,
      recommendedMaxScanSidePx = 1400,
      recommendedJpegQuality = 78,
      enableGpuGlassEffect = false,
      maxConcurrentCpuTasks = 1,
      maxConcurrentIoTasks = 2,
      batchBreatherMs = 5L,
    )
    val scheduler = ProcessingScheduler(profile)
    val activeNow = AtomicInteger(0)
    val peakActive = AtomicInteger(0)

    val jobs =
      (1..6).map { idx ->
        async {
          scheduler.runCpuTask {
            val current = activeNow.incrementAndGet()
            peakActive.accumulateAndGet(current, ::maxOf)
            delay(15L)
            activeNow.decrementAndGet()
            idx * 10
          }
        }
      }

    val results = jobs.awaitAll()
    assertEquals(listOf(10, 20, 30, 40, 50, 60), results)
    assertEquals("No debe superar el límite de 1 tarea CPU concurrente", 1, peakActive.get())

    val progressLog = mutableListOf<Pair<Int, Int>>()
    val mapped =
      scheduler.mapSequentiallyThrottled(
        items = listOf("p1", "p2", "p3"),
        onProgress = { cur, total -> progressLog.add(cur to total) },
      ) { idx, value -> "${idx + 1}:$value" }

    assertEquals(listOf("1:p1", "2:p2", "3:p3"), mapped)
    assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progressLog)
  }

  @Test
  fun compiladorMultipaginaCompilaImagenesCapturadasEnPdfLocalYActualizaBiblioteca() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val captureDir = File(ctx.cacheDir, "test_captures").apply {
      deleteRecursively()
      mkdirs()
    }
    val img1 = createSampleImageFile(captureDir, "pag1.jpg", Color.WHITE)
    val img2 = createSampleImageFile(captureDir, "pag2.jpg", Color.LTGRAY)
    val img3 = createSampleImageFile(captureDir, "pag3.jpg", Color.CYAN)

    val profile = DevicePerformanceProfile(
      isLowRamTier = false,
      recommendedMaxScanSidePx = 1600,
      recommendedJpegQuality = 82,
      enableGpuGlassEffect = false,
      maxConcurrentCpuTasks = 2,
      maxConcurrentIoTasks = 2,
      batchBreatherMs = 0L,
    )
    val scheduler = ProcessingScheduler(profile)
    val progressPages = mutableListOf<Int>()

    val compiled = LocalMultiPagePdfCompiler.compileImageFilesToPdf(
      imageFiles = listOf(img1, img2, img3),
      maxSidePx = 1600,
      scheduler = scheduler,
      onProgress = { page, _ -> progressPages.add(page) },
    )
    assertTrue("La compilación multipágina debe completarse sin error", compiled.isSuccess)
    val pdfBytes = compiled.getOrThrow()
    assertTrue("El resultado debe contener cabecera PDF válida", String(pdfBytes.copyOfRange(0, 8)).startsWith("%PDF-"))
    assertEquals(listOf(1, 2, 3), progressPages)

    val fallbackEngine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repository = DocumentVaultRepository(ctx, fallbackEngine, scheduler)
    val vm = NextScanViewModel(fallbackEngine, repository, profile, scheduler)

    vm.compileImageFilesToPdf(listOf(img1, img2, img3), "Acta_Multipagina")
    waitUntilIdle(vm)

    assertEquals("Debe guardarse el PDF multipágina en la biblioteca local", 1, vm.uiState.value.documents.size)
    val saved = vm.uiState.value.documents.first()
    assertEquals("Acta_Multipagina", saved.displayName)
    assertEquals("El PDF multipágina debe registrar 3 páginas", 3, saved.pageCount)
    assertTrue("El archivo debe existir físicamente en almacenamiento local", File(saved.filePath).exists())
    assertTrue("El archivo debe estar confinado a la bóveda privada", DocumentVaultRepository.isPathConfinedToVault(ctx, saved.filePath))
  }

  @Test
  fun repositorioCacheaConteoDePaginasYBloqueaPathTraversal() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val inspectCalls = AtomicInteger(0)
    val countingEngine = PageCountingStubEngine(inspectCalls)

    val repo = DocumentVaultRepository(ctx, countingEngine)
    val saved = repo.savePdfAtomic("Contrato_Cache", "%PDF-1.4\n%%EOF".toByteArray()).getOrThrow()
    val callsAfterSave = inspectCalls.get()

    val firstList = repo.listSavedDocuments()
    val secondList = repo.listSavedDocuments()
    assertEquals(1, firstList.size)
    assertEquals(1, secondList.size)
    assertEquals(2, secondList.first().pageCount)
    assertEquals("El listado repetido debe reutilizar el caché sin reinspeccionar el archivo", callsAfterSave, inspectCalls.get())

    assertTrue(DocumentVaultRepository.isPathConfinedToVault(ctx, saved.filePath))
    assertFalse(DocumentVaultRepository.isPathConfinedToVault(ctx, File(ctx.filesDir, "documents/../secrets.pdf").path))
  }

  @Test
  fun proyeccionContentScaleFitCalculaRectanguloExactoConBandasLaterales() {
    val rect = computeFittedContentRect(
      containerSize = Size(1000f, 1000f),
      contentWidth = 595,
      contentHeight = 842,
    )
    assertEquals(0f, rect.top, 0.5f)
    assertEquals(1000f, rect.height, 0.5f)
    val expectedW = 1000f * (595f / 842f)
    assertEquals(expectedW, rect.width, 0.5f)
    assertEquals((1000f - expectedW) * 0.5f, rect.left, 0.5f)
  }

  private class PageCountingStubEngine(private val inspectCalls: AtomicInteger) : NativeScanEngine {
    override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> =
      Result.failure(UnsupportedOperationException())

    override fun processDocumentPage(
      inputBytes: ByteArray,
      quad: DocumentQuadModel,
      filterMode: ScanFilterMode,
      maxSidePx: Int,
      jpegQuality: Int,
    ): Result<ByteArray> = Result.failure(UnsupportedOperationException())

    override fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> {
      inspectCalls.incrementAndGet()
      return Result.success(2)
    }

    override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun stripPdfMetadata(pdfBytes: ByteArray): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun stampSignatureOnPdf(
      pdfBytes: ByteArray,
      signaturePng: ByteArray,
      placement: PdfSignaturePlacement,
    ): Result<ByteArray> = Result.failure(UnsupportedOperationException())

    override fun addTextAnnotationOnPdf(pdfBytes: ByteArray, annotation: PdfTextAnnotation): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun addWatermarkToPdf(pdfBytes: ByteArray, text: String, opacity: Float): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun addPageNumbersToPdf(pdfBytes: ByteArray): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun compressExistingPdf(pdfBytes: ByteArray, maxSidePx: Int, jpegQuality: Int): Result<ByteArray> =
      Result.failure(UnsupportedOperationException())

    override fun detectLiveQuadLuma(lumaBytes: ByteArray, width: Int, height: Int): DocumentQuadModel? = null

    override fun splitBookSpreadJpeg(jpegBytes: ByteArray): Result<Pair<ByteArray, ByteArray>> =
      Result.failure(UnsupportedOperationException())
  }
}
