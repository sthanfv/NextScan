package com.nextscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.PdfCompareEngine
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceEngine
import com.nextscan.app.data.pdf.PdfLayoutAndPrintEngine
import com.nextscan.app.data.pdf.PdfRepairEngine
import com.nextscan.app.data.pdf.PdfSmartSplitAndMergeEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.PdfImpositionMode
import com.nextscan.app.domain.model.PdfPageDiffStatus
import com.nextscan.app.domain.model.PdfStandardPageSize
import com.nextscan.app.ui.viewmodel.PdfPhase2ToolkitController
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
 * Suite unitaria, de seguridad e integración para los motores de la Fase 2:
 * - Reparación forense de PDFs truncados (`PdfRepairEngine`).
 * - Comparación página por página textual y estructural (`PdfCompareEngine`).
 * - División inteligente (peso, cada N, pares/impares) y unión con `/Outlines` compatible con Fase 1.
 * - Aplanado (`flatten`), escala de grises, normalización A4/Carta e imposición N-Up / Booklet.
 * - Persistencia real en bóveda mediante `PdfPhase2ToolkitController`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanPhase2ToolkitEngineTest {

  private lateinit var context: Context
  private lateinit var engine: AndroidLocalFallbackEngine
  private lateinit var vaultRepo: DocumentVaultRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "documents").deleteRecursively()
    context.cacheDir.listFiles()?.filter { it.name.startsWith("phase2_render_") }?.forEach { it.delete() }
    engine = AndroidLocalFallbackEngine(context.cacheDir)
    vaultRepo = DocumentVaultRepository(context, engine)
  }

  @Test
  fun `PdfRepairEngine recupera PDF con basura inicial sin xref sin EOF sin Catalog ni Pages`() {
    val broken =
      (
        "BASURA_CORRUPTA_12345\n" +
          "%PDF-1.4\n" +
          "3 0 obj\n<< /Type /Page /MediaBox [0 0 595 842] /Contents 4 0 R >>\nendobj\n" +
          "4 0 obj\n<< /Length 28 >>\nstream\nBT /F1 12 Tf (Hola) Tj ET\nendstream\nendobj\n" +
          "5 0 obj\n<< /Type /Page /MediaBox [0 0 595 842] >>\nendobj\n"
        ).toByteArray(Charsets.ISO_8859_1)

    val report = PdfRepairEngine.repairPdfBytes(broken).getOrThrow()
    assertEquals(2, report.recoveredPages)
    assertTrue(report.recoveredObjects >= 4)
    assertTrue(report.issuesFixed.any { it.contains("basura", ignoreCase = true) || it.contains("corruptos", ignoreCase = true) })
    assertTrue(report.issuesFixed.any { it.contains("xref", ignoreCase = true) })
    assertTrue(report.issuesFixed.any { it.contains("EOF", ignoreCase = true) })
    assertTrue(report.issuesFixed.any { it.contains("/Pages", ignoreCase = true) })
    assertTrue(report.issuesFixed.any { it.contains("/Catalog", ignoreCase = true) })

    val validation = DocumentSecurityValidator.validatePdfBytes(report.repairedBytes)
    assertTrue("El PDF reparado debe pasar la validación de seguridad", validation.isSuccess)
    val analyzed = PdfDocumentIntelligenceEngine.analyzeBytes(report.repairedBytes)
    assertEquals(2, analyzed.pageCount)
  }

  @Test
  fun `PdfRepairEngine rechaza entradas vacias o sin paginas recuperables`() {
    assertTrue(PdfRepairEngine.repairPdfBytes(ByteArray(0)).isFailure)
    val noPages = "%PDF-1.4\n1 0 obj\n<< /Type /Info >>\nendobj\n".toByteArray(Charsets.ISO_8859_1)
    assertTrue(PdfRepairEngine.repairPdfBytes(noPages).isFailure)
  }

  @Test
  fun `PdfCompareEngine detecta identicas modificadas y paginas exclusivas de cada PDF`() {
    val pdfA = buildTextPdf(listOf("Contrato 2027\nClausula uno", "Anexo firme\nTotal 100"))
    val pdfB = buildTextPdf(listOf("Contrato 2027\nClausula uno", "Anexo firme\nTotal 250", "Adenda extra"))

    val identicalReport = PdfCompareEngine.compareBytes(pdfA, "A", pdfA, "A copia")
    assertEquals(2, identicalReport.identicalCount)
    assertEquals(0, identicalReport.changedCount)

    val diffReport = PdfCompareEngine.compareBytes(pdfA, "Version 1", pdfB, "Version 2")
    assertEquals(1, diffReport.identicalCount)
    assertEquals(1, diffReport.modifiedCount)
    assertEquals(1, diffReport.onlyInSecondCount)
    assertEquals(PdfPageDiffStatus.IDENTICAL, diffReport.pages[0].status)
    assertEquals(PdfPageDiffStatus.MODIFIED, diffReport.pages[1].status)
    assertTrue(diffReport.pages[1].removedLines.any { it.contains("Total 100") })
    assertTrue(diffReport.pages[1].addedLines.any { it.contains("Total 250") })
    assertEquals(PdfPageDiffStatus.ONLY_IN_SECOND, diffReport.pages[2].status)

    val reverseReport = PdfCompareEngine.compareBytes(pdfB, "Version 2", pdfA, "Version 1")
    assertEquals(1, reverseReport.onlyInFirstCount)
    assertEquals(PdfPageDiffStatus.ONLY_IN_FIRST, reverseReport.pages[2].status)
  }

  @Test
  fun `PdfSmartSplitAndMergeEngine divide cada N pares impares y por peso maximo`() {
    val fivePages = buildTextPdf(List(5) { idx -> "Pagina ${idx + 1}\n" + "Texto de relleno seguro. ".repeat(120) })

    val chunks = PdfSmartSplitAndMergeEngine.splitEveryNPages(engine, fivePages, 5, 2).getOrThrow()
    assertEquals(3, chunks.size)
    assertEquals(2, chunks[0].pageCount)
    assertEquals(2, chunks[1].pageCount)
    assertEquals(1, chunks[2].pageCount)
    assertTrue(chunks.all { DocumentSecurityValidator.validatePdfBytes(it.pdfBytes).isSuccess })

    val oddEven = PdfSmartSplitAndMergeEngine.splitOddEven(engine, fivePages, 5).getOrThrow()
    assertEquals(2, oddEven.size)
    assertEquals(3, oddEven[0].pageCount)
    assertEquals(2, oddEven[1].pageCount)
    assertEquals("impares", oddEven[0].suffix)
    assertEquals("pares", oddEven[1].suffix)

    val smallBudget = PdfSmartSplitAndMergeEngine.splitByMaxSizeBytes(engine, fivePages, 5, 1024L).getOrThrow()
    assertEquals(5, smallBudget.size)
    assertTrue("Si una hoja supera el límite debe marcarse exceedsTargetSize", smallBudget.any { it.exceedsTargetSize })

    val largeBudget = PdfSmartSplitAndMergeEngine.splitByMaxSizeBytes(engine, fivePages, 5, 2L * 1024L * 1024L).getOrThrow()
    assertEquals(1, largeBudget.size)
    assertFalse(largeBudget.first().exceedsTargetSize)
  }

  @Test
  fun `mergeWithOutlines genera Tabla de Contenidos legible por Fase 1 PdfDocumentIntelligenceEngine`() {
    val doc1 = buildTextPdf(listOf("Portada capitulo uno", "Desarrollo uno"))
    val doc2 = buildTextPdf(listOf("Anexo legal"))
    val doc3 = buildTextPdf(listOf("Resumen ejecutivo", "Conclusiones"))

    val merged =
      PdfSmartSplitAndMergeEngine.mergeWithOutlines(
        engine = engine,
        documents = listOf("Contrato_Base.pdf" to doc1, "Anexo_Legal" to doc2, "Resumen" to doc3),
      ).getOrThrow()

    assertTrue(DocumentSecurityValidator.validatePdfBytes(merged).isSuccess)
    val intelligence = PdfDocumentIntelligenceEngine.analyzeBytes(merged)
    assertEquals(5, intelligence.pageCount)
    assertEquals(3, intelligence.outlines.size)
    assertEquals("Contrato_Base", intelligence.outlines[0].title)
    assertEquals(0, intelligence.outlines[0].page0Based)
    assertEquals("Anexo_Legal", intelligence.outlines[1].title)
    assertEquals(2, intelligence.outlines[1].page0Based)
    assertEquals("Resumen", intelligence.outlines[2].title)
    assertEquals(3, intelligence.outlines[2].page0Based)
  }

  @Test
  fun `computeBookletSpreadOrder calcula pliegos exactos para grapado central`() {
    val four = PdfLayoutAndPrintEngine.computeBookletSpreadOrder(4)
    assertEquals(listOf(3 to 0, 1 to 2), four)

    val five = PdfLayoutAndPrintEngine.computeBookletSpreadOrder(5)
    assertEquals(4, five.size)
    assertEquals(null to 0, five[0])
    assertEquals(1 to null, five[1])
    assertEquals(null to 2, five[2])
    assertEquals(3 to 4, five[3])

    val eight = PdfLayoutAndPrintEngine.computeBookletSpreadOrder(8)
    assertEquals(listOf(7 to 0, 1 to 6, 5 to 2, 3 to 4), eight)
  }

  @Test
  fun `PdfLayoutAndPrintEngine aplana elimina scripts convierte a grises normaliza e impone`() {
    val interactive = buildInteractiveColorPdf()

    val flattened = PdfLayoutAndPrintEngine.flattenPdf(context.cacheDir, interactive).getOrThrow()
    val flatStr = String(flattened, Charsets.ISO_8859_1)
    assertFalse(flatStr.contains("/AcroForm"))
    assertFalse(flatStr.contains("/Annots"))
    assertFalse(flatStr.contains("/JavaScript"))
    assertTrue(DocumentSecurityValidator.validatePdfBytes(flattened).isSuccess)

    val gray = PdfLayoutAndPrintEngine.convertToGrayscale(context.cacheDir, interactive).getOrThrow()
    val grayStr = String(gray, Charsets.ISO_8859_1)
    assertFalse(grayStr.contains("1 0 0 rg"))
    assertFalse(grayStr.contains("0 0 1 RG"))
    assertTrue(grayStr.contains("0.299 g"))
    assertTrue(grayStr.contains("0.114 G"))

    val normalized = PdfLayoutAndPrintEngine.normalizePageSizes(context.cacheDir, interactive, PdfStandardPageSize.LETTER).getOrThrow()
    assertTrue(String(normalized, Charsets.ISO_8859_1).contains("/MediaBox [0 0 612 792]"))

    val fivePages = buildTextPdf(List(5) { "Hoja ${it + 1}" })
    val nUp2 = PdfLayoutAndPrintEngine.imposeForPrint(context.cacheDir, fivePages, PdfImpositionMode.N_UP_2, PdfStandardPageSize.A4).getOrThrow()
    assertEquals(3, PdfDocumentIntelligenceEngine.analyzeBytes(nUp2).pageCount)
    val nUp4 = PdfLayoutAndPrintEngine.imposeForPrint(context.cacheDir, fivePages, PdfImpositionMode.N_UP_4, PdfStandardPageSize.A4).getOrThrow()
    assertEquals(2, PdfDocumentIntelligenceEngine.analyzeBytes(nUp4).pageCount)
    val booklet = PdfLayoutAndPrintEngine.imposeForPrint(context.cacheDir, fivePages, PdfImpositionMode.BOOKLET, PdfStandardPageSize.A4).getOrThrow()
    assertEquals(4, PdfDocumentIntelligenceEngine.analyzeBytes(booklet).pageCount)
  }

  @Test
  fun `PdfPhase2ToolkitController persiste resultados en boveda y expone informe de comparacion`() = runBlocking {
    val docA = vaultRepo.savePdfAtomic("Informe_v1", buildTextPdf(listOf("Ingreso 100", "Nota A"), ), initialFolder = "Trabajo").getOrThrow()
    val docB = vaultRepo.savePdfAtomic("Informe_v2", buildTextPdf(listOf("Ingreso 180", "Nota A"), ), initialFolder = "Trabajo").getOrThrow()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val notices = mutableListOf<Pair<String, Boolean>>()
    var vaultReloads = 0
    try {
      val controller =
        PdfPhase2ToolkitController(
          scope = scope,
          engine = engine,
          repository = vaultRepo,
          cacheDir = context.cacheDir,
          scheduler = null,
          isLowRamTier = false,
          onVaultChanged = { vaultReloads++ },
          onNotice = { msg, err -> notices += msg to err },
          onBusyChanged = { _, _ -> },
        )

      controller.openCompare(docA)
      assertTrue(controller.state.value.showCompareDialog)
      controller.runComparison(docA, docB)
      val report = waitUntil { controller.state.value.comparisonReport }
      assertEquals(1, report?.modifiedCount)

      controller.mergeWithOutlines(listOf(docA, docB))
      waitUntil { vaultRepo.listSavedDocuments().firstOrNull { it.displayName.startsWith("Unido_Indice_") } }
      val mergedEntry = vaultRepo.listSavedDocuments().first { it.displayName.startsWith("Unido_Indice_") }
      assertEquals("Trabajo", mergedEntry.folder)
      val outlines = PdfDocumentIntelligenceEngine.analyzeBytes(File(mergedEntry.filePath).readBytes()).outlines
      assertEquals(2, outlines.size)
      assertTrue(vaultReloads >= 1)
      assertTrue(notices.any { !it.second && it.first.contains("Tabla de Contenidos") })
    } finally {
      scope.cancel()
    }
  }

  private suspend fun <T> waitUntil(timeoutMs: Long = 3_000L, probe: suspend () -> T?): T? {
    val start = System.currentTimeMillis()
    while (System.currentTimeMillis() - start < timeoutMs) {
      probe()?.let { return it }
      kotlinx.coroutines.delay(25L)
    }
    return probe()
  }

  private fun buildTextPdf(pagesLines: List<String>): ByteArray {
    val out = ByteArrayOutputStream()
    fun write(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
    val objects = mutableListOf<String>()
    val pageIds = mutableListOf<Int>()
    objects += "<< /Type /Catalog /Pages 2 0 R >>"
    objects += "" // marcador de /Pages
    objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
    for (pageText in pagesLines) {
      val pageId = objects.size + 1
      val contentId = pageId + 1
      pageIds += pageId
      val streamBody =
        buildString {
          append("BT /F1 12 Tf 40 760 Td 16 TL ")
          pageText.split('\n').forEach { line ->
            val safe = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
            append("($safe) Tj T* ")
          }
          append("ET")
        }
      objects += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents $contentId 0 R >>"
      objects += "<< /Length ${streamBody.length} >>\nstream\n$streamBody\nendstream"
    }
    val kids = pageIds.joinToString(" ") { "$it 0 R" }
    objects[1] = "<< /Type /Pages /Kids [$kids] /Count ${pageIds.size} >>"
    return serializePdfObjects(objects, out, ::write)
  }

  private fun buildInteractiveColorPdf(): ByteArray {
    val streamBody = "1 0 0 rg 0 0 1 RG 10 10 100 50 re f BT /F1 12 Tf (Color) Tj ET"
    val objects =
      listOf(
        "<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [] >> /JavaScript << /Names [] >> >>",
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 500] /Annots [5 0 R] /Contents 4 0 R >>",
        "<< /Length ${streamBody.length} >>\nstream\n$streamBody\nendstream",
        "<< /Type /Annot /Subtype /Text /Rect [10 10 30 30] /Contents (Nota editable) >>",
      )
    return serializePdfObjects(objects, ByteArrayOutputStream()) { }
  }

  private fun serializePdfObjects(objects: List<String>, target: ByteArrayOutputStream, @Suppress("UNUSED_PARAMETER") unused: (String) -> Unit): ByteArray {
    target.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
    val offsets = IntArray(objects.size + 1)
    objects.forEachIndexed { idx, body ->
      val id = idx + 1
      offsets[id] = target.size()
      target.write("$id 0 obj\n$body\nendobj\n".toByteArray(Charsets.ISO_8859_1))
    }
    val xrefOffset = target.size()
    target.write("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
    for (id in 1..objects.size) {
      target.write(String.format(Locale.US, "%010d 00000 n \n", offsets[id]).toByteArray(Charsets.ISO_8859_1))
    }
    target.write("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
    return target.toByteArray()
  }
}
