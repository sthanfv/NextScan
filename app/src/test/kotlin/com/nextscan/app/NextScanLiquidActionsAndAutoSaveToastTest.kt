package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.ScannedPageShareHelper
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.components.AUTOSAVE_TOAST_DURATION_MS
import com.nextscan.app.ui.components.AutoSaveSavedToastHost
import com.nextscan.app.ui.components.AutoSaveUiState
import com.nextscan.app.ui.components.ScannedPagePreviewDialog
import com.nextscan.app.ui.components.ScannedPageQuickActionsSheet
import com.nextscan.app.ui.theme.NextScanGlassPalette
import com.nextscan.app.ui.theme.NextScanTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de regresión para:
 * 1. Opacidad, desenfoque e identidad referencial de los tokens refinados **Material 3 + Liquid Glass**.
 * 2. Seguridad (confinamiento, eliminación EXIF, PDF válido y atomicidad) y UI del menú contextual rápido.
 * 3. Ciclo de vida accesible del aviso efímero `AutoSaveSavedToastHost` (`Saving → Saved`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi")
class NextScanLiquidActionsAndAutoSaveToastTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun writeSampleJpegWithExif(context: Context, name: String): File {
    val file = File(context.cacheDir, name)
    val bmp = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.rgb(245, 245, 240))
    FileOutputStream(file).use { out ->
      bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
    }
    bmp.recycle()
    val exif = ExifInterface(file.absolutePath)
    exif.setAttribute(ExifInterface.TAG_MAKE, "TestCameraBrand")
    exif.setAttribute(ExifInterface.TAG_MODEL, "SecretModel99")
    exif.setLatLong(19.4326, -99.1332)
    exif.saveAttributes()
    return file
  }

  @Test
  fun liquidGlassRefinadoCumpleBlurWcagYIdentidadEspecular() {
    assertEquals(28.dp, NextScanGlassPalette.BLUR_RADIUS_REAL)
    assertEquals(32.dp, NextScanGlassPalette.BLUR_RADIUS_WINDOWS_LIQUID)
    assertTrue(NextScanGlassPalette.NOISE_FACTOR_REAL in 0.03f..0.05f)

    listOf(true, false).forEach { isDark ->
      listOf(true, false).forEach { isWin ->
        assertSame(
          NextScanGlassPalette.specularEdgeBrush(isDark, isWin),
          NextScanGlassPalette.specularEdgeBrush(isDark, isWin),
        )
      }
    }

    val classicDarkBg = NextScanGlassPalette.compositeOver(NextScanGlassPalette.DARK_TINT_REAL, Color.White)
    val classicLightBg = NextScanGlassPalette.compositeOver(NextScanGlassPalette.LIGHT_TINT_REAL, Color.Black)
    val winDarkBg = NextScanGlassPalette.compositeOver(NextScanGlassPalette.windowsLiquidTint(true), Color.White)
    val winLightBg = NextScanGlassPalette.compositeOver(NextScanGlassPalette.windowsLiquidTint(false), Color.Black)

    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_PRIMARY, classicDarkBg) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_SECONDARY, classicDarkBg) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_PRIMARY, classicLightBg) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_SECONDARY, classicLightBg) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_PRIMARY, winDarkBg) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_SECONDARY, winDarkBg) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_PRIMARY, winLightBg) >= 4.5)
    assertTrue(NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_SECONDARY, winLightBg) >= 4.5)
  }

  @Test
  fun shareHelperBloqueaRutasExternasLimpiaExifYGeneraPdfValido() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val outsideFile = File.createTempFile("outside_ns_", ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    try {
      var threwSecurity = false
      try {
        ScannedPageShareHelper.readValidatedPageBytes(context, outsideFile.absolutePath)
      } catch (_: SecurityException) {
        threwSecurity = true
      }
      assertTrue("Debe rechazar rutas fuera del sandbox", threwSecurity)
    } finally {
      outsideFile.delete()
    }

    val sample = writeSampleJpegWithExif(context, "hoja_exif_test.jpg")
    val stagedCopy = File(context.cacheDir, "shared_docs")
    try {
      val beforeExif = ExifInterface(sample.absolutePath)
      assertEquals("TestCameraBrand", beforeExif.getAttribute(ExifInterface.TAG_MAKE))

      val raw = ScannedPageShareHelper.readValidatedPageBytes(context, sample.absolutePath)
      val cleanJpg = ScannedPageShareHelper.encodeCleanImageBytes(raw, asPng = false)
      val cleanFile = File(context.cacheDir, "hoja_limpia_test.jpg").apply { writeBytes(cleanJpg) }
      try {
        val afterExif = ExifInterface(cleanFile.absolutePath)
        assertNull("Debe eliminar TAG_MAKE", afterExif.getAttribute(ExifInterface.TAG_MAKE))
        assertNull("Debe eliminar TAG_MODEL", afterExif.getAttribute(ExifInterface.TAG_MODEL))
        assertNull("Debe eliminar latitud GPS", afterExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
      } finally {
        cleanFile.delete()
      }

      val pdfBytes = ScannedPageShareHelper.buildSinglePagePdfBytes(raw)
      assertTrue(
        "El PDF generado debe superar DocumentSecurityValidator",
        DocumentSecurityValidator.validatePdfBytes(pdfBytes).isSuccess,
      )

      val staged = ScannedPageShareHelper.stageBytesInSharedDir(context, pdfBytes, "../hoja/maliciosa", "pdf")
      assertTrue(
        "La copia temporal debe quedar confinada en shared_docs/",
        staged.canonicalPath.startsWith(stagedCopy.canonicalPath + File.separator),
      )
      assertTrue("El archivo temporal debe existir y tener contenido", staged.isFile && staged.length() > 100L)
      staged.delete()
    } finally {
      sample.delete()
    }
  }

  @Test
  fun menuContextualCumpleObjetivosTactilesYGuardiaAntiDobleClic() {
    var sharePdfClicks = 0
    var shareImgClicks = 0
    var exportJpgClicks = 0
    var exportPngClicks = 0
    var printClicks = 0
    var rotateClicks = 0
    var cropClicks = 0
    var retakeClicks = 0
    var inFlight by mutableStateOf(false)

    composeRule.setContent {
      NextScanTheme(darkTheme = true, dynamicColor = false) {
        ScannedPageQuickActionsSheet(
          pageNumber1Based = 2,
          actionInFlight = inFlight,
          onDismiss = {},
          onShareSafePdf = { sharePdfClicks += 1 },
          onShareCleanImage = { shareImgClicks += 1 },
          onExportGalleryJpg = { exportJpgClicks += 1 },
          onExportGalleryPng = { exportPngClicks += 1 },
          onPrintPage = { printClicks += 1 },
          onRotate90 = { rotateClicks += 1 },
          onOpenCrop = { cropClicks += 1 },
          onRetakePage = { retakeClicks += 1 },
        )
      }
    }

    composeRule.onNodeWithTag("badge_privacidad_hoja").assertIsDisplayed()
    val tags =
      listOf(
        "btn_quick_share_pdf",
        "btn_quick_share_image",
        "btn_quick_export_jpg",
        "btn_quick_export_png",
        "btn_quick_print_page",
        "btn_quick_rotate_90",
        "btn_quick_crop",
        "btn_quick_retake",
      )
    composeRule.waitForIdle()
    tags.forEach { tag ->
      val bounds = composeRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
      val heightDp = bounds.bottom - bounds.top
      assertTrue("Objetivo táctil < 48 dp en $tag ($heightDp)", heightDp >= 48.dp)
      composeRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    }
    composeRule.waitForIdle()
    assertEquals(1, sharePdfClicks)
    assertEquals(1, shareImgClicks)
    assertEquals(1, exportJpgClicks)
    assertEquals(1, exportPngClicks)
    assertEquals(1, printClicks)
    assertEquals(1, rotateClicks)
    assertEquals(1, cropClicks)
    assertEquals(1, retakeClicks)

    inFlight = true
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("btn_quick_share_pdf").assertIsNotEnabled()
    composeRule.onNodeWithTag("btn_quick_share_pdf").performSemanticsAction(SemanticsActions.OnClick)
    assertEquals("No debe disparar acciones mientras otra está en curso", 1, sharePdfClicks)
  }

  @Test
  fun previewDialogAbreMenuContextualYMantieneAccionesTactiles() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val imgFile = writeSampleJpegWithExif(context, "preview_hoja_test.jpg")
    val profile =
      DevicePerformanceProfile(
        isLowRamTier = false,
        recommendedMaxScanSidePx = 2200,
        recommendedJpegQuality = 85,
        enableGpuGlassEffect = true,
      )
    val loader = PdfThumbnailLoader(ProcessingScheduler(profile))
    val item =
      ScannedPageItem(
        id = "p1",
        rawImagePath = imgFile.absolutePath,
        processedJpegPath = imgFile.absolutePath,
        quad = DocumentQuadModel(),
        filterMode = ScanFilterMode.DOCUMENTO_COLOR,
      )
    try {
      composeRule.setContent {
        NextScanTheme(darkTheme = false, dynamicColor = false) {
          ScannedPagePreviewDialog(
            page = item,
            pageNumber1Based = 1,
            thumbnailLoader = loader,
            isBusy = false,
            onDismiss = {},
            onChangeFilter = {},
            onApplyQuad = {},
          )
        }
      }

      listOf("btn_acciones_rapidas_hoja", "btn_preview_rotar_90", "btn_preview_retomar", "btn_abrir_recorte_4_esquinas")
        .forEach { tag ->
          val bounds = composeRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
          assertTrue("Objetivo táctil < 48 dp en $tag", bounds.bottom - bounds.top >= 48.dp)
        }
      composeRule.onNodeWithTag("btn_acciones_rapidas_hoja").performClick()
      composeRule.onNodeWithTag("sheet_acciones_rapidas_hoja").assertIsDisplayed()
      composeRule.onNodeWithTag("badge_privacidad_hoja").assertIsDisplayed()
    } finally {
      loader.clearCache()
      imgFile.delete()
    }
  }

  @Test
  fun autoSaveToastSoloApareceTrasSavingASavedYSeOcultaSolo() {
    composeRule.mainClock.autoAdvance = false
    var state by mutableStateOf<AutoSaveUiState>(AutoSaveUiState.Saved(1_700_000_000_000L, 1))

    composeRule.setContent {
      NextScanTheme(darkTheme = true, dynamicColor = false) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          AutoSaveSavedToastHost(state = state)
        }
      }
    }
    composeRule.mainClock.advanceTimeBy(300L)
    composeRule.waitForIdle()
    assertTrue(
      "No debe mostrar aviso al restaurar directamente en Saved",
      composeRule.onAllNodesWithTag("toast_autoguardado_guardado").fetchSemanticsNodes().isEmpty(),
    )

    composeRule.runOnUiThread {
      state = AutoSaveUiState.Saving(2)
      Snapshot.sendApplyNotifications()
    }
    composeRule.mainClock.advanceTimeBy(100L)
    composeRule.waitForIdle()
    composeRule.runOnUiThread {
      state = AutoSaveUiState.Saved(1_700_000_003_000L, 2)
      Snapshot.sendApplyNotifications()
    }
    composeRule.mainClock.advanceTimeBy(450L)
    composeRule.waitForIdle()
    val toastNodes = composeRule.onAllNodesWithTag("toast_autoguardado_guardado", useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue("El aviso debe aparecer tras Saving → Saved (nodos=${toastNodes.size})", toastNodes.isNotEmpty())
    val toastBounds = toastNodes.first().boundsInRoot
    assertTrue("El aviso debe tener dimensiones visibles ($toastBounds)", toastBounds.width > 0f && toastBounds.height > 0f)
    composeRule.onNodeWithTag("toast_autoguardado_guardado").assertIsDisplayed()

    composeRule.mainClock.advanceTimeBy(AUTOSAVE_TOAST_DURATION_MS + 400L)
    composeRule.waitForIdle()
    assertTrue(
      "El aviso debe ocultarse automáticamente tras su duración",
      composeRule.onAllNodesWithTag("toast_autoguardado_guardado").fetchSemanticsNodes().isEmpty(),
    )
  }
}
