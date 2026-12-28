package com.nextscan.app

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.PdfSecurityClassifier
import com.nextscan.app.data.export.ExportConversionFormat
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.LocalPdfSanitizer
import com.nextscan.app.data.pdf.LocalPdfV2Operations
import com.nextscan.app.data.pdf.PdfPasswordCryptoEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.PdfSecurityVerdict
import com.nextscan.app.ui.components.copyOcrTextSecurely
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import com.nextscan.app.ui.viewmodel.SafExportStagingHolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite forense de regresión QA y seguridad (lógica, criptografía, E/S y ViewModel) que verifica
 * la remediación de los hallazgos `H-01` a `H-11` sin acoplar el Looper de `createComposeRule`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM])
class NextScanAuditHardeningTest {

  private fun deflateBytes(plain: ByteArray): ByteArray {
    val deflater = Deflater()
    deflater.setInput(plain)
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

  private fun waitUntilIdle(vm: NextScanViewModel) {
    repeat(120) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.isBusy) {
        Thread.sleep(20)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!vm.uiState.value.isBusy) return
      }
      Thread.sleep(20)
    }
  }

  private fun waitUntilDraftReady(vm: NextScanViewModel) {
    repeat(250) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (vm.uiState.value.editorDocument?.filePath?.contains(".draft_session") == true) return
      Thread.sleep(20)
    }
  }

  @Test
  fun h01CensuraIrreversiblePurgaHistorialUndoBinarioYElIndiceOcrPersistido() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)
    val draftManager = EditorWorkingDraftManager(ctx) { bytes -> engine.inspectPdfPageCount(bytes).getOrDefault(1) }
    val vm = NextScanViewModel(engine, repo, DevicePerformanceProfile(false, 2000, 82, false), draftManager = draftManager)

    val secretPdf =
      ("%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
        "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
        "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >> endobj\n" +
        "4 0 obj << /Length 48 >>\nstream\nBT /F1 12 Tf 1 0 0 1 70 700 Tm (SECRETO_999) Tj ET\nendstream\nendobj\n%%EOF")
        .toByteArray(Charsets.ISO_8859_1)
    val saved = runBlocking { repo.savePdfAtomic("Contrato_Confidencial", secretPdf).getOrThrow() }
    repo.ocrIndexStore.upsertPage(saved.id, VaultOcrIndexStore.fingerprintFor(saved), 0, "SECRETO_999 banco")
    assertTrue(repo.ocrIndexStore.loadAll().containsKey(saved.id))

    vm.openInEditor(saved)
    waitUntilDraftReady(vm)
    runBlocking { draftManager.recordBinaryEdit(saved, secretPdf, currentStepCount = 0).getOrThrow() }
    assertTrue("Debe existir snapshot undo previo a la censura", draftManager.canUndoBinary)

    vm.performEditorTool(
      PdfEditorToolAction.ApplyDestructiveRedaction(
        page1Based = 1,
        rects = listOf(PdfRedactionRect(0.0f, 0.0f, 1.0f, 1.0f)),
      ),
    )
    waitUntilIdle(vm)

    assertFalse("Tras censura irreversible no puede existir undo binario", draftManager.canUndoBinary)
    assertFalse("No debe quedar texto OCR previo en el índice local", repo.ocrIndexStore.loadAll().containsKey(saved.id))
    val activeBytes = File(vm.uiState.value.editorDocument!!.filePath).readBytes().toString(Charsets.ISO_8859_1)
    assertFalse("El texto censurado debe haber desaparecido del borrador", activeBytes.contains("SECRETO_999"))
  }

  @Test
  fun h02EscudoYSanitizadorBloqueanSmugglingPorComentariosObjStmComprimidoYParentesisAnidados() {
    val commentSmuggled =
      ("%PDF-1.7\n% stream\n1 0 obj << /OpenAction << /S /Launch /F (cmd.exe) >> >> endobj\n% endstream\n%%EOF")
        .toByteArray(Charsets.ISO_8859_1)
    assertTrue(
      "DocumentSecurityValidator debe bloquear smuggling % stream",
      DocumentSecurityValidator.validatePdfBytes(commentSmuggled).isFailure,
    )
    assertTrue(
      "PdfSecurityClassifier debe clasificar como peligroso el smuggling % stream",
      PdfSecurityClassifier.classifyPdfBytes(commentSmuggled) is PdfSecurityVerdict.RejectedUnsafe,
    )

    val literalSmuggled =
      ("%PDF-1.7\n1 0 obj << /Title (stream\n) /S /JavaScript /JS (exploit()) >> endobj\n%%EOF")
        .toByteArray(Charsets.ISO_8859_1)
    assertTrue("Debe bloquear smuggling por literal (stream\\n)", DocumentSecurityValidator.validatePdfBytes(literalSmuggled).isFailure)

    val hiddenDict = "10 0 1 0 obj << /Type /Action /S /Launch /F (calc.exe) >> endobj".toByteArray(Charsets.ISO_8859_1)
    val compressed = deflateBytes(hiddenDict)
    val objStmPdf =
      ByteArrayOutputStream().apply {
        val hdr = "%PDF-1.5\n1 0 obj << /Type /ObjStm /Filter /FlateDecode /N 1 /First 5 /Length ${compressed.size} >>\nstream\n"
        write(hdr.toByteArray(Charsets.ISO_8859_1))
        write(compressed)
        write("\nendstream\nendobj\n%%EOF".toByteArray(Charsets.ISO_8859_1))
      }.toByteArray()
    assertTrue("Debe inspeccionar /ObjStm comprimido y bloquear /Launch", DocumentSecurityValidator.validatePdfBytes(objStmPdf).isFailure)

    val nestedJsPdf =
      ("%PDF-1.7\n1 0 obj << /Type /Catalog /OpenAction << /S /JavaScript /JS (if (a >> b) alert(1)) >> /Pages 2 0 R >> endobj\n" +
        "2 0 obj << /Type /Pages /Kids [] /Count 0 >> endobj\n%%EOF").toByteArray(Charsets.ISO_8859_1)
    val sanitized = LocalPdfSanitizer.sanitizeActivePdfContent(nestedJsPdf).getOrThrow()
    assertTrue("El PDF saneado debe pasar DocumentSecurityValidator", DocumentSecurityValidator.validatePdfBytes(sanitized).isSuccess)
  }

  @Test
  fun h03CensuraLocalDescomprimeFlateDecodeSigueCoordenadasMultilineaYFallaCerradoEnFiltrosNoSoportados() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val contentPlain = "BT /F1 12 Tf 14 TL 80 700 Td\n(DATO_MULTILINEA) Tj\nT* (LINEA_SEGUNDA) Tj\nET\n".toByteArray(Charsets.ISO_8859_1)
    val compressed = deflateBytes(contentPlain)
    val flatePdf =
      ByteArrayOutputStream().apply {
        write("%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n".toByteArray(Charsets.ISO_8859_1))
        write("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n".toByteArray(Charsets.ISO_8859_1))
        write("3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >> endobj\n".toByteArray(Charsets.ISO_8859_1))
        write("4 0 obj << /Filter /FlateDecode /Length ${compressed.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
        write(compressed)
        write("\nendstream\nendobj\n%%EOF".toByteArray(Charsets.ISO_8859_1))
      }.toByteArray()

    val redacted =
      LocalPdfV2Operations.redactRegionsDestructivelyOnPdf(ctx.cacheDir, flatePdf, 1, listOf(PdfRedactionRect(0f, 0f, 1f, 0.35f))).getOrThrow()
    val redactedStr = redacted.toString(Charsets.ISO_8859_1)
    assertFalse("Debe eliminar texto dentro de stream FlateDecode", redactedStr.contains("DATO_MULTILINEA"))
    assertFalse("Debe eliminar segunda línea alcanzada vía T*", redactedStr.contains("LINEA_SEGUNDA"))

    val unsupportedFilterPdf =
      ("%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
        "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
        "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >> endobj\n" +
        "4 0 obj << /Filter /ASCII85Decode /Length 12 >>\nstream\n<~9jqo^~>\nendstream\nendobj\n%%EOF")
        .toByteArray(Charsets.ISO_8859_1)
    assertTrue(
      "Debe fallar cerrado si existe /Filter no soportado",
      LocalPdfV2Operations.redactRegionsDestructivelyOnPdf(
        ctx.cacheDir,
        unsupportedFilterPdf,
        1,
        listOf(PdfRedactionRect(0f, 0f, 1f, 1f)),
      ).isFailure,
    )
  }

  @Test
  fun h04ConfirmarModoLecturaSeguraImportaRealmenteLaCopiaSaneadaEnViewModel() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)
    val vm = NextScanViewModel(engine, repo, DevicePerformanceProfile(false, 2000, 82, false))
    waitUntilIdle(vm)

    val xfaPdf =
      ("%PDF-1.7\n1 0 obj << /Type /Catalog /Pages 2 0 R /AcroForm << /XFA 4 0 R >> >> endobj\n" +
        "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
        "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >> endobj\n%%EOF").toByteArray(Charsets.ISO_8859_1)
    val uri = Uri.parse("content://com.android.externalstorage.documents/document/formulario_oficial.pdf")
    Shadows.shadowOf(ctx.contentResolver).registerInputStream(uri, ByteArrayInputStream(xfaPdf))

    vm.importExternalPdfUris(listOf(uri), openInViewer = false)
    waitUntilIdle(vm)
    assertNotNull("Debe abrir el estado pendiente de Modo Lectura Segura", vm.uiState.value.pendingSafeReadImport)

    vm.performLibraryAction(LibraryAction.ConfirmPendingSafeReadImport)
    waitUntilIdle(vm)

    assertNull("El estado pendiente debe limpiarse tras confirmar", vm.uiState.value.pendingSafeReadImport)
    assertEquals("Debe haberse guardado exactamente 1 copia saneada en la bóveda", 1, vm.uiState.value.documents.size)
    assertTrue("El nombre debe reflejar copia segura", vm.uiState.value.documents.first().displayName.endsWith("_seguro"))
  }

  @Test
  fun h05VentanaDeGraciaBiometricaCaducaDeterministamente() {
    assertTrue(MainActivity.shouldSuppressRelock(nowElapsedMs = 10_000L, deadlineElapsedMs = 55_000L))
    assertFalse(MainActivity.shouldSuppressRelock(nowElapsedMs = 56_000L, deadlineElapsedMs = 55_000L))
    assertFalse(MainActivity.shouldSuppressRelock(nowElapsedMs = 10_000L, deadlineElapsedMs = 0L))
  }

  @Test
  fun h06CifradoPdfRechazaUnicodeFueraDeIso88591YBorraCharArray() {
    val basePdf = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n%%EOF".toByteArray(Charsets.ISO_8859_1)
    val nonLatinPassword = "clave🔐漢字".toCharArray()
    val res = PdfPasswordCryptoEngine.encryptPdfAes128(basePdf, nonLatinPassword)
    assertTrue("Debe rechazar caracteres fuera de ISO-8859-1 para evitar colisión a '?'", res.isFailure)
    assertTrue("El CharArray debe quedar borrado en ceros", nonLatinPassword.all { it == '\u0000' })
  }

  @Test
  fun h07EscaneoEnStreamingDetectaPdfHostilPorEncimaDelLimiteEnMemoria() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val largeHostile = File(ctx.cacheDir, "grande_hostil_test.pdf")
    try {
      largeHostile.writeText(
        "%PDF-1.7\n${"% padding line\n".repeat(40)}1 0 obj << /Type /Action /S /Launch /F (sh) >> endobj\n%%EOF",
      )
      val res = DocumentSecurityValidator.validatePdfFile(largeHostile, maxBytes = 128)
      assertTrue("Debe detectar /Launch en streaming aun superando maxBytes en memoria", res.isFailure)
      assertTrue(res.exceptionOrNull()?.message.orEmpty().contains("programas externos", ignoreCase = true))
    } finally {
      largeHostile.delete()
    }
  }

  @Test
  fun h08SafExportStagingHolderSobreviveRecomposicionYBorraCharArrayAlLimpiar() {
    val holder = SafExportStagingHolder()
    val doc = PdfDocumentEntry("a.pdf", "A", "/tmp/a.pdf", 1, 100L, 1L)
    val secret = "ClaveSegura42".toCharArray()
    holder.stageProtectPayload(doc, secret)
    holder.stageExportDocument(doc)
    holder.stageConversion(doc, ExportConversionFormat.WORD_DOCX)

    holder.clearAll()
    assertTrue("clearAll debe sobrescribir la contraseña con ceros", secret.all { it == '\u0000' })
    assertNull(holder.consumeProtectPayload())
    assertNull(holder.consumeExportDocument())
    assertNull(holder.consumeConversion())
  }

  @Test
  fun h11PortapapelesOcrMarcaExtraIsSensitiveYCompartirAislaEnSharedDocs() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    copyOcrTextSecurely(ctx, "CURP_SECRETA_123456")
    val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = clipboard.primaryClip
    assertNotNull(clip)
    assertTrue(
      "En API 33+ el portapapeles OCR debe marcar EXTRA_IS_SENSITIVE=true",
      clip!!.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true,
    )

    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    var resolvedSharedFile: File? = null
    val repo = DocumentVaultRepository(ctx, engine) { stagedFile ->
      resolvedSharedFile = stagedFile
      Uri.parse("content://${ctx.packageName}.fileprovider/shared_docs/${stagedFile.name}")
    }
    val onePage =
      ("%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
        "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
        "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >> endobj\n%%EOF").toByteArray()
    val saved = repo.savePdfAtomic("Poliza_Seguro", onePage).getOrThrow()
    repo.createSharePdfIntent(saved).getOrThrow()
    assertNotNull(resolvedSharedFile)
    assertTrue(
      "El archivo compartido debe vivir en cacheDir/shared_docs/ y nunca en filesDir/documents/",
      resolvedSharedFile!!.canonicalPath.startsWith(File(ctx.cacheDir, "shared_docs").canonicalPath),
    )
  }
}
