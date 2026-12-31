package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier
import com.nextscan.app.ui.theme.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** Duración visible del aviso efímero de confirmación tras un autoguardado real. */
internal const val AUTOSAVE_TOAST_DURATION_MS = 2_200L
private const val MIN_REAL_EPOCH_MS = 86_400_000L
private val AUTO_SAVE_SUCCESS_COLOR = Color(0xFF10B981)

private fun formatCompactSavedTime(savedAtMs: Long): String? {
  if (savedAtMs < MIN_REAL_EPOCH_MS) return null
  return runCatching { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(savedAtMs)) }.getOrNull()
}

/**
 * Indicador sutil y accesible de estado de autoguardado para barras superiores del editor y redactor.
 * Usa **Material 3 Shared Axis Z** respetando la preferencia de movimiento reducido del sistema.
 */
@Composable
internal fun AutoSaveStatusPill(
  state: AutoSaveUiState,
  onRetry: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  if (state is AutoSaveUiState.Idle) return
  val motionTier = rememberMotionPerformanceTier()
  AnimatedContent(
    targetState = state,
    transitionSpec = {
      NextScanMotion.sharedAxisZTransform(
        forward = targetState is AutoSaveUiState.Saved,
        performanceTier = motionTier,
        clipContent = false,
        useSizeTransform = false,
      )
    },
    label = "estado_autoguardado",
    modifier = modifier.testTag("indicador_autoguardado"),
  ) { current ->
    when (current) {
      AutoSaveUiState.Idle -> Unit
      is AutoSaveUiState.Pending -> {
        Surface(shape = RoundedCornerShape(10.dp), color = Color(0x28F59E0B)) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFF59E0B)))
            Text(
              text = tr("Sin guardar", "Unsaved"),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      is AutoSaveUiState.Saving -> {
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(10.dp),
              strokeWidth = 1.6.dp,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = tr("Guardando…", "Saving…"),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      is AutoSaveUiState.Saved -> {
        val compactTime = remember(current.savedAtMs) { formatCompactSavedTime(current.savedAtMs) }
        val labelEs = if (compactTime != null) "Guardado · $compactTime" else "Guardado"
        val labelEn = if (compactTime != null) "Saved · $compactTime" else "Saved"
        Surface(shape = RoundedCornerShape(10.dp), color = Color(0x2210B981)) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = AUTO_SAVE_SUCCESS_COLOR,
              modifier = Modifier.size(12.dp),
            )
            Text(
              text = tr(labelEs, labelEn),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      is AutoSaveUiState.Error -> {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier =
            if (onRetry != null) {
              Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onRetry)
                .testTag("btn_reintentar_autoguardado")
            } else {
              Modifier
            },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.ErrorOutline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = if (onRetry != null) tr("Reintentar", "Retry") else tr("Error al guardar", "Save failed"),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onErrorContainer,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

private class AutoSaveTransitionTracker(var lastState: AutoSaveUiState)

private sealed interface AutoSaveToastAction {
  data object None : AutoSaveToastAction
  data object Hide : AutoSaveToastAction
  data class Show(val saved: AutoSaveUiState.Saved) : AutoSaveToastAction
}

/**
 * Aviso sutil no bloqueante en **cristal líquido** que confirma brevemente (`2,2 s`) cada
 * transición real `Saving → Saved` del autoguardado de `3 s` sin estorbar al escribir ni hacer ruido al restaurar.
 */
@Composable
internal fun AutoSaveSavedToastHost(
  state: AutoSaveUiState,
  modifier: Modifier = Modifier,
) {
  val motionTier = rememberMotionPerformanceTier()
  val tracker = remember { AutoSaveTransitionTracker(state) }
  var lastSaved by remember { mutableStateOf<AutoSaveUiState.Saved?>(null) }
  var visible by remember { mutableStateOf(false) }
  var toastSeq by remember { mutableIntStateOf(0) }

  val action =
    remember(state) {
      val prev = tracker.lastState
      tracker.lastState = state
      when {
        prev is AutoSaveUiState.Saving && state is AutoSaveUiState.Saved -> AutoSaveToastAction.Show(state)
        state !is AutoSaveUiState.Saved -> AutoSaveToastAction.Hide
        else -> AutoSaveToastAction.None
      }
    }
  LaunchedEffect(action, state) {
    when (action) {
      is AutoSaveToastAction.Show -> {
        lastSaved = action.saved
        visible = true
        toastSeq += 1
      }
      AutoSaveToastAction.Hide -> visible = false
      AutoSaveToastAction.None -> Unit
    }
  }
  LaunchedEffect(toastSeq) {
    if (toastSeq == 0) return@LaunchedEffect
    delay(AUTOSAVE_TOAST_DURATION_MS)
    visible = false
  }

  AnimatedVisibility(
    visible = visible && lastSaved != null,
    enter = NextScanMotion.sharedAxisYEnter(fromBottom = false, expandLayout = false, performanceTier = motionTier),
    exit = NextScanMotion.sharedAxisYExit(toTop = true, shrinkLayout = false, performanceTier = motionTier),
    modifier = modifier,
  ) {
    val saved = lastSaved ?: return@AnimatedVisibility
    val compactTime = remember(saved.savedAtMs) { formatCompactSavedTime(saved.savedAtMs) }
    val msgEs =
      if (compactTime != null) "Borrador guardado · Pág. ${saved.pageNumber} · $compactTime"
      else "Borrador guardado · Pág. ${saved.pageNumber}"
    val msgEn =
      if (compactTime != null) "Draft saved · P. ${saved.pageNumber} · $compactTime"
      else "Draft saved · P. ${saved.pageNumber}"

    NextScanGlassSurface(
      shape = RoundedCornerShape(50),
      visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
      modifier =
        Modifier
          .semantics { liveRegion = LiveRegionMode.Polite }
          .testTag("toast_autoguardado_guardado"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = AUTO_SAVE_SUCCESS_COLOR,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = tr(msgEs, msgEn),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
