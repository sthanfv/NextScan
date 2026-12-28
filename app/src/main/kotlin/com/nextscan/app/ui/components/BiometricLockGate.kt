package com.nextscan.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Pantalla de bloqueo biométrico completamente aislada de la bóveda: la huella/rostro salta
 * automáticamente al abrir la app y este botón actúa como respaldo si se cancela el diálogo.
 */
@Composable
fun BiometricLockGate(
  errorMessage: String?,
  onUnlockClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = nextScanStrings()
  BackHandler(enabled = true) { /* Impide evadir la pantalla de bloqueo con el gesto Atrás */ }

  Surface(
    color = MaterialTheme.colorScheme.background,
    modifier = modifier.fillMaxSize().testTag("biometric_lock_gate"),
  ) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Fingerprint,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(60.dp),
        )
        Text(
          text = strings.biometricLockedTitle,
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = strings.biometricLockedSubtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        if (!errorMessage.isNullOrBlank()) {
          Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
          )
        }
        Button(
          onClick = onUnlockClick,
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_desbloquear_boveda"),
        ) {
          Text(strings.biometricUnlockButton)
        }
      }
    }
  }
}
