package com.nextscan.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanGlassCard

/**
 * Editor estructural de PDFs respaldado por `lopdf` en Rust:
 * reordena, rota 90°, elimina páginas y limpia metadatos ocultos sin rasterizar el documento.
 */
@Composable
fun PdfEditorScreen(
  document: PdfDocumentEntry?,
  pages: List<EditablePdfPage>,
  isBusy: Boolean,
  onGoToLibrary: () -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRotatePage: (String) -> Unit,
  onRemovePage: (String) -> Unit,
  onSaveEdited: () -> Unit,
  onStripMetadata: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (document == null) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Elige un PDF para editar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(
            text = "Abre cualquier documento desde «Documentos» y pulsa «Editar» para reordenar, rotar, eliminar páginas o limpiar metadatos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(onClick = onGoToLibrary) { Text("Ir a Documentos") }
        }
      }
      return@Column
    }

    NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(document.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
          text = "${pages.size} páginas activas • Edición sin pérdida de calidad",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = onSaveEdited,
            enabled = !isBusy && pages.isNotEmpty(),
            modifier = Modifier.weight(1f).testTag("btn_guardar_edicion"),
          ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Guardar copia", maxLines = 1)
          }
          OutlinedButton(
            onClick = onStripMetadata,
            enabled = !isBusy,
            modifier = Modifier.weight(1f).testTag("btn_limpiar_metadatos"),
          ) {
            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Sin metadatos", maxLines = 1)
          }
        }
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = PaddingValues(bottom = 16.dp),
    ) {
      itemsIndexed(pages, key = { _, p -> p.uid }) { idx, page ->
        NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Posición ${idx + 1} (Origen pág. ${page.sourcePage1Based})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
              if (page.extraRotationDeg != 0) {
                Text("Rotación añadida: ${page.extraRotationDeg}°", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
              }
            }
            IconButton(onClick = { onMovePage(idx, -1) }, enabled = idx > 0) {
              Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir página")
            }
            IconButton(onClick = { onMovePage(idx, 1) }, enabled = idx < pages.lastIndex) {
              Icon(Icons.Rounded.ArrowDownward, contentDescription = "Bajar página")
            }
            IconButton(onClick = { onRotatePage(page.uid) }) {
              Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotar 90 grados")
            }
            IconButton(onClick = { onRemovePage(page.uid) }, enabled = pages.size > 1) {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar página", tint = MaterialTheme.colorScheme.error)
            }
          }
        }
      }
    }
  }
}
