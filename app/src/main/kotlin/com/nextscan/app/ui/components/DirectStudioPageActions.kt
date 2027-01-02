package com.nextscan.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nextscan.app.data.ocr.DetectedPdfImageObject
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.ocr.PdfEmbeddedImageDetector
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanStrings
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Establece de forma absoluta el ángulo (`0°..359°` normalizado a `[-180, 180)`) en capas rotables. */
internal fun rotateLayerToDegrees(layer: PageComposerLayer, targetDeg: Float): PageComposerLayer {
  val norm = normalizeAngleDeg(targetDeg)
  return when (layer) {
    is PageComposerLayer.ImageBox -> layer.copy(rotationDeg = norm)
    is PageComposerLayer.SignatureBox -> layer.copy(rotationDeg = norm)
    is PageComposerLayer.StampBox -> layer.copy(rotationDeg = norm, tilted = false)
    else -> layer
  }
}

/** Alterna el bloqueo de proporción de aspecto en una capa de imagen seleccionada. */
internal fun toggleImageKeepAspectRatio(layer: PageComposerLayer): PageComposerLayer =
  if (layer is PageComposerLayer.ImageBox) layer.copy(keepAspectRatio = !layer.keepAspectRatio) else layer

/** Lanza el flujo de reemplazo de imagen o firma para la capa actualmente seleccionada en el estudio. */
internal fun replaceSelectedStudioLayer(
  state: DirectStudioStateHolder,
  imagePickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>,
  onSystemPickerLaunching: () -> Unit,
  onNotice: (String, Boolean) -> Unit,
  strings: NextScanStrings,
) {
  val sel = state.selectedLayer ?: return
  if (sel is PageComposerLayer.ImageBox) {
    state.replacingLayerId = sel.id
    launchComposerGalleryPicker(imagePickerLauncher, onSystemPickerLaunching, onNotice, strings)
  } else if (sel is PageComposerLayer.SignatureBox) {
    state.replacingLayerId = sel.id
    state.showSignaturePad = true
  }
}

/** Filtra sellos/imágenes ya extraídos (cubiertos por un parche corrector activo en esa posición). */
internal fun filterUnliftedDetectedImages(
  detected: List<DetectedPdfImageObject>,
  layers: List<PageComposerLayer>,
): List<DetectedPdfImageObject> {
  if (detected.isEmpty()) return emptyList()
  val patches = layers.filterIsInstance<PageComposerLayer.TextBox>().filter { it.isErasePatch }
  if (patches.isEmpty()) return detected
  return detected.filterNot { obj ->
    patches.any { p ->
      abs(p.xNorm - obj.xNorm) < 0.025f &&
        abs(p.yNorm - obj.yNorm) < 0.025f &&
        p.widthNorm >= obj.widthNorm * 0.85f &&
        p.heightNorm >= obj.heightNorm * 0.85f
    }
  }
}

/** Mueve una capa visible hacia adelante (`+1`) o atrás (`-1`) manteniendo los parches correctores debajo. */
internal fun reorderLayerById(
  state: DirectStudioStateHolder,
  id: String,
  delta: Int,
  onLocked: (() -> Unit)? = null,
) {
  if (id in state.lockedLayerIds) {
    onLocked?.invoke()
    return
  }
  val (patches, visible) =
    state.layers.partition { it is PageComposerLayer.TextBox && it.isErasePatch }
  val idx = visible.indexOfFirst { it.id == id }
  val target = idx + delta
  if (idx < 0 || target !in visible.indices) return
  val mutable = visible.toMutableList()
  val item = mutable.removeAt(idx)
  mutable.add(target, item)
  state.commitLayers(patches + mutable, selectId = id, recordHistory = true)
}

/**
 * Reordena en vivo una capa visible desde índices top-down del panel Capas (`0` = frente)
 * sin emitir pasos intermedios de historial (se agrupa con `beginHistoryGesture`/`commitHistoryGesture`).
 */
