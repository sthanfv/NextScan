package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.ui.theme.nextScanStrings
import kotlin.math.roundToInt

/**
 * Diálogo de confirmación para censura irreversible con selección rápida de zona o ajuste preciso
 * sobre la página actual.
 */
@Composable
fun DestructiveRedactionConfirmDialog(
  page1Based: Int,
  onConfirmRedact: (List<PdfRedactionRect>) -> Unit,
  onDismiss: () -> Unit,
  isBusy: Boolean = false,
) {
  val strings = nextScanStrings()
  var xNorm by remember { mutableFloatStateOf(0.08f) }
  var yNorm by remember { mutableFloatStateOf(0.18f) }
  var wNorm by remember { mutableFloatStateOf(0.84f) }
  var hNorm by remember { mutableFloatStateOf(0.12f) }
  var submitted by remember(page1Based) { mutableStateOf(false) }

  fun selectPreset(targetY: Float, targetH: Float) {
    xNorm = 0.08f
    yNorm = targetY
    wNorm = 0.84f
    hNorm = targetH
  }

  AlertDialog(
    onDismissRequest = { if (!isBusy && !submitted) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 480.dp).testTag("dialog_confirmar_censura"),
    icon = { Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
    title = { Text("${strings.redactDialogTitle} (${strings.ocrPagePrefix.lowercase()} $page1Based)", fontWeight = FontWeight.Bold) },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(strings.redactDialogWarning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
          FilterChip(
            selected = yNorm < 0.25f,
            label = { Text(strings.zoneTop, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp),
            onClick = { selectPreset(0.10f, 0.14f) },
          )
          FilterChip(
            selected = yNorm in 0.25f..0.65f,
            label = { Text(strings.zoneCenter, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp),
            onClick = { selectPreset(0.42f, 0.16f) },
          )
          FilterChip(
            selected = yNorm > 0.65f,
            label = { Text(strings.zoneBottom, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp),
            onClick = { selectPreset(0.76f, 0.14f) },
          )
        }
        Text("${strings.verticalPositionLabel}: ${(yNorm * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        Slider(value = yNorm, onValueChange = { yNorm = it.coerceIn(0.02f, 0.90f) }, valueRange = 0.02f..0.88f, enabled = !isBusy && !submitted)
        Text("${strings.stripHeightLabel}: ${(hNorm * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        Slider(value = hNorm, onValueChange = { hNorm = it.coerceIn(0.04f, 0.45f) }, valueRange = 0.04f..0.45f, enabled = !isBusy && !submitted)
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (!submitted && !isBusy) {
            submitted = true
            onConfirmRedact(listOf(PdfRedactionRect(xNorm, yNorm, wNorm.coerceAtMost(1f - xNorm), hNorm.coerceAtMost(1f - yNorm))))
          }
        },
        enabled = !isBusy && !submitted,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_aplicar_censura_irreversible"),
      ) {
        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(strings.redactConfirmButton)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isBusy && !submitted, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.cancelButton) }
    },
  )
}
