package com.nextscan.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import kotlin.math.max
import kotlin.math.min

/** Tokens visuales de Mica / Cristal pre-instanciados (cero alocaciones por frame). */
@Immutable
data class NextScanGlassTokens(
  val blurRadius: Dp,
  val baseBackground: Color,
  val tintColor: Color,
  val fallbackColor: Color,
  val liteStartColor: Color,
  val liteEndColor: Color,
  val liteBrush: Brush,
  val borderBrush: Brush,
  val noiseFactor: Float,
  val borderWidth: Dp = 0.9.dp,
)

/**
 * Paleta Mica / Cristal calibrada para cumplir contraste WCAG 2.1 AA (`>= 4.5:1`) tanto en texto
 * primario como secundario (`onSurfaceVariant`) incluso sobre el peor fondo PDF posible.
 */
object NextScanGlassPalette {

  // Tintes calibrados para WCAG AA (>= 4.5:1) en primario y secundario sobre blanco/negro extremo
  val DARK_TINT_REAL = Color(0xFF141B30).copy(alpha = 0.82f)
  val DARK_FALLBACK_LITE = Color(0xFF1A223B).copy(alpha = 0.94f)
  val DARK_BASE = Color(0xFF0E1326)
  val DARK_TEXT_PRIMARY = Color(0xFFF5F5F7)
  val DARK_TEXT_SECONDARY = Color(0xFFB0B5C3)

  val LIGHT_TINT_REAL = Color(0xFFF3F6FC).copy(alpha = 0.84f)
  val LIGHT_FALLBACK_LITE = Color(0xFFF1F5FB).copy(alpha = 0.95f)
  val LIGHT_BASE = Color(0xFFEAF0FA)
  val LIGHT_TEXT_PRIMARY = Color(0xFF111114)
  val LIGHT_TEXT_SECONDARY = Color(0xFF4D505C)

  val BLUR_RADIUS_REAL: Dp = 22.dp
  const val NOISE_FACTOR_REAL: Float = 0.04f

  private val DARK_LITE_START = Color(0xEE1F2948)
  private val DARK_LITE_END = Color(0xF2151B32)
  private val LIGHT_LITE_START = Color(0xF5FFFFFF)
  private val LIGHT_LITE_END = Color(0xF2EEF3FC)

