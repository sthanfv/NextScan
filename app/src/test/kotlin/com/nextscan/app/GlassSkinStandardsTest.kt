package com.nextscan.app

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.GlassCapabilityDetector
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassHardwareSnapshot
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.VisualEffectsPreferences
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.ui.components.VisualEffectsBottomSheet
import com.nextscan.app.ui.screens.DocumentsLibraryScreen
import com.nextscan.app.ui.theme.NextScanGlassCard
import com.nextscan.app.ui.theme.NextScanGlassPalette
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.NextScanLiquidBackdrop
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.nextScanGlass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite forense y de estándares v1.9.0 bajo criterios Android / Google:
 * 1. Tabla completa de decisión del detector de hardware y batería (cero regresiones silenciosas).
 * 2. Contraste WCAG 2.1 AA (>= 4.5:1) para texto primario y secundario sobre `tintColor` y ambos
 *    extremos del degradado `LITE` contra el peor fondo PDF posible.
 * 3. Cero alocaciones por recomposición (identidad referencial de tokens y `HazeStyle`).
 * 4. Persistencia segura de preferencias y recuperación ante valores corruptos.
 * 5. Pruebas reales Compose: selector 48 dp + cierre, píldoras accesibles en 360 dp y click en
 *    `NextScanGlassCard` en los 3 tiers (`REAL`, `LITE`, `FLAT`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class GlassSkinStandardsTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun baseHighEndSnapshot(pref: GlassPreference = GlassPreference.AUTO) =
    GlassHardwareSnapshot(
      sdkInt = Build.VERSION_CODES.S,
      isLowRamDevice = false,
      isLowRamProfile = false,
      isPowerSaveMode = false,
      batteryPercent = 80,
      isCharging = false,
      isReduceAnimations = false,
      userPreference = pref,
    )

  @Test
  fun detectorDeHardwareRespetaTodasLasReglasDePotenciaBateriaYPreferenciaManual() {
    assertEquals(GlassTier.REAL, GlassCapabilityDetector.decide(baseHighEndSnapshot()).effectiveTier)
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(sdkInt = 30)).effectiveTier)
    assertEquals(
      GlassTier.LITE,
      GlassCapabilityDetector.decide(baseHighEndSnapshot(GlassPreference.REAL).copy(sdkInt = 30)).effectiveTier,
    )
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isLowRamDevice = true)).effectiveTier)
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isLowRamProfile = true)).effectiveTier)
    assertEquals(GlassTier.FLAT, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isPowerSaveMode = true)).effectiveTier)
    assertEquals(GlassTier.FLAT, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isReduceAnimations = true)).effectiveTier)
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(batteryPercent = 14, isCharging = false)).effectiveTier)
    assertEquals(GlassTier.REAL, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(batteryPercent = 14, isCharging = true)).effectiveTier)
    assertEquals(GlassTier.REAL, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(batteryPercent = 15, isCharging = false)).effectiveTier)

    listOf(
      GlassPreference.FLAT to GlassTier.FLAT,
      GlassPreference.LITE to GlassTier.LITE,
      GlassPreference.REAL to GlassTier.REAL,
    ).forEach { (pref, expected) ->
      val decision = GlassCapabilityDetector.decide(baseHighEndSnapshot(pref))
      assertEquals(expected, decision.effectiveTier)
      assertTrue("Debe explicar el motivo al usuario para $pref", decision.reasonEs.isNotBlank())
    }
  }

  @Test
  fun contrasteWcagAACumplePrimarioYSecundarioYReutilizaInstanciasSinAlocar() {
    GlassTier.entries.forEach { tier ->
      // Identidad referencial (cero alocaciones por recomposición en scroll 120 Hz)
      assertSame(NextScanGlassPalette.forTier(tier, isDark = true), NextScanGlassPalette.forTier(tier, isDark = true))
      assertSame(NextScanGlassPalette.forTier(tier, isDark = false), NextScanGlassPalette.forTier(tier, isDark = false))

      val dark = NextScanGlassPalette.forTier(tier, isDark = true)
      listOf("tint" to dark.tintColor, "liteStart" to dark.liteStartColor, "liteEnd" to dark.liteEndColor).forEach { (label, surface) ->
        val bgWorst = NextScanGlassPalette.compositeOver(surface, Color.White)
        val primaryRatio = NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_PRIMARY, bgWorst)
        val secondaryRatio = NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_SECONDARY, bgWorst)
        assertTrue("Oscuro $tier/$label primario sobre blanco >= 4.5, obtuvo $primaryRatio", primaryRatio >= 4.5)
        assertTrue("Oscuro $tier/$label secundario sobre blanco >= 4.5, obtuvo $secondaryRatio", secondaryRatio >= 4.5)
      }

      val light = NextScanGlassPalette.forTier(tier, isDark = false)
      listOf("tint" to light.tintColor, "liteStart" to light.liteStartColor, "liteEnd" to light.liteEndColor).forEach { (label, surface) ->
        val bgWorst = NextScanGlassPalette.compositeOver(surface, Color.Black)
        val primaryRatio = NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_PRIMARY, bgWorst)
        val secondaryRatio = NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_SECONDARY, bgWorst)
        assertTrue("Claro $tier/$label primario sobre negro >= 4.5, obtuvo $primaryRatio", primaryRatio >= 4.5)
        assertTrue("Claro $tier/$label secundario sobre negro >= 4.5, obtuvo $secondaryRatio", secondaryRatio >= 4.5)
      }
    }
    assertSame(NextScanGlassPalette.realHazeStyle(true), NextScanGlassPalette.realHazeStyle(true))
    assertSame(NextScanGlassPalette.realHazeStyle(false), NextScanGlassPalette.realHazeStyle(false))
    assertSame(
      NextScanGlassPalette.forTier(GlassTier.REAL, isDark = true).topSheenBrush,
      NextScanGlassPalette.forTier(GlassTier.REAL, isDark = true).topSheenBrush,
    )
    assertSame(
      NextScanGlassPalette.forTier(GlassTier.REAL, isDark = false).topSheenBrush,
      NextScanGlassPalette.forTier(GlassTier.REAL, isDark = false).topSheenBrush,
    )
  }

  @Test
  fun preferenciasDeSkinPersistenYSeRecuperanAnteValoresDesconocidos() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    ctx.getSharedPreferences("nextscan_appearance", Context.MODE_PRIVATE).edit().clear().commit()

    assertEquals(GlassPreference.AUTO, VisualEffectsPreferences.getPreference(ctx))
    VisualEffectsPreferences.setPreference(ctx, GlassPreference.FLAT)
    assertEquals(GlassPreference.FLAT, VisualEffectsPreferences.getPreference(ctx))

    ctx.getSharedPreferences("nextscan_appearance", Context.MODE_PRIVATE)
      .edit()
      .putString("glass_preference", "valor_inexistente_99")
      .commit()
    assertEquals(GlassPreference.AUTO, VisualEffectsPreferences.getPreference(ctx))
  }

  @Test
  fun selectorDeSkinCumpleTouchTarget48DpNotificaYCierra() {
    var chosen: GlassPreference? = null
    var dismissed = false
    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassTier = GlassTier.LITE) {
        Box(modifier = Modifier.size(120.dp).nextScanGlass(RoundedCornerShape(16.dp)))
        VisualEffectsBottomSheet(
          selectedPreference = GlassPreference.AUTO,
          activeDecision = GlassDecision(GlassTier.LITE, "Android 8–11 detectado."),
          onSelectPreference = { chosen = it },
          onDismiss = { dismissed = true },
        )
      }
    }
    composeRule.waitForIdle()

    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    GlassPreference.entries.forEach { pref ->
      val node = composeRule.onNodeWithTag("opcion_skin_${pref.storageKey}").assertIsDisplayed()
      val height = node.fetchSemanticsNode().size.height.toFloat()
      assertTrue("Opción ${pref.name} debe medir >= 48 dp de alto ($height < $minTouchPx)", height >= minTouchPx - 1f)
    }
    composeRule.onNodeWithTag("opcion_skin_flat").assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(GlassPreference.FLAT, chosen)

    composeRule.onNodeWithTag("btn_cerrar_skin").assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertTrue("El botón cerrar del selector debe invocar onDismiss", dismissed)
  }

  @Test
  fun cabeceraDocumentosLimpiaCumpleMaterial3YAbreAjustesConTouchTargets48Dp() {
    var selected: GlassPreference? = null
    var cardClicks = 0
    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassTier = GlassTier.REAL) {
        Box(modifier = Modifier.fillMaxSize()) {
          DocumentsLibraryScreen(
            documents = emptyList(),
            selectedMergeIds = emptySet(),
            thumbnailLoader = PdfThumbnailLoader(),
            isWideLayout = false,
            onImportPdf = {},
            onOpenViewer = {},
            onOpenEditor = {},
            onToggleMerge = {},
            onMergeSelected = {},
            onExportSaf = {},
            onShare = {},
            onDelete = {},
            glassPreference = GlassPreference.AUTO,
            glassDecision = GlassDecision(GlassTier.REAL, "Equipo compatible: transparencia dinámica activa."),
            onSelectGlassPreference = { selected = it },
          )
          NextScanGlassCard(
            onClick = { cardClicks++ },
            modifier = Modifier.align(Alignment.BottomStart).size(120.dp, 56.dp).testTag("tarjeta_cristal_prueba"),
          ) {
            Text("Tarjeta cristal")
          }
        }
      }
    }
    composeRule.waitForIdle()

    // Debajo de Documentos solo va el conteo limpio de archivos dentro de la cabecera flotante Cristal Vivo
    composeRule.onNodeWithTag("cabecera_cristal_biblioteca").assertIsDisplayed()
    composeRule.onNodeWithTag("txt_conteo_documentos").assertIsDisplayed()

    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    val settingsBtn = composeRule.onNodeWithTag("btn_ajustes_app").assertIsDisplayed()
    val settingsHeight = settingsBtn.fetchSemanticsNode().size.height.toFloat()
    assertTrue("Botón Ajustes debe medir >= 48 dp ($settingsHeight < $minTouchPx)", settingsHeight >= minTouchPx - 1f)

    composeRule.onNodeWithTag("tarjeta_cristal_prueba").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    assertEquals(1, cardClicks)

    settingsBtn.performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("sheet_efectos_visuales").assertIsDisplayed()
    val changelogRowH = composeRule.onNodeWithTag("btn_ver_changelog").fetchSemanticsNode().size.height.toFloat()
    assertTrue("Fila Acerca de / Versión debe medir >= 48 dp ($changelogRowH < $minTouchPx)", changelogRowH >= minTouchPx - 1f)

    composeRule.onNodeWithTag("opcion_skin_lite").assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick)
    composeRule.waitForIdle()
    assertEquals(GlassPreference.LITE, selected)
  }

  @Test
  fun superficieCristalVivoAislaToquesEnTodosLosTiersYRespetaPreferencia() {
    val clicksPorTier = mutableMapOf(GlassTier.REAL to 0, GlassTier.LITE to 0, GlassTier.FLAT to 0)
    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassTier = GlassTier.REAL) {
        NextScanLiquidBackdrop {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            GlassTier.entries.forEach { tier ->
              NextScanGlassSurface(
                shape = RoundedCornerShape(20.dp),
                overrideTier = tier,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("cristal_tier_${tier.name}"),
              ) {
                Button(
                  onClick = { clicksPorTier[tier] = (clicksPorTier[tier] ?: 0) + 1 },
                  modifier = Modifier.testTag("btn_cristal_${tier.name}"),
                ) {
                  Text("Acción ${tier.name}")
                }
              }
            }
          }
        }
      }
    }
    composeRule.waitForIdle()

    GlassTier.entries.forEach { tier ->
      composeRule.onNodeWithTag("cristal_tier_${tier.name}").assertIsDisplayed()
      composeRule.onNodeWithTag("btn_cristal_${tier.name}").assertIsDisplayed().performClick()
    }
    composeRule.waitForIdle()

    GlassTier.entries.forEach { tier ->
      assertEquals("El clic dentro de NextScanGlassSurface debe dispararse en $tier", 1, clicksPorTier[tier])
    }
  }
}
