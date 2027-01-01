package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.tr
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val HIGHLIGHT_SWATCHES = listOf(0xFFE600, 0x4ADE80, 0x38BDF8, 0xF472B6, 0xFB923C)

/**
 * Botón direccional de microajuste con soporte de toque corto (`recordHistory = true`) y pulsación
 * mantenida con aceleración progresiva agrupada en una sola entrada de Deshacer sin paso extra al soltar.
 */
@Composable
internal fun RepeatNudgeIconButton(
  icon: ImageVector,
  contentDescription: String,
  dxNorm: Float,
  dyNorm: Float,
  onNudge: (Float, Float, Boolean) -> Unit,
  onBeginGesture: () -> Unit,
  onEndGesture: () -> Unit,
  tag: String,
) {
  val scope = rememberCoroutineScope()
  val haptics = LocalHapticFeedback.current
  val latestOnNudge by rememberUpdatedState(onNudge)
  val latestBegin by rememberUpdatedState(onBeginGesture)
  val latestEnd by rememberUpdatedState(onEndGesture)
  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    modifier =
      Modifier
        .size(48.dp)
        .clip(CircleShape)
        .testTag(tag)
        .semantics(mergeDescendants = true) {
          role = Role.Button
          this.contentDescription = contentDescription
          onClick {
            latestOnNudge(dxNorm, dyNorm, true)
            true
          }
        }
        .pointerInput(dxNorm, dyNorm) {
          awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var repeated = false
            val repeatJob =
              scope.launch {
                var elapsedMs = 0L
                delay(340L)
                repeated = true
                latestBegin()
                while (true) {
                  val mult = if (elapsedMs < 700L) 1f else if (elapsedMs < 1500L) 1.5f else 2.5f
                  val stepDelay = if (elapsedMs < 700L) 110L else if (elapsedMs < 1500L) 65L else 40L
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  latestOnNudge(dxNorm * mult, dyNorm * mult, false)
                  delay(stepDelay)
                  elapsedMs += stepDelay
                }
              }
            try {
              val up = waitForUpOrCancellation()
              if (up != null && !repeated) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                latestOnNudge(dxNorm, dyNorm, true)
              }
            } finally {
              repeatJob.cancel()
              if (repeated) latestEnd()
            }
          }
        },
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    }
  }
}

/** Fila horizontal de muestras de color y opacidad para capas de resaltado translúcido. */
@Composable
internal fun HighlightStyleRow(
  highlight: PageComposerLayer.HighlightBox,
  onUpdateHighlight: (PageComposerLayer.HighlightBox) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    HIGHLIGHT_SWATCHES.forEach { rgb ->
      val selected = highlight.colorRgb == rgb
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable { onUpdateHighlight(highlight.copy(colorRgb = rgb)) }
            .testTag("color_resaltado_${rgb.toString(16)}"),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .size(32.dp)
              .clip(CircleShape)
              .background(Color(0xFF000000L or rgb.toLong()))
              .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape,
              ),
        ) {
          if (selected) {
            val tint = if (Color(0xFF000000L or rgb.toLong()).luminance() > 0.55f) Color(0xFF111114) else Color.White
            Icon(Icons.Rounded.Check, contentDescription = tr("Color activo", "Active color"), tint = tint, modifier = Modifier.size(16.dp))
          }
        }
      }
    }
    val nextAlpha = if (abs(highlight.alpha - 0.35f) < 0.08f) 0.55f else 0.35f
    val pctLabel = "${(highlight.alpha * 100f).toInt()} %"
    FilterChip(
      selected = highlight.alpha > 0.45f,
      onClick = { onUpdateHighlight(highlight.copy(alpha = nextAlpha)) },
      leadingIcon = { Icon(Icons.Rounded.Opacity, contentDescription = null, modifier = Modifier.size(16.dp)) },
      label = { Text(tr("Opacidad $pctLabel", "Opacity $pctLabel"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
      modifier = Modifier.heightIn(min = 48.dp).testTag("btn_resaltado_opacidad"),
    )
  }
}
