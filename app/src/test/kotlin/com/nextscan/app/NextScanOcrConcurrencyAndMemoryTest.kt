package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.ocr.OcrImagePreprocessor
import com.nextscan.app.data.ocr.OcrNativeSession
import com.nextscan.app.data.ocr.OfflineOcrEngine
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas rigurosas de concurrencia, cancelación cooperativa, protección contra *Use-After-Free*
 * y presupuesto de memoria 8-bit del motor OCR [OfflineOcrEngine].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanOcrConcurrencyAndMemoryTest {

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private class ProbeNativeSession(
    private val blockUntilStopped: Boolean = false,
  ) : OcrNativeSession {
    val enteredRecognize = CountDownLatch(1)
    val stopRequested = CountDownLatch(1)
    val recycledLatch = CountDownLatch(1)

    val inNativeCall = AtomicBoolean(false)
    val recycleOverlappedNativeCall = AtomicBoolean(false)
    val stopCount = AtomicInteger(0)
    val clearCount = AtomicInteger(0)
    val recycleCount = AtomicInteger(0)
    val lastImageDims = AtomicReference<Triple<Int, Int, Int>?>(null)

    override fun setGrayscaleImage(bytes: ByteArray, width: Int, height: Int) {
      lastImageDims.set(Triple(bytes.size, width, height))
    }

    override fun extractUtf8Text(): String {
      inNativeCall.set(true)
      try {
        enteredRecognize.countDown()
        if (blockUntilStopped) {
          stopRequested.await(3, TimeUnit.SECONDS)
        }
        return "Texto reconocido seguro"
      } finally {
        inNativeCall.set(false)
      }
    }

    override fun extractHocrText(): String =
      "<span class='ocr_line' title='bbox 10 20 200 50'>Contrato oficial</span>"

    override fun clear() {
      clearCount.incrementAndGet()
    }

    override fun stop() {
      stopCount.incrementAndGet()
      stopRequested.countDown()
    }

    override fun recycle() {
      if (inNativeCall.get()) {
        recycleOverlappedNativeCall.set(true)
      }
      recycleCount.incrementAndGet()
      recycledLatch.countDown()
    }
  }

  @Test
  fun releaseWarmResourcesDuranteReconocimientoSenalizaStopYEvitaUseAfterFree() = runBlocking {
    val session = ProbeNativeSession(blockUntilStopped = true)
    val engine =
      OfflineOcrEngine(
        context = context,
        scheduler = null,
        nativeEngine = null,
        isLowRamTier = false,
        sessionFactory = { _, _, _ -> session },
        warmIdleTtlMs = 30_000L,
      )

    val job =
      launch(Dispatchers.Default) {
        val res = engine.withWarmSession { it.extractUtf8Text() }
        assertTrue(res.isSuccess)
      }

    assertTrue("La inferencia debe iniciar", session.enteredRecognize.await(3, TimeUnit.SECONDS))
    // Simula MainActivity.onStop() / onTrimMemory() mientras Tesseract corre en otro hilo
    engine.releaseWarmResources()

    job.join()
    assertTrue("La sesión debe reciclarse limpiamente tras salir del mutex", session.recycledLatch.await(3, TimeUnit.SECONDS))
    assertTrue("releaseWarmResources debe invocar stop() antes de reciclar", session.stopCount.get() >= 1)
    assertFalse("recycle() jamás puede solaparse con una llamada nativa activa", session.recycleOverlappedNativeCall.get())
    assertEquals("clear() debe ejecutarse siempre en finally", 1, session.clearCount.get())
    assertEquals("recycle() debe ejecutarse exactamente una vez", 1, session.recycleCount.get())
  }

  @Test
  fun cancelacionDeCorrutinaDisparaStopCooperativoYPermiteSiguienteOcrSinBloqueo() = runBlocking {
    val firstSession = ProbeNativeSession(blockUntilStopped = true)
    val created = AtomicInteger(0)
    val engine =
      OfflineOcrEngine(
        context = context,
        scheduler = null,
        nativeEngine = null,
        isLowRamTier = false,
        sessionFactory = { _, _, _ ->
          if (created.getAndIncrement() == 0) firstSession else ProbeNativeSession(blockUntilStopped = false)
        },
        warmIdleTtlMs = 30_000L,
      )

    val cancelledFlag = AtomicBoolean(false)
    val job =
      launch(Dispatchers.Default) {
        try {
          engine.withWarmSession { it.extractUtf8Text() }
        } catch (ce: CancellationException) {
          cancelledFlag.set(true)
          throw ce
        }
      }

    assertTrue(firstSession.enteredRecognize.await(3, TimeUnit.SECONDS))
    job.cancel()
    job.join()

    assertTrue("La cancelación estructurada debe propagarse", cancelledFlag.get())
    assertTrue("La cancelación debe invocar session.stop()", firstSession.stopCount.get() >= 1)

    // Una nueva solicitud posterior no debe quedar bloqueada ni dañada
    val next = withTimeout(3_000L) { engine.withWarmSession { "Siguiente página OK" } }
    assertEquals("Siguiente página OK", next.getOrThrow())
    engine.releaseWarmResources()
  }

  @Test
  fun copiaConcurrenteDelModeloEspanolEstaSerializadaSinCorrupcionDeTmp() = runBlocking {
    File(context.filesDir, "tessdata").deleteRecursively()
    val engine = OfflineOcrEngine(context)

    val results =
      (1..6).map {
        async(Dispatchers.IO) { engine.ensureSpanishModelReady() }
      }.awaitAll()

    results.forEach { res ->
      assertTrue("Todas las inicializaciones concurrentes deben triunfar", res.isSuccess)
      val model = res.getOrThrow()
      assertTrue(model.exists() && model.length() > 1024L)
    }
    assertFalse("No deben quedar temporales .tmp huérfanos", File(context.filesDir, "tessdata/spa.traineddata.tmp").exists())
  }

  @Test
  fun preprocesador8BitReduceMemoria4xYNoBloqueaSemaforoCpuEnBajaRam() = runBlocking {
    val lowRamProfile =
      DevicePerformanceProfile(
        isLowRamTier = true,
        recommendedMaxScanSidePx = 1600,
        recommendedJpegQuality = 78,
        enableGpuGlassEffect = false,
      )
    val scheduler = ProcessingScheduler(lowRamProfile)
    val session = ProbeNativeSession(blockUntilStopped = false)
    val engine =
      OfflineOcrEngine(
        context = context,
        scheduler = scheduler,
        nativeEngine = null,
        isLowRamTier = true,
        sessionFactory = { _, _, _ -> session },
        warmIdleTtlMs = 30_000L,
      )

    // Bitmap HD grande (2400x1200): debe escalarse a <= 1100 px en baja RAM y pasar 1 byte/píxel
    val hdBitmap = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888)
    hdBitmap.eraseColor(Color.rgb(200, 100, 50))
    try {
      val lowCap = OcrImagePreprocessor.resolveTargetSidePx(1800, isLowRamTier = true, isHeapPressureHigh = false)
      val grayLow = OcrImagePreprocessor.bitmapToGrayscaleBytes(hdBitmap, lowCap)
      assertEquals(OcrImagePreprocessor.LOW_RAM_MAX_SIDE_PX, maxOf(grayLow.width, grayLow.height))
      assertEquals("La imagen 8-bit debe ocupar exactamente width*height bytes (4x menos que ARGB)", grayLow.width * grayLow.height, grayLow.bytes.size)
      val expectedLuma = ((200 * 77 + 100 * 150 + 50 * 29) ushr 8).toByte()
      assertEquals(expectedLuma, grayLow.bytes.first())
      assertFalse("El preprocesador jamás debe reciclar el Bitmap del llamador", hdBitmap.isRecycled)

      // Verifica cero interbloqueo reentrante: mantener el único permiso de cpuSemaphore mientras se ejecuta OCR
      val hocr =
        withTimeout(4_000L) {
          scheduler.runCpuTask {
            engine.extractHocrFromBitmap(hdBitmap).getOrThrow()
          }
        }
      assertTrue(hocr.contains("Contrato oficial"))
      val dims = session.lastImageDims.get()
      assertTrue("Debe haber recibido bytes 8-bit", dims != null && dims.first == dims.second * dims.third)
      assertTrue("En baja RAM el lado máximo debe ser <= 1100 px", dims != null && maxOf(dims.second, dims.third) <= OcrImagePreprocessor.LOW_RAM_MAX_SIDE_PX)
      assertFalse("extractHocrFromBitmap no debe reciclar el Bitmap del visor/editor", hdBitmap.isRecycled)
    } finally {
      if (!hdBitmap.isRecycled) hdBitmap.recycle()
      engine.releaseWarmResources()
    }
  }
}
