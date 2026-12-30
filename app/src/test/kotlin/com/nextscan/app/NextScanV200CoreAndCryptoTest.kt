package com.nextscan.app

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.AppLanguagePreferences
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.PdfSecurityClassifier
import com.nextscan.app.core.SobelEdgeDetector
import com.nextscan.app.data.export.DocxBlock
import com.nextscan.app.data.export.DocxFallbackImage
import com.nextscan.app.data.export.DocxPageContent
import com.nextscan.app.data.export.DocxTableAndImageWriter
import com.nextscan.app.data.export.OoxmlPackageWriters
import com.nextscan.app.data.export.PptxSlideAsset
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.ocr.HocrWordParser
import com.nextscan.app.data.ocr.OcrLanguageManager
import com.nextscan.app.data.pdf.LocalPdfV2Operations
import com.nextscan.app.data.pdf.PdfPasswordCryptoEngine
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.OcrWordBoxSpec
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSecurityVerdict
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias y de seguridad integral de **NextScan v2.0.0**:
 * 1. Detección de bordes Sobel + envolvente convexa sobre fondo claro y papel oscuro.
 * 2. Parseo hOCR y capa de texto invisible `3 Tr` para PDF Buscable.
 * 3. Cifrado real AES-128 (`/V 4 /R 4 /AESV2`) y descifrado con contraseña en memoria.
 * 4. Clasificador granular y Modo de Lectura Segura (`/JS`, `/AA`, `/XFA` vs `/Launch` bloqueado).
 * 5. Censura destructiva irreversible que elimina físicamente el token del flujo PDF.
 * 6. Tablas `<w:tbl>` + imagen de respaldo en `.docx` y notas del orador en `.pptx`.
 * 7. Gestor de diccionarios OCR offline `.traineddata` + preferencias bilingües.
 * 8. Enrutamiento nativo de alineación cuando `supportsNativeTextAlignment == true`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM])
class NextScanV200CoreAndCryptoTest {

  @Test
  fun sobelEdgeDetectorDetectaHojaClaraSobreEscritorioClaroYHojaOscura() {
    val w = 160
    val h = 120

    // Escenario A: hoja blanca (242) sobre escritorio beige claro (188)
    val lightOnLight = ByteArray(w * h) { 188.toByte() }
    for (y in 20..98) {
      for (x in 28..132) {
        lightOnLight[y * w + x] = 242.toByte()
      }
    }
    val quadLight = SobelEdgeDetector.detectQuadLuma(lightOnLight, w, h)
    assertNotNull("Debe detectar hoja clara sobre escritorio claro", quadLight)
    assertTrue("Esquina superior izquierda coherente", quadLight!!.topLeft.x in 0.08f..0.28f && quadLight.topLeft.y in 0.08f..0.28f)
    assertTrue("Esquina inferior derecha coherente", quadLight.bottomRight.x in 0.72f..0.94f && quadLight.bottomRight.y in 0.72f..0.94f)

    // Escenario B: documento oscuro (45) sobre mesa clara (210)
    val darkOnLight = ByteArray(w * h) { 210.toByte() }
    for (y in 18..102) {
      for (x in 24..136) {
        darkOnLight[y * w + x] = 45.toByte()
      }
    }
    val quadDark = SobelEdgeDetector.detectQuadLuma(darkOnLight, w, h)
    assertNotNull("Debe detectar hoja oscura sobre mesa clara", quadDark)
    assertTrue("Área detectada válida", quadDark!!.bottomRight.x - quadDark.topLeft.x > 0.50f)
  }

  @Test
  fun hocrParserYCapaInvisible3TrGeneranPdfBuscableValido() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fallback = AndroidLocalFallbackEngine(context.cacheDir)
    val basePdf = fallback.buildBlankA4Pdf().getOrThrow()

    val hocr =
      """
      <div class='ocr_page'>
        <span class='ocrx_word' title='bbox 100 200 280 245; x_wconf 94'>Contrato</span>
        <span class='ocrx_word' title='bbox 300 200 500 245; x_wconf 91'>Confidencial</span>
      </div>
      """.trimIndent()
    val words = HocrWordParser.parseHocrWords(hocr, imageWidthPx = 1000, imageHeightPx = 1400)
    assertEquals(2, words.size)
    assertEquals("Contrato", words[0].text)
    assertEquals("Confidencial", words[1].text)

