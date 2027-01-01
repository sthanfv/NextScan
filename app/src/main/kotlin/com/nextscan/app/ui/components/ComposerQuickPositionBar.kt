package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WidthFull
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/** Paso normalizado de microajuste por toque (~3–4 pt en hoja A4). */
internal const val COMPOSER_NUDGE_STEP_NORM = 0.005f

/**
 * Panel inferior contextual no bloqueante de **Precisión en Hoja**:
 * - Microajuste direccional (`← ↑ ↓ →`) para alinear sin tapar con el dedo.
 * - Alineación instantánea respecto a los márgenes de página (`Izq`, `Centro`, `Der`, `Ancho`).
 * - Selector en vivo de color y opacidad cuando la capa activa es un resaltado (`HighlightBox`).
 * - Copiar y pegar estilo tipográfico cuando la capa activa es un bloque de texto (`TextBox`).
 */
@Composable
internal fun ComposerQuickPositionBar(
  selectedLayer: PageComposerLayer,
  hasCopiedStyle: Boolean,
  onNudge: (dxNorm: Float, dyNorm: Float, recordHistory: Boolean) -> Unit,
  onAlignOnPage: (LayerPageAlignMode) -> Unit,
  onUpdateHighlight: (PageComposerLayer.HighlightBox) -> Unit,
  onCopyStyle: () -> Unit,
  onPasteStyle: () -> Unit,
  onDismiss: () -> Unit,
  onBeginNudgeGesture: () -> Unit = {},
  onEndNudgeGesture: () -> Unit = {},
  onRotateToDeg: ((Float) -> Unit)? = null,
  onToggleImageKeepRatio: (() -> Unit)? = null,
) {
  BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    val isTabletWidth = maxWidth >= 600.dp
    val shape = if (isTabletWidth) RoundedCornerShape(20.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val glassTier = LocalGlassTier.current
    val backdropHaze = LocalBackdropHazeState.current
    NextScanGlassSurface(
      shape = shape,
      hazeState = backdropHaze,
      overrideTier = glassTier,
      visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 860.dp)
          .padding(horizontal = if (isTabletWidth) 12.dp else 0.dp, vertical = if (isTabletWidth) 4.dp else 0.dp)
          .testTag("barra_posicion_rapida"),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            val display = LocalNextScanDisplay.current
            Icon(
              Icons.Rounded.Tune,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(display.iconSize),
            )
            AdaptiveSingleLineText(
              text =
                if (selectedLayer is PageComposerLayer.HighlightBox) tr("Resaltado y posición", "Highlight & position")
                else tr("Posición precisa", "Precision position"),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.weight(1f, fill = false),
            )
            val xPct = (selectedLayer.xNorm * 100f).roundToInt()
            val yPct = (selectedLayer.yNorm * 100f).roundToInt()
            val degSuffix = if (supportsTwoFingerTransform(selectedLayer)) " · ${toClockDegrees360(effectiveLayerRotationDeg(selectedLayer))}°" else ""
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
              modifier = Modifier.testTag("lectura_posicion_activa"),
            ) {
              AdaptiveSingleLineText(
                text = "X $xPct% · Y $yPct%$degSuffix",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_cerrar_posicion_rapida"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close"), modifier = Modifier.size(18.dp))
          }
        }

        if (selectedLayer is PageComposerLayer.HighlightBox) {
          HighlightStyleRow(
            highlight = selectedLayer,
            onUpdateHighlight = onUpdateHighlight,
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          RepeatNudgeIconButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = tr("Mover izquierda", "Move left"),
            dxNorm = -COMPOSER_NUDGE_STEP_NORM,
            dyNorm = 0f,
            onNudge = onNudge,
            onBeginGesture = onBeginNudgeGesture,
            onEndGesture = onEndNudgeGesture,
            tag = "btn_nudge_izq",
          )
          RepeatNudgeIconButton(
            icon = Icons.Rounded.KeyboardArrowUp,
            contentDescription = tr("Mover arriba", "Move up"),
            dxNorm = 0f,
            dyNorm = -COMPOSER_NUDGE_STEP_NORM,
            onNudge = onNudge,
            onBeginGesture = onBeginNudgeGesture,
            onEndGesture = onEndNudgeGesture,
            tag = "btn_nudge_arr",
          )
          RepeatNudgeIconButton(
            icon = Icons.Rounded.KeyboardArrowDown,
            contentDescription = tr("Mover abajo", "Move down"),
            dxNorm = 0f,
            dyNorm = COMPOSER_NUDGE_STEP_NORM,
            onNudge = onNudge,
            onBeginGesture = onBeginNudgeGesture,
            onEndGesture = onEndNudgeGesture,
            tag = "btn_nudge_abj",
          )
          RepeatNudgeIconButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = tr("Mover derecha", "Move right"),
            dxNorm = COMPOSER_NUDGE_STEP_NORM,
            dyNorm = 0f,
            onNudge = onNudge,
            onBeginGesture = onBeginNudgeGesture,
            onEndGesture = onEndNudgeGesture,
            tag = "btn_nudge_der",
          )

          AssistChip(
            onClick = { onAlignOnPage(LayerPageAlignMode.LEFT_MARGIN) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.FormatAlignLeft, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(tr("Izq.", "Left"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_pos_izq"),
          )
          AssistChip(
            onClick = { onAlignOnPage(LayerPageAlignMode.CENTER_H) },
            leadingIcon = { Icon(Icons.Rounded.FormatAlignCenter, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(tr("Centro", "Center"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_pos_centro"),
          )
          AssistChip(
            onClick = { onAlignOnPage(LayerPageAlignMode.RIGHT_MARGIN) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.FormatAlignRight, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(tr("Der.", "Right"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_pos_der"),
          )
          AssistChip(
            onClick = { onAlignOnPage(LayerPageAlignMode.FULL_WIDTH) },
            leadingIcon = { Icon(Icons.Rounded.WidthFull, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(tr("Ancho hoja", "Full width"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_pos_ancho"),
          )

          if (selectedLayer is PageComposerLayer.TextBox) {
            AssistChip(
              onClick = onCopyStyle,
              leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text(tr("Copiar estilo", "Copy style"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.heightIn(min = 48.dp).testTag("btn_pos_copiar_estilo"),
            )
            if (hasCopiedStyle) {
              FilterChip(
                selected = true,
                onClick = onPasteStyle,
                leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(tr("Pegar estilo", "Paste style"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                  ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_pos_pegar_estilo"),
              )
            }
          }
          if (supportsTwoFingerTransform(selectedLayer) && onRotateToDeg != null) {
            val activeDeg = toClockDegrees360(effectiveLayerRotationDeg(selectedLayer))
            listOf(0, 90, 180, 270).forEach { target ->
              FilterChip(
                selected = activeDeg == target,
                onClick = { onRotateToDeg(normalizeAngleDeg(target.toFloat())) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("$target°", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("chip_rotar_$target"),
              )
            }
          }
          if (selectedLayer is PageComposerLayer.ImageBox && onToggleImageKeepRatio != null) {
            FilterChip(
              selected = selectedLayer.keepAspectRatio,
              onClick = onToggleImageKeepRatio,
              leadingIcon = { Icon(Icons.Rounded.AspectRatio, contentDescription = null, modifier = Modifier.size(15.dp)) },
              label = { Text(tr("Proporción", "Aspect"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.heightIn(min = 48.dp).testTag("chip_proporcion_imagen"),
            )
          }
        }
      }
    }
  }
}
