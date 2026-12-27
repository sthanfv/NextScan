package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp

/**
 * Diálogo completo de «Añadir páginas al PDF»: permite insertar una **Imagen de Galería** eligiendo
 * su escala en la hoja A4 y si conserva su **resolución JPEG original sin pérdida (4K)**, o bien
 * anexar **otro PDF**, una **hoja en blanco A4** o el **lote actual del escáner**.
 */
@Composable
fun AppendPagesDialog(
  hasScannedBatch: Boolean,
  onDismiss: () -> Unit,
  onAppendImageWithConfig: (scaleFraction: Float, preserveOriginalResolution: Boolean) -> Unit,
  onAppendExternalPdf: () -> Unit,
  onAppendBlankPage: () -> Unit,
  onAppendScanBatch: () -> Unit,
) {
  var scaleFraction by remember { mutableFloatStateOf(0.94f) }
  var preserveOriginal by remember { mutableStateOf(true) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Añadir páginas al PDF", fontWeight = FontWeight.SemiBold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "1. Insertar imagen como nueva página",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "Tamaño de la imagen dentro de la hoja A4:",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            "Con margen" to 0.94f,
            "Completa (100%)" to 1.00f,
            "Mediana (68%)" to 0.68f,
            "Compacta (45%)" to 0.45f,
          ).forEach { (label, frac) ->
            FilterChip(
              selected = scaleFraction == frac,
              onClick = { scaleFraction = frac },
              label = { Text(label) },
            )
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = preserveOriginal,
            onClick = { preserveOriginal = true },
            label = { Text("Original sin pérdida") },
          )
          FilterChip(
            selected = !preserveOriginal,
            onClick = { preserveOriginal = false },
            label = { Text("Ligera A4") },
          )
        }
        Text(
          text =
            if (preserveOriginal) "Incrusta tu foto original (hasta 4096 px) sin bajar resolución ni recomprimir JPEGs."
            else "Optimiza dimensiones a 2000 px para reducir el peso del PDF.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
          onClick = { onAppendImageWithConfig(scaleFraction, preserveOriginal) },
          modifier = Modifier.fillMaxWidth().testTag("btn_anexar_imagen_galeria"),
        ) {
          Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Elegir imagen de Galería")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

        Text(
          text = "2. Otras fuentes de páginas",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(onClick = onAppendExternalPdf, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Otro PDF")
          }
          OutlinedButton(onClick = onAppendBlankPage, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Hoja blanca")
          }
        }

        if (hasScannedBatch) {
          OutlinedButton(onClick = onAppendScanBatch, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Añadir lote actual del escáner")
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
