package com.nextscan.app.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/**
 * Calcula el rectángulo exacto que ocupa una hoja/imagen renderizada con `ContentScale.Fit`
 * dentro de un contenedor de tamaño [containerSize], descontando un margen opcional [paddingPx].
 * Garantiza correspondencia 1:1 entre la vista previa táctil y las coordenadas normalizadas en Rust.
 */
internal fun computeFittedContentRect(
  containerSize: Size,
  contentWidth: Int,
  contentHeight: Int,
  paddingPx: Float = 0f,
): Rect {
  val availW = (containerSize.width - paddingPx * 2f).coerceAtLeast(1f)
  val availH = (containerSize.height - paddingPx * 2f).coerceAtLeast(1f)
  val safeW = contentWidth.coerceAtLeast(1).toFloat()
  val safeH = contentHeight.coerceAtLeast(1).toFloat()
  val scale = minOf(availW / safeW, availH / safeH)
  val drawW = safeW * scale
  val drawH = safeH * scale
  val left = (containerSize.width - drawW) * 0.5f
  val top = (containerSize.height - drawH) * 0.5f
  return Rect(left, top, left + drawW, top + drawH)
}
