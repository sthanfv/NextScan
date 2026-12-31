package com.nextscan.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.NextScanStrings
import com.nextscan.app.ui.theme.tr
import androidx.compose.runtime.Composable
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Construye la línea secundaria bilingüe del banner de diagnóstico de fuentes y objetos gráficos. */
@Composable
internal fun resolveDiagnosisSecondaryLine(
  smartProfile: DocumentSmartProfile?,
  activeFont: EditorFontDescriptor,
  missingExternalFont: String?,
  isDownloadingFont: Boolean,
  isOpenEquivalentHint: Boolean,
  detectedImageCount: Int,
): String =
  when {
    isDownloadingFont ->
      tr("Descargando y verificando tipografía de forma segura…", "Downloading and verifying font securely…")
    isOpenEquivalentHint ->
      tr(
        "Adaptado al PDF · Equivalente: $missingExternalFont · Activa: ${activeFont.displayName}",
        "Adapted to PDF · Equivalent: $missingExternalFont · Active: ${activeFont.displayName}",
      )
    !missingExternalFont.isNullOrBlank() ->
      tr(
        "Adaptado al PDF · Equivalente local: ${activeFont.displayName}",
        "Adapted to PDF · Local equivalent: ${activeFont.displayName}",
      )
    smartProfile != null && !smartProfile.detectedHierarchyHintEs.isNullOrBlank() ->
      tr(
        "Adaptado al PDF · ${smartProfile.detectedHierarchyHintEs} · ${activeFont.displayName}",
        "Adapted to PDF · ${smartProfile.detectedHierarchyHintEs} · ${activeFont.displayName}",
      )
    smartProfile != null && smartProfile.detectedLineCount > 0 -> {
      val ls = String.format(Locale.US, "%.2f", smartProfile.dominantLineSpacingMult)
      val imgExtra =
        if (detectedImageCount > 0) tr(" · $detectedImageCount img/sello", " · $detectedImageCount img/seal")
        else ""
      tr(
        "Adaptado al PDF · Interlineado ${ls}× · ${activeFont.displayName}$imgExtra",
        "Adapted to PDF · Line spacing ${ls}× · ${activeFont.displayName}$imgExtra",
      )
    }
    detectedImageCount > 0 ->
      tr(
        "Toca el objeto resaltado para moverlo, girarlo o reemplazarlo.",
        "Tap the highlighted object to move, rotate, or replace it.",
      )
    else -> tr("Documento nuevo · Estilo libre", "New document · Free style")
  }

/**
 * Recalcula los límites de una capa `ImageBox` reemplazada preservando su centro y la proporción
 * natural del nuevo archivo sin exceder la envolvente anterior ni los márgenes de la página.
 */
internal fun fitReplacedImageWithinBox(
  existing: PageComposerLayer.ImageBox,
  imageBytes: ByteArray,
  pageHeightPt: Float = 842f,
): PageComposerLayer.ImageBox {
  val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, opts)
  if (opts.outWidth <= 0 || opts.outHeight <= 0) {
    return existing.copy(imageBytes = imageBytes)
  }
  val imgAspect = (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.15f, 6.5f)
  val pageAspect = (595f / pageHeightPt.coerceIn(200f, 2000f)).coerceIn(0.30f, 3.0f)
  val normWOverH = (imgAspect / pageAspect).coerceIn(0.15f, 6.5f)
  val maxW = existing.widthNorm.coerceAtLeast(0.06f)
  val maxH = existing.heightNorm.coerceAtLeast(0.04f)
  val (nextW, nextH) =
    if (maxW / maxH > normWOverH) {
      (maxH * normWOverH).coerceIn(0.04f, maxW) to maxH
    } else {
      maxW to (maxW / normWOverH).coerceIn(0.04f, maxH)
    }
  val cx = existing.xNorm + existing.widthNorm * 0.5f
  val cy = existing.yNorm + existing.heightNorm * 0.5f
  val nx = (cx - nextW * 0.5f).coerceIn(0.01f, (0.99f - nextW).coerceAtLeast(0.01f))
  val ny = (cy - nextH * 0.5f).coerceIn(0.01f, (0.99f - nextH).coerceAtLeast(0.01f))
  return existing.copy(xNorm = nx, yNorm = ny, widthNorm = nextW, heightNorm = nextH, imageBytes = imageBytes)
}

/**
 * Inserta una hoja en blanco sin cerrar el estudio aguardando el resultado real del repositorio:
 * - Solo remapea `autoSave`, `state` y muestra confirmación cuando `Result.isSuccess` es verdadero.
 * - Si solo existe el respaldo `onAddBlankPage` (al final), remapea siempre con `totalPages + 1`.
 */
internal fun handleInsertBlankPageInStudio(
  scope: CoroutineScope,
  state: DirectStudioStateHolder,
  autoSave: DirectStudioAutoSaveController,
  position: BlankPageInsertPosition,
  jumpToNewPage: Boolean,
  totalPages: Int,
  onInsertBlankPageAt: ((BlankPageInsertPosition, Int, (Result<PdfDocumentEntry>) -> Unit) -> Unit)?,
  onAddBlankPage: (() -> Unit)?,
  snackbarHost: SnackbarHostState,
  strings: NextScanStrings,
) {
  state.showInsertPageDialog = false
  val refPage = state.page
  val effectivePos = if (onInsertBlankPageAt != null) position else BlankPageInsertPosition.AT_END
  val insertAt1Based =
    when (effectivePos) {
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
    state.pendingInsertAt1Based = insertAt1Based
    val result =
      if (onInsertBlankPageAt != null) {
        val deferred = CompletableDeferred<Result<PdfDocumentEntry>>()
        onInsertBlankPageAt(position, refPage) { deferred.complete(it) }
        withTimeoutOrNull(25_000L) { deferred.await() }
          ?: Result.failure(IllegalStateException(strings.tr("Tiempo de espera agotado al insertar hoja.", "Timed out inserting page.")))
      } else {
        onAddBlankPage?.invoke()
        Result.success(null)
      }
    if (result.isFailure) {
      state.pendingStructuralInsert = false
      state.pendingInsertAt1Based = 0
      val errMsg =
        result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
          ?: strings.tr("No se pudo insertar la hoja.", "Could not insert the page.")
      snackbarHost.currentSnackbarData?.dismiss()
      snackbarHost.showSnackbar(errMsg, duration = SnackbarDuration.Long)
      return@launch
    }
    autoSave.remapPagesAfterInsert(insertAt1Based)
    state.remapAfterInsert(insertAt1Based, jumpToPage = if (jumpToNewPage) insertAt1Based else null)
    val label =
      when (effectivePos) {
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

/** Cierra el estudio solo si el volcado de autoguardado en disco culminó sin errores. */
internal fun handleDismissStudioSafely(
  scope: CoroutineScope,
  state: DirectStudioStateHolder,
  autoSave: DirectStudioAutoSaveController,
  onNotice: (String, Boolean) -> Unit,
  onDismiss: () -> Unit,
  strings: NextScanStrings,
) {
  if (state.isInlineEditingText) {
    finishInlineEditWithAutoFit(state)
    return
  }
  if (state.isClosingStudio) return
  state.isClosingStudio = true
  scope.launch {
    val saved =
      try {
        autoSave.flushAndWait(state.history.pagesLayers)
      } finally {
        state.isClosingStudio = false
      }
    if (saved) {
      onDismiss()
    } else {
      onNotice(
        strings.tr(
          "No se pudo guardar el borrador. Reintenta antes de salir.",
          "Could not save draft. Retry before closing.",
        ),
        true,
      )
    }
  }
}
