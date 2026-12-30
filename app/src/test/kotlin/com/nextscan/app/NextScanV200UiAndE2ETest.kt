package com.nextscan.app

import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.OcrLanguagePack
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.components.AppLanguagePickerSheet
import com.nextscan.app.ui.components.DestructiveRedactionConfirmDialog
import com.nextscan.app.ui.components.OcrLanguagesManagerSheet
import com.nextscan.app.ui.components.PdfPasswordUnlockDialog
import com.nextscan.app.ui.components.PdfSafeReadConfirmSheet
import com.nextscan.app.ui.components.ProtectPdfPasswordDialog
import com.nextscan.app.ui.components.ScannerBatchReviewDialog
import com.nextscan.app.ui.components.VisualEffectsBottomSheet
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.provideNextScanStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas E2E de interfaz y accesibilidad (`360 dp`, objetivos táctiles `≥ 48 dp`) para **NextScan v2.0.0**:
 * - Desbloqueo de PDF con contraseña y botón de visibilidad.
 * - Hoja de Modo de Lectura Segura con lista de amenazas neutralizadas.
 * - Diálogo de protección AES-128 con validación de coincidencia.
 * - Confirmación de censura irreversible con coordenadas normalizadas.
 * - Interruptor opcional «PDF buscable (OCR)» en el lote del escáner.
 * - Cambio reactivo bilingüe ES ↔ EN y gestor de paquetes OCR sin conexión.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanV200UiAndE2ETest {

  @get:Rule val composeRule = createComposeRule()

  @Test
  fun dialogoDesbloqueoPdfValidaEntradaEnmascaradaYEntregaClave() {
    var receivedPassword = ""
    composeRule.setContent {
      NextScanTheme {
        PdfPasswordUnlockDialog(
          documentName = "Extracto_Bancario.pdf",
          errorMessage = null,
          onConfirmPassword = { chars -> receivedPassword = String(chars) },
          onDismiss = {},
        )
      }
    }

    composeRule.onNodeWithTag("dialog_desbloquear_pdf").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_toggle_password_visibility").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("input_password_pdf").performTextInput("Secreta2026")
    composeRule.onNodeWithTag("btn_confirmar_desbloqueo").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals("Secreta2026", receivedPassword)
  }

  @Test
  fun hojaModoLecturaSeguraMuestraElementosActivosYConfirmaApertura() {
    var safeConfirmed = false
    composeRule.setContent {
      NextScanTheme {
        PdfSafeReadConfirmSheet(
          documentName = "Formulario_Gobierno.pdf",
          detectedFeatures = listOf("Scripts incrustados (/JS)", "Formulario dinámico (/XFA)"),
          onConfirmSafeOpen = { safeConfirmed = true },
          onDismiss = {},
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("sheet_modo_lectura_segura").assertIsDisplayed()
    composeRule.onNodeWithText("• Scripts incrustados (/JS)").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_abrir_modo_seguro")
      .assertHeightIsAtLeast(48.dp)
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("Debe invocar la apertura saneada en Modo Seguro", safeConfirmed)
  }

  @Test
  fun dialogoProtegerPdfValidaCoincidenciaYEnviaClaveAes128() {
    var chosenPassword = ""
    composeRule.setContent {
      NextScanTheme {
        ProtectPdfPasswordDialog(
          documentName = "Contrato_Final",
          onConfirmProtect = { chars -> chosenPassword = String(chars) },
          onDismiss = {},
        )
      }
    }

    composeRule.onNodeWithTag("dialog_proteger_pdf").assertIsDisplayed()
    composeRule.onNodeWithTag("input_nueva_clave_pdf").performTextInput("Clave123")
    composeRule.onNodeWithTag("input_confirmar_clave_pdf").performTextInput("Clave123")
    composeRule.onNodeWithTag("btn_confirmar_proteger_pdf").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals("Clave123", chosenPassword)
  }

  @Test
  fun dialogoCensuraIrreversibleEmiteRectangulosNormalizados() {
    var capturedRects: List<PdfRedactionRect> = emptyList()
    composeRule.setContent {
      NextScanTheme {
        DestructiveRedactionConfirmDialog(
          page1Based = 2,
          onConfirmRedact = { rects -> capturedRects = rects },
          onDismiss = {},
        )
      }
    }

    composeRule.onNodeWithTag("dialog_confirmar_censura").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_aplicar_censura_irreversible").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(1, capturedRects.size)
    assertTrue("El rectángulo de censura debe tener dimensiones válidas", capturedRects[0].widthNorm > 0.5f && capturedRects[0].heightNorm > 0.05f)
  }

  @Test
  fun loteEscanerPermiteActivarPdfBuscableOcrEnPantalla360dp() {
    var searchableState = false
    composeRule.setContent {
      NextScanTheme {
        var checked by remember { mutableStateOf(false) }
        ScannerBatchReviewDialog(
          scannedPages = listOf(
            ScannedPageItem("p1", "/tmp/r.jpg", "/tmp/p.jpg", DocumentQuadModel(), ScanFilterMode.MODO_LENTE_DIFICIL, ""),
          ),
          exportProfile = PdfExportProfile.EQUILIBRADA,
          docName = "Factura_Abril",
          isBusy = false,
          thumbnailLoader = PdfThumbnailLoader(),
          onDocNameChange = {},
          onSelectExportProfile = {},
          onInspectPage = {},
          onMovePage = { _, _ -> },
          onRemovePage = {},
          onExportPdf = { _, _ -> },
          onDismiss = {},
          embedSearchableOcr = checked,
          onToggleEmbedSearchableOcr = { next ->
            checked = next
            searchableState = next
          },
        )
      }
    }

    composeRule.onNodeWithTag("switch_pdf_buscable_lote").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
    assertTrue("El interruptor de PDF buscable debe alternar a activo", searchableState)
  }

  @Test
  fun cambioReactivoBilingueEsEnYGestorIdiomasOcrFuncionanEnAjustes() {
    var toggledPack = ""
    var importTriggered = false
    composeRule.setContent {
      var lang by remember { mutableStateOf(AppLanguageOption.SPANISH) }
      var showLangSheet by remember { mutableStateOf(false) }
      var showOcrSheet by remember { mutableStateOf(false) }
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(lang)) {
          VisualEffectsBottomSheet(
            selectedPreference = GlassPreference.AUTO,
            activeDecision = GlassDecision(GlassTier.FLAT, "Modo sólido"),
            onSelectPreference = {},
            onDismiss = {},
            onOpenLanguagePicker = { showLangSheet = true },
            onOpenOcrLanguagesManager = { showOcrSheet = true },
          )
          if (showLangSheet) {
            AppLanguagePickerSheet(
              selectedOption = lang,
              onSelectLanguage = { lang = it },
              onDismiss = { showLangSheet = false },
            )
          }
          if (showOcrSheet) {
            OcrLanguagesManagerSheet(
              packs = listOf(
                OcrLanguagePack("spa", "Español", isBundled = true, isActive = true, sizeBytes = 2_000_000),
                OcrLanguagePack("eng", "Inglés", isBundled = false, isActive = false, sizeBytes = 4_000_000),
              ),
              onTogglePack = { toggledPack = it },
              onImportDictionary = { importTriggered = true },
              onDeletePack = {},
              onDismiss = { showOcrSheet = false },
            )
          }
        }
      }
    }

    composeRule.waitForIdle()
    // Inicia en español, cambia a inglés y verifica actualización instantánea
    composeRule.onNodeWithText("Ajustes y acerca de").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_ajustes_idioma")
      .performScrollTo()
      .assertHeightIsAtLeast(48.dp)
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("opcion_idioma_en")
      .assertHeightIsAtLeast(48.dp)
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Settings & about").assertIsDisplayed()

    // Abre el gestor de idiomas OCR y verifica activación e importación
    composeRule.onNodeWithTag("btn_ajustes_idiomas_ocr")
      .performScrollTo()
      .assertHeightIsAtLeast(48.dp)
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("ocr_pack_row_eng")
      .assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("eng", toggledPack)
    composeRule.onNodeWithTag("btn_importar_diccionario_ocr")
      .assertHeightIsAtLeast(48.dp)
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue(importTriggered)
    assertFalse(toggledPack.isEmpty())
  }
}
