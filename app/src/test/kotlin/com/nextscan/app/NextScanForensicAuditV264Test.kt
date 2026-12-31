package com.nextscan.app

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.data.storage.ComposerDraftSaveOutcome
import com.nextscan.app.data.storage.DirectStudioDraftStore
import com.nextscan.app.data.storage.RichDocumentDraftStore
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import com.nextscan.app.domain.model.RichDocumentTemplate
import com.nextscan.app.ui.components.AutoSaveUiState
import com.nextscan.app.ui.components.DirectStudioAutoSaveController
import com.nextscan.app.ui.components.PageComposerHeaderBar
import com.nextscan.app.ui.components.RichDocTopBar
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.NextScanTheme
import dev.chrisbanes.haze.HazeState
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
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
 * Pruebas forenses y PoC de regresión para la auditoría de `Liquid Glass`, autoguardado de `3 s`,
 * integridad de borradores en disco, concurrencia y adaptabilidad en pantallas ultra-estrechas (`320 dp`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
class NextScanForensicAuditV264Test {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun guardadoParcialBinarioGrandeReportaPartialSinFalsoGuardado() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docId = "audit_partial_img.pdf"
    val oversized = ByteArray(DirectStudioDraftStore.MAX_BINARY_LAYER_BYTES + 1024) { 0x42 }
    val layers =
      mapOf(
        1 to listOf(
          PageComposerLayer.TextBox(id = "t1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.5f, heightNorm = 0.1f, text = "Nota"),
          PageComposerLayer.ImageBox(id = "img1", xNorm = 0.2f, yNorm = 0.3f, widthNorm = 0.4f, heightNorm = 0.3f, imageBytes = oversized),
        ),
      )

    val detailed = DirectStudioDraftStore.saveDraftDetailed(ctx, docId, 100L, layers)
    assertTrue("Debe reportar guardado parcial cuando se omite una imagen grande", detailed is ComposerDraftSaveOutcome.Partial)
    assertEquals(1, (detailed as ComposerDraftSaveOutcome.Partial).skippedBinaryLayers)
    assertFalse("El wrapper booleano no debe reportar éxito total si faltó una imagen", DirectStudioDraftStore.saveDraft(ctx, docId, 100L, layers))
    DirectStudioDraftStore.clearDraft(ctx, docId)
  }

  @Test
  fun saneaCaracteresBidiYControlYRechazaImagenFalsaEnBorradores() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docId = "audit_bidi_img.pdf"
    val maliciousText = "Contrato\u202Etxt.exe\u0000\u2066\u200F\nSegunda línea"
    val layers =
      mapOf(
        1 to listOf(
          PageComposerLayer.TextBox(
            id = "id\u202E1",
            xNorm = Float.NaN,
            yNorm = Float.POSITIVE_INFINITY,
            widthNorm = 0.5f,
            heightNorm = 0.1f,
            text = maliciousText,
            fontSizePt = Float.NaN,
          ),
        ),
      )
    assertTrue(DirectStudioDraftStore.saveDraft(ctx, docId, 50L, layers))
    val restored = DirectStudioDraftStore.loadDraft(ctx, docId, 50L)
    assertNotNull(restored)
    val box = restored!![1]!!.single() as PageComposerLayer.TextBox
    assertFalse(box.text.contains('\u202E'))
    assertFalse(box.text.contains('\u2066'))
    assertFalse(box.text.contains('\u200F'))
    assertFalse(box.text.contains('\u0000'))
    assertFalse(box.id.contains('\u202E'))
    assertTrue(box.xNorm.isFinite() && box.yNorm.isFinite() && box.fontSizePt.isFinite())

    // Inyección directa de una imagen falsa (bytes no PNG/JPG) en el archivo JSON del borrador
    val fakeHash =
      MessageDigest.getInstance("SHA-256")
        .digest(docId.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(32)
    val draftFile = File(File(File(ctx.filesDir, "documents"), ".composer_drafts"), "$fakeHash.json")
    val fakePayload = Base64.encodeToString("NO_ES_UNA_IMAGEN_VALIDA".toByteArray(), Base64.NO_WRAP)
    val crafted =
      JSONObject()
        .put("version", 1)
        .put("docId", docId)
        .put("sourceUpdatedAtMs", 50L)
        .put(
          "pages",
          JSONObject().put(
            "1",
            JSONArray().put(
              JSONObject().put("type", "image").put("id", "evil").put("x", 0.1).put("y", 0.1).put("w", 0.3).put("h", 0.2).put("img", fakePayload),
            ),
          ),
        )
    draftFile.writeText(crafted.toString(), Charsets.UTF_8)
    assertNull("Bytes falsos de imagen deben rechazarse al restaurar borrador", DirectStudioDraftStore.loadDraft(ctx, docId, 50L))
    DirectStudioDraftStore.clearDraft(ctx, docId)

    // Saneamiento BiDi en RichDocumentDraftStore
    val richDraft = RichDocumentTemplate.EN_BLANCO.createDraft("", null).copy(title = "Informe\u202Epdf\u0000")
    assertTrue(RichDocumentDraftStore.saveDraft(ctx, richDraft))
    val richRestored = RichDocumentDraftStore.loadDraft(ctx, null)
    assertNotNull(richRestored)
    assertFalse(richRestored!!.title.contains('\u202E'))
    assertFalse(richRestored.title.contains('\u0000'))
    RichDocumentDraftStore.clearDraft(ctx)
  }

  @Test
  fun escriturasConcurrentesNoCorrompenNiDejanTemporalesHuerfanos() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docId = "audit_concurrent.pdf"
    val pool = Executors.newFixedThreadPool(4)
    val startLatch = CountDownLatch(1)
    val doneLatch = CountDownLatch(16)
    val failures = AtomicInteger(0)

    repeat(16) { idx ->
      pool.submit {
        try {
          startLatch.await()
          val box = PageComposerLayer.TextBox(id = "t1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.5f, heightNorm = 0.1f, text = "Rev $idx")
          val ok = DirectStudioDraftStore.saveDraft(ctx, docId, 10L, mapOf(1 to listOf(box)))
          if (!ok) failures.incrementAndGet()
          val rich = RichDocumentTemplate.EN_BLANCO.createDraft("", null).copy(title = "Doc $idx")
          if (!RichDocumentDraftStore.saveDraft(ctx, rich)) failures.incrementAndGet()
        } catch (_: Throwable) {
          failures.incrementAndGet()
        } finally {
          doneLatch.countDown()
        }
      }
    }
    startLatch.countDown()
    doneLatch.await()
    pool.shutdownNow()

    assertEquals(0, failures.get())
    assertNotNull(DirectStudioDraftStore.loadDraft(ctx, docId, 10L))
    assertNotNull(RichDocumentDraftStore.loadDraft(ctx, null))

    val docsDir = File(ctx.filesDir, "documents")
    val composerTmp = File(docsDir, ".composer_drafts").listFiles().orEmpty().filter { it.name.endsWith(".tmp") }
    val richTmp = docsDir.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }
    assertTrue("No deben quedar temporales .tmp del compositor", composerTmp.isEmpty())
    assertTrue("No deben quedar temporales .tmp del redactor", richTmp.isEmpty())

    DirectStudioDraftStore.clearDraft(ctx, docId)
    RichDocumentDraftStore.clearDraft(ctx)
  }

  @Test
  fun firmaSha256DetectaWordSpacingOriginBoundsPrefijosYBytesBinarios() {
    val base = PageComposerLayer.TextBox(id = "t1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.4f, heightNorm = 0.1f, text = "a|b", fontId = "c")
    val diffWordSpacing = base.copy(wordSpacingPt = 1.5f)
    val diffOrigin = base.copy(originBounds = PdfOriginRect(0.1f, 0.1f, 0.4f, 0.1f))
    val diffDelimiter = base.copy(text = "a", fontId = "b|c")

    val sBase = DirectStudioAutoSaveController.computeLayersSignature(listOf(base))
    assertNotEquals(sBase, DirectStudioAutoSaveController.computeLayersSignature(listOf(diffWordSpacing)))
    assertNotEquals(sBase, DirectStudioAutoSaveController.computeLayersSignature(listOf(diffOrigin)))
    assertNotEquals("Prefijo de longitud debe impedir colisiones por '|'", sBase, DirectStudioAutoSaveController.computeLayersSignature(listOf(diffDelimiter)))

    val imgA = PageComposerLayer.ImageBox(id = "i1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.3f, heightNorm = 0.2f, imageBytes = byteArrayOf(1, 2, 3, 4))
    val imgB = imgA.copy(imageBytes = byteArrayOf(1, 2, 3, 5))
    assertNotEquals(
      DirectStudioAutoSaveController.computeLayersSignature(listOf(imgA)),
      DirectStudioAutoSaveController.computeLayersSignature(listOf(imgB)),
    )
  }

  @Test
  fun carreraEnVueloNoSobrescribeFirmaNuevaYDrainSnapshotConservaPendientes() = runTest {
    val gate = CompletableDeferred<Unit>()
    val persisted = mutableListOf<Map<Int, List<PageComposerLayer>>>()
    val controller =
      DirectStudioAutoSaveController(
        scope = this,
        debounceMs = 1_000L,
        onPersist = { snap ->
          persisted += snap
          if (persisted.size == 1) gate.await()
          Result.success(Unit)
        },
      )

    val v1 = listOf(PageComposerLayer.TextBox(id = "t1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.4f, heightNorm = 0.1f, text = "v1"))
    val v2 = listOf(PageComposerLayer.TextBox(id = "t1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.4f, heightNorm = 0.1f, text = "v2"))

    controller.notifyPageChanged(1, v1)
    advanceTimeBy(1_000L)
    runCurrent()
    // Mientras v1 sigue suspendido en disco, el usuario edita v2
    controller.notifyPageChanged(1, v2)
    gate.complete(Unit)
    runCurrent()

    assertTrue("v2 debe seguir pendiente o guardarse sin perderse por v1", controller.pendingPageCount.value == 1 || persisted.size == 2)
    val drained = controller.drainSnapshotForDisposal()
    assertNotNull("drainSnapshotForDisposal debe rescatar v2 si aún no se persistió", drained)
    assertEquals("v2", (drained!![1]!!.single() as PageComposerLayer.TextBox).text)
    assertEquals(0, controller.pendingPageCount.value)
  }

  @Test
  fun removePageFromDraftPreservaOtrasPaginasYBorraCuandoQuedaVacio() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val docId = "audit_multipage.pdf"
    val b1 = listOf(PageComposerLayer.TextBox(id = "p1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.4f, heightNorm = 0.1f, text = "Pág 1"))
    val b2 = listOf(PageComposerLayer.TextBox(id = "p2", xNorm = 0.1f, yNorm = 0.2f, widthNorm = 0.4f, heightNorm = 0.1f, text = "Pág 2"))
    assertTrue(DirectStudioDraftStore.saveDraft(ctx, docId, 99L, mapOf(1 to b1, 2 to b2)))

    assertTrue(DirectStudioDraftStore.removePageFromDraft(ctx, docId, 99L, 1))
    val afterFirst = DirectStudioDraftStore.loadDraft(ctx, docId, 99L)
    assertNotNull(afterFirst)
    assertNull(afterFirst!![1])
    assertEquals("Pág 2", (afterFirst[2]!!.single() as PageComposerLayer.TextBox).text)

    assertTrue(DirectStudioDraftStore.removePageFromDraft(ctx, docId, 99L, 2))
    assertNull(DirectStudioDraftStore.loadDraft(ctx, docId, 99L))
  }

  @Test
  fun cabecerasInlineYRedactorSonLegiblesYCumplen48DpEn320Dp() {
    val draft = RichDocumentTemplate.EN_BLANCO.createDraft("", null).copy(title = "Contrato de Arrendamiento")
    composeRule.setContent {
      NextScanTheme(darkTheme = false, glassTier = GlassTier.REAL) {
        CompositionLocalProvider(LocalBackdropHazeState provides HazeState()) {
          Column(modifier = Modifier.fillMaxWidth()) {
            PageComposerHeaderBar(
              documentName = "Contrato.pdf",
              detectedLineCount = 0,
              detectedParagraphCount = 0,
              selectionMode = PageSelectionMode.HIDDEN,
              page = 1,
              totalPages = 2,
              onDismiss = {},
              onSelectMode = {},
              onSelectAllPageText = {},
              onChangePage = {},
              onUndo = {},
              onRedo = {},
              isInlineEditingText = true,
              autoSaveState = AutoSaveUiState.Saved(1_000L, 1),
              onToggleAutoFocusZoom = {},
            )
            RichDocTopBar(
              draft = draft,
              estWords = 42,
              estPages = 1,
              canUndo = true,
              canRedo = false,
              isCompiling = false,
              onClose = {},
              onUndo = {},
              onRedo = {},
              onOpenPageSetup = {},
              onCompilePdf = {},
              autoSaveState = AutoSaveUiState.Error("Fallo", 1),
              onRetryAutoSave = {},
            )
          }
        }
      }
    }
    composeRule.waitForIdle()
    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    val maxWidthPx = with(composeRule.density) { 320.dp.toPx() }
    listOf(
      "btn_cerrar_edicion_inline",
      "btn_toggle_zoom_enfoque",
      "btn_listo_inline_header",
      "btn_cerrar_redactor",
      "btn_compilar_documento_pdf",
      "btn_reintentar_autoguardado",
    ).forEach { tag ->
      val node = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
      assertTrue("'$tag' área táctil debe ser >= 48 dp en 320 dp", node.touchBoundsInRoot.height >= minTouchPx - 1f)
      assertTrue("'$tag' no debe desbordar el borde derecho de 320 dp", node.boundsInRoot.right <= maxWidthPx + 1f)
    }
  }
}
