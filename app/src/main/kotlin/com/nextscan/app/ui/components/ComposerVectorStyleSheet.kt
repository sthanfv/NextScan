package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Panel inferior compacto y 100 % opaco acoplado bajo el lienzo para personalizar formas y sellos
 * **viendo el cambio en vivo sobre la hoja real**, con un único deslizador claro de **Opacidad**.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComposerVectorStyleSheet(
  layer: PageComposerLayer,
  availableFonts: List<EditorFontDescriptor> = emptyList(),
  onUpdateShape: (PageComposerLayer.ShapeBox) -> Unit,
  onUpdateStamp: (PageComposerLayer.StampBox) -> Unit,
  onDismiss: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor = MaterialTheme.colorScheme.onSurface,
    tonalElevation = 4.dp,
    shadowElevation = 8.dp,
    modifier = Modifier.fillMaxWidth().testTag("sheet_estilo_vector"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(max = 220.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 14.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        val title = if (layer is PageComposerLayer.StampBox) "Estilo del sello (en vivo)" else "Estilo de forma (en vivo)"
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_estilo_vector")) {
          Icon(Icons.Rounded.Close, contentDescription = "Cerrar estilo", modifier = Modifier.size(20.dp))
        }
      }

      when (layer) {
        is PageComposerLayer.ShapeBox -> {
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
            modifier = Modifier.fillMaxWidth().height(26.dp),
          )
          Text(
            text = "Opacidad: ${(layer.opacity * 100f).roundToInt()} %",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          @Suppress("DEPRECATION")
          Slider(
            value = layer.opacity,
            onValueChange = { v ->
              val clamped = v.coerceIn(0.15f, 1.0f)
              onUpdateShape(layer.copy(opacity = clamped, fillAlpha = 0.24f))
            },
            valueRange = 0.15f..1.0f,
            modifier = Modifier.fillMaxWidth().height(26.dp).testTag("slider_opacidad_forma"),
          )
          if (layer.kind.supportsFill) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Checkbox(
                checked = layer.filled,
                onCheckedChange = { onUpdateShape(layer.copy(filled = it, fillAlpha = 0.24f)) },
              )
              Text("Relleno suave translúcido", style = MaterialTheme.typography.bodySmall)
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
      Spacer(modifier = Modifier.height(4.dp))
    }
  }
}
