package com.nextscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.AutoTextPaginator
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.AutoPaginationPlan
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.ui.components.FloatingInlineTextEditorDialog
import com.nextscan.app.ui.theme.NextScanTheme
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
 * Pruebas unitarias, de integración PDF y E2E Compose en `360 dp` para la **paginación automática
 * de textos largos** (`v2.2.2`): cálculo real según tamaño/fuente, límites seguros (`60 000`
 * caracteres / `40` hojas), herencia de estilo y generación real de PDF multipágina.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NextScanAutoPaginationV222Test {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun paginacionAutomaticaDivideTextoLargoSinPerderPalabrasYRespetaTamanoGigante() {
    val sampleParagraph = "Esta es una prueba real de paginación automática en NextScan con palabras completas. "
    val longText = sampleParagraph.repeat(120) // ~10 200 caracteres

    val planNormal = AutoTextPaginator.plan(longText, fontSizePt = 11.5f, lineSpacingMult = 1.25f)
    assertTrue(planNormal.isWithinLimits)
    assertTrue("Debe requerir páginas adicionales en 11.5 pt", planNormal.extraPagesNeeded >= 1)
    val joinedWords = planNormal.chunks.joinToString(" ").split(Regex("\\s+")).filter { it.isNotBlank() }.size
    val originalWords = longText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
    assertEquals("No debe perderse ninguna palabra al dividir entre hojas", originalWords, joinedWords)

    // Con tamaño gigante (200 pt) caben muy pocas palabras por hoja -> exige más hojas
    val shortHugeText = "Título gigante de prueba para comprobar paginación automática real."
    val planHuge = AutoTextPaginator.plan(shortHugeText, fontSizePt = 200f, lineSpacingMult = 1.15f)
    assertTrue("Con 200 pt debe necesitar varias páginas", planHuge.extraPagesNeeded >= 2)
  }

  @Test
  fun paginacionAutomaticaBloqueaExcesoDeCaracteresYExcesoDePaginasConMensajeProfesional() {
    val tooManyChars = "a".repeat(AutoPaginationLimits.MAX_TOTAL_CHARS + 500)
    val resChars = AutoTextPaginator.plan(tooManyChars, fontSizePt = 11.5f)
    assertFalse(resChars.isWithinLimits)
    assertNotNull(resChars.limitExceededMessage)
    assertTrue(resChars.limitExceededMessage.orEmpty().contains("límite seguro"))

    val tooManyPagesText = ("PALABRA GRANDE ").repeat(60)
    val resPages = AutoTextPaginator.plan(tooManyPagesText, fontSizePt = 200f)
    assertFalse(resPages.isWithinLimits)
    assertNotNull(resPages.limitExceededMessage)
    assertTrue(resPages.limitExceededMessage.orEmpty().contains("40 páginas nuevas"))
  }

  @Test
  fun integracionPdfMultipaginaGeneraDocumentoValidoConEstiloHeredado() {
    val tmpDir = kotlin.io.path.createTempDirectory("nextscan_autopag_test").toFile()
    try {
      val engine = AndroidLocalFallbackEngine(tmpDir)
      val baseBlank = engine.buildBlankPdf(595f, 842f, 1).getOrThrow()
      val text = "Párrafo jurídico de integración multipágina con tildes y eñe (ñ). ".repeat(90)
      val plan = AutoTextPaginator.plan(text, fontSizePt = 12f, lineSpacingMult = 1.25f)
      assertTrue(plan.isWithinLimits && plan.chunks.size >= 2)

      val extraBlank = engine.buildBlankPdf(595f, 842f, plan.extraPagesNeeded).getOrThrow()
      var merged = engine.mergePdfs(listOf(baseBlank, extraBlank)).getOrThrow()
      val totalPages = engine.inspectPdfPageCount(merged).getOrThrow()
      assertEquals(1 + plan.extraPagesNeeded, totalPages)

      val template = PageComposerLayer.TextBox(fontSizePt = 12f, alignment = ComposerTextAlignment.JUSTIFY, isBold = false)
      for ((idx, chunk) in plan.chunks.withIndex()) {
        val layer = template.copy(xNorm = 0.07f, yNorm = 0.065f, widthNorm = 0.86f, heightNorm = 0.87f, text = chunk)
        merged = engine.composePageLayersOnPdf(merged, PageCompositionBatch(idx + 1, listOf(layer))).getOrThrow()
      }
      assertEquals(totalPages, engine.inspectPdfPageCount(merged).getOrThrow())
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun dialogoFlotanteMuestraAvisoPaginacionCheckboxVinculadoYCreaPlanEn360Dp() {
    val longText = "Texto largo de ejemplo para probar la alerta y el botón de paginación automática. ".repeat(65)
    var capturedPlan: AutoPaginationPlan? = null
    var capturedLink = false

    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        Box(modifier = Modifier.width(360.dp)) {
          FloatingInlineTextEditorDialog(
            initialText = longText,
            coverBackground = true,
            fontSizePt = 12f,
            onDismiss = {},
            onApplyText = {},
            onApplyAutoPaginated = { plan, _, _, _, link ->
              capturedPlan = plan
              capturedLink = link
            },
          )
        }
      }
    }

    composeRule.onNodeWithTag("aviso_autopaginacion_activa").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("chk_vincular_estilo_paginas").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Vincular estilo en las páginas creadas").performScrollTo().assertIsDisplayed()
    val btn = composeRule.onNodeWithTag("btn_listo_burbuja_texto").assertIsDisplayed()
    val h = btn.fetchSemanticsNode().boundsInRoot.height
    assertTrue("El botón debe tener >= 48 dp ($h px)", h >= 48f)
    btn.performClick()
    composeRule.waitForIdle()

    val resolvedPlan = capturedPlan
    assertNotNull(resolvedPlan)
    assertTrue(resolvedPlan!!.requiresExtraPages)
    assertTrue(capturedLink)
    val dummyBatch = AutoPaginatedTextBatch(1, PageComposerLayer.TextBox(), resolvedPlan.chunks, capturedLink)
    assertEquals(resolvedPlan.chunks.size, dummyBatch.chunks.size)
  }
}
