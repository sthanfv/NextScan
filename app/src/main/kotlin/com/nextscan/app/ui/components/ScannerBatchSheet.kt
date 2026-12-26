package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScannedPageItem

/**
 * Panel limpio de revisión y exportación del lote escaneado: permite inspeccionar/recortar cada
 * página, elegir nombre, perfil de compresión (`< 2 MB`) y generar PDF o Modo Cédula A4.
 */
@Composable
fun ScannerBatchReviewDialog(
  scannedPages: List<ScannedPageItem>,
  exportProfile: PdfExportProfile,
  docName: String,
  isBusy: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  onDocNameChange: (String) -> Unit,
  onSelectExportProfile: (PdfExportProfile) -> Unit,
  onInspectPage: (String) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (String) -> Unit,
  onExportPdf: (String, Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Lote escaneado (${scannedPages.size} ${if (scannedPages.size == 1) "hoja" else "hojas"})",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Toca una miniatura para recortar 4 esquinas o cambiar filtro",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Cerrar lote")
          }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          itemsIndexed(scannedPages, key = { _, p -> p.id }) { idx, page ->
            ScannedBatchThumbCard(
              index = idx,
              total = scannedPages.size,
              page = page,
              thumbnailLoader = thumbnailLoader,
              onInspect = { onInspectPage(page.id) },
              onMove = { delta -> onMovePage(idx, delta) },
              onRemove = { onRemovePage(page.id) },
              modifier = Modifier.animateItem(),
            )
          }
        }

        OutlinedTextField(
          value = docName,
          onValueChange = onDocNameChange,
          singleLine = true,
          label = { Text("Nombre del PDF (opcional)") },
          placeholder = { Text("Ej. Cedula_o_Contrato") },
          modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Calidad / peso: ${exportProfile.detail}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PdfExportProfile.entries.size) { i ->
              val prof = PdfExportProfile.entries[i]
              FilterChip(
                selected = exportProfile == prof,
                onClick = { onSelectExportProfile(prof) },
                label = { Text(prof.label) },
              )
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = {
              onDismiss()
              onExportPdf(docName, false)
            },
            enabled = !isBusy && scannedPages.isNotEmpty(),
            modifier = Modifier.weight(1f).testTag("btn_guardar_pdf"),
          ) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Guardar PDF", maxLines = 1)
          }
          if (scannedPages.size == 2) {
            FilledTonalButton(
              onClick = {
                onDismiss()
                onExportPdf(docName.ifBlank { "Cedula_A4" }, true)
              },
              enabled = !isBusy,
              modifier = Modifier.weight(1f).testTag("btn_modo_cedula"),
            ) {
              Icon(Icons.Rounded.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Cédula A4", maxLines = 1)
            }
          }
        }
      }
    }
  }
}
