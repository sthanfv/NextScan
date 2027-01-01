package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.DocumentTimeFormatter
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.storage.VaultOcrIndexStore
import com.nextscan.app.domain.model.DevicePdfEntry
import com.nextscan.app.domain.model.LinkedPdfFolder
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Hoja Material 3 **«PDFs en tu teléfono»**: descubre y abre PDFs almacenados fuera de la bóveda
 * (carpetas SAF conectadas por el usuario + PDFs públicos en `MediaStore`) en Modo Lectura Rápida
 * sin duplicarlos y sin pedir permisos invasivos de almacenamiento.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicePdfExplorerSheet(
  devicePdfs: List<DevicePdfEntry>,
  linkedFolders: List<LinkedPdfFolder>,
  isLoading: Boolean,
  onConnectFolder: () -> Unit,
  onUnlinkFolder: (String) -> Unit,
  onRefresh: () -> Unit,
  onOpenQuickView: (DevicePdfEntry) -> Unit,
  onImportToVault: (DevicePdfEntry) -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var query by remember { mutableStateOf("") }

  val filtered =
    remember(devicePdfs, query) {
      val q = VaultOcrIndexStore.normalizeForSearch(query.trim())
      if (q.isEmpty()) devicePdfs
      else devicePdfs.filter {
        VaultOcrIndexStore.normalizeForSearch(it.displayName).contains(q) ||
          VaultOcrIndexStore.normalizeForSearch(it.folderLabel).contains(q)
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("hoja_pdfs_dispositivo"),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
          AdaptiveSingleLineText(
            text = s.tr("PDFs en tu teléfono", "PDFs on your phone"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          AdaptiveSingleLineText(
            text = s.tr("Abre al instante sin duplicar archivos", "Open instantly without duplicating files"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onRefresh, modifier = Modifier.testTag("btn_refrescar_pdfs_dispositivo")) {
          Icon(Icons.Rounded.Refresh, contentDescription = s.tr("Actualizar lista", "Refresh list"))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilledTonalButton(
          onClick = onConnectFolder,
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_conectar_carpeta_pdf"),
        ) {
          Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          AdaptiveSingleLineText(
            text = s.tr("Conectar carpeta", "Link folder"),
            style = MaterialTheme.typography.labelLarge,
          )
        }
        if (linkedFolders.isNotEmpty()) {
          Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            linkedFolders.forEach { folder ->
              InputChip(
                selected = true,
                onClick = { onUnlinkFolder(folder.treeUriString) },
                leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = s.tr("Desconectar", "Unlink"), modifier = Modifier.size(14.dp)) },
                label = { Text(folder.displayLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("chip_carpeta_enlazada_${folder.displayLabel.lowercase()}"),
              )
            }
          }
        }
      }

      if (devicePdfs.isNotEmpty()) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it.take(80) },
          singleLine = true,
          placeholder = { Text(s.tr("Filtrar por nombre o carpeta…", "Filter by name or folder…"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.fillMaxWidth().testTag("input_buscar_pdfs_dispositivo"),
        )
      }

      when {
        isLoading -> {
          Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }
        filtered.isEmpty() -> {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = s.tr("Aún no vemos carpetas externas conectadas.", "No linked phone folders found yet."),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = s.tr(
                  "Pulsa «Conectar carpeta» y elige Descargas, Documentos o WhatsApp Documents una sola vez. " +
                    "NextScan los leerá directo sin copiarlos ni pedir acceso total al teléfono.",
                  "Tap \"Link folder\" and pick Downloads, Documents, or WhatsApp Documents once. " +
                    "NextScan reads them directly without duplicating files or asking for broad storage access.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        else -> {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            items(filtered, key = { it.uriString }) { item ->
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                    .clickable {
                      onDismiss()
                      onOpenQuickView(item)
                    }
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                    .testTag("item_pdf_dispositivo_${item.displayName}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  val timePart = if (item.modifiedAtMs > 0L) "${DocumentTimeFormatter.formatActivityTimestamp(item.modifiedAtMs)} • " else ""
                  Text(
                    text = "$timePart${MemoryGuard.formatSizeHuman(item.sizeBytes)} • ${item.folderLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(
                  onClick = {
                    onDismiss()
                    onImportToVault(item)
                  },
                  modifier = Modifier.testTag("btn_guardar_boveda_${item.displayName}"),
                ) {
                  Icon(
                    Icons.Rounded.LibraryAdd,
                    contentDescription = s.tr("Guardar copia en bóveda", "Save copy to vault"),
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }
        }
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
  }
}
