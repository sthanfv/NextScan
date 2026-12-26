package com.nextscan.app.ui.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfHighlightPlacement
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.domain.model.PdfTextAnnotation
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem

/** Contenedor inmutable de firma PNG con igualdad por contenido segura para Compose y data classes. */
@Immutable
class SignaturePngAsset(val bytes: ByteArray) {
  override fun equals(other: Any?): Boolean =
    this === other || (other is SignaturePngAsset && bytes.contentEquals(other.bytes))

  override fun hashCode(): Int = bytes.contentHashCode()
}

/** Estado inmutable único de la aplicación NextScan (flujo unidireccional UDF). */
@Immutable
data class NextScanUiState(
  val selectedTab: NextScanTab = NextScanTab.DOCUMENTOS,
  val documents: List<PdfDocumentEntry> = emptyList(),
  val scannedPages: List<ScannedPageItem> = emptyList(),
  val activeFilter: ScanFilterMode = ScanFilterMode.MODO_LENTE_DIFICIL,
  val exportProfile: PdfExportProfile = PdfExportProfile.EQUILIBRADA,
  val opticalAdvice: String = "",
  val isBusy: Boolean = false,
  val busyMessage: String = "",
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val viewerRequest: PdfViewerRequest? = null,
  val editorDocument: PdfDocumentEntry? = null,
  val editorPages: List<EditablePdfPage> = emptyList(),
  val selectedMergeIds: Set<String> = emptySet(),
  val savedSignature: SignaturePngAsset? = null,
) {
  val viewerDocument: PdfDocumentEntry?
    get() = viewerRequest?.document
}

/** Acciones avanzadas del editor estructural PDF despachadas de forma tipada. */
sealed interface PdfEditorToolAction {
  data object StripMetadata : PdfEditorToolAction
  data class DuplicatePage(val uid: String) : PdfEditorToolAction
  data class ExtractRange(val fromPage1Based: Int, val toPage1Based: Int) : PdfEditorToolAction
  data class AppendExternalPdf(val uri: Uri) : PdfEditorToolAction
  data object AppendScanBatch : PdfEditorToolAction
  data class StampSignature(
    val signaturePng: ByteArray,
    val placement: PdfSignaturePlacement,
    val saveAsDefault: Boolean = true,
  ) : PdfEditorToolAction
  data class AddTextAnnotation(val annotation: PdfTextAnnotation) : PdfEditorToolAction
  data class AddHighlight(val highlight: PdfHighlightPlacement) : PdfEditorToolAction
  data class AddWatermark(val text: String) : PdfEditorToolAction
  data object AddPageNumbers : PdfEditorToolAction
}
