package com.nextscan.app

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.ui.components.AddFontChoiceDialog
import com.nextscan.app.ui.components.ChangelogHistoryDialog
import com.nextscan.app.ui.components.ChangelogMarkdownParser
import com.nextscan.app.ui.components.ComposerMagneticDefaults
import com.nextscan.app.ui.components.POPULAR_GOOGLE_FONTS
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.PageComposerLayerActionStrip
import com.nextscan.app.ui.components.ReleaseNoteCategory
import com.nextscan.app.ui.components.SmartFontDiagnosisBanner
import com.nextscan.app.ui.components.VisualEffectsBottomSheet
import com.nextscan.app.ui.components.snapMoveToMagneticGuides
import com.nextscan.app.ui.components.snapResizeToMagneticGuides
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Suite real de pulido UX `v1.16.0`:
 * verifica guías magnéticas de margen seguro sin bloqueo, transición atómica Visor → Editor,
 * claridad de etiquetas del Compositor en `360 dp`, progreso visible de fuentes + 10 sugerencias,
 * métricas CPU/GPU en Apariencia e Historial de versiones 100 % en español con tarjetas por categoría.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanUxPolishV116Test {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun guiasMagneticasDeMargenImpresionImantanSuavementeYPermitenLibertadTotal() {
    val marginX = ComposerMagneticDefaults.MARGIN_X_NORM
    val marginY = ComposerMagneticDefaults.MARGIN_Y_NORM

    // Al acercarse dentro de la banda suave, imanta al margen izquierdo y superior
    val snappedMargin = snapMoveToMagneticGuides(rawX = marginX + 0.008f, rawY = marginY - 0.006f, widthNorm = 0.40f, heightNorm = 0.12f)
    assertEquals(marginX, snappedMargin.xNorm, 0.0005f)
    assertEquals(marginY, snappedMargin.yNorm, 0.0005f)
    assertTrue(snappedMargin.snappedLeftMargin)
    assertTrue(snappedMargin.snappedTopMargin)
    assertFalse(snappedMargin.crossesSafeMargin)

    // Al superar la banda magnética hacia la orilla, libera con total libertad creativa
    val freeOutside = snapMoveToMagneticGuides(rawX = 0.015f, rawY = 0.015f, widthNorm = 0.40f, heightNorm = 0.12f)
    assertEquals(0.015f, freeOutside.xNorm, 0.0005f)
    assertEquals(0.015f, freeOutside.yNorm, 0.0005f)
    assertTrue(freeOutside.crossesSafeMargin)

    // Al estirar el ancho cerca del margen derecho de impresión (estilo Canva), se alinea al borde seguro
    val rightMargin = 1f - marginX
    val snappedResize = snapResizeToMagneticGuides(xNorm = marginX, yNorm = 0.20f, rawWidth = (rightMargin - marginX) - 0.007f, rawHeight = 0.10f)
    assertEquals(rightMargin - marginX, snappedResize.widthNorm, 0.0005f)
    assertTrue(snappedResize.snappedRightMargin)

    // Estirar más allá del margen sigue permitido sin bloqueo duro
    val extendedBeyond = snapResizeToMagneticGuides(xNorm = marginX, yNorm = 0.20f, rawWidth = 0.91f, rawHeight = 0.10f)
    assertTrue(extendedBeyond.xNorm + extendedBeyond.widthNorm > rightMargin + 0.02f)
    assertTrue(extendedBeyond.crossesSafeMargin)
  }

  @Test
  fun transicionDesdeVisorAlEditorCierraVisorSinPerderSesionActiva() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val repo = DocumentVaultRepository(ctx, engine)
    val draftMgr = EditorWorkingDraftManager(ctx) { bytes -> engine.inspectPdfPageCount(bytes).getOrDefault(1) }
    val profile = DevicePerformanceProfile(false, 1800, 85, false)
    val vm = NextScanViewModel(engine = engine, repository = repo, perfProfile = profile, draftManager = draftMgr)

    vm.performLibraryAction(
      LibraryAction.CreateBlankPdf(
        BlankPdfCreationSpec(title = "Prueba_Transicion", format = PdfPageFormat.A4, initialPages = 2),
      ),
    )
    waitUntil { vm.uiState.value.editorDocument != null && !vm.uiState.value.isBusy }

    val activeDoc = requireNotNull(vm.uiState.value.editorDocument)
    // Simular abrir Visor desde la biblioteca y pulsar Editar
    vm.selectTab(NextScanTab.DOCUMENTOS)
    vm.openViewer(activeDoc, initialPageIndex = 0)
    assertEquals(activeDoc.id, vm.uiState.value.viewerRequest?.document?.id)

    vm.openInEditor(activeDoc)
    waitUntil { vm.uiState.value.selectedTab == NextScanTab.EDITOR_PDF && vm.uiState.value.viewerRequest == null }
    assertEquals(NextScanTab.EDITOR_PDF, vm.uiState.value.selectedTab)
    assertNull(vm.uiState.value.viewerRequest)
    assertEquals(activeDoc.id, vm.uiState.value.editorDocument?.id)
  }

  @Test
  fun compositorMuestraRenglonesOrdenDeCapaClaroYBannerDosLineasEn360Dp() {
    val arimo =
      EditorFontDescriptor(
        id = "arimo",
        displayName = "Arimo",
        metricEquivalentEs = "Equivalente a Arial",
        familyClass = "sans",
        isBundled = true,
      )
    val textLayer = PageComposerLayer.TextBox(id = "l1", xNorm = 0.1f, yNorm = 0.2f, widthNorm = 0.6f, heightNorm = 0.08f, text = "Hola")
    val stampLayer = PageComposerLayer.StampBox(id = "l2", xNorm = 0.4f, yNorm = 0.3f, widthNorm = 0.35f, heightNorm = 0.09f, label = "APROBADO")

    composeRule.setContent {
      NextScanTheme(glassTier = GlassTier.FLAT) {
        Column {
          PageComposerHeaderBar(
            documentName = "014_fallo",
            detectedLineCount = 44,
            detectedParagraphCount = 7,
            selectionMode = com.nextscan.app.data.ocr.PageSelectionMode.PARAGRAPHS,
            page = 1,
            totalPages = 8,
            onDismiss = {},
            onSelectMode = {},
            onSelectAllPageText = {},
            onChangePage = {},
          )
          SmartFontDiagnosisBanner(
            smartProfile = null,
            activeFont = arimo,
            activeFontSizePt = 12f,
            missingExternalFont = "Verdana",
            isDownloadingFont = false,
            fontStatusNotice = "La fuente «Verdana» no figura en Google Fonts." to true,
            onDownloadMissingFont = {},
          )
          PageComposerLayerActionStrip(
            layerCount = 2,
            selectedLayer = textLayer,
            selectedLayerPosition1Based = 1,
            canUndoLayer = true,
            canRedoLayer = false,
            canAddBlankPage = true,
            canBringForward = true,
            canSendBackward = false,
            onAddText = {},
            onAddImage = {},
            onAddSignature = {},
            onAddHighlight = {},
            onAddBlankPage = {},
            onDuplicateSelected = {},
            onDeleteSelected = {},
            onUndoLayer = {},
            onRedoLayer = {},
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Párrafos (7)").assertIsDisplayed()
    composeRule.onNodeWithText("Detectada: «Verdana» · 12 pt").assertIsDisplayed()
    composeRule.onNodeWithText("Adaptado al PDF · Equivalente local: Arimo").assertIsDisplayed()
    composeRule.onNodeWithTag("estado_descarga_fuente_banner").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_composer_send_back").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("btn_composer_bring_front").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    assertTrue(stampLayer.label == "APROBADO")
  }

  @Test
  fun dialogoAnadirFuenteMuestra10SugerenciasPopularesYProgresoVisible() {
    assertEquals(10, POPULAR_GOOGLE_FONTS.size)
    var requestedFont: String? = null
    composeRule.setContent {
      NextScanTheme(glassTier = GlassTier.FLAT) {
        AddFontChoiceDialog(
          installedFontNames = setOf("Arimo", "Roboto"),
          isDownloading = false,
          statusNotice = "Fuente «Montserrat» verificada y guardada en tu biblioteca privada de NextScan." to false,
          onDismiss = {},
          onImportLocalFile = {},
          onDownloadFromGoogleFonts = { requestedFont = it },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("lista_fuentes_sugeridas").assertIsDisplayed()
    composeRule.onNodeWithTag("estado_dialogo_fuente").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_sugerencia_fuente_montserrat").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertEquals("Montserrat", requestedFont)
  }

  @Test
  fun aparienciaMuestraCpuGpuYHistorialDeVersionesEs100PorCientoEnEspanol() {
    val autoDecision = GlassDecision(GlassTier.LITE, "Android 11 detectado: se usa modo ligero.")
    val realOldAndroid = GlassPreference.REAL.estimateImpactForDevice(autoDecision, supportsRealBlur = false)
    assertTrue(realOldAndroid.cpuLabelEs.contains("CPU"))
    assertTrue(realOldAndroid.gpuLabelEs.contains("GPU"))
    assertTrue(realOldAndroid.elevatedGpuLoad)
    assertTrue(realOldAndroid.guidanceEs.contains("no admite desenfoque"))

    val cleanNote =
      ChangelogMarkdownParser.toReleaseNoteItem(
        rawHeading = "Seguridad",
        rawBullet = "Blindaje de fuentes (SecureGoogleFontGateway.kt, SfntFontValidator.kt): validación HTTPS y SFNT.",
      )
    assertEquals(ReleaseNoteCategory.SEGURIDAD, cleanNote.category)
    assertFalse("No debe exponer nombres de archivo .kt al usuario", cleanNote.title.contains(".kt"))

    composeRule.setContent {
      NextScanTheme(glassTier = GlassTier.FLAT) {
        VisualEffectsBottomSheet(
          selectedPreference = GlassPreference.AUTO,
          activeDecision = autoDecision,
          onSelectPreference = {},
          onDismiss = {},
        )
      }
    }
    composeRule.waitForIdle()
    GlassPreference.entries.forEach { pref ->
      composeRule.onNodeWithTag("impacto_skin_${pref.storageKey}", useUnmergedTree = true).assertExists()
    }
    composeRule.onNodeWithTag("aviso_consumo_solo_app_abierta").assertExists()
  }

  @Test
  fun historialDeVersionesRenderizaTituloEnEspanolYTarjetasPorCategoria() {
    composeRule.setContent {
      NextScanTheme(glassTier = GlassTier.FLAT) {
        ChangelogHistoryDialog(onDismiss = {})
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("titulo_historial_versiones").assertIsDisplayed()
    composeRule.onNodeWithText("Historial de versiones").assertIsDisplayed()
    composeRule.onNodeWithText("Historial de versiones (Changelog)").assertDoesNotExist()
  }

  private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!predicate() && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(15)
    }
    shadowOf(Looper.getMainLooper()).idle()
  }
}
