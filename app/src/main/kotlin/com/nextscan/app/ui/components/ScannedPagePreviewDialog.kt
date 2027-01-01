package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.ScannedPageShareHelper
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.tr
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

/**
 * Diálogo de vista previa ampliada para una página escaneada del lote:
 * permite revisar la nitidez, rotar 90°, retomar la foto en su lugar, cambiar filtro, recortar 4 esquinas
 * y abrir el menú contextual seguro (PDF sin metadatos, imagen sin EXIF, JPG/PNG e impresión).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScannedPagePreviewDialog(
  page: ScannedPageItem,
  pageNumber1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onChangeFilter: (ScanFilterMode) -> Unit,
  onApplyQuad: (DocumentQuadModel) -> Unit,
  onRotate90: () -> Unit = {},
  onRetakePage: () -> Unit = {},
) {
  val context = LocalContext.current
  val s = nextScanStrings()
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val previewHazeState = remember { HazeState() }
  var editingCrop by remember(page.id) { mutableStateOf(false) }
  var showQuickActions by remember(page.id) { mutableStateOf(false) }
  var quickActionInFlight by remember(page.id) { mutableStateOf(false) }

  fun showNotice(message: String) {
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
    }
  }

  fun launchShare(asPdf: Boolean) {
    if (quickActionInFlight || isBusy) return
    quickActionInFlight = true
    scope.launch {
      try {
        val result = ScannedPageShareHelper.createSafeShareIntent(context, page.processedJpegPath, pageNumber1Based, asPdf)
        result.fold(
          onSuccess = { intent ->
            showQuickActions = false
            runCatching { context.startActivity(intent) }.onFailure {
              showNotice(s.tr("No hay ninguna app disponible para compartir.", "No app available to share this page."))
            }
          },
          onFailure = { err ->
            showNotice(err.message ?: s.tr("No se pudo preparar la copia segura.", "Could not prepare the secure copy."))
          },
        )
      } finally {
        quickActionInFlight = false
      }
    }
  }

  fun launchGalleryExport(asPng: Boolean) {
    if (quickActionInFlight || isBusy) return
    quickActionInFlight = true
    scope.launch {
      try {
        val result = ScannedPageShareHelper.saveCleanPageToGallery(context, page.processedJpegPath, pageNumber1Based, asPng)
        result.fold(
          onSuccess = {
            showQuickActions = false
            showNotice(
              s.tr(
                "Guardado en Galería sin metadatos EXIF.",
                "Saved to Gallery without EXIF metadata.",
              ),
            )
          },
          onFailure = { err ->
            showNotice(err.message ?: s.tr("No se pudo guardar en la Galería.", "Could not save to Gallery."))
          },
        )
      } finally {
        quickActionInFlight = false
      }
    }
  }

  fun launchPrint() {
    if (quickActionInFlight || isBusy) return
    quickActionInFlight = true
    scope.launch {
      try {
        val result = ScannedPageShareHelper.printSingleScannedPage(context, page.processedJpegPath, pageNumber1Based)
        result.fold(
          onSuccess = { showQuickActions = false },
          onFailure = { err ->
            showNotice(err.message ?: s.tr("No se pudo iniciar la impresión.", "Could not start printing."))
          },
        )
      } finally {
        quickActionInFlight = false
      }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
      if (editingCrop) {
        CropQuadOverlay(
          rawImagePath = page.rawImagePath,
          initialQuad = page.quad,
          thumbnailLoader = thumbnailLoader,
          onCancel = { editingCrop = false },
          onApplyCrop = { newQuad ->
            editingCrop = false
            onApplyQuad(newQuad)
          },
        )
      } else {
        val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = page.processedJpegPath) {
          value = thumbnailLoader.loadImageBounded(page.processedJpegPath, maxSidePx = 1400)
        }
        CompositionLocalProvider(LocalBackdropHazeState provides previewHazeState) {
          Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(onClick = onDismiss) {
                  Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar vista previa", "Close preview"))
                }
                Column(modifier = Modifier.weight(1f)) {
                  val filterLabel = when (page.filterMode) {
                    ScanFilterMode.MODO_LENTE_DIFICIL -> tr(page.filterMode.label, "Pro Enhance")
                    ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> tr(page.filterMode.label, "Black & White")
                    ScanFilterMode.ESCALA_GRISES -> tr(page.filterMode.label, "Grayscale")
                    else -> page.filterMode.label
                  }
                  val filterHint = when (page.filterMode) {
                    ScanFilterMode.MODO_LENTE_DIFICIL -> tr(page.filterMode.hint, "Removes shadows, boosts contrast and sharpness")
                    ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> tr(page.filterMode.hint, "Crisp ink on white paper")
                    ScanFilterMode.DOCUMENTO_COLOR -> tr(page.filterMode.hint, "Preserves stamps and color signatures")
                    ScanFilterMode.ESCALA_GRISES -> tr(page.filterMode.hint, "Soft gray tones without color")
                    ScanFilterMode.ORIGINAL -> tr(page.filterMode.hint, "No optical enhancement")
                  }
                  Text(
                    text = tr("Página $pageNumber1Based • $filterLabel", "Page $pageNumber1Based • $filterLabel"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = filterHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                ThemeModeQuickToggleButton(testTag = "btn_tema_preview_pagina")
                IconButton(
                  onClick = { showQuickActions = true },
                  enabled = !isBusy,
                  modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_acciones_rapidas_hoja"),
                ) {
                  Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = tr("Más acciones seguras de esta hoja", "More secure actions for this page"),
                  )
                }
              }

              Box(
                modifier = Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
              ) {
                Box(
                  modifier =
                    Modifier
                      .fillMaxSize()
                      .hazeSource(previewHazeState)
                      .combinedClickable(
                        onClick = {},
                        onLongClick = { if (!isBusy) showQuickActions = true },
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  val bmp = previewBitmap
                  if (bmp != null) {
                    Image(
                      bitmap = bmp.asImageBitmap(),
                      contentDescription = tr("Vista previa página $pageNumber1Based", "Page $pageNumber1Based preview"),
                      contentScale = ContentScale.Fit,
                      modifier = Modifier.fillMaxSize().padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 74.dp),
                    )
                  } else {
                    CircularProgressIndicator()
                  }
                }

                // Cápsula flotante Liquid Glass con acciones táctiles directas (≥ 48 dp) sin saturar la cabecera.
                NextScanGlassSurface(
                  shape = RoundedCornerShape(50),
                  visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
                  modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                  ) {
                    IconButton(
                      onClick = onRotate90,
                      enabled = !isBusy,
                      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_preview_rotar_90"),
                    ) {
                      Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = tr("Rotar página 90°", "Rotate page 90°"))
                    }
                    IconButton(
                      onClick = onRetakePage,
                      enabled = !isBusy,
                      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_preview_retomar"),
                    ) {
                      Icon(Icons.Rounded.CameraAlt, contentDescription = tr("Retomar foto de esta página", "Retake photo of this page"))
                    }
                    Button(
                      onClick = { editingCrop = true },
                      enabled = !isBusy,
                      modifier = Modifier.heightIn(min = 48.dp).testTag("btn_abrir_recorte_4_esquinas"),
                    ) {
                      Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text(tr("Recortar", "Crop"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                  }
                }
              }

              Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = tr("Cambiar filtro de esta página", "Change filter for this page"),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  items(ScanFilterMode.entries.size) { idx ->
                    val mode = ScanFilterMode.entries[idx]
                    val modeLabel = when (mode) {
                      ScanFilterMode.MODO_LENTE_DIFICIL -> tr(mode.label, "Pro Enhance")
                      ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> tr(mode.label, "Black & White")
                      ScanFilterMode.ESCALA_GRISES -> tr(mode.label, "Grayscale")
                      else -> mode.label
                    }
                    FilterChip(
                      selected = page.filterMode == mode,
                      onClick = { if (!isBusy && page.filterMode != mode) onChangeFilter(mode) },
                      label = { Text(modeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                  }
                }
              }
            }

            SnackbarHost(
              hostState = snackbarHostState,
              modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp).testTag("snackbar_preview_pagina"),
            )
          }
        }
      }
    }
  }

  if (showQuickActions) {
    ScannedPageQuickActionsSheet(
      pageNumber1Based = pageNumber1Based,
      actionInFlight = quickActionInFlight || isBusy,
      onDismiss = { if (!quickActionInFlight) showQuickActions = false },
      onShareSafePdf = { launchShare(asPdf = true) },
      onShareCleanImage = { launchShare(asPdf = false) },
      onExportGalleryJpg = { launchGalleryExport(asPng = false) },
      onExportGalleryPng = { launchGalleryExport(asPng = true) },
      onPrintPage = { launchPrint() },
      onRotate90 = {
        showQuickActions = false
        onRotate90()
      },
      onOpenCrop = {
        showQuickActions = false
        editingCrop = true
      },
      onRetakePage = {
        showQuickActions = false
        onRetakePage()
      },
    )
  }
}
