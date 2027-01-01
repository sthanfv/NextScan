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

/** Estilo visual del cristal sin sobrecargar la GPU ni perder legibilidad en documentos. */
enum class GlassVisualVariant {
  CLASSIC,
  WINDOWS_LIQUID,
}

/** Tokens visuales de «Cristal Vivo» (Mica + HyperOS 4 + iOS 26) pre-instanciados (cero GC). */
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
  val topSheenBrush: Brush,
  val noiseFactor: Float,
  val borderWidth: Dp = 1.dp,
)

/**
 * Paleta «Cristal Vivo» calibrada para cumplir contraste WCAG 2.1 AA (`>= 4.5:1`) tanto en texto
 * primario como secundario (`onSurfaceVariant`) incluso sobre el peor fondo PDF posible.
 */
object NextScanGlassPalette {

  // Tintes «Cristal Vivo» más translúcidos (56–60 % en REAL, 78–80 % en LITE) con WCAG AA >= 4.5:1
  val DARK_TINT_REAL = Color(0xFF080D1A).copy(alpha = 0.60f)
  val DARK_FALLBACK_LITE = Color(0xFF0C1428).copy(alpha = 0.78f)
  val DARK_BASE = Color(0xFF0B1122)
  val DARK_TEXT_PRIMARY = Color(0xFFFFFFFF)
  val DARK_TEXT_SECONDARY = Color(0xFFECF3FC)

  val LIGHT_TINT_REAL = Color(0xFFFAFCFF).copy(alpha = 0.58f)
  val LIGHT_FALLBACK_LITE = Color(0xFFF6FAFF).copy(alpha = 0.80f)
  val LIGHT_BASE = Color(0xFFEAF0FA)
  val LIGHT_TEXT_PRIMARY = Color(0xFF090E1A)
  val LIGHT_TEXT_SECONDARY = Color(0xFF182234)

  val BLUR_RADIUS_REAL: Dp = 28.dp
  val BLUR_RADIUS_WINDOWS_LIQUID: Dp = 32.dp
  const val NOISE_FACTOR_REAL: Float = 0.040f

  private val DARK_LITE_START = Color(0xC8141E38)
  private val DARK_LITE_END = Color(0xCC0C1224)
  private val LIGHT_LITE_START = Color(0xD0FFFFFF)
  private val LIGHT_LITE_END = Color(0xC8EBF3FE)

