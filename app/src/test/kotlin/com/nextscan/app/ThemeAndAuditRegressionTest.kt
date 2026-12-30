package com.nextscan.app

import android.content.Context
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
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.NextScanThemeController
import com.nextscan.app.core.ThemeModePreference
import com.nextscan.app.core.ThemePreferences
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.theme.LocalIsDarkTheme
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.BatchScanAction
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
}
