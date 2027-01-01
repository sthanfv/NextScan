package com.nextscan.app.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

/** Nivel visual activo en toda la jerarquía Compose (provisto por `NextScanTheme`). */
val LocalGlassTier = staticCompositionLocalOf { GlassTier.FLAT }

/** Estado Haze opcional del fondo ambiental Mica para tarjetas y buscador de Documentos. */
val LocalBackdropHazeState = staticCompositionLocalOf<HazeState?> { null }

private val DARK_MICA_COLORS = listOf(Color(0xFF080E1F), Color(0xFF0F1936), Color(0xFF151238))
private val LIGHT_MICA_COLORS = listOf(Color(0xFFE7F0FD), Color(0xFFF1ECFE), Color(0xFFE5F4FA))
private val DARK_MICA_BRUSH = Brush.linearGradient(DARK_MICA_COLORS)
private val LIGHT_MICA_BRUSH = Brush.linearGradient(LIGHT_MICA_COLORS)

private val DARK_HALO_PRIMARY = Color(0x382563EB)
private val DARK_HALO_ACCENT = Color(0x307C3AED)
private val DARK_HALO_CYAN = Color(0x2406B6D4)
private val LIGHT_HALO_PRIMARY = Color(0x4260A5FA)
private val LIGHT_HALO_ACCENT = Color(0x36C084FC)
private val LIGHT_HALO_CYAN = Color(0x3238BDF8)

/**
 * Modificador único del skin «Cristal Vivo» (Windows 11 Mica + HyperOS 4 + iOS 26) para NextScan:
 * - `REAL` + `hazeState != null`: desenfoque GPU nativo (`24 dp`), brillo especular en la arista
 *   superior y velo superior sutil, todo con instancias pre-alocadas (cero GC en scroll 120 Hz).
 * - `LITE` (o diálogos independientes): degradado cristalino con borde especular y cero shader GPU.
 * - `FLAT`: superficie sólida Material 3 sin transparencias ni costo extra de batería.
 */
@Composable
fun Modifier.nextScanGlass(
  shape: Shape,
  hazeState: HazeState? = null,
  overrideTier: GlassTier? = null,
  forceDark: Boolean? = null,
  visualVariant: GlassVisualVariant = GlassVisualVariant.CLASSIC,
): Modifier {
  val tier = overrideTier ?: LocalGlassTier.current
  val isDark = forceDark ?: LocalIsDarkTheme.current
  val tokens = NextScanGlassPalette.forTier(tier, isDark)
  val isWindowsLiquid = visualVariant == GlassVisualVariant.WINDOWS_LIQUID
  val resolvedBorder = if (isWindowsLiquid) NextScanGlassPalette.windowsLiquidBorderBrush(isDark) else tokens.borderBrush
  val resolvedSheen = if (isWindowsLiquid) NextScanGlassPalette.windowsLiquidSheenBrush(isDark) else tokens.topSheenBrush
  val resolvedEdge = NextScanGlassPalette.specularEdgeBrush(isDark, isWindowsLiquid)
  val resolvedBorderWidth = if (isWindowsLiquid) 1.dp else tokens.borderWidth
  return when {
    tier == GlassTier.REAL && hazeState != null -> {
      val style =
        if (isWindowsLiquid) NextScanGlassPalette.windowsLiquidHazeStyle(isDark)
        else NextScanGlassPalette.realHazeStyle(isDark)
      this
        .clip(shape)
        .hazeEffect(state = hazeState, style = style) {
          blurEnabled = true
        }
        .drawBehind {
          drawRect(brush = resolvedSheen, size = Size(size.width, size.height * if (isWindowsLiquid) 0.50f else 0.42f))
          drawLine(brush = resolvedEdge, start = Offset(0f, 1f), end = Offset(size.width, 1f), strokeWidth = 1.5f)
        }
        .border(resolvedBorderWidth, resolvedBorder, shape)
    }
    tier == GlassTier.LITE || (tier == GlassTier.REAL && hazeState == null) -> {
      val liteTokens = NextScanGlassPalette.forTier(GlassTier.LITE, isDark)
      val liteFill = if (isWindowsLiquid) NextScanGlassPalette.windowsLiquidLiteBrush(isDark) else liteTokens.liteBrush
      val liteBorder = if (isWindowsLiquid) NextScanGlassPalette.windowsLiquidBorderBrush(isDark) else liteTokens.borderBrush
      val liteSheen = if (isWindowsLiquid) NextScanGlassPalette.windowsLiquidSheenBrush(isDark) else liteTokens.topSheenBrush
      this
        .clip(shape)
        .background(liteFill, shape)
        .drawBehind {
          drawRect(brush = liteSheen, size = Size(size.width, size.height * if (isWindowsLiquid) 0.46f else 0.38f))
          drawLine(brush = resolvedEdge, start = Offset(0f, 1f), end = Offset(size.width, 1f), strokeWidth = 1.2f)
        }
        .border(if (isWindowsLiquid) 1.dp else liteTokens.borderWidth, liteBorder, shape)
    }
    else ->
      this
        .clip(shape)
        .background(tokens.baseBackground, shape)
        .border(tokens.borderWidth, tokens.borderBrush, shape)
  }
}

