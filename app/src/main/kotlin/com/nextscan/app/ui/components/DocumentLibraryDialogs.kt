package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.domain.model.DEFAULT_DOCUMENT_FOLDERS
import com.nextscan.app.domain.model.LIBRARY_FILTER_PINNED
import com.nextscan.app.domain.model.LIBRARY_FILTER_RECENT
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanGlassCard
import com.nextscan.app.ui.theme.nextScanStrings

private const val MAX_DOCUMENT_NAME_LENGTH = 72

/** Diálogo limpio para renombrar un PDF local en la biblioteca con límite acotado y anti-doble envío. */
@Composable
fun RenameDocumentDialog(
  document: PdfDocumentEntry,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  val s = nextScanStrings()
  var newName by remember(document.id) { mutableStateOf(document.displayName.take(MAX_DOCUMENT_NAME_LENGTH)) }
  var submitted by remember(document.id) { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = { if (!submitted) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 480.dp),
    title = { Text(s.tr("Renombrar documento", "Rename document")) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
          value = newName,
          onValueChange = { if (!submitted) newName = it.take(MAX_DOCUMENT_NAME_LENGTH) },
          enabled = !submitted,
          singleLine = true,
          label = { Text(s.tr("Nuevo nombre", "New name")) },
          modifier = Modifier.fillMaxWidth().testTag("input_renombrar_doc"),
        )
        Text(
          text = "${newName.length}/$MAX_DOCUMENT_NAME_LENGTH",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.align(Alignment.End),
        )
      }
    },
    confirmButton = {
      TextButton(
        enabled = !submitted && newName.trim().isNotEmpty(),
        onClick = {
          val clean = newName.trim()
          if (!submitted && clean.isNotEmpty()) {
            submitted = true
            onConfirm(clean)
          }
        },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_confirmar_renombrar"),
      ) { Text(s.saveLabel) }
    },
    dismissButton = {
      TextButton(
        enabled = !submitted,
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) { Text(s.cancelButton) }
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
  val s = nextScanStrings()
  val options = remember(availableFolders) { listOf("") + availableFolders.distinct() }
  var customFolder by remember(document.id) { mutableStateOf("") }
  val cleanCustom = VaultMetadataStore.sanitizeFolderName(customFolder)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(s.actionMoveFolder) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = s.tr("Elige la carpeta local para «${document.displayName}»:", "Choose the local folder for \"${document.displayName}\":"),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 6.dp),
        )
        options.forEach { folder ->
          val tagKey = folder.ifBlank { "sin carpeta" }.lowercase()
          val label = folder.ifBlank { s.tr("Sin carpeta", "No folder") }
          val isCurrent = document.folder == folder
          TextButton(
            onClick = { onSelectFolder(folder) },
            modifier = Modifier.fillMaxWidth().testTag("btn_elegir_carpeta_$tagKey"),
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
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              if (isCurrent) {
                Icon(Icons.Rounded.Check, contentDescription = s.tr("Carpeta actual", "Current folder"), modifier = Modifier.size(18.dp))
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
            label = { Text(s.tr("Nueva carpeta", "New folder")) },
            modifier = Modifier.weight(1f).testTag("input_carpeta_personalizada"),
          )
          TextButton(
            enabled = cleanCustom.isNotEmpty(),
            onClick = { onSelectFolder(cleanCustom) },
            modifier = Modifier.testTag("btn_crear_carpeta_personalizada"),
          ) { Text(s.actionCreate) }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text(s.closeLabel) }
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
  val s = nextScanStrings()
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
            !hasAnyDocuments -> s.tr("Sin documentos todavía", "No documents yet")
            selectedFolder == LIBRARY_FILTER_RECENT && searchQuery.isBlank() ->
              s.tr("Sin documentos recientes (7 días)", "No recent documents (7 days)")
            selectedFolder == LIBRARY_FILTER_PINNED && searchQuery.isBlank() ->
              s.tr("No hay documentos fijados", "No pinned documents")
            selectedFolder.isNotBlank() && searchQuery.isBlank() ->
              s.tr("Sin archivos en «$selectedFolder»", "No files in \"$selectedFolder\"")
            else -> s.tr("Sin resultados para «$searchQuery»", "No results for \"$searchQuery\"")
          },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text =
          if (!hasAnyDocuments) {
            s.tr(
              "Pulsa «Escanear» o «+» para importar un PDF y trabajar 100 % sin conexión.",
              "Tap \"Scan\" or \"Create\" to import a PDF and work 100% offline.",
            )
          } else {
            s.tr("Prueba otra carpeta o cambia el criterio de búsqueda.", "Try another folder or adjust your search query.")
          },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * Subtítulo limpio bajo «Documentos» siguiendo el estándar Material 3 (Google Files / Drive):
 * muestra únicamente el conteo de archivos (y acceso directo a Papelera cuando tiene elementos).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryHeaderStatusPills(
  documentCount: Int,
  trashedCount: Int,
  onOpenTrash: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  FlowRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text =
        when {
          documentCount == 0 -> s.tr("Sin archivos", "No files")
          documentCount == 1 -> s.tr("1 archivo", "1 file")
          else -> s.tr("$documentCount archivos", "$documentCount files")
        },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.testTag("txt_conteo_documentos"),
    )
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
              contentDescription = s.tr("Abrir papelera", "Open trash"),
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = s.tr("Papelera ($trashedCount)", "Trash ($trashedCount)"),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onErrorContainer,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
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

