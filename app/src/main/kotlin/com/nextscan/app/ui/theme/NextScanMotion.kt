package com.nextscan.app.ui.theme

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextscan.app.core.MemoryGuard

/**
 * Nivel adaptativo de movimiento Material 3 según accesibilidad y capacidad del dispositivo:
 * - [FULL]: perfil M3 completo (`300 ms`, desplazamiento `12 %`).
 * - [LOW_END]: perfil ligero GPU para gama baja, RAM ajustada o ahorro de batería (`180 ms`,
 *   recorrido `6 %`, sin reflow vertical ni `SizeTransform` redundante).
 * - [INSTANT]: transiciones instantáneas cuando el usuario desactiva animaciones en Android.
 */
enum class MotionPerformanceTier {
  FULL,
  LOW_END,
  INSTANT,
}

private data class AxisMotionParams(
  val durationMs: Int,
  val fadeOutMs: Int,
  val fadeInMs: Int,
  val fadeInDelayMs: Int,
  val slideXFraction: Float,
  val slideYFraction: Float,
  val zScaleSmall: Float,
  val zScaleLarge: Float,
)

/**
 * Sistema central de transiciones **Material 3 Shared Axis** para NextScan.
 *
 * Implementa las especificaciones oficiales de movimiento M3 (`300 ms`, fade asimétrico `90/210 ms`,
 * curvas enfatizadas y desplazamiento proporcional) con perfil optimizado [MotionPerformanceTier.LOW_END]
 * para dispositivos de gama baja y degradación instantánea ante `ANIMATOR_DURATION_SCALE == 0f`.
 */
object NextScanMotion {
  /** Duración estándar M3 para transiciones Shared Axis (`300 ms`). */
  const val SHARED_AXIS_DURATION_MS = 300

  /** Duración de salida rápida M3 para evitar superposición de texto (`90 ms`). */
  const val SHARED_AXIS_FADE_OUT_MS = 90

  /** Duración de entrada M3 tras despejar el contenido saliente (`210 ms`). */
  const val SHARED_AXIS_FADE_IN_MS = 210

  /** Retardo de entrada M3 sincronizado con el final del fade-out (`90 ms`). */
  const val SHARED_AXIS_FADE_IN_DELAY_MS = 90

  /** Desplazamiento relativo al tamaño del contenedor (`12 %`) para escalar de `320 dp` a tablets. */
  const val SHARED_AXIS_SLIDE_FRACTION = 0.12f

  /** Desplazamiento vertical sutil para banners, barras contextuales y avisos (`25 %`). */
  const val SHARED_AXIS_Y_SLIDE_FRACTION = 0.25f

  /** Escala reducida en entrada/salida para Shared Axis Z (`0.92f`). */
  const val SHARED_AXIS_Z_SCALE_SMALL = 0.92f

  /** Escala expandida en salida/entrada para Shared Axis Z (`1.06f`). */
  const val SHARED_AXIS_Z_SCALE_LARGE = 1.06f

  /** Duración compacta para gama baja / ahorro de energía (`180 ms`). */
  const val LOW_END_SHARED_AXIS_DURATION_MS = 180

  /** Duración de fade-out en gama baja (`55 ms`). */
  const val LOW_END_SHARED_AXIS_FADE_OUT_MS = 55

  /** Duración de fade-in en gama baja (`125 ms`). */
  const val LOW_END_SHARED_AXIS_FADE_IN_MS = 125

  /** Retardo de fade-in en gama baja sincronizado con el fade-out (`55 ms`). */
  const val LOW_END_SHARED_AXIS_FADE_IN_DELAY_MS = 55

  /** Desplazamiento horizontal reducido en gama baja (`6 %`) para minimizar sobrepintado GPU. */
  const val LOW_END_SHARED_AXIS_SLIDE_FRACTION = 0.06f

  /** Desplazamiento vertical reducido en gama baja (`12 %`). */
  const val LOW_END_SHARED_AXIS_Y_SLIDE_FRACTION = 0.12f