/**
 * Fondo ambiental Mica en un solo pase GPU (`drawBehind`): degradado base + 3 halos radiales
 * suaves para que las superficies translúcidas proyecten profundidad real sin costo de blur.
 */
fun Modifier.micaAmbientCanvas(isDark: Boolean): Modifier =
  this.drawBehind {
    drawRect(brush = if (isDark) DARK_MICA_BRUSH else LIGHT_MICA_BRUSH)
    val w = size.width
    val h = size.height
    val r1 = (minOf(w, h) * 0.58f).coerceAtLeast(1f)
    val r2 = (minOf(w, h) * 0.64f).coerceAtLeast(1f)
    val r3 = (minOf(w, h) * 0.50f).coerceAtLeast(1f)
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(if (isDark) DARK_HALO_PRIMARY else LIGHT_HALO_PRIMARY, Color.Transparent),
          center = Offset(w * 0.12f, h * 0.08f),
          radius = r1,
        ),
      radius = r1,
      center = Offset(w * 0.12f, h * 0.08f),
    )
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(if (isDark) DARK_HALO_ACCENT else LIGHT_HALO_ACCENT, Color.Transparent),
          center = Offset(w * 0.92f, h * 0.36f),
          radius = r2,
        ),
      radius = r2,
      center = Offset(w * 0.92f, h * 0.36f),
    )
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(if (isDark) DARK_HALO_CYAN else LIGHT_HALO_CYAN, Color.Transparent),
          center = Offset(w * 0.28f, h * 0.88f),
          radius = r3,
        ),
      radius = r3,
      center = Offset(w * 0.28f, h * 0.88f),
    )
  }

/** Micro-animación física rápida en GPU (`graphicsLayer`) al presionar controles de cristal. */
@Composable
fun Modifier.nextScanSpringPress(interactionSource: InteractionSource): Modifier {
  val pressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (pressed) 0.965f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
    label = "escala_resorte_cristal",
  )
  return this.graphicsLayer {
    scaleX = scale
    scaleY = scale
  }
}

/**
 * Contenedor estándar «Cristal Vivo» con capa de vidrio aislada (`matchParentSize`) detrás del
 * contenido interactivo: evita interferencias táctiles y evita que las ondas *ripple* invaliden
 * la capa de desenfoque GPU.
 */
@Composable
fun NextScanGlassSurface(
  shape: Shape,
  modifier: Modifier = Modifier,
  hazeState: HazeState? = null,
  overrideTier: GlassTier? = null,
  forceDark: Boolean? = null,
  visualVariant: GlassVisualVariant = GlassVisualVariant.CLASSIC,
  content: @Composable BoxScope.() -> Unit,
) {
  Box(modifier = modifier) {
    Box(
      modifier =
        Modifier
          .matchParentSize()
          .nextScanGlass(
            shape = shape,
            hazeState = hazeState,
            overrideTier = overrideTier,
            forceDark = forceDark,
            visualVariant = visualVariant,
          ),
    )
    content()
  }
}

/** Colores del fondo ambiental estilo Windows 11 Mica (expuestos para pruebas y tema). */
fun micaBackdropGradient(isDark: Boolean): List<Color> =
  if (isDark) DARK_MICA_COLORS else LIGHT_MICA_COLORS

/** Pincel pre-instanciado del fondo ambiental Mica (cero alocaciones por recomposición). */
fun micaBackdropBrush(isDark: Boolean): Brush =
  if (isDark) DARK_MICA_BRUSH else LIGHT_MICA_BRUSH

/**
 * Color de contenedor translúcido («Cristal Vivo», 80 % alpha) para `ModalBottomSheet` en modos
 * `REAL` y `LITE`, conservando superficie sólida 100 % opaca cuando el usuario elige `FLAT`.
 */
@Composable
fun nextScanSheetContainerColor(): Color {
  val base = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow
  return if (LocalGlassTier.current == GlassTier.FLAT) base else base.copy(alpha = 0.80f)
}