internal fun moveVisibleLayerTopDown(
  state: DirectStudioStateHolder,
  fromTopDownIndex: Int,
  toTopDownIndex: Int,
  onLocked: (() -> Unit)? = null,
): Boolean {
  val (patches, visible) =
    state.layers.partition { it is PageComposerLayer.TextBox && it.isErasePatch }
  if (visible.size < 2) return false
  val fromVis = visible.lastIndex - fromTopDownIndex
  val toVis = visible.lastIndex - toTopDownIndex
  if (fromVis !in visible.indices || toVis !in visible.indices || fromVis == toVis) return false
  val moved = visible[fromVis]
  if (moved.id in state.lockedLayerIds) {
    onLocked?.invoke()
    return false
  }
  val mutable = visible.toMutableList()
  val item = mutable.removeAt(fromVis)
  mutable.add(toVis, item)
  state.commitLayers(patches + mutable, selectId = item.id, recordHistory = false)
  return true
}

/** Duplica una capa concreta desde el panel lateral de Capas con ligero desplazamiento visible. */
internal fun duplicateSingleLayerById(state: DirectStudioStateHolder, id: String) {
  val (updated, createdIds) = duplicateLayersGroup(state.layers, setOf(id))
  state.commitLayers(updated, selectId = createdIds.firstOrNull() ?: id, recordHistory = true)
}

/** Elimina una capa concreta (si no está bloqueada) limpiando también su parche de origen o sello. */
internal fun deleteSingleLayerById(
  state: DirectStudioStateHolder,
  id: String,
  onLocked: (() -> Unit)? = null,
) {
  if (id in state.lockedLayerIds) {
    onLocked?.invoke()
    return
  }
  if (state.editingTextLayerId == id) state.finishInlineTextEdit()
  val (updated, nextSel) =
    DirectStudioFontActions.deleteLayerWithOriginCleanup(state.layers, id, state.effectiveCoverRgb)
  state.hiddenLayerIds = state.hiddenLayerIds - id
  state.lockedLayerIds = state.lockedLayerIds - id
  state.commitLayers(updated, selectId = nextSel, recordHistory = true)
}

/**
 * Extrae un sello/emblema o imagen incrustada del PDF y la convierte en una capa `ImageBox`
 * editable con parche corrector del tono del papel debajo para cubrir el objeto original.
 */
internal fun liftDetectedPdfImageToLayers(
  scope: CoroutineScope,
  obj: DetectedPdfImageObject,
  pageBmp: Bitmap?,
  state: DirectStudioStateHolder,
  onNotice: (String, Boolean) -> Unit,
  strings: NextScanStrings,
) {
  scope.launch {
    val bytes =
      withContext(Dispatchers.Default) {
        PdfEmbeddedImageDetector.resolveEditableImageBytes(obj, pageBmp)
      }
    if (bytes == null || bytes.isEmpty()) {
      onNotice(strings.tr("No se pudo extraer esta imagen del PDF.", "Could not extract this PDF image."), true)
      return@launch
    }
    val sampledPaper =
      withContext(Dispatchers.Default) {
        PageLayoutAnalyzer.samplePaperBackgroundRgb(pageBmp, obj.xNorm, obj.yNorm, obj.widthNorm, obj.heightNorm)
      }
    val padX = (obj.widthNorm * 0.03f).coerceAtMost(0.008f)
    val padY = (obj.heightNorm * 0.03f).coerceAtMost(0.008f)
    val patch =
      PageComposerLayer.TextBox(
        id = "erase_img_${obj.id}",
        xNorm = (obj.xNorm - padX).coerceAtLeast(0f),
        yNorm = (obj.yNorm - padY).coerceAtLeast(0f),
        widthNorm = (obj.widthNorm + padX * 2f).coerceAtMost(1f - (obj.xNorm - padX).coerceAtLeast(0f)),
        heightNorm = (obj.heightNorm + padY * 2f).coerceAtMost(1f - (obj.yNorm - padY).coerceAtLeast(0f)),
        text = "",
        coverBackground = true,
        coverRgb = sampledPaper,
        isErasePatch = true,
      )
    val editable =
      PageComposerLayer.ImageBox(
        id = "lifted_img_${obj.id}",
        xNorm = obj.xNorm,
        yNorm = obj.yNorm,
        widthNorm = obj.widthNorm,
        heightNorm = obj.heightNorm,
        imageBytes = bytes,
        keepAspectRatio = true,
        rotationDeg = 0f,
      )
    state.pendingDetectedImage = null
    state.commitLayers(state.layers + patch + editable, selectId = editable.id, recordHistory = true)
    onNotice(
      strings.tr("Objeto listo para mover, girar 0°–359° o borrar.", "Object ready to move, rotate 0°–359°, or delete."),
      false,
    )
  }
}

