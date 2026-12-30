package com.nextscan.app

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.export.ExportConversionFormat
import com.nextscan.app.data.export.OoxmlPackageWriters
import com.nextscan.app.data.export.PdfUniversalConverter
import com.nextscan.app.data.export.PptxSlideAsset
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.ui.components.DirectPageStudioDialog
import com.nextscan.app.ui.components.SaveOrExportDraftBottomSheet
import com.nextscan.app.ui.components.UniversalConverterBottomSheet
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite integral de pruebas reales `v1.12.0` (`Compilación 17`):
 * 1. Resiliencia de red en `SecureGoogleFontGateway`: reintentos exponenciales acotados ante
 *    microcortes transitorios y traducción 100 % al español (cero inglés ante fallos DNS/MIUI).
 * 2. Sesión de Borrador Vivo (`EditorWorkingDraftManager` + `NextScanViewModel`): cero copias
 *    duplicadas en biblioteca durante múltiples ediciones, Deshacer binario real, recuperación ante
 *    cierre inesperado y guardado reemplazando el original con respaldo en Papelera.
 * 3. Convertidor Universal 100 % Local: `.docx` OOXML con fuentes y tildes reales, `.md` por páginas
 *    y paquete `.pptx` panorámico completo (maestro, diseño, tema y diapositivas).
 * 4. Interfaz Material 3 en `360 dp`: diagnóstico automático de fuente/tamaño al abrir la hoja,
 *    panel `Estilo` sin recortes, burbuja de texto bajo demanda y hojas de guardado/conversión.
 *
 * Nota: Robolectric no implementa `PdfDocument`/`PdfRenderer` nativos, por eso se usa el mismo motor
 * simulado `%PAGES:N` de las suites E2E existentes (el motor Rust real se prueba con `cargo test`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanProStudioAndConverterV112Test {

  @get:Rule
  val composeRule = createComposeRule()

  private fun fakePdf(pages: Int): ByteArray = "%PDF-1.4\n%PAGES:$pages\n%%EOF".toByteArray()

  /** Motor simulado determinista que modela páginas reales vía marcador `%PAGES:N`. */
  private fun pageMarkerEngine(lines: List<DetectedPdfTextLine> = emptyList()): NativeScanEngine =
    object : NativeScanEngine by NextScanNativeBridge {
      override fun inspectPdfPageCount(pdfBytes: ByteArray): Result<Int> {
        val match = Regex("%PAGES:(\\d+)").find(String(pdfBytes))
        return match?.let { Result.success(it.groupValues[1].toInt()) }
          ?: Result.failure(IllegalArgumentException("PDF inválido"))
      }

      override fun mergePdfs(pdfs: List<ByteArray>): Result<ByteArray> =
        Result.success(fakePdf(pdfs.sumOf { inspectPdfPageCount(it).getOrDefault(0) }))

      override fun buildBlankA4Pdf(): Result<ByteArray> = Result.success(fakePdf(1))

      override fun reorderAndTransformPdf(pdfBytes: ByteArray, pages: List<EditablePdfPage>): Result<ByteArray> =
        Result.success(fakePdf(pages.size))

      override fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
        Result.success(lines.map { it.copy(text = it.text.replace("{P}", page1Based.toString())) })

      override fun extractPdfPageText(pdfBytes: ByteArray, page1Based: Int): Result<String> =
        Result.success(lines.joinToString("\n") { it.text.replace("{P}", page1Based.toString()) })
    }

  private fun writeVaultPdf(ctx: Context, fileName: String, pages: Int): PdfDocumentEntry {
    val vaultDir = File(ctx.filesDir, "documents").apply { mkdirs() }
    val outFile = File(vaultDir, fileName).apply { writeBytes(fakePdf(pages)) }
    return PdfDocumentEntry(
      id = fileName, displayName = fileName.removeSuffix(".pdf"), filePath = outFile.absolutePath,
      pageCount = pages, sizeBytes = outFile.length(), updatedAtMs = System.currentTimeMillis(),
    )
  }

  private fun settleUntil(maxRounds: Int = 160, condition: () -> Boolean) {
    repeat(maxRounds) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(25)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
  }

  private fun sampleLine(text: String, family: String, cls: String, pt: Float, bold: Boolean, y: Float) =
    DetectedPdfTextLine(
      xNorm = 0.12f, yNorm = y, widthNorm = 0.70f, heightNorm = 0.025f,
      fontSizePt = pt, lineSpacingPt = pt * 1.22f, charSpacingPt = 0f, wordSpacingPt = 0f,
      colorRgb = 0x111114, fontFamily = family, familyClass = cls,
      isBold = bold, isItalic = false, text = text,
    )

  @Test
  fun pasarelaGoogleFonts_reintentaMicrocortesYTraduceFalloDnsAlEspanolSinIngles() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val catalog = PdfFontCatalogManager(ctx)
    val sampleTtf = ctx.assets.open("fonts/Tinos-Regular.ttf").use { it.readBytes() }

    // 1. Dos fallos transitorios seguidos (SocketTimeoutException) se recuperan al 3er intento
    val cssCalls = AtomicInteger(0)
    val resilientGateway =
      SecureGoogleFontGateway(catalog) { url, _, _ ->
        if (url.contains("fonts.googleapis.com")) {
          if (cssCalls.incrementAndGet() <= 2) throw SocketTimeoutException("Read timed out")
          """
          @font-face {
            font-family: 'Lora';
            font-weight: 400;
            src: url(https://fonts.gstatic.com/s/lora/v35/lora_regular.ttf) format('truetype');
          }
          """.trimIndent().toByteArray()
        } else {
          sampleTtf
        }
      }

    val downloaded = resilientGateway.downloadAndVerifyFontFamily("Lora", "serif")
    assertTrue("Debe recuperarse tras 2 microcortes transitorios: ${downloaded.exceptionOrNull()}", downloaded.isSuccess)
    assertEquals(3, cssCalls.get())

    // 2. Fallo DNS / cortafuegos Wi-Fi MIUI traduce 100 % a español claro sin cadena inglesa
    val dnsBlockedGateway =
      SecureGoogleFontGateway(catalog) { _, _, _ ->
        throw UnknownHostException("Unable to resolve host \"fonts.googleapis.com\": No address associated with hostname")
      }
    val failed = dnsBlockedGateway.downloadAndVerifyFontFamily("Open Sans", "sans")
    assertTrue(failed.isFailure)
    val msg = failed.exceptionOrNull()?.message.orEmpty()
    assertFalse("Jamás debe exponer inglés crudo al usuario: $msg", msg.contains("Unable to resolve host", ignoreCase = true))
    assertTrue("Debe orientar sobre Wi-Fi en español claro: $msg", msg.contains("Wi-Fi", ignoreCase = true))
  }

  @Test
  fun borradorVivo_evitaCopiasDuplicadasSoportaUndoBinarioRecuperacionYGuardadoConPapelera() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    File(ctx.filesDir, "trash").deleteRecursively()
    val engine = pageMarkerEngine()
    val repo = DocumentVaultRepository(ctx, engine)
    val sourceDoc = writeVaultPdf(ctx, "014_Fallo.pdf", pages = 1)
    val draftMgr = EditorWorkingDraftManager(ctx) { bytes -> engine.inspectPdfPageCount(bytes).getOrDefault(1) }
    val vm = NextScanViewModel(engine, repo, DevicePerformanceProfile(false, 2000, 82, false), draftManager = draftMgr)
    settleUntil { vm.uiState.value.documents.isNotEmpty() }

    vm.openInEditor(sourceDoc)
    settleUntil { vm.uiState.value.editorDocument != null }
    assertEquals(1, runBlocking { repo.listSavedDocuments() }.size)

    // Dos ediciones seguidas sobre la sesión viva (añadir 2 páginas en blanco)
    vm.performEditorTool(PdfEditorToolAction.AppendBlankPage)
    settleUntil { vm.uiState.value.editorDocument?.pageCount == 2 && !vm.uiState.value.isBusy }
    vm.performEditorTool(PdfEditorToolAction.AppendBlankPage)
    settleUntil { vm.uiState.value.editorDocument?.pageCount == 3 && !vm.uiState.value.isBusy }

    assertEquals("No debe crear archivos intermedios duplicados", 1, runBlocking { repo.listSavedDocuments() }.size)
    assertEquals(3, vm.uiState.value.editorDocument?.pageCount)
    assertTrue(vm.uiState.value.hasPendingEditorChanges)

    // Un cierre inesperado deja la sesión recuperable en disco con sus 2 pasos
    val recoverable = runBlocking { draftMgr.peekRecoverableSession() }
    assertNotNull("Debe detectar la sesión autoguardada", recoverable)
    assertEquals(2, recoverable?.editStepCount)

    // Deshacer binario real: 3 páginas -> 2 páginas
    vm.performEditorTool(PdfEditorToolAction.Undo)
    settleUntil { vm.uiState.value.editorDocument?.pageCount == 2 }
    assertEquals(2, vm.uiState.value.editorDocument?.pageCount)

    // Guardar sobre el original: 1 solo archivo de 2 páginas + versión previa en Papelera
    vm.performEditorTool(PdfEditorToolAction.CommitDraftOverwrite)
    settleUntil { vm.uiState.value.trashedDocuments.isNotEmpty() && !vm.uiState.value.isBusy }

    val finalDocs = runBlocking { repo.listSavedDocuments() }
    assertEquals(1, finalDocs.size)
    assertEquals("014_Fallo", finalDocs.first().displayName)
    assertEquals(2, finalDocs.first().pageCount)
    assertEquals("La versión previa debe quedar en Papelera 30 días", 1, vm.uiState.value.trashedDocuments.size)
    assertNull("El borrador debe limpiarse tras guardar", runBlocking { draftMgr.peekRecoverableSession() })
  }

  @Test
  fun convertidorUniversalLocal_generaDocxMarkdownYPptxValidosSinConexion() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val doc = writeVaultPdf(ctx, "Informe_Tutela.pdf", pages = 2)
    val engine =
      pageMarkerEngine(
        listOf(
          sampleLine("JUZGADO CUARTO CIVIL DE CÚCUTA - PÁG {P}", "TimesNewRoman", "serif", 14f, true, 0.10f),
          sampleLine("Acción de tutela con tildes y eñes íntegras en español.", "TimesNewRoman", "serif", 11.5f, false, 0.20f),
        ),
      )
    val converter = PdfUniversalConverter(context = ctx, nativeEngine = engine)
    val outDir =
      File(ctx.cacheDir, "conv_tests_v112").apply {
        deleteRecursively()
        mkdirs()
      }

    // 1. Word editable (.docx) con texto, tildes y fuente reales
    val docxFile = File(outDir, "salida.docx")
    val docxRes = converter.convertToFile(doc, ExportConversionFormat.WORD_DOCX, docxFile)
    assertTrue("DOCX: ${docxRes.exceptionOrNull()}", docxRes.isSuccess)
    ZipFile(docxFile).use { zip ->
      assertNotNull(zip.getEntry("[Content_Types].xml"))
      val xml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader().readText()
      assertTrue(xml.contains("JUZGADO CUARTO CIVIL DE CÚCUTA - PÁG 2"))
      assertTrue(xml.contains("tildes y eñes"))
      assertTrue(xml.contains("Times New Roman"))
    }

    // 2. Markdown estructurado por páginas
    val mdFile = File(outDir, "salida.md")
    assertTrue(converter.convertToFile(doc, ExportConversionFormat.MARKDOWN_MD, mdFile).isSuccess)
    val md = mdFile.readText()
    assertTrue(md.contains("## Página 1") && md.contains("## Página 2"))
    assertTrue(md.contains("Acción de tutela"))

    // 3. Paquete .pptx panorámico completo (el render de páginas usa PdfRenderer del dispositivo)
    val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
    val pptxBytes =
      ByteArrayOutputStream().also {
        OoxmlPackageWriters.writePptxPackage(
          it, listOf(PptxSlideAsset(jpg, 1360, 1920, "Pág. 1"), PptxSlideAsset(jpg, 1360, 1920, "Pág. 2")),
        )
      }.toByteArray()
    val names = mutableSetOf<String>()
    ZipInputStream(pptxBytes.inputStream()).use { zis ->
      while (true) {
        val e = zis.nextEntry ?: break
        names += e.name
      }
    }
    listOf(
      "[Content_Types].xml", "ppt/presentation.xml", "ppt/slideMasters/slideMaster1.xml",
      "ppt/slideLayouts/slideLayout1.xml", "ppt/theme/theme1.xml",
      "ppt/slides/slide1.xml", "ppt/slides/slide2.xml", "ppt/media/slide1.jpg",
    ).forEach { assertTrue("Falta $it en el PPTX", it in names) }
  }

  @Test
  fun estudioDirectoM3En360dp_diagnosticaFuenteAutomaticamenteAbrePanelEstiloYBurbujaSinRecortes() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val doc = writeVaultPdf(ctx, "Estudio_M3.pdf", pages = 1)
    val catalog = PdfFontCatalogManager(ctx)
    val gateway = SecureGoogleFontGateway(catalog)

    val fakeEngine: NativeScanEngine =
      object : NativeScanEngine by NextScanNativeBridge {
        override fun inspectPdfPageLayout(pdfBytes: ByteArray, page1Based: Int): Result<List<DetectedPdfTextLine>> =
          Result.success(
            listOf(
              DetectedPdfTextLine(
                xNorm = 0.12f, yNorm = 0.24f, widthNorm = 0.68f, heightNorm = 0.025f,
                fontSizePt = 12.5f, lineSpacingPt = 15.5f, charSpacingPt = 0f, wordSpacingPt = 0f,
                colorRgb = 0x111114, fontFamily = "Calibri", familyClass = "sans",
                isBold = false, isItalic = false, text = "Renglón detectado en Calibri 12.5 pt",
              ),
            ),
          )
      }
    val analyzer = PageLayoutAnalyzer(ctx, fakeEngine)
    val specs = mutableListOf<PdfRichTextBoxSpec>()
    var overwriteClicked = false
    var chosenFormat: ExportConversionFormat? = null
    var activeScreen by mutableIntStateOf(0)

    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        when (activeScreen) {
          0 ->
            DirectPageStudioDialog(
              document = doc,
              initialPage1Based = 1,
              thumbnailLoader = PdfThumbnailLoader(),
              fontCatalog = catalog,
              fontGateway = gateway,
              layoutAnalyzer = analyzer,
              onDismiss = {},
              onConfirm = { specs += it },
            )
          1 ->
            SaveOrExportDraftBottomSheet(
              documentDisplayName = "014_Fallo",
              onDismiss = {},
              onOverwriteOriginal = { overwriteClicked = true },
              onSaveAsNewCopy = {},
              onShareCurrentPdf = {},
              onOpenConverter = {},
            )
          else ->
            UniversalConverterBottomSheet(
              documentDisplayName = "014_Fallo",
              onDismiss = {},
              onSelectSafFormat = { chosenFormat = it },
              onExportGalleryPng300Dpi = {},
              onExportGalleryJpg = {},
            )
        }
      }
    }
    composeRule.waitForIdle()

    // 1. Sin tocar ningún renglón aún, el diagnóstico inteligente ya detectó y preseleccionó Calibri (Carlito) 12.5 pt
    composeRule.onNodeWithTag("banner_diagnostico_fuente").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_abrir_panel_estilo").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("sheet_estilo_tipografico").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_fuente_carlito").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_cerrar_panel_estilo").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    // 2. Verificar botón de burbuja de texto visible, seleccionar renglón detectado y aplicar
    composeRule.onNodeWithTag("btn_abrir_burbuja_texto").assertIsDisplayed()
    composeRule.onNodeWithTag("linea_detectada_0").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_aplicar_texto_pdf").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000L) { specs.isNotEmpty() }

    assertEquals(1, specs.size)
    assertEquals("Renglón detectado en Calibri 12.5 pt", specs.first().text)
    assertEquals(12.5f, specs.first().fontSizePt, 0.05f)
    assertNotNull(specs.first().customTtfBytes)

    // 3. Verificar hojas Material 3 de Guardado sin duplicados y Convertidor Universal
    activeScreen = 1
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_guardar_reemplazar_original").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue(overwriteClicked)

    activeScreen = 2
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("opcion_convertir_WORD_DOCX").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(ExportConversionFormat.WORD_DOCX, chosenFormat)
  }
}
