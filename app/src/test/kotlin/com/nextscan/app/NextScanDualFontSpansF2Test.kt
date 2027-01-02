package com.nextscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import com.nextscan.app.data.nativebridge.NextScanNativeBridgeHelpers
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.TextSpanStyle
import com.nextscan.app.domain.model.TextSpanStyleEngine
import com.nextscan.app.ui.components.DirectStudioFontActions
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas unitarias Robolectric para el Hallazgo F-2 (tipografía TrueType dual Regular + Bold
 * en tramos enriquecidos `richSpans`, detección de peso Bold separado y retrocompatibilidad JNI).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NextScanDualFontSpansF2Test {

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  @Test
  fun hasDistinctBoldFontDevuelveTrueParaFamiliasDualesYFalseParaPesoUnico() {
    val catalog = PdfFontCatalogManager(context())
    assertTrue("Arimo debe exponer archivo Bold distinto", catalog.hasDistinctBoldFont(PdfFontCatalogManager.BUNDLED_ARIMO))
    assertTrue("Tinos debe exponer archivo Bold distinto", catalog.hasDistinctBoldFont(PdfFontCatalogManager.BUNDLED_TINOS))
    assertTrue("Carlito debe exponer archivo Bold distinto", catalog.hasDistinctBoldFont(PdfFontCatalogManager.BUNDLED_CARLITO))
    assertFalse("Cousine es peso único y debe devolver false", catalog.hasDistinctBoldFont(PdfFontCatalogManager.BUNDLED_COUSINE))

    val dir = File(context().cacheDir, "f2_font_check").apply { mkdirs() }
    val regFile = File(dir, "poppins_reg.ttf").apply { writeBytes(byteArrayOf(0, 1, 0, 0)) }
    val boldFile = File(dir, "poppins_bold.ttf").apply { writeBytes(byteArrayOf(0, 1, 0, 1)) }
    val missingBold = File(dir, "inexistente_bold.ttf").apply { delete() }

    val userDual =
      EditorFontDescriptor(
        id = "user:poppins",
        displayName = "Poppins",
        metricEquivalentEs = "Instalada",
        familyClass = "sans",
        isBundled = false,
        regularFilePath = regFile.absolutePath,
        boldFilePath = boldFile.absolutePath,
      )
    val userSingle = userDual.copy(boldFilePath = regFile.absolutePath)
    val userMissing = userDual.copy(boldFilePath = missingBold.absolutePath)

    assertTrue(catalog.hasDistinctBoldFont(userDual))
    assertFalse(catalog.hasDistinctBoldFont(userSingle))
    assertFalse(catalog.hasDistinctBoldFont(userMissing))
  }

  @Test
  fun enrichAndApplyLayersCargaRegularYBoldSoloCuandoExistenRichSpansYBoldDistinto() = runBlocking {
    val catalog = PdfFontCatalogManager(context())
    val arimoReg = catalog.loadFontBytesForPdf(PdfFontCatalogManager.BUNDLED_ARIMO, bold = false)
    val arimoBold = catalog.loadFontBytesForPdf(PdfFontCatalogManager.BUNDLED_ARIMO, bold = true)
    val cousineReg = catalog.loadFontBytesForPdf(PdfFontCatalogManager.BUNDLED_COUSINE, bold = false)
    assertNotNull(arimoReg)
    assertNotNull(arimoBold)
    assertNotNull(cousineReg)
    assertFalse("Arimo Regular y Bold deben ser archivos distintos", arimoReg!!.contentEquals(arimoBold!!))

    val layers =
      listOf(
        PageComposerLayer.TextBox(
          id = "tb_arimo_spanned",
          fontId = PdfFontCatalogManager.BUNDLED_ARIMO.id,
          text = "Texto NEGRITA normal",
          isBold = false,
          richSpans = listOf(TextSpanStyle(start = 6, end = 13, isBold = true)),
        ),
        PageComposerLayer.TextBox(
          id = "tb_arimo_bold_base_spanned",
          fontId = PdfFontCatalogManager.BUNDLED_ARIMO.id,
          text = "TODO NEGRITA menos esto",
          isBold = true,
          richSpans = listOf(TextSpanStyle(start = 13, end = 23, isBold = false)),
        ),
        PageComposerLayer.TextBox(
          id = "tb_cousine_spanned",
          fontId = PdfFontCatalogManager.BUNDLED_COUSINE.id,
          text = "Codigo NEGRITA mono",
          isBold = false,
          richSpans = listOf(TextSpanStyle(start = 7, end = 14, isBold = true)),
        ),
        PageComposerLayer.TextBox(
          id = "tb_arimo_plain_bold",
          fontId = PdfFontCatalogManager.BUNDLED_ARIMO.id,
          text = "Sin spans en negrita global",
          isBold = true,
          richSpans = emptyList(),
        ),
      )

    var capturedBatch: PageCompositionBatch? = null
    DirectStudioFontActions.enrichAndApplyLayers(
      page = 1,
      applicableLayers = layers,
      availableFonts = PdfFontCatalogManager.BUNDLED_FONTS,
      selectedFont = PdfFontCatalogManager.BUNDLED_ARIMO,
      fontCatalog = catalog,
      onApplyComposedLayers = { capturedBatch = it },
      onConfirmSingle = {},
    )

    val enriched = capturedBatch!!.layers.filterIsInstance<PageComposerLayer.TextBox>().associateBy { it.id }

    val arimoSpanned = enriched.getValue("tb_arimo_spanned")
    assertArrayEquals(arimoReg, arimoSpanned.customTtfBytes)
    assertArrayEquals(arimoBold, arimoSpanned.customBoldTtfBytes)
    assertArrayEquals(arimoBold, arimoSpanned.toRichTextBoxSpec(1).customBoldTtfBytes)

    val arimoBoldBase = enriched.getValue("tb_arimo_bold_base_spanned")
    assertArrayEquals("Con Bold separado, customTtfBytes debe llevar Regular", arimoReg, arimoBoldBase.customTtfBytes)
    assertArrayEquals("Y customBoldTtfBytes debe llevar Bold", arimoBold, arimoBoldBase.customBoldTtfBytes)

    val cousineSpanned = enriched.getValue("tb_cousine_spanned")
    assertArrayEquals(cousineReg, cousineSpanned.customTtfBytes)
    assertNull("Cousine sin archivo Bold separado debe dejar customBoldTtfBytes en null", cousineSpanned.customBoldTtfBytes)

    val plainBold = enriched.getValue("tb_arimo_plain_bold")
    assertArrayEquals("Sin richSpans debe cargar directamente el peso global Bold", arimoBold, plainBold.customTtfBytes)
    assertNull("Sin richSpans no debe cargar doble fuente innecesaria", plainBold.customBoldTtfBytes)

    val autoPaginated =
      DirectStudioFontActions.buildAutoPaginatedBatch(
        page = 1,
        base = layers[0],
        availableFonts = PdfFontCatalogManager.BUNDLED_FONTS,
        selectedFont = PdfFontCatalogManager.BUNDLED_ARIMO,
        fontCatalog = catalog,
        alignment = ComposerTextAlignment.LEFT,
        isBold = false,
        isItalic = false,
        coverRgb = 0xFFFFFF,
        chunks = listOf("Texto NEGRITA normal"),
        linkStyle = true,
      )
    assertArrayEquals(arimoReg, autoPaginated.templateTextBox.customTtfBytes)
    assertArrayEquals(arimoBold, autoPaginated.templateTextBox.customBoldTtfBytes)
  }

  @Test
  fun auditoriaReflexionDualFontJniCoincideConRustYProguard() {
    val dualMethod =
      NextScanNativeBridge::class.java.declaredMethods.firstOrNull {
        Modifier.isNative(it.modifiers) && it.name == "nativeApplyRichTextBoxSpannedDualFontOnPdf"
      }
    assertNotNull("Debe declararse el método nativeApplyRichTextBoxSpannedDualFontOnPdf", dualMethod)

    val jniExtFile =
      listOf(File("rust/nextscan-core/src/jni_vector_ext.rs"), File("../rust/nextscan-core/src/jni_vector_ext.rs"))
        .firstOrNull { it.isFile }
    assertNotNull("Debe existir rust/nextscan-core/src/jni_vector_ext.rs", jniExtFile)
    val rustSource = jniExtFile!!.readText()
    assertTrue(
      "jni_vector_ext.rs debe exportar el símbolo JNI dual",
      rustSource.contains("Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeApplyRichTextBoxSpannedDualFontOnPdf"),
    )
    assertTrue("jni_vector_ext.rs debe definir bit 4 VECTOR_CAP_DUAL_FONT_SPANS", rustSource.contains("VECTOR_CAP_DUAL_FONT_SPANS"))
    assertEquals(0x10, NextScanNativeBridgeHelpers.VECTOR_CAP_DUAL_FONT_SPANS)
    assertEquals(0x1F, NextScanNativeBridgeHelpers.FULL_VECTOR_CAPABILITIES_MASK)

    val proguardFile = listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro")).firstOrNull { it.isFile }
    assertNotNull("Debe existir app/proguard-rules.pro", proguardFile)
    val proguardText = proguardFile!!.readText()
    val bridgeKeepBlock =
      Regex("""-keep,includedescriptorclasses\s+class\s+com\.nextscan\.app\.data\.nativebridge\.NextScanNativeBridge\s*\{([^}]*)\}""")
        .find(proguardText)
        ?.groupValues
        ?.get(1)
    assertNotNull("Debe existir bloque -keep,includedescriptorclasses para NextScanNativeBridge", bridgeKeepBlock)
    val expectedSignature = formatProguardNativeSignature(dualMethod!!)
    assertTrue(
      "El bloque -keep,includedescriptorclasses debe incluir exactamente: $expectedSignature",
      bridgeKeepBlock!!.contains(expectedSignature),
    )
    assertTrue("El bloque -keep debe conservar native <methods>;", bridgeKeepBlock.contains("native <methods>;"))
  }

  @Test
  fun cargaSimultaneaYSerializacionTramosRegularYBoldViajanIntactosARustSinFallback() = runBlocking {
    val catalog = PdfFontCatalogManager(context())
    val arimoReg = catalog.loadFontBytesForPdf(PdfFontCatalogManager.BUNDLED_ARIMO, bold = false)!!
    val arimoBold = catalog.loadFontBytesForPdf(PdfFontCatalogManager.BUNDLED_ARIMO, bold = true)!!
    assertTrue("Arimo Regular debe ser un TrueType SFNT válido", arimoReg.size > 1024 && arimoReg[0] == 0.toByte() && arimoReg[1] == 1.toByte())
    assertTrue("Arimo Bold debe ser un TrueType SFNT válido", arimoBold.size > 1024 && arimoBold[0] == 0.toByte() && arimoBold[1] == 1.toByte())
    assertFalse("Los binarios Regular y Bold no pueden ser idénticos", arimoReg.contentEquals(arimoBold))

    val spans =
      listOf(
        TextSpanStyle(start = 6, end = 13, isBold = true, textRgb = 0x1D4ED8),
        TextSpanStyle(start = 14, end = 21, isItalic = true, fontScale = 1.25f),
        TextSpanStyle(start = 22, end = 34, isBold = true, isItalic = true, fontScale = 1.40f),
      )
    val textLayer =
      PageComposerLayer.TextBox(
        id = "tb_dual_e2e",
        fontId = PdfFontCatalogManager.BUNDLED_ARIMO.id,
        text = "Texto NEGRITA cursiva NEGRITA_CURS",
        isBold = false,
        alignment = ComposerTextAlignment.JUSTIFY,
        richSpans = spans,
      )

    var batch: PageCompositionBatch? = null
    DirectStudioFontActions.enrichAndApplyLayers(
      page = 1,
      applicableLayers = listOf(textLayer),
      availableFonts = PdfFontCatalogManager.BUNDLED_FONTS,
      selectedFont = PdfFontCatalogManager.BUNDLED_ARIMO,
      fontCatalog = catalog,
      onApplyComposedLayers = { batch = it },
      onConfirmSingle = {},
    )
    assertNotNull("Debe generarse el lote enriquecido con ambas fuentes", batch)

    val realFallback = AndroidLocalFallbackEngine(context().cacheDir)
    val failFastFallback =
      object : NativeScanEngine by realFallback {
        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> =
          throw AssertionError("No debe detonar fallbackAndroid.applyRichTextBoxOnPdf")

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
          throw AssertionError("No debe detonar fallbackAndroid.composePageLayersOnPdf")
      }

    var capturedSpec: PdfRichTextBoxSpec? = null
    var capturedJson: String? = null
    val rustDualMock =
      object : NativeScanEngine by realFallback {
        override val supportsNativeTextAlignment: Boolean = true
        override val supportsNativeSpanScaleAndRotation: Boolean = true
        override val supportsNativeDualFontSpans: Boolean = true

        override fun applyRichTextBoxOnPdf(pdfBytes: ByteArray, spec: PdfRichTextBoxSpec): Result<ByteArray> {
          capturedSpec = spec
          capturedJson = TextSpanStyleEngine.encodeSpansCompactJson(spec.richSpans)
          return Result.success(pdfBytes)
        }

        override fun composePageLayersOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): Result<ByteArray> =
          super<NativeScanEngine>.composePageLayersOnPdf(pdfBytes, batch)
      }

    val resilient = ResilientScanEngine(primaryRust = rustDualMock, fallbackAndroid = failFastFallback, isNativeAvailable = { true })
    val basePdf = LocalPdfVectorWriter.buildBlankPdf(595f, 842f, 1)
    resilient.composePageLayersOnPdf(basePdf, batch!!).getOrThrow()

    val spec = requireNotNull(capturedSpec)
    assertArrayEquals("Debe llegar el binario TrueType Regular completo a Rust", arimoReg, spec.customTtfBytes)
    assertArrayEquals("Debe llegar simultáneamente el binario TrueType Bold completo a Rust", arimoBold, spec.customBoldTtfBytes)
    assertTrue(NextScanNativeBridgeHelpers.shouldUseDualFontJni(rustDualMock.supportsNativeDualFontSpans, spec.customBoldTtfBytes))

    val parsed = JSONArray(requireNotNull(capturedJson))
    assertEquals(3, parsed.length())
    assertEquals(true, parsed.getJSONObject(0).getBoolean("b"))
    assertEquals(0x1D4ED8, parsed.getJSONObject(0).getInt("c"))
    assertEquals(true, parsed.getJSONObject(1).getBoolean("i"))
    assertEquals(1.25, parsed.getJSONObject(1).getDouble("sc"), 0.0001)
    assertEquals(true, parsed.getJSONObject(2).getBoolean("b"))
    assertEquals(true, parsed.getJSONObject(2).getBoolean("i"))
    assertEquals(1.40, parsed.getJSONObject(2).getDouble("sc"), 0.0001)
  }

  @Test
  fun puenteNativoDegradaSinExcepcionSinBit0x10YConservaPesoBaseLegacy() {
    val reg = byteArrayOf(1, 2, 3, 4)
    val bold = byteArrayOf(5, 6, 7, 8)

    assertFalse(NextScanNativeBridgeHelpers.shouldUseDualFontJni(supportsDualFont = false, customBoldTtfBytes = bold))
    assertFalse(NextScanNativeBridgeHelpers.shouldUseDualFontJni(supportsDualFont = true, customBoldTtfBytes = null))
    assertFalse(NextScanNativeBridgeHelpers.shouldUseDualFontJni(supportsDualFont = true, customBoldTtfBytes = ByteArray(0)))
    assertTrue(NextScanNativeBridgeHelpers.shouldUseDualFontJni(supportsDualFont = true, customBoldTtfBytes = bold))

    assertArrayEquals(
      "En binario legacy con párrafo base Bold debe conservarse el TTF Bold",
      bold,
      NextScanNativeBridgeHelpers.resolveLegacySingleFontBytes(isBold = true, customTtfBytes = reg, customBoldTtfBytes = bold),
    )
    assertArrayEquals(
      "En binario legacy con párrafo base Regular debe enviarse el TTF Regular",
      reg,
      NextScanNativeBridgeHelpers.resolveLegacySingleFontBytes(isBold = false, customTtfBytes = reg, customBoldTtfBytes = bold),
    )

    assertFalse("En JVM sin .so la sonda bit 0x10 debe degradar limpiamente a false", NextScanNativeBridge.supportsNativeDualFontSpans)
    val basePdf = LocalPdfVectorWriter.buildBlankPdf(595f, 842f, 1)
    val res =
      NextScanNativeBridge.applyRichTextBoxOnPdf(
        basePdf,
        PdfRichTextBoxSpec(
          page1Based = 1,
          xNorm = 0.1f,
          yNorm = 0.2f,
          widthNorm = 0.7f,
          heightNorm = 0.12f,
          fontSizePt = 12f,
          customTtfBytes = reg,
          customBoldTtfBytes = bold,
          text = "Texto NEGRITA",
          richSpans = listOf(TextSpanStyle(start = 6, end = 13, isBold = true)),
        ),
      )
    assertTrue("Sin .so cargado debe devolver Result.failure controlado sin lanzar excepción", res.isFailure)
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
