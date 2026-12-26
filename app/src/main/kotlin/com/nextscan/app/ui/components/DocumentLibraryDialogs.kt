package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.PdfDocumentEntry

/** Barra horizontal de carpetas locales (*Todos, Personal, Trabajo, Trámites* y personalizadas) y orden. */
@Composable
fun LibraryFilterAndSortBar(
  selectedFolder: String,
  sortOrder: DocumentSortOrder,
  onSelectFolder: (String) -> Unit,
  onSelectSortOrder: (DocumentSortOrder) -> Unit,
  availableFolders: List<String> = DEFAULT_DOCUMENT_FOLDERS,
  modifier: Modifier = Modifier,
) {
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
      val folders = remember(availableFolders) { listOf("") + availableFolders.distinct() }
      folders.forEach { folder ->
        val selected = selectedFolder == folder
        val label = folder.ifBlank { "Todos" }
        FilterChip(
          selected = selected,
          onClick = { onSelectFolder(folder) },
          label = { Text(label, maxLines = 1) },
          modifier = Modifier.testTag("chip_carpeta_${label.lowercase()}"),
        )
      }
    }

    Box {
      IconButton(
        onClick = { sortMenuExpanded = true },
        modifier = Modifier.testTag("btn_ordenar_biblioteca"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.Sort,
          contentDescription = "Ordenar por ${sortOrder.label}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
        DocumentSortOrder.entries.forEach { option ->
          DropdownMenuItem(
            text = { Text(option.label) },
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

/** Diálogo limpio para renombrar un PDF local en la biblioteca. */
@Composable
fun RenameDocumentDialog(
  document: PdfDocumentEntry,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var newName by remember(document.id) { mutableStateOf(document.displayName) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Renombrar documento") },
    text = {
      OutlinedTextField(
        value = newName,
        onValueChange = { newName = it },
        singleLine = true,
        label = { Text("Nuevo nombre") },
        modifier = Modifier.fillMaxWidth().testTag("input_renombrar_doc"),
      )
    },
    confirmButton = {
      TextButton(
        enabled = newName.trim().isNotEmpty(),
        onClick = { onConfirm(newName.trim()) },
        modifier = Modifier.testTag("btn_confirmar_renombrar"),
      ) { Text("Guardar") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

/** Diálogo para clasificar un PDF en una carpeta local (*Personal, Trabajo, Trámites* o personalizada). */
@Composable
fun MoveToFolderDialog(
  document: PdfDocumentEntry,
  onDismiss: () -> Unit,
  onSelectFolder: (String) -> Unit,
  availableFolders: List<String> = DEFAULT_DOCUMENT_FOLDERS,
) {
  val options = remember(availableFolders) { listOf("") + availableFolders.distinct() }
  var customFolder by remember(document.id) { mutableStateOf("") }
  val cleanCustom = VaultMetadataStore.sanitizeFolderName(customFolder)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Mover a carpeta") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "Elige la carpeta local para «${document.displayName}»:",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 6.dp),
        )
        options.forEach { folder ->
          val label = folder.ifBlank { "Sin carpeta" }
          val isCurrent = document.folder == folder
          TextButton(
            onClick = { onSelectFolder(folder) },
            modifier = Modifier.fillMaxWidth().testTag("btn_elegir_carpeta_${label.lowercase()}"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(label)
              }
              if (isCurrent) {
                Icon(Icons.Rounded.Check, contentDescription = "Carpeta actual", modifier = Modifier.size(18.dp))
              }
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = customFolder,
            onValueChange = { customFolder = it.take(VaultMetadataStore.MAX_FOLDER_NAME_LENGTH) },
            singleLine = true,
            label = { Text("Nueva carpeta") },
            modifier = Modifier.weight(1f).testTag("input_carpeta_personalizada"),
          )
          TextButton(
            enabled = cleanCustom.isNotEmpty(),
            onClick = { onSelectFolder(cleanCustom) },
            modifier = Modifier.testTag("btn_crear_carpeta_personalizada"),
          ) { Text("Crear") }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Cerrar") }
    },
  )
}
