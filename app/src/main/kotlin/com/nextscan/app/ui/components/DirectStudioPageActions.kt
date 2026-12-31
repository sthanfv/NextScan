package com.nextscan.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nextscan.app.data.ocr.DetectedPdfImageObject
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.ocr.PdfEmbeddedImageDetector
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.PageComposerLayer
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

/** Mueve una capa específica hacia adelante (`+1`) o atrás (`-1`) en el orden Z del lienzo. */
internal fun reorderLayerById(state: DirectStudioStateHolder, id: String, delta: Int) {
  val idx = state.layers.indexOfFirst { it.id == id }
  val target = idx + delta
  if (idx < 0 || target !in state.layers.indices) return
  val mutable = state.layers.toMutableList()
  val item = mutable.removeAt(idx)
  mutable.add(target, item)
  state.commitLayers(mutable, selectId = id, recordHistory = true)
}

/** Duplica una capa concreta desde el panel lateral de Capas con ligero desplazamiento visible. */
internal fun duplicateSingleLayerById(state: DirectStudioStateHolder, id: String) {
  val (updated, createdIds) = duplicateLayersGroup(state.layers, setOf(id))
  state.commitLayers(updated, selectId = createdIds.firstOrNull() ?: id, recordHistory = true)
}

/** Elimina una capa concreta limpiando también su parche corrector de origen si correspondía. */
internal fun deleteSingleLayerById(state: DirectStudioStateHolder, id: String) {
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
          val patch =
            PageComposerLayer.TextBox(
              id = "erase_img_${pendingPdfObj.id}",
              xNorm = pendingPdfObj.xNorm,
              yNorm = pendingPdfObj.yNorm,
              widthNorm = pendingPdfObj.widthNorm,
              heightNorm = pendingPdfObj.heightNorm,
              text = "",
              coverBackground = true,
              coverRgb = sampled,
              isErasePatch = true,
            )
          val replacement =
            PageComposerLayer.ImageBox(
              id = "replaced_img_${pendingPdfObj.id}",
              xNorm = pendingPdfObj.xNorm,
              yNorm = pendingPdfObj.yNorm,
              widthNorm = pendingPdfObj.widthNorm,
              heightNorm = pendingPdfObj.heightNorm,
              imageBytes = norm,
              keepAspectRatio = true,
            )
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
        val swapped = existing.copy(imageBytes = img.imageBytes)
        state.commitLayers(state.layers.map { if (it.id == existing.id) swapped else it }, selectId = swapped.id, recordHistory = true)
      } else {
        state.commitLayers(state.layers + img, selectId = img.id, recordHistory = true)
      }
    },
    onError = { msg -> onNotice(msg, true) },
  )
}

/**
 * Inserta una hoja en blanco sin cerrar el estudio:
 * 1. Vuelca y espera de forma síncrona el borrador pendiente (`flushAndWait`).
 * 2. Marca `pendingStructuralInsert` para que el cambio en `updatedAtMs` re-vincule el borrador.
 * 3. Remapea el historial en memoria y los índices de autoguardado.
 * 4. Ofrece acción *"Ir a ella"* en el snackbar si el usuario decidió quedarse en la hoja actual.
 */
internal fun handleInsertBlankPageInStudio(
  scope: CoroutineScope,
  state: DirectStudioStateHolder,
  autoSave: DirectStudioAutoSaveController,
  position: BlankPageInsertPosition,
  jumpToNewPage: Boolean,
  totalPages: Int,
  onInsertBlankPageAt: ((BlankPageInsertPosition, Int) -> Unit)?,
  onAddBlankPage: (() -> Unit)?,
  snackbarHost: SnackbarHostState,
  strings: NextScanStrings,
) {
  state.showInsertPageDialog = false
  val refPage = state.page
  val insertAt1Based =
    when (position) {
      BlankPageInsertPosition.BEFORE_CURRENT -> refPage
      BlankPageInsertPosition.AFTER_CURRENT -> refPage + 1
      BlankPageInsertPosition.AT_END -> totalPages + 1
    }
  scope.launch {
    val flushed = autoSave.flushAndWait(state.history.pagesLayers)
    if (!flushed) {
      snackbarHost.currentSnackbarData?.dismiss()
      snackbarHost.showSnackbar(
        strings.tr("No se pudo guardar antes de insertar la hoja.", "Could not save before inserting page."),
        duration = SnackbarDuration.Short,
      )
      return@launch
    }
    state.pendingStructuralInsert = true
    if (onInsertBlankPageAt != null) {
      onInsertBlankPageAt(position, refPage)
    } else {
      onAddBlankPage?.invoke()
    }
    autoSave.remapPagesAfterInsert(insertAt1Based)
    state.remapAfterInsert(insertAt1Based, jumpToPage = if (jumpToNewPage) insertAt1Based else null)
    val label =
      when (position) {
        BlankPageInsertPosition.BEFORE_CURRENT -> strings.tr("Hoja agregada antes de la pág. $refPage", "Page added before page $refPage")
        BlankPageInsertPosition.AFTER_CURRENT -> strings.tr("Hoja agregada como pág. $insertAt1Based", "Page added as page $insertAt1Based")
        BlankPageInsertPosition.AT_END -> strings.tr("Hoja agregada al final (pág. $insertAt1Based)", "Page added at end (page $insertAt1Based)")
      }
    snackbarHost.currentSnackbarData?.dismiss()
    val res =
      snackbarHost.showSnackbar(
        message = label,
        actionLabel = if (!jumpToNewPage) strings.tr("Ir a ella", "Go to it") else null,
        duration = SnackbarDuration.Short,
      )
    if (res == SnackbarResult.ActionPerformed) {
      state.switchPage(insertAt1Based)
    }
  }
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
  onInsertBlankPageAt: ((BlankPageInsertPosition, Int) -> Unit)?,
  onAddBlankPage: (() -> Unit)?,
  onSystemPickerLaunching: () -> Unit,
  onNotice: (String, Boolean) -> Unit,
  scope: CoroutineScope,
  strings: NextScanStrings,
  drawerModifier: Modifier = Modifier,
) {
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
    onBringForward = { id -> reorderLayerById(state, id, +1) },
    onSendBackward = { id -> reorderLayerById(state, id, -1) },
    onDuplicate = { id -> duplicateSingleLayerById(state, id) },
    onReplace = { layer ->
      state.showLayersDrawer = false
      when (layer) {
        is PageComposerLayer.ImageBox -> {
          state.replacingLayerId = layer.id
          launchComposerGalleryPicker(imagePickerLauncher, onSystemPickerLaunching, onNotice, strings)
        }
        is PageComposerLayer.TextBox -> state.startInlineTextEdit(layer.id)
        is PageComposerLayer.SignatureBox -> {
          state.selectedLayerId = layer.id
          state.showSignaturePad = true
        }
        else -> Unit
      }
    },
    onDelete = { id -> deleteSingleLayerById(state, id) },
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
