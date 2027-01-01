package com.nextscan.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.FrequentUserProfile
import com.nextscan.app.domain.model.PdfAcroFieldType
import com.nextscan.app.domain.model.PdfAcroFieldUpdate
import com.nextscan.app.domain.model.PdfAcroFormField
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfReviewAnnotationSpec
import com.nextscan.app.domain.model.PdfReviewMarkupType
import com.nextscan.app.domain.model.SavedStampAsset
import com.nextscan.app.ui.components.PdfAcroFormDialog
import com.nextscan.app.ui.components.PdfAdvancedToolsSheet
import com.nextscan.app.ui.components.PdfReviewToolsDialog
import com.nextscan.app.ui.components.StampStudioDialog
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite E2E de interfaz Compose (`360×780 dp`, objetivos `≥ 48 dp`) para la **Fase 3**:
 * - Hoja `PdfAdvancedToolsSheet` exponiendo las 4 acciones de Fase 3.
 * - `PdfReviewToolsDialog` (subrayado, tachado, nota adhesiva y dibujo libre `/Ink`).
 * - `PdfAcroFormDialog` (campos, autorrelleno con «Mis datos frecuentes» y guardado).
 * - `StampStudioDialog` (deslizador umbral, tintas y biblioteca «Mis sellos»).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanPhase3UiE2ETest {

  @get:Rule
  val composeRule = createComposeRule()

  private val sampleDoc = PdfDocumentEntry("d1", "Contrato_Fase3", "/tmp/c.pdf", 3, 18_000L, 1_700_000_000_000L)

  @Test
  fun `PdfAdvancedToolsSheet dispara las 4 acciones de Fase 3 con targets 48dp`() {
    val events = mutableListOf<String>()
    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfAdvancedToolsSheet(
            document = sampleDoc,
            onDismiss = {},
            onOpenCompare = {},
            onFlattenPdf = {},
            onSplitByMaxSizeMb = {},
            onSplitEveryNPages = {},
            onSplitOddEven = {},
            onNormalizeSize = {},
            onImpose = { _, _ -> },
            onConvertGrayscale = {},
            onRepairPdf = {},
            onOpenReviewTools = { events += "review" },
            onOpenAcroForm = { events += "form" },
            onOpenStampStudio = { events += "stamps" },
            onExtractAllImages = { events += "images" },
          )
        }
      }
    }
    composeRule.waitForIdle()
    listOf("btn_fase3_anotar", "btn_fase3_acroform", "btn_fase3_sellos", "btn_fase3_extraer_imagenes").forEach { tag ->
      composeRule.onNodeWithTag(tag).assertHasClickAction().assertHeightIsAtLeast(48.dp)
        .performSemanticsAction(SemanticsActions.OnClick)
    }
    assertEquals(listOf("review", "form", "stamps", "images"), events)
  }

  @Test
  fun `PdfReviewToolsDialog permite elegir nota adhesiva escribir y guardar con target 48dp`() {
    var savedSpec: PdfReviewAnnotationSpec? = null
    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfReviewToolsDialog(
            document = sampleDoc,
            onApply = { savedSpec = it },
            onDismiss = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dialogo_revision_pdf_fase3").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_cerrar_revision").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("chip_anot_sticky_note").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("input_nota_revision").performTextInput("Revisar cláusula 4")
    composeRule.onNodeWithTag("btn_guardar_anotacion").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(PdfReviewMarkupType.STICKY_NOTE, savedSpec?.type)
    assertEquals("Revisar cláusula 4", savedSpec?.noteText)
  }

  @Test
  fun `PdfAcroFormDialog autorrellena desde datos frecuentes y guarda actualizaciones`() {
    var savedUpdates: List<PdfAcroFieldUpdate> = emptyList()
    val fields =
      listOf(
        PdfAcroFormField(5, "nombre_completo", "Nombre completo", PdfAcroFieldType.TEXT, textValue = ""),
        PdfAcroFormField(6, "acepta", "Acepto términos", PdfAcroFieldType.CHECKBOX, isChecked = false),
      )
    val profile = FrequentUserProfile(fullName = "Marta Ruiz", requireBiometricForAutofill = false)

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfAcroFormDialog(
            document = sampleDoc,
            isLoading = false,
            fields = fields,
            frequentProfile = profile,
            onSaveProfile = {},
            onSaveForm = { savedUpdates = it },
            onDismiss = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dialogo_acroform_fase3").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_autorrellenar_acroform").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("chk_acro_6").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("btn_guardar_acroform").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(2, savedUpdates.size)
    assertEquals("Marta Ruiz", savedUpdates[0].textValue)
    assertTrue(savedUpdates[1].isChecked)
  }

  @Test
  fun `StampStudioDialog muestra deslizador umbral biblioteca Mis sellos y permite estampar o borrar`() {
    var stampedId = ""
    var deletedId = ""
    val stamps = listOf(SavedStampAsset("st1", "Pagado", "/tmp/nonexistent.png", 1_700_000_000_000L))
    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          StampStudioDialog(
            document = sampleDoc,
            savedStamps = stamps,
            onSaveStamp = { _, _ -> },
            onDeleteStamp = { deletedId = it },
            onStampOntoPdf = { stamp, _ -> stampedId = stamp.id },
            onDismiss = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dialogo_estudio_sellos_fase3").assertIsDisplayed()
    composeRule.onNodeWithTag("slider_umbral_sello").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("btn_importar_foto_sello").assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("lista_estudio_sellos").performScrollToNode(hasTestTag("btn_estampar_sello_Pagado"))
    composeRule.onNodeWithTag("btn_estampar_sello_Pagado").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals("st1", stampedId)
    composeRule.onNodeWithTag("btn_borrar_sello_Pagado").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    assertEquals("st1", deletedId)
  }
}
