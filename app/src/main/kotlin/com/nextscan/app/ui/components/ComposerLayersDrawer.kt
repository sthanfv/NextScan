package com.nextscan.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.MotionPerformanceTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier
import com.nextscan.app.ui.theme.tr

/**
 * Barra lateral compacta de **Capas** con cristal translúcido y arrastre vertical directo:
 * muestra las capas superpuestas de arriba hacia abajo, tirador `DragHandle` (>= 48 dp) para
 * reordenar Z con el dedo en tiempo real, botones accesibles subir/bajar y hoja original PDF fija.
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
  onBeginDragReorder: () -> Unit = {},
  onDragReorderStep: (fromTopDown: Int, toTopDown: Int) -> Unit = { _, _ -> },
  onEndDragReorder: () -> Unit = {},
  motionTier: MotionPerformanceTier = rememberMotionPerformanceTier(),
) {
  BackHandler(enabled = visible, onBack = onDismiss)
  AnimatedVisibility(
    visible = visible,
    enter = NextScanMotion.sideDrawerSpringEnter(performanceTier = motionTier),
    exit = NextScanMotion.sideDrawerSpringExit(performanceTier = motionTier),
    modifier = modifier,
  ) {
    val editableTopDown = layers.filterNot { it is PageComposerLayer.TextBox && it.isErasePatch }.asReversed()
    val latestTopDown by rememberUpdatedState(editableTopDown)
    val latestBeginDrag by rememberUpdatedState(onBeginDragReorder)
    val latestStepDrag by rememberUpdatedState(onDragReorderStep)
    val latestEndDrag by rememberUpdatedState(onEndDragReorder)
    var draggingLayerId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val rowHeights = remember { mutableMapOf<String, Float>() }
    val defaultStepPx = with(LocalDensity.current) { 64.dp.toPx() }
    val glassTier = LocalGlassTier.current
    val backdropHaze = LocalBackdropHazeState.current
    NextScanGlassSurface(
      shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
      hazeState = backdropHaze,
      overrideTier = glassTier,
      visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
      modifier = Modifier.widthIn(min = 248.dp, max = 296.dp).fillMaxHeight().testTag("panel_lateral_capas"),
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
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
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
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        LazyColumn(
          modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          itemsIndexed(editableTopDown, key = { _, l -> l.id }) { idx, layer ->
            val isDragging = draggingLayerId == layer.id
            val isLocked = layer.id in lockedLayerIds
            val dragModifier =
              Modifier.pointerInput(layer.id, isLocked) {
                detectVerticalDragGestures(
                  onDragStart = {
                    onSelectLayer(layer.id)
                    if (!isLocked) {
                      draggingLayerId = layer.id
                      dragOffsetY = 0f
                      latestBeginDrag()
                    }
                  },
                  onVerticalDrag = { change, dragAmount ->
                    if (draggingLayerId != layer.id) return@detectVerticalDragGestures
                    change.consume()
                    dragOffsetY += dragAmount
                    val curIdx = latestTopDown.indexOfFirst { it.id == layer.id }
                    if (curIdx < 0) return@detectVerticalDragGestures
                    val stepPx = (rowHeights[layer.id] ?: defaultStepPx).coerceAtLeast(defaultStepPx * 0.6f)
                    if (dragOffsetY > stepPx * 0.55f && curIdx < latestTopDown.lastIndex) {
                      latestStepDrag(curIdx, curIdx + 1)
                      dragOffsetY -= stepPx
                    } else if (dragOffsetY < -stepPx * 0.55f && curIdx > 0) {
                      latestStepDrag(curIdx, curIdx - 1)
                      dragOffsetY += stepPx
                    }
                  },
                  onDragEnd = {
                    if (draggingLayerId == layer.id) {
                      draggingLayerId = null
                      dragOffsetY = 0f
                      latestEndDrag()
                    }
                  },
                  onDragCancel = {
                    if (draggingLayerId == layer.id) {
                      draggingLayerId = null
                      dragOffsetY = 0f
                      latestEndDrag()
                    }
                  },
                )
              }
            LayerSideRowCard(
              layer = layer,
              isSelected = layer.id == selectedLayerId,
              isLocked = isLocked,
              isHidden = layer.id in hiddenLayerIds,
              isDragging = isDragging,
              dragOffsetY = if (isDragging) dragOffsetY else 0f,
              canMoveUp = idx > 0,
              canMoveDown = idx < editableTopDown.lastIndex,
              dragHandleModifier = dragModifier,
              onRowHeightMeasured = { h -> if (h > 0) rowHeights[layer.id] = h.toFloat() },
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
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.42f),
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