/** Inserta o reemplaza una imagen elegida desde galería preservando límites si se reemplaza una capa o sello. */
internal fun handleStudioPickedOrReplacedImage(
  scope: CoroutineScope,
  context: Context,
  uri: Uri?,
  pageBmp: Bitmap?,
  state: DirectStudioStateHolder,
  onNotice: (String, Boolean) -> Unit,
  strings: NextScanStrings,
) {
  uri ?: run {
    state.replacingLayerId = null
    return
  }
  val replaceId = state.replacingLayerId
  state.replacingLayerId = null
  val pendingPdfObj = if (replaceId == "__pdf_detected__") state.pendingDetectedImage else null
  if (replaceId == "__pdf_detected__" && pendingPdfObj != null) {
    scope.launch {
      DirectStudioFontActions.loadAndValidatePickedImage(context, uri).fold(
        onSuccess = { norm ->
          val sampled =
            withContext(Dispatchers.Default) {
              PageLayoutAnalyzer.samplePaperBackgroundRgb(pageBmp, pendingPdfObj.xNorm, pendingPdfObj.yNorm, pendingPdfObj.widthNorm, pendingPdfObj.heightNorm)
            }
          val padX = (pendingPdfObj.widthNorm * 0.03f).coerceAtMost(0.008f)
          val padY = (pendingPdfObj.heightNorm * 0.03f).coerceAtMost(0.008f)
          val patchX = (pendingPdfObj.xNorm - padX).coerceAtLeast(0f)
          val patchY = (pendingPdfObj.yNorm - padY).coerceAtLeast(0f)
          val patch =
            PageComposerLayer.TextBox(
              id = "erase_img_${pendingPdfObj.id}",
              xNorm = patchX,
              yNorm = patchY,
              widthNorm = (pendingPdfObj.widthNorm + padX * 2f).coerceAtMost(1f - patchX),
              heightNorm = (pendingPdfObj.heightNorm + padY * 2f).coerceAtMost(1f - patchY),
              text = "",
              coverBackground = true,
              coverRgb = sampled,
              isErasePatch = true,
            )
          val baseBox =
            PageComposerLayer.ImageBox(
              id = "replaced_img_${pendingPdfObj.id}",
              xNorm = pendingPdfObj.xNorm,
              yNorm = pendingPdfObj.yNorm,
              widthNorm = pendingPdfObj.widthNorm,
              heightNorm = pendingPdfObj.heightNorm,
              imageBytes = norm,
              keepAspectRatio = true,
            )
          val pageH = pageBmp?.let { if (it.width > 0) (595f * it.height / it.width).coerceIn(280f, 1684f) else 842f } ?: 842f
          val replacement = fitReplacedImageWithinBox(baseBox, norm, pageH)
          state.pendingDetectedImage = null
          state.commitLayers(state.layers + patch + replacement, selectId = replacement.id, recordHistory = true)
        },
        onFailure = { e -> onNotice(e.message ?: strings.tr("Imagen no válida.", "Invalid image."), true) },
      )
    }
    return
  }
  handlePickedComposerImage(
    scope = scope,
    context = context,
    uri = uri,
    pageBitmap = pageBmp,
    currentLayerCount = state.layers.size,
    strings = strings,
    onSuccess = { img ->
      val existing = replaceId?.let { id -> state.layers.firstOrNull { it.id == id } }
      if (existing is PageComposerLayer.ImageBox) {
        val pageH = pageBmp?.let { if (it.width > 0) (595f * it.height / it.width).coerceIn(280f, 1684f) else 842f } ?: 842f
        val swapped = fitReplacedImageWithinBox(existing, img.imageBytes, pageH)
        state.commitLayers(state.layers.map { if (it.id == existing.id) swapped else it }, selectId = swapped.id, recordHistory = true)
      } else {
        state.commitLayers(state.layers + img, selectId = img.id, recordHistory = true)
      }
    },
    onError = { msg -> onNotice(msg, true) },
  )
}

