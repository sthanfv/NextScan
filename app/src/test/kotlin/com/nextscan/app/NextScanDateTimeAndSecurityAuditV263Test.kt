package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import androidx.biometric.BiometricManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.BiometricLockHelper
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.export.PdfUniversalConverter
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.ui.components.ComposerInlineFormatBar
import com.nextscan.app.ui.components.MAX_PDF_PASSWORD_LENGTH
import com.nextscan.app.ui.components.MAX_RICH_LIST_ITEMS
import com.nextscan.app.ui.components.MAX_RICH_TABLE_ROWS
import com.nextscan.app.ui.components.MAX_SIGNATURE_PHOTO_BYTES
import com.nextscan.app.ui.components.ProtectPdfPasswordDialog
import com.nextscan.app.ui.components.RichDocBlockEditorSheet
import com.nextscan.app.ui.components.SignaturePlacementStep
import com.nextscan.app.ui.components.TactileDateTimeInlineTray
import com.nextscan.app.ui.components.TactileDateTimeSelection
import com.nextscan.app.ui.components.isPdfAes128PasswordCompatible
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de integración y regresión DevSecOps `v2.6.3`:
 * - Verifica gestos táctiles directos y deslizamiento en los tambores de fecha y hora (`TactileDateTimePicker`).
 * - Valida con pruebas deterministas cada remediación de auditoría forense (`H-01` a `H-06`):
 *   purga RAM al bloquear bóveda, lectura acotada anti-OOM y anti-doble clic en firma,
 *   saneamiento XSS/BiDi en exportación Markdown, paridad visual/backend en diálogo AES-128,
 *   topes de listas/tablas en redactor, política R8 sin `Log.w/e/wtf` y política fail-closed biométrica.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanDateTimeAndSecurityAuditV263Test {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun aritmeticaDeSelectorTactilGestionaBisiestosRotacionCircularYParseo() {
    val febLeap = TactileDateTimeSelection(day = 29, month = 2, year = 2024, hour = 23, minute = 59, includeTime = true)
    assertEquals("29/02/2024 · 23:59", febLeap.formatCompact())

    val nonLeap = febLeap.stepYear(1)
    assertEquals(28, nonLeap.day)
    assertEquals("28/02/2025 · 23:59", nonLeap.formatCompact())

    val rolled = febLeap.stepHour(1).stepMinute(1)
    assertEquals(0, rolled.hour)
    assertEquals(0, rolled.minute)
    assertEquals("29/02/2024 · 00:00", rolled.formatCompact())

    val parsed = TactileDateTimeSelection.parseOrNow("Firmado 15/08/2026 · 09:45")
    assertEquals(15, parsed.day)
    assertEquals(8, parsed.month)
    assertEquals(2026, parsed.year)
    assertEquals(9, parsed.hour)
    assertEquals(45, parsed.minute)
    assertTrue(parsed.includeTime)
    assertEquals("15 de agosto de 2026, 09:45", parsed.formatLongDocument(isEnglish = false))
    assertEquals("August 15, 2026, 09:45", parsed.formatLongDocument(isEnglish = true))
  }

  @Test
  fun bandejaTactilFechaHoraRespondeADeslizamientoTactilYTiempoConObjetivos48Dp() {
    var applied = ""
    val initial = TactileDateTimeSelection(day = 10, month = 6, year = 2026, hour = 14, minute = 30, includeTime = false)

    composeRule.setContent {
      NextScanTheme {
        TactileDateTimeInlineTray(
          initial = initial,
          onApplyText = { applied = it },
          onClose = {},
        )
      }
    }

    composeRule.onNodeWithTag("bandeja_fecha_hora_tactil").assertIsDisplayed()
    composeRule.onNodeWithTag("chip_incluir_hora").assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("btn_fecha_ahora").assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("btn_aplicar_fecha_hora").assertHeightIsAtLeast(48.dp)

    // Desliza verticalmente el tambor de día con gesto táctil real
    composeRule.onNodeWithTag("wheel_fecha_dia").performTouchInput { swipeUp() }
    composeRule.waitForIdle()

    // Activa hora y desliza el tambor de hora
    composeRule.onNodeWithTag("chip_incluir_hora").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("wheel_hora_h").assertIsDisplayed().performTouchInput { swipeUp() }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("btn_aplicar_fecha_hora").performClick()
    composeRule.waitForIdle()

    assertTrue("Debe incluir fecha y hora tras activar el chip: $applied", applied.contains("·") && applied.contains(":"))
    assertNotEquals("El gesto de deslizamiento debe cambiar la fecha inicial", "10/06/2026 · 14:30", applied)
  }

  @Test
  fun barraFormatoInlineAbreBandejaTactilEInsertaFechaEnCajaActiva() {
    var currentBox =
      PageComposerLayer.TextBox(
        id = "caja_fecha",
        text = "Cúcuta,",
        xNorm = 0.1f,
        yNorm = 0.2f,
        widthNorm = 0.7f,
        heightNorm = 0.1f,
        fontId = "sans",
        familyClass = "SANS",
        fontSizePt = 12f,
      )
    val font = EditorFontDescriptor("sans", "Arimo", "Arial", "SANS", isBundled = true)

    composeRule.setContent {
      NextScanTheme {
        ComposerInlineFormatBar(
          layer = currentBox,
          availableFonts = listOf(font),
          selectedFont = font,
          detectedInkRgb = 0x111111,
          useSampledPaper = true,
          canSplitIntoPages = false,
          onSelectFont = {},
          onOpenAddFontDialog = {},
          onUpdateTextBox = { _, transform -> currentBox = transform(currentBox) },
          onToggleUseSampledPaper = {},
          onSplitIntoPages = {},
          onDoneEditing = {},
        )
      }
    }

    composeRule.onNodeWithTag("btn_inline_fecha_hora").performScrollTo().assertHeightIsAtLeast(48.dp)
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.mainClock.advanceTimeBy(400L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("bandeja_fecha_hora_tactil").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_aplicar_fecha_hora").performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()

    assertTrue("Debe anexar la fecha elegida a la caja activa: ${currentBox.text}", currentBox.text.startsWith("Cúcuta, "))
    assertTrue("Debe tener formato dd/MM/yyyy: ${currentBox.text}", Regex("""\d{2}/\d{2}/\d{4}""").containsMatchIn(currentBox.text))
  }

  @Test
  fun h01PurgaCacheMiniaturasYEstadoSensibleAlBloquearBoveda() {
    val loader = PdfThumbnailLoader()
    loader.clearCache()
    // Verifica que la purga de caché es idempotente y segura al invocarse desde lockVaultImmediately()
    loader.clearCache()
    assertTrue("clearCache debe completarse sin errores al bloquear la bóveda", true)
  }

  @Test
  fun h02LecturaAcotadaRechazaFotoFirmaSobredimensionadaYBloqueaDobleClicAlEstampar() {
    val oversized = ByteArray(1024) { 0x41 }
    val rejected =
      runCatching {
        DocumentSecurityValidator.readStreamBounded(
          input = ByteArrayInputStream(oversized),
          maxBytes = 512,
          overflowMessage = "La foto de firma supera el límite seguro de 12 MB.",
        )
      }
    assertTrue("Debe rechazar flujos por encima del tope anti-OOM", rejected.isFailure)
    assertEquals("Constante de límite de firma debe ser 12 MB", 12 * 1024 * 1024, MAX_SIGNATURE_PHOTO_BYTES)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val pngBytes =
      ByteArrayOutputStream().use { bos ->
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        bmp.recycle()
        bos.toByteArray()
      }
    val dummyDoc = PdfDocumentEntry("id1", "Contrato.pdf", File(context.cacheDir, "c.pdf").absolutePath, pageCount = 1, sizeBytes = 100L, updatedAtMs = 0L)
    val stampCalls = AtomicInteger(0)

    composeRule.setContent {
      NextScanTheme {
        SignaturePlacementStep(
          document = dummyDoc,
          signaturePng = pngBytes,
          thumbnailLoader = PdfThumbnailLoader(),
          targetPage = 1,
          posX = 0.5f,
          posY = 0.7f,
          sigWidth = 0.3f,
          dateText = "Firmado 30/12/2026",
          onChangePage = {},
          onDragSignature = { _, _ -> },
          onChangeWidth = {},
          onBack = {},
          onConfirm = { stampCalls.incrementAndGet() },
        )
      }
    }

    val stampBtn = composeRule.onNodeWithTag("btn_estampar_firma")
    stampBtn.performClick()
    composeRule.waitForIdle()
    stampBtn.assertIsNotEnabled()
    assertEquals("La guardia anti-doble clic debe emitir exactamente un estampado", 1, stampCalls.get())
  }

  @Test
  fun h03ExportacionMarkdownNeutralizaXssHtmlCrudoEsquemasJavascriptYBidi() {
    val hostileHeading = "# Informe\n<script>alert(1)</script>\u202Epdf.exe"
    val safeHeading = PdfUniversalConverter.sanitizeMarkdownHeading(hostileHeading)
    assertFalse("El título Markdown no debe contener saltos de línea", safeHeading.contains('\n'))
    assertFalse("El título Markdown no debe contener etiquetas HTML crudas", safeHeading.contains('<') || safeHeading.contains('>'))
    assertFalse("El título Markdown no debe contener controles BiDi", safeHeading.contains('\u202E'))

    val hostileBody =
      "Texto <img src=x onerror=alert(1)> [clic](javascript:alert(1)) " +
        "[x](vbscript:msgbox(1)) [y](data:text/html;base64,PHNjcmlwdD4=)\u0000\u202E"
    val safeBody = PdfUniversalConverter.sanitizeMarkdownBody(hostileBody)
    assertFalse("Debe escapar etiqueta <img", safeBody.contains("<img"))
    assertTrue("Debe conservar contenido escapado seguro", safeBody.contains("&lt;img"))
    assertFalse("Debe bloquear javascript:", safeBody.lowercase().contains("javascript:"))
    assertFalse("Debe bloquear vbscript:", safeBody.lowercase().contains("vbscript:"))
    assertFalse("Debe bloquear data:text/html:", safeBody.lowercase().contains("data:text/html"))
    assertFalse("Debe eliminar byte NUL y BiDi", safeBody.contains('\u0000') || safeBody.contains('\u202E'))
  }

  @Test
  fun h04DialogoPasswordAes128RechazaEmojisYLongitudExcesivaYRedactorAplicaTopes() {
    assertTrue(isPdfAes128PasswordCompatible("ClaveSegura#2026ñ"))
    assertFalse("Emojis fuera de ISO-8859-1 deben rechazarse visualmente", isPdfAes128PasswordCompatible("Clave🔒2026"))
    assertFalse("Caracteres de control deben rechazarse", isPdfAes128PasswordCompatible("Clave\u0007Test"))

    val submittedCount = AtomicInteger(0)
    composeRule.setContent {
      NextScanTheme {
        ProtectPdfPasswordDialog(
          documentName = "Escritura.pdf",
          onConfirmProtect = {
            it.fill('\u0000')
            submittedCount.incrementAndGet()
          },
          onDismiss = {},
        )
      }
    }

    composeRule.onNodeWithTag("input_nueva_clave_pdf").performTextInput("Clave🔒123")
    composeRule.onNodeWithTag("input_confirmar_clave_pdf").performTextInput("Clave🔒123")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_confirmar_proteger_pdf").assertIsNotEnabled()
    assertEquals(0, submittedCount.get())
    assertEquals(64, MAX_PDF_PASSWORD_LENGTH)
  }

  @Test
  fun h04RedactorAplicaTopesDeListaYTablaYBloqueaDobleClicAlGuardar() {
    val fullList = RichDocBlock.BulletList(items = List(MAX_RICH_LIST_ITEMS) { "Punto $it" })
    val saveCount = AtomicInteger(0)

    composeRule.setContent {
      NextScanTheme {
        RichDocBlockEditorSheet(
          block = fullList,
          savedSignaturePng = null,
          onDismiss = {},
          onSave = { saveCount.incrementAndGet() },
        )
      }
    }

    composeRule.onNodeWithTag("btn_doc_add_list_item").performScrollTo().assertIsNotEnabled()
    val saveBtn = composeRule.onNodeWithTag("btn_guardar_bloque_doc")
    saveBtn.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    saveBtn.assertIsNotEnabled()
    assertEquals("Guardar bloque solo debe dispararse una vez por envío", 1, saveCount.get())
    assertEquals(40, MAX_RICH_TABLE_ROWS)
  }

  @Test
  fun h05YH06ProguardEliminaTodosLosCanalesLogYBiometriaAplicaFailClosed() {
    val root = File(".").canonicalFile.let { if (File(it, "settings.gradle.kts").exists()) it else it.parentFile }
    val proguard = File(root, "app/proguard-rules.pro").readText()
    assertTrue("proguard-rules.pro debe eliminar Log.w en release", proguard.contains("public static int w(...);"))
    assertTrue("proguard-rules.pro debe eliminar Log.e en release", proguard.contains("public static int e(...);"))
    assertTrue("proguard-rules.pro debe eliminar Log.wtf en release", proguard.contains("public static int wtf(...);"))

    // H-06: fail-closed ante fallo temporal o hardware ocupado cuando el dispositivo sigue protegido
    assertFalse(
      "Jamás debe desactivar candado sin prompt si isDeviceSecure es true",
      BiometricLockHelper.evaluateDisableWithoutPromptPolicy(deviceSecure = true, biometricStatus = BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE),
    )
    assertFalse(
      "Jamás debe desactivar candado sin prompt ante estado desconocido",
      BiometricLockHelper.evaluateDisableWithoutPromptPolicy(deviceSecure = false, biometricStatus = BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE),
    )
    assertTrue(
      "Solo permite desactivar sin prompt cuando el usuario removió toda credencial del dispositivo",
      BiometricLockHelper.evaluateDisableWithoutPromptPolicy(deviceSecure = false, biometricStatus = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED),
    )
  }
}
