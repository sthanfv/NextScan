package com.nextscan.app.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

private val LiquidSapphireDark = Color(0xFF60A5FA)
private val LiquidTealDark = Color(0xFF2DD4BF)
private val LiquidSapphireLight = Color(0xFF2563EB)
private val LiquidTealLight = Color(0xFF0D9488)

private val NextScanDarkScheme =
  darkColorScheme(
    primary = LiquidSapphireDark,
    onPrimary = Color(0xFF081120),
    primaryContainer = Color(0xFF1D3B6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = LiquidTealDark,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF134E4A),
    onSecondaryContainer = Color(0xFFCCFBF1),
    error = Color(0xFFFB7185),
    onError = Color(0xFF4C0519),
    background = Color(0xFF090E1A),
    surface = Color(0xFF111A2E),
    surfaceVariant = Color(0xFF1A2540),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF94A3B8),
    outlineVariant = Color(0xFF334155),
  )

private val NextScanLightScheme =
  lightColorScheme(
    primary = LiquidSapphireLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = LiquidTealLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF115E59),
    error = Color(0xFFE11D48),
    onError = Color.White,
    background = Color(0xFFE6EFFA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFD8E5F6),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    outlineVariant = Color(0xFFCBD5E1),
  )

private val NextScanShapes =
  Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(24.dp),
  )

/** Indica si el dispositivo soporta efectos de cristal translúcido sin sacrificar fluidez. */
val LocalGlassEffectsEnabled = staticCompositionLocalOf { true }

/** Expone si la jerarquía actual renderiza el tema Liquid Glass oscuro o claro. */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * Tema oficial Liquid Glass de NextScan con paleta fija azul zafiro y turquesa
 * (independiente del fondo de pantalla del sistema para preservar el contraste refractivo).
 */
@Composable
fun NextScanTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  glassEnabled: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colors = if (darkTheme) NextScanDarkScheme else NextScanLightScheme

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
 * Borde refractivo degradado característico de Liquid Glass (luz superior más intensa hacia borde suave).
 */
@Composable
fun liquidGlassBorder(selected: Boolean = false): BorderStroke {
  val isDark = LocalIsDarkTheme.current
  val primary = MaterialTheme.colorScheme.primary
  val brush =
    when {
      selected -> Brush.verticalGradient(listOf(primary.copy(alpha = 0.85f), primary.copy(alpha = 0.35f)))
      isDark -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.08f)))
      else -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.55f)))
    }
  return BorderStroke(if (selected) 1.3.dp else 1.dp, brush)
}

/**
 * Telón ambiental Liquid Glass en un solo pase `drawBehind` (cero blur costoso):
 * pinta el color base más dos auras radiales suaves en azul zafiro y turquesa.
 */
@Composable
fun NextScanLiquidBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val baseColor = MaterialTheme.colorScheme.background
  val topLeftGlow = LiquidSapphireDark.copy(alpha = if (isDark) 0.22f else 0.38f)
  val bottomRightGlow = LiquidTealDark.copy(alpha = if (isDark) 0.16f else 0.28f)

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .drawBehind {
          drawRect(color = baseColor)
          val radiusPrimary = size.maxDimension * 0.62f
          drawCircle(
            brush =
              Brush.radialGradient(
                colors = listOf(topLeftGlow, Color.Transparent),
                center = Offset(size.width * 0.14f, size.height * 0.10f),
                radius = radiusPrimary,
              ),
            radius = radiusPrimary,
            center = Offset(size.width * 0.14f, size.height * 0.10f),
          )
          val radiusSecondary = size.maxDimension * 0.58f
          drawCircle(
            brush =
              Brush.radialGradient(
                colors = listOf(bottomRightGlow, Color.Transparent),
                center = Offset(size.width * 0.88f, size.height * 0.88f),
                radius = radiusSecondary,
              ),
            radius = radiusSecondary,
            center = Offset(size.width * 0.88f, size.height * 0.88f),
          )
        },
    content = content,
  )
}

/**
 * Superficie Liquid Glass translúcida con borde refractivo degradado, radio por defecto `22.dp`
 * y degradación limpia a superficie sólida en equipos de hardware modesto.
 */
@Composable
fun NextScanGlassCard(
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  shape: Shape = RoundedCornerShape(22.dp),
  content: @Composable () -> Unit,
) {
  val glass = LocalGlassEffectsEnabled.current
  val isDark = LocalIsDarkTheme.current
  val targetElevation =
    when {
      selected -> 6.dp
      glass -> 1.dp
      else -> 1.dp
    }
  val elevation by animateDpAsState(
    targetValue = targetElevation,
    animationSpec = spring(),
    label = "elevacion_tarjeta_liquid",
  )
  val container =
    when {
      selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (glass) 0.55f else 0.85f)
      glass && isDark -> Color.White.copy(alpha = 0.10f)
      glass && !isDark -> Color.White.copy(alpha = 0.72f)
      else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    }

  Surface(
    modifier = modifier,
    shape = shape,
    color = container,
    border = liquidGlassBorder(selected = selected),
    tonalElevation = if (glass) 0.dp else elevation,
    shadowElevation = if (selected) 6.dp else 0.dp,
    content = content,
  )
}
