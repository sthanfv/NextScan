package com.nextscan.app.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.ocr.OcrTextAnchor
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.rememberReducedMotionEnabled
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/** Eventos táctiles diferenciados para los tiradores de selección de fragmentos OCR. */
internal enum class RangeSelectionHapticEvent {
  SELECTION_INIT,
  DRAG_START,
  CHAR_STEP,
  LINE_CROSS,
  HANDLE_INVERT,
  EDGE_LIMIT,
  DRAG_END,
}

/** Estado visual animado del tirador táctil durante el arrastre en vivo. */
@androidx.compose.runtime.Immutable
internal data class RangeDragVisualState(
  val isDragging: Boolean,
  val scale: Float,
  val glowAlpha: Float,
)

/** Sumidero opcional inyectable en pruebas para observar los eventos hápticos emitidos. */
internal val LocalRangeHapticSink = staticCompositionLocalOf<((RangeSelectionHapticEvent) -> Unit)?> { null }

private const val CHAR_HAPTIC_MIN_INTERVAL_MS = 18L

/**
 * Mapea cada evento semántico de selección OCR a la constante nativa `HapticFeedbackConstants`
 * más expresiva disponible según el nivel de API de Android (sin requerir permiso `VIBRATE`).
 */
@SuppressLint("InlinedApi")
internal fun resolveRangeHapticConstant(
  event: RangeSelectionHapticEvent,
  sdkInt: Int = Build.VERSION.SDK_INT,
): Int =
  when (event) {
    RangeSelectionHapticEvent.SELECTION_INIT ->
      if (sdkInt >= Build.VERSION_CODES.O_MR1) HapticFeedbackConstants.TEXT_HANDLE_MOVE
      else HapticFeedbackConstants.CLOCK_TICK
    RangeSelectionHapticEvent.DRAG_START ->
      if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.GESTURE_START
      else HapticFeedbackConstants.VIRTUAL_KEY
    RangeSelectionHapticEvent.CHAR_STEP ->
      when {
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        sdkInt >= Build.VERSION_CODES.O_MR1 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
        else -> HapticFeedbackConstants.CLOCK_TICK
      }
    RangeSelectionHapticEvent.LINE_CROSS ->
      when {
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.SEGMENT_TICK
        sdkInt >= Build.VERSION_CODES.O_MR1 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
        else -> HapticFeedbackConstants.CLOCK_TICK
      }
    RangeSelectionHapticEvent.HANDLE_INVERT ->
      if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
      else HapticFeedbackConstants.CONTEXT_CLICK
    RangeSelectionHapticEvent.EDGE_LIMIT ->
      if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
      else HapticFeedbackConstants.CLOCK_TICK
    RangeSelectionHapticEvent.DRAG_END ->
      if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.GESTURE_END
      else HapticFeedbackConstants.CONTEXT_CLICK
  }

/** Determina si el tirador arrastrado cruzó por delante/detrás del ancla fija opuesta. */
internal fun isRangeHandleInverted(
  moving: OcrTextAnchor,
  fixed: OcrTextAnchor,
  isEndHandle: Boolean,
): Boolean =
  if (isEndHandle) {
    moving.lineIndex < fixed.lineIndex || (moving.lineIndex == fixed.lineIndex && moving.charIndex < fixed.charIndex)
  } else {
    moving.lineIndex > fixed.lineIndex || (moving.lineIndex == fixed.lineIndex && moving.charIndex > fixed.charIndex)
  }

/**
 * Tirador táctil en forma de gota (`≥ 48 dp`) con háptica progresiva por frontera semántica,
 * realce visual en vivo y seguimiento exacto en espacio de pantalla del viewport para coordinar
 * auto-desplazamiento continuo de la hoja sin deriva al mover los tiradores.
 */
