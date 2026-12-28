package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Looper
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.ui.components.QuadStabilityTracker
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.BatchScanAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.ScanBatchOperations
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Suite forense y funcional del **Modo Lote Fluido (`v1.14.0` / `Compilación 19`)**:
 * 1. Verifica encolado en ráfaga sin pérdida de fotogramas, retoma en su lugar, rotación 90°,
 *    filtro masivo a todas las hojas y empaquetado a un único PDF multipágina con carpeta.
 * 2. Verifica prevención de capturas duplicadas en bucle en [QuadStabilityTracker].
 * 3. Verifica límites seguros de Modo Cédula y limpieza real de borradores en disco.
 * 4. Verifica UI `360 dp`: tira viva de miniaturas, objetivos táctiles `≥ 48 dp` en todos los
 *    chips de filtro/modo y guardia al salir con páginas sin guardar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanBatchScannerV114Test {

  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun createJpeg(width: Int = 180, height: Int = 120, color: Int = Color.WHITE): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(color)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun settleUntil(maxRounds: Int = 200, condition: () -> Boolean) {
    repeat(maxRounds) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(20)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
  }

  private fun createViewModel(): Pair<NextScanViewModel, DocumentVaultRepository> {
    File(context.filesDir, "documents").deleteRecursively()
    File(context.filesDir, "trash").deleteRecursively()
    File(context.filesDir, "scan_drafts").deleteRecursively()
    val engine = AndroidLocalFallbackEngine(context.cacheDir)
    val vault = DocumentVaultRepository(context, engine)
    val profile = DevicePerformanceProfile(false, 1600, 82, false)
    return NextScanViewModel(engine, vault, profile) to vault
  }

  @Test
  fun rafagaModoLoteEncolaTodasLasCapturasSinPerdidasYCompilaPdfMultipaginaConCarpeta() {
    val (vm, _) = createViewModel()
    val engine = AndroidLocalFallbackEngine(context.cacheDir)

    // 4 disparos consecutivos inmediatos sin esperar entre ellos: ninguno debe descartarse
    vm.addImageBytesToScanBatch(createJpeg(200, 120, Color.WHITE))
    vm.addImageBytesToScanBatch(createJpeg(160, 220, Color.LTGRAY))
    vm.addImageBytesToScanBatch(createJpeg(160, 220, Color.YELLOW))
    vm.addImageBytesToScanBatch(createJpeg(160, 220, Color.CYAN))

    settleUntil { vm.uiState.value.scannedPages.size == 4 && vm.uiState.value.pendingBatchCaptures == 0 && !vm.uiState.value.isBusy }
    assertEquals("Todas las 4 capturas en ráfaga deben procesarse sin pérdidas", 4, vm.uiState.value.scannedPages.size)
    assertEquals(0, vm.uiState.value.pendingBatchCaptures)

    // Retomar página #2 en su posición exacta reemplaza solo esa hoja y borra su temporal previo
    val secondBefore = vm.uiState.value.scannedPages[1]
    vm.performBatchAction(BatchScanAction.StartRetake(secondBefore.id))
    assertEquals(secondBefore.id, vm.uiState.value.retakingPageId)
    vm.addImageBytesToScanBatch(createJpeg(180, 240, Color.GREEN))
    settleUntil { vm.uiState.value.retakingPageId == null && vm.uiState.value.pendingBatchCaptures == 0 }
    assertEquals(4, vm.uiState.value.scannedPages.size)
    assertNotEquals(secondBefore.id, vm.uiState.value.scannedPages[1].id)
    assertFalse("El archivo temporal reemplazado debe eliminarse", File(secondBefore.processedJpegPath).exists())

    // Rotar página #1 (200x120 -> vertical)
    val firstBefore = vm.uiState.value.scannedPages.first()
    val beforeBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(firstBefore.processedJpegPath, beforeBounds)
    vm.performBatchAction(BatchScanAction.RotatePage90(firstBefore.id))
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.scannedPages.first().processedJpegPath != firstBefore.processedJpegPath }
    val afterBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(vm.uiState.value.scannedPages.first().processedJpegPath, afterBounds)
    assertEquals(beforeBounds.outWidth, afterBounds.outHeight)
    assertEquals(beforeBounds.outHeight, afterBounds.outWidth)

    // Aplicar filtro masivo a todo el lote en un toque
    vm.performBatchAction(BatchScanAction.ApplyFilterToAll(ScanFilterMode.DOCUMENTO_BLANCO_NEGRO))
    settleUntil { !vm.uiState.value.isBusy && vm.uiState.value.scannedPages.all { it.filterMode == ScanFilterMode.DOCUMENTO_BLANCO_NEGRO } }
    assertTrue(vm.uiState.value.scannedPages.all { it.filterMode == ScanFilterMode.DOCUMENTO_BLANCO_NEGRO })

    // Compilar todo el lote en un único PDF multipágina en la carpeta «Trámites»
    vm.exportScanBatchToPdf("Expediente_Lote_4P", idCardMode = false, targetFolder = "Trámites")
    settleUntil { vm.uiState.value.documents.isNotEmpty() && !vm.uiState.value.isBusy }

    val saved = vm.uiState.value.documents.first()
    assertTrue(saved.displayName.contains("Expediente_Lote_4P"))
    assertEquals(4, saved.pageCount)
    assertEquals("Trámites", saved.folder)
    assertTrue(vm.uiState.value.scannedPages.isEmpty())
    val pdfBytes = File(saved.filePath).readBytes()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(pdfBytes).isSuccess)
    assertEquals(4, engine.inspectPdfPageCount(pdfBytes).getOrThrow())
  }

  @Test
  fun quadStabilityTrackerPrevieneDuplicadosEnModoLoteHastaCambiarHoja() {
    val tracker = QuadStabilityTracker(requiredFrames = 3, maxCornerDelta = 0.025f, cooldownMs = 1500L, sceneChangeDelta = 0.09f)
    val sheetA = DocumentQuadModel(
      NormalizedCorner(0.10f, 0.10f), NormalizedCorner(0.90f, 0.10f),
      NormalizedCorner(0.90f, 0.90f), NormalizedCorner(0.10f, 0.90f),
    )

    assertFalse(tracker.record(sheetA, nowMs = 1000L, requireSceneChangeAfterTrigger = true))
    assertFalse(tracker.record(sheetA, nowMs = 1250L, requireSceneChangeAfterTrigger = true))
    assertTrue("Debe disparar al 3er fotograma estable", tracker.record(sheetA, nowMs = 1500L, requireSceneChangeAfterTrigger = true))
    assertTrue("Tras disparar en Modo Lote debe esperar cambio de hoja", tracker.isWaitingForNextPage)
    assertEquals(0f, tracker.stabilityProgress, 0.001f)

    // Incluso tras superar cooldownMs, la misma hoja inmóvil JAMÁS debe disparar duplicados
    repeat(6) { idx ->
      assertFalse(
        "No debe duplicar la misma hoja inmóvil",
        tracker.record(sheetA, nowMs = 4000L + idx * 300L, requireSceneChangeAfterTrigger = true),
      )
    }

    // Al retirar la hoja (null) y colocar una nueva, vuelve a disparar limpiamente
    assertFalse(tracker.record(null, nowMs = 6200L, requireSceneChangeAfterTrigger = true))
    assertFalse(tracker.isWaitingForNextPage)
    assertFalse(tracker.record(sheetA, nowMs = 6500L, requireSceneChangeAfterTrigger = true))
    assertFalse(tracker.record(sheetA, nowMs = 6750L, requireSceneChangeAfterTrigger = true))
    assertTrue("Debe capturar la nueva hoja tras retirarla", tracker.record(sheetA, nowMs = 7000L, requireSceneChangeAfterTrigger = true))
  }

  @Test
  fun modoLoteValidaLimitesSegurosYDescartaBorradoresEnDisco() {
    val (vm, repo) = createViewModel()
    val engine = AndroidLocalFallbackEngine(context.cacheDir)
    val ops = ScanBatchOperations(engine, repo, DevicePerformanceProfile(false, 1600, 82, false))

    vm.addImageBytesToScanBatch(createJpeg(160, 200, Color.WHITE))
    settleUntil { vm.uiState.value.scannedPages.size == 1 && !vm.uiState.value.isBusy }
    val page = vm.uiState.value.scannedPages.first()
    assertTrue(File(page.processedJpegPath).exists())

    // Modo Cédula con 1 página debe devolver fallo controlado en vez de IndexOutOfBoundsException
    val idErr = runBlocking { ops.buildPdfBytesFromBatch(listOf(page), idCardMode = true, PdfExportProfile.EQUILIBRADA) }
    assertTrue(idErr.isFailure)
    assertTrue(idErr.exceptionOrNull()?.message.orEmpty().contains("2 páginas"))

    // Limpiar lote borra estado y archivos temporales en disco
    vm.performBatchAction(BatchScanAction.ClearBatch)
    settleUntil { vm.uiState.value.scannedPages.isEmpty() && !File(page.processedJpegPath).exists() }
    assertTrue(vm.uiState.value.scannedPages.isEmpty())
    assertFalse(File(page.processedJpegPath).exists())
  }

  @Test
  fun flujoUi360dpModoLoteMuestraTiraVivaChipsAccesibles48dpYGuardiaSalida() {
    val (vm, _) = createViewModel()
    vm.addImageBytesToScanBatch(createJpeg(160, 220, Color.WHITE))
    vm.addImageBytesToScanBatch(createJpeg(160, 220, Color.LTGRAY))
    settleUntil { vm.uiState.value.scannedPages.size == 2 && !vm.uiState.value.isBusy }

    val pages = vm.uiState.value.scannedPages
    val thumbLoader = PdfThumbnailLoader()
    composeRule.setContent {
      NextScanTheme {
        ScannerScreen(
          scannedPages = pages,
          activeFilter = ScanFilterMode.MODO_LENTE_DIFICIL,
          exportProfile = PdfExportProfile.EQUILIBRADA,
          opticalAdvice = "",
          isBusy = false,
          thumbnailLoader = thumbLoader,
          isWideLayout = false,
          batchModeEnabled = true,
          pendingBatchCaptures = 0,
          onBack = {},
          onSelectFilter = {},
          onSelectExportProfile = {},
          onCapturedImageBytes = {},
          onImportFromGallery = {},
          onReprocessPage = { _, _, _ -> },
          onMovePage = { _, _ -> },
          onRemovePage = {},
          onExportPdf = { _, _ -> },
          onCameraError = {},
        )
      }
    }

    // Todos los chips de modo y filtro deben cumplir accesibilidad >= 48 dp
    listOf("chip_modo_lote", "chip_autocaptura", "chip_modo_libro", "chip_filtro_modo_lente_dificil", "btn_lote_listo_pdf").forEach { tag ->
      composeRule.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }
    composeRule.onNodeWithTag("tira_lote_vivo").assertIsDisplayed()
    composeRule.onNodeWithTag("filmstrip_page_1").assertIsDisplayed()
    composeRule.onNodeWithTag("filmstrip_page_2").assertIsDisplayed()

    // Al pulsar atrás con páginas sin guardar, protege el lote y permite abrir la revisión
    composeRule.onNodeWithTag("btn_volver_documentos").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_salir_revisar_lote").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("btn_lote_anadir_mas").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_lote_filtro_masivo").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_guardar_pdf").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_modo_cedula").assertIsDisplayed()
  }
}