  private val DARK_SHEEN_REAL =
    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.02f), Color.Transparent))
  private val DARK_SHEEN_LITE =
    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.09f), Color.Transparent))
  private val LIGHT_SHEEN_REAL =
    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.10f), Color.Transparent))
  private val LIGHT_SHEEN_LITE =
    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.Transparent))
  private val NO_SHEEN = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))

  // Pinceles estilo Windows 11 Fluent / Liquid Glass (reflejo diagonal en esquinas, cero GC)
  private val DARK_WINDOWS_BORDER =
    Brush.linearGradient(
      listOf(
        Color.White.copy(alpha = 0.44f),
        Color(0xFF93C5FD).copy(alpha = 0.16f),
        Color.White.copy(alpha = 0.06f),
        Color.White.copy(alpha = 0.14f),
      ),
    )
  private val LIGHT_WINDOWS_BORDER =
    Brush.linearGradient(
      listOf(
        Color.White.copy(alpha = 0.98f),
        Color(0xFFDBEAFE).copy(alpha = 0.58f),
        Color(0xFF0F172A).copy(alpha = 0.10f),
        Color.White.copy(alpha = 0.72f),
      ),
    )
  private val DARK_WINDOWS_SHEEN =
    Brush.verticalGradient(
      listOf(Color.White.copy(alpha = 0.18f), Color(0xFFBFDBFE).copy(alpha = 0.04f), Color.Transparent),
    )
  private val LIGHT_WINDOWS_SHEEN =
    Brush.verticalGradient(
      listOf(Color.White.copy(alpha = 0.72f), Color(0xFFEFF6FF).copy(alpha = 0.18f), Color.Transparent),
    )
  private val DARK_WINDOWS_LITE_BRUSH =
    Brush.linearGradient(listOf(Color(0xC6121C36), Color(0xCC0A1226), Color(0xC4101A32)))
  private val LIGHT_WINDOWS_LITE_BRUSH =
    Brush.linearGradient(listOf(Color(0xD0FFFFFF), Color(0xCAF2F8FF), Color(0xCCE8F1FD)))

  private val DARK_SPECULAR_EDGE_CLASSIC =
    Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.30f), Color.Transparent))
  private val LIGHT_SPECULAR_EDGE_CLASSIC =
    Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent))
  private val DARK_SPECULAR_EDGE_WINDOWS =
    Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.48f), Color(0xFFBFDBFE).copy(alpha = 0.24f), Color.Transparent))
  private val LIGHT_SPECULAR_EDGE_WINDOWS =
    Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.96f), Color(0xFFDBEAFE).copy(alpha = 0.65f), Color.Transparent))

  // Tintes acrílicos Windows Liquid Glass para paneles flotantes (56–60 % alpha, WCAG AA >= 4.79:1)
  private val DARK_WINDOWS_TINT = Color(0xFF040812).copy(alpha = 0.60f)
  private val LIGHT_WINDOWS_TINT = Color(0xFFFFFFFF).copy(alpha = 0.56f)
  private val DARK_WINDOWS_HAZE_STYLE =
    HazeStyle(
      backgroundColor = DARK_BASE,
      tint = HazeTint(DARK_WINDOWS_TINT),
      blurRadius = BLUR_RADIUS_WINDOWS_LIQUID,
      noiseFactor = 0.042f,
      fallbackTint = HazeTint(DARK_FALLBACK_LITE),
    )
  private val LIGHT_WINDOWS_HAZE_STYLE =
    HazeStyle(
      backgroundColor = LIGHT_BASE,
      tint = HazeTint(LIGHT_WINDOWS_TINT),
      blurRadius = BLUR_RADIUS_WINDOWS_LIQUID,
      noiseFactor = 0.032f,
      fallbackTint = HazeTint(LIGHT_FALLBACK_LITE),
    )

  private val DARK_REAL_TOKENS =
    NextScanGlassTokens(
      blurRadius = BLUR_RADIUS_REAL,
      baseBackground = DARK_BASE,
      tintColor = DARK_TINT_REAL,
      fallbackColor = DARK_FALLBACK_LITE,
      liteStartColor = DARK_LITE_START,
      liteEndColor = DARK_LITE_END,
      liteBrush = Brush.linearGradient(listOf(DARK_LITE_START, DARK_LITE_END)),
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.04f))),
      topSheenBrush = DARK_SHEEN_REAL,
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
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.06f))),
      topSheenBrush = DARK_SHEEN_LITE,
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
      topSheenBrush = NO_SHEEN,
      noiseFactor = 0f,
      borderWidth = 0.8.dp,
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
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.08f))),
      topSheenBrush = LIGHT_SHEEN_REAL,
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
      borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.07f))),
      topSheenBrush = LIGHT_SHEEN_LITE,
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
      topSheenBrush = NO_SHEEN,
      noiseFactor = 0f,
      borderWidth = 0.8.dp,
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

  /** Retorna el [HazeStyle] acrílico estilo Windows 11 Liquid Glass pre-instanciado. */
  fun windowsLiquidHazeStyle(isDark: Boolean): HazeStyle =
    if (isDark) DARK_WINDOWS_HAZE_STYLE else LIGHT_WINDOWS_HAZE_STYLE

  /** Retorna el borde especular diagonal pre-instanciado para paneles Windows Liquid Glass. */
  fun windowsLiquidBorderBrush(isDark: Boolean): Brush =
    if (isDark) DARK_WINDOWS_BORDER else LIGHT_WINDOWS_BORDER

  /** Retorna el brillo superior sutil pre-instanciado para paneles Windows Liquid Glass. */
  fun windowsLiquidSheenBrush(isDark: Boolean): Brush =
    if (isDark) DARK_WINDOWS_SHEEN else LIGHT_WINDOWS_SHEEN

  /** Retorna el degradado ligero pre-instanciado para paneles Windows Liquid Glass sin GPU blur. */
  fun windowsLiquidLiteBrush(isDark: Boolean): Brush =
    if (isDark) DARK_WINDOWS_LITE_BRUSH else LIGHT_WINDOWS_LITE_BRUSH

  /** Retorna el tinte de superficie acrílica Windows Liquid Glass para verificaciones de contraste. */
  fun windowsLiquidTint(isDark: Boolean): Color =
    if (isDark) DARK_WINDOWS_TINT else LIGHT_WINDOWS_TINT

  /** Retorna el reflejo horizontal superior pre-instanciado que simula el bisel de cristal líquido. */
  fun specularEdgeBrush(isDark: Boolean, isWindowsLiquid: Boolean): Brush =
    when {
      isWindowsLiquid && isDark -> DARK_SPECULAR_EDGE_WINDOWS
      isWindowsLiquid -> LIGHT_SPECULAR_EDGE_WINDOWS
      isDark -> DARK_SPECULAR_EDGE_CLASSIC
      else -> LIGHT_SPECULAR_EDGE_CLASSIC
    }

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