@Composable
internal fun RangeDragHandle(
  anchorXNorm: Float,
  anchorYNorm: Float,
  lineHeightNorm: Float,
  fittedRect: Rect,
  handleSizePx: Float,
  canvasZoom: Float,
  primary: Color,
  isEndHandle: Boolean,
  tag: String,
  desc: String,
  fixedAnchorProvider: () -> OcrTextAnchor,
  currentMovingAnchorProvider: () -> OcrTextAnchor,
  onDragStateChange: (Boolean) -> Unit,
  onDragWithFixedAnchor: (OcrTextAnchor, Float, Float) -> OcrTextAnchor?,
  screenPosition: Offset? = null,
  dragDeltaScale: Float = 1f,
  onDragFocusNormChange: ((Pair<Float, Float>?) -> Unit)? = null,
  onDragScreenYChange: ((Float?) -> Unit)? = null,
  onDragScreenPointChange: ((Offset?) -> Unit)? = null,
  screenPointToNormProvider: ((Offset) -> Offset)? = null,
) {
  val view = LocalView.current
  val hapticSink = LocalRangeHapticSink.current
  val reducedMotion = rememberReducedMotionEnabled()
  val latestFixedProvider by rememberUpdatedState(fixedAnchorProvider)
  val latestMovingProvider by rememberUpdatedState(currentMovingAnchorProvider)
  val latestOnDragState by rememberUpdatedState(onDragStateChange)
  val latestOnDrag by rememberUpdatedState(onDragWithFixedAnchor)
  val latestAnchorX by rememberUpdatedState(anchorXNorm)
  val latestAnchorY by rememberUpdatedState(anchorYNorm)
  val latestSink by rememberUpdatedState(hapticSink)
  val latestFocusCb by rememberUpdatedState(onDragFocusNormChange)
  val latestScreenYCb by rememberUpdatedState(onDragScreenYChange)
  val latestScreenPtCb by rememberUpdatedState(onDragScreenPointChange)
  val latestScreenToNorm by rememberUpdatedState(screenPointToNormProvider)
  val latestScreenPos by rememberUpdatedState(screenPosition)
  val latestDragScale by rememberUpdatedState(dragDeltaScale)
  var isDragging by remember(tag) { mutableStateOf(false) }
  var handleTopLeftInParent by remember(tag) { mutableStateOf(Offset.Zero) }

  fun triggerHaptic(event: RangeSelectionHapticEvent) {
    view.performHapticFeedback(resolveRangeHapticConstant(event))
    latestSink?.invoke(event)
  }

  val scale by animateFloatAsState(
    targetValue = if (isDragging) 1.24f else 1f,
    animationSpec = if (reducedMotion) tween(0) else spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
    label = "handleScale",
  )
  val glowAlpha by animateFloatAsState(
    targetValue = if (isDragging) 1f else 0f,
    animationSpec = if (reducedMotion) tween(0) else tween(140),
    label = "handleGlow",
  )
  val visualState = RangeDragVisualState(isDragging = isDragging, scale = scale, glowAlpha = glowAlpha)
  val elevationDp by animateDpAsState(
    targetValue = if (visualState.isDragging) 10.dp else 4.dp,
    animationSpec = if (reducedMotion) tween(0) else tween(140),
    label = "handleElevation",
  )

  val px =
    if (screenPosition != null) screenPosition.x - handleSizePx * 0.5f
    else fittedRect.left + anchorXNorm * fittedRect.width - handleSizePx * 0.5f
  val py =
    if (screenPosition != null) {
      if (isEndHandle) screenPosition.y - handleSizePx * 0.35f else screenPosition.y - handleSizePx * 0.65f
    } else {
      if (isEndHandle) fittedRect.top + anchorYNorm * fittedRect.height - handleSizePx * 0.35f
      else fittedRect.top + anchorYNorm * fittedRect.height - handleSizePx * 0.65f
    }
  val stemHeightPx = (lineHeightNorm * fittedRect.height).coerceIn(10f, handleSizePx * 0.9f)
  val dropShape =
    if (isEndHandle) RoundedCornerShape(topStart = 2.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 12.dp)
    else RoundedCornerShape(topStart = 12.dp, topEnd = 2.dp, bottomEnd = 12.dp, bottomStart = 12.dp)
  val strokeDp =
    if (screenPosition != null) (if (isDragging) 2.5f else 2f).dp
    else ((if (isDragging) 2.5f else 2f) / canvasZoom.coerceIn(1f, 3.5f)).dp
  val dragStateText = if (isDragging) tr("Arrastrando tirador", "Dragging handle") else tr("Listo para arrastrar", "Ready to drag")

  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.zIndex(if (isDragging) 7.5f else 6.5f)
      .offset { IntOffset(px.roundToInt(), py.roundToInt()) }
      .onGloballyPositioned { handleTopLeftInParent = it.positionInParent() }
      .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
      .size(48.dp)
      .semantics {
        contentDescription = desc
        stateDescription = dragStateText
      }
      .drawBehind {
        if (glowAlpha > 0.01f) {
          val radius = size.minDimension * 0.62f
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(primary.copy(alpha = 0.34f * glowAlpha), primary.copy(alpha = 0.12f * glowAlpha), Color.Transparent),
              center = center,
              radius = radius,
            ),
            radius = radius,
            center = center,
          )
          drawCircle(
            color = primary.copy(alpha = 0.55f * glowAlpha),
            radius = size.minDimension * 0.34f,
            center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx()),
          )
          val stemStartY = if (isEndHandle) center.y - stemHeightPx else center.y
          val stemEndY = if (isEndHandle) center.y else center.y + stemHeightPx
          drawLine(
            color = primary.copy(alpha = 0.92f * glowAlpha),
            start = Offset(center.x, stemStartY),
            end = Offset(center.x, stemEndY),
            strokeWidth = 2.dp.toPx(),
          )
        }
      }
      .pointerInput(fittedRect, isEndHandle) {
        var dragX = 0f
        var dragY = 0f
        var fixedAnchor: OcrTextAnchor? = null
        var lastAnchor: OcrTextAnchor? = null
        var wasInverted = false
        var lastCharTickMs = 0L
        fun finishDrag() {
          fixedAnchor = null
          lastAnchor = null
          isDragging = false
          latestOnDragState(false)
          latestFocusCb?.invoke(null)
          latestScreenYCb?.invoke(null)
          latestScreenPtCb?.invoke(null)
          triggerHaptic(RangeSelectionHapticEvent.DRAG_END)
        }
        detectDragGestures(
          onDragStart = { downLocal ->
            dragX = latestAnchorX
            dragY = latestAnchorY
            val fixed = latestFixedProvider()
            val moving = latestMovingProvider()
            fixedAnchor = fixed
            lastAnchor = moving
            wasInverted = isRangeHandleInverted(moving, fixed, isEndHandle)
            lastCharTickMs = 0L
            isDragging = true
            latestOnDragState(true)
            latestFocusCb?.invoke(dragX to dragY)
            if (latestScreenPos != null) {
              val finger = handleTopLeftInParent + downLocal
              latestScreenYCb?.invoke(finger.y)
              latestScreenPtCb?.invoke(finger)
            }
            triggerHaptic(RangeSelectionHapticEvent.DRAG_START)
          },
          onDragEnd = { finishDrag() },
          onDragCancel = { finishDrag() },
          onDrag = { change, dragAmount ->
            change.consume()
            val screenMapper = latestScreenToNorm
            if (latestScreenPos != null && screenMapper != null) {
              val finger = handleTopLeftInParent + change.position
              latestScreenYCb?.invoke(finger.y)
              latestScreenPtCb?.invoke(finger)
              val normPt = screenMapper(finger)
              dragX = normPt.x
              dragY = normPt.y
            } else {
              val scale = latestDragScale.coerceAtLeast(1f)
              dragX = (dragX + dragAmount.x / (fittedRect.width * scale).coerceAtLeast(1f)).coerceIn(0f, 1f)
              dragY = (dragY + dragAmount.y / (fittedRect.height * scale).coerceAtLeast(1f)).coerceIn(0f, 1f)
              if (latestScreenPos != null) {
                val finger = handleTopLeftInParent + change.position
                latestScreenYCb?.invoke(finger.y)
                latestScreenPtCb?.invoke(finger)
              }
            }
            latestFocusCb?.invoke(dragX to dragY)
            val fixed = fixedAnchor ?: latestFixedProvider()
            val resolved = latestOnDrag(fixed, dragX, dragY) ?: return@detectDragGestures
            val prev = lastAnchor
            if (prev != null && resolved != prev) {
              val invertedNow = isRangeHandleInverted(resolved, fixed, isEndHandle)
              when {
                invertedNow != wasInverted -> {
                  wasInverted = invertedNow
                  triggerHaptic(RangeSelectionHapticEvent.HANDLE_INVERT)
                }
                resolved.lineIndex != prev.lineIndex -> triggerHaptic(RangeSelectionHapticEvent.LINE_CROSS)
                else -> {
                  val nowMs = SystemClock.uptimeMillis()
                  if (nowMs - lastCharTickMs >= CHAR_HAPTIC_MIN_INTERVAL_MS) {
                    lastCharTickMs = nowMs
                    triggerHaptic(RangeSelectionHapticEvent.CHAR_STEP)
                  }
                }
              }
            }
            lastAnchor = resolved
          },
        )
      }
      .testTag(tag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.graphicsLayer {
          scaleX = scale
          scaleY = scale
        }.size(22.dp)
          .shadow(elevationDp, dropShape)
          .clip(dropShape)
          .background(primary)
          .border(strokeDp, Color.White, dropShape),
    ) {
      Box(modifier = Modifier.size(if (isDragging) 8.dp else 6.dp).clip(CircleShape).background(Color.White))
    }
  }
}

/** Insignia flotante compacta en cristal líquido que muestra renglones y caracteres al arrastrar. */
@Composable
internal fun RangeActiveDragBadge(lineCount: Int, charCount: Int, offset: IntOffset) {
  val tier = LocalGlassTier.current
  val badgeText =
    if (lineCount == 1) tr("1 renglón · $charCount car.", "1 line · $charCount chars")
    else tr("$lineCount renglones · $charCount car.", "$lineCount lines · $charCount chars")
  NextScanGlassSurface(
    shape = RoundedCornerShape(12.dp),
    hazeState = LocalBackdropHazeState.current,
    overrideTier = if (tier == GlassTier.FLAT) GlassTier.FLAT else tier,
    visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
    modifier = Modifier.zIndex(7.8f).offset { offset }.testTag("indicador_rango_activo"),
  ) {
    AdaptiveSingleLineText(
      text = badgeText, style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}
