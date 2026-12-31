package com.nextscan.app.ui.components

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.runtime.Composable
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AutoPaginatedTextBatch
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanStrings
import kotlinx.coroutines.CoroutineScope

/**
 * Puente dedicado para conectar `PageComposerOverlaysHost` con `DirectStudioStateHolder`,
 * manteniendo `DirectPageStudioDialog.kt` por debajo del límite de 400 líneas sin comprimir sentencias.
 */
@Composable
internal fun DirectStudioOverlaysBridge(
  document: PdfDocumentEntry,
  page: Int,
  state: DirectStudioStateHolder,
  thumbnailLoader: PdfThumbnailLoader,
  fontCatalog: PdfFontCatalogManager,
  savedSignaturePng: ByteArray?,
  smartProfile: DocumentSmartProfile?,
  imagePickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>,
  importFontLauncher: ActivityResultLauncher<Array<String>>,
  triggerFontDownload: (String) -> Unit,
  onSystemPickerLaunching: () -> Unit,
  onNotice: (String, Boolean) -> Unit,
  onApplyAutoPaginatedText: ((AutoPaginatedTextBatch) -> Unit)?,
  scope: CoroutineScope,
  strings: NextScanStrings,
) {
  val layers = state.layers
  val activeTextLayer = state.activeTextLayer
  val dismissOverlay: () -> Unit = { state.dismissAllOverlays() }

  PageComposerOverlaysHost(
    document = document,
    thumbnailLoader = thumbnailLoader,
    savedSignaturePng = savedSignaturePng,
    availableFonts = state.availableFonts,
    selectedFont = state.selectedFont,
    missingExternalFont = state.missingExternalFont,
    isDownloadingFont = state.isDownloadingFont,
    downloadingFontName = state.downloadingFontName,
    fontStatusNotice = state.fontStatusNotice,
    activeTextLayer = activeTextLayer,
    selectedLayer = state.selectedLayer,
    detectedInkRgb = state.detectedInkRgb,
    useSampledPaper = state.useSampledPaper,
    showTextBubble = state.showTextBubble,
    showStyleSheet = state.showStyleSheet,
    showAddFontDialog = state.showAddFontDialog,
    showSignaturePad = state.showSignaturePad,
    showShapesSheet = state.showShapesSheet,
    showVectorStyleSheet = state.showVectorStyleSheet,
    onDismissTextBubble = dismissOverlay,
    onDismissStyleSheet = dismissOverlay,
    onDismissAddFontDialog = dismissOverlay,
    onDismissSignaturePad = {
      state.replacingLayerId = null
      dismissOverlay()
    },
    onDismissShapesSheet = dismissOverlay,
    onDismissVectorStyleSheet = dismissOverlay,
    onOpenAddFontFromStyle = {
      state.showStyleSheet = false
      state.showAddFontDialog = true
    },
    onUpdateActiveTextLayer = { rec, fn ->
      activeTextLayer?.let { t ->
        state.userManuallyPickedStyle = true
        state.commitLayers(
          layers.map { if (it.id == t.id && it is PageComposerLayer.TextBox) fn(it) else it },
          t.id,
          rec,
        )
      }
    },
    onUpdateSelectedVectorLayer = { r, u ->
      state.commitLayers(layers.map { if (it.id == u.id) u else it }, u.id, r)
    },
    onSelectFontDescriptor = { desc ->
      state.userManuallyPickedStyle = true
      state.selectedFont = desc
    },
    onToggleUseSampledPaper = { state.useSampledPaper = it },
    onApplyActiveBoxPreset = { pw, ph ->
      activeTextLayer?.let { t ->
        state.commitLayers(layers.map { if (it.id == t.id) computePresetLayerBounds(it, pw, ph) else it }, t.id)
      }
    },
    onImportLocalFontFile = {
      onSystemPickerLaunching()
      runCatching { importFontLauncher.launch(arrayOf("font/*", "*/*")) }
        .onFailure { onNotice(strings.tr("Error al abrir.", "Open failed."), true) }
    },
    onDownloadFontFamily = triggerFontDownload,
    onSystemPickerLaunching = onSystemPickerLaunching,
    onSignatureCreated = { sig ->
      val replaceId = state.replacingLayerId
      state.replacingLayerId = null
      val existing = replaceId?.let { id -> layers.firstOrNull { it.id == id } as? PageComposerLayer.SignatureBox }
      if (existing != null) {
        val swapped = existing.copy(signaturePng = sig.signaturePng, dateLabel = sig.dateLabel)
        state.commitLayers(layers.map { if (it.id == existing.id) swapped else it }, selectId = swapped.id, recordHistory = true)
      } else {
        state.commitLayers(layers + sig, selectId = sig.id, recordHistory = true)
      }
    },
    onShapeInserted = { k, r, f ->
      val sh = createAddedShapeLayer(layers.size, k, r, f)
      state.commitLayers(layers + sh, sh.id, true)
    },
    onStampInserted = { l, r, d, t ->
      val st = createAddedStampLayer(layers.size, l, r, d, t)
      state.commitLayers(layers + st, st.id, true)
    },
    onImportStampImage = {
      launchComposerGalleryPicker(imagePickerLauncher, onSystemPickerLaunching, onNotice, strings)
    },
    onApplyAutoPaginatedText = onApplyAutoPaginatedText?.let { h ->
      { p, a, b, i, lk ->
        activeTextLayer?.let { base ->
          dispatchAutoPaginatedText(
            scope,
            page,
            base,
            state.availableFonts,
            state.selectedFont,
            fontCatalog,
            a,
            b,
            i,
            state.effectiveCoverRgb,
            p.chunks,
            lk,
            h,
          )
        }
      }
    },
  )
  // Evita advertencia de parámetro reservado si en futuras versiones se precarga contexto OCR
  if (smartProfile == null && page < 0) Unit
}
