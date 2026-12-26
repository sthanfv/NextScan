package com.nextscan.app.ui.components

import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NormalizedCorner
import kotlin.math.hypot

/**
 * Rastreador de estabilidad de bordes en vivo: confirma auto-captura solo cuando 3 fotogramas
 * consecutivos mantienen una variación máxima menor a `0.025` en todas las esquinas y respeta
 * una pausa mínima (`cooldownMs`) para evitar disparos duplicados.
 */
class QuadStabilityTracker(
  private val requiredFrames: Int = DEFAULT_REQUIRED_FRAMES,
  private val maxCornerDelta: Float = DEFAULT_MAX_DELTA,
  private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
  private var lastQuad: DocumentQuadModel? = null
  private var stableCount: Int = 0
  private var lastTriggerMs: Long = 0L

  /** Registra un nuevo cuadrilátero detectado y devuelve `true` si alcanzó estabilidad para disparar. */
  fun record(quad: DocumentQuadModel?, nowMs: Long = System.currentTimeMillis()): Boolean {
    if (quad == null) {
      reset()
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
      return true
    }
    return false
  }

  /** Reinicia el contador de estabilidad (por ejemplo al cambiar de modo o capturar manualmente). */
  fun reset() {
    lastQuad = null
    stableCount = 0
  }

  companion object {
    const val DEFAULT_REQUIRED_FRAMES = 3
    const val DEFAULT_MAX_DELTA = 0.025f
    const val DEFAULT_COOLDOWN_MS = 1800L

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
