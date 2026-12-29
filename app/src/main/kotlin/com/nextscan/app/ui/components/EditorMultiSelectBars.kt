package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.nextscan.app.core.GlassTier
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState

/**
 * Cabecera contextual del modo de selección múltiple en el Editor PDF: muestra cuántas páginas
 * están marcadas, permite alternar entre «Todas» / «Ninguna» y salir sin perder cambios.
 */
@Composable
fun EditorMultiSelectHeader(
  selectedCount: Int,
  totalCount: Int,
  isBusy: Boolean,
  onExitMultiSelect: () -> Unit,
  onToggleSelectAll: () -> Unit,
  hazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val allSelected = totalCount > 0 && selectedCount >= totalCount
  val headerShape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
  val glassTier = LocalGlassTier.current

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .zIndex(1f)
        .then(
          if (glassTier == GlassTier.FLAT) {
            Modifier.background(MaterialTheme.colorScheme.background, headerShape)
          } else {
            Modifier.nextScanGlass(shape = headerShape, hazeState = hazeState)
          },
        )
        .testTag("header_editor_seleccion_multiple"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      IconButton(
        onClick = onExitMultiSelect,
        modifier = Modifier.testTag("btn_salir_seleccion_multiple"),
      ) {
        Icon(Icons.Rounded.Close, contentDescription = s.tr("Salir de selección múltiple", "Exit multi-select"))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = s.tr(
            "$selectedCount ${if (selectedCount == 1) "seleccionada" else "seleccionadas"}",
            "$selectedCount selected",
          ),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = s.tr(
            "de $totalCount páginas · toca tarjetas para marcar",
            "of $totalCount pages · tap cards to select",
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(
        onClick = onToggleSelectAll,
        enabled = !isBusy && totalCount > 0,
        modifier = Modifier.sizeIn(minHeight = 48.dp).testTag("btn_seleccionar_todas_paginas"),
      ) {
        Text(
          text = if (allSelected) s.tr("Ninguna", "None") else s.tr("Todas", "All"),
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

/**
 * Barra inferior flotante de operaciones por lote (`>= 48×48 dp` por botón): Rotar 90°, Duplicar,
 * Extraer páginas seleccionadas a un nuevo PDF y Borrar lote con guarda de última página.
 */
@Composable
fun EditorBatchFloatingBar(
  selectedCount: Int,
  totalCount: Int,
  isBusy: Boolean,
  onRotateBatch: () -> Unit,
  onDuplicateBatch: () -> Unit,
  onExtractSelected: () -> Unit,
  onDeleteBatch: () -> Unit,
  hazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val hasSelection = selectedCount > 0 && !isBusy
  val canDelete = hasSelection && selectedCount < totalCount
  val barShape = RoundedCornerShape(50)
  val isFlat = LocalGlassTier.current == GlassTier.FLAT

  Box(
    modifier =
      modifier
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 12.dp)
        .fillMaxWidth()
        .then(if (isFlat) Modifier.shadow(8.dp, barShape, clip = false) else Modifier)
        .nextScanGlass(shape = barShape, hazeState = hazeState)
        .testTag("barra_editor_lote"),
  ) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BatchFloatingAction(
          icon = Icons.AutoMirrored.Rounded.RotateRight,
          label = s.tr("Rotar", "Rotate"),
          enabled = hasSelection,
          tint = MaterialTheme.colorScheme.primary,
          testTag = "btn_lote_rotar",
          onClick = onRotateBatch,
          modifier = Modifier.weight(1f),
        )
        BatchFloatingAction(
          icon = Icons.Rounded.ContentCopy,
          label = s.tr("Duplicar", "Duplicate"),
          enabled = hasSelection,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_lote_duplicar",
          onClick = onDuplicateBatch,
          modifier = Modifier.weight(1f),
        )
        BatchFloatingAction(
          icon = Icons.AutoMirrored.Rounded.CallSplit,
          label = s.tr("Extraer", "Extract"),
          enabled = hasSelection,
          tint = MaterialTheme.colorScheme.primary,
          testTag = "btn_lote_extraer",
          onClick = onExtractSelected,
          modifier = Modifier.weight(1f),
        )
        BatchFloatingAction(
          icon = Icons.Rounded.DeleteOutline,
          label = s.tr("Borrar", "Delete"),
          enabled = canDelete,
          tint = MaterialTheme.colorScheme.error,
          testTag = "btn_lote_borrar",
          onClick = onDeleteBatch,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun BatchFloatingAction(
  icon: ImageVector,
  label: String,
  enabled: Boolean,
  tint: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val effectiveTint = if (enabled) tint else tint.copy(alpha = 0.28f)
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier =
      modifier
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 4.dp)
        .testTag(testTag),
  ) {
    Icon(imageVector = icon, contentDescription = label, tint = effectiveTint, modifier = Modifier.size(20.dp))
    Text(text = label, fontSize = 11.sp, color = effectiveTint, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
