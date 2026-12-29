package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr

/**
 * Diálogo sencillo y accesible para seleccionar un rango inclusivo `[desde..hasta]`
 * y extraer esas páginas en un nuevo PDF vectorial mediante Rust (`splitPdfRange`).
 */
@Composable
fun PdfRangeDialog(
  totalPages: Int,
  onDismiss: () -> Unit,
  onConfirmRange: (Int, Int) -> Unit,
) {
  val safeMax = totalPages.coerceAtLeast(1)
  var fromPage by remember(safeMax) { mutableIntStateOf(1) }
  var toPage by remember(safeMax) { mutableIntStateOf(safeMax) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(tr("Extraer rango de páginas", "Extract page range")) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = tr(
            "Elige el rango de páginas a extraer en un nuevo PDF sin perder calidad (1 a $safeMax).",
            "Choose the page range to extract into a new lossless PDF (1 to $safeMax).",
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RangeStepperRow(
          label = tr("Desde página", "From page"),
          value = fromPage,
          canDecrease = fromPage > 1,
          canIncrease = fromPage < safeMax,
          onDecrease = { fromPage-- },
          onIncrease = {
            fromPage++
            if (toPage < fromPage) toPage = fromPage
          },
        )
        RangeStepperRow(
          label = tr("Hasta página", "To page"),
          value = toPage,
          canDecrease = toPage > fromPage,
          canIncrease = toPage < safeMax,
          onDecrease = { toPage-- },
          onIncrease = { toPage++ },
        )
        Text(
          text = tr(
            "Se creará un PDF con ${toPage - fromPage + 1} página(s).",
            "A new PDF with ${toPage - fromPage + 1} page(s) will be created.",
          ),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onConfirmRange(fromPage, toPage) },
        modifier = Modifier.testTag("btn_confirmar_extraer_rango"),
      ) {
        Text(tr("Extraer PDF", "Extract PDF"))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) }
    },
  )
}

@Composable
private fun RangeStepperRow(
  label: String,
  value: Int,
  canDecrease: Boolean,
  canIncrease: Boolean,
  onDecrease: () -> Unit,
  onIncrease: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onDecrease, enabled = canDecrease) {
        Icon(Icons.Rounded.Remove, contentDescription = tr("Disminuir $label", "Decrease $label"))
      }
      Text(
        text = "$value",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      IconButton(onClick = onIncrease, enabled = canIncrease) {
        Icon(Icons.Rounded.Add, contentDescription = tr("Aumentar $label", "Increase $label"))
      }
    }
  }
}
