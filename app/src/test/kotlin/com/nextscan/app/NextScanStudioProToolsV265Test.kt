package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.ocr.PdfEmbeddedImageDetector
import com.nextscan.app.data.ocr.PdfEmbeddedObjectKind
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.PdfBlankPageInserter
import com.nextscan.app.data.storage.DirectStudioDraftStore
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.components.ComposerLayersSideDrawer
import com.nextscan.app.ui.components.ComposerQuickPositionBar
import com.nextscan.app.ui.components.ComposerRotationEdgeHandle
import com.nextscan.app.ui.components.DirectStudioAutoSaveController
import com.nextscan.app.ui.components.InsertBlankPagePositionDialog
import com.nextscan.app.ui.components.MultiPageComposerHistory
import com.nextscan.app.ui.components.rotateLayerToDegrees
import com.nextscan.app.ui.components.snapAngleToCardinals
import com.nextscan.app.ui.components.toClockDegrees360
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.SpanishNextScanStrings
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias y de UI en Compose para las 6 mejoras proactivas del estudio de página:
 * rotación `0°..359°`, detección de sellos/imágenes PDF, flechas con lectura en vivo,
 * panel lateral de capas, inserción de hojas posicionadas y re-vinculación segura de borradores.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h840dp-xhdpi")
class NextScanStudioProToolsV265Test {
  @get:Rule val composeRule = createComposeRule()

