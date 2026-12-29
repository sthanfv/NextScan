package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Panel de revisión y empaquetado del **Modo Lote**:
 * permite reordenar, rotar 90°, retomar una página en su lugar, aplicar un filtro óptico a todo el
 * lote, añadir más hojas, elegir carpeta/calidad y compilar todo en un solo PDF multipágina.
 */
@Composable
fun ScannerBatchReviewDialog(
  scannedPages: List<ScannedPageItem>,
  activeFilter: ScanFilterMode = ScanFilterMode.MODO_LENTE_DIFICIL,
  exportProfile: PdfExportProfile,
  docName: String,
  targetFolder: String = "",
  existingFolders: List<String> = emptyList(),
  isBusy: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  onDocNameChange: (String) -> Unit,
  onSelectFolder: (String) -> Unit = {},
  onSelectExportProfile: (PdfExportProfile) -> Unit,
  onInspectPage: (String) -> Unit,
  onRotatePage: (String) -> Unit = {},
  onRetakePage: (String) -> Unit = {},
  onApplyFilterToAll: (ScanFilterMode) -> Unit = {},
  onClearBatch: () -> Unit = {},
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (String) -> Unit,
  onExportPdf: (String, Boolean) -> Unit,
  onDismiss: () -> Unit,
  embedSearchableOcr: Boolean = false,
  onToggleEmbedSearchableOcr: (Boolean) -> Unit = {},
) {
  val strings = nextScanStrings()
  var showBatchFilterBar by remember { mutableStateOf(false) }
  val suggestedFolders = remember(existingFolders) { (listOf("") + DEFAULT_DOCUMENT_FOLDERS + existingFolders).distinct().take(6) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier.fillMaxWidth().padding(14.dp).imePadding(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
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
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Toca una hoja para recortar 4 esquinas, rotar o retomar",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          ThemeModeQuickToggleButton(testTag = "btn_tema_lote")
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Cerrar lote")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onDismiss,
            enabled = !isBusy,
            modifier = Modifier.testTag("btn_lote_anadir_mas"),
          ) {
            Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("+ Añadir hojas")
          }
          FilledTonalButton(
            onClick = { showBatchFilterBar = !showBatchFilterBar },
            enabled = !isBusy && scannedPages.isNotEmpty(),
            modifier = Modifier.testTag("btn_lote_filtro_masivo"),
          ) {
            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Filtro a todas")
          }
          IconButton(
            onClick = {
              onDismiss()
              onClearBatch()
            },
            enabled = !isBusy && scannedPages.isNotEmpty(),
            modifier = Modifier.testTag("btn_lote_limpiar"),
          ) {
            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Descartar lote completo", tint = MaterialTheme.colorScheme.error)
          }
        }

        if (showBatchFilterBar) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Aplicar filtro a las ${scannedPages.size} páginas:",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(ScanFilterMode.entries.size) { i ->
                val mode = ScanFilterMode.entries[i]
                FilterChip(
                  selected = activeFilter == mode,
                  onClick = {
                    showBatchFilterBar = false
                    onApplyFilterToAll(mode)
                  },
                  label = { Text(mode.label) },
                  modifier = Modifier.testTag("chip_lote_masivo_${mode.name.lowercase()}"),
                )
              }
            }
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
              onRotate = { onRotatePage(page.id) },
              onRetake = { onRetakePage(page.id) },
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
          placeholder = { Text("Ej. Contrato_o_Cedula") },
          modifier = Modifier.fillMaxWidth().testTag("input_nombre_pdf_lote"),
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Carpeta de destino",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            suggestedFolders.forEach { folder ->
              FilterChip(
                selected = targetFolder == folder,
                onClick = { onSelectFolder(folder) },
                label = { Text(folder.ifBlank { "Sin carpeta" }) },
              )
            }
          }
        }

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

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !isBusy, role = Role.Switch) { onToggleEmbedSearchableOcr(!embedSearchableOcr) }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("switch_pdf_buscable_lote"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(strings.batchSearchableSwitchTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text(strings.batchSearchableSwitchSubtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = embedSearchableOcr, onCheckedChange = null, enabled = !isBusy)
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
            Text("Crear PDF (${scannedPages.size})", maxLines = 1)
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
