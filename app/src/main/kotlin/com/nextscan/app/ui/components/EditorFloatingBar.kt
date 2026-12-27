package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.nextScanGlass
import dev.chrisbanes.haze.HazeState

/**
 * Barra contextual flotante única en cristal Mica/Cristal para actuar sobre la hoja seleccionada
 * en el Editor PDF (sin sombras sucias debajo del fondo translúcido).
 */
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
  hazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  val barShape = RoundedCornerShape(50)
  val isFlat = LocalGlassTier.current == GlassTier.FLAT
  Box(
    modifier =
      modifier
        .navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = 14.dp)
        .fillMaxWidth()
        .then(if (isFlat) Modifier.shadow(8.dp, barShape, clip = false) else Modifier)
        .nextScanGlass(shape = barShape, hazeState = hazeState),
  ) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (onOpenDirectStudio != null) {
          FloatingBarAction(
            icon = Icons.Rounded.EditNote,
            label = "Editar",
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
          icon = Icons.Rounded.ArrowUpward,
          label = "Subir",
          enabled = canMoveUp,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_up",
          onClick = onMoveUp,
        )
        FloatingBarAction(
          icon = Icons.Rounded.ArrowDownward,
          label = "Bajar",
          enabled = canMoveDown,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_down",
          onClick = onMoveDown,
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
          icon = Icons.Rounded.ContentCopy,
          label = "Copiar",
          enabled = true,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_dup",
          onClick = onDuplicate,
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
    verticalArrangement = Arrangement.spacedBy(2.dp),
    modifier =
      Modifier
        .clip(RoundedCornerShape(12.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .testTag(testTag),
  ) {
    Icon(imageVector = icon, contentDescription = label, tint = effectiveTint, modifier = Modifier.size(20.dp))
    Text(text = label, fontSize = 10.sp, color = effectiveTint, maxLines = 1)
  }
}
