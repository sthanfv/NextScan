package com.nextscan.app

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.BiometricLockGate
import com.nextscan.app.ui.components.DestructiveRedactionConfirmDialog
import com.nextscan.app.ui.components.DocumentsLibraryTopHeader
import com.nextscan.app.ui.components.EditorMinimalHeader
import com.nextscan.app.ui.components.OcrResultDialog
import com.nextscan.app.ui.components.PdfSafeReadConfirmSheet
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.provideNextScanStrings
import com.nextscan.app.ui.viewmodel.OcrResultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite UI Compose pura (`360 dp`) para verificar la remediación visual y de concurrencia de
 * clics de los hallazgos `H-04`, `H-05` y `H-12` sin acoplar `ViewModel` ni hilos bloqueantes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanAuditHardeningUiTest {

  @get:Rule val composeRule = createComposeRule()

  @Test
  fun h04HojaModoLecturaSeguraConfirmaSinInvocarDismissPrematuroYBloqueaDobleClic() {
    var confirmCalls = 0
    var dismissCalls = 0
    composeRule.setContent {
      NextScanTheme {
        PdfSafeReadConfirmSheet(
          documentName = "Formulario_Gobierno.pdf",
          detectedFeatures = listOf("Formulario dinámico (/XFA)"),
          onConfirmSafeOpen = { confirmCalls++ },
          onDismiss = { dismissCalls++ },
        )
      }
    }
    composeRule.waitForIdle()
    val btn = composeRule.onNodeWithTag("btn_abrir_modo_seguro")
    btn.performSemanticsAction(SemanticsActions.OnClick)
    btn.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    assertEquals("Confirmar Modo Seguro solo debe dispararse una vez", 1, confirmCalls)
    assertEquals("No debe llamar a onDismiss antes de confirmar", 0, dismissCalls)
  }

  @Test
  fun h05BiometricLockGateAisladoNoExponeArbolDeBiblioteca() {
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(AppLanguageOption.SPANISH)) {
          BiometricLockGate(errorMessage = null, onUnlockClick = {})
        }
      }
    }
    composeRule.onNodeWithTag("biometric_lock_gate").assertIsDisplayed()
    assertTrue(
      "Con bóveda bloqueada no debe montarse la biblioteca",
      composeRule.onAllNodesWithText("Documentos").fetchSemanticsNodes().isEmpty(),
    )
  }

  @Test
  fun h12GuardiaAntiDobleClicEnCensuraYTraduccionBilingueIngles() {
    var redactCalls = 0
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(AppLanguageOption.ENGLISH)) {
          DestructiveRedactionConfirmDialog(
            page1Based = 1,
            onConfirmRedact = { redactCalls++ },
            onDismiss = {},
          )
        }
      }
    }
    composeRule.onNodeWithText("Top").assertIsDisplayed()
    val btn = composeRule.onNodeWithTag("btn_aplicar_censura_irreversible")
    btn.performClick()
    btn.performClick()
    assertEquals("El doble clic rápido solo debe disparar la censura una vez", 1, redactCalls)
  }

  @Test
  fun h12CabecerasDeBibliotecaYEditorTraducenAlIngles() {
    val doc = PdfDocumentEntry("n.pdf", "Invoice", "/tmp/n.pdf", 2, 1024L, 1L)
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(AppLanguageOption.ENGLISH)) {
          Column {
            DocumentsLibraryTopHeader(2, 0, false, {}, {}, {}, {})
            EditorMinimalHeader(doc, 2, false, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
          }
        }
      }
    }
    composeRule.onNodeWithText("Documents").assertIsDisplayed()
    composeRule.onNodeWithText("Save").assertIsDisplayed()
  }

  @Test
  fun h12DialogoOcrTraduceAlIngles() {
    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(AppLanguageOption.ENGLISH)) {
          OcrResultDialog(OcrResultState("Invoice", 1, "Total 100"), {}, {})
        }
      }
    }
    composeRule.onNodeWithText("Extracted text (OCR)").assertIsDisplayed()
  }
}
