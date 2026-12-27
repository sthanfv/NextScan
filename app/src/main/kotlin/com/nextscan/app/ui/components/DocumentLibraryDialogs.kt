package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.nextscan.app.BuildConfig
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.DocumentSortOrder
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanGlassCard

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

/** Tarjeta de estado vacío o sin coincidencias de la biblioteca de Documentos. */
@Composable
fun DocumentsEmptyStateCard(
  hasAnyDocuments: Boolean,
  selectedFolder: String,
  searchQuery: String,
  modifier: Modifier = Modifier,
) {
  NextScanGlassCard(modifier = modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(
        Icons.Rounded.FolderCopy,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(38.dp),
      )
      Text(
        text =
          when {
            !hasAnyDocuments -> "Sin documentos todavía"
            selectedFolder.isNotBlank() && searchQuery.isBlank() -> "Sin archivos en «$selectedFolder»"
            else -> "Sin resultados para «$searchQuery»"
          },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text =
          if (!hasAnyDocuments) {
            "Pulsa «Escanear» o «+» para importar un PDF y trabajar 100 % sin conexión."
          } else {
            "Prueba otra carpeta o cambia el criterio de búsqueda."
          },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * Fila secundaria adaptativa de píldoras de la cabecera de Documentos (conteo, Cambios,
 * skin Mica/Cristal y acceso rápido a Papelera) con objetivo táctil accesible `≥ 48 dp`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryHeaderStatusPills(
  documentCount: Int,
  trashedCount: Int,
  glassDecision: GlassDecision,
  onOpenChangelog: () -> Unit,
  onOpenAppearance: () -> Unit,
  onOpenTrash: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FlowRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = if (documentCount == 0) "Sin archivos" else "$documentCount ${if (documentCount == 1) "archivo" else "archivos"}",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HeaderTappablePill(tag = "btn_ver_changelog", onClick = onOpenChangelog) {
      Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
        Text(
          text = "v${BuildConfig.VERSION_NAME} • Cambios",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
      }
    }
    HeaderTappablePill(tag = "btn_apariencia_skin", onClick = onOpenAppearance) {
      Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)) {
        Row(
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = "Apariencia y efectos visuales",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp),
          )
          Text(
            text = glassDecision.effectiveTier.shortLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        }
      }
    }
    if (trashedCount > 0) {
      HeaderTappablePill(tag = "btn_papelera_pildora", onClick = onOpenTrash) {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f)) {
          Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteSweep,
              contentDescription = "Abrir papelera",
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = "Papelera ($trashedCount)",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HeaderTappablePill(
  tag: String,
  onClick: () -> Unit,
  content: @Composable () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(50))
        .clickable(role = Role.Button, onClick = onClick)
        .testTag(tag),
  ) {
    content()
  }
}