  /** Escala reducida suave en Shared Axis Z para gama baja (`0.96f`). */
  const val LOW_END_SHARED_AXIS_Z_SCALE_SMALL = 0.96f

  /** Escala expandida suave en Shared Axis Z para gama baja (`1.03f`). */
  const val LOW_END_SHARED_AXIS_Z_SCALE_LARGE = 1.03f

  /** Curva enfatizada de desaceleración M3 (entradas ágiles con asentamiento suave). */
  val EmphasizedDecelerate = CubicBezierEasing(0.2f, 0f, 0f, 1f)

  /** Curva enfatizada de aceleración M3 (salidas limpias y directas). */
  val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

  private val FULL_PARAMS =
    AxisMotionParams(
      SHARED_AXIS_DURATION_MS, SHARED_AXIS_FADE_OUT_MS, SHARED_AXIS_FADE_IN_MS, SHARED_AXIS_FADE_IN_DELAY_MS,
      SHARED_AXIS_SLIDE_FRACTION, SHARED_AXIS_Y_SLIDE_FRACTION, SHARED_AXIS_Z_SCALE_SMALL, SHARED_AXIS_Z_SCALE_LARGE,
    )

  private val LOW_END_PARAMS =
    AxisMotionParams(
      LOW_END_SHARED_AXIS_DURATION_MS, LOW_END_SHARED_AXIS_FADE_OUT_MS, LOW_END_SHARED_AXIS_FADE_IN_MS, LOW_END_SHARED_AXIS_FADE_IN_DELAY_MS,
      LOW_END_SHARED_AXIS_SLIDE_FRACTION, LOW_END_SHARED_AXIS_Y_SLIDE_FRACTION, LOW_END_SHARED_AXIS_Z_SCALE_SMALL, LOW_END_SHARED_AXIS_Z_SCALE_LARGE,
    )

  /** Resuelve de forma determinista el nivel de movimiento según accesibilidad y hardware. */
  fun resolvePerformanceTier(
    isAnimatorScaleZero: Boolean,
    isLowRamTier: Boolean,
    isPowerSaveMode: Boolean,
  ): MotionPerformanceTier =
    when {
      isAnimatorScaleZero -> MotionPerformanceTier.INSTANT
      isLowRamTier || isPowerSaveMode -> MotionPerformanceTier.LOW_END
      else -> MotionPerformanceTier.FULL
    }

  /** Duración efectiva de la transición en milisegundos según el nivel de rendimiento. */
  fun transitionDurationMs(tier: MotionPerformanceTier): Long =
    when (tier) {
      MotionPerformanceTier.INSTANT -> 0L
      MotionPerformanceTier.LOW_END -> LOW_END_SHARED_AXIS_DURATION_MS.toLong()
      MotionPerformanceTier.FULL -> SHARED_AXIS_DURATION_MS.toLong()
    }

  /** Calcula el desplazamiento en píxeles de forma determinista y sin desbordes. */
  fun slideOffsetPx(dimensionPx: Int, sign: Int, fraction: Float = SHARED_AXIS_SLIDE_FRACTION): Int {
    if (dimensionPx <= 0 || sign == 0) return 0
    val magnitude = (dimensionPx * fraction.coerceIn(0f, 1f)).toInt().coerceAtLeast(1)
    return if (sign > 0) magnitude else -magnitude
  }

  /**
   * Transición **Material Shared Axis X** para navegación horizontal entre vistas hermanas
   * (`Documentos ↔ Escáner ↔ Editor PDF` o lista ↔ cuadrícula). En contenedores de tamaño fijo
   * pasar `useSizeTransform = false` evita re-mediciones por fotograma.
   */
  fun sharedAxisXTransform(
    forward: Boolean,
    reducedMotion: Boolean = false,
    clipContent: Boolean = true,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
    useSizeTransform: Boolean = true,
  ): ContentTransform {
    val tier = effectiveTier(reducedMotion, performanceTier)
    if (tier == MotionPerformanceTier.INSTANT) return instantFadeTransform(clipContent, useSizeTransform)
    val p = paramsFor(tier)
    val enterSign = if (forward) 1 else -1
    val exitSign = -enterSign
    val enter =
      slideInHorizontally(tween(p.durationMs, easing = EmphasizedDecelerate)) { slideOffsetPx(it, enterSign, p.slideXFraction) } +
        fadeIn(tween(p.fadeInMs, delayMillis = p.fadeInDelayMs, easing = EmphasizedDecelerate))
    val exit =
      slideOutHorizontally(tween(p.durationMs, easing = EmphasizedAccelerate)) { slideOffsetPx(it, exitSign, p.slideXFraction) } +
        fadeOut(tween(p.fadeOutMs, easing = EmphasizedAccelerate))
    return ContentTransform(enter, exit, sizeTransform = if (useSizeTransform) SizeTransform(clip = clipContent) else null)
  }

