package com.nextscan.app

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.QuickStampPreset
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pruebas instrumentadas reales sobre hardware físico Android (**Bloque E**):
 * validan JNI Rust en ARMv7/ARM64 (incluyendo detección Sobel en vivo), renderizado multipágina
 * con `PdfRenderer`, OCR offline real con `Tesseract4Android` y bóveda con fijados/lote.
 */
@RunWith(AndroidJUnit4::class)
class NextScanDevicePipelineInstrumentedTest {

  private fun targetContext() = InstrumentationRegistry.getInstrumentation().targetContext

  private fun buildRichSamplePdf(pageCount: Int = 2): ByteArray {
    val pages =
      (1..pageCount).map { idx ->
        val textLayer =
          PageComposerLayer.TextBox(
            xNorm = 0.08f,
            yNorm = 0.14f,
            widthNorm = 0.84f,
            heightNorm = 0.18f,
            text = if (idx == 1) "FACTURA NEXTSCAN 2026" else "PAGINA $idx DETALLE",
            fontSizePt = 28f,
            isBold = true,
          )
        val shapeLayer =
          PageComposerLayer.ShapeBox(
            xNorm = 0.10f,
            yNorm = 0.42f,
            widthNorm = 0.35f,
            heightNorm = 0.12f,
            kind = ComposerShapeKind.RECTANGLE,
            filled = true,
          )
        val stampLayer =
          PageComposerLayer.StampBox(
            xNorm = 0.48f,
            yNorm = 0.62f,
            widthNorm = 0.38f,
            heightNorm = 0.10f,
            label = QuickStampPreset.APROBADO.labelEs,
            colorRgb = QuickStampPreset.APROBADO.defaultRgb,
            dateLabel = "2026-12-29",
            rotationDeg = -14f,
          )
        LocalPdfVectorWriter.VectorPageSpec(layers = listOf(textLayer, shapeLayer, stampLayer))
      }
    return LocalPdfVectorWriter.assemblePages(pages)
  }

  @Test
  fun jniRustProcesaDeteccionBordesEnVivoYComponePdfValido() {
    assertTrue("libnextscan_core.so debe cargarse en hardware real", NextScanNativeBridge.isNativeLoaded)

    val w = 240
    val h = 180
    val luma = ByteArray(w * h) { 40.toByte() }
    for (y in 26..152) {
      for (x in 44..194) {
        luma[y * w + x] = 238.toByte()
      }
    }
    val quad = NextScanNativeBridge.detectLiveQuadLuma(luma, w, h)
    assertNotNull("JNI Rust debe detectar la hoja blanca en el plano Y real", quad)
    assertTrue("topLeft.x=${quad!!.topLeft.x}", quad.topLeft.x in 0.08f..0.28f)
    assertTrue("bottomRight.x=${quad.bottomRight.x}", quad.bottomRight.x in 0.70f..0.94f)

    val pdfBytes = NextScanNativeBridge.buildBlankA4Pdf().getOrThrow()
    assertTrue("El PDF generado por Rust debe pasar validación de seguridad", DocumentSecurityValidator.validatePdfBytes(pdfBytes).isSuccess)
  }

  @Test
  fun visorYMiniaturasRenderizanPdfMultipaginaConPdfRendererReal() = runBlocking {
    val ctx = targetContext()
    val pdfFile = File(ctx.cacheDir, "instrumented_multipage_block_e.pdf")
    try {
      pdfFile.writeBytes(buildRichSamplePdf(pageCount = 2))
      val session = PdfViewerSession.open(pdfFile).getOrThrow()
      try {
        assertEquals(2, session.pageCount)
        val p0 = session.renderPage(0, 640).getOrThrow()
        val p1 = session.renderPage(1, 640).getOrThrow()
        assertTrue(p0.width > 0 && p0.height > 0)
        assertTrue(p1.width > 0 && p1.height > 0)
        p0.recycle()
        p1.recycle()
      } finally {
        session.close()
      }

      val thumbLoader = PdfThumbnailLoader()
      val thumb = thumbLoader.loadPdfPageThumbnail(pdfFile.absolutePath, pageIndex = 0, versionTag = pdfFile.lastModified(), targetWidthPx = 280)
      assertNotNull("PdfThumbnailLoader debe generar miniatura real en hardware", thumb)
      assertTrue(thumb!!.width > 0 && thumb.height > 0)
    } finally {
      pdfFile.delete()
    }
  }

  @Test
  fun tesseractRealExtraeTextoEspanolYLiberaMemoriaSinFallos() = runBlocking {
    val ctx = targetContext()
    val hasSpaAsset = runCatching { ctx.assets.open("tessdata/spa.traineddata").use { it.available() >= 0 } }.getOrDefault(false)
    val docsDir = File(ctx.filesDir, "documents").apply { mkdirs() }
    val pdfFile = File(docsDir, "instrumented_ocr_block_e.pdf")
    val ocrEngine = OfflineOcrEngine(context = ctx, nativeEngine = NextScanNativeBridge, isLowRamTier = true)
    try {
      pdfFile.writeBytes(buildRichSamplePdf(pageCount = 1))
      if (hasSpaAsset) {
        val text = ocrEngine.extractTextFromPdfPage(pdfFile.absolutePath, 0).getOrThrow().uppercase()
        assertTrue("Se esperaba texto OCR legible, se obtuvo: '$text'", text.contains("NEXTSCAN") || text.contains("FACTURA") || text.contains("2026"))
      } else {
        // Si el paquete no incluye spa.traineddata, el motor debe fallar explícitamente sin colapsar
        val res = ocrEngine.extractTextFromPdfPage(pdfFile.absolutePath, 0)
        assertTrue("Sin diccionario debe devolver error explícito", res.isFailure)
      }
    } finally {
      ocrEngine.releaseWarmResources()
      pdfFile.delete()
    }
  }

  @Test
  fun bovedaFijadosYLoteFuncionanEnAlmacenamientoRealDelTelefono() = runBlocking {
    val ctx = targetContext()
    val repo =
      DocumentVaultRepository(
        context = ctx,
        engine = NextScanNativeBridge,
        shareUriResolver = { file -> Uri.parse("content://com.nextscan.app.fileprovider/shared_docs/${file.name}") },
      )
    val created = mutableListOf<com.nextscan.app.domain.model.PdfDocumentEntry>()
    try {
      val d1 = repo.savePdfAtomic("SmokeE_Uno", buildRichSamplePdf(1)).getOrThrow().also { created += it }
      val d2 = repo.savePdfAtomic("SmokeE_Dos", buildRichSamplePdf(1)).getOrThrow().also { created += it }

      assertTrue(repo.toggleDocumentPinned(d1.id))
      val listed = repo.listSavedDocuments()
      assertTrue(listed.first { it.id == d1.id }.isPinned)

      val share = repo.createShareMultiplePdfsIntent(listOf(d1, d2)).getOrThrow()
      val inner = share.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
      assertEquals(Intent.ACTION_SEND_MULTIPLE, inner?.action)
    } finally {
      created.forEach { runCatching { repo.deleteDocument(it) } }
    }
  }
}
