package com.nextscan.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.googlecode.tesseract.android.TessBaseAPI
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pruebas instrumentadas mínimas para hardware real Android (`P0-1`):
 * verifica carga JNI real de `libnextscan_core.so`, `PdfRenderer` nativo y
 * librería nativa de `Tesseract4Android` en ARM64/ARMv7.
 */
@RunWith(AndroidJUnit4::class)
class NextScanHardwareSmokeTest {

  @Test
  fun cargaJniRustYGeneraPdfEnBlancoValido() {
    assertTrue(
      "La librería nativa libnextscan_core.so no se cargó en este dispositivo.",
      NextScanNativeBridge.isNativeLoaded,
    )
    val pdfBytes = NextScanNativeBridge.buildBlankA4Pdf().getOrThrow()
    assertTrue("El PDF generado está vacío.", pdfBytes.size > 100)
    val pageCount = NextScanNativeBridge.inspectPdfPageCount(pdfBytes).getOrThrow()
    assertEquals("El PDF en blanco debe tener exactamente 1 página.", 1, pageCount)
  }

  @Test
  fun renderizaPdfRealConPdfRendererNativo() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val pdfBytes = NextScanNativeBridge.buildBlankA4Pdf().getOrThrow()
    val tmp = File(context.cacheDir, "smoke_test_render.pdf")
    try {
      tmp.writeBytes(pdfBytes)
      ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
          assertEquals(1, renderer.pageCount)
          renderer.openPage(0).use { page ->
            val bmp = Bitmap.createBitmap(200, 283, Bitmap.Config.ARGB_8888)
            try {
              bmp.eraseColor(Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              assertEquals(Color.WHITE, bmp.getPixel(100, 100))
            } finally {
              bmp.recycle()
            }
          }
        }
      }
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun verificaCargaNativaDeTesseract() {
    val tess = TessBaseAPI()
    try {
      assertNotNull("No se pudo instanciar TessBaseAPI en hardware real.", tess)
      val version = tess.version
      assertTrue("La versión reportada de Tesseract no debe estar vacía.", !version.isNullOrBlank())
    } finally {
      tess.recycle()
    }
  }
}
