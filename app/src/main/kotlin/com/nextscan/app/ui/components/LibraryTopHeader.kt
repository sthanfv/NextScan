package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.nextScanGlass

/**
 * Cabecera superior limpia de la pantalla de Documentos siguiendo el estándar oficial Material 3:
 * título «Documentos», iconos de acción (Candado, Bóveda, Ajustes `⚙️`, Importar `+`) y debajo
 * únicamente el conteo de archivos.
 */
@Composable
internal fun DocumentsLibraryTopHeader(
  documentCount: Int,
  trashedCount: Int,
  biometricLockEnabled: Boolean,
  onToggleBiometricLock: () -> Unit,
  onOpenVaultTools: () -> Unit,
  onOpenSettings: () -> Unit,
  onImportPdf: () -> Unit,
  onOpenTrash: () -> Unit,
) {
  val glassTier = LocalGlassTier.current
  val backdropHazeState = LocalBackdropHazeState.current

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "Documentos",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.weight(1f),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onToggleBiometricLock, modifier = Modifier.testTag("btn_candado_biometrico")) {
          Icon(
            imageVector = if (biometricLockEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            contentDescription = if (biometricLockEnabled) "Desactivar bloqueo biométrico" else "Activar bloqueo biométrico",
            tint = if (biometricLockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onOpenVaultTools, modifier = Modifier.testTag("btn_respaldo_zip")) {
          Icon(
            Icons.Rounded.FolderZip,
            contentDescription = "Bóveda, respaldo ZIP, índice OCR y papelera",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_ajustes_app"),
        ) {
          Icon(
            Icons.Rounded.Settings,
            contentDescription = "Ajustes y acerca de NextScan",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Box(
          modifier =
            if (glassTier == GlassTier.FLAT) {
              Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface, CircleShape)
                .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            } else {
              Modifier.nextScanGlass(shape = CircleShape, hazeState = backdropHazeState)
            },
        ) {
          IconButton(onClick = onImportPdf, modifier = Modifier.testTag("btn_importar_pdf")) {
            Icon(Icons.Rounded.Add, contentDescription = "Importar PDF")
          }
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
