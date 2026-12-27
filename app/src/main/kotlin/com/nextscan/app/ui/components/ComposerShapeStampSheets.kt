package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.QuickStampPreset
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Paleta profesional calibrada para formas, flechas, casillas y sellos sobre papel blanco o crema. */
internal val COMPOSER_VECTOR_PALETTE: List<Pair<String, Int>> =
  listOf(
    "Azul" to 0x0A84FF,
    "Verde" to 0x15803D,
    "Rojo" to 0xDC2626,
    "Ámbar" to 0xB45309,
    "Grafito" to 0x1E293B,
    "Morado" to 0x7C3AED,
  )

internal fun formatTodayStampDate(): String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())

/**
 * Hoja modal Material 3 del Compositor Visual con dos pestañas limpias:
 * **Formas y casillas** (rectángulo, círculo, línea, flecha, ✓, ✗, ☑) y **Sellos rápidos**
 * (*APROBADO*, *CONFIDENCIAL*, *PAGADO*, *REVISADO*, *BORRADOR* o personalizado con fecha).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ComposerShapesAndStampsSheet(
  onInsertShape: (kind: ComposerShapeKind, colorRgb: Int, filled: Boolean) -> Unit,
  onInsertStamp: (label: String, colorRgb: Int, includeDate: Boolean, tilted: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var activeTab by remember { mutableIntStateOf(0) }
  var pickedColorRgb by remember { mutableIntStateOf(0x0A84FF) }
  var shapeFilled by remember { mutableStateOf(false) }
  var stampIncludeDate by remember { mutableStateOf(true) }
  var stampTilted by remember { mutableStateOf(true) }
  var customStampText by remember { mutableStateOf("") }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_formas_y_sellos"),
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
        Text("Formas, casillas y sellos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar formas y sellos") }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = activeTab == 0,
          onClick = { activeTab = 0 },
          label = { Text("Formas y casillas") },
          modifier = Modifier.testTag("tab_galeria_formas"),
        )
        FilterChip(
          selected = activeTab == 1,
          onClick = { activeTab = 1 },
          label = { Text("Sellos rápidos") },
          modifier = Modifier.testTag("tab_galeria_sellos"),
        )
      }

      if (activeTab == 0) {
        VectorColorPaletteRow(selectedRgb = pickedColorRgb, onSelect = { pickedColorRgb = it })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Checkbox(checked = shapeFilled, onCheckedChange = { shapeFilled = it }, modifier = Modifier.testTag("chk_forma_relleno"))
          Text("Usar relleno suave translúcido", style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val previewColor = Color(0xFF000000L or pickedColorRgb.toLong())
          ComposerShapeKind.entries.forEach { kind ->
            Surface(
              onClick = {
                onInsertShape(kind, pickedColorRgb, shapeFilled && kind.supportsFill)
                onDismiss()
              },
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.testTag("btn_add_shape_${kind.name.lowercase()}"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
              ) {
                ComposerShapePreviewIcon(kind = kind, color = previewColor, modifier = Modifier.size(24.dp))
                Text(kind.labelEs, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
              }
            }
          }
        }
      } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = stampIncludeDate,
            onClick = { stampIncludeDate = !stampIncludeDate },
            label = { Text("Con fecha (${formatTodayStampDate()})") },
            modifier = Modifier.testTag("chip_sello_con_fecha"),
          )
          FilterChip(
            selected = stampTilted,
            onClick = { stampTilted = !stampTilted },
            label = { Text(if (stampTilted) "Inclinado (-12°)" else "Recto (0°)") },
            modifier = Modifier.testTag("chip_sello_inclinado"),
          )
        }

        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          QuickStampPreset.entries.forEach { preset ->
            val accent = Color(0xFF000000L or preset.defaultRgb.toLong())
            Surface(
              onClick = {
                onInsertStamp(preset.labelEs, preset.defaultRgb, stampIncludeDate, stampTilted)
                onDismiss()
              },
              shape = RoundedCornerShape(12.dp),
              color = accent.copy(alpha = 0.09f),
              border = BorderStroke(1.5.dp, accent),
              modifier = Modifier.testTag("btn_add_stamp_${preset.name.lowercase()}"),
            ) {
              Text(
                text = preset.labelEs,
                color = accent,
                fontWeight = FontWeight.ExtraBold,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              )
            }
          }
        }

        HorizontalDivider()
        Text("Sello personalizado", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        VectorColorPaletteRow(selectedRgb = pickedColorRgb, onSelect = { pickedColorRgb = it })
        OutlinedTextField(
          value = customStampText,
          onValueChange = { customStampText = it.take(24) },
          label = { Text("Texto corto (ej. URGENTE, COPIA FIEL)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("input_sello_personalizado"),
        )
        Button(
          enabled = customStampText.isNotBlank(),
          onClick = {
            onInsertStamp(customStampText.trim().uppercase(), pickedColorRgb, stampIncludeDate, stampTilted)
            onDismiss()
          },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().testTag("btn_insertar_sello_personalizado"),
        ) {
          Text("Insertar sello personalizado", fontWeight = FontWeight.SemiBold)
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(14.dp))
    }
  }
}

/** Hoja modal contextual para personalizar color, grosor, relleno, fecha o ángulo de una forma o sello seleccionado. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposerVectorStyleSheet(
  layer: PageComposerLayer,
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
          if (layer.kind.supportsFill) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Checkbox(checked = layer.filled, onCheckedChange = { onUpdateShape(layer.copy(filled = it)) })
              Text("Relleno suave translúcido", style = MaterialTheme.typography.bodyMedium)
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
        }

        else -> Unit
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(14.dp))
    }
  }
}

@Composable
private fun VectorColorPaletteRow(
  selectedRgb: Int,
  onSelect: (Int) -> Unit,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    COMPOSER_VECTOR_PALETTE.forEach { (name, rgb) ->
      val selected = rgb == selectedRgb
      val swatchColor = Color(0xFF000000L or rgb.toLong())
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .size(34.dp)
            .clip(CircleShape)
            .background(swatchColor, CircleShape)
            .border(
              width = if (selected) 2.5.dp else 1.dp,
              color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.6f),
              shape = CircleShape,
            )
            .semantics { contentDescription = "Color $name" }
            .clickable(role = Role.RadioButton) { onSelect(rgb) }
            .testTag("color_vector_${name.lowercase()}"),
      ) {
        if (selected) {
          Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
      }
    }
  }
}
