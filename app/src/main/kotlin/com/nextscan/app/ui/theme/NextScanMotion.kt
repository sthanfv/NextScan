package com.nextscan.app.ui.theme

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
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

/**
 * Sistema central de transiciones **Material 3 Shared Axis** para NextScan.
 *
 * Implementa las especificaciones oficiales de movimiento M3 (duración total `300 ms`,
 * desvanecimiento asimétrico `90 ms` salida / `210 ms` entrada con retardo de `90 ms`,
 * curvas enfatizadas y desplazamiento proporcional al contenedor) sin dependencias externas
 * y con degradación inmediata cuando el usuario desactiva animaciones en Android.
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

  /** Curva enfatizada de desaceleración M3 (entradas ágiles con asentamiento suave). */
  val EmphasizedDecelerate = CubicBezierEasing(0.2f, 0f, 0f, 1f)

  /** Curva enfatizada de aceleración M3 (salidas limpias y directas). */
  val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

  /** Calcula el desplazamiento en píxeles de forma determinista y sin desbordes. */
  fun slideOffsetPx(dimensionPx: Int, sign: Int, fraction: Float = SHARED_AXIS_SLIDE_FRACTION): Int {
    if (dimensionPx <= 0 || sign == 0) return 0
    val magnitude = (dimensionPx * fraction.coerceIn(0f, 1f)).toInt().coerceAtLeast(1)
    return if (sign > 0) magnitude else -magnitude
  }

  /**
   * Transición **Material Shared Axis X** para navegación horizontal entre vistas hermanas
   * (por ejemplo, `Documentos ↔ Escáner ↔ Editor PDF` o cambio entre lista y cuadrícula).
   */
  fun sharedAxisXTransform(
    forward: Boolean,
    reducedMotion: Boolean = false,
    clipContent: Boolean = true,
  ): ContentTransform {
    if (reducedMotion) return instantFadeTransform(clipContent)
    val enterSign = if (forward) 1 else -1
    val exitSign = -enterSign
    val enter =
      slideInHorizontally(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedDecelerate),
        initialOffsetX = { fullWidth -> slideOffsetPx(fullWidth, enterSign) },
      ) +
        fadeIn(
          animationSpec =
            tween(
              durationMillis = SHARED_AXIS_FADE_IN_MS,
              delayMillis = SHARED_AXIS_FADE_IN_DELAY_MS,
              easing = EmphasizedDecelerate,
            ),
        )
    val exit =
      slideOutHorizontally(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedAccelerate),
        targetOffsetX = { fullWidth -> slideOffsetPx(fullWidth, exitSign) },
      ) +
        fadeOut(
          animationSpec = tween(durationMillis = SHARED_AXIS_FADE_OUT_MS, easing = EmphasizedAccelerate),
        )
    return ContentTransform(
      targetContentEnter = enter,
      initialContentExit = exit,
      sizeTransform = SizeTransform(clip = clipContent),
    )
  }

  /**
   * Transición **Material Shared Axis Y** para intercambios verticales contextuales
   * (por ejemplo, banner de retoma ↔ aviso óptico en cámara).
   */
  fun sharedAxisYTransform(
    forward: Boolean,
    reducedMotion: Boolean = false,
    clipContent: Boolean = false,
  ): ContentTransform {
    if (reducedMotion) return instantFadeTransform(clipContent)
    val enterSign = if (forward) 1 else -1
    val exitSign = -enterSign
    val enter =
      slideInVertically(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedDecelerate),
        initialOffsetY = { fullHeight -> slideOffsetPx(fullHeight, enterSign, SHARED_AXIS_Y_SLIDE_FRACTION) },
      ) +
        fadeIn(
          animationSpec =
            tween(
              durationMillis = SHARED_AXIS_FADE_IN_MS,
              delayMillis = SHARED_AXIS_FADE_IN_DELAY_MS,
              easing = EmphasizedDecelerate,
            ),
        )
    val exit =
      slideOutVertically(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedAccelerate),
        targetOffsetY = { fullHeight -> slideOffsetPx(fullHeight, exitSign, SHARED_AXIS_Y_SLIDE_FRACTION) },
      ) +
        fadeOut(
          animationSpec = tween(durationMillis = SHARED_AXIS_FADE_OUT_MS, easing = EmphasizedAccelerate),
        )
    return ContentTransform(
      targetContentEnter = enter,
      initialContentExit = exit,
      sizeTransform = SizeTransform(clip = clipContent),
    )
  }

  /**
   * Transición **Material Shared Axis Z** para cambios de profundidad o estado estructural
   * (por ejemplo, estado vacío ↔ lista, permiso ↔ visor de cámara, contador ↔ miniatura de lote).
   */
  fun sharedAxisZTransform(
    forward: Boolean,
    reducedMotion: Boolean = false,
    clipContent: Boolean = true,
  ): ContentTransform {
    if (reducedMotion) return instantFadeTransform(clipContent)
    val enterInitialScale = if (forward) SHARED_AXIS_Z_SCALE_SMALL else SHARED_AXIS_Z_SCALE_LARGE
    val exitTargetScale = if (forward) SHARED_AXIS_Z_SCALE_LARGE else SHARED_AXIS_Z_SCALE_SMALL
    val enter =
      scaleIn(
        initialScale = enterInitialScale,
        transformOrigin = TransformOrigin.Center,
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedDecelerate),
      ) +
        fadeIn(
          animationSpec =
            tween(
              durationMillis = SHARED_AXIS_FADE_IN_MS,
              delayMillis = SHARED_AXIS_FADE_IN_DELAY_MS,
              easing = EmphasizedDecelerate,
            ),
        )
    val exit =
      scaleOut(
        targetScale = exitTargetScale,
        transformOrigin = TransformOrigin.Center,
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedAccelerate),
      ) +
        fadeOut(
          animationSpec = tween(durationMillis = SHARED_AXIS_FADE_OUT_MS, easing = EmphasizedAccelerate),
        )
    return ContentTransform(
      targetContentEnter = enter,
      initialContentExit = exit,
      sizeTransform = SizeTransform(clip = clipContent),
    )
  }

  /** Entrada Shared Axis Y para `AnimatedVisibility` (barras, banners y tira de lote). */
  fun sharedAxisYEnter(
    fromBottom: Boolean = true,
    expandLayout: Boolean = true,
    reducedMotion: Boolean = false,
  ): EnterTransition {
    if (reducedMotion) return fadeIn(animationSpec = tween(durationMillis = 0))
    val slide =
      slideInVertically(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedDecelerate),
        initialOffsetY = { h -> slideOffsetPx(h, if (fromBottom) 1 else -1, SHARED_AXIS_Y_SLIDE_FRACTION) },
      )
    val fade = fadeIn(animationSpec = tween(SHARED_AXIS_FADE_IN_MS, easing = EmphasizedDecelerate))
    return if (expandLayout) {
      expandVertically(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedDecelerate),
        expandFrom = if (fromBottom) Alignment.Bottom else Alignment.Top,
      ) + slide + fade
    } else {
      slide + fade
    }
  }

  /** Salida Shared Axis Y para `AnimatedVisibility` (barras, banners y tira de lote). */
  fun sharedAxisYExit(
    toTop: Boolean = true,
    shrinkLayout: Boolean = true,
    reducedMotion: Boolean = false,
  ): ExitTransition {
    if (reducedMotion) return fadeOut(animationSpec = tween(durationMillis = 0))
    val slide =
      slideOutVertically(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedAccelerate),
        targetOffsetY = { h -> slideOffsetPx(h, if (toTop) -1 else 1, SHARED_AXIS_Y_SLIDE_FRACTION) },
      )
    val fade = fadeOut(animationSpec = tween(SHARED_AXIS_FADE_OUT_MS, easing = EmphasizedAccelerate))
    return if (shrinkLayout) {
      shrinkVertically(
        animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedAccelerate),
        shrinkTowards = if (toTop) Alignment.Top else Alignment.Bottom,
      ) + slide + fade
    } else {
      slide + fade
    }
  }

  /** Entrada Shared Axis Z para `AnimatedVisibility` (FAB y superposición de cámara). */
  fun sharedAxisZEnter(reducedMotion: Boolean = false): EnterTransition {
    if (reducedMotion) return fadeIn(animationSpec = tween(durationMillis = 0))
    return scaleIn(
      initialScale = SHARED_AXIS_Z_SCALE_SMALL,
      transformOrigin = TransformOrigin.Center,
      animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = EmphasizedDecelerate),
    ) + fadeIn(animationSpec = tween(SHARED_AXIS_FADE_IN_MS, easing = EmphasizedDecelerate))
  }

  /** Salida Shared Axis Z para `AnimatedVisibility` (FAB y superposición de cámara). */
  fun sharedAxisZExit(reducedMotion: Boolean = false): ExitTransition {
    if (reducedMotion) return fadeOut(animationSpec = tween(durationMillis = 0))
    return scaleOut(
      targetScale = SHARED_AXIS_Z_SCALE_SMALL,
      transformOrigin = TransformOrigin.Center,
      animationSpec = tween(SHARED_AXIS_FADE_OUT_MS, easing = EmphasizedAccelerate),
    ) + fadeOut(animationSpec = tween(SHARED_AXIS_FADE_OUT_MS, easing = EmphasizedAccelerate))
  }

  private fun instantFadeTransform(clipContent: Boolean): ContentTransform =
    ContentTransform(
      targetContentEnter = fadeIn(animationSpec = tween(durationMillis = 0)),
      initialContentExit = fadeOut(animationSpec = tween(durationMillis = 0)),
      sizeTransform = SizeTransform(clip = clipContent),
    )
}

/**
 * Consulta la preferencia de accesibilidad del sistema (`ANIMATOR_DURATION_SCALE == 0f`) para
 * sustituir deslizamientos y escalas por cambios instantáneos cuando el usuario reduce el movimiento.
 */
@Composable
fun rememberReducedMotionEnabled(): Boolean {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  fun readScaleZero(): Boolean =
    runCatching {
      Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
      ) == 0f
    }.getOrDefault(false)

  var reduced by remember(context) { mutableStateOf(readScaleZero()) }
  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        reduced = readScaleZero()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  return reduced
}
