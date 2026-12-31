package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.nextScanSpringPress
import com.nextscan.app.ui.theme.tr

/**
 * Única barra inferior limpia del Compositor Visual (`v2.4.2`):
 * conserva los colores, bordes y estética Material 3 actuales de NextScan, reuniendo las
 * herramientas de inserción y formato rápido en una sola tira inferior para despejar la hoja.
 */
@Composable
internal fun PageComposerUnifiedBottomDock(
  selectedTextLayer: PageComposerLayer.TextBox?,
  selectedLayer: PageComposerLayer?,
  canAddBlankPage: Boolean,
  onAddText: () -> Unit,
  onAddImage: () -> Unit,
  onAddSignature: () -> Unit,
  onAddShapeOrStamp: () -> Unit,
  onAddHighlight: () -> Unit,
  onAddBlankPage: () -> Unit,
  onOpenTextBubble: () -> Unit,
  onOpenStylePanel: () -> Unit,
  layerCount: Int = 0,
  multiSelectActive: Boolean = false,
  onToggleMultiSelect: (() -> Unit)? = null,
  layersDrawerOpen: Boolean = false,
  onOpenLayersDrawer: (() -> Unit)? = null,
) {
  val isVectorSelected = selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox
  val dockGlassTier = LocalGlassTier.current
  val backdropHaze = LocalBackdropHazeState.current
  val display = LocalNextScanDisplay.current
  NextScanGlassSurface(
    shape = RoundedCornerShape(22.dp),
    hazeState = backdropHaze,
    overrideTier = dockGlassTier,
    visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
    modifier = Modifier.fillMaxWidth().testTag("dock_unificado_compositor"),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = display.compactHorizontalPadding, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(display.controlSpacing.coerceIn(2.dp, 6.dp)),
    ) {
      DockToolButton(
        icon = Icons.Rounded.Title,
        label = tr("Texto", "Text"),
        highlighted = false,
        onClick = onAddText,
        modifier = Modifier.testTag("btn_composer_add_text"),
      )
      DockToolButton(
        icon = Icons.Rounded.Edit,
        label = tr("Escribir", "Write"),
        highlighted = selectedTextLayer != null,
        onClick = onOpenTextBubble,
        modifier = Modifier.testTag("btn_abrir_burbuja_texto"),
      )
      DockToolButton(
        icon = if (isVectorSelected) Icons.Rounded.Palette else Icons.Rounded.FormatSize,
        label = if (isVectorSelected) tr("Color", "Color") else tr("Estilo", "Style"),
        highlighted = selectedTextLayer != null || isVectorSelected,
        onClick = onOpenStylePanel,
        modifier = Modifier.testTag("btn_abrir_panel_estilo"),
      )
      DockToolButton(
        icon = Icons.Rounded.Category,
        label = tr("Formas", "Shapes"),
        highlighted = false,
        onClick = onAddShapeOrStamp,
        modifier = Modifier.testTag("btn_composer_add_shape"),
      )
      DockToolButton(
        icon = Icons.Rounded.BorderColor,
        label = tr("Resaltar", "Highlight"),
        highlighted = false,
        onClick = onAddHighlight,
        modifier = Modifier.testTag("btn_composer_add_highlight"),
      )
      DockToolButton(
        icon = Icons.Rounded.AddPhotoAlternate,
        label = tr("Imagen", "Image"),
        highlighted = false,
        onClick = onAddImage,
        modifier = Modifier.testTag("btn_composer_add_image"),
      )
      DockToolButton(
        icon = Icons.Rounded.Draw,
        label = tr("Firma", "Sign"),
        highlighted = false,
        onClick = onAddSignature,
        modifier = Modifier.testTag("btn_composer_add_signature"),
      )
      if (onOpenLayersDrawer != null || (layerCount >= 2 && onToggleMultiSelect != null)) {
        val layersLabel = if (layerCount > 0) tr("Capas ($layerCount)", "Layers ($layerCount)") else tr("Capas", "Layers")
        DockToolButton(
          icon = Icons.Rounded.Layers,
          label = layersLabel,
          highlighted = layersDrawerOpen || multiSelectActive,
          onClick = { if (onOpenLayersDrawer != null) onOpenLayersDrawer() else onToggleMultiSelect?.invoke() },
          modifier = Modifier.testTag("btn_composer_multicapa"),
        )
      }
      if (canAddBlankPage) {
        DockToolButton(
          icon = Icons.AutoMirrored.Rounded.NoteAdd,
          label = tr("+ Hoja", "+ Page"),
          highlighted = false,
          onClick = onAddBlankPage,
          modifier = Modifier.testTag("btn_composer_add_page"),
        )
      }
    }
  }
}

@Composable
private fun DockToolButton(
  icon: ImageVector,
  label: String,
  highlighted: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val containerColor =
    if (highlighted) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f)
  val contentColor =
    if (highlighted) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurface
  val display = LocalNextScanDisplay.current
  val interaction = remember { MutableInteractionSource() }
  Surface(
    onClick = onClick,
    interactionSource = interaction,
    shape = RoundedCornerShape(14.dp),
    color = containerColor,
    contentColor = contentColor,
    modifier = modifier.heightIn(min = 48.dp).nextScanSpringPress(interaction),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = if (display.useUltraCompactChrome) 6.dp else 8.dp, vertical = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Icon(icon, contentDescription = label, modifier = Modifier.size(display.iconSize))
      AdaptiveSingleLineText(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
      )
    }
  }
}