    val searchable = LocalPdfV2Operations.embedInvisibleOcrLayerOnPdf(basePdf, page1Based = 1, words = words).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(searchable).isSuccess)
    val textLatin = String(searchable, Charsets.ISO_8859_1)
    assertTrue("Debe incrustar operador de texto invisible 3 Tr", textLatin.contains("3 Tr"))
    assertTrue("Debe contener las palabras OCR buscables", textLatin.contains("(Contrato)") && textLatin.contains("(Confidencial)"))
  }

  @Test
  fun cifradoAes128YDescifradoConClaveEnMemoriaFuncionanDeExtremoAExtremo() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fallback = AndroidLocalFallbackEngine(context.cacheDir)
    val basePdf =
      fallback.applyRichTextBoxOnPdf(
        fallback.buildBlankA4Pdf().getOrThrow(),
        PdfRichTextBoxSpec(
          page1Based = 1,
          xNorm = 0.12f,
          yNorm = 0.20f,
          widthNorm = 0.70f,
          heightNorm = 0.10f,
          fontSizePt = 12f,
          text = "Informe Financiero 2026",
        ),
      ).getOrThrow()

    val encrypted = PdfPasswordCryptoEngine.encryptPdfAes128(basePdf, "ClaveSegura2026!".toCharArray()).getOrThrow()
    val encLatin = String(encrypted, Charsets.ISO_8859_1)
    assertTrue("Debe declarar diccionario /Encrypt", encLatin.contains("/Encrypt"))
    assertTrue("Debe usar algoritmo estándar AES-128 (/AESV2)", encLatin.contains("/AESV2"))

    val verdict = PdfSecurityClassifier.classifyPdfBytes(encrypted)
    assertTrue("El clasificador debe reconocer el PDF como cifrado", verdict is PdfSecurityVerdict.EncryptedRequiresPassword)

    // Contraseña incorrecta falla limpiamente
    val wrong = PdfPasswordCryptoEngine.decryptPdfWithPassword(encrypted, "clave_erronea".toCharArray())
    assertTrue("Una contraseña incorrecta debe rechazarse", wrong.isFailure)

    // Contraseña correcta descifra a PDF válido y legible
    val unlocked = PdfPasswordCryptoEngine.decryptPdfWithPassword(encrypted, "ClaveSegura2026!".toCharArray()).getOrThrow()
    assertTrue("El PDF descifrado debe pasar validación estricta", DocumentSecurityValidator.validatePdfBytes(unlocked).isSuccess)
    assertEquals("El PDF descifrado conserva el conteo de páginas", 1, fallback.inspectPdfPageCount(unlocked).getOrThrow())
    val unlockedLatin = String(unlocked, Charsets.ISO_8859_1)
    assertFalse("El PDF descifrado ya no debe llevar /Encrypt", unlockedLatin.contains("/Encrypt"))
    assertTrue("El texto original debe recuperarse tras descifrar", unlockedLatin.contains("Informe Financiero 2026"))
  }

  @Test
  fun clasificadorYModoLecturaSeguraSaneanJsAaXfaYBloqueanLaunch() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fallback = AndroidLocalFallbackEngine(context.cacheDir)
    val base = String(fallback.buildBlankA4Pdf().getOrThrow(), Charsets.ISO_8859_1)

    // Caso 1: formulario con /JavaScript y /XFA → saneable en Modo Seguro
    val withJsAndXfa =
      base.replace("/Type /Catalog", "/Type /Catalog /JavaScript << /Names [] >> /AA << /O 1 >> /XFA (form)").toByteArray(Charsets.ISO_8859_1)
    val verdictSanitizable = PdfSecurityClassifier.classifyPdfBytes(withJsAndXfa)
    assertTrue("Debe clasificarse como saneable", verdictSanitizable is PdfSecurityVerdict.SanitizableActiveContent)
    val sanitized = fallback.sanitizeActivePdfContent(withJsAndXfa).getOrThrow()
    assertTrue("La copia saneada debe superar validación estricta", DocumentSecurityValidator.validatePdfBytes(sanitized).isSuccess)
    val cleanStr = String(sanitized, Charsets.ISO_8859_1)
    assertFalse("No debe conservar /JavaScript", cleanStr.contains("/JavaScript"))
    assertFalse("No debe conservar /XFA", cleanStr.contains("/XFA"))

    // Caso 2: PDF con /Launch malicioso → rechazado definitivamente
    val withLaunch = base.replace("/Type /Catalog", "/Type /Catalog /Launch << /F (cmd.exe) >>").toByteArray(Charsets.ISO_8859_1)
    val verdictBlocked = PdfSecurityClassifier.classifyPdfBytes(withLaunch)
    assertTrue("Un PDF con /Launch debe seguir rechazándose de plano", verdictBlocked is PdfSecurityVerdict.RejectedUnsafe)
  }

  @Test
  fun censuraIrreversibleEliminaFisicamenteTextoSensibleDelPdf() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fallback = AndroidLocalFallbackEngine(context.cacheDir)
    val pdfWithSecret =
      fallback.applyRichTextBoxOnPdf(
        fallback.buildBlankA4Pdf().getOrThrow(),
        PdfRichTextBoxSpec(
          page1Based = 1,
          xNorm = 0.12f,
          yNorm = 0.20f,
          widthNorm = 0.70f,
          heightNorm = 0.12f,
          fontSizePt = 13f,
          text = "CEDULA_SECRETA_99887766",
        ),
      ).getOrThrow()
    assertTrue(String(pdfWithSecret, Charsets.ISO_8859_1).contains("CEDULA_SECRETA_99887766"))

    val redacted =
      fallback.redactRegionsDestructivelyOnPdf(
        pdfWithSecret,
        page1Based = 1,
        rects = listOf(PdfRedactionRect(xNorm = 0.05f, yNorm = 0.14f, widthNorm = 0.90f, heightNorm = 0.24f)),
      ).getOrThrow()

    assertTrue(DocumentSecurityValidator.validatePdfBytes(redacted).isSuccess)
    val redactedStr = String(redacted, Charsets.ISO_8859_1)
    assertFalse(
      "El dato censurado NO debe existir físicamente en los bytes del PDF final",
      redactedStr.contains("CEDULA_SECRETA_99887766"),
    )
    assertTrue("Debe dibujar bloque negro opaco (0 0 0 rg)", redactedStr.contains("0 0 0 rg"))
  }

  @Test
  fun convertidorOfficeGeneraTablasWordImagenesRespaldoYNotasOradorPptx() {
    // 1) Detección de tabla y generación de <w:tbl> + imagen en .docx
    val tableLines =
      listOf(
        DetectedPdfTextLine(0.08f, 0.20f, 0.22f, 0.03f, 11f, 13f, 0f, 0f, 0x111114, "Helvetica", "sans", true, false, "Concepto"),
        DetectedPdfTextLine(0.62f, 0.20f, 0.22f, 0.03f, 11f, 13f, 0f, 0f, 0x111114, "Helvetica", "sans", true, false, "Monto"),
        DetectedPdfTextLine(0.08f, 0.25f, 0.25f, 0.03f, 11f, 13f, 0f, 0f, 0x111114, "Helvetica", "sans", false, false, "Honorarios"),
        DetectedPdfTextLine(0.62f, 0.25f, 0.20f, 0.03f, 11f, 13f, 0f, 0f, 0x111114, "Helvetica", "sans", false, false, "$1.200"),
      )
    val blocks = DocxTableAndImageWriter.groupLinesIntoDocxBlocks(tableLines)
    assertTrue("Debe detectar bloque tabular real", blocks.any { it is DocxBlock.Table })

    val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0xFF.toByte(), 0xD9.toByte())
    val docxOut = ByteArrayOutputStream()
    OoxmlPackageWriters.writeRichDocxPackage(
      docxOut,
      listOf(DocxPageContent(blocks, fallbackImage = DocxFallbackImage(fakeJpeg, 800, 1000))),
    )
    val docxEntries = unzipTextEntries(docxOut.toByteArray())
    val docXml = docxEntries["word/document.xml"].orEmpty()
    assertTrue("word/document.xml debe contener tabla nativa <w:tbl>", docXml.contains("<w:tbl>") && docXml.contains("Honorarios"))
    assertTrue("word/document.xml debe incrustar imagen de respaldo <w:drawing>", docXml.contains("<w:drawing>"))
    assertTrue("El paquete debe incluir word/media/page1.jpg", "word/media/page1.jpg" in docxEntries)

    // 2) Generación de presentación .pptx con notas del orador editables
    val pptxOut = ByteArrayOutputStream()
    OoxmlPackageWriters.writePptxPackage(
      pptxOut,
      listOf(PptxSlideAsset(fakeJpeg, 1200, 800, "Diapositiva 1", speakerNotes = "Resumen ejecutivo de la página 1.")),
    )
    val pptxEntries = unzipTextEntries(pptxOut.toByteArray())
    val notesXml = pptxEntries["ppt/notesSlides/notesSlide1.xml"].orEmpty()
    assertTrue("Debe generar ppt/notesSlides/notesSlide1.xml con notas del orador", notesXml.contains("Resumen ejecutivo de la página 1."))
  }

  @Test
  fun gestorIdiomasOcrYPreferenciaBilingueValidanEImportanConSeguridad() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = OcrLanguageManager(context)

    // Español incluido siempre está disponible y protegido contra borrado
    val initialPacks = manager.listAvailablePacks()
    assertTrue(initialPacks.any { it.code == "spa" && it.isBundled })
    assertTrue("No debe permitir eliminar el paquete incluido spa", manager.deleteImportedPack("spa").isFailure)

    // Rechaza archivo falso (HTML disfrazado de .traineddata)
    val fakeHtml = File(context.cacheDir, "eng.traineddata").apply {
      writeBytes("<html><body>malicioso</body></html>".toByteArray())
    }
    assertTrue("Debe rechazar HTML disfrazado", manager.importDictionaryFromUri(Uri.fromFile(fakeHtml)).isFailure)

    // Importa archivo binario Tessdata válido (>= 8 KB)
    val validTess = File(context.cacheDir, "eng.traineddata").apply {
      val data = ByteArray(10_240) { (it % 251).toByte() }
      data[0] = 0x10
      data[1] = 0x00
      data[2] = 0x00
      data[3] = 0x00
      writeBytes(data)
    }
    val imported = manager.importDictionaryFromUri(Uri.fromFile(validTess)).getOrThrow()
    assertEquals("eng", imported.code)
    assertTrue(manager.getActiveLanguageSpec().contains("eng"))
    assertTrue(manager.deleteImportedPack("eng").isSuccess)

    // Preferencias de idioma de la app
    AppLanguagePreferences.setLanguage(context, AppLanguageOption.ENGLISH)
    assertEquals(AppLanguageOption.ENGLISH, AppLanguagePreferences.getLanguage(context))
    assertTrue(AppLanguagePreferences.resolveIsEnglish(AppLanguageOption.ENGLISH))
    AppLanguagePreferences.setLanguage(context, AppLanguageOption.SPANISH)
    assertFalse(AppLanguagePreferences.resolveIsEnglish(AppLanguageOption.SPANISH))
  }

  @Test
  fun resilientEngineUsaNativoConAlineacionCuandoReportaSoporteV2() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fallback = AndroidLocalFallbackEngine(context.cacheDir)
    val blankPdf = fallback.buildBlankA4Pdf().getOrThrow()
    var nativeAlignedCalls = 0
    val mockV2Native =
      object : NativeScanEngine by fallback {
        override val supportsNativeTextAlignment: Boolean = true
        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          nativeAlignedCalls++
          return fallback.applyRichTextBoxOnPdf(pdfBytes, spec)
        }
      }
    val resilient = ResilientScanEngine(mockV2Native, fallback, isNativeAvailable = { true })
    val res =
      resilient.applyRichTextBoxOnPdf(
        blankPdf,
        PdfRichTextBoxSpec(
          page1Based = 1,
          xNorm = 0.10f,
          yNorm = 0.20f,
          widthNorm = 0.75f,
          heightNorm = 0.12f,
          fontSizePt = 12f,
          alignment = ComposerTextAlignment.RIGHT,
          text = "Derecha nativa v2",
        ),
      ).getOrThrow()
    assertEquals("Con soporte nativo v2.0.0 debe invocar el motor primario sin forzar desvío", 1, nativeAlignedCalls)
    assertTrue(DocumentSecurityValidator.validatePdfBytes(res).isSuccess)
  }

  private fun unzipTextEntries(zipBytes: ByteArray): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        val bytes = zis.readBytes()
        result[entry.name] = String(bytes, Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    return result
  }
}
