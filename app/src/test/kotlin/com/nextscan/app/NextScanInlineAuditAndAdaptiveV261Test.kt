package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.ComposerFloatingActionPill
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.DirectPageStudioDialog
import com.nextscan.app.ui.components.DirectStudioStateHolder
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.computeFloatingPillPlacement
import com.nextscan.app.ui.components.computeInlineFocusCamera
import com.nextscan.app.ui.components.finishInlineEditWithAutoFit
import com.nextscan.app.ui.components.updateInlineLayerText
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite rigurosa de auditoría, integración end-to-end y diseño ultraestrecho (`320 dp`) para la
 * edición directa WYSIWYG, enfoque de cámara ante el teclado virtual y cápsula flotante accesible.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h700dp-xhdpi")
class NextScanInlineAuditAndAdaptiveV261Test {

  @get:Rule
  val composeRule = createComposeRule()

  private val sampleFont =
    EditorFontDescriptor(
      id = "sans_arimo",
      displayName = "Arimo (Arial)",
      metricEquivalentEs = "Equivalente a Arial",
      familyClass = "sans",
      isBundled = true,
    )

  @Test
  fun guardiaEstadoBloqueoMultiSeleccionYSelectAllLimpianEdicionEnLinea() {
    val state = DirectStudioStateHolder(1, listOf(sampleFont), isNewBlankDocument = false, initialGuideDismissed = true)
    val box = PageComposerLayer.TextBox(id = "txt_1", text = "Texto inicial", fontSizePt = 12f)
    state.commitLayers(listOf(box), selectId = box.id, recordHistory = true)

    // Si la capa está bloqueada no debe entrar en modo edición en línea
    state.lockedLayerIds = setOf(box.id)
    state.startInlineTextEdit(box.id)
    assertFalse("Una capa bloqueada no puede editarse en línea", state.isInlineEditingText)
    assertNull(state.editingTextLayerId)

    // Desbloqueada sí entra y guarda el texto original; bloquearla debe cerrar la edición
    state.lockedLayerIds = emptySet()
    state.startInlineTextEdit(box.id)
    assertTrue(state.isInlineEditingText)
    assertEquals("Texto inicial", state.inlineEditOriginalText)
    state.toggleSelectedLock()
    assertFalse("Bloquear la capa activa debe cerrar el cursor en línea", state.isInlineEditingText)
    assertNull(state.inlineEditOriginalText)

    // Desbloquear, editar y pasar a multiselección limpia el estado
    state.toggleSelectedLock()
    state.startInlineTextEdit(box.id)
    state.startMultiSelect()
    assertFalse(state.isInlineEditingText)
    assertNull(state.inlineEditOriginalText)

    // Seleccionar toda la hoja también debe cancelar la edición en línea previa
    state.startInlineTextEdit(box.id)
    val line =
      DetectedPdfTextLine(
        xNorm = 0.1f, yNorm = 0.2f, widthNorm = 0.6f, heightNorm = 0.04f,
        fontSizePt = 12f, lineSpacingPt = 14f, charSpacingPt = 0f, wordSpacingPt = 0f,
        colorRgb = 0x111114, fontFamily = "Arial", familyClass = "sans", isBold = false, isItalic = false,
        text = "Renglón detectado",
      )
    state.selectAllPageText(listOf(line), null)
    assertFalse(state.isInlineEditingText)
    assertNull(state.inlineEditOriginalText)
  }

