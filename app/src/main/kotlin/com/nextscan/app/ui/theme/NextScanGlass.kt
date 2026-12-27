package com.nextscan.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.nextscan.app.core.GlassTier
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

/** Nivel visual activo en toda la jerarquía Compose (provisto por `NextScanTheme`). */
val LocalGlassTier = staticCompositionLocalOf { GlassTier.FLAT }

/** Estado Haze opcional del fondo ambiental Mica para tarjetas y buscador de Documentos. */
val LocalBackdropHazeState = staticCompositionLocalOf<HazeState?> { null }

private val DARK_MICA_COLORS = listOf(Color(0xFF0A1128), Color(0xFF10193F), Color(0xFF18113E))
private val LIGHT_MICA_COLORS = listOf(Color(0xFFEAF1FC), Color(0xFFF0ECFB), Color(0xFFE6F4FA))
private val DARK_MICA_BRUSH = Brush.linearGradient(DARK_MICA_COLORS)
private val LIGHT_MICA_BRUSH = Brush.linearGradient(LIGHT_MICA_COLORS)

/**
 * Modificador único del skin Mica / Cristal para NextScan (API verificada de Haze `1.7.3`):
 * - `REAL` + `hazeState != null`: desenfoque GPU nativo con estilo pre-instanciado (cero GC).
 * - `LITE` (o ventanas separadas como `ModalBottomSheet` sin `hazeState`): degradado Mica suave.
 * - `FLAT`: color sólido Material 3 sin transparencias.
 *
 * Permite [forceDark] para lienzos oscuros fijos (Visor HD y Escáner) cuyos textos son blancos
 * incluso cuando el sistema opera en tema claro.
 */
@Composable
fun Modifier.nextScanGlass(
  shape: Shape,
  hazeState: HazeState? = null,
  overrideTier: GlassTier? = null,
  forceDark: Boolean? = null,
): Modifier {
  val tier = overrideTier ?: LocalGlassTier.current
  val isDark = forceDark ?: LocalIsDarkTheme.current
  val tokens = NextScanGlassPalette.forTier(tier, isDark)
  return when {
    tier == GlassTier.REAL && hazeState != null ->
      this
        .clip(shape)
        .hazeEffect(state = hazeState, style = NextScanGlassPalette.realHazeStyle(isDark)) {
          blurEnabled = true
        }
        .border(tokens.borderWidth, tokens.borderBrush, shape)
    tier == GlassTier.LITE || (tier == GlassTier.REAL && hazeState == null) -> {
      val liteTokens = NextScanGlassPalette.forTier(GlassTier.LITE, isDark)
      this
        .clip(shape)
        .background(liteTokens.liteBrush, shape)
        .border(liteTokens.borderWidth, liteTokens.borderBrush, shape)
    }
    else ->
      this
        .clip(shape)
        .background(tokens.baseBackground, shape)
        .border(tokens.borderWidth, tokens.borderBrush, shape)
  }
}

/** Colores del fondo ambiental estilo Windows 11 Mica (expuestos para pruebas y tema). */
fun micaBackdropGradient(isDark: Boolean): List<Color> =
  if (isDark) DARK_MICA_COLORS else LIGHT_MICA_COLORS

/** Pincel pre-instanciado del fondo ambiental Mica (cero alocaciones por recomposición). */
fun micaBackdropBrush(isDark: Boolean): Brush =
  if (isDark) DARK_MICA_BRUSH else LIGHT_MICA_BRUSH

/** Color de contenedor Mica ligero para `ModalBottomSheet` (ventana separada sin desenfoque costoso). */
@Composable
fun nextScanSheetContainerColor(): Color {
  val tier = LocalGlassTier.current
  val isDark = LocalIsDarkTheme.current
  return if (tier == GlassTier.FLAT) {
    androidx.compose.material3.MaterialTheme.colorScheme.surface
  } else {
    NextScanGlassPalette.forTier(GlassTier.LITE, isDark).fallbackColor
  }
}
