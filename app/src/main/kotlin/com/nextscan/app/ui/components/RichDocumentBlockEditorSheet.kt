package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

internal const val MAX_RICH_LIST_ITEMS = 40
internal const val MAX_RICH_TABLE_ROWS = 40

/**
 * Hoja modal de edición detallada para cualquier bloque del **Redactor Profesional de Documentos**:
 * permite editar texto, alineación completa (incluido justificado), negrita/cursiva/subrayado,
 * tamaño, interlineado, viñetas/numeración, filas/columnas de tablas y firma manuscrita.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RichDocBlockEditorSheet(
  block: RichDocBlock,
  savedSignaturePng: ByteArray?,
  onDismiss: () -> Unit,
  onSave: (RichDocBlock) -> Unit,
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var edited by remember(block) { mutableStateOf(block) }
  var submitted by remember(block) { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = { if (!submitted) onDismiss() },
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_editar_bloque_doc"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
      Column(
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        when (val b = edited) {
          is RichDocBlock.Heading -> HeadingEditorForm(b) { edited = it }
          is RichDocBlock.Paragraph -> ParagraphEditorForm(b) { edited = it }
          is RichDocBlock.BulletList -> BulletListEditorForm(b) { edited = it }
          is RichDocBlock.Table -> TableEditorForm(b) { edited = it }
          is RichDocBlock.Callout -> CalloutEditorForm(b) { edited = it }
          is RichDocBlock.SignatureBlock -> SignatureEditorForm(b, savedSignaturePng) { edited = it }
          is RichDocBlock.Divider, is RichDocBlock.PageBreak -> Unit
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.End,
      ) {
        TextButton(onClick = onDismiss, enabled = !submitted) { Text(tr("Cancelar", "Cancel")) }
        Button(
          onClick = {
            if (!submitted) {
              submitted = true
              onSave(edited)
              onDismiss()
            }
          },
          enabled = !submitted,
          modifier = Modifier.testTag("btn_guardar_bloque_doc"),
        ) { Text(tr("Guardar bloque", "Save block")) }
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}

@Composable
private fun HeadingEditorForm(b: RichDocBlock.Heading, onChange: (RichDocBlock.Heading) -> Unit) {
  Text(tr("Editar título", "Edit heading"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(
      1 to tr("Título 1 (Grande)", "Heading 1 (Large)"),
      2 to tr("Subtítulo 2", "Subheading 2"),
      3 to tr("Sección 3", "Section 3"),
    ).forEach { (lvl, lbl) ->
      FilterChip(selected = b.level == lvl, onClick = { onChange(b.copy(level = lvl)) }, label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) })
    }
  }
  AlignmentSelectorBar(selected = b.alignment, onSelect = { onChange(b.copy(alignment = it)) }, tagPrefix = "btn_doc_heading_align")
  Text(tr("Color del título", "Heading color"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
  OfficeColorSwatchRow(selectedRgb = b.colorRgb, onSelect = { onChange(b.copy(colorRgb = it)) }, tagPrefix = "color_doc_heading")
  OutlinedTextField(
    value = b.text,
    onValueChange = { onChange(b.copy(text = it.take(300))) },
    label = { Text(tr("Texto del título", "Heading text")) },
    minLines = 2,
    modifier = Modifier.fillMaxWidth().testTag("input_doc_heading"),
  )
}

@Composable
private fun ParagraphEditorForm(b: RichDocBlock.Paragraph, onChange: (RichDocBlock.Paragraph) -> Unit) {
  var showDateSheet by remember { mutableStateOf(false) }
  Text(tr("Editar párrafo", "Edit paragraph"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AlignmentSelectorBar(selected = b.alignment, onSelect = { onChange(b.copy(alignment = it)) }, tagPrefix = "btn_doc_para_align")
    FilledTonalIconToggleButton(checked = b.isBold, onCheckedChange = { onChange(b.copy(isBold = it)) }) {
      Icon(Icons.Rounded.FormatBold, contentDescription = tr("Negrita", "Bold"))
    }
    FilledTonalIconToggleButton(checked = b.isItalic, onCheckedChange = { onChange(b.copy(isItalic = it)) }) {
      Icon(Icons.Rounded.FormatItalic, contentDescription = tr("Cursiva", "Italic"))
    }
    FilledTonalIconToggleButton(checked = b.isUnderline, onCheckedChange = { onChange(b.copy(isUnderline = it)) }) {
      Icon(Icons.Rounded.FormatUnderlined, contentDescription = tr("Subrayado", "Underline"))
    }
  }
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(tr("Tamaño:", "Size:"), style = MaterialTheme.typography.labelMedium)
      IconButton(onClick = { onChange(b.copy(fontSizePt = (b.fontSizePt - 1f).coerceAtLeast(8.5f))) }) {
        Icon(Icons.Rounded.Remove, contentDescription = tr("Reducir tamaño", "Decrease size"))
      }
      Text("${b.fontSizePt.roundToInt()} pt", fontWeight = FontWeight.Bold)
      IconButton(onClick = { onChange(b.copy(fontSizePt = (b.fontSizePt + 1f).coerceAtMost(24f))) }) {
        Icon(Icons.Rounded.Add, contentDescription = tr("Aumentar tamaño", "Increase size"))
      }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      FilterChip(
        selected = b.firstLineIndentPt > 0f,
        onClick = { onChange(b.copy(firstLineIndentPt = if (b.firstLineIndentPt > 0f) 0f else 18f)) },
        label = { Text(tr("Sangría", "Indent"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
      )
      FilterChip(
        selected = b.lineSpacingMult >= 1.55f,
        onClick = { onChange(b.copy(lineSpacingMult = if (b.lineSpacingMult >= 1.55f) 1.35f else 1.65f)) },
        label = { Text(if (b.lineSpacingMult >= 1.55f) "1.65×" else "1.35×", maxLines = 1, overflow = TextOverflow.Ellipsis) },
      )
      FilterChip(
        selected = showDateSheet,
        onClick = { showDateSheet = true },
        label = { Text(tr("+ Fecha", "+ Date"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("btn_doc_insert_today"),
      )
    }
  }
  if (showDateSheet) {
    TactileDateTimePickerSheet(
      title = tr("Insertar fecha y hora", "Insert date and time"),
      initial = TactileDateTimeSelection.now(includeTime = false),
      useLongFormat = true,
      confirmLabel = tr("Insertar", "Insert"),
      onDismiss = { showDateSheet = false },
      onConfirm = { _, formatted ->
        val sep = if (b.text.isBlank() || b.text.endsWith(" ") || b.text.endsWith("\n")) "" else " "
        onChange(b.copy(text = (b.text + sep + formatted).take(4000)))
        showDateSheet = false
      },
    )
  }
  OfficeColorSwatchRow(selectedRgb = b.colorRgb, onSelect = { onChange(b.copy(colorRgb = it)) }, tagPrefix = "color_doc_para")
  OutlinedTextField(
    value = b.text,
    onValueChange = { onChange(b.copy(text = it.take(4000))) },
    label = { Text(tr("Contenido del párrafo", "Paragraph content")) },
    minLines = 4,
    maxLines = 10,
    modifier = Modifier.fillMaxWidth().testTag("input_doc_paragraph"),
  )
}

@Composable
private fun BulletListEditorForm(b: RichDocBlock.BulletList, onChange: (RichDocBlock.BulletList) -> Unit) {
  Text(tr("Editar lista", "Edit list"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  val bulletsLbl = tr("Viñetas (•)", "Bullets (•)")
  val orderedLbl = tr("Numerada (1. 2.)", "Numbered (1. 2.)")
  Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    FilterChip(
      selected = !b.ordered, onClick = { onChange(b.copy(ordered = false)) },
      label = { Text(bulletsLbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
    FilterChip(
      selected = b.ordered, onClick = { onChange(b.copy(ordered = true)) },
      label = { Text(orderedLbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
  }
  AlignmentSelectorBar(selected = b.alignment, onSelect = { onChange(b.copy(alignment = it)) }, tagPrefix = "btn_doc_list_align")
  b.items.forEachIndexed { idx, item ->
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      OutlinedTextField(
        value = item,
        onValueChange = { v ->
          val next = b.items.toMutableList().apply { this[idx] = v.take(500) }
          onChange(b.copy(items = next))
        },
        label = { Text(if (b.ordered) tr("Punto ${idx + 1}", "Point ${idx + 1}") else tr("Elemento ${idx + 1}", "Item ${idx + 1}")) },
        modifier = Modifier.weight(1f),
      )
      IconButton(
        enabled = b.items.size > 1,
        onClick = { onChange(b.copy(items = b.items.filterIndexed { i, _ -> i != idx })) },
      ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = tr("Quitar punto", "Remove item")) }
    }
  }
  OutlinedButton(
    enabled = b.items.size < MAX_RICH_LIST_ITEMS,
    onClick = { if (b.items.size < MAX_RICH_LIST_ITEMS) onChange(b.copy(items = b.items + "")) },
    modifier = Modifier.fillMaxWidth().testTag("btn_doc_add_list_item"),
  ) { Text(tr("+ Añadir otro punto (${b.items.size}/$MAX_RICH_LIST_ITEMS)", "+ Add item (${b.items.size}/$MAX_RICH_LIST_ITEMS)")) }
}

@Composable
private fun TableEditorForm(b: RichDocBlock.Table, onChange: (RichDocBlock.Table) -> Unit) {
  Text(tr("Editar tabla", "Edit table"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedButton(
      enabled = b.headers.size < 6,
      onClick = { onChange(b.copy(headers = b.headers + "Col ${b.headers.size + 1}", rows = b.rows.map { it + "" })) },
    ) { Text(tr("+ Columna", "+ Column")) }
    OutlinedButton(
      enabled = b.headers.size > 2,
      onClick = { onChange(b.copy(headers = b.headers.dropLast(1), rows = b.rows.map { it.dropLast(1) })) },
    ) { Text(tr("- Columna", "- Column")) }
    OutlinedButton(
      enabled = b.rows.size < MAX_RICH_TABLE_ROWS,
      onClick = { if (b.rows.size < MAX_RICH_TABLE_ROWS) onChange(b.copy(rows = b.rows + listOf(List(b.headers.size) { "" }))) },
      modifier = Modifier.testTag("btn_doc_add_table_row"),
    ) { Text(tr("+ Fila", "+ Row")) }
  }
  Text(tr("Encabezados de columna", "Column headers"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
    b.headers.forEachIndexed { cIdx, h ->
      OutlinedTextField(
        value = h,
        onValueChange = { v ->
          val nextH = b.headers.toMutableList().apply { this[cIdx] = v.take(60) }
          onChange(b.copy(headers = nextH))
        },
        singleLine = true,
        label = { Text("C${cIdx + 1}") },
        modifier = Modifier.weight(1f),
      )
    }
  }
  Text(tr("Color del encabezado de tabla", "Table header color"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
  OfficeColorSwatchRow(selectedRgb = b.accentRgb, onSelect = { onChange(b.copy(accentRgb = it)) }, tagPrefix = "color_doc_table")
  val stripedLabel = tr("Filas alternas sombreadas (estilo ejecutivo)", "Striped alternating rows")
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(stripedLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    Switch(checked = b.stripedRows, onCheckedChange = { onChange(b.copy(stripedRows = it)) })
  }
  HorizontalDivider()
  val rowsLabel = tr("Filas de datos (${b.rows.size})", "Data rows (${b.rows.size})")
  Text(rowsLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
  b.rows.forEachIndexed { rIdx, row ->
    Text(tr("Fila ${rIdx + 1}", "Row ${rIdx + 1}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
      b.headers.indices.forEach { cIdx ->
        OutlinedTextField(
          value = row.getOrNull(cIdx).orEmpty(),
          onValueChange = { v ->
            val updatedRow = List(b.headers.size) { i -> if (i == cIdx) v.take(160) else row.getOrNull(i).orEmpty() }
            val nextRows = b.rows.toMutableList().apply { this[rIdx] = updatedRow }
            onChange(b.copy(rows = nextRows))
          },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }
      IconButton(
        enabled = b.rows.size > 1,
        onClick = { onChange(b.copy(rows = b.rows.filterIndexed { i, _ -> i != rIdx })) },
      ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = tr("Quitar fila", "Remove row")) }
    }
  }
}

@Composable
private fun CalloutEditorForm(b: RichDocBlock.Callout, onChange: (RichDocBlock.Callout) -> Unit) {
  Text(tr("Editar recuadro destacado", "Edit callout box"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  Text(tr("Color del recuadro", "Callout color"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
  OfficeColorSwatchRow(selectedRgb = b.accentRgb, onSelect = { onChange(b.copy(accentRgb = it)) }, tagPrefix = "color_doc_callout")
  OutlinedTextField(
    value = b.title, onValueChange = { onChange(b.copy(title = it.take(120))) }, singleLine = true,
    label = { Text(tr("Título del recuadro", "Callout title")) }, modifier = Modifier.fillMaxWidth(),
  )
  OutlinedTextField(
    value = b.body, onValueChange = { onChange(b.copy(body = it.take(1200))) }, minLines = 3,
    label = { Text(tr("Contenido destacado", "Callout body")) }, modifier = Modifier.fillMaxWidth(),
  )
}

@Composable
private fun SignatureEditorForm(
  b: RichDocBlock.SignatureBlock,
  savedSignaturePng: ByteArray?,
  onChange: (RichDocBlock.SignatureBlock) -> Unit,
) {
  Text(tr("Editar bloque de firma", "Edit signature block"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  AlignmentSelectorBar(selected = b.alignment, onSelect = { onChange(b.copy(alignment = it)) }, tagPrefix = "btn_doc_sig_align")
  OutlinedTextField(
    value = b.signerName,
    onValueChange = { onChange(b.copy(signerName = it.take(120))) },
    singleLine = true,
    label = { Text(tr("Nombre del firmante", "Signer name")) },
    modifier = Modifier.fillMaxWidth(),
  )
  OutlinedTextField(
    value = b.signerRole,
    onValueChange = { onChange(b.copy(signerRole = it.take(140))) },
    singleLine = true,
    label = { Text(tr("Cargo, cédula o tarjeta profesional", "Role, title, or ID number")) },
    modifier = Modifier.fillMaxWidth(),
  )
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(tr("Incluir fecha actual debajo", "Include current date below"), style = MaterialTheme.typography.bodyMedium)
    Switch(checked = b.includeDate, onCheckedChange = { onChange(b.copy(includeDate = it)) })
  }
  if (savedSignaturePng != null) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      val sigLabel = tr("Incrustar mi firma manuscrita guardada", "Embed my saved handwritten signature")
      Text(sigLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
      Switch(checked = b.signaturePng != null, onCheckedChange = { on -> onChange(b.copy(signaturePng = if (on) savedSignaturePng else null)) })
    }
  }
}

/** Diálogo de confirmación para reiniciar el borrador actual a una hoja en blanco. */
@Composable
internal fun RichDocResetConfirmDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
  val msg = tr(
    "Se reemplazará el contenido actual por un documento limpio en blanco. Puedes deshacer si cambias de opinión.",
    "Current content will be replaced with a clean blank document. You can undo if you change your mind.",
  )
  AlertDialog(
    onDismissRequest = onDismiss, title = { Text(tr("¿Reiniciar borrador?", "Reset draft?")) }, text = { Text(msg) },
    confirmButton = { Button(onClick = onConfirm, modifier = Modifier.testTag("btn_confirmar_limpiar_borrador")) { Text(tr("Reiniciar", "Reset")) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
  )
}
