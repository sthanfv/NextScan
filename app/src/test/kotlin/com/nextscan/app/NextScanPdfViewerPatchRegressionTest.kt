package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceSnapshot
import com.nextscan.app.data.pdf.PdfViewerPageSource
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.screens.PdfViewerDialog
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de regresión estricta (Compose UI + Robolectric en `360×780 dp`) que reproduce y valida
 * determinísticamente los 5 fallos críticos/altos/medios del Visor PDF Élite en dispositivo real:
 * 1. Apertura asíncrona real de sesión sin quedar congelado en «Renderizando página 1…».
 * 2. Alternancia de «Recorte automático de márgenes» sin condición de carrera ni pantalla pegada.
 * 3. Liberación real de bitmaps fuera de ventana en modo «Lectura continua» (`CONTINUOUS_VERTICAL`).
 * 4. Deslizamiento horizontal táctil (`swipeLeft`/`swipeRight`) en «Vista 2 páginas».
 * 5. Carga explícita y arranque/aviso OCR en «Leer en voz alta» y «Modo Reflow» mientras analiza.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanPdfViewerPatchRegressionTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "pdf_reader_state.json").delete()
    File(context.filesDir, "documents").deleteRecursively()
  }

  @Test
  fun `Bug 1 y 2 - abrir PDF asincrono renderiza pagina 1 y alternar recorte de margenes nunca congela la vista`() {
    val pdfFile = createVaultStubFile("visor_async.pdf")
    val doc = PdfDocumentEntry("v-1", "Contrato Real", pdfFile.absolutePath, 4, pdfFile.length(), 1L)
    val openGate = CompletableDeferred<PdfViewerPageSource>()
    val fakeSource = RecordingPageSource(pageCount = 4)

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            onDismiss = {},
            sessionOpener = { Result.success(openGate.await()) },
            intelligenceAnalyzer = { Result.success(PdfDocumentIntelligenceSnapshot(4)) },
          )
        }
      }
    }

    // Frame 0: la sesión aún no terminó de abrir; debe mostrarse estado de carga inicial
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pagina_cargando_0").assertIsDisplayed()
    assertTrue("No debe renderizar antes de abrir sesión", fakeSource.renderCalls.isEmpty())

    // Ahora la sesión asíncrona finaliza (como en un teléfono real)
    openGate.complete(fakeSource)
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("visor_pagina_imagen_0").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("visor_pagina_imagen_0").assertIsDisplayed()
    assertEquals(0, composeRule.onAllNodesWithTag("visor_pagina_cargando_0").fetchSemanticsNodes().size)
    assertTrue(fakeSource.renderCalls.any { it.first == 0 && !it.second })

    // Bug 2: alternar recorte automático múltiples veces nunca debe dejar la página pegada
    composeRule.onNodeWithTag("visor_btn_recorte").performClick()
    composeRule.waitForIdle()
    val hasCropRender = fakeSource.renderCalls.any { it.first == 0 && it.second }
    val hasImgAfterCrop = composeRule.onAllNodesWithTag("visor_pagina_imagen_0").fetchSemanticsNodes().isNotEmpty()
    val hasLoadAfterCrop = composeRule.onAllNodesWithTag("visor_pagina_cargando_0").fetchSemanticsNodes().isNotEmpty()
    assertTrue(
      "Tras activar recorte: calls=${fakeSource.renderCalls}, img=$hasImgAfterCrop, loading=$hasLoadAfterCrop",
      hasCropRender && hasImgAfterCrop && !hasLoadAfterCrop,
    )
    composeRule.onNodeWithTag("visor_pagina_imagen_0").assertIsDisplayed()
    assertEquals(0, composeRule.onAllNodesWithTag("visor_pagina_cargando_0").fetchSemanticsNodes().size)

    // Volver a desactivar recorte de márgenes
    val countBeforeOff = fakeSource.renderCalls.size
    composeRule.onNodeWithTag("visor_btn_recorte").performClick()
    composeRule.waitForIdle()
    val newCalls = fakeSource.renderCalls.drop(countBeforeOff)
    assertTrue("Tras desactivar recorte debe renderizar con autoCrop=false, calls=$newCalls", newCalls.any { it.first == 0 && !it.second })
    composeRule.onNodeWithTag("visor_pagina_imagen_0").assertIsDisplayed()
    assertEquals(0, composeRule.onAllNodesWithTag("visor_pagina_cargando_0").fetchSemanticsNodes().size)
  }

  @Test
  fun `Bug 2b - render lento obsoleto es descartado por renderGeneration al alternar autoCropMargins en vuelo`() {
    val pdfFile = createVaultStubFile("carrera_recorte.pdf")
    val doc = PdfDocumentEntry("v-2b", "Carrera Recorte", pdfFile.absolutePath, 2, pdfFile.length(), 1L)
    val slowFirstRenderGate = CompletableDeferred<Unit>()
    val completedCalls = CopyOnWriteArrayList<Pair<Int, Boolean>>()
    val raceSource =
      object : PdfViewerPageSource {
        override val pageCount: Int = 2
        override suspend fun renderPage(pageIndex: Int, targetWidthPx: Int, autoCropMargins: Boolean): Result<Bitmap> {
          if (pageIndex == 0 && !autoCropMargins) slowFirstRenderGate.await()
          completedCalls.add(pageIndex to autoCropMargins)
          val bmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
          bmp.eraseColor(if (autoCropMargins) Color.GREEN else Color.RED)
          return Result.success(bmp)
        }
        override suspend fun close() = Unit
      }

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            onDismiss = {},
            sessionOpener = { Result.success(raceSource) },
            intelligenceAnalyzer = { Result.success(PdfDocumentIntelligenceSnapshot(2)) },
          )
        }
      }
    }

    composeRule.waitForIdle()
    // Mientras el primer render (autoCrop=false) sigue bloqueado, el usuario activa autoCropMargins
    composeRule.onNodeWithTag("visor_btn_recorte").performClick()
    composeRule.waitForIdle()
    // El nuevo render (autoCrop=true) debe haber dibujado la página 0 inmediatamente sin quedar pegada
    assertTrue("Debe completar render con autoCrop=true, calls=$completedCalls", completedCalls.any { it.first == 0 && it.second })
    composeRule.onNodeWithTag("visor_pagina_imagen_0").assertIsDisplayed()
    assertEquals(0, composeRule.onAllNodesWithTag("visor_pagina_cargando_0").fetchSemanticsNodes().size)
    // Liberar el render viejo no debe romper ni dejar la pantalla cargando
    slowFirstRenderGate.complete(Unit)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pagina_imagen_0").assertIsDisplayed()
  }

  @Test
  fun `Bug 3 - lectura continua purga bitmaps lejanos al hacer scroll evitando fuga progresiva de RAM`() {
    val pdfFile = createVaultStubFile("largo_10_pags.pdf")
    val doc = PdfDocumentEntry("v-3", "Libro 10 Páginas", pdfFile.absolutePath, 10, pdfFile.length(), 1L)
    val fakeSource = RecordingPageSource(pageCount = 10)
    val latestCacheKeys = AtomicReference<Set<Int>>(emptySet())

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            onDismiss = {},
            sessionOpener = { Result.success(fakeSource) },
            intelligenceAnalyzer = { Result.success(PdfDocumentIntelligenceSnapshot(10)) },
            onBitmapCacheKeysChanged = { latestCacheKeys.set(it) },
          )
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("visor_pagina_imagen_0").fetchSemanticsNodes().isNotEmpty()
    }
    // Cambiar a CONTINUOUS_VERTICAL
    composeRule.onNodeWithTag("visor_btn_disposicion").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_continuo").assertIsDisplayed()

    // Desplazar hacia abajo repetidamente hasta superar la página 5 (índice >= 5)
    repeat(12) {
      composeRule.onNodeWithTag("visor_pdf_continuo").performTouchInput { swipeUp() }
      composeRule.waitForIdle()
    }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      val keys = latestCacheKeys.get()
      keys.isNotEmpty() && !keys.contains(0)
    }
    val finalKeys = latestCacheKeys.get()
    assertFalse("La página 0 debió purgarse de la caché de bitmaps en modo continuo", finalKeys.contains(0))
    assertTrue("La caché de bitmaps debe mantenerse acotada (<= 8 páginas), actual=$finalKeys", finalKeys.size <= 8)
  }

  @Test
  fun `Bug 4 - vista 2 paginas soporta gesto tactil horizontal para avanzar y retroceder pliegos`() {
    val pdfFile = createVaultStubFile("libro_6_pags.pdf")
    val doc = PdfDocumentEntry("v-4", "Manual 6 Páginas", pdfFile.absolutePath, 6, pdfFile.length(), 1L)
    val fakeSource = RecordingPageSource(pageCount = 6)

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            onDismiss = {},
            sessionOpener = { Result.success(fakeSource) },
            intelligenceAnalyzer = { Result.success(PdfDocumentIntelligenceSnapshot(6)) },
          )
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("visor_pagina_imagen_0").fetchSemanticsNodes().isNotEmpty()
    }
    // Cambiar dos veces de disposición: SINGLE_PAGE -> CONTINUOUS_VERTICAL -> TWO_PAGE_SPREAD
    composeRule.onNodeWithTag("visor_btn_disposicion").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_btn_disposicion").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_doble_pagina").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_page_counter").assertTextContains("1/6")

    // Deslizar a la izquierda: debe avanzar al segundo pliego (páginas 3 y 4 -> contador 3/6)
    composeRule.onNodeWithTag("visor_pdf_doble_pagina").performTouchInput { swipeLeft() }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      runCatching { composeRule.onNodeWithTag("visor_page_counter").assertTextContains("3/6") }.isSuccess
    }
    composeRule.onNodeWithTag("visor_page_counter").assertTextContains("3/6")
    composeRule.waitUntil(timeoutMillis = 5_000) {
      fakeSource.renderCalls.any { it.first == 2 } && fakeSource.renderCalls.any { it.first == 3 }
    }

    // Deslizar a la derecha: debe regresar al primer pliego (1/6)
    composeRule.onNodeWithTag("visor_pdf_doble_pagina").performTouchInput { swipeRight() }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      runCatching { composeRule.onNodeWithTag("visor_page_counter").assertTextContains("1/6") }.isSuccess
    }
    composeRule.onNodeWithTag("visor_page_counter").assertTextContains("1/6")
  }

  @Test
  fun `Bug 5a - TTS y Reflow muestran analisis en curso y cargan texto real al finalizar analyzeFile`() {
    val pdfFile = createVaultStubFile("digital_async.pdf")
    val doc = PdfDocumentEntry("v-5a", "Informe Digital", pdfFile.absolutePath, 2, pdfFile.length(), 1L)
    val fakeSource = RecordingPageSource(pageCount = 2)
    val analysisGate = CompletableDeferred<PdfDocumentIntelligenceSnapshot>()

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            onDismiss = {},
            sessionOpener = { Result.success(fakeSource) },
            intelligenceAnalyzer = { Result.success(analysisGate.await()) },
          )
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("visor_pagina_imagen_0").fetchSemanticsNodes().isNotEmpty()
    }

    // Pulsa TTS antes de que termine analyzeFile: debe indicar que está analizando (no error falso)
    composeRule.onNodeWithTag("visor_btn_tts").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_tts_analizando").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_tts_estado").assertTextContains("Analizando", substring = true)

    // Abre Reflow antes de que termine analyzeFile: debe mostrar spinner de análisis
    composeRule.onNodeWithTag("visor_btn_reflow").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_reflow_cargando").assertIsDisplayed()

    // Completa análisis con texto digital real
    analysisGate.complete(
      PdfDocumentIntelligenceSnapshot(
        pageCount = 2,
        pagesText = listOf("Cláusula primera del contrato local de NextScan.", "Segunda hoja."),
      ),
    )

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("visor_reflow_texto").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("visor_reflow_texto").assertTextContains("Cláusula primera", substring = true)
    // Cierra Reflow y comprueba que la barra TTS ya no está en estado «Analizando» ni con error de página vacía
    composeRule.onNodeWithTag("visor_reflow_cerrar").performClick()
    composeRule.waitForIdle()
    assertEquals(0, composeRule.onAllNodesWithTag("visor_tts_analizando").fetchSemanticsNodes().size)
    assertEquals(0, composeRule.onAllNodesWithTag("visor_tts_btn_ocr").fetchSemanticsNodes().size)
  }

  @Test
  fun `Bug 5b - PDF escaneado sin texto digital avisa en TTS y Reflow y ofrece boton OCR accesible 48dp`() {
    val pdfFile = createVaultStubFile("escaneado_sin_texto.pdf")
    val doc = PdfDocumentEntry("v-5b", "Foto Escaneada", pdfFile.absolutePath, 1, pdfFile.length(), 1L)
    val fakeSource = RecordingPageSource(pageCount = 1)
    val analysisGate = CompletableDeferred<PdfDocumentIntelligenceSnapshot>()
    var ocrInvokedPage = -1

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            onDismiss = {},
            onExtractPageOcr = { ocrInvokedPage = it },
            sessionOpener = { Result.success(fakeSource) },
            intelligenceAnalyzer = { Result.success(analysisGate.await()) },
          )
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("visor_pagina_imagen_0").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("visor_btn_tts").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_tts_analizando").assertIsDisplayed()

    // Finaliza análisis sin texto digital (hoja escaneada)
    analysisGate.complete(PdfDocumentIntelligenceSnapshot(pageCount = 1, pagesText = listOf("")))

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("visor_tts_btn_ocr").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("visor_tts_estado").assertTextContains("OCR", substring = true)
    composeRule.onNodeWithTag("visor_tts_btn_ocr").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(0, ocrInvokedPage)

    // Verifica Reflow también avisa claramente que requiere OCR
    composeRule.onNodeWithTag("visor_btn_reflow").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("sin capa de texto digital", substring = true).assertIsDisplayed()
    composeRule.onNodeWithTag("visor_reflow_btn_ocr").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
  }

  private fun createVaultStubFile(name: String): File {
    val dir = File(context.filesDir, "documents").apply { mkdirs() }
    return File(dir, name).apply { writeText("%PDF-1.4\n%%EOF\n") }
  }

  /** Fuente de páginas determinista con registro real de llamadas `(pageIndex, autoCropMargins)`. */
  private class RecordingPageSource(override val pageCount: Int) : PdfViewerPageSource {
    val renderCalls = CopyOnWriteArrayList<Pair<Int, Boolean>>()
    val closedCount = AtomicInteger(0)

    override suspend fun renderPage(
      pageIndex: Int,
      targetWidthPx: Int,
      autoCropMargins: Boolean,
    ): Result<Bitmap> {
      renderCalls.add(pageIndex to autoCropMargins)
      val bmp = Bitmap.createBitmap(240, 340, Bitmap.Config.ARGB_8888)
      bmp.eraseColor(if (autoCropMargins) Color.rgb(245, 245, 235) else Color.WHITE)
      return Result.success(bmp)
    }

    override suspend fun close() {
      closedCount.incrementAndGet()
    }
  }
}
