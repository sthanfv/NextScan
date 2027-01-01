package com.nextscan.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nextscan.app.BuildConfig

/** Nivel de amplitud efectiva de ventana considerando tanto el ancho en dp como `fontScale`. */
enum class DisplaySizeTier {
  ULTRA_COMPACT,
  COMPACT,
  MEDIUM,
  EXPANDED,
  LARGE,
}

/** Factor de forma real detectado dinámicamente en el dispositivo o ventana actual. */
enum class DeviceFormFactor {
  PHONE_SMALL,
  PHONE_STANDARD,
  PHONE_LANDSCAPE,
  FOLDABLE_OR_TABLET,
  LARGE_TABLET_OR_DESKTOP,
  SPLIT_SCREEN,
}

/**
 * Perfil completo y reactivo del dispositivo/ventana donde está montado NextScan.
 * Permite que cabeceras, barras flotantes, chips, textos y cuadrículas ajusten espaciado,
 * escala tipográfica y densidad automáticamente sin cortes, saltos imprevistos a dos líneas
 * ni solapamientos en teléfonos pequeños (`320 dp`), `fontScale` elevado, horizontal o tablets.
 */
@Immutable
data class NextScanDisplayProfile(
  val windowWidthDp: Dp,
  val windowHeightDp: Dp,
  val fontScale: Float,
  val densityDpi: Int,
  val smallestScreenWidthDp: Int,
  val isMultiWindow: Boolean,
  val effectiveWidthDp: Float,
  val tier: DisplaySizeTier,
  val formFactor: DeviceFormFactor,
  val isLandscape: Boolean,
  val isShortHeight: Boolean,
  val screenHorizontalPadding: Dp,
  val compactHorizontalPadding: Dp,
  val controlSpacing: Dp,
  val buttonHorizontalPadding: Dp,
  val iconSize: Dp,
  val compactIconSize: Dp,
  val typographyScale: Float,
  val maxContentWidth: Dp,
  val libraryGridMinCellWidth: Dp,
  val maxInlineTrayHeightDp: Dp,
) {
  /** Verdadero en pantallas estrechas o con escala tipográfica alta (`effectiveWidthDp < 340`). */
  val useUltraCompactChrome: Boolean
    get() = tier == DisplaySizeTier.ULTRA_COMPACT

  /** Verdadero en teléfonos compactos o ultra-compactos (`effectiveWidthDp < 420`). */
  val useCompactChrome: Boolean
    get() = tier == DisplaySizeTier.ULTRA_COMPACT || tier == DisplaySizeTier.COMPACT

  /** Verdadero en tablets, plegables abiertos o ventanas anchas (`≥ 600 dp` reales). */
  val isWideScreen: Boolean
    get() = windowWidthDp >= 600.dp && !useUltraCompactChrome

  companion object {
    val Default: NextScanDisplayProfile =
      resolveNextScanDisplayProfile(
        widthDp = 411.dp,
        heightDp = 891.dp,
        fontScale = 1f,
        densityDpi = 420,
        smallestScreenWidthDp = 411,
        isMultiWindow = false,
      )
  }
}

/**
 * Resuelve de manera pura y determinista el [NextScanDisplayProfile] a partir de las métricas
 * reales de la ventana y densidad actuales.
 */
