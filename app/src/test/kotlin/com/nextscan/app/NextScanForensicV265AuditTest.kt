package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.ocr.DetectedPdfImageObject
import com.nextscan.app.data.ocr.PdfContentStreamTokenizer
import com.nextscan.app.data.ocr.PdfContentToken
import com.nextscan.app.data.ocr.PdfEmbeddedImageDetector
import com.nextscan.app.data.ocr.PdfEmbeddedObjectKind
import com.nextscan.app.data.pdf.PdfBlankPageInserter
import com.nextscan.app.data.storage.DirectStudioDraftStore
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.components.ComposerLayersSideDrawer
import com.nextscan.app.ui.components.ComposerQuickPositionBar
import com.nextscan.app.ui.components.ComposerRotationEdgeHandle
import com.nextscan.app.ui.components.DirectStudioFontActions
import com.nextscan.app.ui.components.DirectStudioStateHolder
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.SmartFontDiagnosisBanner
import com.nextscan.app.ui.components.computeFloatingPillPlacement
import com.nextscan.app.ui.components.rotateDeltaToLocalFrame
import com.nextscan.app.ui.components.rotateLayerPoint
import com.nextscan.app.ui.theme.EnglishNextScanStrings
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.SpanishNextScanStrings
import java.io.ByteArrayOutputStream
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
 * Suite de regresión forense (Bloques A, B y C): integridad de borradores al insertar/confirmar,
 * `/CropBox` + `/Rotate` real en inserción de hojas, tokenizador PDF + `Form XObject` + `/SMask`,
 * visibilidad/bloqueo por página, Undo agrupado, limpieza de `erase_img_` y UI bilingüe/compacta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class NextScanForensicV265AuditTest {
  @get:Rule val composeRule = createComposeRule()

  private val sampleFont =
    EditorFontDescriptor(
      id = "sans_default",
      displayName = "Open Sans",
      metricEquivalentEs = "Arial / Helvetica",
      familyClass = "SANS",
      isBundled = true,
    )

  private fun buildMinimalJpeg(): ByteArray {
    val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.BLUE)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
    bmp.recycle()
    return out.toByteArray()
  }

  private fun buildPdfFromObjects(objs: List<Pair<Int, ByteArray>>, rootObj: Int = 1): ByteArray {
    val out = ByteArrayOutputStream()
    val offsets = LinkedHashMap<Int, Int>()
    fun writeStr(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
    writeStr("%PDF-1.4\n")
    objs.forEach { (num, body) ->
      offsets[num] = out.size()
      writeStr("$num 0 obj ")
      out.write(body)
      writeStr(" endobj\n")
    }
    val maxNum = objs.maxOf { it.first }
    val xref = out.size()
    writeStr("xref\n0 ${maxNum + 1}\n0000000000 65535 f \n")
    for (i in 1..maxNum) {
      val off = offsets[i]
      if (off != null) writeStr(String.format("%010d 00000 n \n", off))
      else writeStr("0000000000 65535 f \n")
    }
    writeStr("trailer << /Size ${maxNum + 1} /Root $rootObj 0 R >>\nstartxref\n$xref\n%%EOF\n")
    return out.toByteArray()
  }

  private fun objBytes(header: String, stream: ByteArray? = null): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(header.toByteArray(Charsets.ISO_8859_1))
    if (stream != null) {
      out.write("\nstream\n".toByteArray(Charsets.ISO_8859_1))
      out.write(stream)
      out.write("\nendstream\n".toByteArray(Charsets.ISO_8859_1))
    }
    return out.toByteArray()
  }

  @Test
  fun draftStore_remapPagesAfterInsertAndPreserveAcrossOneCommit() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docId = "forensic_draft_doc"
    val p1 = PageComposerLayer.TextBox(id = "l1", text = "Página 1")
    val p2 = PageComposerLayer.TextBox(id = "l2", text = "Página 2")
    assertTrue(DirectStudioDraftStore.saveDraft(ctx, docId, 100L, mapOf(1 to listOf(p1), 2 to listOf(p2))))

    assertTrue(DirectStudioDraftStore.remapDraftPagesAfterInsert(ctx, docId, 200L, insertAt1Based = 2))
    val remapped = DirectStudioDraftStore.loadDraft(ctx, docId, 200L)
    assertNotNull(remapped)
    assertEquals(setOf(1, 3), remapped?.keys)
    assertEquals("l2", remapped?.get(3)?.firstOrNull()?.id)

    assertTrue(DirectStudioDraftStore.saveDraft(ctx, docId, 200L, mapOf(3 to listOf(p2)), preserveAcrossOneCommit = true))
    val rebound = DirectStudioDraftStore.loadDraft(ctx, docId, 300L)
    assertNotNull(rebound)
    assertEquals("l2", rebound?.get(3)?.firstOrNull()?.id)
    // El indicador preserveAcrossOneCommit se consume tras una única lectura de re-vinculación
    assertNull(DirectStudioDraftStore.loadDraft(ctx, docId, 400L))
    DirectStudioDraftStore.clearDraft(ctx, docId)
  }

  @Test
  fun blankPageInserter_prefersCropBoxAndSwapsDimensionsForRotate90() {
    val pdf =
      buildPdfFromObjects(
        listOf(
          1 to objBytes("<< /Type /Catalog /Pages 2 0 R >>"),
          2 to objBytes("<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 /MediaBox [0 0 600 900] >>"),
          3 to objBytes("<< /Type /Page /Parent 2 0 R /Contents 5 0 R >>"),
          4 to objBytes("<< /Type /Page /Parent 2 0 R /CropBox [10 20 410 620] /Rotate 90 /Contents 5 0 R >>"),
          5 to objBytes("<< /Length 0 >>", ByteArray(0)),
        ),
      )
    val (w1, h1) = PdfBlankPageInserter.extractReferencePageSizePt(pdf, 1)
    assertEquals(600f, w1, 0.5f)
    assertEquals(900f, h1, 0.5f)

    // En página 2: CropBox=400×600 con /Rotate 90 => dimensiones visuales 600×400
    val (w2, h2) = PdfBlankPageInserter.extractReferencePageSizePt(pdf, 2)
    assertEquals(600f, w2, 0.5f)
    assertEquals(400f, h2, 0.5f)
  }

  @Test
  fun tokenizerAndDetector_ignoreDecoyTextRecurseFormAndHandleRotateAndSMask() {
    val tokens = PdfContentStreamTokenizer.tokenize("BT (q 100 0 0 100 0 0 cm /ImSeal Do) Tj % /ImFake Do\nET <00FF> q 10 0 0 10 5 5 cm /ImSeal Do Q")
    assertEquals(1, tokens.count { it is PdfContentToken.Operator && it.value == "Do" })

    val jpeg = buildMinimalJpeg()
    val pageStream = "BT (q 120 0 0 120 100 100 cm /ImSeal Do) Tj ET q 1 0 0 1 50 100 cm /Frm1 Do Q".toByteArray(Charsets.ISO_8859_1)
    val formStream = "q 120 0 0 120 10 20 cm /ImSeal Do Q".toByteArray(Charsets.ISO_8859_1)
    val pdf =
      buildPdfFromObjects(
        listOf(
          1 to objBytes("<< /Type /Catalog /Pages 2 0 R >>"),
          2 to objBytes("<< /Type /Pages /Kids [3 0 R] /Count 1 >>"),
          3 to objBytes(
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 1000 1000] /Rotate 90 " +
              "/Resources << /XObject << /Frm1 5 0 R >> >> /Contents 6 0 R >>",
          ),
          4 to objBytes(
            "<< /Type /XObject /Subtype /Image /Width 200 /Height 200 /ColorSpace /DeviceRGB " +
              "/BitsPerComponent 8 /Filter /DCTDecode /SMask 7 0 R /Length ${jpeg.size} >>",
            jpeg,
          ),
          5 to objBytes(
            "<< /Type /XObject /Subtype /Form /BBox [0 0 200 200] /Matrix [1 0 0 1 0 0] " +
              "/Resources << /XObject << /ImSeal 4 0 R >> >> /Length ${formStream.size} >>",
            formStream,
          ),
          6 to objBytes("<< /Length ${pageStream.size} >>", pageStream),
          7 to objBytes("<< /Type /XObject /Subtype /Image /Width 10 /Height 10 /Length 0 >>", ByteArray(0)),
        ),
      )
    val detected = PdfEmbeddedImageDetector.detectImagesOnPage(pdf, 1)
    assertEquals(1, detected.size)
    val img = detected.first()
    assertEquals("ImSeal", img.resourceName)
    assertTrue(img.hasAlphaMask)
    // Con ancho real 1000 pt (~13.89 in) y wn=0.12 => ~120 dpi (< 130 dpi => safeToRescale=false)
    assertFalse(img.safeToRescale)
    // Coordenadas visuales rotadas 90° CW: ux=[0.06,0.18], uy=[0.76,0.88] -> vx=[0.12,0.24], vy=[0.06,0.18]
    assertEquals(0.12f, img.xNorm, 0.02f)
    assertEquals(0.06f, img.yNorm, 0.02f)
    // JPEG con /SMask nunca devuelve bytes opacos crudos sin recortar con bitmap renderizado
    assertNull(img.extractedBytes)
    assertNull(PdfEmbeddedImageDetector.resolveEditableImageBytes(img, null))
    val fakeJpegObj = DetectedPdfImageObject("x", "Im", 0f, 0f, 0.2f, 0.2f, 200, 200, "JPEG", PdfEmbeddedObjectKind.SEAL_OR_LOGO, true, true, 2f, jpeg)
    assertNull(PdfEmbeddedImageDetector.resolveEditableImageBytes(fakeJpegObj, null))
  }

  @Test
  fun stateHolder_perPageVisibilityLockSingleUndoGestureAndLinkedEraseCleanup() {
    val holder = DirectStudioStateHolder(1, listOf(sampleFont), isNewBlankDocument = true, initialGuideDismissed = true)
    val tb1 = PageComposerLayer.TextBox(id = "t1", text = "Uno", xNorm = 0.1f, yNorm = 0.1f)
    holder.commitLayers(listOf(tb1), selectId = "t1", recordHistory = true)
    holder.toggleLayerVisibility("t1")
    holder.toggleLayerLock("t1")

    // Bloqueo impide borrar la capa seleccionada
    holder.deleteSelectedLayer()
    assertEquals(1, holder.layers.size)

    // Al cambiar de página los conjuntos están aislados; al volver se conservan
    holder.switchPage(2)
    assertTrue(holder.hiddenLayerIds.isEmpty())
    assertTrue(holder.lockedLayerIds.isEmpty())
    holder.switchPage(1)
    assertEquals(setOf("t1"), holder.hiddenLayerIds)
    assertEquals(setOf("t1"), holder.lockedLayerIds)

    // Al insertar antes de la pág. 1 ambos mapas se desplazan +1
    holder.remapAfterInsert(insertAt1Based = 1, jumpToPage = null)
    assertEquals(2, holder.page)
    assertEquals(setOf("t1"), holder.hiddenLayerIds)
    assertEquals(setOf("t1"), holder.lockedLayerIds)

    // Gesto continuo genera exactamente 1 entrada de Undo (re-selecciona t1 tras volver de pág. 2)
    holder.selectedLayerId = "t1"
    holder.toggleLayerLock("t1")
    val beforeUndoCount = holder.history.undoStack.size
    holder.beginHistoryGesture()
    holder.updateSelectedLayer(false) { it.withBounds(0.15f, 0.1f, it.widthNorm, it.heightNorm) }
    holder.updateSelectedLayer(false) { it.withBounds(0.25f, 0.1f, it.widthNorm, it.heightNorm) }
    holder.commitHistoryGesture()
    assertEquals(beforeUndoCount + 1, holder.history.undoStack.size)
    holder.undoLayer()
    assertEquals(0.1f, holder.layers.first().xNorm, 0.001f)

    // Borrar lifted_img_<id> elimina también su parche erase_img_<id>
    val layersWithLift =
      listOf(
        PageComposerLayer.TextBox(id = "erase_img_pdf_img_4_0", text = "", coverBackground = true, isErasePatch = true),
        PageComposerLayer.ImageBox(id = "lifted_img_pdf_img_4_0", imageBytes = byteArrayOf(1, 2)),
      )
    val (cleaned, _) = DirectStudioFontActions.deleteLayerWithOriginCleanup(layersWithLift, "lifted_img_pdf_img_4_0", 0xFFFFFF)
    assertTrue(cleaned.isEmpty())
  }

  @Test
  fun uiRegressions_englishLayersImageOnlyBannerBadgeDoubleTapAndCompactBar() {
    var resetDeg: Float? = null
    var closed = false
    val imgLayer = PageComposerLayer.ImageBox(id = "i1", imageBytes = byteArrayOf(1, 2), rotationDeg = 45f)
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides EnglishNextScanStrings) {
          Box(modifier = Modifier.fillMaxSize()) {
            ComposerLayersSideDrawer(
              visible = true, layers = listOf(imgLayer), selectedLayerId = "i1",
              lockedLayerIds = emptySet(), hiddenLayerIds = emptySet(),
              detectedLineCount = 0, detectedImageCount = 1,
              onSelectLayer = {}, onToggleVisibility = {}, onToggleLock = {},
              onBringForward = {}, onSendBackward = {}, onDuplicate = {},
              onReplace = {}, onDelete = {}, onStartMultiSelect = {}, onDismiss = {},
            )
            SmartFontDiagnosisBanner(
              smartProfile = null, activeFont = sampleFont, activeFontSizePt = 12f,
              missingExternalFont = null, isDownloadingFont = false,
              onDownloadMissingFont = {}, detectedImageCount = 2,
            )
            Box(modifier = Modifier.size(320.dp).align(androidx.compose.ui.Alignment.BottomCenter)) {
              ComposerRotationEdgeHandle(
                layerId = "i1", currentAngleDeg = 45f,
                boxLeftPx = 100f, boxTopPx = 160f, boxWidthPx = 100f, boxHeightPx = 80f,
                containerWidthPx = 320f, primary = Color(0xFF00A8B5),
                onBeginRotate = {}, onRotateToDeg = { resetDeg = it }, onEndRotate = {},
              )
            }
            Box(modifier = Modifier.width(320.dp)) {
              ComposerQuickPositionBar(
                selectedLayer = imgLayer, hasCopiedStyle = false,
                onNudge = { _, _, _ -> }, onAlignOnPage = {}, onUpdateHighlight = {},
                onCopyStyle = {}, onPasteStyle = {}, onDismiss = { closed = true },
              )
            }
          }
        }
      }
    }
    composeRule.onNodeWithText("Image").assertIsDisplayed()
    composeRule.onNodeWithText("2 images/seals detected").assertIsDisplayed()
    composeRule.onNodeWithTag("indicador_rotacion_grados").performTouchInput { doubleClick() }
    assertEquals(0f, resetDeg)
    composeRule.onNodeWithTag("btn_cerrar_posicion_rapida").assertIsDisplayed().performClick()
    assertTrue(closed)
    assertNotNull(SpanishNextScanStrings)
  }

  @Test
  fun rotatedHandlesAndHeaderLayersButton_workTogether() {
    val rotatedTopLeft = rotateLayerPoint(px = 100f, py = 100f, cx = 150f, cy = 150f, angleDeg = 90f)
    assertEquals(200f, rotatedTopLeft.x, 0.01f)
    assertEquals(100f, rotatedTopLeft.y, 0.01f)
    val localDrag = rotateDeltaToLocalFrame(dx = 10f, dy = 0f, angleDeg = 90f)
    assertEquals(0f, localDrag.x, 0.01f)
    assertEquals(-10f, localDrag.y, 0.01f)
    val pillBelow = computeFloatingPillPlacement(
      targetLeftPx = 80f, targetTopPx = 180f, targetWidthPx = 160f, targetHeightPx = 120f,
      pillWidthPx = 180f, pillHeightPx = 52f, containerWidthPx = 360f, containerHeightPx = 640f,
      gapPx = 12f, edgeMarginPx = 8f, preferBelow = true,
    )
    assertEquals(312f, pillBelow.yPx, 0.01f)
    var layersOpened = false
    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.width(360.dp)) {
          PageComposerHeaderBar(
            documentName = "Prueba.pdf", detectedLineCount = 11, detectedParagraphCount = 5,
            selectionMode = com.nextscan.app.data.ocr.PageSelectionMode.PARAGRAPHS,
            page = 1, totalPages = 8, onDismiss = {}, onSelectMode = {},
            onSelectAllPageText = {}, onChangePage = {},
            layerCount = 3, layersDrawerOpen = false, onOpenLayersDrawer = { layersOpened = true },
          )
        }
      }
    }
    composeRule.onNodeWithTag("btn_header_capas").assertIsDisplayed().performClick()
    assertTrue(layersOpened)
  }
}
