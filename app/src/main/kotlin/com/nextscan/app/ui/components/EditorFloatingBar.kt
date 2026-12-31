package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.nextscan.app.core.GlassTier
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState

/**
 * Barra contextual flotante de 5 acciones amplias (`>= 48×48 dp` táctiles) para la hoja seleccionada
 * en el Editor PDF: Componer, Ver, Rotar, Ordenar/Duplicar página (hoja modal) y Borrar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorFloatingActionBar(
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  canDelete: Boolean,
  onOpenViewer: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onRotate: () -> Unit,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit,
  onOpenDirectStudio: (() -> Unit)? = null,
  onExtractOcr: (() -> Unit)? = null,
  hazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val display = LocalNextScanDisplay.current
  var showPageActionsSheet by remember { mutableStateOf(false) }
  val barShape = RoundedCornerShape(50)
  val isFlat = LocalGlassTier.current == GlassTier.FLAT
  Box(
    modifier =
      modifier
        .navigationBarsPadding()
        .padding(horizontal = display.screenHorizontalPadding.coerceIn(8.dp, 16.dp), vertical = 10.dp)
        .fillMaxWidth()
        .then(if (isFlat) Modifier.shadow(8.dp, barShape, clip = false) else Modifier)
        .nextScanGlass(
          shape = barShape,
          hazeState = hazeState,
          visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
        ),
  ) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = display.compactHorizontalPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (onOpenDirectStudio != null) {
          FloatingBarAction(
            icon = Icons.Rounded.EditNote,
            label = s.tr("Editar hoja", "Edit page"),
            enabled = true,
            tint = MaterialTheme.colorScheme.primary,
            testTag = "btn_editor_direct_studio",
            onClick = onOpenDirectStudio,
            modifier = Modifier.weight(1f),
          )
        }
        FloatingBarAction(
          icon = Icons.Rounded.Visibility,
          label = s.tr("Ver", "View"),
          enabled = true,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_view",
          onClick = onOpenViewer,
          modifier = Modifier.weight(1f),
        )
        FloatingBarAction(
          icon = Icons.AutoMirrored.Rounded.RotateRight,
          label = s.tr("Rotar", "Rotate"),
          enabled = true,
          tint = MaterialTheme.colorScheme.primary,
          testTag = "btn_editor_rotate",
          onClick = onRotate,
          modifier = Modifier.weight(1f),
        )
        FloatingBarAction(
          icon = Icons.Rounded.SwapVert,
          label = s.tr("Página", "Page"),
          enabled = true,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_pagina_orden",
          onClick = { showPageActionsSheet = true },
          modifier = Modifier.weight(1f),
        )
        FloatingBarAction(
          icon = Icons.Rounded.DeleteOutline,
          label = s.tr("Borrar", "Delete"),
          enabled = canDelete,
          tint = MaterialTheme.colorScheme.error,
          testTag = "btn_editor_del",
          onClick = onDelete,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }

  if (showPageActionsSheet) {
    @Suppress("DEPRECATION")
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showPageActionsSheet = false },
      sheetState = sheetState,
      containerColor = nextScanSheetContainerColor(),
      contentColor = MaterialTheme.colorScheme.onSurface,
      shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
      modifier = Modifier.testTag("sheet_acciones_pagina_editor"),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(s.tr("Acciones de la página", "Page actions"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (canMoveUp) {
          SheetActionRow(
            icon = Icons.Rounded.ArrowUpward,
            title = s.tr("Mover página hacia arriba", "Move page up"),
            subtitle = s.tr("Adelanta esta hoja una posición en el documento", "Move this page one position earlier"),
            modifier = Modifier.testTag("btn_editor_up"),
          ) {
            showPageActionsSheet = false
            onMoveUp()
          }
        }
        if (canMoveDown) {
          SheetActionRow(
            icon = Icons.Rounded.ArrowDownward,
            title = s.tr("Mover página hacia abajo", "Move page down"),
            subtitle = s.tr("Desplaza esta hoja una posición hacia atrás", "Move this page one position later"),
            modifier = Modifier.testTag("btn_editor_down"),
          ) {
            showPageActionsSheet = false
            onMoveDown()
          }
        }
        SheetActionRow(
          icon = Icons.Rounded.ContentCopy,
          title = s.tr("Duplicar esta página", "Duplicate this page"),
          subtitle = s.tr("Inserta una copia exacta a continuación", "Insert an exact copy right after"),
          modifier = Modifier.testTag("btn_editor_dup"),
        ) {
          showPageActionsSheet = false
          onDuplicate()
        }
        if (onExtractOcr != null) {
          SheetActionRow(
            icon = Icons.AutoMirrored.Rounded.TextSnippet,
            title = s.tr("Extraer texto de esta página (OCR)", "Extract text from this page (OCR)"),
            subtitle = s.tr("Lee texto digital o escaneado sin conexión", "Reads digital or scanned text offline"),
            modifier = Modifier.testTag("btn_editor_ocr_pagina"),
          ) {
            showPageActionsSheet = false
            onExtractOcr()
          }
        }
        Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        Spacer(modifier = Modifier.height(14.dp))
      }
    }
  }
}

@Composable
private fun FloatingBarAction(
  icon: ImageVector,
  label: String,
  enabled: Boolean,
  tint: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val display = LocalNextScanDisplay.current
  val effectiveTint = if (enabled) tint else tint.copy(alpha = 0.28f)
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier =
      modifier
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 2.dp, vertical = 4.dp)
        .testTag(testTag),
  ) {
    Icon(imageVector = icon, contentDescription = label, tint = effectiveTint, modifier = Modifier.size(display.iconSize))
    AdaptiveSingleLineText(text = label, fontSize = 11.sp, minFontSize = 8.sp, color = effectiveTint)
  }
}
