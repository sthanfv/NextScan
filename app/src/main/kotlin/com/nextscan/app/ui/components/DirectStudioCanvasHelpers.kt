package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.NextScanStrings
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/** Tipo de tirador de borde o esquina manipulado directamente sobre la hoja. */
internal enum class LayerResizeHandle {
  TOP_LEFT,
  TOP_RIGHT,
  BOTTOM_LEFT,
  BOTTOM_RIGHT,
  LEFT_EDGE,
  RIGHT_EDGE,
}

/** Rectángulo normalizado (`0..1`) resultante de redimensionar desde cualquier borde o esquina. */
internal data class NormalizedBounds(
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
)

/**
 * Calcula los nuevos límites normalizados al arrastrar cualquiera de las 4 esquinas o 2 bordes
 * laterales, manteniendo anclado el lado opuesto y respetando márgenes y tamaños mínimos seguros.
 */
internal fun computeEdgeOrCornerResize(
  start: NormalizedBounds,
  handle: LayerResizeHandle,
  dxNorm: Float,
  dyNorm: Float,
): NormalizedBounds {
  val minW = 0.08f
  val minH = 0.022f
  val minEdge = 0.005f
  val maxEdge = 0.995f
  val startRight = (start.xNorm + start.widthNorm).coerceAtMost(maxEdge)
  val startBottom = (start.yNorm + start.heightNorm).coerceAtMost(maxEdge)

  var left = start.xNorm
  var top = start.yNorm
  var right = startRight
  var bottom = startBottom

  when (handle) {
    LayerResizeHandle.LEFT_EDGE -> {
      left = (start.xNorm + dxNorm).coerceIn(minEdge, (startRight - minW).coerceAtLeast(minEdge))
    }
    LayerResizeHandle.RIGHT_EDGE -> {
      right = (startRight + dxNorm).coerceIn((start.xNorm + minW).coerceAtMost(maxEdge), maxEdge)
    }
    LayerResizeHandle.TOP_LEFT -> {
      left = (start.xNorm + dxNorm).coerceIn(minEdge, (startRight - minW).coerceAtLeast(minEdge))
      top = (start.yNorm + dyNorm).coerceIn(minEdge, (startBottom - minH).coerceAtLeast(minEdge))
    }
    LayerResizeHandle.TOP_RIGHT -> {
      right = (startRight + dxNorm).coerceIn((start.xNorm + minW).coerceAtMost(maxEdge), maxEdge)
      top = (start.yNorm + dyNorm).coerceIn(minEdge, (startBottom - minH).coerceAtLeast(minEdge))
    }
    LayerResizeHandle.BOTTOM_LEFT -> {
      left = (start.xNorm + dxNorm).coerceIn(minEdge, (startRight - minW).coerceAtLeast(minEdge))
      bottom = (startBottom + dyNorm).coerceIn((start.yNorm + minH).coerceAtMost(maxEdge), maxEdge)
    }
    LayerResizeHandle.BOTTOM_RIGHT -> {
      right = (startRight + dxNorm).coerceIn((start.xNorm + minW).coerceAtMost(maxEdge), maxEdge)
      bottom = (startBottom + dyNorm).coerceIn((start.yNorm + minH).coerceAtMost(maxEdge), maxEdge)
    }
  }
  return NormalizedBounds(
    xNorm = left,
    yNorm = top,
    widthNorm = (right - left).coerceAtLeast(minW),
    heightNorm = (bottom - top).coerceAtLeast(minH),
  )
}

/**
 * Convierte un toque de pantalla en el contenedor del lienzo (considerando zoom y paneo activos)
 * a coordenadas normalizadas `(xNorm, yNorm)` dentro de la hoja PDF, o `null` si cayó fuera.
 */
internal fun screenOffsetToNormalizedPagePoint(
  screenOffset: Offset,
  fittedRect: Rect,
  viewport: IntSize,
  zoom: Float,
  panX: Float,
  panY: Float,
): Offset? {
  if (viewport.width <= 0 || viewport.height <= 0 || fittedRect.width <= 1f || fittedRect.height <= 1f) return null
  val safeZoom = zoom.coerceAtLeast(0.5f)
  val cx = viewport.width * 0.5f
  val cy = viewport.height * 0.5f
  val canvasX = cx + (screenOffset.x - cx - panX) / safeZoom
  val canvasY = cy + (screenOffset.y - cy - panY) / safeZoom
  if (canvasX < fittedRect.left || canvasX > fittedRect.right || canvasY < fittedRect.top || canvasY > fittedRect.bottom) {
    return null
  }
  return Offset(
    x = ((canvasX - fittedRect.left) / fittedRect.width).coerceIn(0.02f, 0.94f),
    y = ((canvasY - fittedRect.top) / fittedRect.height).coerceIn(0.02f, 0.92f),
  )
}

/**
 * Controles discretos durante la edición en línea activa: permiten arrastrar el bloque desde su
 * asa superior y ajustar el ancho de ajuste de línea en vivo sin cerrar el teclado virtual.
 */
