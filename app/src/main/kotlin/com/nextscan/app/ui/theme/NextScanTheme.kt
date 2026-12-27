package com.nextscan.app.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

private val NextScanDocDarkScheme =
  darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF132945),
    onPrimaryContainer = Color(0xFFA8D1FF),
    secondary = Color(0xFF30D158),
    onSecondary = Color(0xFF06210E),
    secondaryContainer = Color(0xFF1D1D22),
    onSecondaryContainer = Color(0xFFE5E5EA),
    error = Color(0xFFFF453A),
    onError = Color(0xFFFFFFFF),
    background = Color(0xFF0B0B0D),
    surface = Color(0xFF16161A),
    surfaceVariant = Color(0xFF222228),
    onBackground = NextScanGlassPalette.DARK_TEXT_PRIMARY,
    onSurface = NextScanGlassPalette.DARK_TEXT_PRIMARY,
    onSurfaceVariant = NextScanGlassPalette.DARK_TEXT_SECONDARY,
    outline = Color(0xFF38383F),
    outlineVariant = Color(0xFF27272D),
  )

private val NextScanDocLightScheme =
  lightColorScheme(
    primary = Color(0xFF0066CC),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3F0FF),
    onPrimaryContainer = Color(0xFF003A75),
    secondary = Color(0xFF1F9D55),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9E9EE),
    onSecondaryContainer = Color(0xFF1C1C1F),
    error = Color(0xFFD92D20),
    onError = Color(0xFFFFFFFF),
    background = Color(0xFFF4F4F6),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE9E9EE),
    onBackground = NextScanGlassPalette.LIGHT_TEXT_PRIMARY,
    onSurface = NextScanGlassPalette.LIGHT_TEXT_PRIMARY,
    onSurfaceVariant = NextScanGlassPalette.LIGHT_TEXT_SECONDARY,
    outline = Color(0xFFC7C7CF),
    outlineVariant = Color(0xFFDDDDE3),
  )

private val NextScanShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
  )

/** Expone si la interfaz está actualmente en tema oscuro. */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * Tema raíz de NextScan: provee la paleta Material 3 calibrada a WCAG AA, polaridad oscuro/claro
 * y el nivel efectivo [GlassTier] (`REAL`, `LITE` o `FLAT`) a toda la jerarquía Compose.
 */
@Composable
fun NextScanTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  glassEnabled: Boolean = false,
  glassTier: GlassTier = if (glassEnabled) GlassTier.REAL else GlassTier.FLAT,
  content: @Composable () -> Unit,
) {
  val colors = if (darkTheme) NextScanDocDarkScheme else NextScanDocLightScheme

  CompositionLocalProvider(
    LocalGlassTier provides glassTier,
    LocalIsDarkTheme provides darkTheme,
  ) {
    MaterialTheme(
      colorScheme = colors,
      shapes = NextScanShapes,
      content = content,
    )
  }
}

/**
 * Fondo adaptativo de NextScan:
 * - En `FLAT`: fondo sólido neutro (*Content-First* `#0B0B0D` / `#F4F4F6`), cero capas Haze.
 * - En `LITE`: degradado ambiental estilo Windows 11 Mica sin `hazeSource` (cero `GraphicsLayer` extra).
 * - En `REAL`: degradado Mica hermano con `hazeSource` que alimenta `LocalBackdropHazeState`.
 */
@Composable
fun NextScanLiquidBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val tier = LocalGlassTier.current
  val isDark = LocalIsDarkTheme.current
  val backdropHazeState = rememberHazeState(blurEnabled = tier == GlassTier.REAL)

  LaunchedEffect(tier) {
    backdropHazeState.blurEnabled = (tier == GlassTier.REAL)
  }

  Box(modifier = modifier.fillMaxSize()) {
    val bgModifier =
      when (tier) {
        GlassTier.FLAT -> Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        GlassTier.LITE -> Modifier.fillMaxSize().background(micaBackdropBrush(isDark))
        GlassTier.REAL ->
          Modifier
            .fillMaxSize()
            .background(micaBackdropBrush(isDark))
            .hazeSource(state = backdropHazeState)
      }
    Box(modifier = bgModifier)

    CompositionLocalProvider(
      LocalContentColor provides MaterialTheme.colorScheme.onBackground,
      LocalBackdropHazeState provides if (tier == GlassTier.REAL) backdropHazeState else null,
    ) {
      content()
    }
  }
}

/**
 * Tarjeta documental limpia y adaptativa: aplica skin Mica/Cristal antes de `.clickable` para que
 * el ripple Material se dibuje nítido sobre el cristal sin sombras grises fantasma.
 */
@Composable
fun NextScanGlassCard(
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  shape: Shape = MaterialTheme.shapes.medium,
  hazeState: HazeState? = LocalBackdropHazeState.current,
  onClick: (() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  val tier = LocalGlassTier.current
  val isDark = LocalIsDarkTheme.current
  val elevation by animateDpAsState(
    targetValue = if (selected) 3.dp else 0.dp,
    animationSpec = spring(),
    label = "elevacion_tarjeta_doc",
  )

  if (tier != GlassTier.FLAT && !selected) {
    Box(
      modifier =
        modifier
          .nextScanGlass(shape = shape, hazeState = hazeState)
          .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
      CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        content()
      }
    }
    return
  }

  val containerColor =
    if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.55f else 0.72f)
    } else {
      MaterialTheme.colorScheme.surface
    }
  val border =
    if (selected) {
      BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
      BorderStroke(
        0.8.dp,
        if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f),
      )
    }

  Surface(
    modifier =
      modifier
        .clip(shape)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    shape = shape,
    color = containerColor,
    border = border,
    shadowElevation = elevation,
    content = content,
  )
}
