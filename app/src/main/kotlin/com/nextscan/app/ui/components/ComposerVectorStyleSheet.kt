package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Hoja modal contextual para personalizar color, grosor, **opacidad**, **intensidad de relleno**,
 * texto, fecha, inclinación y **tipografía** de una forma o sello seleccionado.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ComposerVectorStyleSheet(
  layer: PageComposerLayer,
  availableFonts: List<EditorFontDescriptor> = emptyList(),
  onUpdateShape: (PageComposerLayer.ShapeBox) -> Unit,
  onUpdateStamp: (PageComposerLayer.StampBox) -> Unit,
  onDismiss: () -> Unit,
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_estilo_vector"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        val title = if (layer is PageComposerLayer.StampBox) "Estilo del sello" else "Estilo de forma"
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar estilo") }
      }

      when (layer) {
        is PageComposerLayer.ShapeBox -> {
          Text("Color del trazo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          VectorColorPaletteRow(selectedRgb = layer.strokeRgb, onSelect = { onUpdateShape(layer.copy(strokeRgb = it)) })
          Text(
            text = "Grosor: ${String.format(Locale.US, "%.1f", layer.strokeWidthPt)} pt",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          @Suppress("DEPRECATION")
          Slider(
            value = layer.strokeWidthPt,
            onValueChange = { v -> onUpdateShape(layer.copy(strokeWidthPt = (v * 2f).roundToInt() / 2f)) },
            valueRange = 1.5f..6.0f,
            modifier = Modifier.fillMaxWidth(),
          )
          Text(
            text = "Opacidad de la forma: ${(layer.opacity * 100f).roundToInt()} %",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          @Suppress("DEPRECATION")
          Slider(
            value = layer.opacity,
            onValueChange = { v -> onUpdateShape(layer.copy(opacity = v.coerceIn(0.15f, 1.0f))) },
            valueRange = 0.15f..1.0f,
            modifier = Modifier.fillMaxWidth().testTag("slider_opacidad_forma"),
          )
          if (layer.kind.supportsFill) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Checkbox(checked = layer.filled, onCheckedChange = { onUpdateShape(layer.copy(filled = it)) })
              Text("Relleno suave translúcido", style = MaterialTheme.typography.bodyMedium)
            }
            if (layer.filled) {
              Text(
                text = "Intensidad de relleno: ${(layer.fillAlpha * 100f).roundToInt()} %",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              @Suppress("DEPRECATION")
              Slider(
                value = layer.fillAlpha,
                onValueChange = { v -> onUpdateShape(layer.copy(fillAlpha = v.coerceIn(0.05f, 0.70f))) },
                valueRange = 0.05f..0.70f,
                modifier = Modifier.fillMaxWidth().testTag("slider_relleno_forma"),
              )
            }
          }
        }

        is PageComposerLayer.StampBox -> {
          var editableLabel by remember(layer.id, layer.label) { mutableStateOf(layer.label) }
          OutlinedTextField(
            value = editableLabel,
            onValueChange = { next ->
              editableLabel = next.take(24)
              if (editableLabel.isNotBlank()) onUpdateStamp(layer.copy(label = editableLabel.trim().uppercase()))
            },
            label = { Text("Texto del sello") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Text("Color de tinta", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          VectorColorPaletteRow(selectedRgb = layer.colorRgb, onSelect = { onUpdateStamp(layer.copy(colorRgb = it)) })
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = !layer.dateLabel.isNullOrBlank(),
              onClick = {
                val nextDate = if (layer.dateLabel.isNullOrBlank()) formatTodayStampDate() else null
                onUpdateStamp(layer.copy(dateLabel = nextDate))
              },
              label = { Text("Mostrar fecha") },
            )
            FilterChip(
              selected = layer.tilted,
              onClick = { onUpdateStamp(layer.copy(tilted = !layer.tilted)) },
              label = { Text(if (layer.tilted) "Inclinado (-12°)" else "Recto (0°)") },
            )
          }
          if (availableFonts.isNotEmpty()) {
            Text("Tipografía del sello", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              availableFonts.forEach { font ->
                FilterChip(
                  selected = layer.fontId == font.id,
                  onClick = { onUpdateStamp(layer.copy(fontId = font.id)) },
                  label = { Text(font.displayName) },
                  modifier = Modifier.testTag("chip_fuente_sello_${font.id}"),
                )
              }
            }
          }
        }

        else -> Unit
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(14.dp))
    }
  }
}
