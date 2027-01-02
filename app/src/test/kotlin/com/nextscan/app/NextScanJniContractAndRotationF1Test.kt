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
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfHighlightPlacement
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
 * Pruebas unitarias Robolectric adicionales para el contrato JNI F-1/F-2:
 * - Audita 1:1 los 39 métodos `native` de `NextScanNativeBridge` contra `rust/nextscan-core/src/jni_*.rs`
 *   y contra las reglas `-keep,includedescriptorclasses` de `app/proguard-rules.pro`.
 * - Verifica normalización segura de `rotationDeg` (`±360°`, `NaN`, `±Infinity`, `405°`) y saneamiento de
 *   `fontScale` neutro sin detonar `fallbackAndroid`.
 * - Valida límites de serialización JSON (`MAX_RICH_SPANS = 512`, `<= 65 536` bytes, RGB 24 bits) y
 *   no-desvío a `fallbackAndroid` frente a errores de negocio de Rust.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanJniContractAndRotationF1Test {

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun makeSamplePng(): ByteArray {
    val bmp = Bitmap.createBitmap(24, 16, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(Color.argb(255, 22, 101, 52))
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
  }

  private fun strictFailFastFallback(delegate: AndroidLocalFallbackEngine): NativeScanEngine =
    object : NativeScanEngine by delegate {
      override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
        throw AssertionError("No debe invocar fallbackAndroid.applyRichTextBoxOnPdf")

      override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
        throw AssertionError("No debe invocar fallbackAndroid.stampImageOnPdf")

      override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> =
        throw AssertionError("No debe invocar fallbackAndroid.stampSignatureOnPdf")

      override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> =
        throw AssertionError("No debe invocar fallbackAndroid.stampQuickStampOnPdf")

      override fun stampShapeOnPdf(pdfBytes: ByteArray, page1Based: Int, shape: PageComposerLayer.ShapeBox): Result<ByteArray> =
        throw AssertionError("No debe invocar fallbackAndroid.stampShapeOnPdf")

      override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> =
        throw AssertionError("No debe invocar fallbackAndroid.addHighlightOnPdf")

      override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
        throw AssertionError("No debe invocar fallbackAndroid.composePageLayersOnPdf")
    }

  @Test
  fun contratoCompleto39MetodosJniCoincideConRustYProguardIncludeDescriptorClasses() {
    val proguardFile = listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro")).firstOrNull { it.isFile }
    assertNotNull("Debe existir app/proguard-rules.pro", proguardFile)
    val proguardText = proguardFile!!.readText()

    val rustSrcDir = listOf(File("rust/nextscan-core/src"), File("../rust/nextscan-core/src")).firstOrNull { it.isDirectory }
    assertNotNull("Debe existir rust/nextscan-core/src", rustSrcDir)
    val rustJniSources =
      rustSrcDir!!
        .listFiles { f -> f.isFile && f.name.startsWith("jni_") && f.name.endsWith(".rs") }
        .orEmpty()
        .joinToString("\n") { it.readText() }

    val nativeMethods = NextScanNativeBridge::class.java.declaredMethods.filter { Modifier.isNative(it.modifiers) }
    assertEquals("NextScanNativeBridge debe exponer exactamente 39 métodos JNI", 39, nativeMethods.size)

    val jniPrefix = "Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_"
    for (method in nativeMethods) {
      val expectedRustSymbol = "$jniPrefix${method.name}"
      assertTrue("Falta símbolo Rust JNI para ${method.name}: $expectedRustSymbol", rustJniSources.contains(expectedRustSymbol))
    }

    val bridgeKeepBlock =
      Regex("""-keep,includedescriptorclasses\s+class\s+com\.nextscan\.app\.data\.nativebridge\.NextScanNativeBridge\s*\{([^}]*)\}""")
        .find(proguardText)
        ?.groupValues
        ?.get(1)
    assertNotNull("Debe existir bloque -keep,includedescriptorclasses para NextScanNativeBridge", bridgeKeepBlock)
    assertTrue("El bloque -keep debe conservar native <methods>;", bridgeKeepBlock!!.contains("native <methods>;"))

    val explicitF1F2Methods =
      listOf(
        "nativeGetVectorCapabilities",
        "nativeApplyRichTextBoxAlignedOnPdf",
        "nativeApplyRichTextBoxSpannedOnPdf",
        "nativeApplyRichTextBoxSpannedDualFontOnPdf",
        "nativeStampImageRotatedOnPdf",
        "nativeStampSignatureRotatedOnPdf",
        "nativeStampQuickStampRotatedOnPdf",
      )
    val byName = nativeMethods.associateBy { it.name }
    for (name in explicitF1F2Methods) {
      val signature = formatProguardNativeSignature(byName.getValue(name))
      assertTrue("El bloque -keep,includedescriptorclasses debe preservar explícitamente: $signature", bridgeKeepBlock.contains(signature))
    }
  }

  @Test
  fun normalizacionRotacionYEscalaNeutraNuncaDetonanFallbackAndroid() {
    assertEquals(0f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(0f), 0.0001f)
    assertEquals(0f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(360f), 0.0001f)
    assertEquals(0f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(-360f), 0.0001f)
    assertEquals(0f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(Float.NaN), 0.0001f)
    assertEquals(0f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(Float.POSITIVE_INFINITY), 0.0001f)
    assertEquals(0f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(Float.NEGATIVE_INFINITY), 0.0001f)
    assertEquals(45f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(405f), 0.0001f)
    assertEquals(-90f, NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(-450f), 0.0001f)
    assertFalse(NextScanNativeBridgeHelpers.hasEffectiveRotation(360f))
    assertFalse(NextScanNativeBridgeHelpers.hasEffectiveRotation(Float.POSITIVE_INFINITY))
    assertTrue(NextScanNativeBridgeHelpers.hasEffectiveRotation(405f))

    val realFallback = AndroidLocalFallbackEngine(context().cacheDir)
    val strictFallback = strictFailFastFallback(realFallback)
    val basePdf = LocalPdfVectorWriter.buildBlankPdf(595f, 842f, 1)
    val png = makeSamplePng()

    var rustInvocations = 0
    val legacyRust =
      object : NativeScanEngine by realFallback {
        override val supportsNativeTextAlignment: Boolean = true
        override val supportsNativeSpanScaleAndRotation: Boolean = false

        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          rustInvocations++
          return Result.success(pdfBytes)
        }

        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> {
          rustInvocations++
          return Result.success(pdfBytes)
        }

        override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> {
          rustInvocations++
          return Result.success(pdfBytes)
        }

        override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> {
          rustInvocations++
          return Result.success(pdfBytes)
        }

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
          super<NativeScanEngine>.composePageLayersOnPdf(pdfBytes, batch)
      }

    val resilient = ResilientScanEngine(primaryRust = legacyRust, fallbackAndroid = strictFallback, isNativeAvailable = { true })
    val neutralBatch =
      PageCompositionBatch(
        page1Based = 1,
        layers =
          listOf(
            PageComposerLayer.TextBox(
              id = "tb_neutral_scale",
              text = "Texto con escala neutra y NaN",
              richSpans =
                listOf(
                  TextSpanStyle(start = 0, end = 5, isBold = true, fontScale = 1.0f),
                  TextSpanStyle(start = 6, end = 12, isItalic = true, fontScale = Float.NaN),
                ),
            ),
            PageComposerLayer.ImageBox(id = "img_360", imageBytes = png, rotationDeg = 360f),
            PageComposerLayer.SignatureBox(id = "sig_inf", signaturePng = png, rotationDeg = Float.POSITIVE_INFINITY),
            PageComposerLayer.StampBox(id = "st_neg360", label = "OK", rotationDeg = -360f),
          ),
      )

    resilient.composePageLayersOnPdf(basePdf, neutralBatch).getOrThrow()
    assertEquals("Todas las capas neutras o equivalentes a 0° deben mantenerse en Rust", 4, rustInvocations)
  }

  @Test
  fun serializacionJsonFontScaleCumpleLimitesParserRustYEnmascaradoRgb() {
    val overflowingSpans =
      (0 until 600).map { idx ->
        val scale =
          when (idx % 5) {
            0 -> 0.65f
            1 -> 0.85f
            2 -> 1.25f
            3 -> 1.75f
            else -> 2.20f
          }
        TextSpanStyle(
          start = idx,
          end = idx + 1,
          isBold = idx % 2 == 0,
          isItalic = idx % 3 == 0,
          textRgb = 0xFF1E40AF.toInt(),
          fontScale = scale,
        )
      }

    val json = TextSpanStyleEngine.encodeSpansCompactJson(overflowingSpans)
    assertTrue("El payload JSON no debe superar el tope Rust de 65 536 bytes", json.toByteArray(Charsets.UTF_8).size <= 65_536)
    val parsed = JSONArray(json)
    assertEquals("Debe acotar estrictamente al tope MAX_RICH_SPANS = 512", 512, parsed.length())

    val first = parsed.getJSONObject(0)
    assertEquals("El canal alfa debe enmascararse a RGB de 24 bits", 0x1E40AF, first.getInt("c"))
    assertEquals(0.65, first.getDouble("sc"), 0.0001)
    assertEquals(0.85, parsed.getJSONObject(1).getDouble("sc"), 0.0001)
    assertEquals(1.25, parsed.getJSONObject(2).getDouble("sc"), 0.0001)
    assertEquals(1.75, parsed.getJSONObject(3).getDouble("sc"), 0.0001)
    assertEquals(2.20, parsed.getJSONObject(4).getDouble("sc"), 0.0001)

    val spec =
      PdfRichTextBoxSpec(
        page1Based = 2,
        xNorm = 0.11f,
        yNorm = 0.22f,
        widthNorm = 0.66f,
        heightNorm = 0.18f,
        fontSizePt = 15.5f,
        lineSpacingMult = 1.35f,
        charSpacingPt = 0.4f,
        wordSpacingPt = 1.2f,
        text = "Métricas exactas",
      )
    val metrics = NextScanNativeBridgeHelpers.packRichTextMetrics(spec)
    assertEquals(8, metrics.size)
    assertEquals(0.11f, metrics[0], 0.0001f)
    assertEquals(0.22f, metrics[1], 0.0001f)
    assertEquals(0.66f, metrics[2], 0.0001f)
    assertEquals(0.18f, metrics[3], 0.0001f)
    assertEquals(15.5f, metrics[4], 0.0001f)
    assertEquals(1.35f, metrics[5], 0.0001f)
    assertEquals(0.4f, metrics[6], 0.0001f)
    assertEquals(1.2f, metrics[7], 0.0001f)
  }

  @Test
  fun loteMixtoCompletoEnRustNoDetonaFallbackYPropagaErroresDeNegocio() {
    val realFallback = AndroidLocalFallbackEngine(context().cacheDir)
    val strictFallback = strictFailFastFallback(realFallback)
    val basePdf = LocalPdfVectorWriter.buildBlankPdf(595f, 842f, 1)
    val png = makeSamplePng()

    val executedSteps = mutableListOf<String>()
    val rustWithF1 =
      object : NativeScanEngine by realFallback {
        override val supportsNativeTextAlignment: Boolean = true
        override val supportsNativeSpanScaleAndRotation: Boolean = true

        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          executedSteps += "text:${spec.alignment.name}:${TextSpanStyleEngine.encodeSpansCompactJson(spec.richSpans)}"
          return Result.success(pdfBytes)
        }

        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> {
          val normalized = NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(spec.rotationDeg)
          executedSteps += "img:$normalized"
          return Result.success(pdfBytes)
        }

        override fun stampSignatureOnPdf(pdfBytes: ByteArray, signaturePng: ByteArray, placement: PdfSignaturePlacement): Result<ByteArray> {
          val normalized = NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(placement.rotationDeg)
          executedSteps += "sig:$normalized"
          return Result.success(pdfBytes)
        }

        override fun stampQuickStampOnPdf(pdfBytes: ByteArray, page1Based: Int, stamp: PageComposerLayer.StampBox): Result<ByteArray> {
          val normalized = NextScanNativeBridgeHelpers.normalizeOverlayRotationDeg(stamp.rotationDeg)
          executedSteps += "stamp:$normalized"
          return Result.success(pdfBytes)
        }

        override fun stampShapeOnPdf(pdfBytes: ByteArray, page1Based: Int, shape: PageComposerLayer.ShapeBox): Result<ByteArray> {
          executedSteps += "shape:${shape.kind.name}"
          return Result.success(pdfBytes)
        }

        override fun addHighlightOnPdf(pdfBytes: ByteArray, highlight: PdfHighlightPlacement): Result<ByteArray> {
          executedSteps += "hi:${highlight.colorRgb}"
          return Result.success(pdfBytes)
        }

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
          super<NativeScanEngine>.composePageLayersOnPdf(pdfBytes, batch)
      }

    val resilient = ResilientScanEngine(primaryRust = rustWithF1, fallbackAndroid = strictFallback, isNativeAvailable = { true })
    val mixedBatch =
      PageCompositionBatch(
        page1Based = 1,
        layers =
          listOf(
            PageComposerLayer.HighlightBox(id = "hi_1", colorRgb = 0xFFE600),
            PageComposerLayer.ShapeBox(id = "sh_1", kind = ComposerShapeKind.CHECKBOX_CHECKED),
            PageComposerLayer.TextBox(
              id = "tb_1",
              text = "Resolución FINAL",
              alignment = ComposerTextAlignment.RIGHT,
              richSpans = listOf(TextSpanStyle(start = 11, end = 16, isBold = true, fontScale = 1.85f)),
            ),
            PageComposerLayer.ImageBox(id = "img_1", imageBytes = png, rotationDeg = 405f),
            PageComposerLayer.SignatureBox(id = "sig_1", signaturePng = png, rotationDeg = -180f),
            PageComposerLayer.StampBox(
              id = "st_1",
              label = QuickStampPreset.APROBADO.labelEs,
              rotationDeg = 75.5f,
            ),
          ),
      )

    resilient.composePageLayersOnPdf(basePdf, mixedBatch).getOrThrow()
    assertEquals(6, executedSteps.size)
    assertTrue(executedSteps[2].contains("RIGHT") && executedSteps[2].contains("\"sc\":1.85"))
    assertEquals("img:45.0", executedSteps[3])
    assertEquals("sig:-180.0", executedSteps[4])
    assertEquals("stamp:75.5", executedSteps[5])

    // Un error de negocio de Rust no debe desviarse silenciosamente a fallbackAndroid
    val businessErrorRust =
      object : NativeScanEngine by rustWithF1 {
        override fun stampImageOnPdf(pdfBytes: ByteArray, imageBytes: ByteArray, spec: PdfImageOverlaySpec): Result<ByteArray> =
          Result.failure(IllegalArgumentException("Página fuera de rango"))
      }
    val resilientErr = ResilientScanEngine(primaryRust = businessErrorRust, fallbackAndroid = strictFallback, isNativeAvailable = { true })
    val errResult =
      resilientErr.stampImageOnPdf(
        basePdf,
        png,
        PdfImageOverlaySpec(page1Based = 99, xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.2f, heightNorm = 0.2f, rotationDeg = 30f),
      )
    assertTrue("El error de negocio debe propagarse sin activar fallbackAndroid", errResult.isFailure)
    assertTrue(errResult.exceptionOrNull() is IllegalArgumentException)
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