fun resolveNextScanDisplayProfile(
  widthDp: Dp,
  heightDp: Dp,
  fontScale: Float,
  densityDpi: Int = 420,
  smallestScreenWidthDp: Int = widthDp.value.toInt(),
  isMultiWindow: Boolean = false,
): NextScanDisplayProfile {
  val safeW = widthDp.value.takeIf { it.isFinite() }?.coerceAtLeast(240f) ?: 411f
  val safeH = heightDp.value.takeIf { it.isFinite() }?.coerceAtLeast(240f) ?: 891f
  val safeFontScale =
    fontScale
      .takeIf { it.isFinite() }
      ?.coerceIn(BuildConfig.MIN_ADAPTIVE_FONT_SCALE, BuildConfig.MAX_ADAPTIVE_FONT_SCALE)
      ?: 1f
  // El ancho efectivo penaliza suavemente cuando el usuario amplía la fuente del sistema
  val effectiveW = safeW / safeFontScale.coerceAtLeast(1f)
  val isLandscape = safeW > safeH
  val isShortHeight = safeH < 520f

  val tier =
    when {
      effectiveW < 340f -> DisplaySizeTier.ULTRA_COMPACT
      effectiveW < 420f -> DisplaySizeTier.COMPACT
      effectiveW < 600f -> DisplaySizeTier.MEDIUM
      effectiveW < 840f -> DisplaySizeTier.EXPANDED
      else -> DisplaySizeTier.LARGE
    }

  val formFactor =
    when {
      isMultiWindow -> DeviceFormFactor.SPLIT_SCREEN
      safeW >= 840f -> DeviceFormFactor.LARGE_TABLET_OR_DESKTOP
      smallestScreenWidthDp >= 600 || (safeW >= 600f && safeH >= 520f) -> DeviceFormFactor.FOLDABLE_OR_TABLET
      isLandscape -> DeviceFormFactor.PHONE_LANDSCAPE
      safeW < 360f -> DeviceFormFactor.PHONE_SMALL
      else -> DeviceFormFactor.PHONE_STANDARD
    }

  val screenHorizontalPadding =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 8.dp
      DisplaySizeTier.COMPACT -> 12.dp
      DisplaySizeTier.MEDIUM -> 16.dp
      DisplaySizeTier.EXPANDED -> 20.dp
      DisplaySizeTier.LARGE -> 24.dp
    }

  val compactHorizontalPadding =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 4.dp
      DisplaySizeTier.COMPACT -> 6.dp
      DisplaySizeTier.MEDIUM -> 8.dp
      DisplaySizeTier.EXPANDED, DisplaySizeTier.LARGE -> 10.dp
    }

  val controlSpacing =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 2.dp
      DisplaySizeTier.COMPACT -> 4.dp
      DisplaySizeTier.MEDIUM -> 6.dp
      DisplaySizeTier.EXPANDED, DisplaySizeTier.LARGE -> 8.dp
    }

  val buttonHorizontalPadding =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 8.dp
      DisplaySizeTier.COMPACT -> 10.dp
      DisplaySizeTier.MEDIUM -> 12.dp
      DisplaySizeTier.EXPANDED, DisplaySizeTier.LARGE -> 14.dp
    }

  val iconSize =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 18.dp
      DisplaySizeTier.COMPACT -> 19.dp
      DisplaySizeTier.MEDIUM -> 20.dp
      DisplaySizeTier.EXPANDED, DisplaySizeTier.LARGE -> 22.dp
    }

  val compactIconSize =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 15.dp
      DisplaySizeTier.COMPACT -> 16.dp
      DisplaySizeTier.MEDIUM -> 17.dp
      DisplaySizeTier.EXPANDED, DisplaySizeTier.LARGE -> 18.dp
    }

  val typographyScale =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 0.88f
      DisplaySizeTier.COMPACT -> 0.95f
      DisplaySizeTier.MEDIUM, DisplaySizeTier.EXPANDED, DisplaySizeTier.LARGE -> 1.0f
    }

  val maxContentWidth =
    when (tier) {
      DisplaySizeTier.LARGE -> 1120.dp
      DisplaySizeTier.EXPANDED -> 960.dp
      else -> 720.dp
    }

  val libraryGridMinCellWidth =
    when (tier) {
      DisplaySizeTier.ULTRA_COMPACT -> 144.dp
      DisplaySizeTier.COMPACT -> 158.dp
      DisplaySizeTier.MEDIUM -> 180.dp
      DisplaySizeTier.EXPANDED -> 204.dp
      DisplaySizeTier.LARGE -> 220.dp
    }

  val maxInlineTrayHeightDp =
    when {
      isShortHeight -> 124.dp
      tier == DisplaySizeTier.ULTRA_COMPACT -> 152.dp
      else -> 184.dp
    }

  return NextScanDisplayProfile(
    windowWidthDp = safeW.dp,
    windowHeightDp = safeH.dp,
    fontScale = safeFontScale,
    densityDpi = densityDpi.coerceAtLeast(120),
    smallestScreenWidthDp = smallestScreenWidthDp.coerceAtLeast(240),
    isMultiWindow = isMultiWindow,
    effectiveWidthDp = effectiveW,
    tier = tier,
    formFactor = formFactor,
    isLandscape = isLandscape,
    isShortHeight = isShortHeight,
    screenHorizontalPadding = screenHorizontalPadding,
    compactHorizontalPadding = compactHorizontalPadding,
    controlSpacing = controlSpacing,
    buttonHorizontalPadding = buttonHorizontalPadding,
    iconSize = iconSize,
    compactIconSize = compactIconSize,
    typographyScale = typographyScale,
    maxContentWidth = maxContentWidth,
    libraryGridMinCellWidth = libraryGridMinCellWidth,
    maxInlineTrayHeightDp = maxInlineTrayHeightDp,
  )
}

/** CompositionLocal que expone el perfil de pantalla activo en todo el árbol Compose. */
val LocalNextScanDisplay = compositionLocalOf { NextScanDisplayProfile.Default }

private fun Context.findActivityOrNull(): Activity? {
  var current: Context? = this
  while (current is ContextWrapper) {
    if (current is Activity) return current
    current = current.baseContext
  }
  return current as? Activity
}

/**
 * Envuelve una raíz o diálogo a pantalla completa midiendo el espacio disponible real mediante
 * [BoxWithConstraints] e inyectando [LocalNextScanDisplay] actualizado ante giros, plegables,
 * cambios de escala de fuente y modo multiventana.
 */
@Composable
fun ProvideNextScanDisplayProfile(
  modifier: Modifier = Modifier.fillMaxSize(),
  content: @Composable () -> Unit,
) {
  val config = LocalConfiguration.current
  val density = LocalDensity.current
  val context = LocalContext.current
  val isMultiWindow =
    remember(context, config.screenWidthDp, config.screenHeightDp) {
      runCatching { context.findActivityOrNull()?.isInMultiWindowMode == true }.getOrDefault(false)
    }

  BoxWithConstraints(modifier = modifier) {
    val profile =
      remember(maxWidth, maxHeight, density.fontScale, config.densityDpi, config.smallestScreenWidthDp, isMultiWindow) {
        resolveNextScanDisplayProfile(
          widthDp = maxWidth,
          heightDp = maxHeight,
          fontScale = density.fontScale,
          densityDpi = config.densityDpi,
          smallestScreenWidthDp = config.smallestScreenWidthDp,
          isMultiWindow = isMultiWindow,
        )
      }
    CompositionLocalProvider(LocalNextScanDisplay provides profile) {
      content()
    }
  }
}
