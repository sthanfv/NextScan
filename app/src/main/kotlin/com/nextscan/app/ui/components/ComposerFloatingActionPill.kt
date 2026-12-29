package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Segment
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.PageComposerLayer
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * **Cápsula Flotante Contextual Inteligente de NextScan**:
 * - Se oculta automáticamente mientras el usuario arrastra o redimensiona la capa.
 * - Reaparece suavemente tras `180 ms` de reposo anclada donde haya espacio libre (encima, debajo
 *   o dentro del margen visible), sin salirse jamás de la pantalla.
 * - Expone acciones directas junto al bloque (`Editar`, `Estilo`, `Alcance Párrafo/Renglón/Hoja`,
 *   `Duplicar`, `Eliminar` y `⋯` con Bloquear/Capas/Guías).
 */
@Composable
internal fun ComposerFloatingActionPill(
  selectedLayer: PageComposerLayer,
  isInteracting: Boolean,
  isLocked: Boolean,
  hasDetectedText: Boolean,
  selectionMode: PageSelectionMode,
  canBringForward: Boolean,
  canSendBackward: Boolean,
  targetLeftPx: Float,
  targetTopPx: Float,
  targetWidthPx: Float,
  targetHeightPx: Float,
  containerWidthPx: Float,
  containerHeightPx: Float,
  onEditText: () -> Unit,
  onOpenStyle: () -> Unit,
  onSelectMode: (PageSelectionMode) -> Unit,
  onSelectAllPageText: () -> Unit,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit,
  onToggleLock: () -> Unit,
  onBringForward: () -> Unit,
  onSendBackward: () -> Unit,
) {
  var pillVisible by remember(selectedLayer.id) { mutableStateOf(!isInteracting) }
  var showScopeMenu by remember(selectedLayer.id) { mutableStateOf(false) }
  var showMoreMenu by remember(selectedLayer.id) { mutableStateOf(false) }

  LaunchedEffect(isInteracting, selectedLayer.id) {
    if (isInteracting) {
      pillVisible = false
      showScopeMenu = false
      showMoreMenu = false
    } else {
      delay(180L)
      pillVisible = true
    }
  }

  val density = LocalDensity.current
  val isText = selectedLayer is PageComposerLayer.TextBox
  val isVector = selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox
  val showScopeBtn = isText && hasDetectedText
  val btnCount =
    (if (isText) 1 else 0) +
      (if (isText || isVector) 1 else 0) +
      (if (showScopeBtn) 1 else 0) +
      3 // Duplicar + Eliminar + Más
  val estPillW = with(density) { (btnCount * 40 + 16).dp.toPx() }
  val pillH = with(density) { 44.dp.toPx() }
  val gap = with(density) { 12.dp.toPx() }
  val edgeMargin = with(density) { 8.dp.toPx() }

  val spaceAbove = targetTopPx - edgeMargin
  val spaceBelow = containerHeightPx - (targetTopPx + targetHeightPx) - edgeMargin
  val pillY =
    when {
      spaceAbove >= pillH + gap -> targetTopPx - pillH - gap
      spaceBelow >= pillH + gap -> targetTopPx + targetHeightPx + gap
      else -> (targetTopPx + gap).coerceIn(edgeMargin, (containerHeightPx - pillH - edgeMargin).coerceAtLeast(edgeMargin))
    }
  val centerX = targetLeftPx + targetWidthPx * 0.5f
  val pillX = (centerX - estPillW * 0.5f).coerceIn(edgeMargin, (containerWidthPx - estPillW - edgeMargin).coerceAtLeast(edgeMargin))

  Box(
    modifier =
      Modifier
        .zIndex(1002f)
        .offset { IntOffset(pillX.roundToInt(), pillY.roundToInt()) },
  ) {
    AnimatedVisibility(
      visible = pillVisible,
      enter = fadeIn() + scaleIn(initialScale = 0.92f),
      exit = fadeOut() + scaleOut(targetScale = 0.92f),
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF16181F),
        contentColor = Color(0xFFF3F5FA),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier.testTag("capsula_flotante_capa"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          if (isText) {
            IconButton(
              onClick = onEditText,
              modifier = Modifier.size(38.dp).testTag("btn_pill_editar"),
            ) {
              Icon(Icons.Rounded.Edit, contentDescription = "Editar texto", modifier = Modifier.size(19.dp))
            }
          }
          if (isText || isVector) {
            IconButton(
              onClick = onOpenStyle,
              modifier = Modifier.size(38.dp).testTag("btn_pill_estilo"),
            ) {
              Icon(
                if (isText) Icons.Rounded.FormatSize else Icons.Rounded.Palette,
                contentDescription = "Estilo",
                modifier = Modifier.size(19.dp),
              )
            }
          }
          if (showScopeBtn) {
            Box {
              IconButton(
                onClick = { showScopeMenu = true },
                modifier = Modifier.size(38.dp).testTag("btn_pill_alcance"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.Segment, contentDescription = "Alcance de selección", modifier = Modifier.size(19.dp))
              }
              DropdownMenu(expanded = showScopeMenu, onDismissRequest = { showScopeMenu = false }) {
                DropdownMenuItem(
                  text = {
                    Column {
                      Text("Editar párrafos", fontWeight = FontWeight.SemiBold)
                      Text("Toca un párrafo para moverlo o borrarlo", style = MaterialTheme.typography.labelSmall)
                    }
                  },
                  leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Segment, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  trailingIcon = { if (selectionMode == PageSelectionMode.PARAGRAPHS) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) },
                  onClick = { showScopeMenu = false; onSelectMode(PageSelectionMode.PARAGRAPHS) },
                )
                DropdownMenuItem(
                  text = {
                    Column {
                      Text("Editar renglones", fontWeight = FontWeight.SemiBold)
                      Text("Toca una línea suelta para precisión", style = MaterialTheme.typography.labelSmall)
                    }
                  },
                  leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ShortText, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  trailingIcon = { if (selectionMode == PageSelectionMode.LINES) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) },
                  onClick = { showScopeMenu = false; onSelectMode(PageSelectionMode.LINES) },
                )
                HorizontalDivider()
                DropdownMenuItem(
                  text = {
                    Column {
                      Text("Seleccionar toda la hoja", fontWeight = FontWeight.SemiBold)
                      Text("Mueve o cambia estilo de todo el texto", style = MaterialTheme.typography.labelSmall)
                    }
                  },
                  leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  onClick = { showScopeMenu = false; onSelectAllPageText() },
                )
              }
            }
          }
          IconButton(
            onClick = onDuplicate,
            modifier = Modifier.size(38.dp).testTag("btn_pill_duplicar"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicar", modifier = Modifier.size(18.dp))
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.size(38.dp).testTag("btn_pill_eliminar"),
          ) {
            Icon(
              Icons.Rounded.DeleteOutline,
              contentDescription = "Eliminar elemento",
              tint = Color(0xFFFF6B6B),
              modifier = Modifier.size(20.dp),
            )
          }
          Box {
            IconButton(
              onClick = { showMoreMenu = true },
              modifier = Modifier.size(38.dp).testTag("btn_pill_mas"),
            ) {
              Icon(Icons.Rounded.MoreHoriz, contentDescription = "Más opciones", modifier = Modifier.size(19.dp))
            }
            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
              DropdownMenuItem(
                text = { Text(if (isLocked) "Desbloquear posición" else "Bloquear posición") },
                leadingIcon = {
                  Icon(if (isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = { showMoreMenu = false; onToggleLock() },
                modifier = Modifier.testTag("menu_pill_bloquear"),
              )
              if (canBringForward) {
                DropdownMenuItem(
                  text = { Text("Traer al frente") },
                  leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  onClick = { showMoreMenu = false; onBringForward() },
                )
              }
              if (canSendBackward) {
                DropdownMenuItem(
                  text = { Text("Enviar atrás") },
                  leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  onClick = { showMoreMenu = false; onSendBackward() },
                )
              }
              if (hasDetectedText) {
                val hidden = selectionMode == PageSelectionMode.HIDDEN
                DropdownMenuItem(
                  text = { Text(if (hidden) "Mostrar guías de texto" else "Ocultar guías de texto") },
                  leadingIcon = {
                    Icon(if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                  },
                  onClick = {
                    showMoreMenu = false
                    onSelectMode(if (hidden) PageSelectionMode.PARAGRAPHS else PageSelectionMode.HIDDEN)
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}
