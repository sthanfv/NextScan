package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.ComposerFloatingActions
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
 * Barra inferior unificada estilo Canva del Compositor Visual:
 * - Sin selección muestra las herramientas de inserción limpias sin botones pre-resaltados.
 * - Al tocar un elemento coloca primero sus controles contextuales (`Editar`, `Estilo`, `Posición`,
 *   `Cambiar`, `Duplicar`, `Borrar`, `Listo`) separados por un divisor del resto de herramientas.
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
  floatingActions: ComposerFloatingActions? = null,
  onClearSelection: (() -> Unit)? = null,
  onReplaceSelected: (() -> Unit)? = null,
) {
  val activeSelection = selectedLayer?.takeUnless { it is PageComposerLayer.TextBox && it.isErasePatch }
  val dockGlassTier = LocalGlassTier.current
  val backdropHaze = LocalBackdropHazeState.current
  val display = LocalNextScanDisplay.current
  val spacing = display.controlSpacing.coerceIn(2.dp, 6.dp)
  NextScanGlassSurface(
    shape = RoundedCornerShape(22.dp),
    hazeState = backdropHaze,
    overrideTier = dockGlassTier,
    visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
    modifier = Modifier.fillMaxWidth().testTag("dock_unificado_compositor"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = display.compactHorizontalPadding, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
      if (activeSelection != null && floatingActions != null && onClearSelection != null) {
        ContextualSelectedDockGroup(
          layer = activeSelection,
          onEditText = onOpenTextBubble,
          onOpenStyle = onOpenStylePanel,
          onOpenPosition = floatingActions.onOpenPosition,
          onReplace = onReplaceSelected,
          onDuplicate = floatingActions.onDuplicate,
          onDelete = floatingActions.onDelete,
          onDone = onClearSelection,
          spacing = spacing,
        )
        Box(
          modifier =
            Modifier
              .padding(horizontal = 3.dp)
              .width(1.dp)
              .height(28.dp)
              .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        )
      }

      DockToolButton(Icons.Rounded.Title, tr("Texto", "Text"), false, onAddText, Modifier.testTag("btn_composer_add_text"))
      if (activeSelection !is PageComposerLayer.TextBox) {
        DockToolButton(Icons.Rounded.Edit, tr("Escribir", "Write"), false, onOpenTextBubble, Modifier.testTag("btn_abrir_burbuja_texto"))
      }
      val showStyleTool =
        activeSelection == null ||
          activeSelection is PageComposerLayer.ImageBox ||
          activeSelection is PageComposerLayer.SignatureBox ||
          activeSelection is PageComposerLayer.HighlightBox
      if (showStyleTool) {
        DockToolButton(Icons.Rounded.FormatSize, tr("Estilo", "Style"), false, onOpenStylePanel, Modifier.testTag("btn_abrir_panel_estilo"))
      }
      DockToolButton(Icons.Rounded.Category, tr("Formas", "Shapes"), false, onAddShapeOrStamp, Modifier.testTag("btn_composer_add_shape"))
      DockToolButton(Icons.Rounded.BorderColor, tr("Resaltar", "Highlight"), false, onAddHighlight, Modifier.testTag("btn_composer_add_highlight"))
      DockToolButton(Icons.Rounded.AddPhotoAlternate, tr("Imagen", "Image"), false, onAddImage, Modifier.testTag("btn_composer_add_image"))
      DockToolButton(Icons.Rounded.Draw, tr("Firma", "Sign"), false, onAddSignature, Modifier.testTag("btn_composer_add_signature"))
      val hasLayerContext = layerCount > 0 || layersDrawerOpen || multiSelectActive
      val showLayersButton = (onOpenLayersDrawer != null && hasLayerContext) || (layerCount >= 2 && onToggleMultiSelect != null)
      if (showLayersButton) {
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
        DockToolButton(Icons.AutoMirrored.Rounded.NoteAdd, tr("+ Hoja", "+ Page"), false, onAddBlankPage, Modifier.testTag("btn_composer_add_page"))
      }
    }
  }
  // Conserva la firma esperada por llamadores que aún pasan selectedTextLayer
  if (selectedTextLayer != null && activeSelection == null) Unit
}

@Composable
private fun ContextualSelectedDockGroup(
  layer: PageComposerLayer,
  onEditText: () -> Unit,
  onOpenStyle: () -> Unit,
  onOpenPosition: (() -> Unit)?,
  onReplace: (() -> Unit)?,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit,
  onDone: () -> Unit,
  spacing: androidx.compose.ui.unit.Dp,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing),
    modifier = Modifier.testTag("grupo_contextual_seleccion_dock"),
  ) {
    when (layer) {
      is PageComposerLayer.TextBox -> {
        DockToolButton(Icons.Rounded.Edit, tr("Editar", "Edit"), true, onEditText, Modifier.testTag("btn_abrir_burbuja_texto"))
        DockToolButton(Icons.Rounded.FormatSize, tr("Estilo", "Style"), false, onOpenStyle, Modifier.testTag("btn_abrir_panel_estilo"))
        if (onOpenPosition != null) {
          DockToolButton(Icons.Rounded.Tune, tr("Posición", "Position"), false, onOpenPosition, Modifier.testTag("btn_dock_ctx_posicion"))
        }
      }
      is PageComposerLayer.ShapeBox, is PageComposerLayer.StampBox -> {
        DockToolButton(Icons.Rounded.Palette, tr("Color", "Color"), true, onOpenStyle, Modifier.testTag("btn_abrir_panel_estilo"))
        if (onOpenPosition != null) {
          DockToolButton(Icons.Rounded.Tune, tr("Posición", "Position"), false, onOpenPosition, Modifier.testTag("btn_dock_ctx_posicion"))
        }
      }
      is PageComposerLayer.ImageBox, is PageComposerLayer.SignatureBox -> {
        if (onOpenPosition != null) {
          DockToolButton(Icons.Rounded.Tune, tr("Ajustar", "Adjust"), true, onOpenPosition, Modifier.testTag("btn_dock_ctx_posicion"))
        }
        if (onReplace != null) {
          DockToolButton(Icons.Rounded.PhotoLibrary, tr("Cambiar", "Replace"), false, onReplace, Modifier.testTag("btn_dock_ctx_reemplazar"))
        }
      }
      is PageComposerLayer.HighlightBox -> {
        if (onOpenPosition != null) {
          DockToolButton(Icons.Rounded.Palette, tr("Color", "Color"), true, onOpenPosition, Modifier.testTag("btn_dock_ctx_posicion"))
        }
      }
    }
    DockToolButton(Icons.Rounded.ContentCopy, tr("Duplicar", "Duplicate"), false, onDuplicate, Modifier.testTag("btn_dock_ctx_duplicar"))
    DockToolButton(
      icon = Icons.Rounded.DeleteOutline,
      label = tr("Borrar", "Delete"),
      highlighted = false,
      onClick = onDelete,
      modifier = Modifier.testTag("btn_dock_ctx_borrar"),
      tintOverride = MaterialTheme.colorScheme.error,
    )
    DockToolButton(Icons.Rounded.Check, tr("Listo", "Done"), false, onDone, Modifier.testTag("btn_dock_ctx_listo"))
  }
}

@Composable
private fun DockToolButton(
  icon: ImageVector,
  label: String,
  highlighted: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  tintOverride: Color? = null,
) {
  val containerColor =
    if (highlighted) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f)
  val contentColor =
    tintOverride
      ?: if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer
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
