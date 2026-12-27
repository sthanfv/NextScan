package com.nextscan.app.ui.components

import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import kotlin.math.hypot

/**
 * Rastreador forense de estabilidad de bordes en vivo para auto-captura y Modo Lote:
 * - Confirma estabilidad tras [requiredFrames] fotogramas consecutivos con delta `< maxCornerDelta`.
 * - En Modo Lote exige **cambio real de escena** (retirar la hoja o mover el encuadre por encima de
 *   [sceneChangeDelta]) tras cada disparo para impedir capturas duplicadas en bucle de la misma página.
 * - Expone [stabilityProgress] (`0f..1f`) para retroalimentación visual en tiempo real sobre el visor.
 */
class QuadStabilityTracker(
  private val requiredFrames: Int = DEFAULT_REQUIRED_FRAMES,
  private val maxCornerDelta: Float = DEFAULT_MAX_DELTA,
  private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
  private val sceneChangeDelta: Float = DEFAULT_SCENE_CHANGE_DELTA,
) {
  private var lastQuad: DocumentQuadModel? = null
  private var lastTriggeredQuad: DocumentQuadModel? = null
  private var waitingForNewPage: Boolean = false
  private var stableCount: Int = 0
  private var lastTriggerMs: Long = 0L

  /** Progreso normalizado (`0f..1f`) hacia el disparo automático del siguiente fotograma estable. */
  val stabilityProgress: Float
    get() =
      if (waitingForNewPage) 0f
      else (stableCount.toFloat() / requiredFrames.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

  /** Indica si el rastreador está esperando que el usuario pase a la siguiente página tras capturar. */
  val isWaitingForNextPage: Boolean
    get() = waitingForNewPage

  /** Registra un nuevo cuadrilátero detectado y devuelve `true` si alcanzó estabilidad para disparar. */
  fun record(
    quad: DocumentQuadModel?,
    nowMs: Long = System.currentTimeMillis(),
    requireSceneChangeAfterTrigger: Boolean = true,
  ): Boolean {
    if (quad == null) {
      if (waitingForNewPage) {
        // La hoja anterior salió del encuadre: rearmamos para la siguiente página del lote.
        waitingForNewPage = false
        lastTriggeredQuad = null
      }
      lastQuad = null
      stableCount = 0
      return false
    }

    if (waitingForNewPage) {
      val triggered = lastTriggeredQuad
      val movedEnough = triggered == null || maxCornerDistance(triggered, quad) >= sceneChangeDelta
      if (movedEnough) {
        waitingForNewPage = false
        lastTriggeredQuad = null
        lastQuad = quad
        stableCount = 1
      }
      return false
    }

    val prev = lastQuad
    if (prev == null) {
      lastQuad = quad
      stableCount = 1
      return false
    }
    val delta = maxCornerDistance(prev, quad)
    lastQuad = quad
    if (delta < maxCornerDelta) {
      stableCount++
    } else {
      stableCount = 1
    }
    if (stableCount >= requiredFrames && (nowMs - lastTriggerMs) >= cooldownMs) {
      lastTriggerMs = nowMs
      stableCount = 0
      if (requireSceneChangeAfterTrigger) {
        waitingForNewPage = true
        lastTriggeredQuad = quad
      }
      return true
    }
    return false
  }

  /** Rearma el rastreador tras una captura manual o al cambiar de modo. */
  fun reset() {
    lastQuad = null
    lastTriggeredQuad = null
    waitingForNewPage = false
    stableCount = 0
  }

  companion object {
    const val DEFAULT_REQUIRED_FRAMES = 3
    const val DEFAULT_MAX_DELTA = 0.025f
    const val DEFAULT_COOLDOWN_MS = 1800L
    const val DEFAULT_SCENE_CHANGE_DELTA = 0.09f

    /** Calcula la distancia euclidiana máxima entre las 4 esquinas normalizadas de dos cuadriláteros. */
    fun maxCornerDistance(a: DocumentQuadModel, b: DocumentQuadModel): Float =
      maxOf(
        hypot(a.topLeft.x - b.topLeft.x, a.topLeft.y - b.topLeft.y),
        hypot(a.topRight.x - b.topRight.x, a.topRight.y - b.topRight.y),
        hypot(a.bottomRight.x - b.bottomRight.x, a.bottomRight.y - b.bottomRight.y),
        hypot(a.bottomLeft.x - b.bottomLeft.x, a.bottomLeft.y - b.bottomLeft.y),
      )

    /** Rota un cuadrilátero normalizado del sensor CameraX según `imageInfo.rotationDegrees`. */
    fun rotateNormalizedQuad(quad: DocumentQuadModel, rotationDegrees: Int): DocumentQuadModel {
      val normDeg = ((rotationDegrees % 360) + 360) % 360
      fun rot(c: NormalizedCorner): NormalizedCorner =
        when (normDeg) {
          90 -> NormalizedCorner((1f - c.y).coerceIn(0f, 1f), c.x.coerceIn(0f, 1f))
          180 -> NormalizedCorner((1f - c.x).coerceIn(0f, 1f), (1f - c.y).coerceIn(0f, 1f))
          270 -> NormalizedCorner(c.y.coerceIn(0f, 1f), (1f - c.x).coerceIn(0f, 1f))
          else -> c
        }
      return when (normDeg) {
        90 ->
          DocumentQuadModel(
            topLeft = rot(quad.bottomLeft),
            topRight = rot(quad.topLeft),
            bottomRight = rot(quad.topRight),
            bottomLeft = rot(quad.bottomRight),
          )
        180 ->
          DocumentQuadModel(
            topLeft = rot(quad.bottomRight),
            topRight = rot(quad.bottomLeft),
            bottomRight = rot(quad.topLeft),
            bottomLeft = rot(quad.topRight),
          )
        270 ->
          DocumentQuadModel(
            topLeft = rot(quad.topRight),
            topRight = rot(quad.bottomRight),
            bottomRight = rot(quad.bottomLeft),
            bottomLeft = rot(quad.topLeft),
          )
        else -> quad
      }
    }
  }
}