  /** Transición **Material Shared Axis Y** para intercambios verticales contextuales. */
  fun sharedAxisYTransform(
    forward: Boolean,
    reducedMotion: Boolean = false,
    clipContent: Boolean = false,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
    useSizeTransform: Boolean = true,
  ): ContentTransform {
    val tier = effectiveTier(reducedMotion, performanceTier)
    if (tier == MotionPerformanceTier.INSTANT) return instantFadeTransform(clipContent, useSizeTransform)
    val p = paramsFor(tier)
    val enterSign = if (forward) 1 else -1
    val exitSign = -enterSign
    val enter =
      slideInVertically(tween(p.durationMs, easing = EmphasizedDecelerate)) { slideOffsetPx(it, enterSign, p.slideYFraction) } +
        fadeIn(tween(p.fadeInMs, delayMillis = p.fadeInDelayMs, easing = EmphasizedDecelerate))
    val exit =
      slideOutVertically(tween(p.durationMs, easing = EmphasizedAccelerate)) { slideOffsetPx(it, exitSign, p.slideYFraction) } +
        fadeOut(tween(p.fadeOutMs, easing = EmphasizedAccelerate))
    return ContentTransform(enter, exit, sizeTransform = if (useSizeTransform) SizeTransform(clip = clipContent) else null)
  }

  /** Transición **Material Shared Axis Z** para cambios de profundidad o estado estructural. */
  fun sharedAxisZTransform(
    forward: Boolean,
    reducedMotion: Boolean = false,
    clipContent: Boolean = true,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
    useSizeTransform: Boolean = true,
  ): ContentTransform {
    val tier = effectiveTier(reducedMotion, performanceTier)
    if (tier == MotionPerformanceTier.INSTANT) return instantFadeTransform(clipContent, useSizeTransform)
    val p = paramsFor(tier)
    val enterScale = if (forward) p.zScaleSmall else p.zScaleLarge
    val exitScale = if (forward) p.zScaleLarge else p.zScaleSmall
    val enter =
      scaleIn(tween(p.durationMs, easing = EmphasizedDecelerate), initialScale = enterScale, transformOrigin = TransformOrigin.Center) +
        fadeIn(tween(p.fadeInMs, delayMillis = p.fadeInDelayMs, easing = EmphasizedDecelerate))
    val exit =
      scaleOut(tween(p.durationMs, easing = EmphasizedAccelerate), targetScale = exitScale, transformOrigin = TransformOrigin.Center) +
        fadeOut(tween(p.fadeOutMs, easing = EmphasizedAccelerate))
    return ContentTransform(enter, exit, sizeTransform = if (useSizeTransform) SizeTransform(clip = clipContent) else null)
  }

  /** Entrada Shared Axis Y para `AnimatedVisibility` (sin reflow `expandVertically` en gama baja). */
  fun sharedAxisYEnter(
    fromBottom: Boolean = true,
    expandLayout: Boolean = true,
    reducedMotion: Boolean = false,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
  ): EnterTransition {
    val tier = effectiveTier(reducedMotion, performanceTier)
    if (tier == MotionPerformanceTier.INSTANT) return fadeIn(tween(0))
    val p = paramsFor(tier)
    val slide = slideInVertically(tween(p.durationMs, easing = EmphasizedDecelerate)) { slideOffsetPx(it, if (fromBottom) 1 else -1, p.slideYFraction) }
    val fade = fadeIn(tween(p.fadeInMs, easing = EmphasizedDecelerate))
    return if (expandLayout && tier == MotionPerformanceTier.FULL) {
      expandVertically(tween(p.durationMs, easing = EmphasizedDecelerate), expandFrom = if (fromBottom) Alignment.Bottom else Alignment.Top) + slide + fade
    } else {
      slide + fade
    }
  }

