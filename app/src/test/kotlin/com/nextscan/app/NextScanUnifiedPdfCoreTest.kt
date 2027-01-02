package com.nextscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.LocalPdfV2Operations
import com.nextscan.app.data.pdf.PdfAcroFormEngine
import com.nextscan.app.data.pdf.PdfBlankPageInserter
import com.nextscan.app.data.pdf.PdfDocumentCoreEngine
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceEngine
import com.nextscan.app.data.pdf.PdfRepairEngine
import com.nextscan.app.data.pdf.PdfReviewAndAnnotationsEngine
import com.nextscan.app.data.pdf.PdfSmartSplitAndMergeEngine
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.OcrWordBoxSpec
import com.nextscan.app.domain.model.PdfAcroFieldType
import com.nextscan.app.domain.model.PdfAcroFieldUpdate
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.PdfReviewAnnotationSpec
import com.nextscan.app.domain.model.PdfReviewMarkupType
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas de contrato y paridad estructural tras la Fase 1 de unificación del motor PDF local
 * sobre [PdfDocumentCoreEngine] y el descompresor acotado único.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanUnifiedPdfCoreTest {

  @Test
  fun testCoreEngineHeaderFileIdAndInheritedPageBox() {
    assertFalse(PdfDocumentCoreEngine.isValidPdfHeader(ByteArray(0)))
    assertFalse(PdfDocumentCoreEngine.isValidPdfHeader("hola mundo".toByteArray()))

    val pdf =
      (
        "%PDF-1.4\n" +
          "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n" +
          "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 /MediaBox [0 0 612 792] /Rotate 90 >>\nendobj\n" +
          "3 0 obj\n<< /Type /Page /Parent 2 0 R /CropBox [10 20 310 520] >>\nendobj\n"
        ).toByteArray(Charsets.ISO_8859_1)

    assertTrue(PdfDocumentCoreEngine.isValidPdfHeader(pdf))
    val fileId = PdfDocumentCoreEngine.computePdfFileIdHex(pdf)
    assertEquals(32, fileId.length)
    assertTrue(fileId.all { it in '0'..'9' || it in 'A'..'F' })

    val doc = PdfDocumentCoreEngine.openDocumentStructure(pdf)
    assertEquals(1, doc.rootId)
    assertEquals(1, doc.orderedPages.size)
    assertEquals(3, doc.maxObjNum)

    val box = PdfDocumentCoreEngine.resolvePageBoxPt(doc.orderedPages.first().headerPart, doc.byNum)
    assertEquals(10.0, box.x0, 0.01)
    assertEquals(20.0, box.y0, 0.01)
    assertEquals(300.0, box.widthPt, 0.01)
    assertEquals(500.0, box.heightPt, 0.01)
    assertEquals(90, box.rotateDeg)
    // Con /Rotate 90 el ancho y alto visuales se intercambian correctamente
    assertEquals(500.0, box.visualWidthPt, 0.01)
    assertEquals(300.0, box.visualHeightPt, 0.01)
  }

  @Test
  fun testPatchIndirectObjectAnchoringAndCleanXrefRebuild() {
    val raw =
      "%PDF-1.4\n" +
        "11 0 obj\n<< /Type /Info /Title (Once) >>\nendobj\n" +
        "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n" +
        "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
        "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>\nendobj\n" +
        "xref\n0 1\n0000000000 65535 f \ntrailer\n<< /Size 12 /Root 1 0 R >>\nstartxref\n0\n%%EOF\n"

    val body = PdfDocumentCoreEngine.sliceBodyBeforeXref(raw.toByteArray(Charsets.ISO_8859_1))
    assertFalse(body.contains("startxref"))

    // Parchear objeto 1 nunca debe tocar el objeto 11
    val patched =
      PdfDocumentCoreEngine.patchIndirectObject(body, 1) { old ->
        old.replace(" >>", " /Lang (es) >>")
      }
    assertNotNull(patched)
    assertTrue(patched!!.contains("11 0 obj\n<< /Type /Info /Title (Once) >>\nendobj"))
    assertTrue(patched.contains("1 0 obj\n<< /Type /Catalog /Pages 2 0 R /Lang (es) >>\nendobj"))
    assertNull(PdfDocumentCoreEngine.patchIndirectObject(body, 999) { it })

    val rebuilt = PdfDocumentCoreEngine.rebuildCleanXref(patched.toByteArray(Charsets.ISO_8859_1), overrideRootId = 1)
    val rebuiltText = String(rebuilt, Charsets.ISO_8859_1)
    assertTrue(rebuiltText.contains("/ID [<"))
    assertTrue(rebuiltText.contains("%%EOF"))
    assertTrue(DocumentSecurityValidator.validatePdfBytes(rebuilt).isSuccess)
    assertEquals(PdfDocumentCoreEngine.findLastXrefTableIndex(rebuiltText), LocalPdfV2Operations.findLastXrefTableIndex(rebuiltText))
  }

  @Test
  fun testTempPdfRendererGuaranteesZeroLeakedTempFiles() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val isolatedDir = File(context.cacheDir, "unified_core_tmp_${System.nanoTime()}").apply { mkdirs() }
    try {
      val invalidResult =
        PdfDocumentCoreEngine.withTempPdfRenderer(isolatedDir, "corrupt_bytes".toByteArray(), tempPrefix = "test_bad") {
          it.pageCount
        }
      assertTrue(invalidResult.isFailure || invalidResult.getOrNull() == null)
      assertTrue("No deben quedar temporales tras fallo", isolatedDir.listFiles().orEmpty().isEmpty())

      val validPdf = LocalPdfVectorWriter.buildBlankPdf(595f, 842f, 1)
      PdfDocumentCoreEngine.withTempPdfRenderer(isolatedDir, validPdf, tempPrefix = "test_ok") { it.pageCount }
      assertTrue("No deben quedar temporales tras ejecución", isolatedDir.listFiles().orEmpty().isEmpty())
    } finally {
      isolatedDir.deleteRecursively()
    }
  }

  @Test
  fun testUnifiedEnginesEndToEndStructuralParity() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheDir = File(context.cacheDir, "unified_parity_${System.nanoTime()}").apply { mkdirs() }
    try {
      val engine = AndroidLocalFallbackEngine(cacheDir)
      val basePdf = LocalPdfVectorWriter.buildBlankPdf(612f, 792f, 2)
      assertEquals(2, engine.inspectPdfPageCount(basePdf).getOrThrow())

      // 1. Capa OCR invisible (3 Tr) vía núcleo unificado
      val withOcr =
        LocalPdfV2Operations.embedInvisibleOcrLayerOnPdf(
          pdfBytes = basePdf,
          page1Based = 1,
          words = listOf(OcrWordBoxSpec(xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.35f, heightNorm = 0.06f, text = "CONFIDENCIAL")),
        ).getOrThrow()
      assertTrue(DocumentSecurityValidator.validatePdfBytes(withOcr).isSuccess)
      assertTrue(String(withOcr, Charsets.ISO_8859_1).contains("/ID [<"))
      val ocrSnap = PdfDocumentIntelligenceEngine.analyzeBytes(withOcr)
      assertTrue(ocrSnap.textForPage(0).contains("CONFIDENCIAL"))

      // 2. Censura destructiva sobre flujo digital
      val redacted =
        LocalPdfV2Operations.redactRegionsDestructivelyOnPdf(
          cacheDir = cacheDir,
          pdfBytes = withOcr,
          page1Based = 1,
          rects = listOf(PdfRedactionRect(0.05f, 0.05f, 0.55f, 0.18f)),
        ).getOrThrow()
      assertTrue(DocumentSecurityValidator.validatePdfBytes(redacted).isSuccess)
      assertFalse(PdfDocumentIntelligenceEngine.analyzeBytes(redacted).textForPage(0).contains("CONFIDENCIAL"))

      // 3. Inyección de /Outlines (Tabla de Contenidos)
      val withOutlines =
        PdfSmartSplitAndMergeEngine.injectOutlinesIntoPdf(
          basePdf,
          listOf("Portada" to 0, "Anexos" to 1),
        )
      assertTrue(DocumentSecurityValidator.validatePdfBytes(withOutlines).isSuccess)
      val outlineSnap = PdfDocumentIntelligenceEngine.analyzeBytes(withOutlines)
      assertEquals(2, outlineSnap.outlines.size)
      assertEquals("Portada", outlineSnap.outlines[0].title)
      assertEquals(1, outlineSnap.outlines[1].page0Based)

      // 4. Anotación de revisión (/Text nota adhesiva)
      val annotated =
        PdfReviewAndAnnotationsEngine.applyReviewAnnotation(
          basePdf,
          PdfReviewAnnotationSpec(
            page1Based = 1,
            type = PdfReviewMarkupType.STICKY_NOTE,
            xNorm = 0.2f,
            yNorm = 0.2f,
            noteText = "Revisar firma",
          ),
        ).getOrThrow()
      assertTrue(DocumentSecurityValidator.validatePdfBytes(annotated).isSuccess)
      assertTrue(String(annotated, Charsets.ISO_8859_1).contains("/Subtype /Text"))

      // 5. Formulario AcroForm rellenado con /NeedAppearances true
      val acroPdf =
        PdfDocumentCoreEngine.rebuildCleanXref(
          (
            "%PDF-1.4\n" +
              "1 0 obj\n<< /Type /Catalog /Pages 2 0 R /AcroForm 4 0 R >>\nendobj\n" +
              "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
              "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Annots [5 0 R] >>\nendobj\n" +
              "4 0 obj\n<< /Fields [5 0 R] >>\nendobj\n" +
              "5 0 obj\n<< /Type /Annot /Subtype /Widget /FT /Tx /T (nombre) /V () >>\nendobj\n"
            ).toByteArray(Charsets.ISO_8859_1),
          overrideRootId = 1,
        )
      val fields = PdfAcroFormEngine.inspectFormFields(acroPdf)
      assertEquals(1, fields.size)
      val filled =
        PdfAcroFormEngine.fillFormFields(
          acroPdf,
          listOf(PdfAcroFieldUpdate(objNum = 5, type = PdfAcroFieldType.TEXT, textValue = "Ana Perez")),
        ).getOrThrow()
      assertTrue(DocumentSecurityValidator.validatePdfBytes(filled).isSuccess)
      assertEquals("Ana Perez", PdfAcroFormEngine.inspectFormFields(filled).first().textValue)
      assertTrue(String(filled, Charsets.ISO_8859_1).contains("/NeedAppearances true"))

      // 6. Inserción de página en blanco heredando tamaño Carta + reparación forense
      val withBlank =
        PdfBlankPageInserter.insertAt(engine, basePdf, 2, BlankPageInsertPosition.AFTER_CURRENT, 1).getOrThrow()
      assertEquals(3, engine.inspectPdfPageCount(withBlank).getOrThrow())
      val (wPt, hPt) = PdfBlankPageInserter.extractReferencePageSizePt(withBlank, 2)
      assertEquals(612f, wPt, 1f)
      assertEquals(792f, hPt, 1f)

      val truncated = String(basePdf, Charsets.ISO_8859_1).substringBefore("xref").toByteArray(Charsets.ISO_8859_1)
      val repaired = PdfRepairEngine.repairPdfBytes(truncated).getOrThrow()
      assertEquals(2, repaired.recoveredPages)
      assertTrue(DocumentSecurityValidator.validatePdfBytes(repaired.repairedBytes).isSuccess)
    } finally {
      cacheDir.deleteRecursively()
    }
  }
}
