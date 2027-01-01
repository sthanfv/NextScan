package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.animation.core.Spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.PdfAcroFormEngine
import com.nextscan.app.data.pdf.PdfCompareEngine
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceEngine
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.SharedPdfCacheHelper
import com.nextscan.app.domain.model.FrequentUserProfile
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfAcroFieldType
import com.nextscan.app.domain.model.PdfAcroFieldUpdate
import com.nextscan.app.domain.model.PdfAcroFormField
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfReviewAnnotationSpec
import com.nextscan.app.domain.model.PdfReviewMarkupType
import com.nextscan.app.ui.components.ComposerLayersSideDrawer
import com.nextscan.app.ui.components.PdfAcroFormDialog
import com.nextscan.app.ui.theme.MotionPerformanceTier
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.PdfPhase2ToolkitController
import com.nextscan.app.ui.viewmodel.PdfPhase3Controller
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de regresión forense y transición Material Motion de resorte para Capas:
 * - Resorte suave `NextScanMotion.sideDrawerSpringEnter/Exit` en perfiles `FULL`, `LOW_END` e `INSTANT`.
 * - PoC Path Traversal en exportación ZIP de imágenes extraídas y purga al bloquear la bóveda.
 * - PoC Confinamiento estricto de rutas en `PdfPhase2ToolkitController` y `PdfPhase3Controller`.
 * - PoC Bypass de URLs HTTPS (userinfo `@`, IPv6, RFC1918 `172.16..31`, CGNAT `100.64`, `.local`).
 * - PoC `PdfAcroFormEngine` frente a paréntesis escapados, objetos no-`/FT` y campos `ReadOnly`.
 * - PoC Política biométrica *fail-closed* al autorrellenar datos frecuentes en `PdfAcroFormDialog`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanForensicAuditAndSpringDrawerTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `NextScanMotion sideDrawerSpring distingue perfiles FULL LOW_END e INSTANT`() {
    assertTrue(NextScanMotion.SIDE_DRAWER_ENTER_DAMPING in 0.70f..0.95f)
    assertEquals(Spring.StiffnessMediumLow, NextScanMotion.SIDE_DRAWER_ENTER_STIFFNESS)
    assertEquals(Spring.StiffnessMedium, NextScanMotion.SIDE_DRAWER_EXIT_STIFFNESS)

    val fullEnter = NextScanMotion.sideDrawerSpringEnter(performanceTier = MotionPerformanceTier.FULL)
    val lowEnter = NextScanMotion.sideDrawerSpringEnter(performanceTier = MotionPerformanceTier.LOW_END)
    val instantEnter = NextScanMotion.sideDrawerSpringEnter(performanceTier = MotionPerformanceTier.INSTANT)
    val reducedEnter = NextScanMotion.sideDrawerSpringEnter(reducedMotion = true, performanceTier = MotionPerformanceTier.FULL)

    assertNotEquals(fullEnter, instantEnter)
    assertNotEquals(lowEnter, instantEnter)
    assertEquals(instantEnter, reducedEnter)

    val fullExit = NextScanMotion.sideDrawerSpringExit(performanceTier = MotionPerformanceTier.FULL)
    val instantExit = NextScanMotion.sideDrawerSpringExit(performanceTier = MotionPerformanceTier.INSTANT)
    val reducedExit = NextScanMotion.sideDrawerSpringExit(reducedMotion = true, performanceTier = MotionPerformanceTier.FULL)

    assertNotEquals(fullExit, instantExit)
    assertEquals(instantExit, reducedExit)
  }

  @Test
  fun `ComposerLayersSideDrawer abre y cierra con transicion de resorte Material Motion`() {
    var visible by mutableStateOf(false)
    val layers =
      listOf(
        PageComposerLayer.TextBox(id = "t1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.5f, heightNorm = 0.1f, text = "Encabezado"),
      )
    composeRule.setContent {
      NextScanTheme(darkTheme = false) {
        ComposerLayersSideDrawer(
          visible = visible,
          layers = layers,
          selectedLayerId = "t1",
          lockedLayerIds = emptySet(),
          hiddenLayerIds = emptySet(),
          detectedLineCount = 2,
          detectedImageCount = 1,
          onSelectLayer = {},
          onToggleVisibility = {},
          onToggleLock = {},
          onBringForward = {},
          onSendBackward = {},
          onDuplicate = {},
          onReplace = {},
          onDelete = {},
          onStartMultiSelect = {},
          onDismiss = { visible = false },
          motionTier = MotionPerformanceTier.FULL,
        )
      }
    }
    composeRule.onNodeWithTag("panel_lateral_capas").assertDoesNotExist()
    composeRule.runOnIdle { visible = true }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("panel_lateral_capas").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_cerrar_panel_capas").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("panel_lateral_capas").assertDoesNotExist()
  }

  @Test
  fun `PoC sanitizeSafeHttpsUrl bloquea userinfo IPv6 RFC1918 CGNAT y dominios locales`() {
    val blocked =
      listOf(
        "https://google.com@127.0.0.1/steal",
        "https://user:pass@example.com/path",
        "https://172.16.0.1/panel",
        "https://172.31.255.254/",
        "https://100.64.0.1/meta",
        "https://0.0.0.0/local",
        "https://[::1]/loopback",
        "https://[fe80::1]/link",
        "https://impresora.local/config",
        "https://metadata.internal/secret",
        "http://example.com/insecure",
        "javascript:alert(1)",
        "https://example.com\\evil.com",
      )
    blocked.forEach { url ->
      assertNull("Debió bloquearse URL insegura: $url", PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl(url))
    }
    val valid = "https://developer.android.com/guide/topics/security?hl=es"
    assertEquals(valid, PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl(valid))
  }

  @Test
  fun `PoC AcroForm soporta parentesis escapados y bloquea objetos no campo y ReadOnly`() {
    val pdf =
      buildAcroFormFixturePdf(
        "%PDF-1.4\n" +
          "1 0 obj\n<< /Type /Catalog /Pages 2 0 R /AcroForm 4 0 R >>\nendobj\n" +
          "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
          "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>\nendobj\n" +
          "4 0 obj\n<< /Fields [5 0 R 6 0 R] >>\nendobj\n" +
          "5 0 obj\n<< /FT /Tx /T (notas) /V (Precio \\(USD\\) anterior) >>\nendobj\n" +
          "6 0 obj\n<< /FT /Tx /T (bloqueado) /Ff 1 /V (Inmutable) >>\nendobj\n",
      )
    val fields = PdfAcroFormEngine.inspectFormFields(pdf)
    assertEquals(2, fields.size)
    assertEquals("Precio (USD) anterior", fields[0].textValue)
    assertTrue(fields[1].isReadOnly)

    val updated =
      PdfAcroFormEngine.fillFormFields(
        pdf,
        listOf(
          PdfAcroFieldUpdate(objNum = 1, type = PdfAcroFieldType.TEXT, textValue = "INYECTOR_CATALOG"),
          PdfAcroFieldUpdate(objNum = 6, type = PdfAcroFieldType.TEXT, textValue = "INTENTO_READONLY"),
          PdfAcroFieldUpdate(objNum = 5, type = PdfAcroFieldType.TEXT, textValue = "Nuevo (COP)"),
        ),
      ).getOrThrow()

    val rawOut = String(updated, Charsets.ISO_8859_1)
    assertFalse("No debe modificar el objeto /Catalog", rawOut.contains("INYECTOR_CATALOG"))
    assertFalse("No debe modificar un campo ReadOnly", rawOut.contains("INTENTO_READONLY"))
    val afterFields = PdfAcroFormEngine.inspectFormFields(updated)
    assertEquals("Nuevo (COP)", afterFields.first { it.objNum == 5 }.textValue)
    assertEquals("Inmutable", afterFields.first { it.objNum == 6 }.textValue)
  }

  @Test
  fun `PoC Phase2 y Phase3 bloquean rutas fuera de boveda y confinan ZIP contra Path Traversal`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheDir = File(context.cacheDir, "forensic_test_${System.nanoTime()}").apply { mkdirs() }
    val engine = AndroidLocalFallbackEngine(cacheDir)
    val repo = DocumentVaultRepository(context, engine)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val notices = mutableListOf<Pair<String, Boolean>>()

    try {
      val phase2 =
        PdfPhase2ToolkitController(
          scope = scope, engine = engine, repository = repo, cacheDir = cacheDir,
          scheduler = null, isLowRamTier = false, onVaultChanged = {},
          onNotice = { m, e -> synchronized(notices) { notices += m to e } },
          onBusyChanged = { _, _ -> },
        )
      val phase3 = phase2.phase3

      // 1. Archivo fuera de la bóveda: debe rechazarse tanto en Fase 2 como en Fase 3
      val outsideFile = File(context.cacheDir, "externo_no_autorizado_${System.nanoTime()}.pdf")
      val samplePdf = buildSingleImagePdfBytes()
      outsideFile.writeBytes(samplePdf)
      val outsideDoc = PdfDocumentEntry("ext", "externo", outsideFile.absolutePath, 1, outsideFile.length(), 1L)

      phase2.repairDocument(outsideDoc)
      waitUntil { synchronized(notices) { notices.isNotEmpty() } }
      assertTrue("Fase 2 debió reportar error al leer fuera de la bóveda", notices.last().second)

      val countBefore = notices.size
      phase3.applyReviewAnnotation(
        outsideDoc,
        PdfReviewAnnotationSpec(
          type = PdfReviewMarkupType.STICKY_NOTE,
          page1Based = 1,
          xNorm = 0.2f,
          yNorm = 0.2f,
          widthNorm = 0.1f,
          heightNorm = 0.1f,
          noteText = "Nota",
        ),
      )
      waitUntil { synchronized(notices) { notices.size > countBefore } }
      assertTrue("Fase 3 debió reportar error al leer fuera de la bóveda", notices.last().second)
      outsideFile.delete()

      // 2. Path Traversal en nombre de documento al extraer imágenes a ZIP
      val vaultDoc = repo.savePdfAtomic("doc_imagenes_poc", samplePdf).getOrThrow()
      val traversalDoc = vaultDoc.copy(displayName = "../../../../escape_zip_poc")
      phase3.extractAllImages(traversalDoc)
      waitUntil { phase3.state.value.lastExtractedZipFile != null }
      val zipFile = requireNotNull(phase3.state.value.lastExtractedZipFile) {
        "Se esperaba un archivo ZIP generado en extracted_images"
      }
      val expectedRoot = File(cacheDir, "extracted_images").canonicalPath + File.separator
      assertTrue("El ZIP debe quedar estrictamente confinado a extracted_images/", zipFile.canonicalPath.startsWith(expectedRoot))
      assertFalse(zipFile.name.contains(".."))

      // 3. Purga de extracted_images al bloquear la bóveda
      val purged = SharedPdfCacheHelper.purgeExtractedImages(cacheDir)
      assertTrue(purged >= 1)
      assertFalse(zipFile.exists())
    } finally {
      scope.cancel()
      cacheDir.deleteRecursively()
    }
  }

  @Test
  fun `PoC PdfCompareEngine rechaza archivos vacios y PdfAcroFormDialog aplica fail-closed biometrico`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val emptyA = File(context.cacheDir, "empty_a_${System.nanoTime()}.pdf").apply { writeBytes(ByteArray(0)) }
    val emptyB = File(context.cacheDir, "empty_b_${System.nanoTime()}.pdf").apply { writeBytes(ByteArray(0)) }
    try {
      assertTrue(PdfCompareEngine.compareFiles(emptyA, "A", emptyB, "B", includeVisualPreviews = false).isFailure)
    } finally {
      emptyA.delete()
      emptyB.delete()
    }

    val fields =
      listOf(
        PdfAcroFormField(objNum = 5, fieldName = "email", label = "Correo", type = PdfAcroFieldType.TEXT),
      )
    val doc = PdfDocumentEntry("id1", "Contrato", "/tmp/contrato.pdf", 1, 1024L, 1L)
    val bioProfile = FrequentUserProfile(email = "privado@ejemplo.com", requireBiometricForAutofill = true)

    composeRule.setContent {
      NextScanTheme(darkTheme = false) {
        PdfAcroFormDialog(
          document = doc,
          isLoading = false,
          fields = fields,
          frequentProfile = bioProfile,
          onSaveProfile = {},
          onSaveForm = {},
          onDismiss = {},
        )
      }
    }
    composeRule.onNodeWithTag("btn_autorrellenar_acroform").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("privado@ejemplo.com").assertDoesNotExist()
  }

  private suspend fun waitUntil(timeoutMs: Long = 3500L, predicate: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!predicate() && System.currentTimeMillis() < deadline) delay(30L)
  }

  private fun buildSingleImagePdfBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(220, 60, 40)) }
    val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    bmp.recycle()
    return LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpg)).getOrThrow()
  }

  private fun buildAcroFormFixturePdf(body: String): ByteArray {
    val bytes = body.toByteArray(Charsets.ISO_8859_1)
    return com.nextscan.app.data.pdf.PdfRepairEngine.rebuildCleanXref(bytes, overrideRootId = 1)
  }
}