  private val DARK_REAL_TOKENS =
    NextScanGlassTokens(
      blurRadius = BLUR_RADIUS_REAL,
      baseBackground = DARK_BASE,
      tintColor = DARK_TINT_REAL,
      fallbackColor = DARK_FALLBACK_LITE,
      liteStartColor = DARK_LITE_START,
      liteEndColor = DARK_LITE_END,
      liteBrush = Brush.linearGradient(listOf(DARK_LITE_START, DARK_LITE_END)),
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.07f))),
      noiseFactor = NOISE_FACTOR_REAL,
    )

  private val DARK_LITE_TOKENS =
    NextScanGlassTokens(
      blurRadius = 0.dp,
      baseBackground = DARK_BASE,
      tintColor = DARK_FALLBACK_LITE,
      fallbackColor = DARK_FALLBACK_LITE,
      liteStartColor = DARK_LITE_START,
      liteEndColor = DARK_LITE_END,
      liteBrush = Brush.linearGradient(listOf(DARK_LITE_START, DARK_LITE_END)),
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f))),
      noiseFactor = 0f,
    )

  private val DARK_FLAT_TOKENS =
    NextScanGlassTokens(
      blurRadius = 0.dp,
      baseBackground = Color(0xFF16161A),
      tintColor = Color(0xFF16161A),
      fallbackColor = Color(0xFF16161A),
      liteStartColor = Color(0xFF16161A),
      liteEndColor = Color(0xFF16161A),
      liteBrush = Brush.linearGradient(listOf(Color(0xFF16161A), Color(0xFF16161A))),
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.06f))),
      noiseFactor = 0f,
    )

  private val LIGHT_REAL_TOKENS =
    NextScanGlassTokens(
      blurRadius = BLUR_RADIUS_REAL,
      baseBackground = LIGHT_BASE,
      tintColor = LIGHT_TINT_REAL,
      fallbackColor = LIGHT_FALLBACK_LITE,
      liteStartColor = LIGHT_LITE_START,
      liteEndColor = LIGHT_LITE_END,
      liteBrush = Brush.linearGradient(listOf(LIGHT_LITE_START, LIGHT_LITE_END)),
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.08f))),
      noiseFactor = NOISE_FACTOR_REAL,
    )

  private val LIGHT_LITE_TOKENS =
    NextScanGlassTokens(
      blurRadius = 0.dp,
      baseBackground = LIGHT_BASE,
      tintColor = LIGHT_FALLBACK_LITE,
      fallbackColor = LIGHT_FALLBACK_LITE,
      liteStartColor = LIGHT_LITE_START,
      liteEndColor = LIGHT_LITE_END,
      liteBrush = Brush.linearGradient(listOf(LIGHT_LITE_START, LIGHT_LITE_END)),
      borderBrush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.09f), Color.Black.copy(alpha = 0.05f))),
      noiseFactor = 0f,
    )

  private val LIGHT_FLAT_TOKENS =
    NextScanGlassTokens(
      blurRadius = 0.dp,
      baseBackground = Color.White,
      tintColor = Color.White,
      fallbackColor = Color.White,
      liteStartColor = Color.White,
      liteEndColor = Color.White,
      liteBrush = Brush.linearGradient(listOf(Color.White, Color.White)),
      borderBrush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.06f))),
      noiseFactor = 0f,
    )

  private val DARK_REAL_HAZE_STYLE =
    HazeStyle(
      backgroundColor = DARK_REAL_TOKENS.baseBackground,
      tint = HazeTint(DARK_REAL_TOKENS.tintColor),
      blurRadius = DARK_REAL_TOKENS.blurRadius,
      noiseFactor = DARK_REAL_TOKENS.noiseFactor,
      fallbackTint = HazeTint(DARK_REAL_TOKENS.fallbackColor),
    )

  private val LIGHT_REAL_HAZE_STYLE =
    HazeStyle(
      backgroundColor = LIGHT_REAL_TOKENS.baseBackground,
      tint = HazeTint(LIGHT_REAL_TOKENS.tintColor),
      blurRadius = LIGHT_REAL_TOKENS.blurRadius,
      noiseFactor = LIGHT_REAL_TOKENS.noiseFactor,
      fallbackTint = HazeTint(LIGHT_REAL_TOKENS.fallbackColor),
    )

  /** Retorna la instancia inmutable de tokens para [tier] y polaridad [isDark] sin alocar objetos. */
  fun forTier(tier: GlassTier, isDark: Boolean): NextScanGlassTokens =
    when {
      isDark && tier == GlassTier.REAL -> DARK_REAL_TOKENS
      isDark && tier == GlassTier.LITE -> DARK_LITE_TOKENS
      isDark -> DARK_FLAT_TOKENS
      tier == GlassTier.REAL -> LIGHT_REAL_TOKENS
      tier == GlassTier.LITE -> LIGHT_LITE_TOKENS
      else -> LIGHT_FLAT_TOKENS
    }

  /** Retorna el [HazeStyle] pre-instanciado para el modo `REAL` sin crear objetos en recomposición. */
  fun realHazeStyle(isDark: Boolean): HazeStyle = if (isDark) DARK_REAL_HAZE_STYLE else LIGHT_REAL_HAZE_STYLE

  /** Compone [foreground] translúcido sobre [backdrop] opaco (usado en las pruebas WCAG AA). */
  fun compositeOver(foreground: Color, backdrop: Color): Color {
    val a = foreground.alpha.coerceIn(0f, 1f)
    return Color(
      red = foreground.red * a + backdrop.red * (1f - a),
      green = foreground.green * a + backdrop.green * (1f - a),
      blue = foreground.blue * a + backdrop.blue * (1f - a),
      alpha = 1f,
    )
  }

  /** Razón de contraste WCAG 2.1 entre dos colores opacos (`1.0` a `21.0`). */
  fun contrastRatio(fg: Color, bg: Color): Double {
    val l1 = fg.luminance().toDouble()
    val l2 = bg.luminance().toDouble()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
  }
}
