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
import androidx.compose.material3.Button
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
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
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
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isNarrowInline = maxWidth < 400.dp
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            IconButton(onClick = onDoneInlineEdit, modifier = Modifier.testTag("btn_cerrar_edicion_inline")) {
              Icon(Icons.Rounded.Close, contentDescription = tr("Terminar edición", "Finish editing"))
            }
            if (onUndo != null && onRedo != null) {
              IconButton(enabled = canUndo, onClick = onUndo, modifier = Modifier.testTag("btn_composer_undo")) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = tr("Deshacer cambio", "Undo"), modifier = Modifier.size(19.dp))
              }
              IconButton(enabled = canRedo, onClick = onRedo, modifier = Modifier.testTag("btn_composer_redo")) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = tr("Rehacer cambio", "Redo"), modifier = Modifier.size(19.dp))
              }
            }
            if (!isNarrowInline) {
              Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                  text = tr("Editando en la hoja", "Editing on page"),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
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
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            Button(
              onClick = onDoneInlineEdit,
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              modifier = Modifier.heightIn(min = 48.dp).testTag("btn_listo_inline_header"),
            ) {
              Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(text = tr("Listo", "Done"), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
          }
          if (isNarrowInline) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, bottom = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = tr("Editando en la hoja", "Editing on page"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              AutoSaveStatusPill(state = autoSaveState, onRetry = onRetryAutoSave)
            }
          }
        }
      }
    } else {
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompactWidth = maxWidth < 520.dp
        val isUltraNarrow = maxWidth < 360.dp
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (isUltraNarrow) 2.dp else 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isUltraNarrow) 0.dp else 2.dp),
          ) {
            IconButton(onClick = onDismiss) {
              Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar compositor", "Close editor"))
            }
            if (onUndo != null && onRedo != null) {
              IconButton(enabled = canUndo, onClick = onUndo, modifier = Modifier.testTag("btn_composer_undo")) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = tr("Deshacer cambio", "Undo"), modifier = Modifier.size(19.dp))
              }
              IconButton(enabled = canRedo, onClick = onRedo, modifier = Modifier.testTag("btn_composer_redo")) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = tr("Rehacer cambio", "Redo"), modifier = Modifier.size(19.dp))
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
              Text(
                text = documentName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            } else {
              Spacer(modifier = Modifier.weight(1f))
            }
            if (!isUltraNarrow) {
              PageStepper(page = page, total = totalPages, onChange = onChangePage)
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
                  modifier = Modifier.size(19.dp),
                )
              }
            }
            if (!isCompactWidth && onOpenQuickGuide != null) {
              IconButton(onClick = onOpenQuickGuide, modifier = Modifier.testTag("btn_composer_guia")) {
                Icon(
                  Icons.AutoMirrored.Rounded.HelpOutline,
                  contentDescription = tr("Guía rápida del editor", "Quick editor guide"),
                  modifier = Modifier.size(19.dp),
                )
              }
            }
            if (onConfirmApply != null) {
              Button(
                enabled = applicableCount > 0 && !isBusyApplying,
                onClick = onConfirmApply,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = if (isUltraNarrow) 8.dp else 12.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_aplicar_texto_pdf"),
              ) {
                val label =
                  if (applicableCount > 1) tr("Guardar ($applicableCount)", "Save ($applicableCount)")
                  else tr("Guardar", "Save")
                Text(text = label, fontWeight = FontWeight.SemiBold, maxLines = 1)
              }
            }
          }
          if (isCompactWidth && (isUltraNarrow || detectedLineCount > 0 || onOpenQuickGuide != null)) {
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .then(if (isUltraNarrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                  .padding(start = 10.dp, end = 6.dp, bottom = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (detectedLineCount > 0) {
                Box(
                  modifier = if (isUltraNarrow) Modifier else Modifier.weight(1f),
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
                  modifier = if (isUltraNarrow) Modifier.widthIn(max = 140.dp) else Modifier.weight(1f),
                )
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
                IconButton(onClick = onOpenQuickGuide, modifier = Modifier.testTag("btn_composer_guia")) {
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
