package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.nextscan.app.core.DocumentTimeFormatter
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.OcrSearchMatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassCard
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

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

  val searchShape = RoundedCornerShape(12.dp)
  val glassTier = LocalGlassTier.current
  val backdropHazeState = LocalBackdropHazeState.current

  val searchModifier =
    modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .then(
        if (glassTier == GlassTier.FLAT) {
          Modifier
            .clip(searchShape)
            .background(MaterialTheme.colorScheme.surface, searchShape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, searchShape)
        } else {
          Modifier.nextScanGlass(shape = searchShape, hazeState = backdropHazeState)
        },
      )

  Box(modifier = searchModifier, contentAlignment = Alignment.Center) {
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
            text = nextScanStrings().searchPlaceholder,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        BasicTextField(
          state = textState,
          lineLimits = TextFieldLineLimits.SingleLine,
          textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
          modifier = Modifier.fillMaxWidth().testTag("input_buscar_biblioteca"),
        )
      }
      if (currentText.isNotEmpty()) {
        val clearDesc = nextScanStrings().tr("Limpiar búsqueda", "Clear search")
        IconButton(onClick = { textState.clearText() }) {
          Icon(Icons.Rounded.Close, contentDescription = clearDesc, modifier = Modifier.size(18.dp))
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
  onIndexOcr: () -> Unit = {},
  onOpenConverter: () -> Unit = {},
  onMakeSearchableOcr: () -> Unit = {},
  onProtectWithPassword: () -> Unit = {},
  isOcrIndexed: Boolean = false,
  ocrMatch: OcrSearchMatch? = null,
  modifier: Modifier = Modifier,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val coverBitmap by produceState<Bitmap?>(initialValue = null, entry.filePath, entry.updatedAtMs) {
    value = thumbnailLoader.loadPdfPageThumbnail(entry.filePath, pageIndex = 0, versionTag = entry.updatedAtMs)
  }

  NextScanGlassCard(
    selected = isSelectedForMerge,
    onClick = { if (mergeModeActive) onToggleMerge() else onOpenViewer() },
    modifier = modifier.fillMaxWidth().testTag("doc_card_${entry.id}"),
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

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = entry.displayName,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val s = nextScanStrings()
        val timeLabel = DocumentTimeFormatter.formatActivityTimestamp(entry.updatedAtMs)
        val folderSuffix = if (entry.folder.isNotBlank()) " • ${entry.folder}" else ""
        val ocrSuffix = if (isOcrIndexed && ocrMatch == null) " • OCR" else ""
        val pageUnit = if (entry.pageCount == 1) s.tr("pág.", "p.") else s.tr("págs.", "pp.")
        Text(
          text = "$timeLabel • ${entry.pageCount} $pageUnit • ${MemoryGuard.formatSizeHuman(entry.sizeBytes)}$folderSuffix$ocrSuffix",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (ocrMatch != null) {
          OcrMatchSnippetBadge(match = ocrMatch)
        }
      }

      val menuDesc = nextScanStrings().tr("Opciones del documento", "Document options")
      IconButton(
        onClick = { menuExpanded = true },
        modifier = Modifier.testTag("doc_menu_${entry.id}"),
      ) {
        Icon(
          Icons.Rounded.MoreVert,
          contentDescription = menuDesc,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }

  if (menuExpanded) {
    DocumentActionsBottomSheet(
      entry = entry,
      isSelectedForMerge = isSelectedForMerge,
      isOcrIndexed = isOcrIndexed,
      onDismiss = { menuExpanded = false },
      onOpenEditor = onOpenEditor,
      onToggleMerge = onToggleMerge,
      onRequestRename = onRequestRename,
      onRequestMoveFolder = onRequestMoveFolder,
      onCompressPdf = onCompressPdf,
      onIndexOcr = onIndexOcr,
      onOpenConverter = onOpenConverter,
      onMakeSearchableOcr = onMakeSearchableOcr,
      onProtectWithPassword = onProtectWithPassword,
      onExportSaf = onExportSaf,
      onShare = onShare,
      onRequestDelete = onRequestDelete,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DocumentActionsBottomSheet(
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
) {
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
      Text(entry.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
      val timestamp = DocumentTimeFormatter.formatActivityTimestamp(entry.updatedAtMs)
      val strings = nextScanStrings()
      val pageUnit = if (entry.pageCount == 1) strings.pageSingular else strings.pagePlural
      Text(
        text = "$timestamp • ${entry.pageCount} $pageUnit • ${MemoryGuard.formatSizeHuman(entry.sizeBytes)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
      )
      SheetActionRow(Icons.Rounded.EditNote, strings.actionEditPdf) { onDismiss(); onOpenEditor() }
      SheetActionRow(Icons.Rounded.Transform, strings.actionConvert) {
        onDismiss(); onOpenConverter()
      }
      SheetActionRow(
        Icons.Rounded.FindInPage,
        if (isOcrIndexed) strings.tr("Re-indexar texto OCR", "Re-index OCR text") else strings.tr("Indexar texto OCR", "Index OCR text"),
      ) {
        onDismiss(); onIndexOcr()
      }
      SheetActionRow(Icons.Rounded.FindInPage, strings.toolMakeSearchableTitle, modifier = Modifier.testTag("accion_doc_pdf_buscable")) {
        onDismiss(); onMakeSearchableOcr()
      }
      SheetActionRow(Icons.Rounded.Lock, strings.toolProtectPdfTitle, modifier = Modifier.testTag("accion_doc_proteger_clave")) {
        onDismiss(); onProtectWithPassword()
      }
      SheetActionRow(
        Icons.AutoMirrored.Rounded.CallMerge,
        if (isSelectedForMerge) strings.tr("Quitar de unión", "Remove from merge") else strings.tr("Seleccionar para unir", "Select to merge"),
      ) {
        onDismiss(); onToggleMerge()
      }
      SheetActionRow(Icons.Rounded.DriveFileRenameOutline, strings.actionRename) { onDismiss(); onRequestRename() }
      SheetActionRow(Icons.AutoMirrored.Rounded.DriveFileMove, strings.actionMoveFolder) { onDismiss(); onRequestMoveFolder() }
      SheetActionRow(Icons.Rounded.Compress, strings.actionCompress) { onDismiss(); onCompressPdf() }
      SheetActionRow(Icons.Rounded.FileDownload, strings.actionSaveCopy) { onDismiss(); onExportSaf() }
      SheetActionRow(Icons.Rounded.Share, strings.actionShare) { onDismiss(); onShare() }
      SheetActionRow(Icons.Rounded.DeleteOutline, strings.actionMoveToTrash, tint = MaterialTheme.colorScheme.error) {
        onDismiss(); onRequestDelete()
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}
