package com.nextscan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import android.os.Looper
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.PublicDownloadsExporter
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.LIBRARY_FILTER_PINNED
import com.nextscan.app.domain.model.LIBRARY_FILTER_RECENT
import com.nextscan.app.domain.model.LIBRARY_RECENT_WINDOW_MS
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.ui.components.filterAndSortLibraryDocuments
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanNoticeTranslator
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.provideNextScanStrings
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Suite real del **Bloque B: Biblioteca inteligente y bilingüe total**:
 * - Persistencia atómica de fijados/favoritos (crear, renombrar, borrar, respaldo ZIP).
 * - Ordenación con fijados siempre arriba + filtros rápidos Recientes (≤ 7 días) y Fijados.
 * - Selección múltiple en ViewModel (`MoveSelectedToFolder`, `DeleteSelectedToTrash`, `SelectAllVisible`, `ClearBatchSelection`),
 *   `createShareMultiplePdfsIntent` (`ACTION_SEND_MULTIPLE`) y `PublicDownloadsExporter.saveMultiplePdfsToDownloads`.
 * - Cobertura bilingüe ES/EN de `NextScanNoticeTranslator` + flujo Compose UI en pantalla de `360 dp`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanSmartLibraryBlockBTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun makePdfBytes(): ByteArray =
    AndroidLocalFallbackEngine(context().cacheDir)
      .buildBlankPdf(PdfPageFormat.A4.widthPt, PdfPageFormat.A4.heightPt, pageCount = 1)
      .getOrThrow()

  private fun freshRepository(ctx: Context): DocumentVaultRepository {
    val docsDir =
      File(ctx.filesDir, "documents").apply {
        deleteRecursively()
        mkdirs()
      }
    File(ctx.filesDir, "trash").apply {
      deleteRecursively()
      mkdirs()
    }
    return DocumentVaultRepository(
      context = ctx,
      engine = AndroidLocalFallbackEngine(ctx.cacheDir),
      shareUriResolver = { file -> Uri.parse("content://com.nextscan.app.fileprovider/shared_docs/${file.name}") },
    ).also {
      assertTrue(docsDir.exists())
    }
  }

  private fun makeVm(repo: DocumentVaultRepository): NextScanViewModel =
    NextScanViewModel(
      engine = AndroidLocalFallbackEngine(context().cacheDir),
      repository = repo,
      perfProfile =
        DevicePerformanceProfile(
          isLowRamTier = false,
          recommendedMaxScanSidePx = 1600,
          recommendedJpegQuality = 82,
          enableGpuGlassEffect = false,
        ),
    )

  private fun settleUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!predicate() && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20L)
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Tiempo de espera agotado esperando condición del ViewModel", predicate())
  }

  @Test
  fun fijadosPersistenAtomicamenteSeMigranAlRenombrarSeRespaldanEnZipYSeLimpianAlBorrar() = runBlocking {
    val ctx = context()
    val repo = freshRepository(ctx)
    val doc = repo.savePdfAtomic("Contrato_VIP", makePdfBytes()).getOrThrow()

    // Retrocompatibilidad: archivo .vault_meta.json sin clave "pinned"
    val legacyMeta = File(ctx.filesDir, "documents/${VaultMetadataStore.META_FILE_NAME}")
    legacyMeta.writeText("""{"folders":{"${doc.id}":"Trabajo"}}""", Charsets.UTF_8)
    assertFalse(repo.listSavedDocuments().first().isPinned)
    assertEquals("Trabajo", repo.listSavedDocuments().first().folder)

    // Fijar y confirmar persistencia en nueva instancia de repositorio
    assertTrue(repo.toggleDocumentPinned(doc.id))
    val reloaded = DocumentVaultRepository(ctx, AndroidLocalFallbackEngine(ctx.cacheDir)).listSavedDocuments().first()
    assertTrue(reloaded.isPinned)
    assertEquals("Trabajo", reloaded.folder)

    // Exportar respaldo ZIP incluyendo estado fijado
    val zipFile = File(ctx.cacheDir, "backup_block_b.zip").apply { delete() }
    assertEquals(1, repo.exportVaultToZipUri(Uri.fromFile(zipFile)).getOrThrow())

    // Renombrar preserva carpeta y fijado
    val renamed = repo.renameDocument(reloaded, "Contrato_VIP_Final").getOrThrow()
    val afterRename = repo.listSavedDocuments().first { it.id == renamed.id }
    assertTrue(afterRename.isPinned)
    assertEquals("Trabajo", afterRename.folder)

    // Borrar limpia metadatos
    repo.deleteDocument(afterRename).getOrThrow()
    assertTrue(repo.listSavedDocuments().isEmpty())

    // Restaurar respaldo ZIP recupera carpeta y fijado
    val summary = repo.restoreVaultFromZipUri(Uri.fromFile(zipFile)).getOrThrow()
    assertEquals(1, summary.restoredCount)
    val restored = repo.listSavedDocuments().first()
    assertTrue("El respaldo ZIP debe restaurar documentos fijados", restored.isPinned)
    assertEquals("Trabajo", restored.folder)
  }

  @Test
  fun filtrosRapidosRecientesYFijadosOrdenanSiempreFijadosArriba() {
    val now = 1_750_000_000_000L
    val oldMs = now - LIBRARY_RECENT_WINDOW_MS - 60_000L
    val docs =
      listOf(
        PdfDocumentEntry("a.pdf", "Alpha", "/a.pdf", 1, 100L, oldMs, "Personal", isPinned = false),
        PdfDocumentEntry("z.pdf", "Zeta", "/z.pdf", 1, 500L, oldMs, "Trabajo", isPinned = true),
        PdfDocumentEntry("m.pdf", "Meta", "/m.pdf", 1, 200L, now - 10_000L, "Personal", isPinned = false),
      )

    val allSortedAz = filterAndSortLibraryDocuments(docs, "", "", DocumentSortOrder.NOMBRE_AZ, emptyMap(), now)
    assertEquals(listOf("z.pdf", "a.pdf", "m.pdf"), allSortedAz.map { it.id })

    val recents = filterAndSortLibraryDocuments(docs, "", LIBRARY_FILTER_RECENT, DocumentSortOrder.RECIENTES, emptyMap(), now)
    assertEquals(listOf("m.pdf"), recents.map { it.id })

    val pinned = filterAndSortLibraryDocuments(docs, "", LIBRARY_FILTER_PINNED, DocumentSortOrder.NOMBRE_AZ, emptyMap(), now)
    assertEquals(listOf("z.pdf"), pinned.map { it.id })
  }

  @Test
  fun accionesEnLoteViewModelCompartirMultipleYDescargasFuncionanDeExtremoAExtremo() {
    val ctx = context()
    val repo = freshRepository(ctx)
    val (d1, d2) =
      runBlocking {
        val a = repo.savePdfAtomic("Factura_01", makePdfBytes()).getOrThrow()
        val b = repo.savePdfAtomic("Factura_02", makePdfBytes()).getOrThrow()
        a to b
      }

    // Intent múltiple seguro con ACTION_SEND_MULTIPLE y ClipData
    val shareIntent = repo.createShareMultiplePdfsIntent(listOf(d1, d2)).getOrThrow()
    val inner = shareIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
    assertEquals(Intent.ACTION_SEND_MULTIPLE, inner?.action)
    assertEquals("application/pdf", inner?.type)
    val uris = inner?.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
    assertEquals(2, uris?.size)
    assertTrue((inner?.flags ?: 0) and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertTrue(repo.createShareMultiplePdfsIntent(emptyList()).isFailure)

    // Guardado en lote hacia Descargas/NextScan (en SDK 34 bajo Robolectric o almacenamiento local)
    val dlResult = runBlocking { PublicDownloadsExporter.saveMultiplePdfsToDownloads(ctx, listOf(d1, d2)) }
    assertTrue("saveMultiplePdfsToDownloads falló: ${dlResult.exceptionOrNull()}", dlResult.isSuccess)
    assertEquals(2, dlResult.getOrThrow())

    // ViewModel: seleccionar todos, limpiar, fijar, mover de carpeta en lote y borrar a papelera en lote
    val vm = makeVm(repo)
    settleUntil { vm.uiState.value.documents.size == 2 && !vm.uiState.value.isBusy }
    vm.performLibraryAction(LibraryAction.SelectAllVisible(setOf(d1.id, d2.id)))
    assertEquals(setOf(d1.id, d2.id), vm.uiState.value.selectedMergeIds)
    vm.performLibraryAction(LibraryAction.ClearBatchSelection)
    assertTrue(vm.uiState.value.selectedMergeIds.isEmpty())

    vm.performLibraryAction(LibraryAction.TogglePinDocument(d1))
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.documents.any { it.id == d1.id && it.isPinned } }
    assertTrue(vm.uiState.value.statusMessage!!.contains("Fijado arriba"))

    vm.performLibraryAction(LibraryAction.MoveSelectedToFolder(setOf(d1.id, d2.id), "Trámites"))
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.documents.all { it.folder == "Trámites" } }
    assertTrue(vm.uiState.value.selectedMergeIds.isEmpty())
    assertEquals("2 documentos movidos a: Trámites.", vm.uiState.value.statusMessage)

    vm.performLibraryAction(LibraryAction.DeleteSelectedToTrash(setOf(d1.id, d2.id)))
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.documents.isEmpty() }
    assertEquals(2, vm.uiState.value.trashedDocuments.size)
    assertEquals("2 documentos movidos a la papelera.", vm.uiState.value.statusMessage)
  }

  @Test
  fun traductorBilingueLocalizaAvisosDelViewModelErroresYSufijosDeCola() {
    val cases =
      listOf(
        "Fijado arriba: «Contrato»." to "Pinned to top: \"Contrato\".",
        "Quitado de fijados: «Contrato»." to "Unpinned: \"Contrato\".",
        "2 documentos movidos a: Sin carpeta." to "2 documents moved to: No folder.",
        "1 documento movido a la papelera." to "1 document moved to Trash.",
        "3 documentos movidos a la papelera." to "3 documents moved to Trash.",
        "2 copias guardadas en Descargas/NextScan." to "2 copies saved to Downloads/NextScan.",
        "Procesando… (+2 en cola)" to "Processing… (+2 queued)",
        "Borrador descartado." to "Draft discarded.",
        "PDF protegido con contraseña guardado." to "Password-protected PDF saved.",
        "Respaldo: 2 PDFs restaurados • 1 ya existía." to "Backup: 2 PDFs restored • 1 already existed.",
        OfflineOcrEngine.MISSING_MODEL_MESSAGE to
          "Offline text recognition does not yet have the required language pack installed.",
        PdfViewerSession.ENCRYPTED_PDF_MESSAGE to
          "This document is password-protected. Unlock or remove the password first to open or edit it.",
        DocumentVaultRepository.GIANT_FILE_LOW_RAM_MESSAGE to
          "This PDF exceeds 40 MB and available memory is low. Open it in the HD viewer or split it into smaller parts.",
      )
    cases.forEach { (es, expectedEn) ->
      assertEquals("En español no debe alterarse", es, NextScanNoticeTranslator.localize(es, isEnglish = false))
      assertEquals("Traducción EN inesperada para '$es'", expectedEn, NextScanNoticeTranslator.localize(es, isEnglish = true))
    }
  }

  @Test
  fun interfazBibliotecaMuestraFiltrosRapidosFijadosYBarraLoteEnInglesY360dp() {
    val now = System.currentTimeMillis()
    val docs =
      listOf(
        PdfDocumentEntry("1.pdf", "Contrato", "/1.pdf", 2, 1024L, now - 1_000L, "Trabajo", isPinned = true),
        PdfDocumentEntry("2.pdf", "Recibo", "/2.pdf", 1, 2048L, now - LIBRARY_RECENT_WINDOW_MS - 120_000L, "Personal", isPinned = false),
      )
    var selectedIds by mutableStateOf(setOf("1.pdf"))
    var selectedFolder by mutableStateOf("")
    var deletedBatch: Set<String> = emptySet()

    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(AppLanguageOption.ENGLISH)) {
          DocumentsLibraryScreen(
            documents = docs,
            selectedMergeIds = selectedIds,
            selectedFolder = selectedFolder,
            thumbnailLoader = PdfThumbnailLoader(),
            isWideLayout = false,
            onImportPdf = {},
            onOpenViewer = {},
            onOpenEditor = {},
            onToggleMerge = { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
            onMergeSelected = {},
            onExportSaf = {},
            onShare = {},
            onDelete = {},
            onSelectFolder = { selectedFolder = it },
            onClearBatchSelection = { selectedIds = emptySet() },
            onSelectAllVisible = { selectedIds = it },
            onDeleteSelected = { deletedBatch = it },
          )
        }
      }
    }

    composeRule.onNodeWithTag("chip_filtro_recientes").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_filtro_favoritos").assertIsDisplayed()
    composeRule.onNodeWithTag("doc_pinned_badge_1.pdf", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("1 selected").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_lote_compartir").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("btn_lote_mover_carpeta").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("btn_lote_guardar_descargas").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("btn_lote_borrar_papelera").performScrollTo().assertIsDisplayed()

    composeRule.onNodeWithTag("btn_seleccionar_todos_lote").performClick()
    composeRule.onNodeWithText("2 selected").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_unir_seleccionados").performScrollTo().assertIsDisplayed()

    composeRule.onNodeWithTag("btn_lote_borrar_papelera").performScrollTo().performClick()
    composeRule.onNodeWithTag("btn_confirmar_borrar_lote").performClick()
    assertEquals(setOf("1.pdf", "2.pdf"), deletedBatch)
  }
}
