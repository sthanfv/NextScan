package com.nextscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.DocumentsLibraryTopHeader
import com.nextscan.app.ui.components.EditorFloatingActionBar
import com.nextscan.app.ui.components.EditorMinimalHeader
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.RangeAutoScrollEdgeGlow
import com.nextscan.app.ui.components.RangeAutoScrollStep
import com.nextscan.app.ui.components.computeCanvasPanBounds
import com.nextscan.app.ui.components.computeRangeAutoScrollStep
import com.nextscan.app.ui.components.screenPointToClampedPageNorm
import com.nextscan.app.ui.theme.DeviceFormFactor
import com.nextscan.app.ui.theme.DisplaySizeTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.NextScanDisplayProfile
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.computeAdaptiveFontBoundsSp
import com.nextscan.app.ui.theme.resolveNextScanDisplayProfile
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias y de UI Compose/Robolectric para el motor de adaptabilidad multipantalla
 * (`320 dp` hasta tablets/multiventana + `fontScale`) y el auto-scroll continuo con gota OCR.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
class NextScanAdaptiveAndAutoScrollTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun perfilAdaptativoDetectaTodosLosFactoresDeFormaYEscalaDeFuente() {
    val smallPhone = resolveNextScanDisplayProfile(320.dp, 568.dp, fontScale = 1f, densityDpi = 320, smallestScreenWidthDp = 320)
    assertEquals(DisplaySizeTier.ULTRA_COMPACT, smallPhone.tier)
    assertEquals(DeviceFormFactor.PHONE_SMALL, smallPhone.formFactor)
    assertTrue(smallPhone.useUltraCompactChrome && smallPhone.useCompactChrome && !smallPhone.isWideScreen)
    assertEquals(0.88f, smallPhone.typographyScale, 0.001f)

    // Teléfono de 360 dp con fuente ampliada 1.35× -> ancho efectivo < 300 dp -> ULTRA_COMPACT
    val scaledPhone = resolveNextScanDisplayProfile(360.dp, 740.dp, fontScale = 1.35f, smallestScreenWidthDp = 360)
    assertEquals(DisplaySizeTier.ULTRA_COMPACT, scaledPhone.tier)
    assertTrue(scaledPhone.effectiveWidthDp < 300f && scaledPhone.useUltraCompactChrome)

    val standardPhone = resolveNextScanDisplayProfile(411.dp, 891.dp, fontScale = 1f, smallestScreenWidthDp = 411)
    assertEquals(DisplaySizeTier.COMPACT, standardPhone.tier)
    assertEquals(DeviceFormFactor.PHONE_STANDARD, standardPhone.formFactor)
    assertFalse(standardPhone.useUltraCompactChrome)

    val landscapePhone = resolveNextScanDisplayProfile(640.dp, 360.dp, fontScale = 1f, smallestScreenWidthDp = 360)
    assertEquals(DeviceFormFactor.PHONE_LANDSCAPE, landscapePhone.formFactor)
    assertTrue(landscapePhone.isLandscape && landscapePhone.isShortHeight)
    assertEquals(124.dp, landscapePhone.maxInlineTrayHeightDp)

    val foldableTablet = resolveNextScanDisplayProfile(720.dp, 1024.dp, fontScale = 1f, smallestScreenWidthDp = 720)
    assertEquals(DisplaySizeTier.EXPANDED, foldableTablet.tier)
    assertEquals(DeviceFormFactor.FOLDABLE_OR_TABLET, foldableTablet.formFactor)
    assertTrue(foldableTablet.isWideScreen)

    val largeDesktop = resolveNextScanDisplayProfile(1024.dp, 768.dp, fontScale = 1f, smallestScreenWidthDp = 768)
    assertEquals(DisplaySizeTier.LARGE, largeDesktop.tier)
    assertEquals(DeviceFormFactor.LARGE_TABLET_OR_DESKTOP, largeDesktop.formFactor)
    assertEquals(1120.dp, largeDesktop.maxContentWidth)

