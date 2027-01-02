package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr

/** Cabecera compacta adaptativa del Compositor Visual con modo foco al escribir en línea. */
@Composable
internal fun PageComposerHeaderBar(
  documentName: String,
  detectedLineCount: Int,
  detectedParagraphCount: Int,
  selectionMode: PageSelectionMode,
  page: Int,
  totalPages: Int,
  onDismiss: () -> Unit,
  onSelectMode: (PageSelectionMode) -> Unit,
  onSelectAllPageText: () -> Unit,
  onChangePage: (Int) -> Unit,
  canUndo: Boolean = false,
  canRedo: Boolean = false,
  onUndo: (() -> Unit)? = null,
  onRedo: (() -> Unit)? = null,
  applicableCount: Int = 0,
  isBusyApplying: Boolean = false,
  onConfirmApply: (() -> Unit)? = null,
  onOpenQuickGuide: (() -> Unit)? = null,
  isInlineEditingText: Boolean = false,
  onDoneInlineEdit: () -> Unit = {},
  autoSaveState: AutoSaveUiState = AutoSaveUiState.Idle,
  onRetryAutoSave: (() -> Unit)? = null,
  autoFocusZoomEnabled: Boolean = true,
  onToggleAutoFocusZoom: (() -> Unit)? = null,
  diagnosisBannerVisible: Boolean = false,
  hasDiagnosisAlert: Boolean = false,
  onToggleDiagnosisBanner: (() -> Unit)? = null,
  layerCount: Int = 0,
  layersDrawerOpen: Boolean = false,
  onOpenLayersDrawer: (() -> Unit)? = null,
) {
  val headerGlassTier = LocalGlassTier.current
  val backdropHaze = LocalBackdropHazeState.current
  Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
  NextScanGlassSurface(
    shape = RoundedCornerShape(20.dp),
    hazeState = backdropHaze,
    overrideTier = headerGlassTier,
    visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
    modifier = Modifier.fillMaxWidth().widthIn(max = 1040.dp).testTag("cabecera_cristal_compositor"),
  ) {
    if (isInlineEditingText) {
      val display = LocalNextScanDisplay.current
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val effectiveW = maxWidth.value / display.fontScale.coerceAtLeast(1f)
        val isNarrowInline = effectiveW < 400f
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = display.compactHorizontalPadding, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (effectiveW < 340f) 0.dp else 2.dp),
          ) {
            IconButton(onClick = onDoneInlineEdit, modifier = Modifier.testTag("btn_cerrar_edicion_inline")) {
              Icon(Icons.Rounded.Close, contentDescription = tr("Terminar edición", "Finish editing"))
            }
            if (onUndo != null && onRedo != null) {
              IconButton(enabled = canUndo, onClick = onUndo, modifier = Modifier.testTag("btn_composer_undo")) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = tr("Deshacer cambio", "Undo"), modifier = Modifier.size(display.iconSize))
              }
              IconButton(enabled = canRedo, onClick = onRedo, modifier = Modifier.testTag("btn_composer_redo")) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = tr("Rehacer cambio", "Redo"), modifier = Modifier.size(display.iconSize))
              }
            }
            if (!isNarrowInline) {
              Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                AdaptiveSingleLineText(
                  text = tr("Editando en la hoja", "Editing on page"),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                AutoSaveStatusPill(state = autoSaveState, onRetry = onRetryAutoSave)
              }
            } else {
              Spacer(modifier = Modifier.weight(1f))
            }
            if (onToggleAutoFocusZoom != null) {
              IconButton(
                onClick = onToggleAutoFocusZoom,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_toggle_zoom_enfoque"),
              ) {
                Icon(
                  imageVector = if (autoFocusZoomEnabled) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn,
                  contentDescription =
                    if (autoFocusZoomEnabled) tr("Ver hoja completa (1×)", "Full page view (1×)")
                    else tr("Activar zoom de enfoque", "Enable focus zoom"),
                  tint = if (autoFocusZoomEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(display.iconSize),
                )
              }
            }
            Button(
              onClick = onDoneInlineEdit,
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = display.buttonHorizontalPadding, vertical = 8.dp),
              modifier = Modifier.heightIn(min = 48.dp).testTag("btn_listo_inline_header"),
            ) {
              Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(display.compactIconSize))
              Spacer(modifier = Modifier.width(4.dp))
              AdaptiveSingleLineText(text = tr("Listo", "Done"), fontWeight = FontWeight.SemiBold)
            }
          }
          if (isNarrowInline) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, bottom = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              AdaptiveSingleLineText(
                text = tr("Editando en la hoja", "Editing on page"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
              )
              AutoSaveStatusPill(state = autoSaveState, onRetry = onRetryAutoSave)
            }
          }
        }
      }
    } else {
      val display = LocalNextScanDisplay.current
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val effectiveW = maxWidth.value / display.fontScale.coerceAtLeast(1f)
        val isCompactWidth = effectiveW < 520f
        val isUltraNarrow = effectiveW < 365f
        val scrollSecondary = effectiveW < 490f
        val showSecondaryRow = isUltraNarrow || detectedLineCount > 0 || onOpenQuickGuide != null || onOpenLayersDrawer != null
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (isUltraNarrow) 2.dp else 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isUltraNarrow) 0.dp else 2.dp),
          ) {
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_estudio_compositor")) {
              Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar compositor", "Close editor"))
            }
            if (onUndo != null && onRedo != null) {
              IconButton(enabled = canUndo, onClick = onUndo, modifier = Modifier.testTag("btn_composer_undo")) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = tr("Deshacer cambio", "Undo"), modifier = Modifier.size(display.iconSize))
              }
              IconButton(enabled = canRedo, onClick = onRedo, modifier = Modifier.testTag("btn_composer_redo")) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = tr("Rehacer cambio", "Redo"), modifier = Modifier.size(display.iconSize))
              }
            }
            if (!isCompactWidth && detectedLineCount > 0) {
              Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                PageSelectionModeMenuChip(
                  selectionMode = selectionMode,
                  paragraphCount = detectedParagraphCount.coerceAtLeast(1),
                  lineCount = detectedLineCount,
                  onSelectMode = onSelectMode,
                  onSelectAllPageText = onSelectAllPageText,
                )
              }
            } else if (!isCompactWidth) {
              AdaptiveSingleLineText(
                text = documentName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
              )
            } else {
              Spacer(modifier = Modifier.weight(1f))
            }
            if (!isUltraNarrow) {
              PageStepper(page = page, total = totalPages, onChange = onChangePage)
            }
            if (!isCompactWidth && onOpenLayersDrawer != null) {
              HeaderLayersButton(layerCount, layersDrawerOpen, onOpenLayersDrawer)
            }
            if (!isCompactWidth && onToggleDiagnosisBanner != null) {
              IconButton(
                onClick = onToggleDiagnosisBanner,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_info_diagnostico_pagina"),
              ) {
                Icon(
                  Icons.Rounded.Info,
                  contentDescription = tr("Información de la hoja y fuentes", "Page and font details"),
                  tint = if (diagnosisBannerVisible || hasDiagnosisAlert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(display.iconSize),
                )
              }
            }
            if (!isCompactWidth && onOpenQuickGuide != null) {
              IconButton(
                onClick = onOpenQuickGuide,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_composer_guia"),
              ) {
                Icon(
                  Icons.AutoMirrored.Rounded.HelpOutline,
                  contentDescription = tr("Guía rápida del editor", "Quick editor guide"),
                  modifier = Modifier.size(display.iconSize),
                )
              }
            }
            if (onConfirmApply != null) {
              Button(
                enabled = applicableCount > 0 && !isBusyApplying,
                onClick = onConfirmApply,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = display.buttonHorizontalPadding, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_aplicar_texto_pdf"),
              ) {
                val label =
                  if (applicableCount > 1) tr("Guardar ($applicableCount)", "Save ($applicableCount)")
                  else tr("Guardar", "Save")
                AdaptiveSingleLineText(text = label, fontWeight = FontWeight.SemiBold)
              }
            }
          }
          if (isCompactWidth && showSecondaryRow) {
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .then(if (scrollSecondary) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                  .padding(start = 8.dp, end = 12.dp, bottom = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (detectedLineCount > 0) {
                Box(
                  modifier = if (scrollSecondary) Modifier else Modifier.weight(1f),
                  contentAlignment = Alignment.CenterStart,
                ) {
                  PageSelectionModeMenuChip(
                    selectionMode = selectionMode,
                    paragraphCount = detectedParagraphCount.coerceAtLeast(1),
                    lineCount = detectedLineCount,
                    onSelectMode = onSelectMode,
                    onSelectAllPageText = onSelectAllPageText,
                  )
                }
              } else {
                Text(
                  text = documentName,
                  style = MaterialTheme.typography.labelMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = if (scrollSecondary) Modifier.widthIn(max = 140.dp) else Modifier.weight(1f),
                )
              }
              if (onOpenLayersDrawer != null) {
                HeaderLayersButton(layerCount, layersDrawerOpen, onOpenLayersDrawer)
              }
              if (isUltraNarrow) {
                PageStepper(page = page, total = totalPages, onChange = onChangePage)
              }
              AutoSaveStatusPill(state = autoSaveState, onRetry = onRetryAutoSave)
              if (onToggleDiagnosisBanner != null) {
                IconButton(
                  onClick = onToggleDiagnosisBanner,
                  modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_info_diagnostico_pagina"),
                ) {
                  Icon(
                    Icons.Rounded.Info,
                    contentDescription = tr("Información de la hoja y fuentes", "Page and font details"),
                    tint = if (diagnosisBannerVisible || hasDiagnosisAlert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                  )
                }
              }
              if (onOpenQuickGuide != null) {
                IconButton(
                  onClick = onOpenQuickGuide,
                  modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_composer_guia"),
                ) {
                  Icon(
                    Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = tr("Guía rápida del editor", "Quick editor guide"),
                    modifier = Modifier.size(19.dp),
                  )
                }
              }
            }
          }
          if (!isCompactWidth && autoSaveState !is AutoSaveUiState.Idle) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 4.dp),
              horizontalArrangement = Arrangement.End,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              AutoSaveStatusPill(state = autoSaveState, onRetry = onRetryAutoSave)
            }
          }
        }
      }
    }
  }
  }
}

@Composable
private fun HeaderLayersButton(layerCount: Int, layersDrawerOpen: Boolean, onOpenLayersDrawer: () -> Unit) {
  val label = if (layerCount > 0) tr("Capas ($layerCount)", "Layers ($layerCount)") else tr("Capas", "Layers")
  FilterChip(
    selected = layersDrawerOpen,
    onClick = onOpenLayersDrawer,
    leadingIcon = { Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp)) },
    label = { AdaptiveSingleLineText(label) },
    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_header_capas"),
  )
}
