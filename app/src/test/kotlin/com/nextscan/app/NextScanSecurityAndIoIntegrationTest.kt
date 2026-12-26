package com.nextscan.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.OpticalDiagnosis
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite estricta de seguridad defensiva (tipo Zod) e integración E2E de E/S en Android (`v1.6.1`):
 * valida bloqueo de PDFs hostiles/ofuscados/corruptos, validación de imágenes reales, filtrado de
 * URIs e Intents entrantes, colas serializadas sin pérdidas, integridad bit a bit al exportar y
 * mensajes en español cotidiano sin tecnicismos.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanSecurityAndIoIntegrationTest {

  private class SlowQueuedTestEngine(private val delayFirstInspectMs: Long = 0L) : NativeScanEngine {
    private val inspectCalls = AtomicInteger(0)

    override fun inspectImageOptical(inputBytes: ByteArray): Result<OpticalDiagnosis> =
      Result.success(OpticalDiagnosis(DocumentQuadModel(), 140f, 80f, 75f, false, false, ""))

    override fun processDocumentPage(
      inputBytes: ByteArray,
      quad: DocumentQuadModel,
      filterMode: ScanFilterMode,
      maxSidePx: Int,
      jpegQuality: Int,
    ): Result<ByteArray> = Result.success(inputBytes)

    override fun buildPdfFromJpegs(jpegPages: List<ByteArray>): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${jpegPages.size}\n%%EOF".toByteArray())

    override fun buildIdCardPdf(frontJpeg: ByteArray, backJpeg: ByteArray): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:1\n%%EOF".toByteArray())

    override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> {
      if (delayFirstInspectMs > 0L && inspectCalls.getAndIncrement() == 0) {
        Thread.sleep(delayFirstInspectMs)
      }
      val text = String(pdfBytes)
      val count = Regex("%PAGES:(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 1
      return if (text.startsWith("%PDF-")) Result.success(count) else Result.failure(IllegalArgumentException("PDF inválido"))
    }

    override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
      Result.success("%PDF-1.4\n%PAGES:${pdfs.size}\n%%EOF".toByteArray())

    override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
      Result.success(pdfBytes)

    override fun splitPdfRange(pdfBytes: ByteArray, fromPage1Based: Int, toPage1Based: Int): Result<ByteArray> =
      Result.success(pdfBytes)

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

  private fun compressBitmap(format: Bitmap.CompressFormat): ByteArray {
    val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
    Canvas(bmp).drawColor(Color.WHITE)
    val out = ByteArrayOutputStream()
    bmp.compress(format, 90, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun waitUntilIdle(vm: NextScanViewModel) {
    repeat(160) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.isBusy) {
        Thread.sleep(30)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!vm.uiState.value.isBusy) return
      }
      Thread.sleep(25)
    }
  }

  @Test
  fun escudoPdfBloqueaArchivosMaliciososOfuscadosCifradosTruncadosYFalsosSinFalsosPositivos() {
    val hostileCases =
      listOf(
        "JavaScript directo" to "%PDF-1.7\n1 0 obj << /S /JavaScript /JS (app.alert(1)) >> endobj\n%%EOF" to "código activo",
        "JavaScript ofuscado #XX" to "%PDF-1.7\n1 0 obj << /S /J#61vaScript >> endobj\n%%EOF" to "código activo",
        "Token /JS corto" to "%PDF-1.7\n1 0 obj << /JS (evil()) >> endobj\n%%EOF" to "código activo",
        "Acción /Launch" to "%PDF-1.7\n1 0 obj << /Type /Action /S /Launch /F (cmd.exe) >> endobj\n%%EOF" to "programas externos",
        "Envío /SubmitForm" to "%PDF-1.7\n1 0 obj << /S /SubmitForm >> endobj\n%%EOF" to "acciones externas",
        "Formulario /XFA" to "%PDF-1.7\n1 0 obj << /XFA 5 0 R >> endobj\n%%EOF" to "acciones externas",
        "Multimedia /RichMedia" to "%PDF-1.7\n1 0 obj << /Subtype /RichMedia >> endobj\n%%EOF" to "acciones externas",
        "Auto-enlace /OpenAction+/URI" to "%PDF-1.7\n1 0 obj << /OpenAction << /S /URI /URI (https://evil.example) >> >> endobj\n%%EOF" to "enlaces externos",
        "PDF cifrado /Encrypt" to "%PDF-1.7\n1 0 obj << /Encrypt 2 0 R >> endobj\n%%EOF" to "contraseña",
        "PDF truncado sin EOF" to "%PDF-1.7\n1 0 obj << /Type /Catalog >> endobj\n" to "incompleto o dañado",
        "HTML renombrado a PDF" to "<html><body><script>alert(1)</script></body></html>" to "no es un documento PDF válido",
      )

    hostileCases.forEach { (caseAndPayload, expectedPhrase) ->
      val (label, payload) = caseAndPayload
      val res = DocumentSecurityValidator.validatePdfBytes(payload.toByteArray())
      assertTrue("Debe bloquear: $label", res.isFailure)
      val msg = res.exceptionOrNull()?.message.orEmpty()
      assertTrue("Mensaje claro esperado para $label: '$msg'", msg.contains(expectedPhrase, ignoreCase = true))
    }

    assertTrue("Archivo vacío debe rechazarse", DocumentSecurityValidator.validatePdfBytes(ByteArray(0)).isFailure)
    assertTrue("Bytes nulos iniciales deben rechazarse", DocumentSecurityValidator.validatePdfBytes(ByteArray(20)).isFailure)
    val oversized = "%PDF-1.4\n${"a".repeat(256)}\n%%EOF".toByteArray()
    assertTrue("PDF sobre tope debe rechazarse", DocumentSecurityValidator.validatePdfBytes(oversized, maxBytes = 64).isFailure)

    // Cero falsos positivos: palabras dentro de un stream binario NO deben disparar bloqueo
    val cleanWithBinaryStream =
      "%PDF-1.4\n1 0 obj << /Length 40 >>\nstream\n/JavaScript /Launch /OpenAction /URI\nendstream\nendobj\n%%EOF".toByteArray()
    val cleanRes = DocumentSecurityValidator.validatePdfBytes(cleanWithBinaryStream)
    assertTrue("Un PDF limpio con texto en stream no debe bloquearse: ${cleanRes.exceptionOrNull()}", cleanRes.isSuccess)
  }

  @Test
  fun escudoImagenesBloqueaArchivosFalsosYDanyadosYAceptaJpegYPngReales() {
    assertTrue("Imagen vacía debe rechazarse", DocumentSecurityValidator.validateImageBytes(ByteArray(0)).isFailure)
    assertTrue(
      "Script renombrado a JPG debe rechazarse",
      DocumentSecurityValidator.validateImageBytes("#!/bin/sh\nrm -rf /".toByteArray()).isFailure,
    )
    assertTrue(
      "Cabecera JPEG corrupta sin datos decodificables debe rechazarse",
      DocumentSecurityValidator.validateImageBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x00)).isFailure,
    )

    val realJpeg = compressBitmap(Bitmap.CompressFormat.JPEG)
    val realPng = compressBitmap(Bitmap.CompressFormat.PNG)
    assertTrue("JPEG real debe aceptarse", DocumentSecurityValidator.validateImageBytes(realJpeg).isSuccess)
    assertTrue("PNG real debe aceptarse", DocumentSecurityValidator.validateImageBytes(realPng).isSuccess)
    assertTrue("Imagen sobre tope debe rechazarse", DocumentSecurityValidator.validateImageBytes(realJpeg, maxBytes = 32).isFailure)
  }

  @Test
  fun validadorDeUrisEIntentsEntrantesBloqueaOrigenesPeligrososYDuplicados() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val ownProviderUri = Uri.parse("content://${ctx.packageName}.fileprovider/documents/interno.pdf")

    val blockedUris =
      listOf(
        Uri.parse("http://malicioso.ejemplo/doc.pdf"),
        Uri.parse("https://malicioso.ejemplo/doc.pdf"),
        Uri.parse("javascript:alert(1)"),
        Uri.parse("file:///etc/hosts"),
        ownProviderUri,
      )
    blockedUris.forEach { uri ->
      val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
      val result = IncomingIntentParser.parseValidated(ctx, intent)
      assertTrue("Debe rechazar URI peligrosa: $uri", result.isFailure)
    }

    // Lote excedido (> 12 PDFs)
    val tooManyPdfs = ArrayList((1..13).map { Uri.parse("content://com.android.externalstorage.documents/document/f$it.pdf") })
    val oversizedIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      type = "application/pdf"
      putParcelableArrayListExtra(Intent.EXTRA_STREAM, tooManyPdfs)
    }
    assertTrue("Más de 12 PDFs simultáneos deben rechazarse", IncomingIntentParser.parseValidated(ctx, oversizedIntent).isFailure)

    // Intents válidos con duplicados -> aceptados y deduplicados
    val validUri = Uri.parse("content://com.android.externalstorage.documents/document/contrato.pdf")
    val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      type = "application/pdf"
      putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(validUri, validUri))
    }
    val payload = IncomingIntentParser.parseValidated(ctx, multiIntent).getOrThrow() as IncomingSharePayload.PdfUris
    assertEquals("Las URIs duplicadas deben consolidarse", listOf(validUri), payload.uris)
  }

  @Test
  fun colaSerializadaProcesaImportacionesConcurrentesSinPerderArchivosNiBloquearse() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = SlowQueuedTestEngine(delayFirstInspectMs = 160L)
    val repo =
      DocumentVaultRepository(
        context = ctx,
        engine = engine,
        shareUriResolver = { file ->
          if (File.separatorChar == '/') {
            androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
          } else {
            Uri.parse("content://${ctx.packageName}.fileprovider/documents/${file.name}")
          }
        },
      )
    val profile = DevicePerformanceProfile(false, 2000, 82, false)
    val vm = NextScanViewModel(engine, repo, profile)
    waitUntilIdle(vm)

    val pdfUno = "%PDF-1.4\n%PAGES:1\n%ID:UNO\n%%EOF".toByteArray()
    val pdfDos = "%PDF-1.4\n%PAGES:2\n%ID:DOS\n%%EOF".toByteArray()
    val uriUno = Uri.parse("content://com.android.externalstorage.documents/document/contrato_uno.pdf")
    val uriDos = Uri.parse("content://com.android.externalstorage.documents/document/contrato_dos.pdf")
    val shadowResolver = Shadows.shadowOf(ctx.contentResolver)
    shadowResolver.registerInputStream(uriUno, ByteArrayInputStream(pdfUno))
    shadowResolver.registerInputStream(uriDos, ByteArrayInputStream(pdfDos))

    // Disparar dos importaciones consecutivas mientras la primera mantiene ocupado el ViewModel
    vm.importExternalPdfUris(listOf(uriUno), openInViewer = false)
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    vm.importExternalPdfUris(listOf(uriDos), openInViewer = false)
    waitUntilIdle(vm)

    assertEquals("No debe haber error al drenar la cola serializada", null, vm.uiState.value.errorMessage)
    assertEquals("Ambos PDFs deben importarse secuencialmente sin pérdidas", 2, vm.uiState.value.documents.size)
    val savedContents = vm.uiState.value.documents.map { File(it.filePath).readBytes().decodeToString() }
    assertTrue(savedContents.any { it.contains("%ID:UNO") })
    assertTrue(savedContents.any { it.contains("%ID:DOS") })
  }

  @Test
  fun importacionYVisorRechazanPdfHostilDeExtremoAExtremoInformandoMotivoClaro(): Unit = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = SlowQueuedTestEngine()
    val repo =
      DocumentVaultRepository(
        context = ctx,
        engine = engine,
        shareUriResolver = { file ->
          if (File.separatorChar == '/') {
            androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
          } else {
            Uri.parse("content://${ctx.packageName}.fileprovider/documents/${file.name}")
          }
        },
      )
    val profile = DevicePerformanceProfile(false, 2000, 82, false)
    val vm = NextScanViewModel(engine, repo, profile)
    waitUntilIdle(vm)

    val hostilePdf = "%PDF-1.7\n1 0 obj << /S /JavaScript /JS (exploit()) >> endobj\n%%EOF".toByteArray()
    val hostileUri = Uri.parse("content://com.android.externalstorage.documents/document/factura_trampa.pdf")
    Shadows.shadowOf(ctx.contentResolver).registerInputStream(hostileUri, ByteArrayInputStream(hostilePdf))

    vm.importExternalPdfUris(listOf(hostileUri), openInViewer = true)
    waitUntilIdle(vm)

    assertTrue("Un PDF malicioso nunca debe guardarse en la bóveda", vm.uiState.value.documents.isEmpty())
    val errorMsg = vm.uiState.value.errorMessage.orEmpty()
    assertTrue("Debe informar claramente por qué se bloqueó: '$errorMsg'", errorMsg.contains("código activo", ignoreCase = true))
    assertFalse("No debe exponer jerga técnica", errorMsg.contains("Exception") || errorMsg.contains("FileProvider"))

    // Defensa en profundidad: incluso si el archivo llega al disco, PdfViewerSession lo bloquea antes de PdfRenderer
    val hostileFile = File(ctx.cacheDir, "hostil_visor.pdf").apply { writeBytes(hostilePdf) }
    val viewerOpen = PdfViewerSession.open(hostileFile)
    hostileFile.delete()
    assertTrue("El visor PDF debe bloquear el PDF hostil antes de abrirlo", viewerOpen.isFailure)
    assertTrue(viewerOpen.exceptionOrNull()?.message.orEmpty().contains("código activo", ignoreCase = true))
  }

  @Test
  fun integridadBitABitEnAlmacenamientoExportacionSafRespaldoZipYCompartirYTraductorSinTecnicismos(): Unit = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = SlowQueuedTestEngine()
    val repo =
      DocumentVaultRepository(
        context = ctx,
        engine = engine,
        shareUriResolver = { file ->
          if (File.separatorChar == '/') {
            androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
          } else {
            Uri.parse("content://${ctx.packageName}.fileprovider/documents/${file.name}")
          }
        },
      )

    val originalPdf = "%PDF-1.4\n%PAGES:3\n%INTEGRIDAD_EXACTA_V161\n%%EOF".toByteArray()
    val saved = repo.savePdfAtomic("Escritura_Notarial", originalPdf).getOrThrow()
    assertArrayEquals("El archivo en bóveda debe ser idéntico bit a bit", originalPdf, File(saved.filePath).readBytes())

    // Exportación SAF con verificación exacta de bytes
    val safOutFile = File(ctx.cacheDir, "exportado_saf_test.pdf").apply { delete() }
    repo.exportPdfToSafUri(saved.filePath, Uri.fromFile(safOutFile)).getOrThrow()
    assertArrayEquals("La copia exportada vía SAF debe ser idéntica bit a bit", originalPdf, safOutFile.readBytes())
    safOutFile.delete()

    // Respaldo ZIP streaming con verificación bit a bit al descomprimir
    val zipOutFile = File(ctx.cacheDir, "respaldo_integridad.zip").apply { delete() }
    assertEquals(1, repo.exportVaultToZipUri(Uri.fromFile(zipOutFile)).getOrThrow())
    var unzippedBytes: ByteArray? = null
    ZipInputStream(zipOutFile.inputStream()).use { zis ->
      val entry = zis.nextEntry
      assertNotNull(entry)
      assertEquals(saved.id, entry?.name)
      unzippedBytes = zis.readBytes()
      zis.closeEntry()
    }
    zipOutFile.delete()
    assertArrayEquals("El PDF dentro del ZIP debe coincidir bit a bit", originalPdf, unzippedBytes)

    // Limpia sCache estático de FileProvider (aislamiento entre directorios temporales de Robolectric)
    runCatching {
      val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
      field.isAccessible = true
      (field.get(null) as? MutableMap<*, *>)?.clear()
    }
    // Compartir seguro con FileProvider + permisos de lectura explícitos
    val chooser = repo.createSharePdfIntent(saved).getOrThrow()
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    assertNotNull("El selector debe incluir clipData", chooser.clipData)
    val innerSend =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
      } else {
        @Suppress("DEPRECATION")
        chooser.getParcelableExtra(Intent.EXTRA_INTENT)
      }
    assertEquals(Intent.ACTION_SEND, innerSend?.action)
    assertEquals("application/pdf", innerSend?.type)

    // Traductor de errores sin jerga técnica
    val fallback = "No se pudo completar la operación."
    val friendlyErrors =
      listOf(
        DocumentSecurityValidator.toFriendlyMessage(OutOfMemoryError("heap"), fallback),
        DocumentSecurityValidator.toFriendlyMessage(FileNotFoundException("ENOENT"), fallback),
        DocumentSecurityValidator.toFriendlyMessage(IOException("write failed: ENOSPC (No space left on device)"), fallback),
        DocumentSecurityValidator.toFriendlyMessage(IOException("open failed: EACCES (Permission denied)"), fallback),
        DocumentSecurityValidator.toFriendlyMessage(NullPointerException("java.lang.NullPointerException"), fallback),
      )
    friendlyErrors.forEach { msg ->
      assertTrue("El mensaje debe ser legible y no vacío", msg.length >= 15)
      assertFalse("No debe contener tecnicismos: '$msg'", msg.contains("Exception") || msg.contains("java.") || msg.contains("ENOSPC"))
    }
  }
}
