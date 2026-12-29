package com.nextscan.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.DirectStudioFontActions
import com.nextscan.app.ui.components.DocumentActionsBottomSheet
import com.nextscan.app.ui.components.FloatingInlineTextEditorDialog
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.PageComposerUnifiedBottomDock
import com.nextscan.app.ui.components.resizeComposerLayerNorm
import com.nextscan.app.ui.theme.EnglishNextScanStrings
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de regresión para las 4 mejoras visuales y funcionales de `v2.4.2`:
 * 1. Recuadro de imagen ajustado al contorno real (sin aire lateral en fotos verticales) y redimensionado proporcional.
 * 2. Ventana de escritura con vista previa de alineación/estilo, capacidad estimada por hoja y tope estricto de 60 000 caracteres.
 * 3. Barra superior + barra inferior unificadas en «Editar hoja» con objetivos táctiles accesibles.
 * 4. Ficha de ubicación en Bóveda privada + acción 1 toque hacia `Descargas / NextScan` y cobertura 100 % en Inglés.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class NextScanPolishV242Test {

  @get:Rule
  val composeRule = createComposeRule()

  private fun createVerticalPngBytes(width: Int = 400, height: Int = 1000): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
  }

  @Test
  fun imagenVerticalSeAjustaAlContornoExactoSinAireLateralYMantieneProporcionAlEstirar() {
    val pngBytes = createVerticalPngBytes(width = 400, height = 1000) // Relación H/W = 2.5
    val pageHeightPt = 842f // A4: 595 x 842 pt

    val box = DirectStudioFontActions.createPickedImageBox(layerCount = 0, imageBytes = pngBytes, pageHeightPt = pageHeightPt)
    val expectedNormalizedRatio = (1000f / 400f) * (595f / pageHeightPt) // ~1.7666
    val actualNormalizedRatio = box.heightNorm / box.widthNorm

    assertTrue(
      "El marco inicial debe abrazar la proporción real de la foto vertical (esperado $expectedNormalizedRatio, actual $actualNormalizedRatio)",
      abs(actualNormalizedRatio - expectedNormalizedRatio) < 0.02f,
    )
    assertTrue("Una foto vertical estrecha no debe abrirse con un marco ancho vacío (> 0.35)", box.widthNorm < 0.32f)

    // Al estirar la esquina o el lateral, la proporción queda bloqueada y permite llegar hasta la orilla derecha
    val resized = resizeComposerLayerNorm(box, dwN = 0.12f, dhN = 0.01f) as PageComposerLayer.ImageBox
    val resizedRatio = resized.heightNorm / resized.widthNorm
    assertTrue(
      "Al redimensionar la imagen, el recuadro debe conservar su relación de aspecto sin dejar huecos",
      abs(resizedRatio - actualNormalizedRatio) < 0.02f,
    )
  }

  @Test
  fun dialogoDeTextoMuestraCapacidadPorHojaVistaPreviaDeAlineacionYTopeEstricto60000() {
    var capturedText = ""
    var capturedAlign = ComposerTextAlignment.LEFT
    var capturedBold = false

    composeRule.setContent {
      NextScanTheme {
        FloatingInlineTextEditorDialog(
          initialText = "",
          coverBackground = false,
          onDismiss = {},
          onApplyText = {},
          onApplyFormatted = { text, align, bold, _ ->
            capturedText = text
            capturedAlign = align
            capturedBold = bold
          },
        )
      }
    }

    // Muestra capacidad estimada en la hoja actual desde el inicio (supportingText usa árbol sin fusionar en OutlinedTextField)
    composeRule.onNodeWithTag("contador_texto_pdf", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("En esta hoja:", substring = true, useUnmergedTree = true).assertIsDisplayed()

    // Cambiar alineación a Centrado y activar Negrita actualiza el estado en vivo
    composeRule.onNodeWithTag("btn_burbuja_align_center").performClick()
    composeRule.onNodeWithTag("btn_burbuja_negrita").performClick()
    composeRule.onNodeWithTag("input_texto_pdf").performTextInput("ENCABEZADO CENTRADO")
    composeRule.onNodeWithTag("btn_listo_burbuja_texto").performClick()

    assertEquals("ENCABEZADO CENTRADO", capturedText)
    assertEquals(ComposerTextAlignment.CENTER, capturedAlign)
    assertTrue(capturedBold)
  }

  @Test
  fun dialogoDeTextoFrenaEstrictamenteAlAlcanzar60000Caracteres() {
    val atLimit = "A".repeat(AutoPaginationLimits.MAX_TOTAL_CHARS)
    var appliedCount = 0

    composeRule.setContent {
      NextScanTheme {
        FloatingInlineTextEditorDialog(
          initialText = atLimit,
          coverBackground = false,
          onDismiss = {},
          onApplyText = {},
          onApplyAutoPaginated = { plan, _, _, _, _ -> appliedCount = plan.totalChars },
        )
      }
    }

    // Intentar escribir caracteres adicionales por encima de 60 000 no supera jamás el límite
    composeRule.onNodeWithTag("input_texto_pdf").performTextInput("EXTRA_BLOQUEADO")
    composeRule.onNodeWithTag("aviso_tope_estricto_texto").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_listo_burbuja_texto").performClick()

    assertEquals(AutoPaginationLimits.MAX_TOTAL_CHARS, appliedCount)
  }

  @Test
  fun barrasUnificadasYFichaDeBovedaRenderizanAl100PorCientoEnIngles() {
    val tempPdf = File.createTempFile("nextscan_en_test", ".pdf").apply {
      writeBytes("%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF".toByteArray())
      deleteOnExit()
    }
    val entry =
      PdfDocumentEntry(
        id = "doc_en",
        displayName = "Contract_2026",
        filePath = tempPdf.absolutePath,
        pageCount = 2,
        sizeBytes = tempPdf.length(),
        updatedAtMs = System.currentTimeMillis(),
      )

    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides EnglishNextScanStrings) {
          Column {
            PageComposerHeaderBar(
              documentName = entry.displayName,
              detectedLineCount = 0,
              detectedParagraphCount = 0,
              selectionMode = com.nextscan.app.data.ocr.PageSelectionMode.PARAGRAPHS,
              page = 1,
              totalPages = 2,
              onDismiss = {},
              onSelectMode = {},
              onSelectAllPageText = {},
              onChangePage = {},
              canUndo = true,
              canRedo = false,
              onUndo = {},
              onRedo = {},
              applicableCount = 1,
              onConfirmApply = {},
            )
            PageComposerUnifiedBottomDock(
              selectedTextLayer = null,
              selectedLayer = null,
              canAddBlankPage = true,
              onAddText = {},
              onAddImage = {},
              onAddSignature = {},
              onAddShapeOrStamp = {},
              onAddHighlight = {},
              onAddBlankPage = {},
              onOpenTextBubble = {},
              onOpenStylePanel = {},
            )
          }
          DocumentActionsBottomSheet(
            entry = entry,
            isSelectedForMerge = false,
            isOcrIndexed = false,
            onDismiss = {},
            onOpenEditor = {},
            onToggleMerge = {},
            onRequestRename = {},
            onRequestMoveFolder = {},
            onCompressPdf = {},
            onIndexOcr = {},
            onOpenConverter = {},
            onMakeSearchableOcr = {},
            onProtectWithPassword = {},
            onExportSaf = {},
            onShare = {},
            onRequestDelete = {},
          )
        }
      }
    }

    composeRule.onNodeWithText("Save").assertIsDisplayed()
    composeRule.onNodeWithText("Text").assertIsDisplayed()
    composeRule.onNodeWithText("Write").assertIsDisplayed()
    composeRule.onNodeWithText("Style").assertIsDisplayed()
    composeRule.onNodeWithText("Shapes").assertIsDisplayed()
    composeRule.onNodeWithTag("ficha_ubicacion_documento").assertIsDisplayed()
    composeRule.onNodeWithText("Saved in: NextScan Private Vault").assertIsDisplayed()
    composeRule.onNodeWithTag("accion_doc_guardar_descargas").assertIsDisplayed()
    composeRule.onNodeWithText("Save visible copy to Downloads/NextScan", substring = true).assertIsDisplayed()
  }
}
