@file:Suppress("MatchingDeclarationName")

package com.nextscan.app.ui.components

import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfImageOverlaySpec
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.ui.theme.tr

/** Estado de visibilidad de los diálogos y hojas modales del Editor PDF. */
data class PdfEditorDialogVisibility(
  val showRangeDialog: Boolean = false,
  val showAppendDialog: Boolean = false,
  val showSignatureDialog: Boolean = false,
  val showDirectStudio: Boolean = false,
  val showHighlightDialog: Boolean = false,
  val showWatermarkDialog: Boolean = false,
  val showSaveOrExportSheet: Boolean = false,
  val showExitGuardDialog: Boolean = false,
  val overlayImageUri: Uri? = null,
)

/**
 * Contenedor modular de diálogos y hojas del Editor PDF para mantener `PdfEditorScreen` limpio,
 * legible y estrictamente dentro del límite arquitectónico de 400 líneas.
 */
@Composable
fun PdfEditorDialogsHost(
  document: PdfDocumentEntry,
  initialPage1Based: Int,
  hasScannedBatch: Boolean,
  savedSignaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  fontCatalog: PdfFontCatalogManager,
  fontGateway: SecureGoogleFontGateway,
  layoutAnalyzer: PageLayoutAnalyzer?,
  useWorkingDraftSheet: Boolean,
  isNewDocument: Boolean,
  visibility: PdfEditorDialogVisibility,
  onVisibilityChange: (PdfEditorDialogVisibility) -> Unit,
  onSystemPickerLaunching: () -> Unit,
  onLaunchOverlayImagePicker: () -> Unit,
  onReportNotice: (String, Boolean) -> Unit,
  onExtractRange: (Int, Int) -> Unit,
  onAppendImageWithConfig: (Float, Boolean) -> Unit,
  onAppendExternalPdf: () -> Unit,
  onAppendBlankPage: () -> Unit,
  onInsertBlankPageAt: ((BlankPageInsertPosition, Int, (Result<PdfDocumentEntry>) -> Unit) -> Unit)? = null,
  onAppendScanBatch: () -> Unit,
  onStampSignature: (ByteArray, PdfSignaturePlacement) -> Unit,
  onAddTextAnnotation: (PdfTextAnnotation) -> Unit,
  onApplyRichTextBox: ((PdfRichTextBoxSpec) -> Unit)?,
  onApplyPageComposition: ((PageCompositionBatch) -> Unit)?,
  onApplyAutoPaginatedText: ((AutoPaginatedTextBatch) -> Unit)? = null,
  onStampImageOverlay: (Uri, PdfImageOverlaySpec) -> Unit,
  onAddHighlightsBatch: (List<PdfHighlightPlacement>) -> Unit,
  onAddWatermark: (String) -> Unit,
  onSaveEdited: () -> Unit,
  onCommitDraftOverwrite: () -> Unit,
  onCommitDraftAsCopy: (String) -> Unit,
  onDiscardSession: () -> Unit,
  onGoToLibrary: () -> Unit,
  onShareCurrentPdf: (PdfDocumentEntry) -> Unit,
  onOpenUniversalConverter: (PdfDocumentEntry) -> Unit,
) {
  if (visibility.showRangeDialog) {
    PdfRangeDialog(document.pageCount, onDismiss = { onVisibilityChange(visibility.copy(showRangeDialog = false)) }) { from, to ->
      onVisibilityChange(visibility.copy(showRangeDialog = false))
      onExtractRange(from, to)
    }
  }
  if (visibility.showAppendDialog) {
    AppendPagesDialog(
      hasScannedBatch = hasScannedBatch,
      onDismiss = { onVisibilityChange(visibility.copy(showAppendDialog = false)) },
      onAppendImageWithConfig = { scale, keepOrig ->
        onVisibilityChange(visibility.copy(showAppendDialog = false))
        onAppendImageWithConfig(scale, keepOrig)
      },
      onAppendExternalPdf = {
        onVisibilityChange(visibility.copy(showAppendDialog = false))
        onAppendExternalPdf()
      },
      onAppendBlankPage = {
        onVisibilityChange(visibility.copy(showAppendDialog = false))
        onAppendBlankPage()
      },
      onAppendScanBatch = {
        onVisibilityChange(visibility.copy(showAppendDialog = false))
        onAppendScanBatch()
      },
    )
  }
  if (visibility.showSignatureDialog) {
    SignaturePadDialog(
      document = document,
      savedSignaturePng = savedSignaturePng,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { onVisibilityChange(visibility.copy(showSignatureDialog = false)) },
      onSystemPickerLaunching = onSystemPickerLaunching,
      onConfirmStamp = { pngBytes, placement ->
        onVisibilityChange(visibility.copy(showSignatureDialog = false))
        onStampSignature(pngBytes, placement)
      },
    )
  }
  if (visibility.showDirectStudio) {
    if (onApplyRichTextBox != null || onApplyPageComposition != null) {
      DirectPageStudioDialog(
        document = document,
        initialPage1Based = initialPage1Based,
        thumbnailLoader = thumbnailLoader,
        fontCatalog = fontCatalog,
        fontGateway = fontGateway,
        layoutAnalyzer = layoutAnalyzer,
        savedSignaturePng = savedSignaturePng,
        isNewBlankDocument = isNewDocument,
        onAddBlankPage = { onAppendBlankPage() },
        onInsertBlankPageAt = onInsertBlankPageAt,
        onSystemPickerLaunching = onSystemPickerLaunching,
        onNotice = onReportNotice,
        onDismiss = { onVisibilityChange(visibility.copy(showDirectStudio = false)) },
        onConfirm = { spec ->
          onVisibilityChange(visibility.copy(showDirectStudio = false))
          onApplyRichTextBox?.invoke(spec)
        },
        onApplyComposedLayers =
          onApplyPageComposition?.let { handler ->
            { batch ->
              onVisibilityChange(visibility.copy(showDirectStudio = false))
              handler(batch)
            }
          },
        onApplyComposedLayersKeepOpen = onApplyPageComposition,
        onApplyAutoPaginatedText =
          onApplyAutoPaginatedText?.let { handler ->
            { batch ->
              onVisibilityChange(visibility.copy(showDirectStudio = false))
              handler(batch)
            }
          },
      )
    } else {
      PdfTextAnnotateDialog(
        document = document,
        initialPage1Based = initialPage1Based,
        thumbnailLoader = thumbnailLoader,
        onDismiss = { onVisibilityChange(visibility.copy(showDirectStudio = false)) },
        onConfirm = { ann ->
          onVisibilityChange(visibility.copy(showDirectStudio = false))
          onAddTextAnnotation(ann)
        },
      )
    }
  }
  visibility.overlayImageUri?.let { activeUri ->
    PdfImageOverlayDialog(
      document = document,
      imageUri = activeUri,
      initialPage1Based = initialPage1Based,
      thumbnailLoader = thumbnailLoader,
      onPickAnotherImage = onLaunchOverlayImagePicker,
      onDismiss = { onVisibilityChange(visibility.copy(overlayImageUri = null)) },
      onConfirm = { uri, spec ->
        onVisibilityChange(visibility.copy(overlayImageUri = null))
        onStampImageOverlay(uri, spec)
      },
    )
  }
  if (visibility.showHighlightDialog) {
    PdfHighlightDialog(
      document = document,
      initialPage1Based = initialPage1Based,
      thumbnailLoader = thumbnailLoader,
      onDismiss = { onVisibilityChange(visibility.copy(showHighlightDialog = false)) },
      onConfirmBatch = { list ->
        onVisibilityChange(visibility.copy(showHighlightDialog = false))
        onAddHighlightsBatch(list)
      },
    )
  }
  if (visibility.showWatermarkDialog) {
    PdfWatermarkDialog(onDismiss = { onVisibilityChange(visibility.copy(showWatermarkDialog = false)) }) { label ->
      onVisibilityChange(visibility.copy(showWatermarkDialog = false))
      onAddWatermark(label)
    }
  }
  if (visibility.showSaveOrExportSheet) {
    SaveOrExportDraftBottomSheet(
      documentDisplayName = document.displayName,
      isNewDocument = isNewDocument,
      onDismiss = { onVisibilityChange(visibility.copy(showSaveOrExportSheet = false)) },
      onOverwriteOriginal = onCommitDraftOverwrite,
      onSaveAsNewCopy = onCommitDraftAsCopy,
      onShareCurrentPdf = { onShareCurrentPdf(document) },
      onOpenConverter = { onOpenUniversalConverter(document) },
    )
  }
  if (visibility.showExitGuardDialog) {
    AlertDialog(
      onDismissRequest = { onVisibilityChange(visibility.copy(showExitGuardDialog = false)) },
      title = { Text(tr("Cambios sin guardar", "Unsaved changes"), fontWeight = FontWeight.Bold) },
      text = {
        Text(
          tr(
            "«${document.displayName}» tiene cambios pendientes en el borrador. ¿Cómo deseas continuar?",
            "\"${document.displayName}\" has pending draft changes. How would you like to proceed?",
          ),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (useWorkingDraftSheet) {
              onVisibilityChange(visibility.copy(showExitGuardDialog = false, showSaveOrExportSheet = true))
            } else {
              onVisibilityChange(visibility.copy(showExitGuardDialog = false))
              onSaveEdited()
            }
          },
          modifier = Modifier.testTag("btn_guardar_al_salir"),
        ) { Text(tr("Guardar ahora", "Save now")) }
      },
      dismissButton = {
        TextButton(
          onClick = {
            onVisibilityChange(visibility.copy(showExitGuardDialog = false))
            onDiscardSession()
          },
          modifier = Modifier.testTag("btn_descartar_al_salir"),
        ) { Text(tr("Descartar", "Discard"), color = MaterialTheme.colorScheme.error) }
        TextButton(
          onClick = {
            onVisibilityChange(visibility.copy(showExitGuardDialog = false))
            onGoToLibrary()
          },
        ) {
          Text(tr("Salir sin guardar", "Exit without saving"))
        }
      },
    )
  }
}
