package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr

/**
 * Indicador sutil y accesible de estado de autoguardado para barras superiores del editor y redactor.
 */
@Composable
internal fun AutoSaveStatusPill(
  state: AutoSaveUiState,
  onRetry: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  if (state is AutoSaveUiState.Idle) return
  AnimatedContent(
    targetState = state,
    transitionSpec = { fadeIn() togetherWith fadeOut() },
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
        Surface(shape = RoundedCornerShape(10.dp), color = Color(0x2210B981)) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = Color(0xFF10B981),
              modifier = Modifier.size(12.dp),
            )
            Text(
              text = tr("Guardado", "Saved"),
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
