package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.SobelEdgeDetector
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.LocalDocumentImageProcessor
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.viewmodel.BatchScanAction
import com.nextscan.app.ui.viewmodel.NextScanUiState
import com.nextscan.app.ui.viewmodel.ScanBatchOperations
import com.nextscan.app.ui.viewmodel.ScanBatchQueueCoordinator
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pruebas de regresión del pipeline de escaneo, Sobel, rotación de recorte y concurrencia del lote. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScanPipelineAuditRegressionTest {

  @Test
  fun binarizacionAdaptativaBlancoYNegroPreservaPapelInteriorYTintaOscura() {
    val w = 128
    val h = 128
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.rgb(145, 145, 145))
    for (y in 56 until 72) {
      for (x in 24 until 104) {
        bmp.setPixel(x, y, AndroidColor.rgb(45, 45, 45))
      }
    }

    val processed = LocalDocumentImageProcessor.applyDocumentFilter(bmp, ScanFilterMode.DOCUMENTO_BLANCO_NEGRO)
    val paperLuma = AndroidColor.red(processed.getPixel(12, 12))
    val inkLuma = AndroidColor.red(processed.getPixel(64, 64))
    assertTrue("El papel bajo luz interior debe quedar blanco limpio (>= 220), obtuvo $paperLuma", paperLuma >= 220)
    assertTrue("La tinta debe quedar oscura y legible (<= 40), obtuvo $inkLuma", inkLuma <= 40)
    processed.recycle()
    bmp.recycle()
  }

  @Test
  fun diagnosticoOpticoPorPercentilesResistePixelesAtipicosExtremos() {
    val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.rgb(130, 130, 130))
    bmp.setPixel(0, 0, AndroidColor.WHITE)
    bmp.setPixel(63, 63, AndroidColor.BLACK)

    val diag = LocalDocumentImageProcessor.inspectOpticalBitmap(bmp)
    assertTrue("Una escena casi plana con 2 píxeles extremos debe detectarse con poco contraste", diag.isHazyOrBlurry)
    assertTrue("El contraste efectivo p95-p5 debe ser bajo (< 30), obtuvo ${diag.effectiveContrast}", diag.effectiveContrast < 30f)
    bmp.recycle()
  }

  @Test
  fun detectorSobelRechazaCuadrilaterosCruzadosYDegenerados() {
    val validRect =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0.1f, 0.1f),
        topRight = NormalizedCorner(0.9f, 0.1f),
        bottomRight = NormalizedCorner(0.9f, 0.9f),
        bottomLeft = NormalizedCorner(0.1f, 0.9f),
      )
    val butterfly =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0.1f, 0.1f),
        topRight = NormalizedCorner(0.9f, 0.9f),
        bottomRight = NormalizedCorner(0.9f, 0.1f),
        bottomLeft = NormalizedCorner(0.1f, 0.9f),
      )
    val collinear =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0.1f, 0.5f),
        topRight = NormalizedCorner(0.4f, 0.5f),
        bottomRight = NormalizedCorner(0.7f, 0.5f),
        bottomLeft = NormalizedCorner(0.9f, 0.5f),
      )

    assertTrue("Rectángulo convexo válido debe aceptarse", SobelEdgeDetector.isStrictlyConvexQuad(validRect))
    assertFalse("Cuadrilátero cruzado tipo mariposa debe rechazarse", SobelEdgeDetector.isStrictlyConvexQuad(butterfly))
    assertFalse("Cuadrilátero colineal degenerado debe rechazarse", SobelEdgeDetector.isStrictlyConvexQuad(collinear))
  }

  @Test
  fun rotarPagina90ConservaElRecortePersonalizadoRotadoEnLugarDeBorrarlo() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)
    val perf =
      DevicePerformanceProfile(
        isLowRamTier = false,
        recommendedMaxScanSidePx = 1200,
        recommendedJpegQuality = 85,
        enableGpuGlassEffect = false,
      )
    val ops = ScanBatchOperations(engine, repo, perf, ProcessingScheduler(perf))

    val sampleBmp = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
    val jpgBytes = ByteArrayOutputStream().also { sampleBmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    sampleBmp.recycle()

    val rawFile = File(ctx.cacheDir, "test_rot_raw_${System.nanoTime()}.jpg").apply { writeBytes(jpgBytes) }
    val procFile = File(ctx.cacheDir, "test_rot_proc_${System.nanoTime()}.jpg").apply { writeBytes(jpgBytes) }
    try {
      val customQuad =
        DocumentQuadModel(
          topLeft = NormalizedCorner(0.10f, 0.20f),
          topRight = NormalizedCorner(0.80f, 0.20f),
          bottomRight = NormalizedCorner(0.80f, 0.90f),
          bottomLeft = NormalizedCorner(0.10f, 0.90f),
        )
      val page = ScannedPageItem("rot1", rawFile.absolutePath, procFile.absolutePath, customQuad, ScanFilterMode.DOCUMENTO_COLOR)
      val rotated = ops.rotatePage90(page).getOrThrow()

      assertFalse("El recorte rotado no debe resetearse al marco completo por defecto", rotated.quad == DocumentQuadModel())
      assertEquals(0.10f, rotated.quad.topLeft.x, 0.01f)
      assertEquals(0.10f, rotated.quad.topLeft.y, 0.01f)
    } finally {
      rawFile.delete()
      procFile.delete()
    }
  }

  @Test
  fun limpiarLoteInvalidaCapturasEnVueloParaEvitarPaginasZombi() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val perf =
      DevicePerformanceProfile(
        isLowRamTier = false,
        recommendedMaxScanSidePx = 800,
        recommendedJpegQuality = 85,
        enableGpuGlassEffect = false,
      )
    val started = CountDownLatch(1)
    val gate = CountDownLatch(1)
    val delegate = AndroidLocalFallbackEngine(ctx.cacheDir)
    val slowEngine =
      object : NativeScanEngine by delegate {
        override fun processDocumentPage(
          inputBytes: ByteArray,
          quad: DocumentQuadModel,
          filterMode: ScanFilterMode,
          maxSidePx: Int,
          jpegQuality: Int,
        ): Result<ByteArray> {
          started.countDown()
          gate.await(3, TimeUnit.SECONDS)
          return delegate.processDocumentPage(inputBytes, quad, filterMode, maxSidePx, jpegQuality)
        }
      }
    val repo = DocumentVaultRepository(ctx, slowEngine)
    val ops = ScanBatchOperations(slowEngine, repo, perf, ProcessingScheduler(perf))
    val uiState = MutableStateFlow(NextScanUiState())
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val coordinator = ScanBatchQueueCoordinator(scope, ops, repo, uiState) { _, _ -> }

    try {
      val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
      val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
      bmp.recycle()

      coordinator.enqueueCapture(jpg, ScanFilterMode.ORIGINAL, bookModeOverride = false)
      assertTrue("La captura debe iniciar procesamiento", started.await(3, TimeUnit.SECONDS))
      coordinator.resolveBatchTask(BatchScanAction.ClearBatch)
      gate.countDown()

      var waited = 0
      while (coordinator.currentPendingCount() > 0 && waited < 60) {
        delay(25)
        waited++
      }
      assertEquals(0, coordinator.currentPendingCount())
      assertTrue("Una captura previa a ClearBatch jamás debe reaparecer como página zombi", uiState.value.scannedPages.isEmpty())
    } finally {
      gate.countDown()
      coordinator.close()
      scope.cancel()
    }
  }
}
