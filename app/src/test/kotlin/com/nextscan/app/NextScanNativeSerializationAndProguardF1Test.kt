package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import com.nextscan.app.data.nativebridge.NextScanNativeBridgeHelpers
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.QuickStampPreset
import com.nextscan.app.domain.model.TextSpanStyle
import com.nextscan.app.domain.model.TextSpanStyleEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias Robolectric adicionales para el contrato JNI F-1:
 * - Verifica la serialización compacta JSON de `fontScale` (`"sc"`) y métricas hacia Rust.
 * - Verifica que `ResilientScanEngine` entrega exactamente `fontScale` y `rotationDeg` a la capa
 *   nativa Rust sin detonar jamás `fallbackAndroid` (validado con doble estricto *fail-fast*).
 * - Verifica por reflexión que `app/proguard-rules.pro` mantiene todas las reglas `-keep` con
 *   `includedescriptorclasses` alineadas 1:1 con los descriptores reales de `NextScanNativeBridge`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanNativeSerializationAndProguardF1Test {

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun makeSamplePng(): ByteArray {
    val bmp = Bitmap.createBitmap(32, 20, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(Color.argb(255, 16, 84, 204))
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
  }

  private fun failFastFallback(delegate: AndroidLocalFallbackEngine): NativeScanEngine =
    object : NativeScanEngine by delegate {
      override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
        throw AssertionError("No debe detonar fallbackAndroid.applyRichTextBoxOnPdf cuando Rust soporta F-1")

      override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
        throw AssertionError("No debe detonar fallbackAndroid.stampImageOnPdf cuando Rust soporta F-1")

      override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> =
        throw AssertionError("No debe detonar fallbackAndroid.stampSignatureOnPdf cuando Rust soporta F-1")

      override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> =
        throw AssertionError("No debe detonar fallbackAndroid.stampQuickStampOnPdf cuando Rust soporta F-1")

      override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
        throw AssertionError("No debe detonar fallbackAndroid.composePageLayersOnPdf cuando Rust soporta F-1")
    }

  @Test
  fun serializacionFontScaleHaciaRustEmiteCampoScLimpioYAcotadoSinNaN() {
    val spans =
      listOf(
        TextSpanStyle(start = 0, end = 6, isBold = true, isItalic = false, textRgb = 0xDC2626, fontScale = 1.45f),
        TextSpanStyle(start = 7, end = 12, fontScale = 0.20f),
        TextSpanStyle(start = 13, end = 18, fontScale = 4.50f),
        TextSpanStyle(start = 19, end = 24, isItalic = true, fontScale = 1.00f),
        TextSpanStyle(start = 25, end = 30, isBold = true, fontScale = Float.NaN),
        TextSpanStyle(start = 31, end = 36, isBold = true, fontScale = Float.POSITIVE_INFINITY),
      )

    val json = TextSpanStyleEngine.encodeSpansCompactJson(spans)
    val arr = JSONArray(json)
    assertEquals(6, arr.length())

    val s0 = arr.getJSONObject(0)
    assertEquals(0, s0.getInt("s"))
    assertEquals(6, s0.getInt("e"))
    assertEquals(true, s0.getBoolean("b"))
    assertEquals(false, s0.getBoolean("i"))
    assertEquals(0xDC2626, s0.getInt("c"))
    assertEquals(1.45, s0.getDouble("sc"), 0.0001)
    assertTrue("No debe emitir ruido de precisión flotante en JSON", json.contains("\"sc\":1.45"))

    assertEquals("Escala inferior al mínimo debe acotarse a 0.65", 0.65, arr.getJSONObject(1).getDouble("sc"), 0.0001)
    assertEquals("Escala superior al máximo debe acotarse a 2.20", 2.20, arr.getJSONObject(2).getDouble("sc"), 0.0001)
    assertFalse("Escala neutra 1.00 debe omitir sc", arr.getJSONObject(3).has("sc"))
    assertFalse("NaN debe omitirse sin lanzar excepción", arr.getJSONObject(4).has("sc"))
    assertFalse("Infinito debe omitirse sin lanzar excepción", arr.getJSONObject(5).has("sc"))
  }

  @Test
  fun resilientEngineTransfiereFontScaleYRotacionesExactasARustSinDetonarFallback() {
    val realFallback = AndroidLocalFallbackEngine(context().cacheDir)
    val strictFallback = failFastFallback(realFallback)
    val basePdf = LocalPdfVectorWriter.buildBlankPdf(595f, 842f, 1)
    val png = makeSamplePng()

    val capturedTexts = mutableListOf<PdfRichTextBoxSpec>()
    val capturedImages = mutableListOf<PdfImageOverlaySpec>()
    val capturedSigs = mutableListOf<PdfSignaturePlacement>()
    val capturedStamps = mutableListOf<PageComposerLayer.StampBox>()

    val capturingRust =
      object : NativeScanEngine by realFallback {
        override val supportsNativeTextAlignment: Boolean = true
        override val supportsNativeSpanScaleAndRotation: Boolean = true

        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          capturedTexts += spec
          return Result.success(pdfBytes)
        }

        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> {
          capturedImages += spec
          return Result.success(pdfBytes)
        }

        override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> {
          capturedSigs += placement
          return Result.success(pdfBytes)
        }

        override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> {
          capturedStamps += stamp
          return Result.success(pdfBytes)
        }

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
          super<NativeScanEngine>.composePageLayersOnPdf(pdfBytes, batch)
      }

    val resilient = ResilientScanEngine(primaryRust = capturingRust, fallbackAndroid = strictFallback, isNativeAvailable = { true })

    // 1) Llamadas individuales directas con fontScale y rotaciones libres
    val singleTextSpec =
      PdfRichTextBoxSpec(
        page1Based = 1,
        xNorm = 0.08f,
        yNorm = 0.12f,
        widthNorm = 0.78f,
        heightNorm = 0.16f,
        fontSizePt = 13f,
        alignment = ComposerTextAlignment.JUSTIFY,
        text = "Clausula CRITICA y nota breve",
        richSpans =
          listOf(
            TextSpanStyle(start = 9, end = 16, isBold = true, fontScale = 1.45f),
            TextSpanStyle(start = 19, end = 29, isItalic = true, fontScale = 0.75f),
          ),
      )
    resilient.applyRichTextBoxOnPdf(basePdf, singleTextSpec).getOrThrow()
    resilient.stampImageOnPdf(
      basePdf,
      png,
      PdfImageOverlaySpec(page1Based = 1, xNorm = 0.18f, yNorm = 0.34f, widthNorm = 0.30f, heightNorm = 0.20f, rotationDeg = 37.5f),
    ).getOrThrow()
    resilient.stampSignatureOnPdf(
      basePdf,
      png,
      PdfSignaturePlacement(
        page1Based = 1,
        xNorm = 0.50f,
        yNorm = 0.68f,
        widthNorm = 0.32f,
        heightNorm = 0.11f,
        dateLabel = "2027-01-02",
        rotationDeg = -24.25f,
      ),
    ).getOrThrow()
    resilient.stampQuickStampOnPdf(
      basePdf,
      1,
      PageComposerLayer.StampBox(
        id = "st_direct",
        xNorm = 0.54f,
        yNorm = 0.30f,
        widthNorm = 0.30f,
        heightNorm = 0.10f,
        label = QuickStampPreset.REVISADO.labelEs,
        colorRgb = QuickStampPreset.REVISADO.defaultRgb,
        tilted = true,
        rotationDeg = 112.5f,
      ),
    ).getOrThrow()

    // 2) Composición multi-capa combinada (CENTER + fontScale + todas las rotaciones)
    val batch =
      PageCompositionBatch(
        page1Based = 1,
        layers =
          listOf(
            PageComposerLayer.TextBox(
              id = "tb_batch",
              xNorm = 0.10f,
              yNorm = 0.20f,
              widthNorm = 0.75f,
              heightNorm = 0.14f,
              text = "Encabezado MAYOR centrado",
              fontSizePt = 14f,
              alignment = ComposerTextAlignment.CENTER,
              richSpans = listOf(TextSpanStyle(start = 11, end = 16, isBold = true, fontScale = 1.60f)),
            ),
            PageComposerLayer.ImageBox(
              id = "img_batch",
              xNorm = 0.15f,
              yNorm = 0.45f,
              widthNorm = 0.28f,
              heightNorm = 0.18f,
              imageBytes = png,
              rotationDeg = -135f,
            ),
            PageComposerLayer.SignatureBox(
              id = "sig_batch",
              xNorm = 0.52f,
              yNorm = 0.74f,
              widthNorm = 0.30f,
              heightNorm = 0.10f,
              signaturePng = png,
              dateLabel = "OK",
              rotationDeg = 180f,
            ),
            PageComposerLayer.StampBox(
              id = "st_batch",
              xNorm = 0.55f,
              yNorm = 0.46f,
              widthNorm = 0.32f,
              heightNorm = 0.10f,
              label = "FIRMADO",
              colorRgb = 0x16A34A,
              tilted = false,
              rotationDeg = -45f,
            ),
          ),
      )
    resilient.composePageLayersOnPdf(basePdf, batch).getOrThrow()

    // Verificación de payloads exactos que cruzarían JNI hacia Rust
    assertEquals(2, capturedTexts.size)
    val serializedDirect = TextSpanStyleEngine.encodeSpansCompactJson(capturedTexts[0].richSpans)
    assertTrue("Debe serializar sc=1.45 hacia Rust: $serializedDirect", serializedDirect.contains("\"sc\":1.45"))
    assertTrue("Debe serializar sc=0.75 hacia Rust: $serializedDirect", serializedDirect.contains("\"sc\":0.75"))
    val packedMetrics = NextScanNativeBridgeHelpers.packRichTextMetrics(capturedTexts[0])
    assertEquals(8, packedMetrics.size)
    assertEquals(13f, packedMetrics[4], 0.001f)

    val serializedBatch = TextSpanStyleEngine.encodeSpansCompactJson(capturedTexts[1].richSpans)
    assertTrue("Debe serializar sc=1.6 en lote hacia Rust: $serializedBatch", serializedBatch.contains("\"sc\":1.6"))
    assertEquals(ComposerTextAlignment.CENTER, capturedTexts[1].alignment)

    assertEquals(2, capturedImages.size)
    assertEquals(37.5f, capturedImages[0].rotationDeg, 0.001f)
    assertEquals(-135f, capturedImages[1].rotationDeg, 0.001f)

    assertEquals(2, capturedSigs.size)
    assertEquals(-24.25f, capturedSigs[0].rotationDeg, 0.001f)
    assertEquals("2027-01-02", capturedSigs[0].dateLabel)
    assertEquals(180f, capturedSigs[1].rotationDeg, 0.001f)

    assertEquals(2, capturedStamps.size)
    assertEquals(112.5f, capturedStamps[0].rotationDeg, 0.001f)
    assertEquals(-45f, capturedStamps[1].rotationDeg, 0.001f)
  }

  @Test
  fun capasSinRotacionNiFontScalePermanecenEnRustInclusoSinBanderaF1() {
    val realFallback = AndroidLocalFallbackEngine(context().cacheDir)
    val strictFallback = failFastFallback(realFallback)
    val basePdf = LocalPdfVectorWriter.buildBlankPdf(595f, 842f, 1)
    val png = makeSamplePng()

    var rustCalls = 0
    val legacyRust =
      object : NativeScanEngine by realFallback {
        override val supportsNativeTextAlignment: Boolean = true
        override val supportsNativeSpanScaleAndRotation: Boolean = false

        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          rustCalls++
          return Result.success(pdfBytes)
        }

        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> {
          rustCalls++
          return Result.success(pdfBytes)
        }

        override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> {
          rustCalls++
          return Result.success(pdfBytes)
        }

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
          super<NativeScanEngine>.composePageLayersOnPdf(pdfBytes, batch)
      }

    val resilient = ResilientScanEngine(primaryRust = legacyRust, fallbackAndroid = strictFallback, isNativeAvailable = { true })
    val batch =
      PageCompositionBatch(
        page1Based = 1,
        layers =
          listOf(
            PageComposerLayer.TextBox(
              id = "tb_plain",
              text = "Solo negrita sin fontScale",
              richSpans = listOf(TextSpanStyle(start = 0, end = 4, isBold = true, fontScale = null)),
            ),
            PageComposerLayer.ImageBox(id = "img_zero", imageBytes = png, rotationDeg = 0.05f),
            PageComposerLayer.SignatureBox(id = "sig_zero", signaturePng = png, rotationDeg = 0f),
          ),
      )

    resilient.composePageLayersOnPdf(basePdf, batch).getOrThrow()
    assertEquals("Sin rotación real ni fontScale no debe desviarse a fallbackAndroid", 3, rustCalls)
  }

  @Test
  fun proguardMantieneReglasKeepIncludeDescriptorClassesAlineadasPorReflexionConJni() {
    val proguardFile = listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro")).firstOrNull { it.isFile }
    assertNotNull("Debe existir app/proguard-rules.pro", proguardFile)
    val content = proguardFile!!.readText()

    assertTrue(
      "Debe existir salvaguarda JNI global con includedescriptorclasses",
      content.contains("-keepclasseswithmembernames,includedescriptorclasses class *"),
    )
    assertTrue(
      "Debe conservar NextScanNativeBridge con includedescriptorclasses",
      content.contains("-keep,includedescriptorclasses class com.nextscan.app.data.nativebridge.NextScanNativeBridge"),
    )

    val nativeMethodsByName =
      NextScanNativeBridge::class.java.declaredMethods
        .filter { Modifier.isNative(it.modifiers) }
        .associateBy { it.name }
    assertEquals("La constante de máscara F-1 debe mantenerse en 0x0F", 0x0F, NextScanNativeBridgeHelpers.REQUIRED_VECTOR_CAPABILITIES_MASK)

    val requiredF1Methods =
      listOf(
        "nativeGetVectorCapabilities",
        "nativeApplyRichTextBoxSpannedOnPdf",
        "nativeStampImageRotatedOnPdf",
        "nativeStampSignatureRotatedOnPdf",
        "nativeStampQuickStampRotatedOnPdf",
      )

    for (methodName in requiredF1Methods) {
      val method = nativeMethodsByName[methodName]
      assertNotNull("El método JNI $methodName debe existir en NextScanNativeBridge", method)
      val expectedProguardSignature = formatProguardNativeSignature(method!!)
      assertTrue(
        "app/proguard-rules.pro debe incluir exactamente: $expectedProguardSignature",
        content.contains(expectedProguardSignature),
      )
    }
  }

  private fun formatProguardNativeSignature(method: Method): String {
    val ret = toProguardType(method.returnType)
    val params = method.parameterTypes.joinToString(", ") { toProguardType(it) }
    return "private native $ret ${method.name}($params);"
  }

  private fun toProguardType(type: Class<*>): String =
    when {
      type.isArray -> "${toProguardType(type.componentType!!)}[]"
      type.isPrimitive -> type.name
      else -> type.name
    }
}