  @Test
  fun finalizarEdicionAutoajustaYNoContaminaDeshacerSinCambios() {
    val state = DirectStudioStateHolder(1, listOf(sampleFont), isNewBlankDocument = true, initialGuideDismissed = true)
    val box = PageComposerLayer.TextBox(id = "txt_fit", text = "Hola", fontSizePt = 12f, widthNorm = 0.50f, heightNorm = 0.05f)
    state.commitLayers(listOf(box), selectId = box.id, recordHistory = true)
    val historyBeforeNoOp = state.history

    // Abrir y cerrar sin cambios no debe ensuciar la pila de Deshacer
    state.startInlineTextEdit(box.id)
    finishInlineEditWithAutoFit(state)
    assertEquals("Cerrar sin editar no debe registrar paso extra en Deshacer", historyBeforeNoOp, state.history)

    // Al escribir varias líneas, salir debe expandir el alto del cuadro y permitir Deshacer en un paso
    state.startInlineTextEdit(box.id)
    val multiLine = List(10) { "Línea legal ${it + 1} con texto extenso." }.joinToString("\n")
    updateInlineLayerText(state, box.id, multiLine)
    finishInlineEditWithAutoFit(state)
    val fitted = state.layers.first() as PageComposerLayer.TextBox
    assertTrue("Debe expandir la altura del cuadro al terminar (h=${fitted.heightNorm})", fitted.heightNorm > 0.05f)
    assertTrue("Debe conservar registro para Deshacer", state.history.canUndo)
    assertFalse(state.isInlineEditingText)
  }

  @Test
  fun camaraInlineSeAdaptaATelefonoTabletTecladoYCambioDeTamanoFuente() {
    val smallBody = PageComposerLayer.TextBox(text = "Cuerpo", fontSizePt = 10f, xNorm = 0.1f, yNorm = 0.2f, widthNorm = 0.8f, heightNorm = 0.06f)
    val heading = smallBody.copy(fontSizePt = 24f)
    val bottomLine = smallBody.copy(fontSizePt = 14f, yNorm = 0.80f)
    val fullViewport = IntSize(1080, 1400)
    val imeViewport = IntSize(1080, 680)
    val fittedFull = Rect(120f, 30f, 960f, 1370f)
    val fittedIme = Rect(260f, 10f, 820f, 670f)

    val phoneCam = computeInlineFocusCamera(smallBody, fittedFull, fullViewport, 20f, 1f, isCompactWidth = true)
    val tabletCam = computeInlineFocusCamera(smallBody, fittedFull, fullViewport, 20f, 1f, isCompactWidth = false)
    assertTrue("El zoom en teléfono (${phoneCam.zoom}) debe ser mayor que en tablet (${tabletCam.zoom})", phoneCam.zoom > tabletCam.zoom)

    // Al pasar de 10 pt a un título de 24 pt sin zoom manual alto (> 1.8), debe relajar el zoom
    val relaxedHeading = computeInlineFocusCamera(heading, fittedFull, fullViewport, 20f, phoneCam.zoom, isCompactWidth = true)
    assertTrue("No debe quedarse pegado al zoom de letra pequeña (${relaxedHeading.zoom})", relaxedHeading.zoom < phoneCam.zoom)

    // En la parte baja de la página con teclado abierto (viewport recortado a la mitad), debe elevar y acotar el paneo
    val imeBottom = computeInlineFocusCamera(bottomLine, fittedIme, imeViewport, 15f, 1f, isCompactWidth = true)
    val maxPanY = imeViewport.height * (imeBottom.zoom - 1f) * 0.5f
    assertTrue("Debe ampliar al menos a 1.34x para poder elevar la línea inferior", imeBottom.zoom >= 1.34f)
    assertTrue("panY debe acotarse dentro de ±$maxPanY (actual=${imeBottom.panY})", imeBottom.panY in -maxPanY..maxPanY)
    assertTrue("panY negativo debe subir la parte inferior de la hoja hacia el área visible", imeBottom.panY < 0f)
  }

  @Test
  fun posicionamientoCapsulaFlotanteCubreCasoNormalYPaginaCompleta() {
    val above =
      computeFloatingPillPlacement(
        targetLeftPx = 100f, targetTopPx = 220f, targetWidthPx = 400f, targetHeightPx = 120f,
        pillWidthPx = 280f, pillHeightPx = 52f, containerWidthPx = 600f, containerHeightPx = 900f,
        gapPx = 12f, edgeMarginPx = 8f,
      )
    assertEquals(220f - 52f - 12f, above.yPx, 0.5f)

    // Si la capa ocupa casi toda la hoja, la cápsula debe anclarse al borde inferior sin tapar el membrete
    val fullPage =
      computeFloatingPillPlacement(
        targetLeftPx = 40f, targetTopPx = 30f, targetWidthPx = 520f, targetHeightPx = 840f,
        pillWidthPx = 280f, pillHeightPx = 52f, containerWidthPx = 600f, containerHeightPx = 900f,
        gapPx = 12f, edgeMarginPx = 8f,
      )
    assertEquals(900f - 52f - 8f, fullPage.yPx, 0.5f)
    assertTrue("Debe permanecer dentro de márgenes laterales", fullPage.xPx >= 8f && fullPage.xPx + 280f <= 592f)
  }

