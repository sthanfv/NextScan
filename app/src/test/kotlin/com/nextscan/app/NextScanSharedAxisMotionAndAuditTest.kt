package com.nextscan.app

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.RecoverableDraftInfo
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.screens.ScannerScreen
import com.nextscan.app.ui.theme.MotionPerformanceTier
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.rememberReducedMotionEnabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias y de integración Compose UI para el sistema **Material 3 Shared Axis**
 * (`NextScanMotion`) y la auditoría de ciclo de vida en Escáner y Galería de NextScan.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class NextScanSharedAxisMotionAndAuditTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun tokensYDesplazamientoSharedAxisSonDeterministasYSeguros() {
    assertEquals(300, NextScanMotion.SHARED_AXIS_DURATION_MS)
    assertEquals(90, NextScanMotion.SHARED_AXIS_FADE_OUT_MS)
    assertEquals(210, NextScanMotion.SHARED_AXIS_FADE_IN_MS)
    assertEquals(90, NextScanMotion.SHARED_AXIS_FADE_IN_DELAY_MS)
    assertEquals(0, NextScanMotion.slideOffsetPx(0, 1))
    assertEquals(0, NextScanMotion.slideOffsetPx(-120, 1))
    assertEquals(0, NextScanMotion.slideOffsetPx(1000, 0))
    assertEquals(120, NextScanMotion.slideOffsetPx(1000, 1))
    assertEquals(-120, NextScanMotion.slideOffsetPx(1000, -1))
    assertNotNull(NextScanMotion.sharedAxisXTransform(forward = true, reducedMotion = false))
    assertNotNull(NextScanMotion.sharedAxisXTransform(forward = false, reducedMotion = true))
    assertNotNull(NextScanMotion.sharedAxisYTransform(forward = true, reducedMotion = false))
    assertNotNull(NextScanMotion.sharedAxisZTransform(forward = false, reducedMotion = false))
    assertNotNull(NextScanMotion.sharedAxisYEnter(fromBottom = false, reducedMotion = true))
    assertNotNull(NextScanMotion.sharedAxisYExit(toTop = true, reducedMotion = true))
    assertNotNull(NextScanMotion.sharedAxisZEnter(reducedMotion = true))
    assertNotNull(NextScanMotion.sharedAxisZExit(reducedMotion = true))
    // Perfil gama baja / ahorro energético y desactivación de SizeTransform en contenedores fijos
    assertEquals(MotionPerformanceTier.FULL, NextScanMotion.resolvePerformanceTier(false, false, false))
    assertEquals(MotionPerformanceTier.LOW_END, NextScanMotion.resolvePerformanceTier(false, true, false))
    assertEquals(MotionPerformanceTier.LOW_END, NextScanMotion.resolvePerformanceTier(false, false, true))
    assertEquals(MotionPerformanceTier.INSTANT, NextScanMotion.resolvePerformanceTier(true, true, true))
    assertEquals(300L, NextScanMotion.transitionDurationMs(MotionPerformanceTier.FULL))
    assertEquals(180L, NextScanMotion.transitionDurationMs(MotionPerformanceTier.LOW_END))
    assertEquals(0L, NextScanMotion.transitionDurationMs(MotionPerformanceTier.INSTANT))
    assertEquals(60, NextScanMotion.slideOffsetPx(1000, 1, NextScanMotion.LOW_END_SHARED_AXIS_SLIDE_FRACTION))
    val fixedX = NextScanMotion.sharedAxisXTransform(true, performanceTier = MotionPerformanceTier.LOW_END, useSizeTransform = false)
    val fixedY = NextScanMotion.sharedAxisYTransform(false, performanceTier = MotionPerformanceTier.LOW_END, useSizeTransform = false)
    val fixedZ = NextScanMotion.sharedAxisZTransform(true, performanceTier = MotionPerformanceTier.LOW_END, useSizeTransform = false)
    assertNull(fixedX.sizeTransform)
    assertNull(fixedY.sizeTransform)
    assertNull(fixedZ.sizeTransform)
    assertNotNull(NextScanMotion.sharedAxisYEnter(performanceTier = MotionPerformanceTier.LOW_END))
    assertNotNull(NextScanMotion.sharedAxisYExit(performanceTier = MotionPerformanceTier.LOW_END))
  }

  @Test
  fun bibliotecaTransicionaEntreVacioListaCuadriculaYSeleccionSinDuplicados() {
    val thumbLoader = PdfThumbnailLoader()
    val sampleDoc =
      PdfDocumentEntry(
        id = "doc-1",
        displayName = "Contrato_2026",
        filePath = "/tmp/nonexistent.pdf",
        pageCount = 2,
        sizeBytes = 2048L,
        updatedAtMs = System.currentTimeMillis(),
        folder = "Contratos",
      )
    val sampleDraft =
      RecoverableDraftInfo(
        sourceDocId = "doc-1",
        sourceDisplayName = "Contrato_2026",
        sourceFilePath = "/tmp/nonexistent.pdf",
        sourceFolder = "Contratos",
        draftFilePath = "/tmp/nonexistent_draft.pdf",
        pageCount = 2,
        sizeBytes = 2048L,
        updatedAtMs = System.currentTimeMillis(),
        editStepCount = 1,
      )

    var docs by mutableStateOf<List<PdfDocumentEntry>>(emptyList())
    var wide by mutableStateOf(false)
    var selectedIds by mutableStateOf<Set<String>>(emptySet())
    var draft by mutableStateOf<RecoverableDraftInfo?>(null)

    composeRule.setContent {
      NextScanTheme {
        DocumentsLibraryScreen(
          documents = docs,
          selectedMergeIds = selectedIds,
          thumbnailLoader = thumbLoader,
          isWideLayout = wide,
          recoverableDraft = draft,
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
    composeRule.onNodeWithTag("doc_card_doc-1").assertDoesNotExist()
    composeRule.onNodeWithTag("btn_lote_compartir").assertDoesNotExist()

    // Transición EMPTY -> LIST + aparición del banner de borrador (Shared Axis Z + Y)
    composeRule.runOnIdle {
      docs = listOf(sampleDoc)
      draft = sampleDraft
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("doc_card_doc-1").assertIsDisplayed()
    assertEquals(1, composeRule.onAllNodesWithTag("doc_card_doc-1").fetchSemanticsNodes().size)

    // Transición LIST -> GRID (Shared Axis X) + barra de selección múltiple (Shared Axis Y)
    composeRule.runOnIdle {
      wide = true
      selectedIds = setOf("doc-1")
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("doc_card_doc-1").assertIsDisplayed()
    composeRule.onNodeWithTag("txt_conteo_seleccion_lote").assertIsDisplayed()
    assertEquals(1, composeRule.onAllNodesWithTag("doc_card_doc-1").fetchSemanticsNodes().size)

    // Retorno GRID -> EMPTY limpiando borrador y selección sin estados atascados
    composeRule.runOnIdle {
      selectedIds = emptySet()
      draft = null
      docs = emptyList()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("doc_card_doc-1").assertDoesNotExist()
    composeRule.onNodeWithTag("txt_conteo_seleccion_lote").assertDoesNotExist()
  }

  @Test
  fun escanerInactivoBloqueaAccionesDuranteTransicionDeSalida() {
    val thumbLoader = PdfThumbnailLoader()
    var backClicks = 0
    var filterClicks = 0
    var galleryClicks = 0
    var batchToggles = 0
    var bookToggles = 0
    var autoToggles = 0
    var cancelRetakeClicks = 0
    var isActive by mutableStateOf(false)
    val page1 =
      ScannedPageItem(
        id = "p-1",
        rawImagePath = "/tmp/no_such_raw.jpg",
        processedJpegPath = "/tmp/no_such_page.jpg",
        quad = DocumentQuadModel(),
        filterMode = ScanFilterMode.DOCUMENTO_BLANCO_NEGRO,
      )

    composeRule.setContent {
      NextScanTheme {
        ScannerScreen(
          scannedPages = listOf(page1),
          activeFilter = ScanFilterMode.DOCUMENTO_BLANCO_NEGRO,
          exportProfile = PdfExportProfile.EQUILIBRADA,
          opticalAdvice = "Sostén firme el documento",
          isBusy = false,
          thumbnailLoader = thumbLoader,
          isWideLayout = false,
          retakingPageId = "p-1",
          isActiveTab = isActive,
          onBack = { backClicks++ },
          onSelectFilter = { filterClicks++ },
          onSelectExportProfile = {},
          onCapturedImageBytes = {},
          onImportFromGallery = { galleryClicks++ },
          onReprocessPage = { _, _, _ -> },
          onMovePage = { _, _ -> },
          onRemovePage = {},
          onExportPdf = { _, _ -> },
          onCameraError = {},
          onToggleBatchMode = { batchToggles++ },
          onToggleBookMode = { bookToggles++ },
          onToggleAutoCapture = { autoToggles++ },
          onBatchAction = { cancelRetakeClicks++ },
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_volver_documentos").performClick()
    composeRule.onNodeWithTag("chip_modo_lote").performClick()
    composeRule.onNodeWithTag("chip_modo_libro").performClick()
    composeRule.onNodeWithTag("chip_autocaptura").performClick()
    composeRule.onNodeWithTag("btn_cancelar_retoma").performClick()
    composeRule.onNodeWithTag("btn_galeria_escaner").performClick()
    composeRule.onNodeWithTag("chip_filtro_documento_color").performClick()
    composeRule.waitForIdle()

    assertEquals(0, backClicks)
    assertEquals(0, filterClicks)
    assertEquals(0, galleryClicks)
    assertEquals(0, batchToggles)
    assertEquals(0, bookToggles)
    assertEquals(0, autoToggles)
    assertEquals(0, cancelRetakeClicks)

    // Al reactivarse la pestaña, las acciones vuelven a responder normalmente.
    composeRule.runOnIdle { isActive = true }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chip_modo_lote").performClick()
    composeRule.onNodeWithTag("btn_cancelar_retoma").performClick()
    composeRule.waitForIdle()
    assertEquals(1, batchToggles)
    assertEquals(1, cancelRetakeClicks)
  }

  @Test
  fun escanerAnimaBannerRetomaYTiraDeLoteSinErrores() {
    val thumbLoader = PdfThumbnailLoader()
    val page1 =
      ScannedPageItem(
        id = "p-1",
        rawImagePath = "/tmp/no_such_raw.jpg",
        processedJpegPath = "/tmp/no_such_page.jpg",
        quad = DocumentQuadModel(),
        filterMode = ScanFilterMode.DOCUMENTO_BLANCO_NEGRO,
      )
    val page2 =
      ScannedPageItem(
        id = "p-2",
        rawImagePath = "/tmp/no_such_raw_2.jpg",
        processedJpegPath = "/tmp/no_such_page_2.jpg",
        quad = DocumentQuadModel(),
        filterMode = ScanFilterMode.DOCUMENTO_COLOR,
      )
    var pages by mutableStateOf<List<ScannedPageItem>>(emptyList())
    var retakingId by mutableStateOf<String?>(null)
    var advice by mutableStateOf("Centra la hoja")

    composeRule.setContent {
      NextScanTheme {
        ScannerScreen(
          scannedPages = pages,
          activeFilter = ScanFilterMode.DOCUMENTO_BLANCO_NEGRO,
          exportProfile = PdfExportProfile.EQUILIBRADA,
          opticalAdvice = advice,
          isBusy = false,
          thumbnailLoader = thumbLoader,
          isWideLayout = false,
          retakingPageId = retakingId,
          isActiveTab = true,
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

    composeRule.waitForIdle()
    composeRule.onNodeWithText("Centra la hoja").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_capturar_camara").assertContentDescriptionEquals("Capturar página")
    composeRule.onNodeWithTag("chip_modo_lote").assertIsOn()
    composeRule.onNodeWithTag("chip_modo_libro").assertIsOff()
    composeRule.onNodeWithTag("chip_filtro_documento_blanco_negro").assertIsSelected()
    composeRule.onNodeWithTag("tira_lote_vivo").assertDoesNotExist()
    composeRule.onNodeWithTag("btn_revisar_lote").assertDoesNotExist()

    composeRule.runOnIdle {
      pages = listOf(page1, page2)
      retakingId = "p-2"
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("banner_retomar_pagina").assertIsDisplayed()
    composeRule.onNodeWithText("Retomando página 2 · Captura para reemplazar").assertIsDisplayed()
    composeRule.onNodeWithTag("tira_lote_vivo").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_revisar_lote").assertIsDisplayed()

    // Cancelar retoma y vaciar lote verifica el camino de salida Shared Axis Y/Z.
    composeRule.runOnIdle {
      retakingId = null
      advice = "Luz adecuada"
      pages = emptyList()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("banner_retomar_pagina").assertDoesNotExist()
    composeRule.onNodeWithText("Luz adecuada").assertIsDisplayed()
    composeRule.onNodeWithTag("tira_lote_vivo").assertDoesNotExist()
    composeRule.onNodeWithTag("btn_revisar_lote").assertDoesNotExist()
  }

  @Test
  fun movimientoReducidoSeActualizaAlReanudarElCicloDeVida() {
    val context: Context = ApplicationProvider.getApplicationContext()
    val fakeOwner = object : LifecycleOwner {
      val registry = LifecycleRegistry(this)
      override val lifecycle: Lifecycle get() = registry
    }
    fakeOwner.registry.currentState = Lifecycle.State.RESUMED
    Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    var observedReduced = true
    var currentTab by mutableStateOf(0)

    composeRule.setContent {
      CompositionLocalProvider(LocalLifecycleOwner provides fakeOwner) {
        observedReduced = rememberReducedMotionEnabled()
        AnimatedContent(
          targetState = currentTab,
          transitionSpec = {
            NextScanMotion.sharedAxisXTransform(
              forward = targetState > initialState,
              reducedMotion = observedReduced,
            )
          },
          label = "test_reduced_motion",
        ) { tab ->
          Text("Tab $tab", modifier = Modifier.testTag("tab_label_$tab"))
        }
      }
    }

    composeRule.waitForIdle()
    assertFalse(observedReduced)
    composeRule.onNodeWithTag("tab_label_0").assertIsDisplayed()

    // Simular cambio de accesibilidad en Ajustes del sistema + regreso (ON_RESUME).
    Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    composeRule.runOnIdle {
      fakeOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
      fakeOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
      currentTab = 1
    }
    composeRule.waitForIdle()
    assertTrue(observedReduced)
    composeRule.onNodeWithTag("tab_label_1").assertIsDisplayed()

    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    assertTrue(minTouchPx > 0f)
    Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
  }
}
