package com.nextscan.app.ui.components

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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.domain.model.OcrSearchMatch
import com.nextscan.app.domain.model.TrashedDocumentEntry
import com.nextscan.app.ui.theme.NextScanGlassCard
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Insignia contextual de coincidencia OCR dentro de una tarjeta documental:
 * muestra la página exacta y el fragmento hallado con contraste WCAG AA.
 */
@Composable
fun OcrMatchSnippetBadge(
  match: OcrSearchMatch,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
    modifier = modifier.fillMaxWidth().testTag("ocr_match_${match.docId}"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.FindInPage,
        contentDescription = s.tr("Coincidencia en contenido OCR", "OCR content match"),
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 1.dp).size(14.dp),
      )
      Text(
        text = s.tr("Pág. ${match.pageIndex0Based + 1}: «${match.snippet}»", "p. ${match.pageIndex0Based + 1}: \"${match.snippet}\""),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Hoja modal unificada «Bóveda y Respaldo»: agrupa exportación ZIP, restauración ZIP,
 * indexación OCR de pendientes y acceso a la papelera de 30 días sin saturar la cabecera de 360 dp.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultToolsBottomSheet(
  totalDocuments: Int,
  indexedDocuments: Int,
  trashedCount: Int,
  onExportZipBackup: () -> Unit,
  onRestoreZipBackup: () -> Unit,
  onIndexPendingOcr: () -> Unit,
  onOpenTrash: () -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val pendingOcrCount = (totalDocuments - indexedDocuments).coerceAtLeast(0)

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
        text = s.tr("Bóveda y respaldo local", "Local vault & backup"),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text =
          s.tr(
            "$indexedDocuments de $totalDocuments PDFs buscables por OCR • $trashedCount en papelera",
            "$indexedDocuments of $totalDocuments OCR-indexed PDFs • $trashedCount in trash",
          ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
      )

      if (totalDocuments > 0) {
        SheetActionRow(
          icon = Icons.Rounded.Archive,
          title = s.tr("Exportar respaldo ZIP", "Export ZIP backup"),
          subtitle = s.tr("$totalDocuments PDFs con carpetas e índice OCR", "$totalDocuments PDFs with folders & OCR index"),
          modifier = Modifier.testTag("btn_hoja_exportar_zip"),
        ) {
          onDismiss()
          onExportZipBackup()
        }
      }

      SheetActionRow(
        icon = Icons.Rounded.Unarchive,
        title = s.tr("Restaurar desde respaldo ZIP", "Restore from ZIP backup"),
        subtitle = s.tr("Importa PDFs sin sobrescribir los existentes", "Import PDFs without overwriting existing files"),
        modifier = Modifier.testTag("btn_hoja_restaurar_zip"),
      ) {
        onDismiss()
        onRestoreZipBackup()
      }

      if (totalDocuments > 0) {
        val ocrTitle =
          if (pendingOcrCount > 0) s.tr("Indexar texto OCR ($pendingOcrCount pendientes)", "Index OCR text ($pendingOcrCount pending)")
          else s.tr("Índice OCR al día", "OCR index up to date")
        SheetActionRow(
          icon = Icons.Rounded.FindInPage,
          title = ocrTitle,
          subtitle = s.tr(
            "$indexedDocuments de $totalDocuments documentos buscables sin conexión",
            "$indexedDocuments of $totalDocuments offline-searchable docs",
          ),
          modifier = Modifier.testTag("btn_hoja_indexar_ocr"),
        ) {
          onDismiss()
          onIndexPendingOcr()
        }
      }

      SheetActionRow(
        icon = Icons.Rounded.DeleteSweep,
        title = if (trashedCount > 0) s.tr("Papelera ($trashedCount)", "Trash ($trashedCount)") else s.tr("Papelera (vacía)", "Trash (empty)"),
        subtitle = s.tr("Recupera archivos eliminados durante 30 días", "Recover deleted files for 30 days"),
        modifier = Modifier.testTag("btn_hoja_abrir_papelera"),
      ) {
        onDismiss()
        onOpenTrash()
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(20.dp))
    }
  }
}

