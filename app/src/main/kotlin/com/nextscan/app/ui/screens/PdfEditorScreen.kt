package com.nextscan.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.ui.components.CompactEditablePageCard
import com.nextscan.app.ui.components.EditorCompactHeader
import com.nextscan.app.ui.components.PdfRangeDialog
import com.nextscan.app.ui.components.SignaturePadDialog
import com.nextscan.app.ui.theme.NextScanGlassCard

/**
 * Editor estructural visual de PDFs en cuadrícula compacta (2 columnas en móvil, adaptativa en
 * tablet) con miniaturas reales `ARGB_8888`, rotación inmediata, animación física `animateItem()`,
 * extracción de rango, inserción de páginas, firma manuscrita y limpieza de metadatos.
 */
@Composable
fun PdfEditorScreen(
  document: PdfDocumentEntry?,
  pages: List<EditablePdfPage>,
  isBusy: Boolean,
  hasScannedBatch: Boolean,
  savedSignaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  isWideLayout: Boolean,
  onGoToLibrary: () -> Unit,
  onOpenPageInViewer: (Int, Int) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRotatePage: (String) -> Unit,
  onDuplicatePage: (String) -> Unit,
  onRemovePage: (String) -> Unit,
  onSaveEdited: () -> Unit,
  onExtractRange: (Int, Int) -> Unit,
  onAppendExternalPdf: () -> Unit,
  onAppendScanBatch: () -> Unit,
  onStampSignature: (ByteArray, PdfSignaturePlacement) -> Unit,
  onStripMetadata: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showRangeDialog by remember { mutableStateOf(false) }
  var showAppendDialog by remember { mutableStateOf(false) }
  var showSignatureDialog by remember { mutableStateOf(false) }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (document == null) {
      NextScanGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Elige un PDF para editar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(
            text = "Abre cualquier documento desde «Documentos» y pulsa «Editar» para reordenar, " +
              "rotar, extraer rangos, añadir páginas, firmar o limpiar metadatos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(onClick = onGoToLibrary) { Text("Ir a Documentos") }
        }
      }
      return@Column
    }

    EditorCompactHeader(
      document = document,
      activePageCount = pages.size,
      isBusy = isBusy,
      onSaveEdited = onSaveEdited,
      onOpenRange = { showRangeDialog = true },
      onOpenAppend = { showAppendDialog = true },
      onOpenSignature = { showSignatureDialog = true },
      onStripMetadata = onStripMetadata,
    )

    LazyVerticalGrid(
      columns = if (isWideLayout) GridCells.Adaptive(minSize = 176.dp) else GridCells.Fixed(2),
      modifier = Modifier.weight(1f).testTag("editor_pages_grid"),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      contentPadding = PaddingValues(bottom = if (isWideLayout) 24.dp else 96.dp),
    ) {
      itemsIndexed(pages, key = { _, p -> p.uid }) { idx, page ->
        CompactEditablePageCard(
          document = document,
          index = idx,
          total = pages.size,
          page = page,
          thumbnailLoader = thumbnailLoader,
          onOpenPage = { onOpenPageInViewer(page.sourcePage1Based - 1, page.extraRotationDeg) },
          onMovePage = { delta -> onMovePage(idx, delta) },
          onRotatePage = { onRotatePage(page.uid) },
          onDuplicatePage = { onDuplicatePage(page.uid) },
          onRemovePage = { onRemovePage(page.uid) },
          modifier = Modifier.animateItem(),
        )
      }
    }
  }

  if (showRangeDialog && document != null) {
    PdfRangeDialog(
      totalPages = document.pageCount,
      onDismiss = { showRangeDialog = false },
      onConfirmRange = { from, to ->
        showRangeDialog = false
        onExtractRange(from, to)
      },
    )
  }

  if (showAppendDialog && document != null) {
    AlertDialog(
      onDismissRequest = { showAppendDialog = false },
      title = { Text("Añadir páginas al PDF") },
      text = {
        Text(
          text = "Elige si deseas anexar otro archivo PDF del dispositivo o las páginas del lote actual del escáner.",
          style = MaterialTheme.typography.bodySmall,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showAppendDialog = false
            onAppendExternalPdf()
          },
        ) { Text("Desde otro PDF") }
      },
      dismissButton = {
        Row {
          if (hasScannedBatch) {
            TextButton(
              onClick = {
                showAppendDialog = false
                onAppendScanBatch()
              },
            ) { Text("Desde escáner") }
          }
          TextButton(onClick = { showAppendDialog = false }) { Text("Cancelar") }
        }
      },
    )
  }

  if (showSignatureDialog && document != null) {
    SignaturePadDialog(
      document = document,
      savedSignaturePng = savedSignaturePng,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { showSignatureDialog = false },
      onConfirmStamp = { pngBytes, placement ->
        showSignatureDialog = false
        onStampSignature(pngBytes, placement)
      },
    )
  }
}
