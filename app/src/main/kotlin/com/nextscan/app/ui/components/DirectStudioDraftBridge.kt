package com.nextscan.app.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.storage.ComposerDraftSaveOutcome
import com.nextscan.app.data.storage.DirectStudioDraftStore
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val disposalIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * Enlace de ciclo de vida del autoguardado de `3 s` para `DirectPageStudioDialog`:
 * - Solo re-vincula o remapea el borrador en disco cuando ocurre una inserción estructural
 *   explícita (`pendingStructuralInsert`), nunca ante cambios externos inesperados.
 * - Conserva páginas pendientes al guardar una sola hoja en sesiones multipágina.
 * - Vuelca los cambios pendientes al pasar a `ON_STOP` y al desmontar en un scope de E/S propio.
 */
@Composable
internal fun rememberDirectStudioAutoSave(
  context: Context,
  scope: CoroutineScope,
  document: PdfDocumentEntry,
  state: DirectStudioStateHolder,
): DirectStudioAutoSaveController {
  val latestUpdatedAtMs by rememberUpdatedState(document.updatedAtMs)
  val appContext = remember(context) { context.applicationContext ?: context }
  val controller =
    remember(document.id) {
      DirectStudioAutoSaveController(
        scope = scope,
        debounceMs = AUTOSAVE_DEBOUNCE_MS,
        onPersist = { snapshot ->
          withContext(Dispatchers.IO) {
            runCancelSafeCatching {
              when (val outcome = DirectStudioDraftStore.saveDraftDetailed(appContext, document.id, latestUpdatedAtMs, snapshot)) {
                ComposerDraftSaveOutcome.Saved -> Unit
                is ComposerDraftSaveOutcome.Partial ->
                  error("${outcome.skippedBinaryLayers} imagen/firma grande: pulsa Guardar.")
                is ComposerDraftSaveOutcome.Failed -> error(outcome.reason)
              }
            }
          }
        },
      )
    }

  var draftReady by remember(document.id) { mutableStateOf(false) }
  LaunchedEffect(document.id, document.updatedAtMs) {
    if (state.pendingStructuralInsert) {
      val insertIdx = state.pendingInsertAt1Based
      state.pendingStructuralInsert = false
      state.pendingInsertAt1Based = 0
      withContext(Dispatchers.IO) {
        if (insertIdx > 0) {
          DirectStudioDraftStore.remapDraftPagesAfterInsert(appContext, document.id, document.updatedAtMs, insertIdx)
        } else {
          DirectStudioDraftStore.rebindDraftSourceStamp(appContext, document.id, document.updatedAtMs)
        }
      }
      draftReady = true
      return@LaunchedEffect
    }
    if (draftReady) return@LaunchedEffect
    val restored =
      withContext(Dispatchers.IO) {
        DirectStudioDraftStore.loadDraft(appContext, document.id, document.updatedAtMs)
      }
    if (restored != null) {
      state.restoreDraftPages(restored)
      controller.seedRestoredPages(restored)
    }
    draftReady = true
  }

  val activePage = state.page
  val activeLayers = state.layers
  LaunchedEffect(draftReady, activePage, activeLayers) {
    if (!draftReady) return@LaunchedEffect
    controller.notifyPageChanged(activePage, activeLayers)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, controller) {
    val observer =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP) controller.flushNow()
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      val pendingSnapshot = controller.drainSnapshotForDisposal()
      if (pendingSnapshot != null) {
        val docId = document.id
        val stamp = latestUpdatedAtMs
        disposalIoScope.launch {
          runCancelSafeCatching {
            DirectStudioDraftStore.saveDraftDetailed(appContext, docId, stamp, pendingSnapshot)
          }
        }
      }
      controller.cancelTimer()
    }
  }
  return controller
}

/**
 * Aplica de forma serializada y sin duplicados las capas activas sobre el PDF definitivo:
 * - Solo marca como confirmada la página si existe un receptor válido para los cambios.
 * - Conserva de forma segura el borrador de las demás páginas pendientes (`preserveAcrossOneCommit`).
 */
internal fun executeComposerLayersCommit(
  context: Context,
  scope: CoroutineScope,
  documentId: String,
  sourceUpdatedAtMs: Long,
  page: Int,
  applicableLayers: List<PageComposerLayer>,
  state: DirectStudioStateHolder,
  fontCatalog: com.nextscan.app.data.fonts.PdfFontCatalogManager,
  autoSave: DirectStudioAutoSaveController,
  keepOpen: Boolean,
  onApplyComposedLayers: ((com.nextscan.app.domain.model.PageCompositionBatch) -> Unit)?,
  onApplyComposedLayersKeepOpen: ((com.nextscan.app.domain.model.PageCompositionBatch) -> Unit)?,
  onConfirm: (com.nextscan.app.domain.model.PdfRichTextBoxSpec) -> Unit,
  afterApply: (() -> Unit)?,
) {
  val cb = if (keepOpen && onApplyComposedLayersKeepOpen != null) onApplyComposedLayersKeepOpen else onApplyComposedLayers
  val hasSingleFallback = applicableLayers.any { it is PageComposerLayer.TextBox && !it.isErasePatch }
  if (cb == null && !hasSingleFallback) return
  if (state.isApplying || !autoSave.shouldCommitToPdf(page, applicableLayers)) return
  state.isApplying = true
  val appContext = context.applicationContext ?: context
  val remainingPages = state.history.pagesLayers.filterKeys { it != page }.filterValues { it.isNotEmpty() }
  scope.launch {
    try {
      DirectStudioFontActions.enrichAndApplyLayers(page, applicableLayers, state.availableFonts, state.selectedFont, fontCatalog, cb, onConfirm)
      autoSave.markPdfCommitted(page, applicableLayers)
      withContext(Dispatchers.IO) {
        if (remainingPages.isEmpty()) {
          DirectStudioDraftStore.clearDraft(appContext, documentId)
        } else {
          DirectStudioDraftStore.saveDraft(
            context = appContext,
            docId = documentId,
            sourceUpdatedAtMs = sourceUpdatedAtMs,
            layersByPage = remainingPages,
            preserveAcrossOneCommit = !keepOpen,
          )
        }
      }
      afterApply?.invoke()
    } finally {
      state.isApplying = false
    }
  }
}