  /** Salida Shared Axis Y para `AnimatedVisibility` (sin reflow `shrinkVertically` en gama baja). */
  fun sharedAxisYExit(
    toTop: Boolean = true,
    shrinkLayout: Boolean = true,
    reducedMotion: Boolean = false,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
  ): ExitTransition {
    val tier = effectiveTier(reducedMotion, performanceTier)
    if (tier == MotionPerformanceTier.INSTANT) return fadeOut(tween(0))
    val p = paramsFor(tier)
    val slide = slideOutVertically(tween(p.durationMs, easing = EmphasizedAccelerate)) { slideOffsetPx(it, if (toTop) -1 else 1, p.slideYFraction) }
    val fade = fadeOut(tween(p.fadeOutMs, easing = EmphasizedAccelerate))
    return if (shrinkLayout && tier == MotionPerformanceTier.FULL) {
      shrinkVertically(tween(p.durationMs, easing = EmphasizedAccelerate), shrinkTowards = if (toTop) Alignment.Top else Alignment.Bottom) + slide + fade
    } else {
      slide + fade
    }
  }

  /** Entrada Shared Axis Z para `AnimatedVisibility` (FAB y superposición de cámara). */
  fun sharedAxisZEnter(
    reducedMotion: Boolean = false,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
  ): EnterTransition {
    val tier = effectiveTier(reducedMotion, performanceTier)
    if (tier == MotionPerformanceTier.INSTANT) return fadeIn(tween(0))
    val p = paramsFor(tier)
    return scaleIn(tween(p.durationMs, easing = EmphasizedDecelerate), initialScale = p.zScaleSmall, transformOrigin = TransformOrigin.Center) +
      fadeIn(tween(p.fadeInMs, easing = EmphasizedDecelerate))
  }

  /** Salida Shared Axis Z para `AnimatedVisibility` (FAB y superposición de cámara). */
  fun sharedAxisZExit(
    reducedMotion: Boolean = false,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
  ): ExitTransition {
    val tier = effectiveTier(reducedMotion, performanceTier)
    if (tier == MotionPerformanceTier.INSTANT) return fadeOut(tween(0))
    val p = paramsFor(tier)
    return scaleOut(tween(p.fadeOutMs, easing = EmphasizedAccelerate), targetScale = p.zScaleSmall, transformOrigin = TransformOrigin.Center) +
      fadeOut(tween(p.fadeOutMs, easing = EmphasizedAccelerate))
  }

  /** Amortiguación de resorte espacial M3 para entrada suave del panel lateral de capas. */
  const val SIDE_DRAWER_ENTER_DAMPING = 0.82f

  /** Rigidez de resorte espacial M3 para entrada orgánica del panel lateral de capas. */
  const val SIDE_DRAWER_ENTER_STIFFNESS = Spring.StiffnessMediumLow

  /** Rigidez de resorte críticamente amortiguado para cierre ágil del panel lateral de capas. */
  const val SIDE_DRAWER_EXIT_STIFFNESS = Spring.StiffnessMedium

  /** Entrada con resorte suave Material Motion para paneles laterales flotantes. */
  fun sideDrawerSpringEnter(
    reducedMotion: Boolean = false,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
  ): EnterTransition =
    when (effectiveTier(reducedMotion, performanceTier)) {
      MotionPerformanceTier.INSTANT -> fadeIn(tween(0))
      MotionPerformanceTier.LOW_END ->
        slideInHorizontally(spring(Spring.DampingRatioNoBouncy, SIDE_DRAWER_EXIT_STIFFNESS)) { it / 2 } +
          fadeIn(tween(110, easing = EmphasizedDecelerate))
      MotionPerformanceTier.FULL ->
        slideInHorizontally(spring(SIDE_DRAWER_ENTER_DAMPING, SIDE_DRAWER_ENTER_STIFFNESS)) { it } +
          scaleIn(spring(0.86f, SIDE_DRAWER_ENTER_STIFFNESS), initialScale = 0.96f, transformOrigin = TransformOrigin(1f, 0.5f)) +
          fadeIn(tween(160, easing = EmphasizedDecelerate))
    }

