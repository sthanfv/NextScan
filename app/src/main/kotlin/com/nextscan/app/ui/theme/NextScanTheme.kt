package com.nextscan.app.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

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
    onBackground = Color(0xFFF5F5F7),
    onSurface = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFF98989F),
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
    onBackground = Color(0xFF111114),
    onSurface = Color(0xFF111114),
    onSurfaceVariant = Color(0xFF63636A),
    outline = Color(0xFFC7C7CF),
    outlineVariant = Color(0xFFDDDDE3),
  )

private val NextScanShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
  )

/** Indica si el dispositivo habilita transparencias sutiles en barras flotantes. */
val LocalGlassEffectsEnabled = staticCompositionLocalOf { false }

/** Expone si la interfaz está actualmente en tema oscuro. */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

@Composable
fun NextScanTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  glassEnabled: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colors = if (darkTheme) NextScanDocDarkScheme else NextScanDocLightScheme

  CompositionLocalProvider(
    LocalGlassEffectsEnabled provides glassEnabled,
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
 * Fondo neutro puro (*Content-First*): grafito OLED `#0B0B0D` en oscuro y blanco humo `#F4F4F6`
 * en claro para que el papel blanco de los documentos sea siempre el protagonista absoluto.
 */
@Composable
fun NextScanLiquidBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Box(
      modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
      content = content,
    )
  }
}

/** Borde sutil para barras flotantes de cristal (cristal reservado solo a capas flotantes). */
@Composable
fun liquidGlassBorder(selected: Boolean = false): BorderStroke {
  val isDark = LocalIsDarkTheme.current
  if (selected) {
    return BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
  }
  val brush =
    if (isDark) {
      Brush.verticalGradient(
        colors = listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.06f)),
      )
    } else {
      Brush.verticalGradient(
        colors = listOf(Color.Black.copy(alpha = 0.09f), Color.Black.copy(alpha = 0.05f)),
      )
    }
  return BorderStroke(0.8.dp, brush)
}

/** Color de fondo translúcido neutro para barras flotantes contextuales (Editor y Visor). */
@Composable
fun floatingGlassSurfaceColor(): Color {
  val isDark = LocalIsDarkTheme.current
  val glass = LocalGlassEffectsEnabled.current
  return when {
    isDark && glass -> Color(0xDF1C1C21)
    isDark -> Color(0xF51C1C21)
    glass -> Color(0xE8FFFFFF)
    else -> Color(0xFAFFFFFF)
  }
}

/**
 * Tarjeta documental limpia y sobria: superficie plana neutra con borde casi imperceptible,
 * reservando el acento azul únicamente para el estado seleccionado.
 */
@Composable
fun NextScanGlassCard(
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  shape: Shape = MaterialTheme.shapes.medium,
  content: @Composable () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val elevation by animateDpAsState(
    targetValue = if (selected) 3.dp else 0.dp,
    animationSpec = spring(),
    label = "elevacion_tarjeta_doc",
  )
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
    modifier = modifier,
    shape = shape,
    color = containerColor,
    border = border,
    shadowElevation = elevation,
    content = content,
  )
}
