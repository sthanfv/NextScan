package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Cabecera superior limpia de la pantalla de Documentos siguiendo el estándar Material 3:
 * título «Documentos», iconos de utilidad (PDFs del teléfono, Tema, Candado, Bóveda, Ajustes)
 * y debajo únicamente las píldoras de conteo y papelera.
 */
@Composable
internal fun DocumentsLibraryTopHeader(
  documentCount: Int,
  trashedCount: Int,
  biometricLockEnabled: Boolean,
  onToggleBiometricLock: () -> Unit,
  onOpenVaultTools: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenTrash: () -> Unit,
  onOpenDevicePdfs: () -> Unit = {},
) {
  val strings = nextScanStrings()
  val display = LocalNextScanDisplay.current
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(display.controlSpacing.coerceAtMost(6.dp)),
    ) {
      AdaptiveSingleLineText(
        text = strings.tabDocuments,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.weight(1f),
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(if (display.useUltraCompactChrome) 0.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onOpenDevicePdfs,
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pdfs_dispositivo"),
        ) {
          Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = strings.tr("PDFs en tu teléfono", "PDFs on your phone"),
            tint = MaterialTheme.colorScheme.primary,
          )
        }
        ThemeModeQuickToggleButton(testTag = "btn_tema_biblioteca")
        IconButton(onClick = onToggleBiometricLock, modifier = Modifier.testTag("btn_candado_biometrico")) {
          Icon(
            imageVector = if (biometricLockEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            contentDescription =
              if (biometricLockEnabled) strings.tr("Desactivar bloqueo biométrico", "Disable biometric lock")
              else strings.tr("Activar bloqueo biométrico", "Enable biometric lock"),
            tint = if (biometricLockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onOpenVaultTools, modifier = Modifier.testTag("btn_respaldo_zip")) {
          Icon(
            Icons.Rounded.FolderZip,
            contentDescription = strings.tr("Bóveda, respaldo ZIP, índice OCR y papelera", "Vault, ZIP backup, OCR index and trash"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_ajustes_app"),
        ) {
          Icon(
            Icons.Rounded.Settings,
            contentDescription = strings.settingsTitle,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    LibraryHeaderStatusPills(
      documentCount = documentCount,
      trashedCount = trashedCount,
      onOpenTrash = onOpenTrash,
    )
  }
}
