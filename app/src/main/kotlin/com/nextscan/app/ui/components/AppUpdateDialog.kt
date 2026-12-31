package com.nextscan.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.BuildConfig
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.updates.AppUpdateCheckResult
import com.nextscan.app.data.updates.SecureAppUpdateChecker
import com.nextscan.app.ui.theme.tr

/**
 * Diálogo manual de verificación de actualizaciones contra GitHub Releases.
 * Solo consulta la red cuando el usuario abre explícitamente esta opción desde Ajustes.
 */
@Composable
fun AppUpdateCheckDialog(
  onDismiss: () -> Unit,
  overrideResult: AppUpdateCheckResult? = null,
) {
  val context = LocalContext.current
  var retryToken by remember { mutableIntStateOf(0) }
  var result by remember(overrideResult) { mutableStateOf(overrideResult) }
  var isChecking by remember(overrideResult) { mutableStateOf(overrideResult == null) }

  LaunchedEffect(retryToken, overrideResult) {
    if (overrideResult != null) return@LaunchedEffect
    isChecking = true
    result = SecureAppUpdateChecker.checkForUpdates(context, BuildConfig.VERSION_NAME)
    isChecking = false
  }

  var showFullNotes by remember(result) { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 460.dp).testTag("dialog_buscar_actualizaciones"),
    title = { Text(tr("Buscar actualizaciones", "Check for updates"), fontWeight = FontWeight.Bold) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (isChecking) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.4.dp)
            Text(
              text = tr("Consultando la última versión oficial en GitHub…", "Checking the latest official release on GitHub…"),
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        } else {
          when (val state = result) {
            is AppUpdateCheckResult.UpdateAvailable -> {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                      text = tr("Nueva versión disponible: v${state.latestVersion}", "New version available: v${state.latestVersion}"),
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                      text = tr("Versión instalada: v${state.currentVersion}", "Installed version: v${state.currentVersion}"),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                  }
                }
              }
              Text(
                text = tr("Novedades de esta versión", "What's new in this release"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
              val hasMoreNotes = state.fullReleaseNotes.isNotBlank() &&
                (state.releaseNotesSummary.endsWith("…") || state.fullReleaseNotes.length > state.releaseNotesSummary.length + 12)
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .then(if (hasMoreNotes) Modifier.clickable { showFullNotes = !showFullNotes } else Modifier)
                    .testTag("tarjeta_notas_actualizacion"),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    text = if (showFullNotes || !hasMoreNotes) state.fullReleaseNotes.ifBlank { state.releaseNotesSummary }
                    else state.releaseNotesSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("texto_notas_actualizacion"),
                  )
                  if (hasMoreNotes) {
                    TextButton(
                      onClick = { showFullNotes = !showFullNotes },
                      modifier = Modifier.heightIn(min = 48.dp).testTag("btn_expandir_notas_version"),
                    ) {
                      Icon(
                        imageVector = if (showFullNotes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                      )
                      Text(
                        text = if (showFullNotes) tr("Mostrar resumen", "Show summary")
                        else tr("Leer notas completas", "Read full notes"),
                        style = MaterialTheme.typography.labelLarge,
                      )
                    }
                  }
                }
              }
              if (state.expectedApkSha256 != null) {
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerHigh,
                  modifier = Modifier.fillMaxWidth().testTag("hash_sha256_actualizacion"),
                ) {
                  val shortHash = "${state.expectedApkSha256.take(12)}…${state.expectedApkSha256.takeLast(12)}"
                  Text(
                    text = tr("Firma verificada · SHA-256: $shortHash", "Verified signature · SHA-256: $shortHash"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                }
              }
              Text(
                text = tr(
                  "Por seguridad, la descarga se abre en tu navegador desde la página oficial de GitHub.",
                  "For security, the download opens in your browser from the official GitHub page.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            is AppUpdateCheckResult.UpToDate -> {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
              ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = tr("Tienes la versión más reciente", "You have the latest version"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = tr(
                      "Versión actual: v${state.currentVersion} (última publicada: v${state.latestVersion})",
                      "Current version: v${state.currentVersion} (latest release: v${state.latestVersion})",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
            is AppUpdateCheckResult.Error -> {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
              ) {
                Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(
                  text = state.messageEs,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            null -> Unit
          }
        }
      }
    },
    confirmButton = {
      val state = result
      if (!isChecking && state is AppUpdateCheckResult.UpdateAvailable) {
        TextButton(
          onClick = {
            if (SecureAppUpdateChecker.isAllowedReleaseUrl(state.releaseUrl)) {
              runCancelSafeCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(state.releaseUrl)).apply {
                  addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
              }
            }
            onDismiss()
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_descargar_actualizacion_github"),
        ) { Text(tr("Abrir en GitHub", "Open on GitHub")) }
      } else if (!isChecking && state is AppUpdateCheckResult.Error) {
        TextButton(
          onClick = { retryToken++ },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_reintentar_actualizacion"),
        ) { Text(tr("Reintentar", "Retry")) }
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_cerrar_actualizacion"),
      ) { Text(tr("Cerrar", "Close")) }
    },
  )
}
