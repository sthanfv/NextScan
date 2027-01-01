package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.PdfAcroFormEngine
import com.nextscan.app.data.pdf.PdfReviewAndAnnotationsEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.FrequentProfileStore
import com.nextscan.app.data.storage.StampLibraryStore
import com.nextscan.app.domain.model.FrequentUserProfile
import com.nextscan.app.domain.model.PdfAcroFieldType
import com.nextscan.app.domain.model.PdfAcroFieldUpdate
import com.nextscan.app.domain.model.PdfInkPoint
import com.nextscan.app.domain.model.PdfReviewAnnotationSpec
import com.nextscan.app.domain.model.PdfReviewMarkupType
import com.nextscan.app.domain.model.SavedStampAsset
import com.nextscan.app.ui.viewmodel.PdfPhase3Controller
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite unitaria, de seguridad e integración para la **Fase 3**:
 * - Anotaciones estándar ISO 32000-1 (`/Underline`, `/StrikeOut`, `/Text` y `/Ink`).
 * - Extracción masiva de imágenes incrustadas (`/Subtype /Image`) y exportación `.zip`.
 * - Formularios `AcroForm` (`/Tx`, `/Btn`, `/Ch`), `/NeedAppearances true` y autorrelleno seguro.
 * - `FrequentProfileStore` (sanitización BiDi/control) y `StampLibraryStore` (umbral y sandbox).
 * - Flujo completo de `PdfPhase3Controller` persistiendo resultados en bóveda.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanPhase3EngineTest {

  private lateinit var context: Context
  private lateinit var engine: AndroidLocalFallbackEngine
  private lateinit var vaultRepo: DocumentVaultRepository
  private lateinit var profileStore: FrequentProfileStore
  private lateinit var stampStore: StampLibraryStore

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "documents").deleteRecursively()
    File(context.filesDir, "stamps").deleteRecursively()
    File(context.filesDir, "frequent_profile.json").delete()
    File(context.cacheDir, "extracted_images").deleteRecursively()
    engine = AndroidLocalFallbackEngine(context.cacheDir)
    vaultRepo = DocumentVaultRepository(context, engine)
    profileStore = FrequentProfileStore(context)
    stampStore = StampLibraryStore(context)
  }

  @Test
  fun `PdfReviewAndAnnotationsEngine inyecta subrayado tachado nota adhesiva y dibujo libre Ink`() {
    val base = buildSinglePagePdfWithImage(includeImage = false)

    val underlined =
      PdfReviewAndAnnotationsEngine.applyReviewAnnotation(
        base,
        PdfReviewAnnotationSpec(PdfReviewMarkupType.UNDERLINE, 1, 0.1f, 0.2f, 0.6f, 0.03f, noteText = "Importante"),
      ).getOrThrow()
    val strike =
      PdfReviewAndAnnotationsEngine.applyReviewAnnotation(
        underlined,
        PdfReviewAnnotationSpec(PdfReviewMarkupType.STRIKEOUT, 1, 0.1f, 0.35f, 0.5f, 0.03f),
      ).getOrThrow()
    val note =
      PdfReviewAndAnnotationsEngine.applyReviewAnnotation(
        strike,
        PdfReviewAnnotationSpec(PdfReviewMarkupType.STICKY_NOTE, 1, 0.8f, 0.4f, noteText = "Revisar monto"),
      ).getOrThrow()
    val inked =
      PdfReviewAndAnnotationsEngine.applyReviewAnnotation(
        note,
        PdfReviewAnnotationSpec(
          type = PdfReviewMarkupType.FREEHAND_INK,
          page1Based = 1,
          xNorm = 0f,
          yNorm = 0f,
          inkStrokes = listOf(listOf(PdfInkPoint(0.2f, 0.5f), PdfInkPoint(0.4f, 0.55f), PdfInkPoint(0.6f, 0.52f))),
        ),
      ).getOrThrow()

    assertTrue(DocumentSecurityValidator.validatePdfBytes(inked).isSuccess)
    val text = String(inked, Charsets.ISO_8859_1)
    assertTrue(text.contains("/Subtype /Underline"))
    assertTrue(text.contains("/Subtype /StrikeOut"))
    assertTrue(text.contains("/Subtype /Text /Name /Comment"))
    assertTrue(text.contains("Revisar monto"))
    assertTrue(text.contains("/Subtype /Ink"))
    assertTrue(text.contains("/InkList"))
  }

  @Test
  fun `PdfReviewAndAnnotationsEngine extrae imagenes incrustadas y genera ZIP valido`() {
    val pdfWithImg = buildSinglePagePdfWithImage(includeImage = true)
    val extracted = PdfReviewAndAnnotationsEngine.extractAllEmbeddedImages(pdfWithImg).getOrThrow()
    assertEquals(1, extracted.size)
    assertEquals(8, extracted.first().pixelWidth)
    assertEquals(8, extracted.first().pixelHeight)
    assertEquals("png", extracted.first().extension)
    assertTrue(DocumentSecurityValidator.validateImageBytes(extracted.first().bytes).isSuccess)

    val zipBytes = PdfReviewAndAnnotationsEngine.buildImagesZipBytes(extracted).getOrThrow()
    val names = mutableListOf<String>()
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        names += entry.name
        entry = zis.nextEntry
      }
    }
    assertEquals(listOf("pagina_01_img_01.png"), names)
  }

  @Test
  fun `PdfAcroFormEngine detecta campos rellena valores y activa NeedAppearances`() {
    val formPdf = buildAcroFormPdf()
    val fields = PdfAcroFormEngine.inspectFormFields(formPdf)
    assertEquals(3, fields.size)
    assertEquals(PdfAcroFieldType.TEXT, fields[0].type)
    assertEquals(PdfAcroFieldType.CHECKBOX, fields[1].type)
    assertEquals(PdfAcroFieldType.CHOICE, fields[2].type)
    assertEquals(listOf("Básico", "Pro"), fields[2].options)

    val profile = FrequentUserProfile(fullName = "Ana Pérez", idDocument = "12345678", email = "ana@correo.com")
    assertEquals("Ana Pérez", PdfAcroFormEngine.suggestProfileValue(fields[0], profile))

    val filled =
      PdfAcroFormEngine.fillFormFields(
        formPdf,
        listOf(
          PdfAcroFieldUpdate(fields[0].objNum, PdfAcroFieldType.TEXT, textValue = "Ana Pérez"),
          PdfAcroFieldUpdate(fields[1].objNum, PdfAcroFieldType.CHECKBOX, isChecked = true),
          PdfAcroFieldUpdate(fields[2].objNum, PdfAcroFieldType.CHOICE, textValue = "Pro"),
        ),
      ).getOrThrow()

    assertTrue(DocumentSecurityValidator.validatePdfBytes(filled).isSuccess)
    val filledStr = String(filled, Charsets.ISO_8859_1)
    assertTrue(filledStr.contains("/NeedAppearances true"))
    val reRead = PdfAcroFormEngine.inspectFormFields(filled)
    assertEquals("Ana Pérez", reRead[0].textValue)
    assertTrue(reRead[1].isChecked)
    assertEquals("Pro", reRead[2].textValue)
  }

  @Test
  fun `FrequentProfileStore sanitiza caracteres de control BiDi y StampLibraryStore confina rutas`() {
    val saved =
      profileStore.save(
        FrequentUserProfile(
          fullName = "Carlos\u202E\u0007 López",
          idDocument = "99\n88",
          email = "carlos@test.com",
          requireBiometricForAutofill = true,
        ),
      ).getOrThrow()
    assertFalse(saved.fullName.contains('\u202E'))
    assertFalse(saved.idDocument.contains('\n'))
    assertEquals("Carlos López", profileStore.load().fullName)

    val samplePhoto = buildWhitePaperWithInkPng()
    val cleanPng = StampLibraryStore.extractTransparentStampPng(samplePhoto, threshold = 200, tintArgb = Color.BLUE).getOrThrow()
    assertTrue(DocumentSecurityValidator.validateImageBytes(cleanPng).isSuccess)

    val stamp = stampStore.saveStamp("Aprobado", cleanPng).getOrThrow()
    assertEquals(1, stampStore.listStamps().size)
    assertTrue(stampStore.readStampBytes(stamp).isSuccess)

    val outsideAttempt = SavedStampAsset("evil", "Evil", File(context.filesDir, "frequent_profile.json").absolutePath, 0L)
    assertTrue(stampStore.readStampBytes(outsideAttempt).isFailure)

    val remaining = stampStore.deleteStamp(stamp.id)
    assertTrue(remaining.isEmpty())
  }

  @Test
  fun `PdfPhase3Controller persiste anotaciones formulario e imagenes ZIP en la boveda`() = runBlocking {
    val formDoc = vaultRepo.savePdfAtomic("Solicitud_Form", buildAcroFormPdf()).getOrThrow()
    val imgDoc = vaultRepo.savePdfAtomic("Foto_Doc", buildSinglePagePdfWithImage(includeImage = true)).getOrThrow()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    var reloads = 0
    try {
      val controller =
        PdfPhase3Controller(
          scope = scope,
          engine = engine,
          repository = vaultRepo,
          cacheDir = context.cacheDir,
          scheduler = null,
          isLowRamTier = false,
          onVaultChanged = { reloads++ },
          onNotice = { _, _ -> },
          onBusyChanged = { _, _ -> },
        )
      controller.attachStoresForTest(profileStore, stampStore)

      controller.openAcroForm(formDoc)
      val fields = waitUntil { controller.state.value.formFields.takeIf { it.isNotEmpty() } }
      assertEquals(3, fields?.size)

      controller.saveFilledForm(formDoc, listOf(PdfAcroFieldUpdate(fields!!.first().objNum, PdfAcroFieldType.TEXT, textValue = "Lucía")))
      waitUntil { vaultRepo.listSavedDocuments().firstOrNull { it.displayName.contains("_rellenado") } }

      controller.applyReviewAnnotation(
        imgDoc,
        PdfReviewAnnotationSpec(PdfReviewMarkupType.STICKY_NOTE, 1, 0.7f, 0.3f, noteText = "Ok"),
      )
      waitUntil { vaultRepo.listSavedDocuments().firstOrNull { it.displayName.contains("_revisado") } }

      controller.extractAllImages(imgDoc)
      val zipFile = waitUntil { controller.state.value.lastExtractedZipFile }
      assertTrue(zipFile != null && zipFile.isFile && zipFile.length() > 0L)
      assertTrue(reloads >= 2)
    } finally {
      scope.cancel()
    }
  }

  private suspend fun <T> waitUntil(timeoutMs: Long = 3_000L, probe: suspend () -> T?): T? {
    val start = System.currentTimeMillis()
    while (System.currentTimeMillis() - start < timeoutMs) {
      probe()?.let { return it }
      delay(25L)
    }
    return probe()
  }

  private fun buildWhitePaperWithInkPng(): ByteArray {
    val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(Color.WHITE)
    for (x in 16..48) {
      for (y in 26..38) bmp.setPixel(x, y, Color.rgb(25, 30, 40))
    }
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().also { bmp.recycle() }
  }

  private fun buildSinglePagePdfWithImage(includeImage: Boolean): ByteArray {
    val objs = mutableListOf<Pair<String, ByteArray?>>()
    objs += "<< /Type /Catalog /Pages 2 0 R >>" to null
    objs += "<< /Type /Pages /Kids [3 0 R] /Count 1 >>" to null
    if (includeImage) {
      objs += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /XObject << /Im1 4 0 R >> >> /Contents 5 0 R >>" to null
      val rawRgb = ByteArray(8 * 8 * 3) { 0x60 }
      val deflater = Deflater()
      deflater.setInput(rawRgb)
      deflater.finish()
      val buf = ByteArray(1024)
      val len = deflater.deflate(buf)
      deflater.end()
      val compressed = buf.copyOf(len)
      val imgHeader =
        "<< /Type /XObject /Subtype /Image /Width 8 /Height 8 /ColorSpace /DeviceRGB " +
          "/BitsPerComponent 8 /Filter /FlateDecode /Length ${compressed.size} >>"
      objs += imgHeader to compressed
      val c = "q 100 0 0 100 50 50 cm /Im1 Do Q".toByteArray(Charsets.ISO_8859_1)
      objs += "<< /Length ${c.size} >>" to c
    } else {
      objs += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>" to null
      val c = "BT /F1 12 Tf (Texto base) Tj ET".toByteArray(Charsets.ISO_8859_1)
      objs += "<< /Length ${c.size} >>" to c
    }
    return serializeMixedObjects(objs)
  }

  private fun buildAcroFormPdf(): ByteArray {
    val objs =
      listOf(
        "<< /Type /Catalog /Pages 2 0 R /AcroForm 4 0 R >>" to null,
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>" to null,
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Annots [5 0 R 6 0 R 7 0 R] >>" to null,
        "<< /Fields [5 0 R 6 0 R 7 0 R] /NeedAppearances false >>" to null,
        "<< /Type /Annot /Subtype /Widget /FT /Tx /T (nombre_completo) /TU (Nombre completo) /V () /Rect [40 700 260 726] >>" to null,
        "<< /Type /Annot /Subtype /Widget /FT /Btn /T (acepta_terminos) /TU (Acepta terminos) /V /Off /AS /Off /Rect [40 650 60 670] >>" to null,
        "<< /Type /Annot /Subtype /Widget /FT /Ch /T (plan) /TU (Plan) /Opt [(B\\341sico) (Pro)] /V (B\\341sico) /Rect [40 600 200 626] >>" to null,
      )
    return serializeMixedObjects(objs)
  }

  private fun serializeMixedObjects(objs: List<Pair<String, ByteArray?>>): ByteArray {
    val out = ByteArrayOutputStream()
    out.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
    val offsets = IntArray(objs.size + 1)
    objs.forEachIndexed { i, (dict, stream) ->
      val id = i + 1
      offsets[id] = out.size()
      out.write("$id 0 obj\n$dict\n".toByteArray(Charsets.ISO_8859_1))
      if (stream != null) {
        out.write("stream\n".toByteArray(Charsets.ISO_8859_1))
        out.write(stream)
        out.write("\nendstream\n".toByteArray(Charsets.ISO_8859_1))
      }
      out.write("endobj\n".toByteArray(Charsets.ISO_8859_1))
    }
    val xref = out.size()
    out.write("xref\n0 ${objs.size + 1}\n0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
    for (id in 1..objs.size) out.write(String.format(Locale.US, "%010d 00000 n \n", offsets[id]).toByteArray(Charsets.ISO_8859_1))
    out.write("trailer\n<< /Size ${objs.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
    return out.toByteArray()
  }
}
