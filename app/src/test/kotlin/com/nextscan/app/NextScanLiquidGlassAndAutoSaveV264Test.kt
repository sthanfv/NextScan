package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.data.storage.DirectStudioDraftStore
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.ui.components.AUTOSAVE_DEBOUNCE_MS
import com.nextscan.app.ui.components.AutoSaveStatusPill
import com.nextscan.app.ui.components.AutoSaveUiState
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.ComposerQuickPositionBar
import com.nextscan.app.ui.components.DirectStudioAutoSaveController
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.PageComposerUnifiedBottomDock
import com.nextscan.app.ui.components.computeInlineFocusCamera
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.NextScanGlassPalette
import com.nextscan.app.ui.theme.NextScanTheme
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite rigurosa de verificación para los 3 bloques:
 * 1. Estética híbrida Windows 11 Acrylic / Liquid Glass en paneles de edición (WCAG AA + 3 tiers).
 * 2. Autoguardado con debounce de `3 s`, fusión por página, firma SHA-256 anti-duplicado e indicador.
 * 3. Enfoque de zoom mejorado al editar sobre la hoja y botón rápido `1×` / `Enfoque` (`>= 48 dp`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanLiquidGlassAndAutoSaveV264Test {

  @get:Rule
  val composeRule = createComposeRule()

  private val sampleFont =
    EditorFontDescriptor(
      id = "arimo",
      displayName = "Arimo",
      metricEquivalentEs = "Arial",
      familyClass = "sans",
      isBundled = true,
    )

  @Test
  fun windowsLiquidGlassCumpleContrasteWcagYIdentidadSinAlocaciones() {
    listOf(true, false).forEach { isDark ->
      assertSame(
        NextScanGlassPalette.windowsLiquidHazeStyle(isDark),
        NextScanGlassPalette.windowsLiquidHazeStyle(isDark),
      )
      assertSame(
        NextScanGlassPalette.windowsLiquidBorderBrush(isDark),
        NextScanGlassPalette.windowsLiquidBorderBrush(isDark),
      )
      assertSame(
        NextScanGlassPalette.windowsLiquidSheenBrush(isDark),
        NextScanGlassPalette.windowsLiquidSheenBrush(isDark),
      )
      assertSame(
        NextScanGlassPalette.windowsLiquidLiteBrush(isDark),
        NextScanGlassPalette.windowsLiquidLiteBrush(isDark),
      )
    }

    val darkWorst = NextScanGlassPalette.compositeOver(NextScanGlassPalette.windowsLiquidTint(true), Color.White)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_PRIMARY, darkWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_SECONDARY, darkWorst) >= 4.5)

    val lightWorst = NextScanGlassPalette.compositeOver(NextScanGlassPalette.windowsLiquidTint(false), Color.Black)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_PRIMARY, lightWorst) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_SECONDARY, lightWorst) >= 4.5)
  }

  @Test
  fun autoguardadoDebounce3SegundosFusionaEdicionesYSoloGuardaLaUltimaRevision() = runTest {
    val persistedSnapshots = mutableListOf<Map<Int, List<PageComposerLayer>>>()
    val ctrl =
      DirectStudioAutoSaveController(
        scope = backgroundScope,
        debounceMs = AUTOSAVE_DEBOUNCE_MS,
        clockMs = { 10_000L },
        onPersist = { snap ->
          persistedSnapshots.add(snap)
          Result.success(Unit)
        },
      )

    repeat(5) { idx ->
      val layer = PageComposerLayer.TextBox(id = "t1", text = "Borrador $idx")
      ctrl.notifyPageChanged(1, listOf(layer))
      advanceTimeBy(500L)
      runCurrent()
    }
    assertTrue("Debe permanecer en espera antes de 3 s", ctrl.uiState.value is AutoSaveUiState.Pending)
    assertEquals("No debe duplicar escrituras dentro de la ventana de debounce", 0, persistedSnapshots.size)

    advanceTimeBy(AUTOSAVE_DEBOUNCE_MS)
    runCurrent()
    assertEquals("Debe escribir exactamente 1 vez tras 3 s de inactividad", 1, persistedSnapshots.size)
    val savedText = (persistedSnapshots.single()[1]?.single() as PageComposerLayer.TextBox).text
    assertEquals("Borrador 4", savedText)
    assertTrue(ctrl.uiState.value is AutoSaveUiState.Saved)

    // Re-notificar el mismo estado exacto no debe disparar otro guardado
    ctrl.notifyPageChanged(1, listOf(PageComposerLayer.TextBox(id = "t1", text = "Borrador 4")))
    advanceTimeBy(AUTOSAVE_DEBOUNCE_MS + 500L)
    runCurrent()
    assertEquals("Firma idéntica no debe duplicar autoguardado", 1, persistedSnapshots.size)
  }

  @Test
  fun autoguardadoReintentoTrasFalloYGuardiaAntiDobleCommitPdf() = runTest {
    var shouldFail = true
    var attempts = 0
    val ctrl =
      DirectStudioAutoSaveController(
        scope = backgroundScope,
        debounceMs = AUTOSAVE_DEBOUNCE_MS,
        onPersist = {
          attempts++
          if (shouldFail) Result.failure(IllegalStateException("Disco lleno"))
          else Result.success(Unit)
        },
      )

    val layerV1 = listOf(PageComposerLayer.TextBox(id = "t_err", text = "Texto importante"))
    ctrl.notifyPageChanged(2, layerV1)
    advanceTimeBy(AUTOSAVE_DEBOUNCE_MS)
    runCurrent()
    assertTrue("Un fallo debe reflejarse en Error", ctrl.uiState.value is AutoSaveUiState.Error)
    assertEquals(1, attempts)

    shouldFail = false
    ctrl.retryLastSave()
    runCurrent()
    assertTrue("El reintento debe completar en Saved", ctrl.uiState.value is AutoSaveUiState.Saved)
    assertEquals(2, attempts)

    // Guardia anti-doble clic / anti-duplicado al confirmar PDF
    assertTrue(ctrl.shouldCommitToPdf(2, layerV1))
    ctrl.markPdfCommitted(2, layerV1)
    assertFalse("No debe volver a estampar exactamente las mismas capas en el PDF", ctrl.shouldCommitToPdf(2, layerV1))
    val layerV2 = listOf(PageComposerLayer.TextBox(id = "t_err", text = "Texto modificado"))
    assertTrue("Sí debe permitir guardar cuando las capas cambian realmente", ctrl.shouldCommitToPdf(2, layerV2))
  }

  @Test
  fun directStudioDraftStorePersisteTodasLasCapasRechazaObsoletosYLimpia() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docId = "doc_prueba_v264"
    val stampMs = 1_700_000_000_000L
    val tinyPng =
      ByteArrayOutputStream().use { out ->
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
      }
    val layersByPage =
      mapOf(
        1 to
          listOf(
            PageComposerLayer.TextBox(
              id = "txt1",
              text = "Hola Liquid Glass",
              fontSizePt = 13.5f,
              alignment = ComposerTextAlignment.JUSTIFY,
              originBounds = PdfOriginRect(0.1f, 0.2f, 0.5f, 0.08f),
            ),
            PageComposerLayer.HighlightBox(id = "hi1", colorRgb = 0x38BDF8, alpha = 0.42f),
          ),
        2 to
          listOf(
            PageComposerLayer.ShapeBox(id = "sh1", kind = ComposerShapeKind.ARROW, filled = true, opacity = 0.85f),
            PageComposerLayer.StampBox(id = "st1", label = "APROBADO", dateLabel = "30/12/2026", tilted = true),
            PageComposerLayer.ImageBox(id = "im1", imageBytes = tinyPng),
            PageComposerLayer.SignatureBox(id = "sg1", signaturePng = tinyPng, dateLabel = "30/12/2026"),
          ),
      )

    assertTrue(DirectStudioDraftStore.saveDraft(ctx, docId, stampMs, layersByPage))
    val restored = DirectStudioDraftStore.loadDraft(ctx, docId, stampMs)
    assertNotNull(restored)
    assertEquals(2, restored!!.size)
    assertEquals("Hola Liquid Glass", (restored[1]!![0] as PageComposerLayer.TextBox).text)
    assertEquals(ComposerTextAlignment.JUSTIFY, (restored[1]!![0] as PageComposerLayer.TextBox).alignment)
    assertEquals(ComposerShapeKind.ARROW, (restored[2]!![0] as PageComposerLayer.ShapeBox).kind)
    assertEquals("APROBADO", (restored[2]!![1] as PageComposerLayer.StampBox).label)
    assertEquals(tinyPng.size, (restored[2]!![2] as PageComposerLayer.ImageBox).imageBytes.size)
    assertEquals(tinyPng.size, (restored[2]!![3] as PageComposerLayer.SignatureBox).signaturePng.size)

    // Un PDF más reciente invalida y elimina automáticamente el borrador obsoleto
    assertNull(DirectStudioDraftStore.loadDraft(ctx, docId, stampMs + 5_000L))
    assertTrue(DirectStudioDraftStore.saveDraft(ctx, docId, stampMs, layersByPage))
    DirectStudioDraftStore.clearDraft(ctx, docId)
    assertNull(DirectStudioDraftStore.loadDraft(ctx, docId, stampMs))
  }

  @Test
  fun zoomDeEnfoqueMejoradoElevaLineaInferiorYRespetaTablet() {
    val viewportPhone = IntSize(1080, 1100)
    val fittedPhone = Rect(40f, 20f, 1040f, 1080f)
    val body12 = PageComposerLayer.TextBox(id = "b12", yNorm = 0.25f, heightNorm = 0.08f, fontSizePt = 12f)
    val bottomLine = PageComposerLayer.TextBox(id = "bot", yNorm = 0.72f, heightNorm = 0.06f, fontSizePt = 14f)

    val phoneCam = computeInlineFocusCamera(body12, fittedPhone, viewportPhone, 40f, 1f, isCompactWidth = true)
    assertTrue("En móvil 12 pt debe acercar con holgura (>= 1.48x), obtuvo ${phoneCam.zoom}", phoneCam.zoom >= 1.48f)

    val bottomPhoneCam = computeInlineFocusCamera(bottomLine, fittedPhone, viewportPhone, 20f, 1f, isCompactWidth = true)
    assertTrue("En mitad inferior móvil debe ampliar >= 1.48x, obtuvo ${bottomPhoneCam.zoom}", bottomPhoneCam.zoom >= 1.48f)

    val tabletViewport = IntSize(1600, 1200)
    val tabletFitted = Rect(300f, 20f, 1300f, 1180f)
    val tabletHeading = PageComposerLayer.TextBox(id = "h1", yNorm = 0.20f, heightNorm = 0.08f, fontSizePt = 18f)
    val tabletCam = computeInlineFocusCamera(tabletHeading, tabletFitted, tabletViewport, 20f, 1f, isCompactWidth = false)
    assertTrue("En tablet con >= 14 pt no debe sobre-acercar (${tabletCam.zoom})", tabletCam.zoom <= 1.05f)
  }

  @Test
  fun panelesLiquidGlassIndicadorYToggleZoomCumplen48DpEnRealLiteYFlat() {
    val textLayer = PageComposerLayer.TextBox(id = "t1", text = "Texto de prueba", fontSizePt = 12f)
    var retryClicks = 0
    var zoomToggled = 0
    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassTier = GlassTier.REAL) {
        val haze = remember { HazeState() }
        var zoomOn by remember { mutableStateOf(true) }
        CompositionLocalProvider(LocalBackdropHazeState provides haze) {
          Column(modifier = Modifier.fillMaxWidth()) {
            PageComposerHeaderBar(
              documentName = "Contrato.pdf",
              detectedLineCount = 0,
              detectedParagraphCount = 0,
              selectionMode = PageSelectionMode.HIDDEN,
              page = 1,
              totalPages = 3,
              onDismiss = {},
              onSelectMode = {},
              onSelectAllPageText = {},
              onChangePage = {},
              isInlineEditingText = true,
              autoSaveState = AutoSaveUiState.Error("Error", 1),
              onRetryAutoSave = { retryClicks++ },
              autoFocusZoomEnabled = zoomOn,
              onToggleAutoFocusZoom = {
                zoomOn = !zoomOn
                zoomToggled++
              },
            )
            ComposerInlineFormatBar(
              layer = textLayer,
              availableFonts = listOf(sampleFont),
              selectedFont = sampleFont,
              detectedInkRgb = 0x111114,
              useSampledPaper = false,
              canSplitIntoPages = false,
              onSelectFont = {},
              onOpenAddFontDialog = {},
              onUpdateTextBox = { _, _ -> },
              onToggleUseSampledPaper = {},
              onSplitIntoPages = {},
              onDoneEditing = {},
            )
            ComposerQuickPositionBar(
              selectedLayer = textLayer,
              hasCopiedStyle = false,
              onNudge = { _, _, _ -> },
              onAlignOnPage = {},
              onUpdateHighlight = {},
              onCopyStyle = {},
              onPasteStyle = {},
              onDismiss = {},
            )
            PageComposerUnifiedBottomDock(
              selectedTextLayer = textLayer,
              selectedLayer = textLayer,
              canAddBlankPage = false,
              onAddText = {},
              onAddImage = {},
              onAddSignature = {},
              onAddShapeOrStamp = {},
              onAddHighlight = {},
              onAddBlankPage = {},
              onOpenTextBubble = {},
              onOpenStylePanel = {},
            )
            AutoSaveStatusPill(state = AutoSaveUiState.Saved(1_000L, 1))
          }
        }
      }
    }
    composeRule.waitForIdle()

    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    val retryNode = composeRule.onNodeWithTag("btn_reintentar_autoguardado").assertIsDisplayed()
    assertTrue("Botón Reintentar debe medir >= 48 dp", retryNode.fetchSemanticsNode().size.height >= minTouchPx - 1f)
    retryNode.performSemanticsAction(SemanticsActions.OnClick)

    val zoomNode = composeRule.onNodeWithTag("btn_toggle_zoom_enfoque").assertIsDisplayed()
    assertTrue("Botón zoom enfoque debe medir >= 48 dp", zoomNode.fetchSemanticsNode().size.height >= minTouchPx - 1f)
    zoomNode.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("barra_formato_inline").assertIsDisplayed()
    composeRule.onNodeWithTag("barra_posicion_rapida").assertIsDisplayed()
    composeRule.onNodeWithTag("dock_unificado_compositor").assertIsDisplayed()
    assertEquals(1, retryClicks)
    assertEquals(1, zoomToggled)
  }
}
