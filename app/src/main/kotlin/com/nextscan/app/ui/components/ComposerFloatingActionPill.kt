package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr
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
  onStartMultiSelect: (() -> Unit)? = null,
  onOpenPosition: (() -> Unit)? = null,
  preferBelow: Boolean = false,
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
      (if (onOpenPosition != null) 1 else 0) +
      3 // Duplicar + Eliminar + Más
  val edgeMargin = with(density) { 8.dp.toPx() }
  val maxPillW = (containerWidthPx - edgeMargin * 2f).coerceAtLeast(1f)
  val estPillW = with(density) { (btnCount * 48 + (btnCount - 1) * 2 + 12).dp.toPx() }.coerceAtMost(maxPillW)
  val pillH = with(density) { 52.dp.toPx() }
  val gap = with(density) { 12.dp.toPx() }

  val placement =
    computeFloatingPillPlacement(
      targetLeftPx = targetLeftPx,
      targetTopPx = targetTopPx,
      targetWidthPx = targetWidthPx,
      targetHeightPx = targetHeightPx,
      pillWidthPx = estPillW,
      pillHeightPx = pillH,
      containerWidthPx = containerWidthPx,
      containerHeightPx = containerHeightPx,
      gapPx = gap,
      edgeMarginPx = edgeMargin,
      preferBelow = preferBelow,
    )
  val pillX = placement.xPx
  val pillY = placement.yPx

  Box(
    modifier =
      Modifier
        .zIndex(1002f)
        .offset { IntOffset(pillX.roundToInt(), pillY.roundToInt()) },
  ) {
    val pillGlassTier = LocalGlassTier.current
    val backdropHaze = LocalBackdropHazeState.current
    AnimatedVisibility(
      visible = pillVisible,
      enter = fadeIn() + scaleIn(initialScale = 0.90f, animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)),
      exit = fadeOut() + scaleOut(targetScale = 0.92f),
    ) {
      NextScanGlassSurface(
        shape = RoundedCornerShape(24.dp),
        hazeState = backdropHaze,
        overrideTier = if (pillGlassTier == GlassTier.FLAT) GlassTier.FLAT else pillGlassTier,
        forceDark = true,
        visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
        modifier = Modifier.testTag("capsula_flotante_capa"),
      ) {
        CompositionLocalProvider(LocalContentColor provides Color(0xFFF3F5FA)) {
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          if (isText) {
            IconButton(
              onClick = onEditText,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pill_editar"),
            ) {
              Icon(Icons.Rounded.Edit, contentDescription = tr("Editar texto", "Edit text"), modifier = Modifier.size(19.dp))
            }
          }
          if (isText || isVector) {
            IconButton(
              onClick = onOpenStyle,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pill_estilo"),
            ) {
              Icon(
                if (isText) Icons.Rounded.FormatSize else Icons.Rounded.Palette,
                contentDescription = tr("Estilo", "Style"),
                modifier = Modifier.size(19.dp),
              )
            }
          }
          if (showScopeBtn) {
            Box {
              IconButton(
                onClick = { showScopeMenu = true },
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pill_alcance"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.Segment, contentDescription = tr("Alcance de selección", "Selection scope"), modifier = Modifier.size(19.dp))
              }
              DropdownMenu(expanded = showScopeMenu, onDismissRequest = { showScopeMenu = false }) {
                DropdownMenuItem(
                  text = {
                    Column {
                      Text(tr("Editar párrafos", "Edit paragraphs"), fontWeight = FontWeight.SemiBold)
                      Text(tr("Toca un párrafo para moverlo o borrarlo", "Tap a paragraph to move or delete it"), style = MaterialTheme.typography.labelSmall)
                    }
                  },
                  leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Segment, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  trailingIcon = { if (selectionMode == PageSelectionMode.PARAGRAPHS) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) },
                  onClick = {
                    showScopeMenu = false
                    onSelectMode(PageSelectionMode.PARAGRAPHS)
                  },
                )
                DropdownMenuItem(
                  text = { Text(tr("Editar renglones", "Edit lines"), fontWeight = FontWeight.SemiBold) },
                  leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ShortText, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  trailingIcon = { if (selectionMode == PageSelectionMode.LINES) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) },
                  onClick = {
                    showScopeMenu = false
                    onSelectMode(PageSelectionMode.LINES)
                  },
                )
                DropdownMenuItem(
                  text = { Text(tr("Seleccionar sección", "Select section"), fontWeight = FontWeight.SemiBold) },
                  leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  trailingIcon = { if (selectionMode == PageSelectionMode.RANGE) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) },
                  onClick = {
                    showScopeMenu = false
                    onSelectMode(PageSelectionMode.RANGE)
                  },
                )
                HorizontalDivider()
                DropdownMenuItem(
                  text = { Text(tr("Seleccionar toda la hoja", "Select entire page"), fontWeight = FontWeight.SemiBold) },
                  leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  onClick = {
                    showScopeMenu = false
                    onSelectAllPageText()
                  },
                )
              }
            }
          }
          if (onOpenPosition != null) {
            IconButton(
              onClick = onOpenPosition,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pill_posicion"),
            ) {
              Icon(Icons.Rounded.Tune, contentDescription = tr("Posición y ajuste fino", "Position & fine tuning"), modifier = Modifier.size(19.dp))
            }
          }
          IconButton(
            onClick = onDuplicate,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pill_duplicar"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Duplicar", "Duplicate"), modifier = Modifier.size(18.dp))
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pill_eliminar"),
          ) {
            Icon(
              Icons.Rounded.DeleteOutline,
              contentDescription = tr("Eliminar elemento", "Delete item"),
              tint = Color(0xFFFF6B6B),
              modifier = Modifier.size(20.dp),
            )
          }
          Box {
            IconButton(
              onClick = { showMoreMenu = true },
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_pill_mas"),
            ) {
              Icon(Icons.Rounded.MoreHoriz, contentDescription = tr("Más opciones", "More options"), modifier = Modifier.size(19.dp))
            }
            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
              DropdownMenuItem(
                text = { Text(if (isLocked) tr("Desbloquear posición", "Unlock position") else tr("Bloquear posición", "Lock position")) },
                leadingIcon = {
                  Icon(if (isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = {
                  showMoreMenu = false
                  onToggleLock()
                },
                modifier = Modifier.testTag("menu_pill_bloquear"),
              )
              if (canBringForward) {
                DropdownMenuItem(
                  text = { Text(tr("Traer al frente", "Bring forward")) },
                  leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  onClick = {
                    showMoreMenu = false
                    onBringForward()
                  },
                )
              }
              if (canSendBackward) {
                DropdownMenuItem(
                  text = { Text(tr("Enviar atrás", "Send backward")) },
                  leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  onClick = {
                    showMoreMenu = false
                    onSendBackward()
                  },
                )
              }
              if (onStartMultiSelect != null) {
                DropdownMenuItem(
                  text = { Text(tr("Seleccionar varias capas", "Select multiple layers")) },
                  leadingIcon = { Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp)) },
                  onClick = {
                    showMoreMenu = false
                    onStartMultiSelect()
                  },
                  modifier = Modifier.testTag("menu_pill_multicapa"),
                )
              }
              if (hasDetectedText) {
                val hidden = selectionMode == PageSelectionMode.HIDDEN
                DropdownMenuItem(
                  text = { Text(if (hidden) tr("Mostrar guías de texto", "Show text guides") else tr("Ocultar guías de texto", "Hide text guides")) },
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
}

/** Posición calculada en píxeles para la cápsula flotante contextual. */
internal data class FloatingPillPlacement(val xPx: Float, val yPx: Float)

/**
 * Calcula dónde anclar la cápsula flotante sin tapar el membrete superior ni salirse del lienzo:
 * prioriza arriba si hay espacio, luego abajo, y si la capa ocupa casi toda la hoja se fija al pie.
 */
internal fun computeFloatingPillPlacement(
  targetLeftPx: Float,
  targetTopPx: Float,
  targetWidthPx: Float,
  targetHeightPx: Float,
  pillWidthPx: Float,
  pillHeightPx: Float,
  containerWidthPx: Float,
  containerHeightPx: Float,
  gapPx: Float,
  edgeMarginPx: Float,
  preferBelow: Boolean = false,
): FloatingPillPlacement {
  val spaceAbove = targetTopPx - edgeMarginPx
  val spaceBelow = containerHeightPx - (targetTopPx + targetHeightPx) - edgeMarginPx
  val pillY =
    when {
      preferBelow && spaceBelow >= pillHeightPx + gapPx -> targetTopPx + targetHeightPx + gapPx
      !preferBelow && spaceAbove >= pillHeightPx + gapPx -> targetTopPx - pillHeightPx - gapPx
      spaceBelow >= pillHeightPx + gapPx -> targetTopPx + targetHeightPx + gapPx
      spaceAbove >= pillHeightPx + gapPx -> targetTopPx - pillHeightPx - gapPx
      else -> (containerHeightPx - pillHeightPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
    }
  val centerX = targetLeftPx + targetWidthPx * 0.5f
  val maxX = (containerWidthPx - pillWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
  return FloatingPillPlacement(
    xPx = (centerX - pillWidthPx * 0.5f).coerceIn(edgeMarginPx, maxX),
    yPx = pillY.coerceIn(edgeMarginPx, (containerHeightPx - pillHeightPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)),
  )
}

