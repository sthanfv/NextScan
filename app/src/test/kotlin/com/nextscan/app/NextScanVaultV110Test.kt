package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.VaultOcrIndexer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.VaultBackupManager
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.data.storage.VaultTrashManager
import com.nextscan.app.domain.model.TrashedDocumentEntry
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite integral v1.10.0 («Bóveda Inteligente y Resiliente»):
 * - Índice OCR local atómico, búsqueda insensible a tildes y fragmentos con página exacta.
 * - Papelera temporal de 30 días con restauración íntegra (archivo + carpeta + OCR) y purga por expiración.
 * - Respaldo ZIP bidireccional seguro (exportar → restaurar, deduplicación SHA-256, bloqueo Zip Slip y retrocompatibilidad).
 * - Flujo UI Compose en 360 dp con búsqueda por contenido OCR y hojas de bóveda/papelera.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanVaultV110Test {

  @get:Rule
  val composeRule = createComposeRule()

  private fun createValidPdfBytes(
    engine: AndroidLocalFallbackEngine,
    pageCount: Int,
    seedWidthPx: Int = 240,
  ): ByteArray {
    val pages =
      (1..pageCount).map { idx ->
        val bmp = Bitmap.createBitmap(seedWidthPx + idx * 4, 320, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(if (idx % 2 == 0) Color.LTGRAY else Color.DKGRAY)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 75, baos)
        bmp.recycle()
        baos.toByteArray()
      }
    return engine.buildPdfFromJpegs(pages).getOrThrow()
  }

  private fun waitUntilViewModelIdle(vm: NextScanViewModel, predicate: () -> Boolean = { true }) {
    repeat(120) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.isBusy && predicate()) return
      Thread.sleep(25)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
  }

  @Test
  fun indiceOcrBuscaSinTildesConservaVigenciaAlAbrirVisorYMigraAlRenombrar() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)

    val docA = repo.savePdfAtomic("Recibo_01", createValidPdfBytes(engine, 2, 220), initialFolder = "Trámites").getOrThrow()
    val docB = repo.savePdfAtomic("Nota_Vacia", createValidPdfBytes(engine, 1, 240)).getOrThrow()

    val indexer =
      VaultOcrIndexer(
        indexStore = repo.ocrIndexStore,
        pageExtractor = { path, pageIdx ->
          when {
            path == docA.filePath && pageIdx == 0 -> Result.success("Resumen general de cuenta corriente")
            path == docA.filePath && pageIdx == 1 -> Result.success("Facturación energética número 4021 pagada en marzo")
            else -> Result.failure(IllegalStateException("No se detectó texto legible en esta página."))
          }
        },
      )

    val batch = indexer.indexPendingDocuments(listOf(docA, docB)).getOrThrow()
    assertEquals(2, batch.indexedDocuments)
    assertEquals(2, batch.extractedPages)

    // Una segunda corrida detecta que ambos documentos ya están vigentes
    val secondRun = indexer.indexPendingDocuments(listOf(docA, docB)).getOrThrow()
    assertEquals(0, secondRun.indexedDocuments)
    assertEquals(2, secondRun.skippedDocuments)

    // Búsqueda insensible a tildes y mayúsculas que apunta exactamente a la página 2 (índice 1)
    val indexLoaded = repo.ocrIndexStore.loadAll()
    val matches = VaultOcrIndexStore.searchMatches("FACTURACION energetica 4021", listOf(docA, docB), indexLoaded)
    val hit = matches[docA.id]
    assertNotNull("Debe encontrar coincidencia OCR dentro del PDF", hit)
    assertEquals(1, hit?.pageIndex0Based)
    assertTrue("El fragmento debe incluir la palabra buscada", hit?.snippet?.contains("4021") == true)

    // Tocar lastModified (como hace el Visor PDF al abrir) NO debe invalidar el índice OCR
    val touchedDocA = docA.copy(updatedAtMs = docA.updatedAtMs + 60_000L)
    assertEquals(1, VaultOcrIndexStore.searchMatches("energetica", listOf(touchedDocA), repo.ocrIndexStore.loadAll()).size)

    // Renombrar el PDF conserva el índice OCR bajo el nuevo identificador
    val renamed = repo.renameDocument(docA, "Factura_Luz_Marzo").getOrThrow()
    val afterRename = VaultOcrIndexStore.searchMatches("energetica", listOf(renamed), repo.ocrIndexStore.loadAll())
    assertNotNull("El índice OCR debe migrar al renombrar el PDF", afterRename[renamed.id])
  }

  @Test
  fun papelera30DiasRestauraCarpetaYOcrYPurgaEntradasVencidas() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docsDir =
      File(ctx.filesDir, "documents").apply {
        deleteRecursively()
        mkdirs()
      }
    val trashDir =
      File(ctx.filesDir, "trash").apply {
        deleteRecursively()
        mkdirs()
      }
    val metaStore = VaultMetadataStore { docsDir }
    val ocrStore = VaultOcrIndexStore { docsDir }
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)

    val doc = repo.savePdfAtomic("Contrato_Renta", createValidPdfBytes(engine, 2, 260), initialFolder = "Trabajo").getOrThrow()
    val originalBytes = File(doc.filePath).readBytes()
    repo.ocrIndexStore.upsertDocument(
      doc.id,
      VaultOcrIndexStore.fingerprintFor(doc),
      mapOf(0 to "Cláusula de arrendamiento vigente"),
    )

    var fakeNowMs = 1_750_000_000_000L
    val trashManager = VaultTrashManager({ docsDir }, { trashDir }, metaStore, ocrStore, clock = { fakeNowMs })

    // 1. Mover a papelera y verificar estado
    val trashed = trashManager.moveToTrash(doc).getOrThrow()
    assertFalse("El archivo activo debe haber salido de documents/", File(doc.filePath).exists())
    assertEquals(30, trashed.remainingDays(fakeNowMs))
    assertEquals("Trabajo", trashed.originalFolder)
    assertTrue("El índice OCR activo no debe retener el archivo en papelera", ocrStore.loadAll().isEmpty())

    // 2. Restaurar desde papelera y comprobar archivo + carpeta + índice OCR
    val restored = trashManager.restoreFromTrash(trashed.trashId) { base -> File(docsDir, "$base.pdf") }.getOrThrow()
    assertArrayEquals("Los bytes restaurados deben ser idénticos", originalBytes, File(restored.filePath).readBytes())
    assertEquals("Trabajo", restored.folder)
    val ocrAfterRestore = VaultOcrIndexStore.searchMatches("arrendamiento", listOf(restored), ocrStore.loadAll())
    assertNotNull("El texto OCR debe recuperarse al restaurar de papelera", ocrAfterRestore[restored.id])

    // 3. Mover de nuevo a papelera y avanzar el reloj 31 días para validar purga automática
    val trashedAgain = trashManager.moveToTrash(restored).getOrThrow()
    val trashedFile = File(trashDir, "${trashedAgain.trashId}.pdf")
    assertTrue(trashedFile.exists())

    fakeNowMs += 31L * TrashedDocumentEntry.MILLIS_PER_DAY
    val remaining = trashManager.listAndPurgeExpired()
    assertTrue("La entrada vencida (>30 días) debe purgarse automáticamente", remaining.isEmpty())
    assertFalse("El archivo PDF vencido debe borrarse del disco", trashedFile.exists())
  }

  @Test
  fun respaldoZipBidireccionalRestauraCarpetasOcrDeduplicaYBloqueaZipSlip(): Unit = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    File(ctx.filesDir, "trash").deleteRecursively()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)

    val pdf1Bytes = createValidPdfBytes(engine, 2, 200)
    val pdf2Bytes = createValidPdfBytes(engine, 1, 240)
    val doc1 = repo.savePdfAtomic("Poliza_Auto", pdf1Bytes, initialFolder = "Personal").getOrThrow()
    val doc2 = repo.savePdfAtomic("Recibo_Agua", pdf2Bytes, initialFolder = "Trabajo").getOrThrow()
    repo.ocrIndexStore.upsertDocument(
      doc1.id,
      VaultOcrIndexStore.fingerprintFor(doc1),
      mapOf(1 to "Cobertura amplia automóvil vigencia anual"),
    )

    // 1. Exportar respaldo ZIP completo
    val backupZip = File(ctx.cacheDir, "nextscan_v110_roundtrip.zip").apply { delete() }
    val exportedCount = repo.exportVaultToZipUri(Uri.fromFile(backupZip)).getOrThrow()
    assertEquals(2, exportedCount)

    // 2. Vaciar bóveda simulando teléfono nuevo y restaurar desde el ZIP
    File(ctx.filesDir, "documents").deleteRecursively()
    assertTrue(repo.listSavedDocuments().isEmpty())

    val summary = repo.restoreVaultFromZipUri(Uri.fromFile(backupZip)).getOrThrow()
    assertEquals(2, summary.restoredCount)
    assertEquals(0, summary.skippedDuplicates)
    assertEquals(2, summary.restoredFoldersCount)
    assertEquals(1, summary.restoredOcrCount)

    val restoredDocs = repo.listSavedDocuments()
    assertEquals(2, restoredDocs.size)
    val restoredPoliza = restoredDocs.first { it.displayName == "Poliza_Auto" }
    assertEquals("Personal", restoredPoliza.folder)
    assertArrayEquals(pdf1Bytes, File(restoredPoliza.filePath).readBytes())
    val searchRestored = VaultOcrIndexStore.searchMatches("automovil", restoredDocs, repo.ocrIndexStore.loadAll())
    assertEquals(1, searchRestored[restoredPoliza.id]?.pageIndex0Based)

    // 3. Re-importar el mismo ZIP debe deduplicar por SHA-256 sin crear copias
    val dupSummary = repo.restoreVaultFromZipUri(Uri.fromFile(backupZip)).getOrThrow()
    assertEquals(0, dupSummary.restoredCount)
    assertEquals(2, dupSummary.skippedDuplicates)
    assertEquals(2, repo.listSavedDocuments().size)
    backupZip.delete()

    // 4. ZIP hostil con Zip Slip, binario no-PDF y PDF corrupto junto a un PDF legítimo
    val hostileZip = File(ctx.cacheDir, "hostile_test.zip").apply { delete() }
    val legitPdf = createValidPdfBytes(engine, 1, 300)
    ZipOutputStream(hostileZip.outputStream()).use { zos ->
      zos.putNextEntry(ZipEntry("../escape.pdf"))
      zos.write(legitPdf)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("subcarpeta/oculto.pdf"))
      zos.write(legitPdf)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("malicioso.dex"))
      zos.write("DEX_NO_PERMITIDO".toByteArray())
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("corrupto.pdf"))
      zos.write("NO_ES_UN_PDF_REAL".toByteArray())
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("Legitimo_Sin_Manifiesto.pdf"))
      zos.write(legitPdf)
      zos.closeEntry()
    }
    assertFalse(VaultBackupManager.isSafeRootEntryName("../escape.pdf"))
    assertFalse(VaultBackupManager.isSafeRootEntryName("subcarpeta/oculto.pdf"))

    val hostileSummary = repo.restoreVaultFromZipUri(Uri.fromFile(hostileZip)).getOrThrow()
    assertEquals("Solo debe restaurar el PDF legítimo", 1, hostileSummary.restoredCount)
    assertEquals("Debe rechazar los 4 elementos peligrosos/inválidos", 4, hostileSummary.rejectedEntries)
    hostileZip.delete()
    Unit
  }

  @Test
  fun flujoUi360DpBuscaPorOcrAbrePaginaExactaYRestauraDesdePapelera() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    File(ctx.filesDir, "documents").deleteRecursively()
    File(ctx.filesDir, "trash").deleteRecursively()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)
    val doc = runBlocking { repo.savePdfAtomic("Expediente_X", createValidPdfBytes(engine, 2, 280)).getOrThrow() }

    val vm =
      NextScanViewModel(
        engine = engine,
        repository = repo,
        perfProfile = MemoryGuard.evaluateProfile(ctx),
        ocrPageExtractor = { _, pageIdx ->
          if (pageIdx == 1) Result.success("Certificado médico folio 98765 aprobado")
          else Result.success("Portada expediente")
        },
      )

    waitUntilViewModelIdle(vm) { vm.uiState.value.documents.isNotEmpty() }
    vm.performLibraryAction(LibraryAction.IndexPendingOcr)
    waitUntilViewModelIdle(vm) { vm.uiState.value.ocrIndex.isNotEmpty() }
    assertEquals(1, vm.uiState.value.indexedDocumentCount)

    val snapshot = vm.uiState.value
    var openedPage = -1
    var restoredTrashId: String? = null
    composeRule.setContent {
      NextScanTheme(glassTier = GlassTier.LITE) {
        DocumentsLibraryScreen(
          documents = snapshot.documents,
          selectedMergeIds = emptySet(),
          thumbnailLoader = PdfThumbnailLoader(),
          isWideLayout = false,
          onImportPdf = {},
          onOpenViewer = { openedPage = 0 },
          onOpenViewerAtPage = { _, page0 -> openedPage = page0 },
          onOpenEditor = {},
          onToggleMerge = {},
          onMergeSelected = {},
          onExportSaf = {},
          onShare = {},
          onDelete = {},
          ocrIndex = snapshot.ocrIndex,
          trashedDocuments =
            listOf(
              TrashedDocumentEntry(
                trashId = "trash_ui_1",
                originalFileName = "Recibo_Borrado.pdf",
                displayName = "Recibo_Borrado",
                originalFolder = "Personal",
                pageCount = 1,
                sizeBytes = 12_400L,
                deletedAtMs = System.currentTimeMillis(),
                expiresAtMs = System.currentTimeMillis() + 29L * TrashedDocumentEntry.MILLIS_PER_DAY,
              ),
            ),
          onRestoreFromTrash = { restoredTrashId = it },
          glassDecision = GlassDecision(GlassTier.LITE, "Prueba 360 dp"),
        )
      }
    }
    composeRule.waitForIdle()

    // 1. Verificar píldora Papelera accesible (>= 48 dp) en 360 dp
    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    val trashPillHeight = composeRule.onNodeWithTag("btn_papelera_pildora").assertIsDisplayed().fetchSemanticsNode().size.height.toFloat()
    assertTrue("Píldora de Papelera debe medir >= 48 dp ($trashPillHeight < $minTouchPx)", trashPillHeight >= minTouchPx - 1f)

    // 2. Buscar por contenido OCR (no está en el título "Expediente_X") y verificar fragmento + salto a pág. 2
    composeRule.onNodeWithTag("input_buscar_biblioteca").performTextInput("folio 98765")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("ocr_match_${doc.id}", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithTag("doc_card_${doc.id}").performClick()
    assertEquals("Tocar una coincidencia OCR debe abrir el visor en la página exacta", 1, openedPage)

    // 3. Abrir hoja unificada Bóveda y Respaldo -> transicionar a Papelera -> restaurar documento
    composeRule.onNodeWithTag("btn_respaldo_zip").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_hoja_restaurar_zip").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_hoja_abrir_papelera").assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("trash_card_trash_ui_1").assertExists()
    composeRule.onNodeWithTag("btn_restaurar_papelera_trash_ui_1").assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("trash_ui_1", restoredTrashId)
  }
}