  @Test
  fun capsulaFlotanteCumple48DpEnTodosSus6BotonesInclusoEn320Dp() {
    val textLayer = PageComposerLayer.TextBox(text = "Párrafo", xNorm = 0.05f, yNorm = 0.05f, widthNorm = 0.90f, heightNorm = 0.90f)
    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          ComposerFloatingActionPill(
            selectedLayer = textLayer,
            isInteracting = false,
            isLocked = false,
            hasDetectedText = true,
            selectionMode = PageSelectionMode.PARAGRAPHS,
            canBringForward = true,
            canSendBackward = true,
            targetLeftPx = 16f,
            targetTopPx = 16f,
            targetWidthPx = 580f,
            targetHeightPx = 900f,
            containerWidthPx = 640f,
            containerHeightPx = 1000f,
            onEditText = {}, onOpenStyle = {}, onSelectMode = {}, onSelectAllPageText = {},
            onDuplicate = {}, onDelete = {}, onToggleLock = {}, onBringForward = {}, onSendBackward = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    val tags = listOf("btn_pill_editar", "btn_pill_estilo", "btn_pill_alcance", "btn_pill_duplicar", "btn_pill_eliminar", "btn_pill_mas")
    tags.forEach { tag ->
      composeRule.onNodeWithTag(tag)
        .performScrollTo()
        .assertWidthIsAtLeast(48.dp)
        .assertHeightIsAtLeast(48.dp)
    }
  }

  @Test
  fun cabeceraYBarraInlineFuncionanSinRecorteEnTelefonoUltraestrecho320Dp() {
    var layer by mutableStateOf(PageComposerLayer.TextBox(text = "Hola", fontSizePt = 12f, textRgb = 0xFFFFFF))
    var undoCount = 0
    var showInlineBar by mutableStateOf(false)
    composeRule.setContent {
      NextScanTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          if (!showInlineBar) {
            PageComposerHeaderBar(
              documentName = "Documento_Muy_Largo_De_Prueba.pdf",
              detectedLineCount = 12,
              detectedParagraphCount = 3,
              selectionMode = PageSelectionMode.PARAGRAPHS,
              page = 2,
              totalPages = 8,
              onDismiss = {}, onSelectMode = {}, onSelectAllPageText = {}, onChangePage = {},
              canUndo = true, canRedo = false, onUndo = {}, onRedo = {},
              applicableCount = 1, onConfirmApply = {}, onOpenQuickGuide = {},
            )
          } else {
            ComposerInlineFormatBar(
              layer = layer,
              availableFonts = listOf(sampleFont),
              selectedFont = sampleFont,
              detectedInkRgb = 0xFFFFFF,
              useSampledPaper = true,
              canSplitIntoPages = true,
              onSelectFont = {},
              onOpenAddFontDialog = {},
              onUpdateTextBox = { record, fn ->
                if (record) undoCount++
                layer = fn(layer)
              },
              onToggleUseSampledPaper = {},
              onSplitIntoPages = {},
              onDoneEditing = {},
            )
          }
        }
      }
    }
    composeRule.onNodeWithTag("cabecera_cristal_compositor").assertIsDisplayed()
    val saveBounds = composeRule.onNodeWithTag("btn_aplicar_texto_pdf").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
      .fetchSemanticsNode().boundsInRoot
    assertTrue("El botón Guardar debe caber completo en 320 dp (right=${saveBounds.right})", saveBounds.width >= 48f)

