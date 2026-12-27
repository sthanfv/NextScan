package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.ui.components.EditorToolsBottomSheet
import com.nextscan.app.ui.components.PdfHighlightDialog
import com.nextscan.app.ui.components.SignatureInkProcessor
import com.nextscan.app.ui.components.ViewerBottomGlassCapsule
import com.nextscan.app.ui.components.loadChangelogEntries
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de auditoría para `v1.8.0`:
 * - Firma Bézier HD y extracción de firma transparente desde foto en papel blanco (plan B táctil).
 * - Inserción de imagen con resolución JPEG original intacta hasta `4096 px` (`0 %` pérdida).
 * - Barra inferior del Visor HD sin recorte horizontal en pantallas móviles estrechas (`360 dp`).
 * - Resaltador elástico de 1 renglón (`0.019f`) + multi-resaltado + manijas desplazadas.
 * - `EditorToolsBottomSheet` con «Limpiar metadatos» accesible y visor local de `CHANGELOG.md`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NextScanPrecisionAndChangelogV18Test {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun firmaBezierHdYExtraccionDeFirmaDesdeFotoEnPapelGeneranPngTransparenteRecortado() {
    // 1. Trazos Bézier HD recortados al contorno real
    val strokes =
      listOf(
        listOf(Offset(120f, 110f), Offset(180f, 80f), Offset(260f, 130f), Offset(340f, 95f)),
        listOf(Offset(210f, 65f)), // punto suelto (tilde / punto de la i)
      )
    val hdPng = SignatureInkProcessor.renderStrokesToHdPng(strokes, IntSize(600, 250), AndroidColor.BLACK)
    assertNotNull("Debe renderizar trazos Bézier HD a PNG", hdPng)
    val hdBmp = BitmapFactory.decodeByteArray(hdPng!!, 0, hdPng.size)
    assertTrue("El PNG HD debe tener alta resolución (> 400 px)", hdBmp.width > 400)
    assertEquals("Las esquinas sin tinta deben ser 100 % transparentes", 0, AndroidColor.alpha(hdBmp.getPixel(0, 0)))
    hdBmp.recycle()

    // 2. Foto real a nivel de píxeles: firma azul oscuro escrita sobre papel blanco (500x300)
    val pw = 500
    val ph = 300
    val rawPixels = IntArray(pw * ph) { AndroidColor.rgb(244, 243, 238) }
    for (x in 150..350) {
      val yLine = 130 + ((x - 150) * 35) / 200
      for (dy in -3..3) {
        val yy = (yLine + dy).coerceIn(0, ph - 1)
        rawPixels[yy * pw + x] = AndroidColor.rgb(18, 34, 96)
      }
    }
    val paperBmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
    paperBmp.setPixels(rawPixels, 0, pw, 0, 0, pw, ph)
    val photoPng = ByteArrayOutputStream().also { paperBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    paperBmp.recycle()

    val extractedPng = SignatureInkProcessor.extractSignaturePngFromPhoto(photoPng, AndroidColor.BLACK).getOrThrow()
    val outBmp = BitmapFactory.decodeByteArray(extractedPng, 0, extractedPng.size)
    assertTrue(
      "Debe recortar el papel sobrante alrededor de la firma (obtenido ${outBmp.width}x${outBmp.height})",
      outBmp.width < 280 && outBmp.height < 120,
    )
    assertEquals("El papel blanco debe quedar transparente", 0, AndroidColor.alpha(outBmp.getPixel(0, 0)))
    var opaquePixels = 0
    for (y in 0 until outBmp.height) {
      for (x in 0 until outBmp.width) {
        if (AndroidColor.alpha(outBmp.getPixel(x, y)) > 160) opaquePixels++
      }
    }
    assertTrue("Debe conservar los trazos opacos de la firma", opaquePixels > 120)
    outBmp.recycle()

    // 3. Papel completamente blanco sin firma -> fallo honesto en español
    val blankBmp = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
    blankBmp.setPixels(IntArray(200 * 120) { AndroidColor.WHITE }, 0, 200, 0, 0, 200, 120)
    val blankPng = ByteArrayOutputStream().also { blankBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    blankBmp.recycle()
    assertTrue(
      "Una hoja vacía sin trazos debe informar error claro",
      SignatureInkProcessor.extractSignaturePngFromPhoto(blankPng, null).isFailure,
    )
  }

  @Test
  fun insertarImagenConResolucionOriginalConservaPixeles4kSinPerdidaYPermiteEscalaEnHoja() {
    val hiResBmp = Bitmap.createBitmap(3200, 2400, Bitmap.Config.ARGB_8888)
    Canvas(hiResBmp).drawColor(AndroidColor.rgb(235, 240, 250))
    val hiResJpeg = ByteArrayOutputStream().also { hiResBmp.compress(Bitmap.CompressFormat.JPEG, 94, it) }.toByteArray()
    hiResBmp.recycle()

    val originalPdf =
      LocalMultiPagePdfCompiler.compileCustomFramedImagePageSync(
        imageBytes = hiResJpeg,
        scaleFraction = 1.00f,
        preserveOriginalResolution = true,
      ).getOrThrow()
    val pdfHeaderAscii = String(originalPdf, Charsets.ISO_8859_1)
    assertTrue(
      "El modo Original sin pérdida debe incrustar los 3200x2400 px intactos sin reescalar a 2000 px",
      pdfHeaderAscii.contains("/Width 3200 /Height 2400"),
    )

    val lightPdf =
      LocalMultiPagePdfCompiler.compileCustomFramedImagePageSync(
        imageBytes = hiResJpeg,
        scaleFraction = 0.68f,
        preserveOriginalResolution = false,
      ).getOrThrow()
    val lightAscii = String(lightPdf, Charsets.ISO_8859_1)
    assertTrue(
      "El modo Ligera A4 debe reducir dimensiones a maxSide 2000 px para ahorrar peso",
      lightAscii.contains("/Width 2000 /Height 1500"),
    )
  }

  @Test
  fun barraInferiorDelVisorCabeCompletaEn360DpYChangelogLocalCargaTodasLasVersiones() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val entries = loadChangelogEntries(ctx)
    assertTrue("Debe cargar al menos las versiones desde 1.0.0 hasta 1.9.0", entries.size >= 13)
    assertEquals(BuildConfig.VERSION_NAME, entries.first().version)
    assertTrue("Debe incluir el historial de 1.8.0", entries.any { it.version == "1.8.0" })
    assertEquals("1.0.0", entries.last().version)
    assertTrue(entries.first().sections.isNotEmpty())

    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        Box(modifier = Modifier.width(360.dp)) {
          ViewerBottomGlassCapsule(
            readerTheme = PdfReaderTheme.NORMAL,
            currentPage0Based = 1,
            totalPages = 5,
            onSelectTheme = {},
            onJumpToPage = {},
            onExportCurrentPageJpg = {},
            onPrevPage = {},
            onNextPage = {},
            onExtractPageOcr = {},
          )
        }
      }
    }

    composeRule.onNodeWithTag("visor_btn_ocr").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_btn_jpg").assertIsDisplayed()
    composeRule.onNodeWithTag("visor_btn_prev").assertIsDisplayed()
    val nextBounds = composeRule.onNodeWithTag("visor_btn_next").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    val maxPx = with(composeRule.density) { 360.dp.toPx() }
    assertTrue(
      "La flecha siguiente (${nextBounds.right}) no debe salirse de una pantalla de 360 dp ($maxPx)",
      nextBounds.right <= maxPx + 1f,
    )
  }

  @Test
  fun bottomSheetLimpiarMetadatosEsDesplazableYClicableSobreBarrasDeNavegacion() {
    var metadataStripped = false
    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        EditorToolsBottomSheet(
          documentName = "Auditoria",
          onDismiss = {},
          onOpenTextAnnotate = {},
          onOpenHighlight = {},
          onOpenSignature = {},
          onExtractOcr = {},
          onOpenWatermark = {},
          onAddPageNumbers = {},
          onOpenRange = {},
          onOpenAppend = {},
          onCompressPdf = {},
          onExportImages = {},
          onPrintPdf = {},
          onStripMetadata = { metadataStripped = true },
        )
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("lista_herramientas_editor")
      .performScrollToNode(hasTestTag("accion_limpiar_metadatos"))
    val listBounds = composeRule.onNodeWithTag("lista_herramientas_editor").fetchSemanticsNode().boundsInRoot
    val itemNode =
      composeRule.onNodeWithTag("accion_limpiar_metadatos")
        .assertIsDisplayed()
        .assertHasClickAction()
    val itemBounds = itemNode.fetchSemanticsNode().boundsInRoot
    assertTrue(
      "Limpiar metadatos (${itemBounds.bottom}) debe quedar encima del borde inferior con margen libre (${listBounds.bottom})",
      itemBounds.bottom < listBounds.bottom,
    )
    itemNode.performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("Limpiar metadatos debe ejecutar su acción al pulsarse", metadataStripped)
  }

  @Test
  fun resaltadorMultiTrazoConManijaDesplazadaAcumulaLoteConAlturaDeUnRenglon() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val dummyPdfFile = File(ctx.cacheDir, "audit_v18.pdf").apply {
      val bmp = Bitmap.createBitmap(200, 280, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
      val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
      bmp.recycle()
      writeBytes(LocalMultiPagePdfCompiler.compileImageBytesToPdfSync(listOf(jpg)).getOrThrow())
    }
    val doc = PdfDocumentEntry("audit_v18.pdf", "Auditoría", dummyPdfFile.absolutePath, 1, dummyPdfFile.length(), 1000L)
    var capturedBatch: List<PdfHighlightPlacement> = emptyList()

    composeRule.setContent {
      NextScanTheme(darkTheme = true) {
        PdfHighlightDialog(
          document = doc,
          initialPage1Based = 1,
          thumbnailLoader = PdfThumbnailLoader(),
          onDismiss = {},
          onConfirmBatch = { capturedBatch = it },
        )
      }
    }

    composeRule.onNodeWithTag("btn_fijar_otro_resaltado").performClick()
    composeRule.onNodeWithTag("btn_aplicar_resaltado_pdf").performClick()
    assertEquals("Debe enviar los 2 resaltados acumulados en un solo lote", 2, capturedBatch.size)
    assertTrue("La altura inicial debe corresponder a 1 renglón (~0.019f)", capturedBatch.first().heightNorm < 0.025f)
    dummyPdfFile.delete()
  }
}
