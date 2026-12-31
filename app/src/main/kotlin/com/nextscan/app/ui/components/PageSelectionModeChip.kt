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
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.tr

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
      PageSelectionMode.PARAGRAPHS -> tr("Párrafos ($paragraphCount)", "Paragraphs ($paragraphCount)")
      PageSelectionMode.LINES -> tr("Renglones ($lineCount)", "Lines ($lineCount)")
      PageSelectionMode.RANGE -> tr("Sección", "Section")
      PageSelectionMode.HIDDEN -> tr("Sin guías", "No guides")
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
      label = { AdaptiveSingleLineText(chipLabel) },
      modifier = Modifier.testTag("chip_guias_renglones"),
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      DropdownMenuItem(
        text = {
          Column {
            Text(tr("Editar párrafos ($paragraphCount)", "Edit paragraphs ($paragraphCount)"), fontWeight = FontWeight.SemiBold)
            Text(
              tr("Toca un párrafo para moverlo, editarlo o borrarlo", "Tap a paragraph to move, edit or delete it"),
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
            Text(tr("Editar renglones ($lineCount)", "Edit lines ($lineCount)"), fontWeight = FontWeight.SemiBold)
            Text(
              tr("Toca una línea suelta para cambios puntuales", "Tap a single line for spot edits"),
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
      DropdownMenuItem(
        text = {
          Column {
            Text(tr("Seleccionar sección", "Select section"), fontWeight = FontWeight.SemiBold)
            Text(
              tr("Arrastra dos tiradores para elegir líneas o fragmentos", "Drag two handles to select lines or fragments"),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
          if (selectionMode == PageSelectionMode.RANGE) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        },
        onClick = {
          expanded = false
          onSelectMode(PageSelectionMode.RANGE)
        },
        modifier = Modifier.testTag("menu_modo_seccion"),
      )
      HorizontalDivider()
      DropdownMenuItem(
        text = {
          Column {
            Text(tr("Seleccionar toda la hoja", "Select entire page"), fontWeight = FontWeight.SemiBold)
            Text(
              tr("Mueve o cambia fuente y tamaño de todo el texto", "Move or restyle all text on this page"),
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
            Text(tr("Ocultar recuadros", "Hide guides"), fontWeight = FontWeight.SemiBold)
            Text(
              tr("Ver la hoja limpia sin guías azules", "View clean page without blue boxes"),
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
