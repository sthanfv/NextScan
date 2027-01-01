package com.nextscan.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.DocumentTimeFormatter
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.storage.PublicDownloadsExporter
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings
import kotlinx.coroutines.launch

/**
 * Menú inferior de opciones de un documento PDF con **ficha explícita de ubicación en el teléfono**
 * (Bóveda privada vs. copia visible en `Almacenamiento interno / Descargas / NextScan /`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocumentActionsBottomSheet(
  entry: PdfDocumentEntry,
  isSelectedForMerge: Boolean,
  isOcrIndexed: Boolean,
  onDismiss: () -> Unit,
  onOpenEditor: () -> Unit,
  onToggleMerge: () -> Unit,
  onRequestRename: () -> Unit,
  onRequestMoveFolder: () -> Unit,
  onCompressPdf: () -> Unit,
  onIndexOcr: () -> Unit,
  onOpenConverter: () -> Unit,
  onMakeSearchableOcr: () -> Unit,
  onProtectWithPassword: () -> Unit,
  onExportSaf: () -> Unit,
  onShare: () -> Unit,
  onRequestDelete: () -> Unit,
  onTogglePin: () -> Unit = {},
  onOpenAdvancedTools: () -> Unit = {},
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val strings = nextScanStrings()
  var exportedPathNotice by remember { mutableStateOf<String?>(null) }
  var isSavingCopy by remember { mutableStateOf(false) }

  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        entry.displayName,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      val timestamp = DocumentTimeFormatter.formatActivityTimestamp(entry.updatedAtMs)
      val pageUnit = if (entry.pageCount == 1) strings.pageSingular else strings.pagePlural
      Text(
        text = "$timestamp • ${entry.pageCount} $pageUnit • ${MemoryGuard.formatSizeHuman(entry.sizeBytes)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("ficha_ubicacion_documento"),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
              Icons.Rounded.FolderSpecial,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text =
                if (entry.folder.isNotBlank()) {
                  strings.tr("Guardado en: Bóveda privada · ${entry.folder}", "Saved in: Private vault · ${entry.folder}")
                } else {
                  strings.tr("Guardado en: Bóveda privada de NextScan", "Saved in: NextScan Private Vault")
                },
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Text(
            text =
              strings.tr(
                "Protegido dentro de la app (oculto a otras aplicaciones; si desinstalas la app sin guardar copia se borrará).",
                "Protected inside the app (hidden from other apps; deleted if you uninstall without saving an external copy).",
              ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FilledTonalButton(
            enabled = !isSavingCopy,
            onClick = {
              isSavingCopy = true
              scope.launch {
                PublicDownloadsExporter.savePdfToDownloads(context, entry).fold(
                  onSuccess = {
                    val fullMsg =
                      strings.tr(
                        "Copia guardada en: Almacenamiento interno / Descargas / NextScan / ${entry.displayName}.pdf",
                        "Copy saved to: Internal storage / Downloads / NextScan / ${entry.displayName}.pdf",
                      )
                    exportedPathNotice = fullMsg
                    Toast.makeText(context, fullMsg, Toast.LENGTH_LONG).show()
                  },
                  onFailure = { e ->
                    exportedPathNotice = e.message ?: strings.tr("No se pudo guardar en Descargas.", "Could not save to Downloads.")
                  },
                )
                isSavingCopy = false
              }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("accion_doc_guardar_descargas"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
            Text(
              text = strings.tr("  Guardar copia visible en Descargas/NextScan", "  Save visible copy to Downloads/NextScan"),
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          exportedPathNotice?.let { msg ->
            Text(
              text = msg,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }

      SheetActionRow(Icons.Rounded.EditNote, strings.actionEditPdf) {
        onDismiss()
        onOpenEditor()
      }
      SheetActionRow(Icons.Rounded.Transform, strings.actionConvert) {
        onDismiss()
        onOpenConverter()
      }
      SheetActionRow(
        Icons.Rounded.AutoFixHigh,
        strings.tr("Arsenal PDF Avanzado", "Advanced PDF Arsenal"),
        modifier = Modifier.testTag("accion_doc_arsenal_fase2"),
      ) {
        onDismiss()
        onOpenAdvancedTools()
      }
      SheetActionRow(
        Icons.Rounded.FindInPage,
        if (isOcrIndexed) strings.tr("Re-indexar texto OCR", "Re-index OCR text") else strings.tr("Indexar texto OCR", "Index OCR text"),
      ) {
        onDismiss()
        onIndexOcr()
      }
      SheetActionRow(Icons.Rounded.FindInPage, strings.toolMakeSearchableTitle, modifier = Modifier.testTag("accion_doc_pdf_buscable")) {
        onDismiss()
        onMakeSearchableOcr()
      }
      SheetActionRow(Icons.Rounded.Lock, strings.toolProtectPdfTitle, modifier = Modifier.testTag("accion_doc_proteger_clave")) {
        onDismiss()
        onProtectWithPassword()
      }
      SheetActionRow(
        Icons.Rounded.PushPin,
        if (entry.isPinned) strings.tr("Quitar de fijados", "Unpin from top") else strings.tr("Fijar arriba", "Pin to top"),
        modifier = Modifier.testTag("accion_doc_fijar"),
      ) {
        onDismiss()
        onTogglePin()
      }
      SheetActionRow(
        Icons.AutoMirrored.Rounded.CallMerge,
        if (isSelectedForMerge) {
          strings.tr("Quitar de selección múltiple", "Remove from selection")
        } else {
          strings.tr("Seleccionar (lote / unir)", "Select (batch / merge)")
        },
        modifier = Modifier.testTag("accion_doc_seleccionar"),
      ) {
        onDismiss()
        onToggleMerge()
      }
      SheetActionRow(Icons.Rounded.DriveFileRenameOutline, strings.actionRename) {
        onDismiss()
        onRequestRename()
      }
      SheetActionRow(Icons.AutoMirrored.Rounded.DriveFileMove, strings.actionMoveFolder) {
        onDismiss()
        onRequestMoveFolder()
      }
      SheetActionRow(Icons.Rounded.Compress, strings.actionCompress) {
        onDismiss()
        onCompressPdf()
      }
      SheetActionRow(
        Icons.Rounded.FileDownload,
        strings.tr("Elegir otra carpeta del teléfono…", "Choose another device folder…"),
      ) {
        onDismiss()
        onExportSaf()
      }
      SheetActionRow(Icons.Rounded.Share, strings.actionShare) {
        onDismiss()
        onShare()
      }
      SheetActionRow(Icons.Rounded.DeleteOutline, strings.actionMoveToTrash, tint = MaterialTheme.colorScheme.error) {
        onDismiss()
        onRequestDelete()
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}
