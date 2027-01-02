package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.pdf.LocalPdfStructuralOverlayComposer
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.PdfDocumentCoreEngine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.TextSpanStyle
import com.nextscan.app.domain.model.QuickStampPreset
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite real de regresión para el hallazgo **F-1 (Vectorial puro en rotación y escala parcial)**:
 * - Verifica que [ResilientScanEngine] permanece en el motor nativo Rust cuando la sonda de
 *   capacidades F-1 está activa y conmuta con seguridad al respaldo cuando falta el símbolo JNI.
 * - Verifica que [LocalPdfStructuralOverlayComposer] y [AndroidLocalFallbackEngine] preservan el
 *   texto vectorial seleccionable original sin rasterizar la hoja a JPEG, incluyendo escalas
 *   parciales (`fontScale`), rotaciones libres (`cm`), firma + fecha solidarias, ediciones
 *   sucesivas y páginas con `/Rotate 90` + `/CropBox`.
 * - Verifica que `app/proguard-rules.pro` protege todos los métodos JNI nuevos con
 *   `includedescriptorclasses`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanVectorF1ParityTest {

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun makeTransparentPngBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(48, 28, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(Color.TRANSPARENT)
    for (x in 8 until 40) {
      bmp.setPixel(x, 14, Color.argb(255, 18, 72, 196))
    }
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
  }

  private fun buildTwoPageVectorBasePdf(): ByteArray =
    LocalPdfVectorWriter.assemblePages(
      listOf(
        LocalPdfVectorWriter.VectorPageSpec(
          widthPt = 595f,
          heightPt = 842f,
          layers = listOf(PageComposerLayer.TextBox(id = "base_p1", text = "CONTRATO_VECTORIAL_BASE_2027")),
        ),
        LocalPdfVectorWriter.VectorPageSpec(
          widthPt = 595f,
          heightPt = 842f,
          layers = listOf(PageComposerLayer.TextBox(id = "base_p2", text = "PAGINA_DOS_INTOCABLE")),
        ),
      ),
    )

  @Test
  fun resilientEngineUsaMotorNativoParaFontScaleYRotacionCuandoReportaCapacidadF1() {
    val fallback = AndroidLocalFallbackEngine(context().cacheDir)
    val basePdf = buildTwoPageVectorBasePdf()
    val png = makeTransparentPngBytes()

    var rustTextCalls = 0
    var rustImageCalls = 0
    var rustSigCalls = 0
    var rustStampCalls = 0
    var fallbackCalls = 0

    val countingFallback =
      object : NativeScanEngine by fallback {
        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          fallbackCalls++
          return fallback.applyRichTextBoxOnPdf(pdfBytes, spec)
        }

        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> {
          fallbackCalls++
          return fallback.stampImageOnPdf(pdfBytes, imageBytes, spec)
        }

        override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> {
          fallbackCalls++
          return fallback.stampSignatureOnPdf(pdfBytes, signaturePng, placement)
        }

        override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> {
          fallbackCalls++
          return fallback.stampQuickStampOnPdf(pdfBytes, page1Based, stamp)
        }

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> {
          fallbackCalls++
          return fallback.composePageLayersOnPdf(pdfBytes, batch)
        }
      }

    val capableRust =
      object : NativeScanEngine by fallback {
        override val supportsNativeTextAlignment: Boolean = true
        override val supportsNativeSpanScaleAndRotation: Boolean = true

        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          rustTextCalls++
          return Result.success(pdfBytes)
        }

        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> {
          rustImageCalls++
          return Result.success(pdfBytes)
        }

        override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> {
          rustSigCalls++
          return Result.success(pdfBytes)
        }

        override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> {
          rustStampCalls++
          return Result.success(pdfBytes)
        }

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
          super<NativeScanEngine>.composePageLayersOnPdf(pdfBytes, batch)
      }

    val resilient = ResilientScanEngine(primaryRust = capableRust, fallbackAndroid = countingFallback, isNativeAvailable = { true })

    val scaledText =
      PageComposerLayer.TextBox(
        id = "tb1",
        text = "Clausula CRITICA de entrega",
        fontSizePt = 12f,
        richSpans = listOf(TextSpanStyle(start = 9, end = 16, isBold = true, fontScale = 1.45f)),
      )
    val rotatedImg = PageComposerLayer.ImageBox(id = "img1", imageBytes = png, rotationDeg = 35f)
    val rotatedSig = PageComposerLayer.SignatureBox(id = "sig1", signaturePng = png, dateLabel = "2027-01-02", rotationDeg = -22f)
    val rotatedStamp =
      PageComposerLayer.StampBox(
        id = "st1",
        label = QuickStampPreset.APROBADO.labelEs,
        colorRgb = QuickStampPreset.APROBADO.defaultRgb,
        tilted = true,
        rotationDeg = 45f,
      )

    resilient.composePageLayersOnPdf(basePdf, PageCompositionBatch(1, listOf(scaledText, rotatedImg, rotatedSig, rotatedStamp))).getOrThrow()

    assertEquals("No debe abandonar Rust cuando soporta F-1", 0, fallbackCalls)
    assertEquals(1, rustTextCalls)
    assertEquals(1, rustImageCalls)
    assertEquals(1, rustSigCalls)
    assertEquals(1, rustStampCalls)
  }

  @Test
  fun resilientEngineDesviaARespaldoVectorialSiBinarioNativoEsAntiguoOFallaConUnsatisfiedLinkError() {
    val fallback = AndroidLocalFallbackEngine(context().cacheDir)
    val basePdf = buildTwoPageVectorBasePdf()
    val png = makeTransparentPngBytes()

    val legacyRust =
      object : NativeScanEngine by fallback {
        override val supportsNativeSpanScaleAndRotation: Boolean = false

        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
          Result.failure(AssertionError("No debe invocar JNI antiguo cuando hay rotación libre"))
      }

    val resilientLegacy = ResilientScanEngine(primaryRust = legacyRust, fallbackAndroid = fallback, isNativeAvailable = { true })
    val resLegacy =
      resilientLegacy.stampImageOnPdf(
        basePdf,
        png,
        PdfImageOverlaySpec(page1Based = 1, xNorm = 0.2f, yNorm = 0.2f, widthNorm = 0.3f, heightNorm = 0.2f, rotationDeg = 28f),
      ).getOrThrow()
    val latinLegacy = String(resLegacy, Charsets.ISO_8859_1)
    assertTrue("El respaldo vectorial debe conservar el texto original", latinLegacy.contains("CONTRATO_VECTORIAL_BASE_2027"))
    assertFalse("No debe rasterizar con fondo /ImBg", latinLegacy.contains("/ImBg"))

    val brokenSymbolRust =
      object : NativeScanEngine by fallback {
        override val supportsNativeSpanScaleAndRotation: Boolean = true

        override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> =
          throw UnsatisfiedLinkError("Símbolo JNI no enlazado")
      }
    val resilientBroken = ResilientScanEngine(primaryRust = brokenSymbolRust, fallbackAndroid = fallback, isNativeAvailable = { true })
    val resBroken =
      resilientBroken.stampSignatureOnPdf(
        basePdf,
        png,
        PdfSignaturePlacement(page1Based = 1, xNorm = 0.4f, yNorm = 0.6f, widthNorm = 0.3f, heightNorm = 0.12f, rotationDeg = -18f),
      ).getOrThrow()
    assertTrue(
      "Debe recuperarse de UnsatisfiedLinkError preservando el texto base",
      String(resBroken, Charsets.ISO_8859_1).contains("CONTRATO_VECTORIAL_BASE_2027"),
    )
  }

  @Test
  fun respaldoKotlinPreservaTextoVectorialOriginalConEscalaYRotacionesSinRasterizar() {
    val engine = AndroidLocalFallbackEngine(context().cacheDir)
    val basePdf = buildTwoPageVectorBasePdf()
    val png = makeTransparentPngBytes()

    val scaledText =
      PageComposerLayer.TextBox(
        id = "tb_f1",
        xNorm = 0.08f,
        yNorm = 0.22f,
        widthNorm = 0.80f,
        heightNorm = 0.15f,
        text = "Clausula CRITICA vigente",
        fontSizePt = 12f,
        richSpans = listOf(TextSpanStyle(start = 9, end = 16, isBold = true, fontScale = 1.50f)),
      )
    val rotatedImg =
      PageComposerLayer.ImageBox(
        id = "img_f1",
        xNorm = 0.15f,
        yNorm = 0.42f,
        widthNorm = 0.30f,
        heightNorm = 0.18f,
        imageBytes = png,
        rotationDeg = 35f,
      )
    val rotatedSig =
      PageComposerLayer.SignatureBox(
        id = "sig_f1",
        xNorm = 0.55f,
        yNorm = 0.68f,
        widthNorm = 0.30f,
        heightNorm = 0.12f,
        signaturePng = png,
        dateLabel = "2027-01-02",
        rotationDeg = -22f,
      )
    val rotatedStamp =
      PageComposerLayer.StampBox(
        id = "st_f1",
        xNorm = 0.52f,
        yNorm = 0.38f,
        widthNorm = 0.32f,
        heightNorm = 0.12f,
        label = QuickStampPreset.APROBADO.labelEs,
        colorRgb = QuickStampPreset.APROBADO.defaultRgb,
        tilted = true,
        rotationDeg = 45f,
      )

    val composed =
      engine.composePageLayersOnPdf(
        basePdf,
        PageCompositionBatch(1, listOf(scaledText, rotatedImg, rotatedSig, rotatedStamp)),
      ).getOrThrow()

    assertTrue("El PDF compuesto debe superar validación de seguridad", DocumentSecurityValidator.validatePdfBytes(composed).isSuccess)
    val doc = PdfDocumentCoreEngine.openDocumentStructure(composed)
    assertEquals("Debe conservar exactamente 2 páginas", 2, doc.orderedPages.size)

    val raw = String(composed, Charsets.ISO_8859_1)
    assertTrue("El texto vectorial original de página 1 debe permanecer intacto", raw.contains("CONTRATO_VECTORIAL_BASE_2027"))
    assertTrue("El texto vectorial de página 2 debe permanecer intacto", raw.contains("PAGINA_DOS_INTOCABLE"))
    assertFalse("Jamás debe generar fondo rasterizado /ImBg", raw.contains("/ImBg"))
    assertTrue("Debe emitir tamaño base 12.00 Tf", raw.contains("12.00 Tf"))
    assertTrue("Debe emitir tamaño escalado 18.00 Tf (12 * 1.5)", raw.contains("18.00 Tf"))
    assertTrue("Debe emitir matriz cm para 35°", raw.contains("0.8192 -0.5736 0.5736 0.8192"))
    assertTrue("Debe emitir matriz cm para -22°", raw.contains("0.9272 0.3746 -0.3746 0.9272"))
    assertTrue("Debe emitir matriz cm para 45°", raw.contains("0.7071 -0.7071 0.7071 0.7071"))
    assertTrue("La fecha de firma debe rotar solidariamente dentro del bloque -22°", raw.contains("2027-01-02"))

    // Segunda edición sucesiva sobre la misma página: no debe colisionar nombres de recursos ni perder el texto base
    val secondPass =
      engine.composePageLayersOnPdf(
        composed,
        PageCompositionBatch(1, listOf(PageComposerLayer.TextBox(id = "tb_pass2", text = "SEGUNDA_EDICION_VECTORIAL"))),
      ).getOrThrow()
    val rawSecond = String(secondPass, Charsets.ISO_8859_1)
    assertTrue(DocumentSecurityValidator.validatePdfBytes(secondPass).isSuccess)
    assertTrue(rawSecond.contains("CONTRATO_VECTORIAL_BASE_2027"))
    assertTrue(rawSecond.contains("SEGUNDA_EDICION_VECTORIAL"))
  }

  @Test
  fun compositorEstructuralRespetaRotate90YCropBoxEnPaginaRotada() {
    val basePdf = buildTwoPageVectorBasePdf()
    val patchedStr =
      String(basePdf, Charsets.ISO_8859_1).replaceFirst(
        "/MediaBox [0 0 595.00 842.00]",
        "/MediaBox [0 0 650.00 900.00] /CropBox [20 30 615 872] /Rotate 90",
      )
    val rotatedBase = PdfDocumentCoreEngine.rebuildCleanXref(patchedStr.toByteArray(Charsets.ISO_8859_1))

    val composed =
      LocalPdfStructuralOverlayComposer.composeOverlayOnPdf(
        rotatedBase,
        PageCompositionBatch(
          page1Based = 1,
          layers = listOf(PageComposerLayer.TextBox(id = "rot_txt", text = "CAPA_EN_HOJA_ROTADA")),
        ),
      )
    assertNotNull("Debe componer estructuralmente sobre página con /Rotate 90 y /CropBox", composed)
    val raw = String(composed!!, Charsets.ISO_8859_1)
    assertTrue(DocumentSecurityValidator.validatePdfBytes(composed).isSuccess)
    assertTrue("Debe conservar /Rotate 90", raw.contains("/Rotate 90"))
    assertTrue("Debe aplicar matriz visual-a-PDF para Rotate 90 y CropBox", raw.contains("0 1 -1 0 615.00 30.00 cm"))
    assertTrue("Debe conservar el texto vectorial original", raw.contains("CONTRATO_VECTORIAL_BASE_2027"))
    assertTrue("Debe inyectar la capa nueva", raw.contains("CAPA_EN_HOJA_ROTADA"))
  }

  @Test
  fun proguardProtegeTodosLosMetodosJniNuevosDeF1ConIncludeDescriptorClasses() {
    val candidates = listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro"))
    val proguardFile = candidates.firstOrNull { it.isFile }
    assertNotNull("Debe existir app/proguard-rules.pro", proguardFile)
    val content = proguardFile!!.readText()
    assertTrue(content.contains("-keep,includedescriptorclasses class com.nextscan.app.data.nativebridge.NextScanNativeBridge"))
    assertTrue(content.contains("native <methods>;"))
    assertTrue(content.contains("nativeGetVectorCapabilities()"))
    assertTrue(content.contains("nativeStampImageRotatedOnPdf("))
    assertTrue(content.contains("nativeStampSignatureRotatedOnPdf("))
    assertTrue(content.contains("nativeStampQuickStampRotatedOnPdf("))
  }
}
