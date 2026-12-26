package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanGlassCard

/** Buscador local minimalista basado en `TextFieldState` (API moderna Compose sin advertencias). */
@Composable
fun LibrarySearchBar(
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val textState = rememberTextFieldState()
  val currentText = textState.text.toString()

  LaunchedEffect(currentText) {
    onQueryChange(currentText)
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        Icons.Rounded.Search,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
      )
      Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
        if (currentText.isEmpty()) {
          Text(
            text = "Buscar documento...",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        BasicTextField(
          state = textState,
          lineLimits = TextFieldLineLimits.SingleLine,
          textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
          modifier = Modifier.fillMaxWidth(),
        )
      }
      if (currentText.isNotEmpty()) {
        IconButton(onClick = { textState.clearText() }) {
          Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda", modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}

/**
 * Tarjeta documental limpia de 1 fila (*Content-First*): miniatura real `ARGB_8888`, 2 niveles de
 * texto (título + metadato) y menú contextual `⋮` sin botones repetidos.
 */
@Composable
fun DocumentRowCard(
  entry: PdfDocumentEntry,
  isSelectedForMerge: Boolean,
  mergeModeActive: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  onToggleMerge: () -> Unit,
  onOpenViewer: () -> Unit,
  onOpenEditor: () -> Unit,
  onExportSaf: () -> Unit,
  onShare: () -> Unit,
  onRequestDelete: () -> Unit,
  onRequestRename: () -> Unit = {},
  onRequestMoveFolder: () -> Unit = {},
  onCompressPdf: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val coverBitmap by produceState<Bitmap?>(initialValue = null, entry.filePath, entry.updatedAtMs) {
    value = thumbnailLoader.loadPdfPageThumbnail(entry.filePath, pageIndex = 0, versionTag = entry.updatedAtMs)
  }

  NextScanGlassCard(
    selected = isSelectedForMerge,
    modifier =
      modifier
        .fillMaxWidth()
        .clip(MaterialTheme.shapes.medium)
        .clickable { if (mergeModeActive) onToggleMerge() else onOpenViewer() }
        .testTag("doc_card_${entry.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier
            .size(width = 44.dp, height = 60.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White)
            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center,
      ) {
        val bmp = coverBitmap
        if (bmp != null) {
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Portada de ${entry.displayName}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            Icons.Rounded.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(22.dp),
          )
        }
        if (isSelectedForMerge) {
          Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = "Seleccionado",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(16.dp),
          )
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = entry.displayName,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val folderSuffix = if (entry.folder.isNotBlank()) " • ${entry.folder}" else ""
        Text(
          text =
            "${entry.pageCount} ${if (entry.pageCount == 1) "pág." else "págs."} • " +
              "${MemoryGuard.formatSizeHuman(entry.sizeBytes)}$folderSuffix",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Box {
        IconButton(
          onClick = { menuExpanded = true },
          modifier = Modifier.testTag("doc_menu_${entry.id}"),
        ) {
          Icon(
            Icons.Rounded.MoreVert,
            contentDescription = "Opciones del documento",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
          DropdownMenuItem(
            text = { Text("Editar PDF") },
            leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onOpenEditor()
            },
          )
          DropdownMenuItem(
            text = { Text(if (isSelectedForMerge) "Quitar de unión" else "Seleccionar para unir") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.CallMerge, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onToggleMerge()
            },
          )
          DropdownMenuItem(
            text = { Text("Renombrar") },
            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
            onClick = { menuExpanded = false; onRequestRename() },
          )
          DropdownMenuItem(
            text = { Text("Mover a carpeta") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
            onClick = { menuExpanded = false; onRequestMoveFolder() },
          )
          DropdownMenuItem(
            text = { Text("Comprimir (< 2 MB)") },
            leadingIcon = { Icon(Icons.Rounded.Compress, contentDescription = null) },
            onClick = { menuExpanded = false; onCompressPdf() },
          )
          DropdownMenuItem(
            text = { Text("Guardar copia") },
            leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onExportSaf()
            },
          )
          DropdownMenuItem(
            text = { Text("Compartir") },
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onShare()
            },
          )
          DropdownMenuItem(
            text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            onClick = {
              menuExpanded = false
              onRequestDelete()
            },
          )
        }
      }
    }
  }
}
