package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Segment
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.ocr.PageSelectionMode

/**
 * Selector intuitivo de edición directa sobre PDF existente:
 * permite al usuario elegir claramente si quiere tocar **Párrafos** (por defecto), **Renglones**,
 * **Seleccionar toda la hoja** o **Ocultar recuadros** sin botones crípticos.
 */
@Composable
internal fun PageSelectionModeMenuChip(
  selectionMode: PageSelectionMode,
  paragraphCount: Int,
  lineCount: Int,
  onSelectMode: (PageSelectionMode) -> Unit,
  onSelectAllPageText: () -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  val chipLabel =
    when (selectionMode) {
      PageSelectionMode.PARAGRAPHS -> "Párrafos ($paragraphCount)"
      PageSelectionMode.LINES -> "Renglones ($lineCount)"
      PageSelectionMode.HIDDEN -> "Sin guías"
    }

  Box {
    FilterChip(
      selected = selectionMode != PageSelectionMode.HIDDEN,
      onClick = { expanded = true },
      leadingIcon = {
        Icon(Icons.AutoMirrored.Rounded.Segment, contentDescription = null, modifier = Modifier.size(15.dp))
      },
      trailingIcon = {
        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
      },
      label = { Text(chipLabel, maxLines = 1) },
      modifier = Modifier.testTag("chip_guias_renglones"),
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      DropdownMenuItem(
        text = {
          Column {
            Text("Editar párrafos ($paragraphCount)", fontWeight = FontWeight.SemiBold)
            Text(
              "Toca un párrafo para moverlo, editarlo o borrarlo",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Segment, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
          if (selectionMode == PageSelectionMode.PARAGRAPHS) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        },
        onClick = {
          expanded = false
          onSelectMode(PageSelectionMode.PARAGRAPHS)
        },
        modifier = Modifier.testTag("menu_modo_parrafos"),
      )
      DropdownMenuItem(
        text = {
          Column {
            Text("Editar renglones ($lineCount)", fontWeight = FontWeight.SemiBold)
            Text(
              "Toca una línea suelta para cambios puntuales",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ShortText, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
          if (selectionMode == PageSelectionMode.LINES) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        },
        onClick = {
          expanded = false
          onSelectMode(PageSelectionMode.LINES)
        },
        modifier = Modifier.testTag("menu_modo_renglones"),
      )
      HorizontalDivider()
      DropdownMenuItem(
        text = {
          Column {
            Text("Seleccionar toda la hoja", fontWeight = FontWeight.SemiBold)
            Text(
              "Mueve o cambia fuente y tamaño de todo el texto",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = {
          expanded = false
          onSelectAllPageText()
        },
        modifier = Modifier.testTag("btn_composer_select_all"),
      )
      DropdownMenuItem(
        text = {
          Column {
            Text("Ocultar recuadros", fontWeight = FontWeight.SemiBold)
            Text(
              "Ver la hoja limpia sin guías azules",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
          if (selectionMode == PageSelectionMode.HIDDEN) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        },
        onClick = {
          expanded = false
          onSelectMode(PageSelectionMode.HIDDEN)
        },
        modifier = Modifier.testTag("menu_modo_ocultar"),
      )
    }
  }
}
