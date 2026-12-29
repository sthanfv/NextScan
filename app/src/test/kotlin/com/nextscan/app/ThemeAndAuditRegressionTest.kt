package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.NextScanThemeController
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.core.SobelEdgeDetector
import com.nextscan.app.core.ThemeModePreference
import com.nextscan.app.core.ThemePreferences
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.LocalDocumentImageProcessor
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.theme.LocalIsDarkTheme
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.BatchScanAction
import com.nextscan.app.ui.viewmodel.NextScanUiState
import com.nextscan.app.ui.viewmodel.ScanBatchOperations
import com.nextscan.app.ui.viewmodel.ScanBatchQueueCoordinator
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
 * Suite de regresión para el selector dinámico de tema oscuro Material 3 (galería y escáner)
 * y todas las correcciones visuales, técnicas, ópticas y lógicas de la auditoría completa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ThemeAndAuditRegressionTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun preferenciasDeTemaPersistenYSeRecuperanAnteValoresCorruptos() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    ctx.getSharedPreferences("nextscan_appearance", Context.MODE_PRIVATE).edit().clear().commit()

    assertEquals(ThemeModePreference.SYSTEM, ThemePreferences.getThemeMode(ctx))
    assertTrue(ThemePreferences.isDynamicColorEnabled(ctx))

    ThemePreferences.setThemeMode(ctx, ThemeModePreference.DARK)
    ThemePreferences.setDynamicColorEnabled(ctx, false)
    assertEquals(ThemeModePreference.DARK, ThemePreferences.getThemeMode(ctx))
    assertFalse(ThemePreferences.isDynamicColorEnabled(ctx))

    assertTrue(ThemeModePreference.DARK.resolveDarkTheme(systemInDarkTheme = false))
    assertFalse(ThemeModePreference.LIGHT.resolveDarkTheme(systemInDarkTheme = true))
    assertEquals(ThemeModePreference.LIGHT, ThemeModePreference.toggledFrom(currentlyDark = true))
    assertEquals(ThemeModePreference.DARK, ThemeModePreference.toggledFrom(currentlyDark = false))

    ctx.getSharedPreferences("nextscan_appearance", Context.MODE_PRIVATE)
      .edit()
      .putString("theme_mode", "modo_corrupto_xyz")
      .commit()
    assertEquals(ThemeModePreference.SYSTEM, ThemePreferences.getThemeMode(ctx))
  }

  @Test
  fun alternanciaDinamicaDeTemaMaterial3EnGaleriaYAjustesCumple48Dp() {
    var mode by mutableStateOf(ThemeModePreference.LIGHT)
    var dynamicEnabled by mutableStateOf(false)
    var observedDark = false
    var observedBgLuminance = 1f

    composeRule.setContent {
      val isDark = mode.resolveDarkTheme(systemInDarkTheme = false)
      val controller =
        NextScanThemeController(
          themeMode = mode,
          dynamicColorEnabled = dynamicEnabled,
          isDarkTheme = isDark,
          supportsDynamicColor = true,
          onToggleDarkTheme = { mode = ThemeModePreference.toggledFrom(isDark) },
          onSelectThemeMode = { mode = it },
          onToggleDynamicColor = { dynamicEnabled = it },
        )
      NextScanTheme(darkTheme = isDark, dynamicColor = dynamicEnabled, glassTier = GlassTier.FLAT, themeController = controller) {
        observedDark = LocalIsDarkTheme.current
        observedBgLuminance = MaterialTheme.colorScheme.background.luminance()
        DocumentsLibraryScreen(
          documents = emptyList(),
          selectedMergeIds = emptySet(),
          thumbnailLoader = PdfThumbnailLoader(),
          isWideLayout = false,
          onImportPdf = {},
          onOpenViewer = {},
          onOpenEditor = {},
          onToggleMerge = {},
          onMergeSelected = {},
          onExportSaf = {},
          onShare = {},
          onDelete = {},
        )
      }
    }
    composeRule.waitForIdle()
    assertFalse("Debe iniciar en tema claro", observedDark)
    assertTrue("El fondo claro debe tener luminancia alta (>0.7)", observedBgLuminance > 0.7f)

    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    val toggleNode = composeRule.onNodeWithTag("btn_tema_biblioteca").assertIsDisplayed()
    val size = toggleNode.fetchSemanticsNode().size
    assertTrue("Botón de tema en biblioteca debe medir >= 48 dp de alto", size.height >= minTouchPx - 1f)
    assertTrue("Botón de tema en biblioteca debe medir >= 48 dp de ancho", size.width >= minTouchPx - 1f)

    toggleNode.performClick()
    composeRule.waitForIdle()
    assertTrue("Al pulsar el botón debe cambiar a tema oscuro", observedDark)
    assertTrue("El fondo oscuro debe tener luminancia baja (<0.2)", observedBgLuminance < 0.2f)

    // Abrir hoja de ajustes y verificar chips de tema y switch de color dinámico
    composeRule.onNodeWithTag("btn_ajustes_app").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chip_tema_light").assertIsDisplayed().assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertFalse("Seleccionar chip Claro debe restaurar tema claro", observedDark)

    composeRule.onNodeWithTag("switch_color_dinamico")
      .assertIsDisplayed()
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("El interruptor de color dinámico Material You debe activarse", dynamicEnabled)
  }

  @Test
  fun escanerPermiteAlternarTemaOscuroYDescartarLoteDesdeDialogoDeSalida() {
    var mode by mutableStateOf(ThemeModePreference.DARK)
    var observedDark = true
    var discarded = false
    var exited = false
    val fakePage =
      ScannedPageItem(
        id = "p1",
        rawImagePath = "/tmp/fake_raw.jpg",
        processedJpegPath = "/tmp/fake_proc.jpg",
        quad = DocumentQuadModel(),
        filterMode = ScanFilterMode.DOCUMENTO_COLOR,
      )

    composeRule.setContent {
      val isDark = mode.resolveDarkTheme(systemInDarkTheme = false)
      val controller =
        NextScanThemeController(
          themeMode = mode,
          dynamicColorEnabled = false,
          isDarkTheme = isDark,
          onToggleDarkTheme = { mode = ThemeModePreference.toggledFrom(isDark) },
          onSelectThemeMode = { mode = it },
        )
      NextScanTheme(darkTheme = isDark, glassTier = GlassTier.FLAT, themeController = controller) {
        observedDark = LocalIsDarkTheme.current
        ScannerScreen(
          scannedPages = listOf(fakePage),
          activeFilter = ScanFilterMode.DOCUMENTO_COLOR,
          exportProfile = PdfExportProfile.EQUILIBRADA,
          opticalAdvice = "",
          isBusy = false,
          thumbnailLoader = PdfThumbnailLoader(),
          isWideLayout = false,
          onBack = { exited = true },
          onSelectFilter = {},
          onSelectExportProfile = {},
          onCapturedImageBytes = {},
          onImportFromGallery = {},
          onReprocessPage = { _, _, _ -> },
          onMovePage = { _, _ -> },
          onRemovePage = {},
          onExportPdf = { _, _ -> },
          onCameraError = {},
          onBatchAction = { action -> if (action == BatchScanAction.ClearBatch) discarded = true },
        )
      }
    }
    composeRule.waitForIdle()
    assertTrue(observedDark)

    val scannerThemeBtn = composeRule.onNodeWithTag("btn_tema_escaner").assertIsDisplayed()
    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    assertTrue(scannerThemeBtn.fetchSemanticsNode().size.height >= minTouchPx - 1f)
    scannerThemeBtn.performClick()
    composeRule.waitForIdle()
    assertFalse("El botón de tema en el escáner debe alternar a modo claro", observedDark)

    // Salir con páginas en lote debe abrir el diálogo con la opción «Descartar»
    composeRule.onNodeWithTag("btn_volver_documentos").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_salir_descartar_lote").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertTrue("El botón Descartar debe emitir BatchScanAction.ClearBatch", discarded)
    assertTrue("El botón Descartar debe salir del escáner", exited)
  }

  @Test
  fun carpetaPersonalizadaObsoletaSeRestableceAutomaticamenteEnBiblioteca() {
    var docs by mutableStateOf(
      listOf(
        PdfDocumentEntry("d1", "Factura.pdf", "/tmp/f.pdf", 1, 1024L, 1_000L, folder = "Impuestos"),
      ),
    )
    var selectedFolder by mutableStateOf("Impuestos")

    composeRule.setContent {
      NextScanTheme(darkTheme = false) {
        DocumentsLibraryScreen(
          documents = docs,
          selectedMergeIds = emptySet(),
          thumbnailLoader = PdfThumbnailLoader(),
          isWideLayout = false,
          selectedFolder = selectedFolder,
          onSelectFolder = { selectedFolder = it },
          onImportPdf = {},
          onOpenViewer = {},
          onOpenEditor = {},
          onToggleMerge = {},
          onMergeSelected = {},
          onExportSaf = {},
          onShare = {},
          onDelete = {},
        )
      }
    }
    composeRule.waitForIdle()
    assertEquals("Impuestos", selectedFolder)

    // Al eliminar el único documento de «Impuestos», la carpeta obsoleta debe limpiarse sola
    docs = emptyList()
    composeRule.waitForIdle()
    assertEquals("", selectedFolder)
  }

  @Test
  fun binarizacionAdaptativaBlancoYNegroPreservaPapelInteriorYTintaOscura() {
    val w = 128
    val h = 128
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    // Papel gris interior (luma ~ 145) que el antiguo contraste global 2.4 volvía 100% negro
    bmp.eraseColor(AndroidColor.rgb(145, 145, 145))
    // Franja de tinta oscura (luma = 45) en el centro
    for (y in 56 until 72) {
      for (x in 24 until 104) {
        bmp.setPixel(x, y, AndroidColor.rgb(45, 45, 45))
      }
    }

    val processed = LocalDocumentImageProcessor.applyDocumentFilter(bmp, ScanFilterMode.DOCUMENTO_BLANCO_NEGRO)
    val paperLuma = AndroidColor.red(processed.getPixel(12, 12))
    val inkLuma = AndroidColor.red(processed.getPixel(64, 64))
    assertTrue("El papel bajo luz interior debe quedar blanco limpio (>= 220), obtuvo $paperLuma", paperLuma >= 220)
    assertTrue("La tinta debe quedar oscura y legible (<= 40), obtuvo $inkLuma", inkLuma <= 40)
    processed.recycle()
    bmp.recycle()
  }

  @Test
  fun diagnosticoOpticoPorPercentilesResistePixelesAtipicosExtremos() {
    val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.rgb(130, 130, 130))
    // 1 píxel blanco puro y 1 negro puro que antes engañaban al cálculo max-min = 255
    bmp.setPixel(0, 0, AndroidColor.WHITE)
    bmp.setPixel(63, 63, AndroidColor.BLACK)

    val diag = LocalDocumentImageProcessor.inspectOpticalBitmap(bmp)
    assertTrue("Una escena casi plana con 2 píxeles extremos debe detectarse con poco contraste", diag.isHazyOrBlurry)
    assertTrue("El contraste efectivo p95-p5 debe ser bajo (< 30), obtuvo ${diag.effectiveContrast}", diag.effectiveContrast < 30f)
    bmp.recycle()
  }

  @Test
  fun detectorSobelRechazaCuadrilaterosCruzadosYDegenerados() {
    val validRect =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0.1f, 0.1f),
        topRight = NormalizedCorner(0.9f, 0.1f),
        bottomRight = NormalizedCorner(0.9f, 0.9f),
        bottomLeft = NormalizedCorner(0.1f, 0.9f),
      )
    val butterfly =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0.1f, 0.1f),
        topRight = NormalizedCorner(0.9f, 0.9f),
        bottomRight = NormalizedCorner(0.9f, 0.1f),
        bottomLeft = NormalizedCorner(0.1f, 0.9f),
      )
    val collinear =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0.1f, 0.5f),
        topRight = NormalizedCorner(0.4f, 0.5f),
        bottomRight = NormalizedCorner(0.7f, 0.5f),
        bottomLeft = NormalizedCorner(0.9f, 0.5f),
      )

    assertTrue("Rectángulo convexo válido debe aceptarse", SobelEdgeDetector.isStrictlyConvexQuad(validRect))
    assertFalse("Cuadrilátero cruzado tipo mariposa debe rechazarse", SobelEdgeDetector.isStrictlyConvexQuad(butterfly))
    assertFalse("Cuadrilátero colineal degenerado debe rechazarse", SobelEdgeDetector.isStrictlyConvexQuad(collinear))
  }

  @Test
  fun rotarPagina90ConservaElRecortePersonalizadoRotadoEnLugarDeBorrarlo() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)
    val perf =
      DevicePerformanceProfile(
        isLowRamTier = false,
        recommendedMaxScanSidePx = 1200,
        recommendedJpegQuality = 85,
        enableGpuGlassEffect = false,
      )
    val ops = ScanBatchOperations(engine, repo, perf, ProcessingScheduler(perf))

    val sampleBmp = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
    val jpgBytes = ByteArrayOutputStream().also { sampleBmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    sampleBmp.recycle()

    val rawFile = File(ctx.cacheDir, "test_rot_raw_${System.nanoTime()}.jpg").apply { writeBytes(jpgBytes) }
    val procFile = File(ctx.cacheDir, "test_rot_proc_${System.nanoTime()}.jpg").apply { writeBytes(jpgBytes) }
    try {
      val customQuad =
        DocumentQuadModel(
          topLeft = NormalizedCorner(0.10f, 0.20f),
          topRight = NormalizedCorner(0.80f, 0.20f),
          bottomRight = NormalizedCorner(0.80f, 0.90f),
          bottomLeft = NormalizedCorner(0.10f, 0.90f),
        )
      val page = ScannedPageItem("rot1", rawFile.absolutePath, procFile.absolutePath, customQuad, ScanFilterMode.DOCUMENTO_COLOR)
      val rotated = ops.rotatePage90(page).getOrThrow()

      assertFalse("El recorte rotado no debe resetearse al marco completo por defecto", rotated.quad == DocumentQuadModel())
      // Rotación 90° CW de (x, y) -> (1 - y, x); el nuevo topLeft proviene del antiguo bottomLeft (0.10, 0.90) -> (0.10, 0.10)
      assertEquals(0.10f, rotated.quad.topLeft.x, 0.01f)
      assertEquals(0.10f, rotated.quad.topLeft.y, 0.01f)
    } finally {
      rawFile.delete()
      procFile.delete()
    }
  }

  @Test
  fun limpiarLoteInvalidaCapturasEnVueloParaEvitarPaginasZombi() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val perf =
      DevicePerformanceProfile(
        isLowRamTier = false,
        recommendedMaxScanSidePx = 800,
        recommendedJpegQuality = 85,
        enableGpuGlassEffect = false,
      )
    val started = CountDownLatch(1)
    val gate = CountDownLatch(1)
    val delegate = AndroidLocalFallbackEngine(ctx.cacheDir)
    val slowEngine =
      object : NativeScanEngine by delegate {
        override fun processDocumentPage(
          inputBytes: ByteArray,
          quad: DocumentQuadModel,
          filterMode: ScanFilterMode,
          maxSidePx: Int,
          jpegQuality: Int,
        ): Result<ByteArray> {
          started.countDown()
          gate.await(3, TimeUnit.SECONDS)
          return delegate.processDocumentPage(inputBytes, quad, filterMode, maxSidePx, jpegQuality)
        }
      }
    val repo = DocumentVaultRepository(ctx, slowEngine)
    val ops = ScanBatchOperations(slowEngine, repo, perf, ProcessingScheduler(perf))
    val uiState = MutableStateFlow(NextScanUiState())
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val coordinator = ScanBatchQueueCoordinator(scope, ops, repo, uiState) { _, _ -> }

    try {
      val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
      val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
      bmp.recycle()

      coordinator.enqueueCapture(jpg, ScanFilterMode.ORIGINAL, bookModeOverride = false)
      assertTrue("La captura debe iniciar procesamiento", started.await(3, TimeUnit.SECONDS))
      // El usuario descarta el lote mientras la captura aún se procesa
      coordinator.resolveBatchTask(BatchScanAction.ClearBatch)
      gate.countDown()

      var waited = 0
      while (coordinator.currentPendingCount() > 0 && waited < 60) {
        delay(25)
        waited++
      }
      assertEquals(0, coordinator.currentPendingCount())
      assertTrue("Una captura previa a ClearBatch jamás debe reaparecer como página zombi", uiState.value.scannedPages.isEmpty())
    } finally {
      gate.countDown()
      coordinator.close()
      scope.cancel()
    }
  }
}