/** Diálogo para mover varios PDFs seleccionados hacia una carpeta local o nueva. */
@Composable
fun BatchMoveToFolderDialog(
  selectedCount: Int,
  onDismiss: () -> Unit,
  onSelectFolder: (String) -> Unit,
  availableFolders: List<String> = DEFAULT_DOCUMENT_FOLDERS,
) {
  val s = nextScanStrings()
  val options = remember(availableFolders) { listOf("") + availableFolders.distinct() }
  var customFolder by remember { mutableStateOf("") }
  val cleanCustom = VaultMetadataStore.sanitizeFolderName(customFolder)
  AlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 480.dp),
    title = { Text(s.tr("Mover $selectedCount documentos", "Move $selectedCount documents")) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { folder ->
          val tagKey = folder.ifBlank { "sin carpeta" }.lowercase()
          val label = folder.ifBlank { s.tr("Sin carpeta", "No folder") }
          TextButton(
            onClick = { onSelectFolder(folder) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_lote_carpeta_$tagKey"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
              Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = customFolder, onValueChange = { customFolder = it.take(VaultMetadataStore.MAX_FOLDER_NAME_LENGTH) },
            singleLine = true, label = { Text(s.tr("Nueva carpeta", "New folder")) }, modifier = Modifier.weight(1f),
          )
          TextButton(
            enabled = cleanCustom.isNotEmpty(),
            onClick = { onSelectFolder(cleanCustom) },
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text(s.actionCreate) }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.closeLabel) } },
  )
}

/** Diálogo de confirmación antes de mover varios PDFs en lote a la papelera de 30 días. */
@Composable
fun BatchDeleteConfirmDialog(selectedCount: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  val s = nextScanStrings()
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(s.tr("Mover $selectedCount a la papelera", "Move $selectedCount to trash")) },
    text = {
      Text(
        s.tr(
          "Los documentos seleccionados permanecerán en la papelera 30 días antes de borrarse definitivamente.",
          "Selected documents will stay in Trash for 30 days before permanent deletion.",
        ),
      )
    },
    confirmButton = {
      TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_confirmar_borrar_lote")) {
        Text(s.actionMoveToTrash, color = MaterialTheme.colorScheme.error)
      }
    },
    dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.cancelButton) } },
  )
}

