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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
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
  var showPageActionsSheet by remember { mutableStateOf(false) }
  val barShape = RoundedCornerShape(50)
  val isFlat = LocalGlassTier.current == GlassTier.FLAT
  Box(
    modifier =
      modifier
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 12.dp)
        .fillMaxWidth()
        .then(if (isFlat) Modifier.shadow(8.dp, barShape, clip = false) else Modifier)
        .nextScanGlass(shape = barShape, hazeState = hazeState),
  ) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (onOpenDirectStudio != null) {
          FloatingBarAction(
            icon = Icons.Rounded.EditNote,
            label = "Editar hoja",
            enabled = true,
            tint = MaterialTheme.colorScheme.primary,
            testTag = "btn_editor_direct_studio",
            onClick = onOpenDirectStudio,
          )
        }
        FloatingBarAction(
          icon = Icons.Rounded.Visibility,
          label = "Ver",
          enabled = true,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_view",
          onClick = onOpenViewer,
        )
        FloatingBarAction(
          icon = Icons.AutoMirrored.Rounded.RotateRight,
          label = "Rotar",
          enabled = true,
          tint = MaterialTheme.colorScheme.primary,
          testTag = "btn_editor_rotate",
          onClick = onRotate,
        )
        FloatingBarAction(
          icon = Icons.Rounded.SwapVert,
          label = "Página",
          enabled = true,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_pagina_orden",
          onClick = { showPageActionsSheet = true },
        )
        FloatingBarAction(
          icon = Icons.Rounded.DeleteOutline,
          label = "Borrar",
          enabled = canDelete,
          tint = MaterialTheme.colorScheme.error,
          testTag = "btn_editor_del",
          onClick = onDelete,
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
        Text("Acciones de la página", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (canMoveUp) {
          SheetActionRow(
            icon = Icons.Rounded.ArrowUpward,
            title = "Mover página hacia arriba",
            subtitle = "Adelanta esta hoja una posición en el documento",
            modifier = Modifier.testTag("btn_editor_up"),
          ) {
            showPageActionsSheet = false
            onMoveUp()
          }
        }
        if (canMoveDown) {
          SheetActionRow(
            icon = Icons.Rounded.ArrowDownward,
            title = "Mover página hacia abajo",
            subtitle = "Desplaza esta hoja una posición hacia atrás",
            modifier = Modifier.testTag("btn_editor_down"),
          ) {
            showPageActionsSheet = false
            onMoveDown()
          }
        }
        SheetActionRow(
          icon = Icons.Rounded.ContentCopy,
          title = "Duplicar esta página",
          subtitle = "Inserta una copia exacta a continuación",
          modifier = Modifier.testTag("btn_editor_dup"),
        ) {
          showPageActionsSheet = false
          onDuplicate()
        }
        if (onExtractOcr != null) {
          SheetActionRow(
            icon = Icons.AutoMirrored.Rounded.TextSnippet,
            title = "Extraer texto de esta página (OCR)",
            subtitle = "Lee texto digital o escaneado en español sin conexión",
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
) {
  val effectiveTint = if (enabled) tint else tint.copy(alpha = 0.28f)
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier =
      Modifier
        .sizeIn(minWidth = 52.dp, minHeight = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .testTag(testTag),
  ) {
    Icon(imageVector = icon, contentDescription = label, tint = effectiveTint, modifier = Modifier.size(20.dp))
    Text(text = label, fontSize = 11.sp, color = effectiveTint, maxLines = 1)
  }
}
