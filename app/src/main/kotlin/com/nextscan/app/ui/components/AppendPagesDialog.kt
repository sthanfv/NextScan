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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr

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
    title = { Text(tr("Añadir páginas al PDF", "Add pages to PDF"), fontWeight = FontWeight.SemiBold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = tr("1. Insertar imagen como nueva página", "1. Insert image as new page"),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = tr("Tamaño de la imagen dentro de la hoja A4:", "Image size inside A4 page:"),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            tr("Con margen", "With margin") to 0.94f,
            tr("Completa (100%)", "Full (100%)") to 1.00f,
            tr("Mediana (68%)", "Medium (68%)") to 0.68f,
            tr("Compacta (45%)", "Compact (45%)") to 0.45f,
          ).forEach { (label, frac) ->
            FilterChip(
              selected = scaleFraction == frac,
              onClick = { scaleFraction = frac },
              label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
        }

        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = preserveOriginal,
            onClick = { preserveOriginal = true },
            label = { Text(tr("Original sin pérdida", "Lossless original"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          )
          FilterChip(
            selected = !preserveOriginal,
            onClick = { preserveOriginal = false },
            label = { Text(tr("Ligera A4", "Lightweight A4"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          )
        }
        Text(
          text =
            if (preserveOriginal) {
              tr(
                "Incrusta tu foto original (hasta 4096 px) sin bajar resolución ni recomprimir JPEGs.",
                "Embeds your original photo (up to 4096 px) without downscaling or recompressing JPEGs.",
              )
            } else {
              tr(
                "Optimiza dimensiones a 2000 px para reducir el peso del PDF.",
                "Optimizes dimensions to 2000 px to reduce PDF file size.",
              )
            },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
          onClick = { onAppendImageWithConfig(scaleFraction, preserveOriginal) },
          modifier = Modifier.fillMaxWidth().testTag("btn_anexar_imagen_galeria"),
        ) {
          Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(tr("Elegir imagen de Galería", "Pick image from Gallery"))
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

        Text(
          text = tr("2. Otras fuentes de páginas", "2. Other page sources"),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(onClick = onAppendExternalPdf, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(tr("Otro PDF", "Another PDF"), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          OutlinedButton(onClick = onAppendBlankPage, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(tr("Hoja blanca", "Blank page"), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }

        if (hasScannedBatch) {
          OutlinedButton(onClick = onAppendScanBatch, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(tr("Añadir lote actual del escáner", "Append current scanner batch"))
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) }
    },
  )
}
