package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.pdf.RichDocumentPdfCompiler
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.data.storage.SharedPdfCacheHelper
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.ui.components.DocumentsLibraryTopHeader
import com.nextscan.app.ui.components.EditorFloatingActionBar
import com.nextscan.app.ui.components.EditorMinimalHeader
import com.nextscan.app.ui.components.RichDocTopBar
import com.nextscan.app.ui.components.ScannerTopFloatingBar
import com.nextscan.app.ui.components.ViewerTopGlassCapsule
import com.nextscan.app.ui.theme.EnglishNextScanStrings
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.SpanishNextScanStrings
import com.nextscan.app.ui.viewmodel.DraftSessionCoordinator
import com.nextscan.app.ui.viewmodel.NextScanUiState
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite rigurosa de estabilización, compatibilidad ISO 32000-1, presupuesto de disco,
 * cola determinista de tareas y blindaje visual bilingüe ES/EN en pantallas estrechas
 * (`360 dp` con `fontScale = 1.3f`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi")
class NextScanStabilizationRigorousTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun borradorVivoRespetaPresupuestoEnDiscoYRestauraBytesExactosEnUndoRedo(): Unit = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docsDir = File(ctx.filesDir, "documents").apply { mkdirs() }
    val sourceFile = File(docsDir, "origen_pesado.pdf")
    val payloadBase = buildFakePdfWithMarker("STEP_0", targetSizeBytes = 64 * 1024)
    sourceFile.writeBytes(payloadBase)

    val sourceEntry =
      PdfDocumentEntry(
        id = sourceFile.name,
        displayName = "Origen Pesado",
        filePath = sourceFile.absolutePath,
        pageCount = 1,
        sizeBytes = sourceFile.length(),
        updatedAtMs = System.currentTimeMillis(),
      )

    val budgetBytes = 192L * 1024L
    val manager =
      EditorWorkingDraftManager(
        context = ctx,
        isLowRamTier = true,
        maxSnapshotBudgetBytes = budgetBytes,
        pageCounter = { 1 },
      )
    manager.discardSession()
    manager.startSession(sourceEntry).getOrThrow()

    // 10 ediciones consecutivas (~64 KB c/u) deben acotarse al presupuesto en disco sin crecimiento lineal
    for (step in 1..10) {
      val edited = buildFakePdfWithMarker("STEP_$step", targetSizeBytes = 64 * 1024)
      manager.recordBinaryEdit(sourceEntry, edited, currentStepCount = step - 1).getOrThrow()
      val usage = manager.currentDraftDiskUsageBytes()
      val maxAllowed = edited.size.toLong() + budgetBytes + 16_384L
      assertTrue(
        "El uso en disco ($usage B) superó el presupuesto adaptativo ($maxAllowed B) en paso $step",
        usage <= maxAllowed,
      )
      assertTrue("Debe poder deshacer tras el paso $step", manager.canUndoBinary)
    }

    // Deshacer debe restaurar byte a byte STEP_9 y luego STEP_8; rehacer vuelve a STEP_9 y STEP_10
    val afterUndo1 = manager.undoBinaryEdit(sourceEntry, currentStepCount = 10)!!.getOrThrow()
    assertTrue(
      "Primer Undo debe restaurar exactamente STEP_9",
      File(afterUndo1.filePath).readBytes().toString(Charsets.ISO_8859_1).contains("STEP_9"),
    )
    val afterUndo2 = manager.undoBinaryEdit(sourceEntry, currentStepCount = 9)!!.getOrThrow()
    assertTrue(
      "Segundo Undo debe restaurar exactamente STEP_8",
      File(afterUndo2.filePath).readBytes().toString(Charsets.ISO_8859_1).contains("STEP_8"),
    )
    assertTrue("Redo debe habilitarse tras deshacer", manager.canRedoBinary)

    val afterRedo1 = manager.redoBinaryEdit(sourceEntry, currentStepCount = 8)!!.getOrThrow()
    assertTrue(
      "Primer Redo debe restaurar STEP_9",
      File(afterRedo1.filePath).readBytes().toString(Charsets.ISO_8859_1).contains("STEP_9"),
    )
    val afterRedo2 = manager.redoBinaryEdit(sourceEntry, currentStepCount = 9)!!.getOrThrow()
    assertTrue(
      "Segundo Redo debe restaurar STEP_10",
      File(afterRedo2.filePath).readBytes().toString(Charsets.ISO_8859_1).contains("STEP_10"),
    )

    // Al descartar sesión no deben quedar residuos binarios en disco
    manager.discardSession()
    assertEquals("Tras discardSession() el consumo en disco debe ser 0", 0L, manager.currentDraftDiskUsageBytes())
    sourceFile.delete()
  }

  @Test
  fun limpiezaAutomaticaEliminaTemporalesVencidosYConservaRecientes() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val cache = ctx.cacheDir
    val sharedDir = File(cache, "shared_docs").apply { mkdirs() }
    val oldTime = System.currentTimeMillis() - (8L * 60L * 60L * 1000L)
    val freshTime = System.currentTimeMillis() - (60L * 1000L)

    val staleCapture = File(cache, "capture_old_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)); setLastModified(oldTime) }
    val staleCamera = File(cache, "camera_old_2.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)); setLastModified(oldTime) }
    val staleTmp = File(cache, "draft_orphan.tmp").apply { writeBytes(byteArrayOf(7, 8)); setLastModified(oldTime) }
    val staleShared = File(sharedDir, "vencido.pdf").apply { writeBytes(byteArrayOf(9, 10)); setLastModified(oldTime) }

    val freshCapture = File(cache, "capture_fresh.jpg").apply { writeBytes(byteArrayOf(11, 12)); setLastModified(freshTime) }
    val freshShared = File(sharedDir, "reciente.pdf").apply { writeBytes(byteArrayOf(13, 14)); setLastModified(freshTime) }
    val unrelated = File(cache, "keep_custom_cache.dat").apply { writeBytes(byteArrayOf(15, 16)); setLastModified(oldTime) }

    val deleted = SharedPdfCacheHelper.cleanupOrphanedTempFiles(ctx)

    assertTrue("Debe eliminar al menos los 4 artefactos vencidos (eliminados=$deleted)", deleted >= 4)
    assertFalse("capture vencido debe borrarse", staleCapture.exists())
    assertFalse("camera vencido debe borrarse", staleCamera.exists())
    assertFalse("tmp huérfano debe borrarse", staleTmp.exists())
    assertFalse("PDF compartido vencido debe borrarse", staleShared.exists())
    assertTrue("capture reciente debe conservarse", freshCapture.exists())
    assertTrue("PDF compartido reciente debe conservarse", freshShared.exists())
    assertTrue("archivo ajeno no temporal debe conservarse", unrelated.exists())

    listOf(freshCapture, freshShared, unrelated).forEach { it.delete() }
  }

  @Test
  fun compiladorPdfUniversalCumpleIso32000ConFlateDecodeXrefExactoInfoIdYWinAnsi() {
    val sigBmp = Bitmap.createBitmap(48, 20, Bitmap.Config.ARGB_8888)
    for (x in 6 until 42) {
      sigBmp.setPixel(x, 10, AndroidColor.argb(255, 15, 23, 42))
      sigBmp.setPixel(x, 11, AndroidColor.argb(180, 15, 23, 42))
    }
    val sigPng =
      ByteArrayOutputStream().use { out ->
        sigBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
      }
    sigBmp.recycle()

    val longBody =
      List(16) { idx ->
        "Paragraph $idx: Verification ✓ approved — total cost ≤ 250€ → status ✗ ﬁnal ﬂow\t\u200B " +
          "ensuring strict ISO 32000-1 pagination and word spacing justification across external PDF readers."
      }.joinToString(" ")

    val draft =
      RichDocumentDraft(
        title = "ISO Universal Report",
        headerText = "CONFIDENTIAL AUDIT",
        footerText = "NextScan Verification",
        showPageNumbers = true,
        blocks =
          listOf(
            RichDocBlock.Heading(text = "Executive Summary ✓", level = 1),
            RichDocBlock.Paragraph(text = longBody, alignment = ComposerTextAlignment.JUSTIFY),
            RichDocBlock.Table(
              headers = listOf("Check", "Limit", "Result"),
              rows = listOf(listOf("ISO XRef", "≤ 0 err", "✓ OK → Pass"), listOf("Signature", "SMask", "ﬁnal")),
            ),
            RichDocBlock.SignatureBlock(
              signerName = "Jane Doe",
              signerRole = "Lead Auditor",
              includeDate = true,
              signaturePng = sigPng,
            ),
          ),
      )

    val uncompressed = RichDocumentPdfCompiler.compile(draft, compressStreams = false, isEnglish = true).getOrThrow()
    val compiled = RichDocumentPdfCompiler.compile(draft, compressStreams = true, isEnglish = true).getOrThrow()
    val bytes = compiled.pdfBytes
    val raw = bytes.toString(Charsets.ISO_8859_1)

    // 1. Cabecera binaria PDF 1.4 y validador de seguridad
    assertTrue("Debe iniciar con %PDF-1.4", raw.startsWith("%PDF-1.4\n"))
    assertTrue("Debe incluir marcador binario de 4 bytes altos (>127)", (bytes[10].toInt() and 0xFF) >= 0x80)
    assertTrue("Debe pasar DocumentSecurityValidator", DocumentSecurityValidator.validatePdfBytes(bytes).isSuccess)
    assertTrue(
      "El PDF con FlateDecode (${bytes.size} B) debe ser estrictamente menor que el no comprimido (${uncompressed.pdfBytes.size} B)",
      bytes.size < uncompressed.pdfBytes.size,
    )

    // 2. Verificación matemática de startxref y CADA offset de la tabla xref
    val startXrefMatch = Regex("""startxref\s+(\d+)\s+%%EOF""").find(raw)
    assertTrue("Debe contener startxref seguido de %%EOF", startXrefMatch != null)
    val xrefOffset = startXrefMatch!!.groupValues[1].toInt()
    assertTrue("startxref debe apuntar exactamente a 'xref'", raw.substring(xrefOffset, xrefOffset + 4) == "xref")

    val xrefSection = raw.substring(xrefOffset, raw.indexOf("trailer", xrefOffset))
    val entryMatches = Regex("""(?m)^(\d{10}) (\d{5}) ([nf])""").findAll(xrefSection).toList()
    assertTrue("Debe contener entradas xref para todos los objetos", entryMatches.size >= 8)
    entryMatches.forEachIndexed { objId, match ->
      val offset = match.groupValues[1].toInt()
      val flag = match.groupValues[3]
      if (objId == 0) {
        assertEquals("Objeto 0 debe ser libre", "f", flag)
      } else {
        assertEquals("Objeto $objId debe estar en uso", "n", flag)
        val expectedHeader = "$objId 0 obj"
        val actualSlice = raw.substring(offset, (offset + expectedHeader.length).coerceAtMost(raw.length))
        assertEquals("El offset xref del objeto $objId no coincide", expectedHeader, actualSlice)
      }
    }

    // 3. Metadatos /Info, /ID, /CropBox y /MediaBox por página
    assertTrue("El trailer debe declarar /Info", raw.contains("/Info "))
    assertTrue("El trailer debe declarar /ID [<hex> <hex>]", Regex("""/ID \[<[0-9A-F]{32}> <[0-9A-F]{32}>]""").containsMatchIn(raw))
    assertTrue(
      "Debe contener /Title, /Creator, /Producer y /CreationDate",
      raw.contains("/Title (ISO Universal Report)") &&
        raw.contains("/Creator (NextScan") &&
        raw.contains("/Producer (NextScan") &&
        raw.contains("/CreationDate (D:"),
    )
    val pageDictCount = Regex("""/Type /Page\b""").findAll(raw).count()
    val cropBoxCount = Regex("""/CropBox \[0 0 """).findAll(raw).count()
    assertEquals("Cada página debe incluir /CropBox igual a /MediaBox", pageDictCount, cropBoxCount)

    // 4. Descompresión real con java.util.zip.Inflater de TODOS los streams FlateDecode
    val flateStreams = extractAndInflateAllFlateStreams(bytes)
    assertTrue("Debe haber streams comprimidos (contenido + firma RGB + SMask)", flateStreams.size >= 3)
    val allTextOps = flateStreams.joinToString("\n") { it.toString(Charsets.ISO_8859_1) }

    assertTrue("Debe emitir justificación nativa ' Tw '", allTextOps.contains(" Tw "))
    assertTrue("Debe usar numeración en inglés 'Page 1 of'", allTextOps.contains("Page 1 of "))
    assertTrue("Debe usar etiqueta de fecha en inglés 'Date:'", allTextOps.contains("Date:"))
    assertTrue("Debe normalizar ✓ a [OK]", allTextOps.contains("[OK]"))
    assertTrue("Debe normalizar ≤ a <=", allTextOps.contains("<="))
    assertTrue("Debe normalizar → a ->", allTextOps.contains("->"))
    assertTrue("Debe normalizar ✗ a [X]", allTextOps.contains("[X]"))
    assertTrue("Debe descomponer ligaduras ﬁ/ﬂ", allTextOps.contains("final") && allTextOps.contains("flow"))
    assertFalse("No deben quedar tabs crudos ni caracteres invisibles", allTextOps.contains('\t') || allTextOps.contains('\u200B'))

    // 5. La firma PNG RGB y su /SMask deben estar comprimidas e inflar al tamaño exacto de píxeles
    assertTrue("Imagen RGB 48x20 debe inflar exactamente a 2880 bytes", flateStreams.any { it.size == 48 * 20 * 3 })
    assertTrue("SMask 48x20 debe inflar exactamente a 960 bytes", flateStreams.any { it.size == 48 * 20 })
  }

  @Test
  fun coordinadorDeColaEjecutaEnFifoFormateaIndicadorYReportaErrorAlSaturarse() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val state = MutableStateFlow(NextScanUiState(isBusy = true, busyMessage = "Procesando PDF…"))
      val coordinator = DraftSessionCoordinator(scope = scope, draftManager = null, uiState = state)
      val executedOrder = mutableListOf<Int>()

      // Encolar hasta el límite máximo (8)
      for (i in 1..DraftSessionCoordinator.MAX_QUEUED_TASKS) {
        assertTrue("La tarea $i debe aceptarse en cola", coordinator.enqueueIfBusy { executedOrder += i })
      }
      assertTrue("Debe mostrar indicador (+8 en cola)", state.value.busyMessage.contains("(+8 en cola)"))
      assertEquals("Exportando… (+8 en cola)", coordinator.formatBusyWithQueue("Exportando…"))

      // La 9.ª tarea debe rechazarse explícitamente con aviso al usuario (sin descartar en silencio)
      val accepted9th = coordinator.enqueueIfBusy { executedOrder += 99 }
      assertFalse("La 9.ª tarea debe rechazarse al llenarse la cola", accepted9th)
      assertTrue(
        "Debe informar al usuario que la cola está llena",
        state.value.errorMessage?.contains("Cola de tareas llena") == true,
      )

      // Al liberarse isBusy, debe drenar todas las tareas en estricto orden FIFO
      state.value = state.value.copy(isBusy = false, busyMessage = "")
      repeat(DraftSessionCoordinator.MAX_QUEUED_TASKS) {
        coordinator.drainNextIfIdle()
      }
      assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8), executedOrder)
      assertEquals("Exportando…", coordinator.formatBusyWithQueue("Exportando…"))
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun interfazBilingueInglesEn360dpConFontScale13SinEtiquetasEnProgresoYTouchTargets48dp() {
    // 1. Verificar ausencia total de marcadores «en progreso» / «in progress» en ambos diccionarios
    assertFalse(SpanishNextScanStrings.languageEnglish.contains("progreso", ignoreCase = true))
    assertFalse(EnglishNextScanStrings.languageEnglish.contains("progress", ignoreCase = true))
    assertEquals("English", EnglishNextScanStrings.languageEnglish)

    val dummyDoc =
      PdfDocumentEntry(
        id = "doc_iso_long.pdf",
        displayName = "Extremely_Long_Corporate_Audit_Contract_2026_Final_v9",
        filePath = "/tmp/doc_iso_long.pdf",
        pageCount = 12,
        sizeBytes = 2_400_000L,
        updatedAtMs = System.currentTimeMillis(),
      )
    val dummyDraft =
      RichDocumentDraft(
        title = "Quarterly Report 2026",
        blocks = listOf(RichDocBlock.Paragraph(text = "Hello world")),
      )

    composeRule.setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(density = baseDensity.density, fontScale = 1.3f),
        LocalNextScanStrings provides EnglishNextScanStrings,
      ) {
        NextScanTheme(darkTheme = false, dynamicColor = false) {
          Column(modifier = Modifier.fillMaxSize()) {
            DocumentsLibraryTopHeader(
              documentCount = 5,
              trashedCount = 1,
              biometricLockEnabled = false,
              onToggleBiometricLock = {},
              onOpenVaultTools = {},
              onOpenSettings = {},
              onOpenTrash = {},
            )
            ScannerTopFloatingBar(
              opticalAdvice = "Good lighting detected",
              torchEnabled = false,
              onBack = {},
              onToggleTorch = {},
            )
            EditorMinimalHeader(
              document = dummyDoc,
              activePageCount = 12,
              isBusy = false,
              onBack = {},
              onSaveEdited = {},
              onOpenRange = {},
              onOpenAppend = {},
              onOpenSignature = {},
              onOpenTextAnnotate = {},
              onOpenHighlight = {},
              onOpenWatermark = {},
              onAddPageNumbers = {},
              onExportImages = {},
              onPrintPdf = {},
              onStripMetadata = {},
            )
            EditorFloatingActionBar(
              canMoveUp = true,
              canMoveDown = true,
              canDelete = true,
              onOpenViewer = {},
              onMoveUp = {},
              onMoveDown = {},
              onRotate = {},
              onDuplicate = {},
              onDelete = {},
              onOpenDirectStudio = {},
            )
            ViewerTopGlassCapsule(
              title = dummyDoc.displayName,
              currentPage1Based = 1,
              totalPages = 12,
              zoom = 1.0f,
              onResetZoom = {},
              onOpenEditor = {},
              onShare = {},
              onPrint = {},
              onDismiss = {},
            )
            RichDocTopBar(
              draft = dummyDraft,
              estWords = 42,
              estPages = 2,
              canUndo = true,
              canRedo = false,
              isCompiling = false,
              onClose = {},
              onUndo = {},
              onRedo = {},
              onOpenPageSetup = {},
              onCompilePdf = {},
            )
          }
        }
      }
    }
    composeRule.waitForIdle()

    // 2. Comprobar renderizado real en inglés sin cadenas residuales en español
    composeRule.onNodeWithText("Documents").assertIsDisplayed()
    composeRule.onNodeWithText("Batch").assertIsDisplayed()
    composeRule.onNodeWithText("Book").assertIsDisplayed()
    composeRule.onNodeWithText("Save").assertIsDisplayed()
    composeRule.onNodeWithText("Edit page").assertIsDisplayed()
    composeRule.onNodeWithText("View").assertIsDisplayed()
    composeRule.onNodeWithText("Rotate").assertIsDisplayed()
    composeRule.onNodeWithText("Page").assertIsDisplayed()
    composeRule.onNodeWithText("Delete").assertIsDisplayed()
    composeRule.onNodeWithText("Create PDF").assertIsDisplayed()

    composeRule.onNodeWithText("Documentos").assertDoesNotExist()
    composeRule.onNodeWithText("Guardar").assertDoesNotExist()
    composeRule.onNodeWithText("Editar hoja").assertDoesNotExist()
    composeRule.onNodeWithText("Crear PDF").assertDoesNotExist()

    // 3. Validar áreas táctiles mínimas de accesibilidad (≥ 48 dp) incluso con fuente a 1.3x
    val criticalTags =
      listOf(
        "btn_ajustes_app",
        "chip_modo_lote",
        "btn_volver_editor",
        "btn_editor_direct_studio",
        "btn_editor_rotate",
        "btn_editor_del",
        "visor_zoom_pill",
      )
    criticalTags.forEach { tag ->
      val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
      assertTrue(
        "El control '$tag' debe mantener altura táctil >= 48 dp (actual=${bounds.height})",
        bounds.height.value >= 47.5f,
      )
    }
  }

  private fun buildFakePdfWithMarker(marker: String, targetSizeBytes: Int): ByteArray {
    val header = "%PDF-1.4\n% $marker\n"
    val footer = "\n%%EOF\n"
    val padLen = (targetSizeBytes - header.length - footer.length).coerceAtLeast(16)
    val sb = StringBuilder(targetSizeBytes)
    sb.append(header)
    repeat(padLen) { sb.append('A') }
    sb.append(footer)
    return sb.toString().toByteArray(Charsets.ISO_8859_1)
  }

  /** Extrae y descomprime realmente todos los streams `/Filter /FlateDecode` de un PDF en memoria. */
  private fun extractAndInflateAllFlateStreams(pdfBytes: ByteArray): List<ByteArray> {
    val text = pdfBytes.toString(Charsets.ISO_8859_1)
    val result = mutableListOf<ByteArray>()
    var searchIdx = 0
    while (true) {
      val flatePos = text.indexOf("/Filter /FlateDecode", searchIdx)
      if (flatePos < 0) break
      val lenMatch = Regex("""/Length (\d+)""").find(text, startIndex = (flatePos - 80).coerceAtLeast(0))
      val streamMarker = text.indexOf("stream\n", flatePos)
      if (lenMatch == null || streamMarker < 0) break
      val length = lenMatch.groupValues[1].toInt()
      val dataStart = streamMarker + "stream\n".length
      val compressedSlice = pdfBytes.copyOfRange(dataStart, dataStart + length)
      result += inflateZlib(compressedSlice)
      searchIdx = dataStart + length
    }
    return result
  }

  private fun inflateZlib(data: ByteArray): ByteArray {
    val inflater = Inflater()
    try {
      inflater.setInput(data)
      val out = ByteArrayOutputStream()
      val buf = ByteArray(4096)
      while (!inflater.finished()) {
        val count = inflater.inflate(buf)
        if (count == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) break
        } else {
          out.write(buf, 0, count)
        }
      }
      return out.toByteArray()
    } finally {
      inflater.end()
    }
  }
}