  private fun buildMinimalJpegBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.RED)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun buildPdfWithEmbeddedSeal(
    pageW: Int = 595,
    pageH: Int = 842,
    drawW: Int = 110,
    drawH: Int = 110,
    x: Int = 242,
    y: Int = 700,
    jpeg: ByteArray = buildMinimalJpegBytes(),
  ): ByteArray {
    val streamContent = "q $drawW 0 0 $drawH $x $y cm /ImSeal Do Q\n".toByteArray(Charsets.ISO_8859_1)
    val out = ByteArrayOutputStream()
    val offsets = mutableListOf<Int>()
    fun writeStr(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
    writeStr("%PDF-1.4\n")
    offsets += out.size()
    writeStr("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
    offsets += out.size()
    writeStr("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n")
    offsets += out.size()
    writeStr(
      "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageW $pageH] " +
        "/Resources << /XObject << /ImSeal 4 0 R >> >> /Contents 5 0 R >> endobj\n",
    )
    offsets += out.size()
    writeStr(
      "4 0 obj << /Type /XObject /Subtype /Image /Width 240 /Height 240 " +
        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n",
    )
    out.write(jpeg)
    writeStr("\nendstream\nendobj\n")
    offsets += out.size()
    writeStr("5 0 obj << /Length ${streamContent.size} >>\nstream\n")
    out.write(streamContent)
    writeStr("\nendstream\nendobj\n")
    val xrefPos = out.size()
    writeStr("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { writeStr(String.format("%010d 00000 n \n", it)) }
    writeStr("trailer << /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
    return out.toByteArray()
  }

  @Test
  fun rotationMath_maps360ScaleAndSnapsCardinals() {
    assertEquals(0, toClockDegrees360(0f))
    assertEquals(0, toClockDegrees360(360f))
    assertEquals(270, toClockDegrees360(-90f))
    assertEquals(45, toClockDegrees360(45f))

    val (snapped90, isSnap90) = snapAngleToCardinals(92.4f)
    assertTrue(isSnap90)
    assertEquals(90, toClockDegrees360(snapped90))

    val (free, isSnapFree) = snapAngleToCardinals(37f)
    assertFalse(isSnapFree)
    assertEquals(37, toClockDegrees360(free))
  }

  @Test
  fun embeddedImageDetector_detectsSealAndIgnoresFullPageBackground() {
    val sealPdf = buildPdfWithEmbeddedSeal()
    val found = PdfEmbeddedImageDetector.detectImagesOnPage(sealPdf, 1)
    assertEquals(1, found.size)
    val seal = found.first()
    assertEquals("ImSeal", seal.resourceName)
    assertEquals("JPEG", seal.formatLabel)
    assertEquals(PdfEmbeddedObjectKind.SEAL_OR_LOGO, seal.kind)
    assertEquals(240, seal.pixelWidth)
    assertTrue(seal.safeToRescale)
    assertNotNull(seal.extractedBytes)

    // Un fondo de página completa (> 85 %) debe ignorarse para evitar falsos positivos
    val bgPdf = buildPdfWithEmbeddedSeal(drawW = 595, drawH = 842, x = 0, y = 0)
    assertTrue(PdfEmbeddedImageDetector.detectImagesOnPage(bgPdf, 1).isEmpty())
  }

  @Test
  fun rotationEdgeHandle_displaysExactDegreeBadgeAndLayerRotation() {
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides SpanishNextScanStrings) {
          Box(modifier = Modifier.size(360.dp)) {
            ComposerRotationEdgeHandle(
              layerId = "img1",
              currentAngleDeg = -90f,
              boxLeftPx = 100f,
              boxTopPx = 180f,
              boxWidthPx = 120f,
              boxHeightPx = 100f,
              containerWidthPx = 360f,
              primary = Color(0xFF00A8B5),
              onBeginRotate = {},
              onRotateToDeg = {},
              onEndRotate = {},
            )
          }
        }
      }
    }
    composeRule.onNodeWithTag("manija_rotar_capa").assertIsDisplayed()
    composeRule.onNodeWithTag("indicador_rotacion_grados").assertIsDisplayed()
    composeRule.onNodeWithText("270°").assertIsDisplayed()
  }

  @Test
  fun quickPositionBar_showsLiveCoordinatesAndRotationChipsForImage() {
    var rotatedTo: Float? = null
    var toggledRatio = false
    val imgLayer = PageComposerLayer.ImageBox(
      id = "img_pos", xNorm = 0.20f, yNorm = 0.30f, widthNorm = 0.30f, heightNorm = 0.20f,
      imageBytes = byteArrayOf(1, 2, 3), rotationDeg = 90f,
    )
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides SpanishNextScanStrings) {
          ComposerQuickPositionBar(
            selectedLayer = imgLayer, hasCopiedStyle = false,
            onNudge = { _, _, _ -> }, onAlignOnPage = {}, onUpdateHighlight = {},
            onCopyStyle = {}, onPasteStyle = {}, onDismiss = {},
            onRotateToDeg = { rotatedTo = it },
            onToggleImageKeepRatio = { toggledRatio = true },
          )
        }
      }
    }
    composeRule.onNodeWithTag("lectura_posicion_activa").assertIsDisplayed()
    composeRule.onNodeWithText("X 20% · Y 30% · 90°").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_rotar_180").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chip_proporcion_imagen").performScrollTo().performClick()
    composeRule.waitForIdle()
    assertEquals(180, rotatedTo?.let(::toClockDegrees360))
    assertTrue(toggledRatio)
    val rotated = rotateLayerToDegrees(imgLayer, 270f) as PageComposerLayer.ImageBox
    assertEquals(270, toClockDegrees360(rotated.rotationDeg))
  }

  @Test
  fun layersSideDrawer_showsLockedPdfBaseAndTriggersRowActions() {
    var toggledVis: String? = null
    val layers = listOf(
      PageComposerLayer.TextBox(id = "t1", text = "Encabezado"),
      PageComposerLayer.ImageBox(id = "i1", imageBytes = byteArrayOf(1, 2), rotationDeg = 45f),
    )
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides SpanishNextScanStrings) {
          Box(modifier = Modifier.fillMaxSize()) {
            ComposerLayersSideDrawer(
              visible = true, layers = layers, selectedLayerId = "i1",
              lockedLayerIds = emptySet(), hiddenLayerIds = emptySet(),
              detectedLineCount = 12, detectedImageCount = 1,
              onSelectLayer = {}, onToggleVisibility = { toggledVis = it },
              onToggleLock = {}, onBringForward = {}, onSendBackward = {},
              onDuplicate = {}, onReplace = {}, onDelete = {},
              onStartMultiSelect = {}, onDismiss = {},
            )
          }
        }
      }
    }
    composeRule.onNodeWithTag("panel_lateral_capas").assertIsDisplayed()
    composeRule.onNodeWithTag("capa_base_pdf_original").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_capa_vis_i1").performClick()
    assertEquals("i1", toggledVis)
  }

  @Test
  fun draftStore_rebindSourceStampPreventsDraftLossAfterInsert() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docId = "doc_rebind_test"
    val tb = PageComposerLayer.TextBox(id = "b1", text = "Texto importante")
    assertTrue(DirectStudioDraftStore.saveDraft(ctx, docId, 1000L, mapOf(1 to listOf(tb))))
    DirectStudioDraftStore.rebindDraftSourceStamp(ctx, docId, 2000L)
    val loaded = DirectStudioDraftStore.loadDraft(ctx, docId, 2000L)
    assertNotNull(loaded)
    assertEquals("Texto importante", (loaded?.get(1)?.firstOrNull() as? PageComposerLayer.TextBox)?.text)
    DirectStudioDraftStore.clearDraft(ctx, docId)
  }

  @Test
  fun historyAndAutoSave_remapPagesAfterInsertBeforeCurrent() = runTest {
    val disp = StandardTestDispatcher(testScheduler)
    val persisted = mutableListOf<Map<Int, List<PageComposerLayer>>>()
    val ctrl = DirectStudioAutoSaveController(
      scope = TestScope(disp),
      debounceMs = 3_000L,
      onPersist = {
        persisted += it
        Result.success(Unit)
      },
    )
    val tb1 = PageComposerLayer.TextBox(id = "p1", text = "Hoja uno")
    val tb2 = PageComposerLayer.TextBox(id = "p2", text = "Hoja dos")
    ctrl.notifyPageChanged(1, listOf(tb1))
    ctrl.notifyPageChanged(2, listOf(tb2))
    assertTrue(ctrl.flushAndWait(mapOf(1 to listOf(tb1), 2 to listOf(tb2))))
    assertTrue(persisted.isNotEmpty())
    ctrl.remapPagesAfterInsert(insertAt1Based = 2)

    val history = MultiPageComposerHistory(currentPage = 2, pagesLayers = mapOf(1 to listOf(tb1), 2 to listOf(tb2)))
    val shifted = history.remapPagesAfterInsert(insertAt1Based = 2, jumpToPage = null)
    assertEquals(3, shifted.currentPage)
    assertEquals("p1", shifted.layersFor(1).first().id)
    assertTrue(shifted.layersFor(2).isEmpty())
    assertEquals("p2", shifted.layersFor(3).first().id)
  }

  @Test
  fun blankPageInserter_insertsAtPositionAndInheritsPageSize() = runTest {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val letterPdf = LocalPdfVectorWriter.buildBlankPdf(612f, 792f, 2)
    val inserted = PdfBlankPageInserter.insertAt(engine, letterPdf, 2, BlankPageInsertPosition.BEFORE_CURRENT, 2).getOrThrow()
    val count = engine.inspectPdfPageCount(inserted).getOrThrow()
    assertEquals(3, count)
    val (w, h) = PdfBlankPageInserter.extractReferencePageSizePt(inserted, 2)
    assertEquals(612f, w, 2f)
    assertEquals(792f, h, 2f)
  }

  @Test
  fun insertBlankPageDialog_allowsSelectingBeforeCurrentPosition() {
    var chosen: Pair<BlankPageInsertPosition, Boolean>? = null
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides SpanishNextScanStrings) {
          InsertBlankPagePositionDialog(
            currentPage = 3,
            totalPages = 5,
            onConfirmInsert = { pos, jump -> chosen = pos to jump },
            onDismiss = {},
          )
        }
      }
    }
    composeRule.onNodeWithTag("dialog_insertar_hoja_posicion").assertIsDisplayed()
    composeRule.onNodeWithTag("opcion_hoja_antes").performClick()
    composeRule.onNodeWithTag("btn_confirmar_insertar_hoja").performClick()
    assertEquals(BlankPageInsertPosition.BEFORE_CURRENT to false, chosen)
  }
}
