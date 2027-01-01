package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.LIBRARY_FILTER_PINNED
import com.nextscan.app.domain.model.LIBRARY_FILTER_RECENT
import com.nextscan.app.domain.model.LIBRARY_RECENT_WINDOW_MS
import com.nextscan.app.domain.model.OcrSearchMatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Filtra y ordena los documentos de la biblioteca manteniendo siempre los documentos fijados arriba.
 * Soporta los filtros rápidos virtuales de Recientes (últimos 7 días) y Fijados.
 */
fun filterAndSortLibraryDocuments(
  documents: List<PdfDocumentEntry>,
  searchQuery: String,
  selectedFolder: String,
  sortOrder: DocumentSortOrder,
  ocrMatches: Map<String, OcrSearchMatch>,
  nowMs: Long = System.currentTimeMillis(),
): List<PdfDocumentEntry> {
  val normalizedQuery = VaultOcrIndexStore.normalizeForSearch(searchQuery.trim())
  val base =
    documents.filter { doc ->
      val filterOk =
        when (selectedFolder) {
          "" -> true
          LIBRARY_FILTER_RECENT -> (nowMs - doc.updatedAtMs) <= LIBRARY_RECENT_WINDOW_MS
          LIBRARY_FILTER_PINNED -> doc.isPinned
          else -> doc.folder.equals(selectedFolder, ignoreCase = true)
        }
      val titleOk =
        normalizedQuery.isEmpty() ||
          VaultOcrIndexStore.normalizeForSearch(doc.displayName).contains(normalizedQuery)
      val contentOk = doc.id in ocrMatches
      filterOk && (titleOk || contentOk)
    }
  val comparator =
    when (sortOrder) {
      DocumentSortOrder.RECIENTES ->
        compareByDescending<PdfDocumentEntry> { it.isPinned }
          .thenByDescending { it.updatedAtMs }
      DocumentSortOrder.NOMBRE_AZ ->
        compareByDescending<PdfDocumentEntry> { it.isPinned }
          .thenBy { it.displayName.lowercase() }
      DocumentSortOrder.PESO ->
        compareByDescending<PdfDocumentEntry> { it.isPinned }
          .thenByDescending { it.sizeBytes }
    }
  return base.sortedWith(comparator)
}

