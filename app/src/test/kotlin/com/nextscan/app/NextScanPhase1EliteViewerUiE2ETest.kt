package com.nextscan.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.domain.model.DevicePdfEntry
import com.nextscan.app.domain.model.DevicePdfSourceType
import com.nextscan.app.domain.model.LinkedPdfFolder
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfViewerOrigin
import com.nextscan.app.ui.components.DevicePdfExplorerSheet
import com.nextscan.app.ui.components.DocumentsLibraryTopHeader
import com.nextscan.app.ui.screens.PdfViewerDialog
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite E2E de interfaz Compose (estándar Android/Google con Robolectric en pantalla compacta
 * `360×780 dp`) para la Fase 1:
 * - Recorre el Visor PDF Élite completo: disposición (Página / Continuo / 2 págs), recorte de
 *   márgenes, búsqueda en documento, marcador, Índice/Marcadores, Modo Reflow y Voz Alta (TTS).
 * - Valida el Modo Lectura Rápida (`EXTERNAL_QUICK_VIEW`) con promoción explícita a la bóveda.
 * - Valida el explorador «PDFs en tu teléfono» y targets táctiles accesibles `≥ 48 dp`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanPhase1EliteViewerUiE2ETest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "pdf_reader_state.json").delete()
    File(context.filesDir, "documents").deleteRecursively()
    File(context.cacheDir, "quick_viewer").deleteRecursively()
  }

  @Test
  fun `flujo E2E completo del Visor PDF Elite cubre vistas recorte busqueda marcadores reflow voz y accesibilidad 48dp`() {
    val pdfFile = createMultiPageVaultPdf("contrato_elite.pdf")
    val doc = PdfDocumentEntry("doc-1", "Contrato Élite", pdfFile.absolutePath, 3, pdfFile.length(), 1_700_000_000_000L)
    var ocrPageRequested = -1

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            onDismiss = {},
            onExtractPageOcr = { ocrPageRequested = it },
          )
        }
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_dialog").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_page_counter").assertTextContains("1/3")

    // Verifica targets táctiles mínimos de 48 dp en controles primarios del visor
    composeRule.onNodeWithTag("btn_cerrar_visor").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("visor_btn_buscar").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("visor_btn_marcador").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("visor_btn_disposicion").assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("visor_btn_recorte").assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("visor_btn_reflow").assertHeightIsAtLeast(48.dp)
    composeRule.onNodeWithTag("visor_btn_tts").assertHeightIsAtLeast(48.dp)

    // Alterna disposición: Página -> Continuo -> 2 págs -> Página
    composeRule.onNodeWithTag("visor_btn_disposicion").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_continuo").assertIsDisplayed()

    composeRule.onNodeWithTag("visor_btn_disposicion").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_doble_pagina").assertIsDisplayed()

    composeRule.onNodeWithTag("visor_btn_disposicion").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_pdf_pager").assertIsDisplayed()

    // Alterna recorte inteligente de márgenes
    composeRule.onNodeWithTag("visor_btn_recorte").performClick()
    composeRule.waitForIdle()

    // Búsqueda dentro del PDF: abrir barra, escribir y cerrar
    composeRule.onNodeWithTag("visor_btn_buscar").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_barra_busqueda").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_input_buscar").performTextInput("contrato")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_contador_busqueda").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_cerrar_busqueda").performClick()
    composeRule.waitForIdle()

    // Marca la página 1 y verifica su aparición en la hoja de Índice y Marcadores
    composeRule.onNodeWithTag("visor_btn_marcador").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_btn_mas").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_menu_indice").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_hoja_indice").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_tab_marcadores").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_marcador_0").assertIsDisplayed()
    // Cierra hoja pulsando el marcador (salta a página 1 y cierra la hoja)
    composeRule.onNodeWithTag("visor_marcador_0").performClick()
    composeRule.waitForIdle()

    // Modo Lectura Cómoda (Reflow): abrir, ajustar tamaño de letra y cerrar
    composeRule.onNodeWithTag("visor_btn_reflow").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_modo_reflow").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_reflow_mas_fuente").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("visor_reflow_menos_fuente").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("visor_reflow_cerrar").performClick()
    composeRule.waitForIdle()

    // Lectura en Voz Alta (TTS): abrir barra, elegir velocidad 1.5× y detener
    composeRule.onNodeWithTag("visor_btn_tts").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_barra_tts").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_tts_vel_1.5×").assertHeightIsAtLeast(48.dp).performClick()
    composeRule.onNodeWithTag("visor_tts_detener").performClick()
    composeRule.waitForIdle()

    // OCR de página actual
    composeRule.onNodeWithTag("visor_btn_ocr").performClick()
    assertEquals(0, ocrPageRequested)
  }

  @Test
  fun `flujo E2E de Modo Lectura Rapida muestra boton Guardar en boveda y dispara promocion`() {
    val quickDir = File(context.cacheDir, "quick_viewer").apply { mkdirs() }
    val quickFile = File(quickDir, "qv_demo.pdf")
    writeSimplePdf(quickFile, 2)
    val doc = PdfDocumentEntry("qv-1", "Manual Externo", quickFile.absolutePath, 2, quickFile.length(), 1_700_000_000_000L)
    var savedToVault = false

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          PdfViewerDialog(
            document = doc,
            origin = PdfViewerOrigin.EXTERNAL_QUICK_VIEW,
            sourceUriString = "content://com.example/manual.pdf",
            onDismiss = {},
            onSaveExternalToVault = { savedToVault = true },
          )
        }
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("visor_btn_guardar_boveda")
      .assertIsDisplayed()
      .assertWidthIsAtLeast(48.dp)
      .assertHeightIsAtLeast(48.dp)
      .performClick()
    assertTrue(savedToVault)
  }

  @Test
  fun `flujo E2E de explorador PDFs en tu telefono y boton en cabecera de biblioteca`() {
    var openDeviceClicked by mutableStateOf(false)
    var connectClicked = false
    var unlinkedUri = ""
    var quickViewedName = ""
    var importedName = ""

    val folders = listOf(LinkedPdfFolder("content://tree/primary%3ADownload", "Descargas", 1_700_000_000_000L))
    val pdfs = listOf(
      DevicePdfEntry("content://doc/1", "Factura_Luz.pdf", "Descargas", 42_000L, 1_700_000_000_000L, DevicePdfSourceType.LINKED_FOLDER),
      DevicePdfEntry("content://doc/2", "Manual_Moto.pdf", "Documentos", 95_000L, 1_700_000_000_000L, DevicePdfSourceType.MEDIA_STORE),
    )

    composeRule.setContent {
      NextScanTheme {
        ProvideNextScanDisplayProfile {
          DocumentsLibraryTopHeader(
            documentCount = 4,
            trashedCount = 0,
            biometricLockEnabled = false,
            onToggleBiometricLock = {},
            onOpenVaultTools = {},
            onOpenSettings = {},
            onOpenTrash = {},
            onOpenDevicePdfs = { openDeviceClicked = true },
          )
          if (openDeviceClicked) {
            DevicePdfExplorerSheet(
              devicePdfs = pdfs,
              linkedFolders = folders,
              isLoading = false,
              onConnectFolder = { connectClicked = true },
              onUnlinkFolder = { unlinkedUri = it },
              onRefresh = {},
              onOpenQuickView = { quickViewedName = it.displayName },
              onImportToVault = { importedName = it.displayName },
              onDismiss = { openDeviceClicked = false },
            )
          }
        }
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_pdfs_dispositivo").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
    composeRule.waitForIdle()
    assertTrue(openDeviceClicked)

    composeRule.onNodeWithTag("hoja_pdfs_dispositivo").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_conectar_carpeta_pdf")
      .assertIsDisplayed()
      .assertWidthIsAtLeast(48.dp)
      .assertHeightIsAtLeast(48.dp)
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue(connectClicked)

    composeRule.onNodeWithTag("chip_carpeta_enlazada_descargas")
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("content://tree/primary%3ADownload", unlinkedUri)

    // Filtra por nombre
    composeRule.onNodeWithTag("input_buscar_pdfs_dispositivo").performTextInput("Factura")
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Factura_Luz.pdf").assertIsDisplayed()

    // Acción guardar copia en bóveda (cierra la hoja) y reapertura para abrir en lectura rápida
    composeRule.onNodeWithTag("btn_guardar_boveda_Factura_Luz.pdf")
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("Factura_Luz.pdf", importedName)

    composeRule.onNodeWithTag("btn_pdfs_dispositivo").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("item_pdf_dispositivo_Factura_Luz.pdf")
      .assertHasClickAction()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals("Factura_Luz.pdf", quickViewedName)
  }

  private fun createMultiPageVaultPdf(fileName: String): File {
    val dir = File(context.filesDir, "documents").apply { mkdirs() }
    val out = File(dir, fileName)
    writeSimplePdf(out, 3)
    return out
  }

  /** Genera un PDF 1.4 real multipágina en Kotlin puro (compatible con JVM/Robolectric sin Skia nativo). */
  private fun writeSimplePdf(target: File, pages: Int) {
    val out = java.io.ByteArrayOutputStream()
    val offsets = mutableListOf<Int>()
    fun writeStr(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
    fun addObj(id: Int, body: String) {
      offsets.add(out.size())
      writeStr("$id 0 obj\n$body\nendobj\n")
    }
    writeStr("%PDF-1.4\n")
    addObj(1, "<< /Type /Catalog /Pages 2 0 R >>")
    val kids = (0 until pages).joinToString(" ") { "${3 + it * 2} 0 R" }
    addObj(2, "<< /Type /Pages /Kids [$kids] /Count $pages >>")
    for (p in 0 until pages) {
      val pageId = 3 + p * 2
      val contentId = pageId + 1
      val stream = "BT /F1 14 Tf 50 720 Td (Documento de prueba pagina ${p + 1} contrato) Tj ET"
      addObj(pageId, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents $contentId 0 R >>")
      addObj(contentId, "<< /Length ${stream.length} >>\nstream\n$stream\nendstream")
    }
    val xref = out.size()
    writeStr("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { off -> writeStr(String.format("%010d 00000 n \n", off)) }
    writeStr("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
    FileOutputStream(target).use { it.write(out.toByteArray()) }
  }
}
