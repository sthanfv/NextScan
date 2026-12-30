package com.nextscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.pdf.LocalPdfVectorWriter
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.domain.model.QuickStampPreset
import com.nextscan.app.ui.components.ComposerGuidePreferences
import com.nextscan.app.ui.components.DirectPageStudioDialog
import com.nextscan.app.ui.components.MultiPageComposerHistory
import com.nextscan.app.ui.components.applyTwoFingerTransformToLayer
import com.nextscan.app.ui.components.deleteLayersGroup
import com.nextscan.app.ui.components.duplicateLayersGroup
import com.nextscan.app.ui.components.moveLayersGroupNorm
import com.nextscan.app.ui.components.supportsTwoFingerTransform
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.provideNextScanStrings
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite real del **Bloque C: Editor de hojas nivel profesional**:
 * - Girar/escalar con 2 dedos en imágenes, sellos y firmas + matriz de rotación `cm` válida en PDF.
 * - Selección múltiple de capas (mover en grupo, duplicar grupo, borrar preservando parches).
 * - Deshacer/rehacer unificado entre páginas (`MultiPageComposerHistory`).
 * - Guía rápida opcional de 3 pasos (no bloqueante, persistente y bilingüe ES/EN en `360 dp`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class NextScanProEditorBlockCTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun makePngBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(Color.argb(255, 20, 90, 210))
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
  }

  @Test
  fun rotacionYEscalaDosDedosSeAplicanEnCapasYSeEscribenValidamenteEnPdf() {
    val png = makePngBytes()
    val img = PageComposerLayer.ImageBox(id = "img1", xNorm = 0.2f, yNorm = 0.2f, widthNorm = 0.3f, heightNorm = 0.2f, imageBytes = png)
    val sig = PageComposerLayer.SignatureBox(id = "sig1", xNorm = 0.5f, yNorm = 0.7f, widthNorm = 0.25f, heightNorm = 0.1f, signaturePng = png)
    val stamp =
      PageComposerLayer.StampBox(
        id = "st1",
        label = QuickStampPreset.APROBADO.labelEs,
        colorRgb = QuickStampPreset.APROBADO.defaultRgb,
        tilted = true,
      )
    val txt = PageComposerLayer.TextBox(id = "t1", text = "Texto fijo")

    assertTrue(supportsTwoFingerTransform(img))
    assertTrue(supportsTwoFingerTransform(sig))
    assertTrue(supportsTwoFingerTransform(stamp))
    assertFalse(supportsTwoFingerTransform(txt))

    val rotatedImg = applyTwoFingerTransformToLayer(img, zoomFactor = 1.25f, deltaAngleDeg = 35f) as PageComposerLayer.ImageBox
    assertEquals(35f, rotatedImg.rotationDeg, 0.01f)
    assertTrue(rotatedImg.widthNorm > img.widthNorm)

    val rotatedSig = applyTwoFingerTransformToLayer(sig, zoomFactor = 0.8f, deltaAngleDeg = -20f) as PageComposerLayer.SignatureBox
    assertEquals(-20f, rotatedSig.rotationDeg, 0.01f)
    assertTrue(rotatedSig.widthNorm < sig.widthNorm)

    val rotatedStamp = applyTwoFingerTransformToLayer(stamp, zoomFactor = 1.1f, deltaAngleDeg = 22f) as PageComposerLayer.StampBox
    assertEquals(10f, rotatedStamp.rotationDeg, 0.05f) // -12° clásico + 22° = +10°

    // El texto no cambia al aplicar el gesto de 2 dedos
    assertEquals(txt, applyTwoFingerTransformToLayer(txt, zoomFactor = 1.5f, deltaAngleDeg = 45f))

    // Validación real de generación PDF con capas rotadas usando el escritor vectorial puro Kotlin
    val pdfBytes =
      LocalPdfVectorWriter.assemblePages(
        listOf(LocalPdfVectorWriter.VectorPageSpec(layers = listOf(rotatedImg, rotatedSig, rotatedStamp))),
      )
    assertTrue("PDF con capas rotadas debe pasar seguridad", DocumentSecurityValidator.validatePdfBytes(pdfBytes).isSuccess)
    val engine = AndroidLocalFallbackEngine(context().cacheDir)
    val baseBlank = engine.buildBlankPdf(PdfPageFormat.A4.widthPt, PdfPageFormat.A4.heightPt, 1).getOrThrow()
    val composed = engine.composePageLayersOnPdf(baseBlank, PageCompositionBatch(1, listOf(rotatedImg, rotatedSig, rotatedStamp))).getOrThrow()
    assertTrue("PDF compuesto con rotación debe ser válido", DocumentSecurityValidator.validatePdfBytes(composed).isSuccess)
  }

  @Test
  fun seleccionMultipleDeCapasPermiteMoverDuplicarYBorrarPreservandoParcheOrigen() {
    val t1 = PageComposerLayer.TextBox(id = "t1", xNorm = 0.1f, yNorm = 0.1f, widthNorm = 0.3f, heightNorm = 0.08f, text = "Uno")
    val t2 =
      PageComposerLayer.TextBox(
        id = "t2", xNorm = 0.2f, yNorm = 0.3f, widthNorm = 0.4f, heightNorm = 0.08f, text = "Dos",
        originBounds = com.nextscan.app.domain.model.PdfOriginRect(0.2f, 0.3f, 0.4f, 0.08f),
      )
    val moved = moveLayersGroupNorm(listOf(t1, t2), setOf("t1", "t2"), 0.05f, 0.04f)
    assertEquals(0.15f, moved[0].xNorm, 0.001f)
    assertEquals(0.25f, moved[1].xNorm, 0.001f)

    val (withDupes, copyIds) = duplicateLayersGroup(moved, setOf("t1", "t2"))
    assertEquals(4, withDupes.size)
    assertEquals(2, copyIds.size)

    val afterDelete = deleteLayersGroup(withDupes, setOf("t1", "t2"), 0xFFFFFF)
    // t1 se borra; t2 deja su parche silencioso isErasePatch=true; las 2 copias sobreviven
    assertEquals(3, afterDelete.size)
    assertTrue(afterDelete.any { it is PageComposerLayer.TextBox && it.isErasePatch })
  }

  @Test
  fun historialDeshacerYRehacerSaltaEntrePaginasYConservaCadaHoja() {
    var hist = MultiPageComposerHistory(currentPage = 1)
    val l1 = PageComposerLayer.TextBox(id = "p1", text = "Hoja 1")
    val l2 = PageComposerLayer.TextBox(id = "p2", text = "Hoja 2")

    hist = hist.commitPageLayers(1, listOf(l1), recordHistory = true)
    hist = hist.switchPage(2)
    hist = hist.commitPageLayers(2, listOf(l2), recordHistory = true)
    assertEquals(2, hist.currentPage)
    assertEquals(listOf(l1), hist.layersFor(1))
    assertEquals(listOf(l2), hist.layersFor(2))

    // Deshacer 1: quita capa en hoja 2
    val u1 = hist.undo()
    assertNotNull(u1)
    assertEquals(2, u1!!.currentPage)
    assertTrue(u1.layersFor(2).isEmpty())
    assertEquals(listOf(l1), u1.layersFor(1))

    // Deshacer 2: salta automáticamente a la página 1 y revierte la capa de hoja 1
    val u2 = u1.undo()
    assertNotNull(u2)
    assertEquals(1, u2!!.currentPage)
    assertTrue(u2.layersFor(1).isEmpty())

    // Rehacer 1 y 2: vuelve a avanzar a hoja 1 y luego a hoja 2 restaurando todo
    val r1 = u2.redo()!!
    assertEquals(1, r1.currentPage)
    assertEquals(listOf(l1), r1.layersFor(1))

    val r2 = r1.redo()!!
    assertEquals(2, r2.currentPage)
    assertEquals(listOf(l2), r2.layersFor(2))
  }

  @Test
  fun guiaRapidaDeTresPasosEsNoBloqueantePersistenteYBilingueEn360dp() {
    val ctx = context()
    ComposerGuidePreferences.setDismissed(ctx, false)
    val engine = AndroidLocalFallbackEngine(ctx.cacheDir)
    val pdfFile = File(ctx.cacheDir, "block_c_test.pdf").apply {
      writeBytes(engine.buildBlankPdf(PdfPageFormat.A4.widthPt, PdfPageFormat.A4.heightPt, 2).getOrThrow())
    }
    val doc = PdfDocumentEntry("block_c_test.pdf", "Demo", pdfFile.absolutePath, 2, pdfFile.length(), System.currentTimeMillis())
    val fontCatalog = PdfFontCatalogManager(ctx)
    val fontGateway = SecureGoogleFontGateway(fontCatalog)

    composeRule.setContent {
      NextScanTheme {
        CompositionLocalProvider(LocalNextScanStrings provides provideNextScanStrings(AppLanguageOption.ENGLISH)) {
          DirectPageStudioDialog(
            document = doc,
            initialPage1Based = 1,
            thumbnailLoader = PdfThumbnailLoader(),
            fontCatalog = fontCatalog,
            fontGateway = fontGateway,
            isNewBlankDocument = true,
            onDismiss = {},
            onConfirm = {},
          )
        }
      }
    }

    // Banner no bloqueante visible + botón ? disponible + sin modal automático
    composeRule.onNodeWithTag("banner_guia_rapida").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_composer_guia").assertIsDisplayed()
    composeRule.onNodeWithTag("dialog_guia_rapida").assertDoesNotExist()

    // Abrir guía y recorrer los 3 pasos en inglés
    composeRule.onNodeWithTag("btn_abrir_guia_rapida").performClick()
    composeRule.onNodeWithText("1/3 · Tap and edit").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_guia_siguiente").performClick()
    composeRule.onNodeWithText("2/3 · Rotate & scale with 2 fingers").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_guia_siguiente").performClick()
    composeRule.onNodeWithText("3/3 · Cross-page undo").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_guia_siguiente").performClick()

    composeRule.onNodeWithTag("dialog_guia_rapida").assertDoesNotExist()
    assertTrue("La guía debe quedar marcada como completada", ComposerGuidePreferences.isDismissed(ctx))
  }
}
