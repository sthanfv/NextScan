package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.OcrSearchMatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier

/**
 * Modo visual de la bóveda para animar únicamente cambios estructurales (`EMPTY ↔ LIST ↔ GRID`)
 * sin reiniciar el scroll ni las animaciones `animateItem()` al filtrar o buscar.
 */
private enum class LibraryViewportMode {
  EMPTY,
  LIST,
  GRID,
}

/**
 * Contenedor con **Material Shared Axis Z/X** para el cuerpo de la biblioteca documental.
 * Debe recibir el modificador `hazeSource(...)` desde el exterior para mantener vivo el desenfoque
 * de la cabecera flotante durante toda la transición.
 */
@Composable
internal fun DocumentsLibraryViewport(
  filteredDocs: List<PdfDocumentEntry>,
  hasAnyDocuments: Boolean,
  selectedFolder: String,
  searchQuery: String,
  isWideLayout: Boolean,
  headerTopPadding: Dp,
  selectedMergeIds: Set<String>,
  indexedDocIds: Set<String>,
  ocrMatches: Map<String, OcrSearchMatch>,
  thumbnailLoader: PdfThumbnailLoader,
  onToggleMerge: (String) -> Unit,
  onOpenViewerAtPage: (PdfDocumentEntry, Int) -> Unit,
  onOpenEditor: (PdfDocumentEntry) -> Unit,
  onExportSaf: (PdfDocumentEntry) -> Unit,
  onShare: (PdfDocumentEntry) -> Unit,
  onRequestDelete: (PdfDocumentEntry) -> Unit,
  onRequestRename: (PdfDocumentEntry) -> Unit,
  onRequestMoveFolder: (PdfDocumentEntry) -> Unit,
  onCompressDocument: (PdfDocumentEntry) -> Unit,
  onIndexDocumentOcr: (PdfDocumentEntry) -> Unit,
  onOpenConverterForDoc: (PdfDocumentEntry) -> Unit,
  onMakeDocumentSearchableOcr: (PdfDocumentEntry) -> Unit,
  onProtectDocumentWithPassword: (PdfDocumentEntry) -> Unit,
  onTogglePinDocument: (PdfDocumentEntry) -> Unit,
  onOpenAdvancedToolsForDoc: (PdfDocumentEntry) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val motionTier = rememberMotionPerformanceTier()
  val viewportMode =
    when {
      filteredDocs.isEmpty() -> LibraryViewportMode.EMPTY
      isWideLayout -> LibraryViewportMode.GRID
      else -> LibraryViewportMode.LIST
    }

  AnimatedContent(
    targetState = viewportMode,
    transitionSpec = {
      val switchingCollection = initialState != LibraryViewportMode.EMPTY && targetState != LibraryViewportMode.EMPTY
      if (switchingCollection) {
        NextScanMotion.sharedAxisXTransform(
          forward = targetState.ordinal > initialState.ordinal,
          performanceTier = motionTier,
          clipContent = true,
          useSizeTransform = false,
        )
      } else {
        NextScanMotion.sharedAxisZTransform(
          forward = targetState != LibraryViewportMode.EMPTY,
          performanceTier = motionTier,
          clipContent = true,
          useSizeTransform = false,
        )
      }
    },
    label = "transicion_viewport_biblioteca",
    modifier = modifier.fillMaxSize().clipToBounds(),
  ) { mode ->
    when (mode) {
      LibraryViewportMode.EMPTY ->
        Box(modifier = Modifier.fillMaxSize().padding(top = headerTopPadding, start = 16.dp, end = 16.dp)) {
          DocumentsEmptyStateCard(
            hasAnyDocuments = hasAnyDocuments,
            selectedFolder = selectedFolder,
            searchQuery = searchQuery,
          )
        }
      LibraryViewportMode.GRID ->
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 300.dp),
          modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(top = headerTopPadding, bottom = 88.dp),
        ) {
          gridItems(filteredDocs, key = { it.id }) { entry ->
            val match = ocrMatches[entry.id]
            DocumentRowCard(
              entry = entry,
              isSelectedForMerge = entry.id in selectedMergeIds,
              mergeModeActive = selectedMergeIds.isNotEmpty(),
              thumbnailLoader = thumbnailLoader,
              onToggleMerge = { onToggleMerge(entry.id) },
              onOpenViewer = { onOpenViewerAtPage(entry, match?.pageIndex0Based ?: 0) },
              onOpenEditor = { onOpenEditor(entry) },
              onExportSaf = { onExportSaf(entry) },
              onShare = { onShare(entry) },
              onRequestDelete = { onRequestDelete(entry) },
              onRequestRename = { onRequestRename(entry) },
              onRequestMoveFolder = { onRequestMoveFolder(entry) },
              onCompressPdf = { onCompressDocument(entry) },
              onIndexOcr = { onIndexDocumentOcr(entry) },
              onOpenConverter = { onOpenConverterForDoc(entry) },
              onMakeSearchableOcr = { onMakeDocumentSearchableOcr(entry) },
              onProtectWithPassword = { onProtectDocumentWithPassword(entry) },
              onTogglePin = { onTogglePinDocument(entry) },
              onOpenAdvancedTools = { onOpenAdvancedToolsForDoc(entry) },
              isOcrIndexed = entry.id in indexedDocIds,
              ocrMatch = match,
              modifier = Modifier.animateItem(),
            )
          }
        }
      LibraryViewportMode.LIST ->
        LazyColumn(
          modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(top = headerTopPadding, bottom = 88.dp),
        ) {
          items(filteredDocs, key = { it.id }) { entry ->
            val match = ocrMatches[entry.id]
            DocumentRowCard(
              entry = entry,
              isSelectedForMerge = entry.id in selectedMergeIds,
              mergeModeActive = selectedMergeIds.isNotEmpty(),
              thumbnailLoader = thumbnailLoader,
              onToggleMerge = { onToggleMerge(entry.id) },
              onOpenViewer = { onOpenViewerAtPage(entry, match?.pageIndex0Based ?: 0) },
              onOpenEditor = { onOpenEditor(entry) },
              onExportSaf = { onExportSaf(entry) },
              onShare = { onShare(entry) },
              onRequestDelete = { onRequestDelete(entry) },
              onRequestRename = { onRequestRename(entry) },
              onRequestMoveFolder = { onRequestMoveFolder(entry) },
              onCompressPdf = { onCompressDocument(entry) },
              onIndexOcr = { onIndexDocumentOcr(entry) },
              onOpenConverter = { onOpenConverterForDoc(entry) },
              onMakeSearchableOcr = { onMakeDocumentSearchableOcr(entry) },
              onProtectWithPassword = { onProtectDocumentWithPassword(entry) },
              onTogglePin = { onTogglePinDocument(entry) },
              onOpenAdvancedTools = { onOpenAdvancedToolsForDoc(entry) },
              isOcrIndexed = entry.id in indexedDocIds,
              ocrMatch = match,
              modifier = Modifier.animateItem(),
            )
          }
        }
    }
  }
}
