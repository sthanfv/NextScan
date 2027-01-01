package com.nextscan.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceEngine
import com.nextscan.app.data.pdf.PdfReadAloudController
import com.nextscan.app.data.pdf.PdfSmartMarginCropper
import com.nextscan.app.data.pdf.PdfTextSearchExtractor
import com.nextscan.app.data.storage.DevicePdfDiscoveryRepository
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.PdfReadingStateStore
import com.nextscan.app.data.storage.QuickViewStageOutcome
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.domain.model.PdfReadingLayoutMode
import com.nextscan.app.domain.model.PdfReadingProgress
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite unitaria y de integración de Fase 1 (Visor PDF Élite y Presencia de PDFs del Teléfono):
 * valida persistencia atómica de lectura/marcadores, inteligencia PDF (`/Outlines`, búsqueda de
 * texto comprimido y enlaces seguros), recorte inteligente de márgenes, segmentación TTS,
 * descubrimiento SAF sin duplicación en bóveda y clasificación de intents `ACTION_VIEW`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanPhase1EliteViewerEngineTest {

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "pdf_reader_state.json").delete()
    File(context.filesDir, "documents").deleteRecursively()
    File(context.cacheDir, "quick_viewer").deleteRecursively()
  }

  @Test
  fun `PdfReadingStateStore persiste progreso marcadores sanitizados y carpetas SAF de forma atomica`() {
    val store = PdfReadingStateStore(context)
    val key = PdfReadingStateStore.documentStateKey("content://com.android.externalstorage/doc/contrato.pdf")
    assertEquals(key, PdfReadingStateStore.documentStateKey("content://com.android.externalstorage/doc/contrato.pdf"))
    assertEquals(24, key.length)

    store.saveProgress(
      PdfReadingProgress(
        docKey = key,
        lastPage0Based = 7,
        zoom = 1.75f,
        layoutMode = PdfReadingLayoutMode.TWO_PAGE_SPREAD,
        autoCropMargins = true,
        readerTheme = PdfReaderTheme.SEPIA,
      ),
    )
    // Nueva instancia verifica lectura real desde disco
    val reloaded = PdfReadingStateStore(context)
    val progress = reloaded.getProgress(key)
    assertNotNull(progress)
    assertEquals(7, progress!!.lastPage0Based)
    assertEquals(PdfReadingLayoutMode.TWO_PAGE_SPREAD, progress.layoutMode)
    assertTrue(progress.autoCropMargins)
    assertEquals(PdfReaderTheme.SEPIA, progress.readerTheme)

    // Sanitización de caracteres BiDi / control en marcadores
    val afterAdd = reloaded.upsertBookmark(key, 3, "Cláusula \u202Eoculta\u0000 clave")
    assertEquals(1, afterAdd.size)
    assertFalse(afterAdd.first().label.contains('\u202E'))
    assertFalse(afterAdd.first().label.contains('\u0000'))
    assertTrue(afterAdd.first().label.contains("Cláusula"))

    val afterRemove = reloaded.removeBookmarkAtPage(key, 3)
    assertTrue(afterRemove.isEmpty())

    // Carpetas SAF enlazadas (alta, deduplicación y baja)
    val uri1 = "content://com.android.externalstorage.documents/tree/primary%3ADownload"
    reloaded.addLinkedFolder(uri1, "Descargas")
    reloaded.addLinkedFolder(uri1, "Descargas")
    assertEquals(1, reloaded.getLinkedFolders().size)
    assertEquals("Descargas", reloaded.getLinkedFolders().first().displayLabel)
    reloaded.removeLinkedFolder(uri1)
    assertTrue(reloaded.getLinkedFolders().isEmpty())
  }

  @Test
  fun `PdfDocumentIntelligenceEngine extrae outlines texto FlateDecode busqueda sin tildes y filtra enlaces hostiles`() =
    runBlocking {
      val pdfBytes = buildRichIntelligencePdfBytes(includeCycle = false)
      val snap = PdfDocumentIntelligenceEngine.analyzeBytes(pdfBytes)

      assertEquals(2, snap.pageCount)
      // Outlines jerárquicos
      assertEquals(2, snap.outlines.size)
      assertEquals("Capítulo 1: Introducción", snap.outlines[0].title)
      assertEquals(0, snap.outlines[0].page0Based)
      assertEquals(0, snap.outlines[0].level)
      assertEquals("Sección 1.1: Clausulado", snap.outlines[1].title)
      assertEquals(1, snap.outlines[1].page0Based)
      assertEquals(1, snap.outlines[1].level)

      // Extracción de texto (página 1 sin comprimir + página 2 en FlateDecode)
      assertTrue(snap.textForPage(0).contains("Facturación"))
      assertTrue(snap.textForPage(1).contains("Garantía"))

      // Búsqueda insensible a tildes y mayúsculas
      val hitsFactura = snap.search("facturacion")
      assertEquals(1, hitsFactura.size)
      assertEquals(0, hitsFactura.first().page0Based)

      val hitsGarantia = snap.search("GARANTIA")
      assertEquals(1, hitsGarantia.size)
      assertEquals(1, hitsGarantia.first().page0Based)

      // Enlaces seguros: conserva /GoTo interno y https:// válido, bloquea javascript:, http://, file:// y 127.0.0.1
      val p0Links = snap.linksByPage[0].orEmpty()
      assertEquals(2, p0Links.size)
      assertTrue(p0Links.any { it.targetPage0Based == 1 && it.externalHttpsUrl == null })
      assertTrue(p0Links.any { it.externalHttpsUrl == "https://nextscan.app/docs" && it.targetPage0Based == null })
      assertFalse(p0Links.any { it.externalHttpsUrl?.startsWith("javascript:") == true })
      assertFalse(p0Links.any { it.externalHttpsUrl?.startsWith("http://") == true })
      assertFalse(p0Links.any { it.externalHttpsUrl?.contains("127.0.0.1") == true })
    }

  @Test
  fun `PdfDocumentIntelligenceEngine resiste ciclos maliciosos en Outlines y valida URLs estrictamente`() =
    runBlocking {
      val cyclicPdf = buildRichIntelligencePdfBytes(includeCycle = true)
      val snap = PdfDocumentIntelligenceEngine.analyzeBytes(cyclicPdf)
      assertTrue("Debe cortar ciclos sin bucle infinito", snap.outlines.size <= 4)

      assertEquals("https://example.org/guia", PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("https://example.org/guia"))
      assertNull(PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("http://example.org/inseguro"))
      assertNull(PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("javascript:alert(1)"))
      assertNull(PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("file:///etc/passwd"))
      assertNull(PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("https://localhost/admin"))
      assertNull(PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("https://127.0.0.1/secret"))
      assertNull(PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("https://192.168.1.1/router"))
      assertNull(PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl("https://10.0.0.5/internal"))
    }

  @Test
  fun `PdfSmartMarginCropper recorta margenes blancos e ignora hojas en blanco o a sangre completa`() {
    // Hoja con texto oscuro centrado y márgenes blancos amplios (25 % por lado)
    val padded = Bitmap.createBitmap(200, 260, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    for (y in 65 until 195) {
      for (x in 50 until 150) padded.setPixel(x, y, Color.BLACK)
    }
    val cropped = PdfSmartMarginCropper.cropWhiteMargins(padded)
    assertNotNull(cropped)
    val croppedBmp = requireNotNull(cropped)
    assertTrue("El ancho recortado debe ser menor que el original", croppedBmp.width < 150)
    assertTrue("El alto recortado debe ser menor que el original", croppedBmp.height < 190)

    // Hoja completamente blanca -> detectContentBounds null y cropWhiteMargins preserva el original
    val blank = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    assertNull(PdfSmartMarginCropper.detectContentBounds(blank))
    assertEquals(blank, PdfSmartMarginCropper.cropWhiteMargins(blank))

    // Hoja con tinta a sangre completa -> detectContentBounds null y cropWhiteMargins preserva el original
    val fullBleed = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }
    assertNull(PdfSmartMarginCropper.detectContentBounds(fullBleed))
    assertEquals(fullBleed, PdfSmartMarginCropper.cropWhiteMargins(fullBleed))
  }

  @Test
  fun `PdfReadAloudController segmenta texto largo en oraciones naturales sin superar limite`() {
    val longParagraph =
      "Primera oración corta. Segunda oración con detalles técnicos importantes! " +
        "Tercera pregunta clave? " +
        "Palabra ".repeat(90)
    val chunks = PdfReadAloudController.splitIntoNaturalSentences(longParagraph)
    assertTrue(chunks.size >= 4)
    assertTrue(chunks.all { it.length <= 360 })
    assertTrue(PdfReadAloudController.splitIntoNaturalSentences("   \n\t  ").isEmpty())
  }

  @Test
  fun `DevicePdfDiscoveryRepository abre en Lectura Rapida sin duplicar en boveda y bloquea amenazas`() =
    runBlocking {
      val stateStore = PdfReadingStateStore(context)
      val engine = AndroidLocalFallbackEngine(context.cacheDir)
      val vaultRepo = DocumentVaultRepository(context, engine)
      val repo = DevicePdfDiscoveryRepository(context, engine, stateStore)

      // Rechaza esquemas no-content:// y el propio FileProvider
      assertTrue(repo.registerLinkedFolder(Uri.parse("file:///sdcard/Download")).isFailure)
      assertTrue(repo.registerLinkedFolder(Uri.parse("content://${context.packageName}.fileprovider/pdf/a.pdf")).isFailure)

      // Etiquetas amigables para carpetas SAF
      assertEquals(
        "Descargas",
        DevicePdfDiscoveryRepository.deriveFriendlyFolderLabel(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADownload")),
      )
      assertEquals(
        "Documentos",
        DevicePdfDiscoveryRepository.deriveFriendlyFolderLabel(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments")),
      )

      // Prepara un PDF limpio a través de ContentResolver de Robolectric
      val cleanUri = Uri.parse("content://com.example.external/pdf/manual_usuario.pdf")
      val cleanPdfBytes = buildRichIntelligencePdfBytes(includeCycle = false)
      Shadows.shadowOf(context.contentResolver).registerInputStream(cleanUri, cleanPdfBytes.inputStream())

      val outcome = repo.stageExternalPdfForQuickView(cleanUri).getOrThrow()
      assertTrue(outcome is QuickViewStageOutcome.Ready)
      val ready = outcome as QuickViewStageOutcome.Ready
      assertTrue(File(ready.tempDocument.filePath).exists())
      assertTrue(DocumentVaultRepository.isPathAllowedForViewer(context, ready.tempDocument.filePath))
      // Cero duplicación en la bóveda privada hasta que el usuario lo decida
      assertEquals(0, vaultRepo.listSavedDocuments().size)

      // Promoción explícita a la bóveda privada
      val promoted = repo.promoteQuickViewToVault(ready.tempDocument, vaultRepo).getOrThrow()
      assertEquals(1, vaultRepo.listSavedDocuments().size)
      assertTrue(File(promoted.filePath).exists())

      // Bloquea intento de promover un archivo ajeno fuera de quick_viewer/
      val bogusDoc = PdfDocumentEntry("bogus", "hack", File(context.filesDir, "otro.pdf").absolutePath, 1, 100L, 1L)
      assertTrue(repo.promoteQuickViewToVault(bogusDoc, vaultRepo).isFailure)

      // PDF con /JavaScript activo debe derivarse a RequiresSafeRead (nunca abrirse ciegamente)
      val hostileUri = Uri.parse("content://com.example.external/pdf/hostil.pdf")
      val hostilePdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog /OpenAction << /S /JavaScript /JS (app.alert(1)) >> >>\nendobj\n%%EOF\n"
      Shadows.shadowOf(context.contentResolver).registerInputStream(hostileUri, hostilePdf.toByteArray().inputStream())
      val hostileOutcome = repo.stageExternalPdfForQuickView(hostileUri).getOrThrow()
      assertTrue(hostileOutcome is QuickViewStageOutcome.RequiresSafeRead)

      // Purga de caché rápido
      repo.purgeQuickViewerCache()
      assertFalse(File(ready.tempDocument.filePath).exists())
    }

  @Test
  fun `IncomingIntentParser diferencia ACTION_VIEW como lectura rapida de ACTION_SEND`() {
    val pdfUri = Uri.parse("content://com.example.mail/attachments/factura.pdf")
    val viewIntent = Intent(Intent.ACTION_VIEW).apply { setDataAndType(pdfUri, "application/pdf") }
    val parsedView = IncomingIntentParser.parseValidated(context, viewIntent).getOrThrow()
    assertTrue(parsedView is IncomingSharePayload.PdfUris)
    assertTrue((parsedView as IncomingSharePayload.PdfUris).isQuickView)

    val sendIntent = Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, pdfUri)
    }
    val parsedSend = IncomingIntentParser.parseValidated(context, sendIntent).getOrThrow()
    assertTrue(parsedSend is IncomingSharePayload.PdfUris)
    assertFalse((parsedSend as IncomingSharePayload.PdfUris).isQuickView)
  }

  /** Construye un PDF sintético real de 2 páginas con texto plano + FlateDecode, Outlines y Links. */
  private fun buildRichIntelligencePdfBytes(includeCycle: Boolean): ByteArray {
    val page1Stream = "BT /F1 12 Tf 40 720 Td (Facturaci\\363n anual 2026) Tj ET"
    val page2Raw = "BT /F1 12 Tf 40 720 Td (Garant\\355a extendida oficial) Tj ET".toByteArray(Charsets.ISO_8859_1)
    val page2Deflated = deflateBytes(page2Raw)

    val out = ByteArrayOutputStream()
    val offsets = mutableListOf<Int>()
    fun writeStr(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
    fun addObj(id: Int, body: String) {
      offsets.add(out.size())
      writeStr("$id 0 obj\n$body\nendobj\n")
    }

    writeStr("%PDF-1.4\n")
    // 1: Catalog
    addObj(1, "<< /Type /Catalog /Pages 2 0 R /Outlines 8 0 R >>")
    // 2: Pages
    addObj(2, "<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>")
    // 3: Page 1 con 5 anotaciones /Link (1 interna + 1 https segura + 3 hostiles bloqueables)
    addObj(
      3,
      "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 5 0 R /Annots [11 0 R 12 0 R 13 0 R 14 0 R 15 0 R] >>",
    )
    // 4: Page 2 con stream comprimido
    addObj(4, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 6 0 R >>")
    // 5: Stream página 1
    addObj(5, "<< /Length ${page1Stream.length} >>\nstream\n$page1Stream\nendstream")
    // 6: Stream página 2 (FlateDecode)
    offsets.add(out.size())
    writeStr("6 0 obj\n<< /Filter /FlateDecode /Length ${page2Deflated.size} >>\nstream\n")
    out.write(page2Deflated)
    writeStr("\nendstream\nendobj\n")
    // 7: Font
    addObj(7, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
    // 8: Outlines root
    addObj(8, "<< /Type /Outlines /First 9 0 R /Last 9 0 R /Count 2 >>")
    // 9: Capítulo 1 (hijo: 10)
    val nextOf9 = if (includeCycle) "/Next 9 0 R" else ""
    addObj(9, "<< /Title (Cap\\355tulo 1: Introducci\\363n) /Parent 8 0 R /First 10 0 R /Last 10 0 R /Dest [3 0 R /Fit] $nextOf9 >>")
    // 10: Sección 1.1 -> Página 2
    val nextOf10 = if (includeCycle) "/Next 9 0 R" else ""
    addObj(10, "<< /Title (Secci\\363n 1.1: Clausulado) /Parent 9 0 R /Dest [4 0 R /Fit] $nextOf10 >>")
    // 11..15: Anotaciones Link
    addObj(11, "<< /Type /Annot /Subtype /Link /Rect [40 700 200 740] /A << /S /GoTo /D [4 0 R /Fit] >> >>")
    addObj(12, "<< /Type /Annot /Subtype /Link /Rect [40 600 260 640] /A << /S /URI /URI (https://nextscan.app/docs) >> >>")
    addObj(13, "<< /Type /Annot /Subtype /Link /Rect [40 500 260 540] /A << /S /URI /URI (javascript:alert(1)) >> >>")
    addObj(14, "<< /Type /Annot /Subtype /Link /Rect [40 400 260 440] /A << /S /URI /URI (http://inseguro.example.com) >> >>")
    addObj(15, "<< /Type /Annot /Subtype /Link /Rect [40 300 260 340] /A << /S /URI /URI (https://127.0.0.1/admin) >> >>")

    val xrefPos = out.size()
    writeStr("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { off -> writeStr(String.format("%010d 00000 n \n", off)) }
    writeStr("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
    return out.toByteArray()
  }

  private fun deflateBytes(input: ByteArray): ByteArray {
    val deflater = Deflater()
    deflater.setInput(input)
    deflater.finish()
    val out = ByteArrayOutputStream()
    val buf = ByteArray(1024)
    while (!deflater.finished()) {
      val n = deflater.deflate(buf)
      if (n <= 0) break
      out.write(buf, 0, n)
    }
    deflater.end()
    return out.toByteArray()
  }
}