@Composable
internal fun ComposerInlineLiveHandles(
  layer: PageComposerLayer.TextBox,
  fittedRect: Rect,
  primary: Color,
  onBeginMove: () -> Unit,
  onMoveDeltaPx: (Float, Float) -> Unit,
  onBeginRightResize: () -> Unit,
  onRightResizeDeltaPx: (Float) -> Unit,
  onEndGesture: () -> Unit,
) {
  val density = LocalDensity.current
  val leftPx = fittedRect.left + layer.xNorm * fittedRect.width
  val topPx = fittedRect.top + layer.yNorm * fittedRect.height
  val widthPx = (fittedRect.width * layer.widthNorm).coerceAtLeast(24f)
  val heightPx = (fittedRect.height * layer.heightNorm).coerceAtLeast(16f)
  val hitPx = with(density) { 48.dp.toPx() }
  val hitHalfPx = hitPx * 0.5f
  val gripOffsetPx = with(density) { 18.dp.toPx() }

  val latestBeginMove by rememberUpdatedState(onBeginMove)
  val latestMoveDelta by rememberUpdatedState(onMoveDeltaPx)
  val latestBeginResize by rememberUpdatedState(onBeginRightResize)
  val latestResizeDelta by rememberUpdatedState(onRightResizeDeltaPx)
  val latestEnd by rememberUpdatedState(onEndGesture)

  Box(modifier = Modifier.zIndex(1002f)) {
    // Asa superior táctil (48 dp) para deslizar el bloque mientras se escribe en vivo
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier
          .offset {
            IntOffset(
              (leftPx + widthPx * 0.5f - hitHalfPx).roundToInt(),
              (topPx - gripOffsetPx - hitHalfPx).coerceAtLeast(0f).roundToInt(),
            )
          }
          .size(48.dp)
          .testTag("manija_mover_inline")
          .pointerInput(layer.id) {
            detectDragGestures(
              onDragStart = { latestBeginMove() },
              onDragEnd = { latestEnd() },
              onDragCancel = { latestEnd() },
              onDrag = { change, drag ->
                change.consume()
                latestMoveDelta(drag.x, drag.y)
              },
            )
          },
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = primary,
        contentColor = Color.White,
        shadowElevation = 4.dp,
        border = BorderStroke(1.2.dp, Color.White),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Rounded.DragIndicator,
            contentDescription = tr("Mover texto en vivo", "Move text live"),
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }

    // Tirador lateral derecho (48 dp) para reajustar el margen de ajuste de línea en tiempo real
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier
          .offset {
            IntOffset(
              (leftPx + widthPx - hitHalfPx).roundToInt(),
              (topPx + heightPx * 0.5f - hitHalfPx).roundToInt(),
            )
          }
          .size(48.dp)
          .testTag("manija_ancho_inline")
          .pointerInput(layer.id) {
            detectDragGestures(
              onDragStart = { latestBeginResize() },
              onDragEnd = { latestEnd() },
              onDragCancel = { latestEnd() },
              onDrag = { change, drag ->
                change.consume()
                latestResizeDelta(drag.x)
              },
            )
          },
    ) {
      Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color.White,
        shadowElevation = 3.dp,
        border = BorderStroke(1.8.dp, primary),
        modifier = Modifier.size(width = 8.dp, height = 24.dp),
      ) {}
    }
  }
}

/**
 * Muestra la hoja en blanco de carga mientras se renderiza la miniatura PDF del compositor,
 * evitando destellos oscuros y manteniendo [DirectStudioCanvas] por debajo de 400 líneas.
 */
@Composable
internal fun PageCanvasLoadingPlaceholder(
  fittedRect: Rect,
  primary: Color,
  strings: NextScanStrings,
) {
  val density = LocalDensity.current
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .zIndex(-1f)
        .offset { IntOffset(fittedRect.left.roundToInt(), fittedRect.top.roundToInt()) }
        .size(with(density) { fittedRect.width.toDp() }, with(density) { fittedRect.height.toDp() })
        .background(Color.White, RoundedCornerShape(2.dp)),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
      CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp, color = primary)
      Text(
        text = strings.tr("Preparando hoja…", "Preparing page…"),
        style = MaterialTheme.typography.labelMedium,
        color = Color(0xFF475569),
      )
    }
  }
}

/**
 * Dibuja los parches de papel sobre la ubicación original de cada cuadro de texto reubicado
 * para cubrir el texto previo impreso en el PDF.
 */
@Composable
internal fun ComposerOriginErasePatches(
  layers: List<PageComposerLayer>,
  fittedRect: Rect,
) {
  val density = LocalDensity.current
  layers.forEach { layer ->
    val tb = layer as? PageComposerLayer.TextBox ?: return@forEach
    val origin = tb.originBounds ?: return@forEach
    if (tb.isErasePatch) return@forEach
    val ox = (fittedRect.left + origin.xNorm * fittedRect.width).roundToInt()
    val oy = (fittedRect.top + origin.yNorm * fittedRect.height).roundToInt()
    val ow = with(density) { (fittedRect.width * origin.widthNorm).toDp().coerceAtLeast(16.dp) }
    val oh = with(density) { (fittedRect.height * origin.heightNorm).toDp().coerceAtLeast(10.dp) }
    Box(
      modifier =
        Modifier
          .zIndex(0.2f)
          .offset { IntOffset(ox, oy) }
          .size(width = ow, height = oh)
          .background(Color(0xFF000000L or tb.coverRgb.toLong())),
    )
  }
}