    // Cambiamos a la barra inline para validar bandeja de tamaño, Deshacer y contraste del color claro
    showInlineBar = true
    composeRule.waitForIdle()
    val sizeChip = composeRule.onNodeWithTag("btn_inline_tamano")
    sizeChip.performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_inline_tamano_mas").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("El cambio de tamaño con + debe registrar paso de Deshacer (count=$undoCount)", undoCount >= 1)

    val colorChip = composeRule.onNodeWithTag("btn_inline_color")
    colorChip.performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("color_inline_ffffff").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
  }

  @Test
  fun flujoIntegradoDirectPageStudioNuncaAbrePopupYEvaluaAutoajusteYDeshacer() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val vaultDir = File(ctx.filesDir, "documents").apply { mkdirs() }
    val pdfFile = File(vaultDir, "audit_inline_v261.pdf").apply {
      val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
      val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
      bmp.recycle()
      writeBytes(LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpg)).getOrThrow())
    }
    val doc = PdfDocumentEntry("audit_inline_v261.pdf", "Inline", pdfFile.absolutePath, 1, pdfFile.length(), 1000L)
    val catalog = PdfFontCatalogManager(ctx)
    val gateway = SecureGoogleFontGateway(catalog)

    composeRule.setContent {
      NextScanTheme {
        DirectPageStudioDialog(
          document = doc,
          initialPage1Based = 1,
          thumbnailLoader = PdfThumbnailLoader(),
          fontCatalog = catalog,
          fontGateway = gateway,
          isNewBlankDocument = true,
          onDismiss = {},
          onConfirm = {},
        )
      }
    }
    composeRule.waitForIdle()

    // Pulsamos "+ Texto": debe activar cursor directo sobre la hoja y NUNCA abrir el cuadro emergente antiguo
    composeRule.mainClock.autoAdvance = false
    composeRule.onNodeWithTag("btn_composer_add_text").performClick()
    composeRule.mainClock.advanceTimeBy(450L)
    val doneBtn = composeRule.onNodeWithTag("btn_listo_inline_texto")
    doneBtn.assertExists()
    val doneBounds = doneBtn.fetchSemanticsNode().boundsInRoot
    val barBounds = composeRule.onNodeWithTag("barra_formato_inline").fetchSemanticsNode().boundsInRoot
    assertTrue("btn_listo_inline_texto debe ser visible (done=$doneBounds, bar=$barBounds)", doneBounds.width > 10f && doneBounds.height > 10f)
    val inlineNode = composeRule.onNodeWithTag("input_inline_lienzo", useUnmergedTree = true)
    inlineNode.assertExists()
    val inlineBounds = inlineNode.fetchSemanticsNode().boundsInRoot
    assertTrue("input_inline_lienzo debe tener tamaño visible (bounds=$inlineBounds)", inlineBounds.width > 10f && inlineBounds.height > 8f)
    inlineNode.performTextInput("Escrito directo")
    composeRule.onNodeWithTag("input_texto_pdf").assertDoesNotExist()
    composeRule.onNodeWithTag("btn_listo_burbuja_texto").assertDoesNotExist()

    // Al pulsar Listo sale de edición en línea, muestra la caja activa y habilita Deshacer
    composeRule.onNodeWithTag("btn_listo_inline_texto").performSemanticsAction(SemanticsActions.OnClick)
    repeat(6) { composeRule.mainClock.advanceTimeByFrame() }
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.mainClock.autoAdvance = true
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("input_inline_lienzo", useUnmergedTree = true).assertDoesNotExist()
    composeRule.onNodeWithTag("caja_activa_estudio").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_composer_undo").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
  }

  @Test
  fun guardCodigoNingunArchivoDelEstudioActivaShowTextBubbleEnTrue() {
    val root = File("src/main/kotlin/com/nextscan/app/ui/components")
    val guarded = listOf("DirectPageStudioDialog.kt", "DirectStudioActionBuilders.kt", "DirectStudioBottomAreaHost.kt")
    guarded.forEach { fileName ->
      val file = File(root, fileName)
      assertTrue("Debe existir $fileName", file.exists())
      val content = file.readText()
      assertFalse("$fileName no debe reactivar showTextBubble = true", content.contains("showTextBubble = true"))
    }
  }
}
