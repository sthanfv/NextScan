package com.nextscan.app.ui.theme

import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val NextScanDarkScheme =
  darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF002638),
    primaryContainer = Color(0xFF075985),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF34D399),
    background = Color(0xFF0B111A),
    surface = Color(0xFF111827),
    surfaceVariant = Color(0xFF1E293B),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
  )

private val NextScanLightScheme =
  lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF059669),
    background = Color(0xFFF8FAFC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE2E8F0),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
  )

private val NextScanShapes =
  Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
  )

/** Indica si el dispositivo soporta acentos de cristal avanzados sin sacrificar fluidez. */
val LocalGlassEffectsEnabled = staticCompositionLocalOf { false }

@Composable
fun NextScanTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  glassEnabled: Boolean = false,
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val colors =
    when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme -> dynamicDarkColorScheme(context)
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !darkTheme -> dynamicLightColorScheme(context)
      darkTheme -> NextScanDarkScheme
      else -> NextScanLightScheme
    }

  CompositionLocalProvider(LocalGlassEffectsEnabled provides glassEnabled) {
    MaterialTheme(
      colorScheme = colors,
      shapes = NextScanShapes,
      content = content,
    )
  }
}

/**
 * Superficie con acento sutil de cristal que degrada de forma limpia en equipos modestos
 * y anima suavemente su elevación al seleccionarse.
 */
@Composable
fun NextScanGlassCard(
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  shape: Shape = MaterialTheme.shapes.medium,
  content: @Composable () -> Unit,
) {
  val glass = LocalGlassEffectsEnabled.current
  val targetElevation =
    when {
      selected -> 6.dp
      glass -> 2.dp
      else -> 1.dp
    }
  val elevation by animateDpAsState(
    targetValue = targetElevation,
    animationSpec = spring(),
    label = "elevacion_tarjeta",
  )
  val container =
    when {
      selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (glass) 0.42f else 0.30f)
      glass -> MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
      else -> MaterialTheme.colorScheme.surface
    }
  val borderColor =
    when {
      selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
      glass -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
      else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
  Surface(
    modifier = modifier,
    shape = shape,
    color = container,
    border = BorderStroke(if (selected) 1.2.dp else 0.8.dp, borderColor),
    tonalElevation = elevation,
    shadowElevation = if (selected) 4.dp else 0.dp,
    content = content,
  )
}

/**
 * Contenedor flotante redondeado con acento sutil de cristal (`alpha = 0.90f`, `border = 0.8.dp`)
 * para la barra de navegación inferior en pantallas compactas (`< 600 dp`).
 */
@Composable
fun NextScanFloatingBarSurface(
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val glass = LocalGlassEffectsEnabled.current
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(28.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = if (glass) 0.90f else 0.96f),
    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    tonalElevation = 4.dp,
    shadowElevation = 8.dp,
    content = content,
  )
}
