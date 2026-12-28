package com.nextscan.app

import android.content.Context
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.fonts.SecureHttpsTransport
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.RichDocumentPdfCompiler
import com.nextscan.app.data.storage.RichDocumentDraftStore
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DocumentMarginPreset
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocFontFamily
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.domain.model.RichDocumentTemplate
import com.nextscan.app.ui.components.CreateActionBottomSheet
import com.nextscan.app.ui.components.FloatingInlineTextEditorDialog
import com.nextscan.app.ui.components.UnsavedComposerPageSwitchDialog
import com.nextscan.app.ui.screens.RichDocumentWriterDialog
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas integrales de v1.17.0:
 * 1) Regresión crítica de descarga de fuentes bajo Modo Avión + Wi-Fi y equivalentes propietarios («Verdana» → «Open Sans»).
 * 2) Compilación PDF 1.4 multipágina con justificado real (`Tw`), subrayado, listas, tablas con cabecera repetida y numeración.
 * 3) Autoguardado atómico del borrador de redacción en disco local.
 * 4) Justificado real en el Compositor Visual (`LocalPdfVectorWriter`) y controles táctiles en burbuja de texto.
 * 5) Redactor tipo Word en pantalla móvil de 360 dp, plantillas en 1 toque y guardia de cambios al cambiar de hoja.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanRichWriterAndOfficeV117Test {

  @get:Rule val composeRule = createComposeRule()

  @Test
  fun fuentePropietariaVerdanaSugiereEquivalenteAbiertoDescargableYGatewayNoBloqueaPorEstadoRed() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val catalog = PdfFontCatalogManager(context)

    val (_, suggestedFamily) = catalog.matchDetectedPdfFont("Verdana-Bold", "sans")
    assertEquals("Open Sans", suggestedFamily)

    // Simula un escenario de Modo Avión + Wi-Fi donde HTTPS se intenta antes de consultar ConnectivityManager
    var networkCalls = 0
    val gateway =
      SecureGoogleFontGateway(
        catalogManager = catalog,
        context = context,
        transport = SecureHttpsTransport { _, _, _ ->
          networkCalls++
          throw IOException("timeout simulado para validar intento HTTPS directo")
        },
      )
    val result = gateway.downloadAndVerifyFontFamily("Open Sans")
    assertTrue("Debe intentar siempre el transporte HTTPS real antes de diagnosticar sin red", networkCalls >= 1)
    assertTrue(result.isFailure)
  }

  @Test
  fun compiladorMultipaginaGeneraPdfValidoConJustificadoTablasLargasYNumeracion() {
    val manyRows = (1..42).map { i -> listOf("Ítem $i", "Descripción detallada del concepto número $i", "$${i * 150}", "Vigente") }
    val draft =
      RichDocumentDraft(
        title = "Informe Técnico Integral",
        pageFormat = PdfPageFormat.CARTA,
        marginPreset = DocumentMarginPreset.JURIDICO,
        fontFamily = RichDocFontFamily.SERIF,
        headerText = "INFORME EJECUTIVO DE AUDITORÍA",
        footerText = "Confidencial — Uso interno",
        showPageNumbers = true,
        blocks = listOf(
          RichDocBlock.Heading(text = "INFORME ANUAL DE OPERACIONES", level = 1, alignment = ComposerTextAlignment.CENTER),
          RichDocBlock.Paragraph(
            text = "Este párrafo extenso verifica el ajuste multilínea y el espaciado entre palabras con el operador Tw " +
              "de PDF 1.4 para lograr justificado real de extremo a extremo dentro de los márgenes definidos.",
            alignment = ComposerTextAlignment.JUSTIFY,
            isUnderline = true,
            firstLineIndentPt = 18f,
          ),
          RichDocBlock.BulletList(
            items = listOf("Primer hallazgo documentado con respaldo verificable.", "Segundo hallazgo con seguimiento activo."),
            ordered = true,
            alignment = ComposerTextAlignment.LEFT,
          ),
          RichDocBlock.Callout(title = "Resumen clave", body = "Todos los indicadores superaron el umbral trimestral."),
          RichDocBlock.Table(headers = listOf("Código", "Concepto", "Valor", "Estado"), rows = manyRows),
          RichDocBlock.PageBreak(),
          RichDocBlock.Heading(text = "CIERRE Y FIRMA", level = 2, alignment = ComposerTextAlignment.RIGHT),
          RichDocBlock.SignatureBlock(signerName = "Dra. Sofía Martínez", signerRole = "Dirección General", alignment = ComposerTextAlignment.CENTER),
        ),
      )

    val compiled = RichDocumentPdfCompiler.compile(draft).getOrThrow()
    assertTrue("Un documento con 42 filas + salto manual debe generar ≥ 3 páginas", compiled.pageCount >= 3)
    assertTrue(DocumentSecurityValidator.validatePdfBytes(compiled.pdfBytes).isSuccess)
    val pdfText = String(compiled.pdfBytes, Charsets.ISO_8859_1)
    assertTrue("Debe contener operador de justificado Tw", pdfText.contains(" Tw "))
    assertTrue("Debe incluir encabezado y numeración Página 1 de N", pdfText.contains("INFORME EJECUTIVO") && pdfText.contains("1 de ${compiled.pageCount}"))
  }

  @Test
  fun autoguardadoLocalDeBorradorPreservaTodosLosBloquesYConfiguracion() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    RichDocumentDraftStore.clearDraft(context)
    assertNull(RichDocumentDraftStore.loadDraft(context))

    val original = RichDocumentTemplate.ESCRITO_JURIDICO.createDraft(folder = "Jurídico").copy(
      headerText = "EXPEDIENTE 2026-001",
      footerText = "Radicado interno",
    )
    RichDocumentDraftStore.saveDraft(context, original)
    val loaded = RichDocumentDraftStore.loadDraft(context)
    assertNotNull(loaded)
    assertEquals(original.title, loaded!!.title)
    assertEquals(original.folder, loaded.folder)
    assertEquals(original.pageFormat, loaded.pageFormat)
    assertEquals(original.marginPreset, loaded.marginPreset)
    assertEquals(original.headerText, loaded.headerText)
    assertEquals(original.blocks.size, loaded.blocks.size)
    RichDocumentDraftStore.clearDraft(context)
    assertNull(RichDocumentDraftStore.loadDraft(context))
  }

  @Test
  fun compositorVisualSoportaAlineacionJustificadaEnVectorWriterYBurbujaDeTexto() {
    val layer =
      PageComposerLayer.TextBox(
        id = "tb-justify",
        xNorm = 0.1f,
        yNorm = 0.2f,
        widthNorm = 0.65f,
        heightNorm = 0.22f,
        text = "Línea larga de prueba para verificar que el compositor visual aplica espaciado justificado limpio dentro de la caja.",
        fontSizePt = 12f,
        alignment = ComposerTextAlignment.JUSTIFY,
      )
    val pdfBytes = LocalPdfVectorWriter.assemblePages(listOf(LocalPdfVectorWriter.VectorPageSpec(layers = listOf(layer))))
    assertTrue(DocumentSecurityValidator.validatePdfBytes(pdfBytes).isSuccess)
    assertTrue("El escritor vectorial debe emitir operador Tw al justificar", String(pdfBytes, Charsets.ISO_8859_1).contains(" Tw "))

    var selectedAlign = ComposerTextAlignment.LEFT
    composeRule.setContent {
      NextScanTheme {
        FloatingInlineTextEditorDialog(
          initialText = "Texto de prueba",
          coverBackground = false,
          initialAlignment = selectedAlign,
          initialBold = false,
          initialItalic = false,
          onDismiss = {},
          onApplyText = {},
          onApplyFormatted = { _, align, _, _ -> selectedAlign = align },
        )
      }
    }
    composeRule.onNodeWithTag("btn_burbuja_align_justify").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("btn_burbuja_negrita").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_burbuja_cursiva").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_listo_burbuja_texto").performClick()
    assertEquals(ComposerTextAlignment.JUSTIFY, selectedAlign)
  }

  @Test
  fun redactorTipoWordYMenuCrearFuncionanEnPantallaMovil360dp() {
    var openWriterClicks = 0
    composeRule.setContent {
      NextScanTheme {
        CreateActionBottomSheet(
          onDismiss = {},
          onConfirmBlankPdf = {},
          onStartCameraScan = {},
          onImportPdf = {},
          onImportPhotos = {},
          onStartRichWriter = { openWriterClicks++ },
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_crear_documento_redactado").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(1, openWriterClicks)
  }

  @Test
  fun redactorMultipaginaPermitePlantillasYCompilacionDirectaYGuardiaCambioHoja() {
    var compiledPages = 0
    var applySwitchCount = 0
    val showGuard = mutableStateOf(false)
    composeRule.setContent {
      NextScanTheme {
        if (!showGuard.value) {
          RichDocumentWriterDialog(
            initialFolder = "Trabajo",
            existingFolders = listOf("Trabajo", "Personal"),
            savedSignaturePng = null,
            onDismiss = {},
            onPdfCompiled = { _, _, bytes, pages ->
              assertTrue(DocumentSecurityValidator.validatePdfBytes(bytes).isSuccess)
              compiledPages = pages
            },
            onError = { msg -> throw AssertionError("No debía fallar: $msg") },
          )
        } else {
          UnsavedComposerPageSwitchDialog(
            currentPage = 1,
            targetPage = 2,
            onApplyAndSwitch = { applySwitchCount++ },
            onDiscardAndSwitch = {},
            onCancel = {},
          )
        }
      }
    }
    composeRule.onNodeWithTag("dialog_redactor_documentos").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_plantilla_informe_tabla").performClick()
    composeRule.onNodeWithText("INFORME EJECUTIVO").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_compilar_documento_pdf").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000L) { compiledPages >= 1 }
    assertTrue("Debe compilar un PDF válido desde la interfaz", compiledPages >= 1)

    composeRule.runOnUiThread { showGuard.value = true }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_aplicar_y_cambiar_hoja").assertIsDisplayed().performClick()
    assertEquals(1, applySwitchCount)
  }
}
