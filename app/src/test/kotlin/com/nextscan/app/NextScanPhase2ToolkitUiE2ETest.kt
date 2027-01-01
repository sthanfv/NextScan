package com.nextscan.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.PdfComparisonReport
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfImpositionMode
import com.nextscan.app.domain.model.PdfPageComparisonResult
import com.nextscan.app.domain.model.PdfPageDiffStatus
import com.nextscan.app.domain.model.PdfStandardPageSize
import com.nextscan.app.ui.components.LibraryBatchSelectionBar
import com.nextscan.app.ui.components.PdfAdvancedToolsSheet
import com.nextscan.app.ui.components.PdfCompareDialog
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
 * Suite E2E de interfaz Compose (estándar Android/Google en pantalla compacta `360×780 dp`)
 * para la Fase 2 — Arsenal Avanzado PDF:
 * - Valida la hoja `PdfAdvancedToolsSheet` y todas sus acciones con targets táctiles `≥ 48 dp`.
 * - Valida el diálogo `PdfCompareDialog` (selección, insignias, filtros y líneas `+` / `−`).
 * - Valida el botón `Unir + Índice` en la barra de selección por lotes de la biblioteca.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanPhase2ToolkitUiE2ETest {

  @get:Rule
  val composeRule = createComposeRule()

  private val docBase = PdfDocumentEntry("d1", "Contrato_Base", "/tmp/a.pdf", 4, 20_480L, 1_700_000_000_000L)
  private val docAlt = PdfDocumentEntry("d2", "Contrato_Final", "/tmp/b.pdf", 5, 24_576L, 1_700_000_010_000L)

  @Test
  fun `PdfAdvancedToolsSheet expone chips 48dp y dispara todas las acciones de Fase 2`() {
    val events = mutableListOf<String>()

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfAdvancedToolsSheet(
            document = docBase,
            onDismiss = { events += "dismiss" },
            onOpenCompare = { events += "compare" },
            onFlattenPdf = { events += "flatten" },
            onSplitByMaxSizeMb = { events += "split_mb:$it" },
            onSplitEveryNPages = { events += "split_n:$it" },
            onSplitOddEven = { events += "split_odd_even" },
            onNormalizeSize = { events += "norm:${it.name}" },
            onImpose = { mode, sz -> events += "impose:${mode.name}:${sz.name}" },
            onConvertGrayscale = { events += "gray" },
            onRepairPdf = { events += "repair" },
          )
        }
      }
    }
    composeRule.waitForIdle()

    // Selector de peso, páginas por fragmento y formato con accesibilidad >= 48 dp
    composeRule.onNodeWithTag("chip_peso_5mb").assertHasClickAction().assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.onNodeWithTag("chip_cada_5p").assertHasClickAction().assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.onNodeWithTag("chip_formato_letter").assertHasClickAction().assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    val actionTags =
      listOf(
        "btn_fase2_comparar",
        "btn_fase2_aplanar",
        "btn_fase2_reparar",
        "btn_fase2_dividir_peso",
        "btn_fase2_dividir_cada_n",
        "btn_fase2_dividir_pares_impares",
        "btn_fase2_normalizar",
        "btn_fase2_nup_2",
        "btn_fase2_nup_4",
        "btn_fase2_folleto",
        "btn_fase2_grises",
      )
    actionTags.forEach { tag ->
      composeRule.onNodeWithTag(tag).assertHasClickAction().assertHeightIsAtLeast(48.dp)
        .performSemanticsAction(SemanticsActions.OnClick)
    }
    composeRule.waitForIdle()

    assertTrue(events.contains("compare"))
    assertTrue(events.contains("flatten"))
    assertTrue(events.contains("repair"))
    assertTrue(events.contains("split_mb:5"))
    assertTrue(events.contains("split_n:5"))
    assertTrue(events.contains("split_odd_even"))
    assertTrue(events.contains("norm:${PdfStandardPageSize.LETTER.name}"))
    assertTrue(events.contains("impose:${PdfImpositionMode.N_UP_2.name}:${PdfStandardPageSize.LETTER.name}"))
    assertTrue(events.contains("impose:${PdfImpositionMode.N_UP_4.name}:${PdfStandardPageSize.LETTER.name}"))
    assertTrue(events.contains("impose:${PdfImpositionMode.BOOKLET.name}:${PdfStandardPageSize.LETTER.name}"))
    assertTrue(events.contains("gray"))
  }

  @Test
  fun `PdfCompareDialog permite elegir documento mostrar diferencias y filtrar paginas`() {
    var picked: PdfDocumentEntry? = null
    var closed = false

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfCompareDialog(
            baseDocument = docBase,
            candidates = listOf(docBase, docAlt),
            isComparing = false,
            report = null,
            errorMessage = null,
            onSelectTarget = { picked = it },
            onDismiss = { closed = true },
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dialogo_comparar_pdfs").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_cerrar_comparador").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("item_comparar_Contrato_Final").assertHasClickAction().performClick()
    assertEquals(docAlt.id, picked?.id)
    composeRule.onNodeWithTag("btn_cerrar_comparador").performClick()
    assertTrue(closed)
  }

  @Test
  fun `PdfCompareDialog renderiza resumen de informe y alterna entre solo cambios y todas`() {
    val report =
      PdfComparisonReport(
        firstDocName = "Contrato_Base",
        secondDocName = "Contrato_Final",
        firstPageCount = 2,
        secondPageCount = 2,
        pages =
          listOf(
            PdfPageComparisonResult(1, PdfPageDiffStatus.IDENTICAL, 0f, emptyList(), emptyList()),
            PdfPageComparisonResult(2, PdfPageDiffStatus.MODIFIED, 4.2f, listOf("Precio final 250"), listOf("Precio final 180")),
          ),
        visualComparisonUsed = true,
      )

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfCompareDialog(
            baseDocument = docBase,
            candidates = listOf(docBase, docAlt),
            isComparing = false,
            report = report,
            errorMessage = null,
            onSelectTarget = {},
            onDismiss = {},
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Idénticas: 1").assertIsDisplayed()
    composeRule.onNodeWithText("Modificadas: 1").assertIsDisplayed()
    composeRule.onNodeWithTag("card_diff_pagina_2").assertIsDisplayed()
    composeRule.onNodeWithText("− Precio final 180").assertIsDisplayed()
    composeRule.onNodeWithText("+ Precio final 250").assertIsDisplayed()

    composeRule.onNodeWithTag("chip_filtro_todas_paginas").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("card_diff_pagina_1").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_filtro_solo_cambios").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("card_diff_pagina_1").assertDoesNotExist()
  }

  @Test
  fun `LibraryBatchSelectionBar muestra Unir mas Indice con 2 o mas documentos y target 48dp`() {
    var mergeWithTocCalls = 0
    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          LibraryBatchSelectionBar(
            selectedCount = 2,
            allVisibleSelected = true,
            onToggleSelectAll = {},
            onClearSelection = {},
            onShareSelected = {},
            onMoveSelected = {},
            onSaveSelectedToDownloads = {},
            onMergeSelected = {},
            onDeleteSelected = {},
            onMergeWithOutlines = { mergeWithTocCalls++ },
          )
        }
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_unir_con_indice")
      .assertIsDisplayed()
      .assertHasClickAction()
      .assertHeightIsAtLeast(48.dp)
      .performClick()
    assertEquals(1, mergeWithTocCalls)
  }
}
