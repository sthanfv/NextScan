package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr

@Composable
private fun layerTypeMeta(layer: PageComposerLayer): Triple<ImageVector, String, String> =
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
 * Barra lateral compacta de **Capas** (estilo editor profesional):
 * muestra las capas superpuestas de arriba hacia abajo, la **hoja original PDF** fija en la base,
 * y acciones rápidas para seleccionar, ocultar/mostrar, bloquear, reordenar Z, duplicar,
 * reemplazar (imagen/texto) o eliminar cada elemento sin salir de la página.
 */
@Composable
internal fun ComposerLayersSideDrawer(
  visible: Boolean,
  layers: List<PageComposerLayer>,
  selectedLayerId: String?,
  lockedLayerIds: Set<String>,
  hiddenLayerIds: Set<String>,
  detectedLineCount: Int,
  detectedImageCount: Int,
  onSelectLayer: (String) -> Unit,
  onToggleVisibility: (String) -> Unit,
  onToggleLock: (String) -> Unit,
  onBringForward: (String) -> Unit,
  onSendBackward: (String) -> Unit,
  onDuplicate: (String) -> Unit,
  onReplace: (PageComposerLayer) -> Unit,
  onDelete: (String) -> Unit,
  onStartMultiSelect: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(150)) + slideInHorizontally(tween(200)) { it / 2 },
    exit = fadeOut(tween(120)) + slideOutHorizontally(tween(160)) { it / 2 },
    modifier = modifier,
  ) {
    val editableTopDown = layers.filterNot { it is PageComposerLayer.TextBox && it.isErasePatch }.asReversed()
    val glassTier = LocalGlassTier.current
    val backdropHaze = LocalBackdropHazeState.current
    NextScanGlassSurface(
      shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
      hazeState = backdropHaze,
      overrideTier = glassTier,
      visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
      modifier =
        Modifier
          .widthIn(min = 236.dp, max = 286.dp)
          .fillMaxHeight()
          .testTag("panel_lateral_capas"),
    ) {
      Column(modifier = Modifier.fillMaxHeight().padding(horizontal = 8.dp, vertical = 8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
              text = tr("Capas (${editableTopDown.size})", "Layers (${editableTopDown.size})"),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_cerrar_panel_capas"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar capas", "Close layers"), modifier = Modifier.size(18.dp))
          }
        }
        if (editableTopDown.size >= 2) {
          TextButton(
            onClick = {
              onStartMultiSelect()
              onDismiss()
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_capas_ir_multiseleccion"),
          ) {
            Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(tr("Seleccionar varias", "Select multiple"), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        LazyColumn(
          modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          itemsIndexed(editableTopDown, key = { _, l -> l.id }) { idx, layer ->
            val isSelected = layer.id == selectedLayerId
            val isLocked = layer.id in lockedLayerIds
            val isHidden = layer.id in hiddenLayerIds
            val canUp = idx > 0
            val canDown = idx < editableTopDown.lastIndex
            LayerSideRowCard(
              layer = layer,
              isSelected = isSelected,
              isLocked = isLocked,
              isHidden = isHidden,
              canMoveUp = canUp,
              canMoveDown = canDown,
              onSelect = { onSelectLayer(layer.id) },
              onToggleVisibility = { onToggleVisibility(layer.id) },
              onToggleLock = { onToggleLock(layer.id) },
              onMoveUp = { onBringForward(layer.id) },
              onMoveDown = { onSendBackward(layer.id) },
              onDuplicate = { onDuplicate(layer.id) },
              onReplace = { onReplace(layer) },
              onDelete = { onDelete(layer.id) },
            )
          }
          if (editableTopDown.isEmpty()) {
            item(key = "empty_hint") {
              Text(
                text = tr("Aún no agregas capas. Usa la barra inferior o toca un texto o sello.", "No layers yet. Use the bottom bar or tap text or a seal."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
              )
            }
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        // Capa base fija que representa el documento PDF original
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("capa_base_pdf_original"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = tr("Hoja original (PDF)", "Original page (PDF)"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val imgText =
                if (detectedImageCount == 1) tr("1 imagen/sello", "1 image/seal")
                else tr("$detectedImageCount imágenes/sellos", "$detectedImageCount images/seals")
              Text(
                text = tr("$detectedLineCount líneas · $imgText", "$detectedLineCount lines · $imgText"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Icon(
              Icons.Rounded.Lock,
              contentDescription = tr("Base protegida", "Protected base"),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(15.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun LayerSideRowCard(
  layer: PageComposerLayer,
  isSelected: Boolean,
  isLocked: Boolean,
  isHidden: Boolean,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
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
  val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
  Surface(
    shape = RoundedCornerShape(12.dp),
    color =
      if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (isHidden) 0.35f else 0.72f),
    border = BorderStroke(if (isSelected) 1.5.dp else 0.8.dp, borderColor),
    modifier = Modifier.fillMaxWidth().testTag("fila_capa_${layer.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth().clickable { onSelect() }.padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.size(28.dp).background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f), RoundedCornerShape(8.dp)),
        ) {
          Icon(icon, contentDescription = typeLabel, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(16.dp))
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
