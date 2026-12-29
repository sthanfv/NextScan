package com.nextscan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.BiometricLockHelper
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.PdfDictionaryTokenScanner
import com.nextscan.app.data.export.DocxParagraphSpec
import com.nextscan.app.data.export.OoxmlPackageWriters
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.HocrWordParser
import com.nextscan.app.data.ocr.OcrLanguageManager
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.SharedPdfCacheHelper
import com.nextscan.app.data.updates.AppUpdateCheckResult
import com.nextscan.app.data.updates.SecureAppUpdateChecker
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.PdfPasswordUnlockDialog
import com.nextscan.app.ui.components.RenameDocumentDialog
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.SafExportStagingHolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite rigurosa de regresión del parche de seguridad y QA `v2.3.4` (`H-01` a `H-09`):
 * valida cada corrección con pruebas adversarias reales sobre ciclo de vida, XML DOM, hOCR,
 * escaneo streaming de PDFs, verificación fail-closed de actualizaciones, caché efímera y UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanSecurityPatch234Test {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun h01_bundleFalsificadoNoDesbloqueaBovedaYVentanaDeGraciaExpiraCorrectamente() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    BiometricLockHelper.setLockEnabled(ctx, true)
    try {
      // Simula un atacante o restauración post-muerte con clave heredada inyectada en savedInstanceState
      val forgedBundle = Bundle().apply { putBoolean("nextscan_vault_unlocked", true) }
      val controller = Robolectric.buildActivity(MainActivity::class.java).create(forgedBundle)
      val activity = controller.get()
      assertFalse("Un Bundle falsificado jamás debe desbloquear la bóveda", activity.isVaultUnlockedForTest())
      controller.destroy()

      // Verifica el plazo de rebloqueo al exceder la ventana de gracia del selector del sistema
      assertFalse(MainActivity.shouldRelockAfterPicker(nowElapsedMs = 45_000L, deadlineElapsedMs = 45_000L))
      assertTrue(MainActivity.shouldRelockAfterPicker(nowElapsedMs = 45_001L, deadlineElapsedMs = 45_000L))
      assertFalse(MainActivity.shouldRelockAfterPicker(nowElapsedMs = 99_999L, deadlineElapsedMs = 0L))
    } finally {
      BiometricLockHelper.setLockEnabled(ctx, false)
    }
  }

  @Test
  fun h02_importacionOcrRechazaRutasFileArbitrariasYReadStreamBoundedCortaDesbordamientos() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manager = OcrLanguageManager(ctx)

    // Intento de lectura fuera del directorio privado (file:///etc/hosts y /data)
    val evilTrained = manager.importTrainedDataFromUri(Uri.parse("file:///etc/eng.traineddata"))
    assertTrue("Debe rechazar file:// fuera de directorios privados", evilTrained.isFailure)

    val evilDict = manager.importDictionaryFromUri(Uri.parse("file:///etc/passwd"), allowPrivateFileScheme = false)
    assertTrue("Debe rechazar file:// cuando proviene de selector SAF", evilDict.isFailure)

    // Verificación de límite estricto en readStreamBounded (previene OOM por flujos infinitos)
    val oversized = ByteArray(1025) { 0x41 }
    var threw = false
    try {
      DocumentSecurityValidator.readStreamBounded(ByteArrayInputStream(oversized), maxBytes = 1024, overflowMessage = "Excede 1 KB")
    } catch (err: IllegalArgumentException) {
      threw = err.message == "Excede 1 KB"
    }
    assertTrue("readStreamBounded debe abortar con IllegalArgumentException al superar maxBytes", threw)

    val exact = ByteArray(1024) { 0x42 }
    val ok = DocumentSecurityValidator.readStreamBounded(ByteArrayInputStream(exact), maxBytes = 1024)
    assertEquals(1024, ok.size)
  }

  @Test
  fun h03_dialogoContrasenaImpideDobleEnvioYSafStagingLimpiaCharArrayConCeros() {
    var confirmCalls = 0
    composeRule.setContent {
      NextScanTheme(darkTheme = false, dynamicColor = false) {
        PdfPasswordUnlockDialog(
          documentName = "Confidencial.pdf",
          errorMessage = null,
          onConfirmPassword = { chars ->
            confirmCalls++
            chars.fill('\u0000')
          },
          onDismiss = {},
        )
      }
    }

    composeRule.onNodeWithTag("input_password_pdf").performTextInput("ClaveSecreta123")
    composeRule.onNodeWithTag("btn_confirmar_desbloqueo").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_confirmar_desbloqueo").assertIsNotEnabled()
    assertEquals("El envío de contraseña debe ejecutarse una sola vez por intento", 1, confirmCalls)

    // Verificación de borrado físico en RAM de SafExportStagingHolder.clearAll()
    val holder = SafExportStagingHolder()
    val secret = "P@ssw0rd!".toCharArray()
    val doc = PdfDocumentEntry("a.pdf", "A", "/tmp/a.pdf", 1, 1024L, 1L)
    holder.stageProtectPayload(doc, secret)
    holder.clearAll()
    assertTrue("Todos los caracteres del secreto en RAM deben sobrescribirse con NUL", secret.all { it == '\u0000' })
    assertNull(holder.consumeProtectPayload())
  }

  @Test
  fun h04_ooxmlNeutralizaInyeccionHexColorYCaracteresXmlIlegalesYHocrNoHaceDobleDecodificacion() {
    // 1. Prueba adversaria OOXML verificada con parser DOM estricto (DocumentBuilderFactory)
    val evilParagraph =
      DocxParagraphSpec(
        text = "Texto seguro \u0000 \u007F \uD800 \uFFFF & <tag> \"comillas\"",
        fontName = "Calibri",
        halfPoints = 24,
        isBold = true,
        isItalic = false,
        hexColor = "000000\"/><w:rPr><w:vanish",
        alignCenter = false,
      )
    val out = ByteArrayOutputStream()
    OoxmlPackageWriters.writeDocxPackage(out, listOf(listOf(evilParagraph)))

    var documentXml = ""
    ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (entry.name == "word/document.xml") {
          documentXml = zis.readBytes().toString(Charsets.UTF_8)
          break
        }
        entry = zis.nextEntry
      }
    }
    assertTrue("Debe usar color de respaldo seguro 111114 ante hexColor manipulado", documentXml.contains("""<w:color w:val="111114"/>"""))
    assertFalse("No debe inyectar etiquetas XML desde hexColor", documentXml.contains("<w:vanish"))

    val dom = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
      .parse(ByteArrayInputStream(documentXml.toByteArray(Charsets.UTF_8)))
    assertEquals("document", dom.documentElement.localName)

    // 2. Prueba adversaria hOCR: cero doble-decodificación y soporte de entidades numéricas
    val hocr =
      """
      <div class='ocr_page'>
        <span class='ocrx_word' title='bbox 10 20 110 60'>&amp;lt;script&amp;gt;</span>
        <span class='ocrx_word' title='bbox 120 20 220 60'>O&#39;Connor&#x21;</span>
      </div>
      """.trimIndent()
    val words = HocrWordParser.parseHocrWords(hocr, imageWidthPx = 1000, imageHeightPx = 1000)
    assertEquals(2, words.size)
    assertEquals("No debe decodificar dos veces &amp;lt; en <", "&lt;script&gt;", words[0].text)
    assertEquals("Debe decodificar entidades numéricas decimales y hexadecimales", "O'Connor!", words[1].text)
  }

  @Test
  fun h05_eliminacionYMovimientoEnColaSeSerializanSinPerderEstadoYPurganCacheCompartida() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    File(ctx.filesDir, "trash").deleteRecursively()
    SharedPdfCacheHelper.purgeAllSharedCopies(ctx)

    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine, shareUriResolver = { Uri.fromFile(it) })
    val pdfBytes = engine.buildBlankA4Pdf().getOrThrow()
    val doc1 = repo.savePdfAtomic("Serializado_1", pdfBytes).getOrThrow()
    val doc2 = repo.savePdfAtomic("Serializado_2", pdfBytes).getOrThrow()
    val staged = SharedPdfCacheHelper.stagePdfForSharing(ctx, File(doc1.filePath), doc1.displayName)
    assertTrue(staged.exists())

    val vm = NextScanViewModel(engine, repo, MemoryGuard.evaluateProfile(ctx))
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    vm.performLibraryAction(LibraryAction.MoveToFolder(doc2, "Trabajo"))
    vm.deleteDocument(doc1)

    val deadline = System.currentTimeMillis() + 5_000L
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      val s = vm.uiState.value
      val movedOk = s.documents.any { it.id == doc2.id && it.folder == "Trabajo" }
      val deletedOk = s.documents.none { it.id == doc1.id } && s.trashedDocuments.any { it.originalFileName == doc1.id }
      if (!s.isBusy && movedOk && deletedOk) break
      Thread.sleep(30)
    }

    val finalState = vm.uiState.value
    assertFalse("El ViewModel debe volver a reposo tras drenar la cola serializada", finalState.isBusy)
    assertTrue("El segundo documento debe conservar su nueva carpeta Trabajo", finalState.documents.any { it.id == doc2.id && it.folder == "Trabajo" })
    assertTrue("El primer documento debe haber pasado a la papelera", finalState.trashedDocuments.any { it.originalFileName == doc1.id })
    assertFalse("Enviar a papelera debe purgar copias residuales en cacheDir/shared_docs", staged.exists())
  }

  @Test
  fun h06_escanerStreamingDetectaOpenActionConReferenciaIndirectaAUri() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val tmpPdf = File(ctx.cacheDir, "streaming_indirect_uri_test.pdf")
    try {
      // Simula PDF con /OpenAction 9 0 R y objeto 9 posterior que dispara /URI
      val pdfText =
        """
        %PDF-1.7
        1 0 obj << /Type /Catalog /Pages 2 0 R /OpenAction 9 0 R >> endobj
        2 0 obj << /Type /Pages /Kids [] /Count 0 >> endobj
        9 0 obj << /Type /Action /S /URI /URI (https://phishing.ejemplo/payload) >> endobj
        %%EOF
        """.trimIndent()
      tmpPdf.writeText(pdfText, Charsets.ISO_8859_1)

      val scan = PdfDictionaryTokenScanner.scanFileStreaming(tmpPdf, maxFileBytes = 10L * 1024L * 1024L).getOrThrow()
      assertTrue("El escáner streaming debe detectar auto-URI por referencia indirecta", scan.hasAutoTriggeredUri)
      assertTrue("Debe registrar el token URI", "URI" in scan.tokens)
      assertTrue("Debe registrar el token OpenAction", "OpenAction" in scan.tokens)
    } finally {
      tmpPdf.delete()
    }
  }

  @Test
  fun h07_verificadorActualizacionesRechazaJsonSinAuthorOLoginVacioFailClosed() {
    val noAuthorJson =
      """
      {
        "tag_name": "v2.4.0",
        "draft": false,
        "prerelease": false,
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v2.4.0",
        "name": "NextScan v2.4.0",
        "body": "Notas"
      }
      """.trimIndent()
    val resNoAuthor = SecureAppUpdateChecker.parseLatestReleaseResponse("2.3.4", noAuthorJson)
    assertTrue("JSON sin objeto author debe rechazarse (fail-closed)", resNoAuthor is AppUpdateCheckResult.Error)

    val emptyLoginJson =
      """
      {
        "tag_name": "v2.4.0",
        "draft": false,
        "prerelease": false,
        "author": { "login": "   " },
        "html_url": "https://github.com/sthanfv/NextScan/releases/tag/v2.4.0",
        "name": "NextScan v2.4.0"
      }
      """.trimIndent()
    val resEmptyLogin = SecureAppUpdateChecker.parseLatestReleaseResponse("2.3.4", emptyLoginJson)
    assertTrue("JSON con author.login vacío debe rechazarse (fail-closed)", resEmptyLogin is AppUpdateCheckResult.Error)
  }

  @Test
  fun h08_cacheCompartidaUsaNombresUnicosYPurgeAllEliminaCopiasResiduales() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    SharedPdfCacheHelper.purgeAllSharedCopies(ctx)
    val source = File(ctx.cacheDir, "fuente_prueba_h08.pdf").apply { writeBytes("%PDF-1.4\n%%EOF\n".toByteArray()) }
    try {
      val copy1 = SharedPdfCacheHelper.stagePdfForSharing(ctx, source, "Contrato Confidencial")
      val copy2 = SharedPdfCacheHelper.stagePdfForSharing(ctx, source, "Contrato Confidencial")
      assertTrue(copy1.exists() && copy2.exists())
      assertNotEquals("Cada staging debe usar sufijo único para evitar colisiones/sobrescritura", copy1.name, copy2.name)

      val purged = SharedPdfCacheHelper.purgeAllSharedCopies(ctx)
      assertTrue("purgeAllSharedCopies debe eliminar al menos las 2 copias creadas", purged >= 2)
      assertFalse(copy1.exists())
      assertFalse(copy2.exists())
    } finally {
      source.delete()
    }
  }

  @Test
  fun h09_renameDialogLimitaA72CaracteresYBloqueaDobleClicEIncomingIntentValidaMime() {
    // 1. RenameDocumentDialog: límite de 72 chars + protección anti-doble clic
    val doc = PdfDocumentEntry("doc.pdf", "", "/tmp/doc.pdf", 1, 512L, 1L)
    val confirmedNames = ArrayList<String>()
    composeRule.setContent {
      NextScanTheme(darkTheme = false, dynamicColor = false) {
        RenameDocumentDialog(
          document = doc,
          onDismiss = {},
          onConfirm = { confirmedNames.add(it) },
        )
      }
    }

    val longName = "A".repeat(120)
    composeRule.onNodeWithTag("input_renombrar_doc").performTextInput(longName)
    composeRule.onNodeWithTag("btn_confirmar_renombrar").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_confirmar_renombrar").assertIsNotEnabled()
    assertEquals("Debe emitir una única confirmación", 1, confirmedNames.size)
    assertEquals("El nombre debe truncarse exactamente a 72 caracteres", 72, confirmedNames.first().length)

    // 2. IncomingIntentParser: no clasifica ACTION_VIEW text/html como PDF y no borra action si es rechazado
    val htmlIntent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://ejemplo/page.html"), "text/html")
    val parsedHtml = IncomingIntentParser.parse(htmlIntent)
    assertNull("ACTION_VIEW con MIME text/html no debe clasificarse como PDF", parsedHtml)
    assertEquals("No debe mutar intent.action si la carga fue rechazada", Intent.ACTION_VIEW, htmlIntent.action)
  }
}
