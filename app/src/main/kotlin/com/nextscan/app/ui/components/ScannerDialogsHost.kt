package com.nextscan.app.ui.components

import android.content.Context
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.NextScanStrings
import com.nextscan.app.ui.theme.tr
import com.nextscan.app.ui.viewmodel.BatchScanAction
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ejecuta la captura a archivo temporal y entrega los bytes al escáner limpiando el caché al terminar. */
internal fun captureScannerPhotoToBytes(
  context: Context,
  imageCapture: ImageCapture,
  scope: CoroutineScope,
  strings: NextScanStrings,
  onShootingFinished: () -> Unit,
  onBytesCaptured: (ByteArray) -> Unit,
  onError: (String) -> Unit,
) {
  val tempFile = File(context.cacheDir, "capture_${System.nanoTime()}.jpg")
  val opts = ImageCapture.OutputFileOptions.Builder(tempFile).build()
  imageCapture.takePicture(
    opts,
    ContextCompat.getMainExecutor(context),
    object : ImageCapture.OnImageSavedCallback {
      override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
        onShootingFinished()
        if (!scope.isActive) {
          runCatching { tempFile.delete() }
          return
        }
        scope.launch {
          val bytes =
            withContext(Dispatchers.IO + NonCancellable) {
              try {
                runCatching { tempFile.readBytes() }.getOrNull()
              } finally {
                runCatching { tempFile.delete() }
              }
            }
          if (bytes != null && bytes.isNotEmpty()) {
            onBytesCaptured(bytes)
          } else {
            onError(
              strings.tr("La foto capturada quedó vacía. Intenta nuevamente.", "Captured photo was empty. Please try again."),
            )
          }
        }
      }

      override fun onError(exception: ImageCaptureException) {
        onShootingFinished()
        runCatching { tempFile.delete() }
        val errTxt = exception.message ?: strings.tr("error de cámara", "camera error")
        onError(strings.tr("Fallo al capturar ($errTxt). Usa «Galería».", "Capture failed ($errTxt). Use \"Gallery\"."))
      }
    },
  )
}

/**
 * Anfitrión de diálogos secundarios del escáner: revisión de lote, vista previa/recorte manual
 * y confirmación al salir con capturas sin guardar.
 */
@Composable
internal fun ScannerDialogsHost(
  scannedPages: List<ScannedPageItem>,
  activeFilter: ScanFilterMode,
  exportProfile: PdfExportProfile,
  localDocName: String,
  batchTargetFolder: String,
  existingFolders: List<String>,
  isBusy: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  embedSearchableOcr: Boolean,
  showBatchDialog: Boolean,
  inspectingPageId: String?,
  returnToBatchAfterInspect: Boolean,
  showExitBatchConfirm: Boolean,
  onDocNameChange: (String) -> Unit,
  onSelectFolder: (String) -> Unit,
  onSelectExportProfile: (PdfExportProfile) -> Unit,
  onInspectFromBatch: (String) -> Unit,
  onCloseBatchDialog: () -> Unit,
  onRetakeFromBatch: (String) -> Unit,
  onCloseInspectPreview: () -> Unit,
  onRetakeFromPreview: (String) -> Unit,
  onReprocessPage: (String, ScanFilterMode, DocumentQuadModel?) -> Unit,
  onBatchAction: (BatchScanAction) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (String) -> Unit,
  onExportPdf: (String, Boolean) -> Unit,
  onToggleEmbedSearchableOcr: (Boolean) -> Unit,
  onDismissExitConfirm: () -> Unit,
  onReviewFromExitConfirm: () -> Unit,
  onDiscardAndExit: () -> Unit,
  onKeepAndExit: () -> Unit,
) {
  if (showBatchDialog && scannedPages.isNotEmpty()) {
    ScannerBatchReviewDialog(
      scannedPages = scannedPages,
      activeFilter = activeFilter,
      exportProfile = exportProfile,
      docName = localDocName,
      targetFolder = batchTargetFolder,
      existingFolders = existingFolders,
      isBusy = isBusy,
      thumbnailLoader = thumbnailLoader,
      onDocNameChange = onDocNameChange,
      onSelectFolder = onSelectFolder,
      onSelectExportProfile = onSelectExportProfile,
      onInspectPage = onInspectFromBatch,
      onRotatePage = { pageId -> onBatchAction(BatchScanAction.RotatePage90(pageId)) },
      onRetakePage = onRetakeFromBatch,
      onApplyFilterToAll = { mode -> onBatchAction(BatchScanAction.ApplyFilterToAll(mode)) },
      onClearBatch = { onBatchAction(BatchScanAction.ClearBatch) },
      onMovePage = onMovePage,
      onRemovePage = onRemovePage,
      onExportPdf = onExportPdf,
      onDismiss = onCloseBatchDialog,
      embedSearchableOcr = embedSearchableOcr,
      onToggleEmbedSearchableOcr = onToggleEmbedSearchableOcr,
    )
  }

  val inspectedIdx = scannedPages.indexOfFirst { it.id == inspectingPageId }
  val inspectedPage = scannedPages.getOrNull(inspectedIdx)
  if (inspectedPage != null) {
    val closePreview: () -> Unit = {
      onCloseInspectPreview()
      if (returnToBatchAfterInspect && scannedPages.isNotEmpty()) {
        onReviewFromExitConfirm()
      }
    }
    ScannedPagePreviewDialog(
      page = inspectedPage,
      pageNumber1Based = inspectedIdx + 1,
      isBusy = isBusy,
      thumbnailLoader = thumbnailLoader,
      onChangeFilter = { filter ->
        closePreview()
        onReprocessPage(inspectedPage.id, filter, null)
      },
      onApplyQuad = { quad ->
        closePreview()
        onReprocessPage(inspectedPage.id, inspectedPage.filterMode, quad)
      },
      onRotate90 = { onBatchAction(BatchScanAction.RotatePage90(inspectedPage.id)) },
      onRetakePage = { onRetakeFromPreview(inspectedPage.id) },
      onDismiss = closePreview,
    )
  }

  if (showExitBatchConfirm) {
    AlertDialog(
      onDismissRequest = onDismissExitConfirm,
      title = {
        Text(
          tr(
            "Lote con ${scannedPages.size} páginas sin guardar",
            "Batch with ${scannedPages.size} unsaved pages",
          ),
        )
      },
      text = {
        Text(
          tr(
            "Puedes revisar y crear el PDF ahora, conservar el lote para volver luego o descartarlo.",
            "You can review and create the PDF now, keep the batch for later, or discard it.",
          ),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDismissExitConfirm()
            onReviewFromExitConfirm()
          },
          modifier = Modifier.testTag("btn_salir_revisar_lote"),
        ) {
          Text(tr("Revisar y guardar", "Review & save"))
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(
            onClick = {
              onDismissExitConfirm()
              onDiscardAndExit()
            },
            modifier = Modifier.testTag("btn_salir_descartar_lote"),
          ) {
            Text(tr("Descartar", "Discard"), color = MaterialTheme.colorScheme.error)
          }
          TextButton(
            onClick = {
              onDismissExitConfirm()
              onKeepAndExit()
            },
            modifier = Modifier.testTag("btn_salir_conservar_lote"),
          ) {
            Text(tr("Salir sin borrar", "Exit & keep"))
          }
        }
      },
    )
  }
}