    val splitScreen = resolveNextScanDisplayProfile(340.dp, 420.dp, fontScale = 1f, isMultiWindow = true)
    assertEquals(DeviceFormFactor.SPLIT_SCREEN, splitScreen.formFactor)
    assertTrue(splitScreen.isShortHeight)
  }

  @Test
  fun limitesTipograficosAdaptablesMantienenLegibilidadYOrden() {
    val (minCompact, maxCompact) = computeAdaptiveFontBoundsSp(baseFontSizeSp = 14f, typographyScale = 0.88f)
    val (minNormal, maxNormal) = computeAdaptiveFontBoundsSp(baseFontSizeSp = 14f, typographyScale = 1.0f)
    assertTrue(minCompact in 8.5f..maxCompact)
    assertTrue(maxCompact < maxNormal && minNormal <= maxNormal)

    val (minTiny, maxTiny) = computeAdaptiveFontBoundsSp(baseFontSizeSp = 9f, typographyScale = 0.80f)
    assertTrue(minTiny >= 8.5f && minTiny <= maxTiny)
  }

  @Test
  fun autoScrollDeGotaRespondeConCurvaCuadraticaEnBordesVerticalesYHorizontales() {
    val viewport = IntSize(1080, 1920)
    val center = computeRangeAutoScrollStep(Offset(540f, 960f), viewport, 0.016f, 180f, 120f, 900f, 600f, true)
    assertEquals(RangeAutoScrollStep.Idle, center)
    assertFalse(center.hasMovement)

    // Cerca del borde inferior: la hoja sube (panDeltaY < 0) para revelar líneas inferiores
    val nearBottom = computeRangeAutoScrollStep(Offset(540f, 1820f), viewport, 0.016f, 180f, 120f, 900f, 600f, false)
    val atBottomEdge = computeRangeAutoScrollStep(Offset(540f, 1915f), viewport, 0.016f, 180f, 120f, 900f, 600f, false)
    assertTrue(nearBottom.panDeltaY < 0f && atBottomEdge.panDeltaY < nearBottom.panDeltaY)
    assertTrue(atBottomEdge.bottomGlow > nearBottom.bottomGlow && atBottomEdge.topGlow == 0f)

    // Cerca del borde superior: la hoja baja (panDeltaY > 0) para revelar líneas superiores
    val nearTop = computeRangeAutoScrollStep(Offset(540f, 30f), viewport, 0.016f, 180f, 120f, 900f, 600f, false)
    assertTrue(nearTop.panDeltaY > 0f && nearTop.topGlow > 0.5f && nearTop.bottomGlow == 0f)

    // Borde derecho: solo se desplaza horizontalmente si hay zoom activo (allowHorizontal = true)
    val rightNoZoom = computeRangeAutoScrollStep(Offset(1060f, 960f), viewport, 0.016f, 180f, 120f, 900f, 600f, false)
    assertEquals(0f, rightNoZoom.panDeltaX, 0.001f)
    val rightZoomed = computeRangeAutoScrollStep(Offset(1060f, 960f), viewport, 0.016f, 180f, 120f, 900f, 600f, true)
    assertTrue(rightZoomed.panDeltaX < 0f && rightZoomed.rightGlow > 0.5f)
  }

  @Test
  fun holguraVerticalEnZoom1xYReproyeccionDeDedoAvanzanLaSeleccionOcrHaciaAbajo() {
    val viewport = IntSize(1080, 1600)
    val fitted = Rect(left = 90f, top = 80f, right = 990f, bottom = 1520f)

    val idleBounds = computeCanvasPanBounds(fitted, viewport, zoom = 1f, imeOpen = false, rangeDragActive = false)
    val dragBounds = computeCanvasPanBounds(fitted, viewport, zoom = 1f, imeOpen = false, rangeDragActive = true)
    assertEquals(0f, idleBounds.maxPanY, 0.001f)
    assertTrue("En arrastre de gota OCR debe existir holgura vertical incluso en zoom 1×", dragBounds.maxPanY >= 200f)

    // Simula 8 líneas OCR repartidas por toda la hoja
    val lines =
      (0 until 8).map { i ->
        DetectedPdfTextLine(
          xNorm = 0.10f,
          yNorm = 0.08f + i * 0.11f,
          widthNorm = 0.80f,
          heightNorm = 0.06f,
          fontSizePt = 12f,
          lineSpacingPt = 14f,
          charSpacingPt = 0f,
          wordSpacingPt = 0f,
          colorRgb = 0x111111,
          fontFamily = "Helvetica",
          familyClass = "sans",
          isBold = false,
          isItalic = false,
          text = "Línea número ${i + 1} del documento judicial",
        )
      }

    val fingerNearBottom = Offset(540f, 1545f)
    var panY = 220f
    val zoom = 1.6f
    val zoomBounds = computeCanvasPanBounds(fitted, viewport, zoom, imeOpen = false, rangeDragActive = true)

    val startNorm = screenPointToClampedPageNorm(fingerNearBottom, fitted, viewport, zoom, 0f, panY)
    val startAnchor = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(lines, startNorm.x, startNorm.y, isEndHandle = true)

    // Simula 24 fotogramas de auto-scroll manteniendo el dedo quieto cerca del borde inferior
    repeat(24) {
      val step = computeRangeAutoScrollStep(fingerNearBottom, viewport, 0.016f, 180f, 100f, 950f, 500f, true)
      panY = (panY + step.panDeltaY).coerceIn(-zoomBounds.maxPanY, zoomBounds.maxPanY)
    }

    val endNorm = screenPointToClampedPageNorm(fingerNearBottom, fitted, viewport, zoom, 0f, panY)
    val endAnchor = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(lines, endNorm.x, endNorm.y, isEndHandle = true)
    assertTrue("panY debe haber descendido significativamente al hacer auto-scroll ($panY)", panY < 20f)
    assertTrue("La coordenada normalizada bajo el dedo debe descender (${startNorm.y} -> ${endNorm.y})", endNorm.y > startNorm.y + 0.10f)
    assertTrue(
      "El renglón seleccionado debe avanzar hacia abajo (${startAnchor?.lineIndex} -> ${endAnchor?.lineIndex})",
      (endAnchor?.lineIndex ?: 0) > (startAnchor?.lineIndex ?: 0),
    )
    assertTrue(abs(endNorm.x - startNorm.x) < 0.01f)
  }

  @Test
  fun cabecerasYBarrasSeAdaptanEn320dpConFuente130SinDesbordarseNiSolaparse() {
    var observedProfile: NextScanDisplayProfile? = null
    val doc =
      PdfDocumentEntry(
        id = "doc-adapt",
        displayName = "Expediente_Judicial_Muy_Largo_2026_Completo",
        filePath = "/tmp/sample.pdf",
        pageCount = 8,
        sizeBytes = 120_000L,
        updatedAtMs = 1_700_000_000_000L,
        folder = "Contratos",
      )
    var showGlow by mutableStateOf(true)

    composeRule.setContent {
      CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.3f)) {
        NextScanTheme(darkTheme = true) {
          Box(modifier = Modifier.width(320.dp).height(640.dp)) {
            ProvideNextScanDisplayProfile {
              observedProfile = LocalNextScanDisplay.current
              Column(modifier = Modifier.fillMaxWidth()) {
                DocumentsLibraryTopHeader(
                  documentCount = 12, trashedCount = 2, biometricLockEnabled = false,
                  onToggleBiometricLock = {}, onOpenVaultTools = {}, onOpenSettings = {}, onOpenTrash = {},
                )
                EditorMinimalHeader(
                  document = doc, activePageCount = 8, isBusy = false, onBack = {}, onSaveEdited = {},
                  onOpenRange = {}, onOpenAppend = {}, onOpenSignature = {}, onOpenTextAnnotate = {},
                  onOpenHighlight = {}, onOpenWatermark = {}, onAddPageNumbers = {}, onExportImages = {},
                  onPrintPdf = {}, onStripMetadata = {}, canUndo = true, canRedo = true,
                )
                PageComposerHeaderBar(
                  documentName = doc.displayName, detectedLineCount = 24, detectedParagraphCount = 6,
                  selectionMode = PageSelectionMode.PARAGRAPHS, page = 0, totalPages = 8,
                  onDismiss = {}, onSelectMode = {}, onSelectAllPageText = {}, onChangePage = {},
                  canUndo = true, canRedo = false, onUndo = {}, onRedo = {},
                  applicableCount = 3, onConfirmApply = {}, onOpenQuickGuide = {},
                )
                EditorFloatingActionBar(
                  canMoveUp = true, canMoveDown = true, canDelete = true, onOpenViewer = {},
                  onMoveUp = {}, onMoveDown = {}, onRotate = {}, onDuplicate = {}, onDelete = {},
                  onOpenDirectStudio = {},
                )
              }
              RangeAutoScrollEdgeGlow(0f, if (showGlow) 0.85f else 0f, 0f, 0f, Color.Cyan)
            }
          }
        }
      }
    }

    composeRule.waitForIdle()
    assertEquals(DisplaySizeTier.ULTRA_COMPACT, observedProfile?.tier)
    assertTrue(observedProfile?.useUltraCompactChrome == true)

    composeRule.onNodeWithTag("btn_ajustes_app").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_guardar_edicion").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_editor_deshacer").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_editor_rehacer").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_aplicar_texto_pdf").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_editor_direct_studio").assertIsDisplayed()
    composeRule.onNodeWithTag("resplandor_autoscroll_rango").assertIsDisplayed()

    val saveBounds = composeRule.onNodeWithTag("btn_guardar_edicion").getUnclippedBoundsInRoot()
    val menuBounds = composeRule.onNodeWithTag("btn_editor_herramientas").getUnclippedBoundsInRoot()
    assertTrue("Guardar debe quedar dentro de 320 dp (right=${saveBounds.right})", saveBounds.right <= 321.dp)
    assertTrue("El menú ⋮ no debe montarse sobre Guardar", menuBounds.right <= saveBounds.left + 1.dp)

    val applyBounds = composeRule.onNodeWithTag("btn_aplicar_texto_pdf").getUnclippedBoundsInRoot()
    assertTrue("Botón Guardar del compositor debe caber en 320 dp (right=${applyBounds.right})", applyBounds.right <= 321.dp)
    composeRule.onNodeWithText("Documentos").assertIsDisplayed()

    showGlow = false
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("resplandor_autoscroll_rango").assertDoesNotExist()
  }

  @Test
  fun resolucionesExtremasYValoresNoFinitosNoCausanRecortesNiNaN() {
    // 280 dp + fontScale 2.0 + mdpi (160 dpi) y xxxhdpi (640 dpi) + tablet 1280×800
    val extremeMdpi = resolveNextScanDisplayProfile(280.dp, 480.dp, fontScale = 2.0f, densityDpi = 160, smallestScreenWidthDp = 280)
    assertEquals(DisplaySizeTier.ULTRA_COMPACT, extremeMdpi.tier)
    assertEquals(2.0f, extremeMdpi.fontScale, 0.001f)
    assertTrue(extremeMdpi.isShortHeight && extremeMdpi.useUltraCompactChrome)

    val extremeXxxhdpi = resolveNextScanDisplayProfile(320.dp, 640.dp, fontScale = 1.8f, densityDpi = 640, smallestScreenWidthDp = 320)
    assertEquals(DisplaySizeTier.ULTRA_COMPACT, extremeXxxhdpi.tier)
    assertEquals(640, extremeXxxhdpi.densityDpi)

    val hugeTablet = resolveNextScanDisplayProfile(1280.dp, 800.dp, fontScale = 0.85f, densityDpi = 320, smallestScreenWidthDp = 800)
    assertEquals(DisplaySizeTier.LARGE, hugeTablet.tier)
    assertEquals(DeviceFormFactor.LARGE_TABLET_OR_DESKTOP, hugeTablet.formFactor)
    assertTrue(hugeTablet.isWideScreen)

    // Resiliencia frente a NaN / Infinity y viewport diminuto en pantalla dividida
    val nanProfile = resolveNextScanDisplayProfile(Float.NaN.dp, Float.POSITIVE_INFINITY.dp, fontScale = Float.NaN)
    assertTrue(nanProfile.windowWidthDp.value.isFinite() && nanProfile.fontScale.isFinite())

    val (minNan, maxNan) = computeAdaptiveFontBoundsSp(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, Float.NEGATIVE_INFINITY)
    assertTrue(minNan.isFinite() && maxNan.isFinite() && minNan >= 7.5f && minNan <= maxNan)

    val nanScroll = computeRangeAutoScrollStep(Offset.Unspecified, IntSize(1080, 1920), Float.NaN, 120f, 90f, 800f, 500f, true)
    assertEquals(RangeAutoScrollStep.Idle, nanScroll)

    // Viewport diminuto (< 86 px) no debe lanzar IllegalArgumentException en coerceIn
    val tinyViewportStep = computeRangeAutoScrollStep(Offset(20f, 35f), IntSize(40, 40), 0.016f, 180f, 120f, 600f, 400f, true)
    assertTrue(tinyViewportStep.panDeltaX.isFinite() && tinyViewportStep.panDeltaY.isFinite())

    val nanNorm = screenPointToClampedPageNorm(Offset.Unspecified, Rect(0f, 0f, 100f, 100f), IntSize(100, 100), Float.NaN, 0f, 0f)
    assertEquals(Offset(0.5f, 0.5f), nanNorm)

    val nanBounds = computeCanvasPanBounds(Rect(0f, 0f, 100f, 100f), IntSize(100, 100), zoom = Float.NaN, edgeAllowancePx = Float.NaN)
    assertEquals(0f, nanBounds.maxPanX, 0.001f)
    assertEquals(0f, nanBounds.maxPanY, 0.001f)
  }

  @Test
  fun uiExtremaEn280dpConXxxhdpiYFuente200SinSolapamientoVertical() {
    composeRule.setContent {
      CompositionLocalProvider(LocalDensity provides Density(density = 4f, fontScale = 2.0f)) {
        NextScanTheme(darkTheme = false) {
          Box(modifier = Modifier.width(280.dp).height(520.dp)) {
            ProvideNextScanDisplayProfile {
              Column(modifier = Modifier.fillMaxWidth()) {
                DocumentsLibraryTopHeader(
                  documentCount = 99, trashedCount = 5, biometricLockEnabled = true,
                  onToggleBiometricLock = {}, onOpenVaultTools = {}, onOpenSettings = {}, onOpenTrash = {},
                )
                EditorFloatingActionBar(
                  canMoveUp = true, canMoveDown = true, canDelete = true, onOpenViewer = {},
                  onMoveUp = {}, onMoveDown = {}, onRotate = {}, onDuplicate = {}, onDelete = {},
                  onOpenDirectStudio = {},
                )
              }
            }
          }
        }
      }
    }
    composeRule.waitForIdle()
    val settingsBounds = composeRule.onNodeWithTag("btn_ajustes_app").getUnclippedBoundsInRoot()
    val studioBounds = composeRule.onNodeWithTag("btn_editor_direct_studio").getUnclippedBoundsInRoot()
    assertTrue("Ajustes debe caber dentro de 280 dp incluso a 2.0× (right=${settingsBounds.right})", settingsBounds.right <= 281.dp)
    assertTrue("Estudio Directo no debe solaparse con la cabecera superior", studioBounds.top >= settingsBounds.bottom - 1.dp)
  }
}