/** Aloja la barra lateral de capas, el diálogo de sello/imagen PDF y el selector de posición de hoja. */
@Composable
internal fun DirectStudioSideOverlaysHost(
  state: DirectStudioStateHolder,
  pageBmp: Bitmap?,
  detectedLineCount: Int,
  detectedImages: List<DetectedPdfImageObject>,
  totalPages: Int,
  autoSave: DirectStudioAutoSaveController,
  snackbarHost: SnackbarHostState,
  imagePickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>,
  onInsertBlankPageAt: ((BlankPageInsertPosition, Int, (Result<PdfDocumentEntry>) -> Unit) -> Unit)?,
  onAddBlankPage: (() -> Unit)?,
  onSystemPickerLaunching: () -> Unit,
  onNotice: (String, Boolean) -> Unit,
  scope: CoroutineScope,
  strings: NextScanStrings,
  drawerModifier: Modifier = Modifier,
) {
  val lockedMsg = strings.tr("Desbloquea esta capa antes de modificarla.", "Unlock this layer before editing it.")
  ComposerLayersSideDrawer(
    visible = state.showLayersDrawer && !state.isInlineEditingText,
    layers = state.layers,
    selectedLayerId = state.selectedLayerId,
    lockedLayerIds = state.lockedLayerIds,
    hiddenLayerIds = state.hiddenLayerIds,
    detectedLineCount = detectedLineCount,
    detectedImageCount = detectedImages.size,
    onSelectLayer = { id ->
      state.selectedLayerId = id
      (state.layers.firstOrNull { it.id == id } as? PageComposerLayer.TextBox)?.let { t ->
        state.availableFonts.firstOrNull { it.id == t.fontId }?.let { state.selectedFont = it }
      }
    },
    onToggleVisibility = state::toggleLayerVisibility,
    onToggleLock = state::toggleLayerLock,
    onBringForward = { id -> reorderLayerById(state, id, +1) { onNotice(lockedMsg, false) } },
    onSendBackward = { id -> reorderLayerById(state, id, -1) { onNotice(lockedMsg, false) } },
    onBeginDragReorder = state::beginHistoryGesture,
    onDragReorderStep = { from, to -> moveVisibleLayerTopDown(state, from, to) { onNotice(lockedMsg, false) } },
    onEndDragReorder = state::commitHistoryGesture,
    onDuplicate = { id -> duplicateSingleLayerById(state, id) },
    onReplace = { layer ->
      if (layer.id in state.lockedLayerIds) {
        onNotice(lockedMsg, false)
        return@ComposerLayersSideDrawer
      }
      state.showLayersDrawer = false
      when (layer) {
        is PageComposerLayer.ImageBox -> {
          state.replacingLayerId = layer.id
          launchComposerGalleryPicker(imagePickerLauncher, onSystemPickerLaunching, onNotice, strings)
        }
        is PageComposerLayer.TextBox -> state.startInlineTextEdit(layer.id)
        is PageComposerLayer.SignatureBox -> {
          state.selectedLayerId = layer.id
          state.replacingLayerId = layer.id
          state.showSignaturePad = true
        }
        else -> Unit
      }
    },
    onDelete = { id -> deleteSingleLayerById(state, id) { onNotice(lockedMsg, false) } },
    onStartMultiSelect = state::startMultiSelect,
    onDismiss = { state.showLayersDrawer = false },
    modifier = drawerModifier,
  )

  state.pendingDetectedImage?.let { obj ->
    DetectedPdfImageActionDialog(
      obj = obj,
      onLiftToEditableLayer = { liftDetectedPdfImageToLayers(scope, obj, pageBmp, state, onNotice, strings) },
      onReplaceWithGalleryImage = {
        state.replacingLayerId = "__pdf_detected__"
        launchComposerGalleryPicker(imagePickerLauncher, onSystemPickerLaunching, onNotice, strings)
      },
      onDismiss = { state.pendingDetectedImage = null },
    )
  }

  if (state.showInsertPageDialog) {
    InsertBlankPagePositionDialog(
      currentPage = state.page,
      totalPages = totalPages,
      onConfirmInsert = { pos, jump ->
        handleInsertBlankPageInStudio(scope, state, autoSave, pos, jump, totalPages, onInsertBlankPageAt, onAddBlankPage, snackbarHost, strings)
      },
      onDismiss = { state.showInsertPageDialog = false },
    )
  }
}
