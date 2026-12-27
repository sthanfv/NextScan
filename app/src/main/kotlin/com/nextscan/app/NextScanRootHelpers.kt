package com.nextscan.app

import android.content.Context
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.pdf.PdfExportAndPrintHelper
import com.nextscan.app.data.storage.PublicDownloadsExporter
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Barra lateral adaptable para pantallas anchas (`≥ 600 dp`, tablets y modo horizontal). */
@Composable
internal fun NextScanWideNavigationRail(
  selectedTab: NextScanTab,
  hasEditorDocument: Boolean,
  onSelectTab: (NextScanTab) -> Unit,
) {
  NavigationRail(containerColor = Color.Transparent, modifier = Modifier.fillMaxHeight().padding(top = 8.dp)) {
    NavigationRailItem(
      selected = selectedTab == NextScanTab.DOCUMENTOS,
      onClick = { onSelectTab(NextScanTab.DOCUMENTOS) },
      icon = { Icon(Icons.Rounded.FolderCopy, contentDescription = null) },
      label = { Text("Documentos") },
    )
    NavigationRailItem(
      selected = selectedTab == NextScanTab.ESCANEAR,
      onClick = { onSelectTab(NextScanTab.ESCANEAR) },
      icon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) },
      label = { Text("Escanear") },
    )
    if (hasEditorDocument) {
      NavigationRailItem(
        selected = selectedTab == NextScanTab.EDITOR_PDF,
        onClick = { onSelectTab(NextScanTab.EDITOR_PDF) },
        icon = { Icon(Icons.Rounded.EditNote, contentDescription = null) },
        label = { Text("Editor") },
      )
    }
  }
}

/** Coordinador de exportación local a Galería, Descargas e Impresión sin bloquear la interfaz. */
internal class RootExportCoordinator(
  private val context: Context,
  private val scope: CoroutineScope,
  private val viewModel: NextScanViewModel,
  private val processingScheduler: ProcessingScheduler?,
) {
  fun exportToGallery(doc: PdfDocumentEntry, page0: Int?) {
    scope.launch {
      PdfExportAndPrintHelper.exportPdfPagesToGallery(context, doc, page0, processingScheduler).fold(
        onSuccess = { n ->
          val msg = if (n == 1) "Imagen guardada en Galería (NextScan)." else "$n imágenes guardadas en Galería."
          viewModel.reportNotice(msg, isError = false)
        },
        onFailure = { e -> viewModel.reportNotice(e.message ?: "No se pudieron guardar las imágenes.", isError = true) },
      )
    }
  }

  fun printDocument(doc: PdfDocumentEntry) {
    PdfExportAndPrintHelper.printPdfDocument(context, doc).onFailure { e ->
      viewModel.reportNotice(e.message ?: "No se pudo iniciar la impresión.", isError = true)
    }
  }

  fun savePdfToDownloadsFallback(entry: PdfDocumentEntry) {
    scope.launch {
      PublicDownloadsExporter.savePdfToDownloads(context, entry).fold(
        onSuccess = { p -> viewModel.reportNotice("PDF guardado en $p.", isError = false) },
        onFailure = { e -> viewModel.reportNotice(e.message ?: "No se pudo guardar el PDF.", isError = true) },
      )
    }
  }

  fun saveZipToDownloadsFallback(zipName: String) {
    scope.launch {
      PublicDownloadsExporter.exportVaultZipToDownloads(context, zipName).fold(
        onSuccess = { (c, p) -> viewModel.reportNotice("Respaldo ZIP guardado en $p ($c PDFs).", isError = false) },
        onFailure = { e -> viewModel.reportNotice(e.message ?: "No se pudo crear el respaldo ZIP.", isError = true) },
      )
    }
  }
}