  /** Salida con resorte suave Material Motion para paneles laterales flotantes. */
  fun sideDrawerSpringExit(
    reducedMotion: Boolean = false,
    performanceTier: MotionPerformanceTier = defaultTier(reducedMotion),
  ): ExitTransition =
    when (effectiveTier(reducedMotion, performanceTier)) {
      MotionPerformanceTier.INSTANT -> fadeOut(tween(0))
      MotionPerformanceTier.LOW_END ->
        slideOutHorizontally(tween(130, easing = EmphasizedAccelerate)) { it / 2 } +
          fadeOut(tween(90, easing = EmphasizedAccelerate))
      MotionPerformanceTier.FULL ->
        slideOutHorizontally(spring(Spring.DampingRatioNoBouncy, SIDE_DRAWER_EXIT_STIFFNESS)) { it } +
          scaleOut(tween(150, easing = EmphasizedAccelerate), targetScale = 0.97f, transformOrigin = TransformOrigin(1f, 0.5f)) +
          fadeOut(tween(130, easing = EmphasizedAccelerate))
    }

  private fun paramsFor(tier: MotionPerformanceTier): AxisMotionParams =
    if (tier == MotionPerformanceTier.LOW_END) LOW_END_PARAMS else FULL_PARAMS

  private fun defaultTier(reducedMotion: Boolean): MotionPerformanceTier =
    if (reducedMotion) MotionPerformanceTier.INSTANT else MotionPerformanceTier.FULL

  private fun effectiveTier(reducedMotion: Boolean, performanceTier: MotionPerformanceTier): MotionPerformanceTier =
    if (reducedMotion) MotionPerformanceTier.INSTANT else performanceTier

  private fun instantFadeTransform(clipContent: Boolean, useSizeTransform: Boolean): ContentTransform =
    ContentTransform(fadeIn(tween(0)), fadeOut(tween(0)), sizeTransform = if (useSizeTransform) SizeTransform(clip = clipContent) else null)
}

/**
 * Evalúa el nivel de rendimiento de animaciones combinando accesibilidad del sistema
 * (`ANIMATOR_DURATION_SCALE == 0f`), perfil de memoria ([MemoryGuard]) y modo ahorro de energía,
 * actualizándose automáticamente al regresar en `ON_RESUME`.
 */
@Composable
fun rememberMotionPerformanceTier(): MotionPerformanceTier {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val isLowRamTier = remember(context) { MemoryGuard.evaluateProfile(context).isLowRamTier }

  fun readTier(): MotionPerformanceTier {
    val scaleZero = readAnimatorScaleZero(context)
    val powerSave = runCatching { (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true }.getOrDefault(false)
    return NextScanMotion.resolvePerformanceTier(scaleZero, isLowRamTier, powerSave)
  }

  var tier by remember(context, isLowRamTier) { mutableStateOf(readTier()) }
  DisposableEffect(lifecycleOwner, context, isLowRamTier) {
    val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) tier = readTier() }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  return tier
}

/**
 * Consulta la preferencia de accesibilidad del sistema (`ANIMATOR_DURATION_SCALE == 0f`) para
 * sustituir deslizamientos y escalas por cambios instantáneos cuando el usuario reduce el movimiento.
 */
@Composable
fun rememberReducedMotionEnabled(): Boolean {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var reduced by remember(context) { mutableStateOf(readAnimatorScaleZero(context)) }
  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) reduced = readAnimatorScaleZero(context) }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  return reduced
}

private fun readAnimatorScaleZero(context: Context): Boolean =
  runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