/**
 * Hoja modal de Papelera Temporal (30 días): muestra archivos recuperables con su cuenta regresiva,
 * permite restaurar conservando carpeta e índice OCR, eliminar definitivamente o vaciar la papelera.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashBottomSheet(
  trashedDocuments: List<TrashedDocumentEntry>,
  onRestore: (String) -> Unit,
  onDeletePermanently: (String) -> Unit,
  onEmptyTrash: () -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var confirmEmpty by remember { mutableStateOf(false) }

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
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(s.tr("Papelera (30 días)", "Trash (30 days)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            text = s.tr("Los archivos se eliminan automáticamente al cumplirse 30 días.", "Files are permanently deleted after 30 days."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (trashedDocuments.isEmpty()) {
        NextScanGlassCard(modifier = Modifier.fillMaxWidth(), hazeState = null) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Text(s.tr("La papelera está vacía", "Trash is empty"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
              text = s.tr("Cuando elimines un documento podrás recuperarlo aquí durante 30 días.", "Deleted documents can be restored here for 30 days."),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        trashedDocuments.forEach { item ->
          TrashDocumentRow(
            item = item,
            onRestore = { onRestore(item.trashId) },
            onDeletePermanently = { onDeletePermanently(item.trashId) },
          )
        }
        FilledTonalButton(
          onClick = { confirmEmpty = true },
          modifier = Modifier.fillMaxWidth().testTag("btn_vaciar_papelera"),
        ) {
          Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(8.dp))
          Text(s.tr("Vaciar papelera (${trashedDocuments.size})", "Empty trash (${trashedDocuments.size})"), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(20.dp))
    }
  }

  if (confirmEmpty) {
    AlertDialog(
      onDismissRequest = { confirmEmpty = false },
      title = { Text(s.tr("Vaciar papelera", "Empty trash")) },
      text = {
        Text(
          s.tr(
            "Se eliminarán definitivamente ${trashedDocuments.size} documentos. Esta acción no se puede deshacer.",
            "${trashedDocuments.size} documents will be permanently deleted. This cannot be undone.",
          ),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            confirmEmpty = false
            onEmptyTrash()
          },
          modifier = Modifier.testTag("btn_confirmar_vaciar_papelera"),
        ) { Text(s.tr("Vaciar", "Empty"), color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text(s.cancelButton) } },
    )
  }
}

@Composable
private fun TrashDocumentRow(
  item: TrashedDocumentEntry,
  onRestore: () -> Unit,
  onDeletePermanently: () -> Unit,
) {
  val s = nextScanStrings()
  val days = item.remainingDays()
  val expiryLabel =
    if (days == 1) s.tr("Expira en 1 día", "Expires in 1 day")
    else s.tr("Expira en $days días", "Expires in $days days")
  val folderSuffix = if (item.originalFolder.isNotBlank()) " • ${item.originalFolder}" else ""

  NextScanGlassCard(modifier = Modifier.fillMaxWidth().testTag("trash_card_${item.trashId}"), hazeState = null) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = item.displayName,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$expiryLabel • ${item.pageCount} ${s.tr("pág.", "p.")} • ${MemoryGuard.formatSizeHuman(item.sizeBytes)}$folderSuffix",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onRestore, modifier = Modifier.testTag("btn_restaurar_papelera_${item.trashId}")) {
        Icon(
          Icons.Rounded.RestoreFromTrash,
          contentDescription = s.tr("Restaurar ${item.displayName}", "Restore ${item.displayName}"),
          tint = MaterialTheme.colorScheme.primary,
        )
      }
      IconButton(onClick = onDeletePermanently, modifier = Modifier.testTag("btn_purgar_papelera_${item.trashId}")) {
        Icon(
          Icons.Rounded.DeleteForever,
          contentDescription = s.tr("Eliminar definitivamente ${item.displayName}", "Delete permanently ${item.displayName}"),
          tint = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}