/** Barra horizontal de filtros rápidos (Todos, Recientes, Fijados), carpetas locales y criterio de orden. */
@Composable
fun LibraryFilterAndSortBar(
  selectedFolder: String,
  sortOrder: DocumentSortOrder,
  onSelectFolder: (String) -> Unit,
  onSelectSortOrder: (DocumentSortOrder) -> Unit,
  availableFolders: List<String> = DEFAULT_DOCUMENT_FOLDERS,
  pinnedCount: Int = 0,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  var sortMenuExpanded by remember { mutableStateOf(false) }

  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = selectedFolder == "",
        onClick = { onSelectFolder("") },
        label = { Text(s.tr("Todos", "All"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("chip_carpeta_todos"),
      )
      FilterChip(
        selected = selectedFolder == LIBRARY_FILTER_RECENT,
        onClick = { onSelectFolder(LIBRARY_FILTER_RECENT) },
        leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(s.tr("Recientes", "Recent"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("chip_filtro_recientes"),
      )
      if (pinnedCount > 0 || selectedFolder == LIBRARY_FILTER_PINNED) {
        FilterChip(
          selected = selectedFolder == LIBRARY_FILTER_PINNED,
          onClick = { onSelectFolder(LIBRARY_FILTER_PINNED) },
          leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(s.tr("Fijados", "Pinned"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.testTag("chip_filtro_favoritos"),
        )
      }
      remember(availableFolders) { availableFolders.distinct() }.forEach { folder ->
        val selected = selectedFolder == folder
        val tagKey = folder.lowercase()
        FilterChip(
          selected = selected,
          onClick = { onSelectFolder(folder) },
          label = { Text(folder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.testTag("chip_carpeta_$tagKey"),
        )
      }
    }

    Box {
      val sortLabel =
        when (sortOrder) {
          DocumentSortOrder.RECIENTES -> s.tr("Recientes", "Recent")
          DocumentSortOrder.NOMBRE_AZ -> s.tr("Nombre A-Z", "Name A-Z")
          DocumentSortOrder.PESO -> s.tr("Mayor peso", "Largest size")
        }
      IconButton(
        onClick = { sortMenuExpanded = true },
        modifier = Modifier.testTag("btn_ordenar_biblioteca"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.Sort,
          contentDescription = s.tr("Ordenar por $sortLabel", "Sort by $sortLabel"),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
        DocumentSortOrder.entries.forEach { option ->
          val optLabel =
            when (option) {
              DocumentSortOrder.RECIENTES -> s.tr("Recientes", "Recent")
              DocumentSortOrder.NOMBRE_AZ -> s.tr("Nombre A-Z", "Name A-Z")
              DocumentSortOrder.PESO -> s.tr("Mayor peso", "Largest size")
            }
          DropdownMenuItem(
            text = { Text(optLabel) },
            leadingIcon = {
              if (option == sortOrder) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
              }
            },
            onClick = {
              sortMenuExpanded = false
              onSelectSortOrder(option)
            },
          )
        }
      }
    }
  }
}

/**
 * Barra contextual de acciones en lote para la biblioteca («Cristal Vivo» con capa de vidrio
 * aislada detrás de los controles y objetivos táctiles `≥ 48 dp` aptos para `360 dp`).
 */
@Composable
fun LibraryBatchSelectionBar(
  selectedCount: Int,
  allVisibleSelected: Boolean,
  onToggleSelectAll: () -> Unit,
  onClearSelection: () -> Unit,
  onShareSelected: () -> Unit,
  onMoveSelected: () -> Unit,
  onSaveSelectedToDownloads: () -> Unit,
  onMergeSelected: () -> Unit,
  onDeleteSelected: () -> Unit,
  onMergeWithOutlines: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val barShape = RoundedCornerShape(16.dp)
  NextScanGlassSurface(shape = barShape, modifier = modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        AdaptiveSingleLineText(
          text =
            if (selectedCount == 1) s.tr("1 seleccionado", "1 selected")
            else s.tr("$selectedCount seleccionados", "$selectedCount selected"),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          minFontSize = 10.5.sp,
          modifier = Modifier.weight(1f).testTag("txt_conteo_seleccion_lote"),
        )
        TextButton(
          onClick = onToggleSelectAll,
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_seleccionar_todos_lote"),
        ) {
          Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          AdaptiveSingleLineText(
            text = if (allVisibleSelected) s.tr("Ninguno", "None") else s.tr("Todos", "All"),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            minFontSize = 10.sp,
          )
        }
        IconButton(
          onClick = onClearSelection,
          modifier = Modifier.testTag("btn_limpiar_seleccion_lote"),
        ) {
          Icon(
            Icons.Rounded.Close,
            contentDescription = s.tr("Salir de selección múltiple", "Exit multi-select"),
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BatchActionChip(
          icon = Icons.Rounded.Share,
          label = s.tr("Compartir", "Share"),
          tag = "btn_lote_compartir",
          onClick = onShareSelected,
        )
        BatchActionChip(
          icon = Icons.AutoMirrored.Rounded.DriveFileMove,
          label = s.tr("Carpeta", "Folder"),
          tag = "btn_lote_mover_carpeta",
          onClick = onMoveSelected,
        )
        BatchActionChip(
          icon = Icons.Rounded.Download,
          label = s.tr("Descargas", "Downloads"),
          tag = "btn_lote_guardar_descargas",
          onClick = onSaveSelectedToDownloads,
        )
        if (selectedCount >= 2) {
          BatchActionChip(
            icon = Icons.AutoMirrored.Rounded.CallMerge,
            label = s.tr("Unir ($selectedCount)", "Merge ($selectedCount)"),
            tag = "btn_unir_seleccionados",
            onClick = onMergeSelected,
          )
          if (onMergeWithOutlines != null) {
            BatchActionChip(
              icon = Icons.AutoMirrored.Rounded.CallMerge,
              label = s.tr("Unir + Índice", "Merge + TOC"),
              tag = "btn_unir_con_indice",
              onClick = onMergeWithOutlines,
            )
          }
        }
        BatchActionChip(
          icon = Icons.Rounded.DeleteOutline,
          label = s.tr("Papelera", "Trash"),
          tag = "btn_lote_borrar_papelera",
          onClick = onDeleteSelected,
        )
      }
    }
  }
}

@Composable
private fun BatchActionChip(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tag: String,
  onClick: () -> Unit,
) {
  FilledTonalButton(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.heightIn(min = 48.dp).testTag(tag),
  ) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
    Spacer(modifier = Modifier.width(6.dp))
    AdaptiveSingleLineText(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSecondaryContainer,
      minFontSize = 10.sp,
    )
  }
}
