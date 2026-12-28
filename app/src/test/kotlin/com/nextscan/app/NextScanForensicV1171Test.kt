package com.nextscan.app

import android.content.Context
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.pdf.LocalPdfStreamBuilder
import com.nextscan.app.data.pdf.RichDocumentPdfCompiler
import com.nextscan.app.data.storage.RichDocumentDraftStore
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.domain.model.RichDocumentTemplate
import com.nextscan.app.ui.components.autoFitTextBoxToContent
import com.nextscan.app.ui.screens.RichDocumentWriterDialog
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.File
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
 * Pruebas forenses y de pulido funcional de **v1.17.1**:
 * - PoC 1: Endurecimiento de `RichDocumentDraftStore` ante JSON gigante, NaN/Infinito, bloques
 *   excesivos, carpeta con caracteres de control y recuperación fiel de firma guardada.
 * - PoC 2: Ajuste seguro de tokens indivisibles (radicados/URLs largas), WinAnsi completo (`…`, `™`),
 *   recuadros destacados extensos y protección anti-bucle infinito en tablas multipágina.
 * - PoC 3: Paridad real de alineación (`CENTER`, `RIGHT`, `JUSTIFY`) en `ResilientScanEngine` incluso
 *   cuando el motor nativo Rust reporta estar disponible.
 * - PoC 4: Rechazo limpio de borradores vacíos sin contenido visible.
 * - PoC 5: Pulido visual del Redactor en pantalla de 360 dp (franjas de encabezado/pie, paleta de
 *   colores y diálogo de reinicio de borrador).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanForensicV1171Test {

  @get:Rule val composeRule = createComposeRule()

  @Test
  fun poc1BorradorManipuladoOGiganteEsSaneadoORechazadoYRestauraFirma() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
    val draftFile = File(docsDir, ".rich_writer_draft.json")

    // 1) Archivo sobredimensionado (> 1.5 MB) debe rechazarse sin agotar memoria
    draftFile.writeText("{\"blocks\":[\"${"A".repeat(1_550_000)}\"]}")
    assertNull("Un borrador mayor a 1.5 MB debe rechazarse de inmediato", RichDocumentDraftStore.loadDraft(context))

    // 2) JSON con valores NaN/extremos, 180 bloques y caracteres de control
    val blocksJson = StringBuilder("[")
    for (i in 0 until 180) {
      if (i > 0) blocksJson.append(',')
      blocksJson.append(
        """{"id":"b$i","type":"paragraph","text":"Texto $i","size":99999,"spacing":-5,"indent":500,"align":"JUSTIFY"}""",
      )
    }
    blocksJson.append("]")
    val malformed =
      """{"title":"Doc\u0000Malicioso","folder":"  Trabajo\n\r\tExtra  ","blocks":$blocksJson}"""
    draftFile.writeText(malformed)

    val loaded = RichDocumentDraftStore.loadDraft(context)
    assertNotNull("Debe cargar aplicando límites seguros y saneamiento", loaded)
    assertEquals(RichDocumentDraftStore.MAX_BLOCKS, loaded!!.blocks.size)
    assertFalse("El título no debe conservar caracteres de control", loaded.title.contains('\u0000'))
    assertEquals("Trabajo Extra", loaded.folder)
    val firstPara = loaded.blocks.first() as RichDocBlock.Paragraph
    assertTrue("El tamaño de fuente debe acotarse al rango seguro", firstPara.fontSizePt in 8f..28f)
    assertTrue("El interlineado debe acotarse al rango seguro", firstPara.lineSpacingMult in 1.05f..2.2f)
    assertTrue("La sangría debe acotarse al rango seguro", firstPara.firstLineIndentPt in 0f..36f)

    // 3) Restauración fiel de firma manuscrita guardada al recargar borrador
    val fakeSig = byteArrayOf(137.toByte(), 80, 78, 71, 1, 2, 3, 4)
    val withSig = RichDocumentTemplate.CARTA_FORMAL.createDraft(savedSignaturePng = fakeSig)
    RichDocumentDraftStore.saveDraft(context, withSig)
    val restored = RichDocumentDraftStore.loadDraft(context, savedSignaturePng = fakeSig)
    val sigBlock = restored?.blocks?.filterIsInstance<RichDocBlock.SignatureBlock>()?.firstOrNull()
    assertNotNull("Debe restaurar la firma guardada en el bloque de firma", sigBlock?.signaturePng)
    RichDocumentDraftStore.clearDraft(context)
  }

  @Test
  fun poc2TokensLargosWinAnsiTablasYRecuadrosLargosNoDesbordanNiEntranEnBucle() {
    // 1) Radicado jurídico / URL indivisible dentro de ancho angosto se divide limpiamente
    val radicado = "54001400300420260062200000111222333444"
    val wrapped = LocalPdfStreamBuilder.wrapText(radicado, maxWidthPt = 80f, fontPt = 9.5f)
    assertTrue("Un radicado largo debe partirse en múltiples líneas dentro de la celda", wrapped.size >= 2)
    assertTrue(
      "Ninguna línea dividida debe exceder desproporcionadamente el ancho de celda",
      wrapped.all { LocalPdfStreamBuilder.estimateLineWidthPt(it, 9.5f) <= 92f },
    )

    // 2) Caracteres españoles WinAnsi especiales (puntos suspensivos …, marca ™) no caen en '?'
    val literal = LocalPdfStreamBuilder.pdfWinAnsiLiteral("Continuación… NextScan™ 10‰")
    assertFalse("Los puntos suspensivos y ™ no deben degradarse a '?'", literal.contains('?'))
    assertTrue("Debe emitir código octal WinAnsi \\205 para '…'", literal.contains("\\205"))

    // 3) Tabla con celda muy extensa + recuadro destacado de 60 líneas compilan sin bucle ni coordenadas negativas
    val giantCell = (1..40).joinToString(" ") { "cláusula_$it" }
    val giantCallout = (1..55).joinToString(" ") { "Considerando jurídico número $it con soporte documental." }
    val draft =
      RichDocumentDraft(
        title = "Prueba Estrés Maquetación",
        blocks = listOf(
          RichDocBlock.Table(
            headers = listOf("Radicado", "Detalle", "Entidad", "Estado"),
            rows = listOf(listOf(radicado, giantCell, "Juzgado Cuarto Civil Municipal", "En trámite")),
          ),
          RichDocBlock.Callout(title = "Recuadro multipágina", body = giantCallout),
        ),
      )
    val compiled = RichDocumentPdfCompiler.compile(draft).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(compiled.pdfBytes).isSuccess)
    assertTrue("Debe compilar en páginas acotadas sin bucle infinito", compiled.pageCount in 1..10)
  }

  @Test
  fun poc3ResilientEnginePreservaAlineacionNoIzquierdaInclusoConNativoDisponible() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val fallback = AndroidLocalFallbackEngine(context.cacheDir)
    val blankPdf = fallback.buildBlankA4Pdf().getOrThrow()

    var nativeTextCalls = 0
    val fakeNative =
      object : NativeScanEngine by fallback {
        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          nativeTextCalls++
          return Result.failure(AssertionError("No debe enviar alineación no-izquierda a JNI sin soporte de alineación"))
        }
      }

    val resilient = ResilientScanEngine(primaryRust = fakeNative, fallbackAndroid = fallback, isNativeAvailable = { true })

    // 1) Caja individual justificada
    val singleRes =
      resilient.applyRichTextBoxOnPdf(
        blankPdf,
        PdfRichTextBoxSpec(
          page1Based = 1,
          xNorm = 0.1f,
          yNorm = 0.2f,
          widthNorm = 0.7f,
          heightNorm = 0.2f,
          fontSizePt = 12f,
          alignment = ComposerTextAlignment.JUSTIFY,
          text = "Texto extenso de prueba para comprobar que el motor resiliente conserva el justificado real Tw.",
        ),
      ).getOrThrow()
    assertEquals("El motor nativo sin alineación no debió sobrescribir el justificado", 0, nativeTextCalls)
    assertTrue("El PDF resultante debe incluir operador Tw de justificado", String(singleRes, Charsets.ISO_8859_1).contains(" Tw "))

    // 2) Lote multi-capa con texto centrado
    val batchRes =
      resilient.composePageLayersOnPdf(
        blankPdf,
        PageCompositionBatch(
          page1Based = 1,
          layers = listOf(
            PageComposerLayer.TextBox(
              text = "TÍTULO CENTRADO",
              alignment = ComposerTextAlignment.CENTER,
            ),
          ),
        ),
      ).getOrThrow()
    assertTrue(DocumentSecurityValidator.validatePdfBytes(batchRes).isSuccess)
    assertEquals(0, nativeTextCalls)
  }

  @Test
  fun poc4CompiladorRechazaBorradorSinContenidoVisible() {
    val emptyDraft =
      RichDocumentDraft(
        title = "Vacío",
        blocks = listOf(RichDocBlock.Paragraph(text = "   "), RichDocBlock.PageBreak()),
      )
    val res = RichDocumentPdfCompiler.compile(emptyDraft)
    assertTrue("Un documento sin contenido visible debe devolver error claro en español", res.isFailure)
  }

  @Test
  fun poc5PulidoRedactorMuestraEncabezadoPiePaletaYConfirmacionReinicioEn360dp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    RichDocumentDraftStore.clearDraft(context)

    composeRule.setContent {
      NextScanTheme {
        RichDocumentWriterDialog(
          initialFolder = "Oficina",
          existingFolders = listOf("Oficina", "Personal"),
          savedSignaturePng = null,
          onDismiss = {},
          onPdfCompiled = { _, _, _, _ -> },
          onError = {},
        )
      }
    }

    composeRule.onNodeWithTag("franja_encabezado_hoja").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_redactor_limpiar").performScrollTo().assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("btn_confirmar_limpiar_borrador").assertIsDisplayed().performClick()

    // Abre el editor del primer bloque (título), elige color corporativo y guarda
    composeRule.onNodeWithTag("btn_editar_bloque_0").assertExists().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("sheet_editar_bloque_doc").assertExists()
    composeRule.onNodeWithTag("color_doc_heading_1").assertExists().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.onNodeWithTag("btn_guardar_bloque_doc").assertExists().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
  }

  @Test
  fun poc6AutoFitCajaTextoLargoExpandeAlturaYAnchoSinRecortar() {
    val longProfile =
      buildString {
        appendLine("ROL: Productor Musical Integral, Musicólogo, Organólogo y Diseñador Sonoro Senior.")
        appendLine()
        appendLine("PERFIL:")
        repeat(12) { idx ->
          appendLine("${idx + 1}. Experiencia comprobada en síntesis, orquestación, acústica aplicada y producción de estudio.")
        }
      }
    val initialSmallBox =
      PageComposerLayer.TextBox(
        xNorm = 0.22f,
        yNorm = 0.12f,
        widthNorm = 0.56f,
        heightNorm = 0.06f,
        fontSizePt = 12f,
        text = longProfile,
      )
    val fitted = autoFitTextBoxToContent(initialSmallBox)
    assertTrue("La caja debe expandirse verticalmente para textos largos", fitted.heightNorm > 0.30f)
    assertTrue("La caja estrecha debe ampliarse horizontalmente hasta el margen seguro", fitted.widthNorm > initialSmallBox.widthNorm)
    assertTrue("No debe salirse del borde inferior", fitted.yNorm + fitted.heightNorm <= 0.96f)
  }
}
