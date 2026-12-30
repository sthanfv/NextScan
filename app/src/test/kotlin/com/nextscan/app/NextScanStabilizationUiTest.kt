package com.nextscan.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.ui.components.DocumentsLibraryTopHeader
import com.nextscan.app.ui.components.EditorFloatingActionBar
import com.nextscan.app.ui.components.EditorMinimalHeader
import com.nextscan.app.ui.components.RichDocTopBar
import com.nextscan.app.ui.components.ScannerTopFloatingBar
import com.nextscan.app.ui.components.ViewerTopGlassCapsule
import com.nextscan.app.ui.theme.EnglishNextScanStrings
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.SpanishNextScanStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Validación de interfaz bilingüe ES/EN y áreas táctiles mínimas (>= 48 dp)
 * en pantallas estrechas (`360 dp` con `fontScale = 1.3f`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi")
class NextScanStabilizationUiTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun interfazBilingueInglesEn360dpConFontScale13SinEtiquetasEnProgresoYTouchTargets48dp() {
    assertFalse(SpanishNextScanStrings.languageEnglish.contains("progreso", ignoreCase = true))
    assertFalse(EnglishNextScanStrings.languageEnglish.contains("progress", ignoreCase = true))
    assertEquals("English", EnglishNextScanStrings.languageEnglish)

    val dummyDoc =
      PdfDocumentEntry(
        id = "doc_iso_long.pdf",
        displayName = "Extremely_Long_Corporate_Audit_Contract_2026_Final_v9",
        filePath = "/tmp/doc_iso_long.pdf",
        pageCount = 12,
        sizeBytes = 2_400_000L,
        updatedAtMs = System.currentTimeMillis(),
      )
    val dummyDraft =
      RichDocumentDraft(
        title = "Quarterly Report 2026",
        blocks = listOf(RichDocBlock.Paragraph(text = "Hello world")),
      )

    composeRule.setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(density = baseDensity.density, fontScale = 1.3f),
        LocalNextScanStrings provides EnglishNextScanStrings,
      ) {
        NextScanTheme(darkTheme = false, dynamicColor = false) {
          Column(modifier = Modifier.fillMaxSize()) {
            DocumentsLibraryTopHeader(
              documentCount = 5,
              trashedCount = 1,
              biometricLockEnabled = false,
              onToggleBiometricLock = {},
              onOpenVaultTools = {},
              onOpenSettings = {},
              onOpenTrash = {},
            )
            ScannerTopFloatingBar(
              opticalAdvice = "Good lighting detected",
              torchEnabled = false,
              onBack = {},
              onToggleTorch = {},
            )
            EditorMinimalHeader(
              document = dummyDoc,
              activePageCount = 12,
              isBusy = false,
              onBack = {},
              onSaveEdited = {},
              onOpenRange = {},
              onOpenAppend = {},
              onOpenSignature = {},
              onOpenTextAnnotate = {},
              onOpenHighlight = {},
              onOpenWatermark = {},
              onAddPageNumbers = {},
              onExportImages = {},
              onPrintPdf = {},
              onStripMetadata = {},
            )
            EditorFloatingActionBar(
              canMoveUp = true,
              canMoveDown = true,
              canDelete = true,
              onOpenViewer = {},
              onMoveUp = {},
              onMoveDown = {},
              onRotate = {},
              onDuplicate = {},
              onDelete = {},
              onOpenDirectStudio = {},
            )
            ViewerTopGlassCapsule(
              title = dummyDoc.displayName,
              currentPage1Based = 1,
              totalPages = 12,
              zoom = 1.0f,
              onResetZoom = {},
              onOpenEditor = {},
              onShare = {},
              onPrint = {},
              onDismiss = {},
            )
            RichDocTopBar(
              draft = dummyDraft,
              estWords = 42,
              estPages = 2,
              canUndo = true,
              canRedo = false,
              isCompiling = false,
              onClose = {},
              onUndo = {},
              onRedo = {},
              onOpenPageSetup = {},
              onCompilePdf = {},
            )
          }
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Documents").assertIsDisplayed()
    composeRule.onNodeWithText("Batch").assertIsDisplayed()
    composeRule.onNodeWithText("Book").assertIsDisplayed()
    composeRule.onNodeWithText("Save").assertIsDisplayed()
    composeRule.onNodeWithText("Edit page").assertIsDisplayed()
    composeRule.onNodeWithText("View").assertIsDisplayed()
    composeRule.onNodeWithText("Rotate").assertIsDisplayed()
    composeRule.onNodeWithText("Page").assertIsDisplayed()
    composeRule.onNodeWithText("Delete").assertIsDisplayed()
    composeRule.onNodeWithText("Create PDF").assertIsDisplayed()

    composeRule.onNodeWithText("Documentos").assertDoesNotExist()
    composeRule.onNodeWithText("Guardar").assertDoesNotExist()
    composeRule.onNodeWithText("Editar hoja").assertDoesNotExist()
    composeRule.onNodeWithText("Crear PDF").assertDoesNotExist()

    val criticalTags =
      listOf(
        "btn_ajustes_app",
        "chip_modo_lote",
        "btn_volver_editor",
        "btn_editor_direct_studio",
        "btn_editor_rotate",
        "btn_editor_del",
        "visor_zoom_pill",
      )
    criticalTags.forEach { tag ->
      val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
      assertTrue(
        "El control '$tag' debe mantener altura táctil >= 48 dp (actual=${bounds.height})",
        bounds.height.value >= 47.5f,
      )
    }
  }
}
