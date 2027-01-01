package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.tr

/** Devuelve icono, etiqueta y vista previa resumida para una capa editable en el panel Capas. */
@Composable
internal fun layerTypeMeta(layer: PageComposerLayer): Triple<ImageVector, String, String> =
  when (layer) {
    is PageComposerLayer.TextBox ->
      Triple(Icons.Rounded.Title, tr("Texto", "Text"), layer.text.replace('\n', ' ').trim().take(26).ifBlank { tr("(vacío)", "(empty)") })
    is PageComposerLayer.ImageBox ->
      Triple(Icons.Rounded.Image, tr("Imagen", "Image"), "${toClockDegrees360(layer.rotationDeg)}°")
    is PageComposerLayer.SignatureBox ->
      Triple(Icons.Rounded.Draw, tr("Firma", "Signature"), layer.dateLabel.orEmpty().ifBlank { "${toClockDegrees360(layer.rotationDeg)}°" })
    is PageComposerLayer.HighlightBox ->
      Triple(Icons.Rounded.BorderColor, tr("Resaltado", "Highlight"), "${(layer.alpha * 100).toInt()} %")
    is PageComposerLayer.ShapeBox ->
      Triple(Icons.Rounded.Category, tr("Forma", "Shape"), tr(layer.kind.labelEs, layer.kind.labelEn))
    is PageComposerLayer.StampBox ->
      Triple(Icons.Rounded.Verified, tr("Sello", "Seal"), layer.label.take(22))
  }

/**
 * Fila individual de una capa dentro del panel lateral de Capas con tirador táctil `DragHandle`
 * (`>= 48 dp`) para arrastre vertical directo y botones accesibles de orden Z, bloqueo y borrado.
 */
@Composable
internal fun LayerSideRowCard(
  layer: PageComposerLayer,
  isSelected: Boolean,
  isLocked: Boolean,
  isHidden: Boolean,
  isDragging: Boolean,
  dragOffsetY: Float,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  dragHandleModifier: Modifier,
  onRowHeightMeasured: (Int) -> Unit,
  onSelect: () -> Unit,
  onToggleVisibility: () -> Unit,
  onToggleLock: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onDuplicate: () -> Unit,
  onReplace: () -> Unit,
  onDelete: () -> Unit,
) {
  val (icon, typeLabel, preview) = layerTypeMeta(layer)
  val dragDesc = tr("Arrastrar para reordenar capa $typeLabel", "Drag to reorder $typeLabel layer")
  val borderColor =
    if (isDragging || isSelected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
  Surface(
    shape = RoundedCornerShape(12.dp),
    color =
      if (isSelected || isDragging) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.44f)
      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (isHidden) 0.24f else 0.46f),
    border = BorderStroke(if (isSelected || isDragging) 1.5.dp else 0.8.dp, borderColor),
    modifier =
      Modifier
        .fillMaxWidth()
        .zIndex(if (isDragging) 10f else 0f)
        .graphicsLayer {
          translationY = dragOffsetY
          scaleX = if (isDragging) 1.02f else 1f
          scaleY = if (isDragging) 1.02f else 1f
        }
        .onSizeChanged { onRowHeightMeasured(it.height) }
        .testTag("fila_capa_${layer.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .semantics(mergeDescendants = true) { contentDescription = dragDesc }
              .testTag("tirador_arrastre_capa_${layer.id}")
              .then(dragHandleModifier),
        ) {
          Icon(
            imageVector = Icons.Rounded.DragHandle,
            contentDescription = null,
            tint =
              if (isLocked) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
        Row(
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable { onSelect() },
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(26.dp).background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f), RoundedCornerShape(8.dp)),
          ) {
            Icon(icon, contentDescription = typeLabel, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(15.dp))
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(typeLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              text = preview,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        IconButton(
          onClick = onToggleVisibility,
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_capa_vis_${layer.id}"),
        ) {
          Icon(
            imageVector = if (isHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            contentDescription = if (isHidden) tr("Mostrar capa", "Show layer") else tr("Ocultar capa", "Hide layer"),
            modifier = Modifier.size(17.dp),
          )
        }
      }
      if (isSelected) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(enabled = canMoveUp, onClick = onMoveUp, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_capa_subir")) {
            Icon(Icons.Rounded.ArrowUpward, contentDescription = tr("Traer al frente", "Bring forward"), modifier = Modifier.size(16.dp))
          }
          IconButton(enabled = canMoveDown, onClick = onMoveDown, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_capa_bajar")) {
            Icon(Icons.Rounded.ArrowDownward, contentDescription = tr("Enviar atrás", "Send backward"), modifier = Modifier.size(16.dp))
          }
          IconButton(onClick = onToggleLock, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_capa_lock")) {
            Icon(
              imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
              contentDescription = if (isLocked) tr("Desbloquear", "Unlock") else tr("Bloquear", "Lock"),
              modifier = Modifier.size(16.dp),
            )
          }
          IconButton(onClick = onDuplicate, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_capa_duplicar")) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Duplicar capa", "Duplicate layer"), modifier = Modifier.size(16.dp))
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (layer is PageComposerLayer.ImageBox || layer is PageComposerLayer.TextBox || layer is PageComposerLayer.SignatureBox) {
            TextButton(onClick = onReplace, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_capa_reemplazar")) {
              Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
              Spacer(modifier = Modifier.width(3.dp))
              Text(tr("Reemplazar", "Replace"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
          TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_capa_eliminar")) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(tr("Borrar", "Delete"), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}
