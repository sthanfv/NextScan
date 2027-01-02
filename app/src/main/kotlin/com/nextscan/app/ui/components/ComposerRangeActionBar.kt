package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.tr

private val RANGE_BAR_BG = Color(0xEC0F172A)
private val RANGE_BAR_FG = Color(0xFFF8FAFC)
private val RANGE_BAR_ACCENT = Color(0xFF93C5FD)
private val RANGE_BAR_BORDER = Color(0x4594A3B8)

/** Píldora guía de alto contraste cuando el modo de selección está activo pero aún vacío. */
@Composable
internal fun RangeSelectionEmptyHintPill(
  hasLines: Boolean,
  onRevealTools: (() -> Unit)?,
  onExit: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = RANGE_BAR_BG,
    contentColor = RANGE_BAR_FG,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, RANGE_BAR_BORDER),
    modifier = modifier.padding(horizontal = 12.dp).testTag("guia_seleccion_rango"),
  ) {
    CompositionLocalProvider(LocalContentColor provides RANGE_BAR_FG) {
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = RANGE_BAR_ACCENT, modifier = Modifier.size(16.dp))
        AdaptiveSingleLineText(
          text = if (hasLines) tr("Toca un renglón", "Tap a line") else tr("Sin texto OCR", "No OCR text"),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Medium,
          color = RANGE_BAR_FG,
        )
        if (onRevealTools != null) {
          TextButton(
            onClick = onRevealTools,
            colors = ButtonDefaults.textButtonColors(contentColor = RANGE_BAR_ACCENT),
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_rango_herramientas"),
          ) {
            AdaptiveSingleLineText(tr("Herramientas", "Tools"))
          }
        }
        if (onExit != null) {
          IconButton(
            onClick = onExit,
            colors = IconButtonDefaults.iconButtonColors(contentColor = RANGE_BAR_FG),
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_salir"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = tr("Salir de selección", "Exit selection"), modifier = Modifier.size(18.dp))
          }
        }
      }
    }
  }
}

/** Barra flotante contextual de alto contraste garantizado en coordenadas de pantalla. */
@Composable
internal fun RangeSelectionActionBar(
  lineCount: Int,
  offset: IntOffset,
  maxWidth: Dp,
  onEdit: () -> Unit,
  onReplace: (() -> Unit)? = null,
  onErase: () -> Unit,
  onCopy: () -> Unit,
  onQuickBold: (() -> Unit)? = null,
  onQuickColor: ((Int) -> Unit)? = null,
  onExpandParagraph: (() -> Unit)? = null,
  onSelectAll: (() -> Unit)? = null,
  onCancel: () -> Unit,
) {
  var overflowExpanded by remember { mutableStateOf(false) }
  var colorMenuExpanded by remember { mutableStateOf(false) }
  val hasOverflow = onExpandParagraph != null || onSelectAll != null
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = RANGE_BAR_BG,
    contentColor = RANGE_BAR_FG,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, RANGE_BAR_BORDER),
    modifier = Modifier.zIndex(7f).offset { offset }.widthIn(max = maxWidth).testTag("barra_rango_ocr"),
  ) {
    CompositionLocalProvider(LocalContentColor provides RANGE_BAR_FG) {
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      val display = LocalNextScanDisplay.current
      val editLabel = if (lineCount == 1) tr("Editar (1)", "Edit (1)") else tr("Editar ($lineCount)", "Edit ($lineCount)")
      FilledTonalButton(
        onClick = onEdit,
        shape = RoundedCornerShape(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = display.buttonHorizontalPadding, vertical = 8.dp),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_rango_editar"),
      ) {
        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(display.compactIconSize))
        Spacer(modifier = Modifier.width(4.dp))
        AdaptiveSingleLineText(text = editLabel, fontWeight = FontWeight.SemiBold)
      }
      if (onQuickBold != null) {
        IconButton(onClick = onQuickBold, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_negrita")) {
          Icon(Icons.Rounded.FormatBold, contentDescription = tr("Aplicar negrita", "Apply bold"), modifier = Modifier.size(18.dp))
        }
      }
      if (onQuickColor != null) {
        Box {
          IconButton(
            onClick = { colorMenuExpanded = true },
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_color"),
          ) {
            Icon(Icons.Rounded.FormatColorText, contentDescription = tr("Cambiar color de texto", "Change text color"), modifier = Modifier.size(18.dp))
          }
          DropdownMenu(
            expanded = colorMenuExpanded,
            onDismissRequest = { colorMenuExpanded = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
          ) {
            val swatches =
              listOf(
                Triple("rojo", tr("Rojo", "Red"), 0xDC2626),
                Triple("azul", tr("Azul", "Blue"), 0x1D4ED8),
                Triple("verde", tr("Verde", "Green"), 0x15803D),
                Triple("negro", tr("Negro", "Black"), 0x111114),
              )
            swatches.forEach { (key, label, rgb) ->
              DropdownMenuItem(
                text = { Text(label) },
                leadingIcon = {
                  Box(
                    modifier =
                      Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF000000L or rgb.toLong()))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                  )
                },
                onClick = {
                  colorMenuExpanded = false
                  onQuickColor(rgb)
                },
                modifier = Modifier.testTag("menu_rango_color_$key"),
              )
            }
          }
        }
      }
      if (onReplace != null) {
        IconButton(onClick = onReplace, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_reemplazar")) {
          Icon(Icons.Rounded.ContentPaste, contentDescription = tr("Reemplazar desde portapapeles", "Replace from clipboard"), modifier = Modifier.size(18.dp))
        }
      }
      IconButton(onClick = onCopy, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_copiar")) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Copiar", "Copy"), modifier = Modifier.size(18.dp))
      }
      IconButton(onClick = onErase, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_borrar")) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = tr("Borrar", "Delete"), modifier = Modifier.size(18.dp))
      }
      if (hasOverflow) {
        Box {
          IconButton(onClick = { overflowExpanded = true }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_mas")) {
            Icon(Icons.Rounded.MoreVert, contentDescription = tr("Más acciones", "More actions"), modifier = Modifier.size(18.dp))
          }
          DropdownMenu(
            expanded = overflowExpanded,
            onDismissRequest = { overflowExpanded = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
          ) {
            if (onExpandParagraph != null) {
              DropdownMenuItem(
                text = { Text(tr("Expandir a párrafo", "Expand to paragraph")) },
                leadingIcon = { Icon(Icons.Rounded.ViewHeadline, contentDescription = null) },
                onClick = {
                  overflowExpanded = false
                  onExpandParagraph()
                },
                modifier = Modifier.testTag("menu_rango_parrafo"),
              )
            }
            if (onSelectAll != null) {
              DropdownMenuItem(
                text = { Text(tr("Seleccionar todo", "Select all")) },
                leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                onClick = {
                  overflowExpanded = false
                  onSelectAll()
                },
                modifier = Modifier.testTag("menu_rango_todo"),
              )
            }
          }
        }
      }
      IconButton(onClick = onCancel, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_cancelar")) {
        Icon(Icons.Rounded.Close, contentDescription = tr("Cancelar selección", "Cancel selection"), modifier = Modifier.size(18.dp))
      }
    }
    }
  }
}
