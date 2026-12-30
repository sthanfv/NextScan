package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.OFFICE_INK_PALETTE
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocFontFamily
import com.nextscan.app.ui.theme.tr

/** Mapea la alineación del documento a `TextAlign` de Compose para vista previa fiel tipo hoja. */
internal fun ComposerTextAlignment.toComposeAlign(): TextAlign =
  when (this) {
    ComposerTextAlignment.LEFT -> TextAlign.Start
    ComposerTextAlignment.CENTER -> TextAlign.Center
    ComposerTextAlignment.RIGHT -> TextAlign.End
    ComposerTextAlignment.JUSTIFY -> TextAlign.Justify
  }

internal fun RichDocFontFamily.toComposeFont(): FontFamily =
  when (this) {
    RichDocFontFamily.SANS -> FontFamily.SansSerif
    RichDocFontFamily.SERIF -> FontFamily.Serif
    RichDocFontFamily.MONO -> FontFamily.Monospace
  }

/** Barra de 4 botones de alineación (Izquierda, Centro, Derecha, Justificado) con áreas táctiles ≥ 48 dp. */
@Composable
internal fun AlignmentSelectorBar(
  selected: ComposerTextAlignment,
  onSelect: (ComposerTextAlignment) -> Unit,
  tagPrefix: String,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    val items =
      listOf(
        Triple(ComposerTextAlignment.LEFT, Icons.AutoMirrored.Rounded.FormatAlignLeft, tr("Izquierda", "Left")),
        Triple(ComposerTextAlignment.CENTER, Icons.Rounded.FormatAlignCenter, tr("Centrado", "Center")),
        Triple(ComposerTextAlignment.RIGHT, Icons.AutoMirrored.Rounded.FormatAlignRight, tr("Derecha", "Right")),
        Triple(ComposerTextAlignment.JUSTIFY, Icons.Rounded.FormatAlignJustify, tr("Justificado", "Justify")),
      )
    items.forEach { (align, icon, label) ->
      FilledTonalIconToggleButton(
        checked = selected == align,
        onCheckedChange = { if (it) onSelect(align) },
        modifier = Modifier.testTag("${tagPrefix}_${align.name.lowercase()}"),
      ) {
        Icon(icon, contentDescription = label)
      }
    }
  }
}

/** Fila accesible (`≥ 48 dp` por muestra) para elegir colores corporativos en títulos, párrafos, tablas y recuadros. */
@Composable
internal fun OfficeColorSwatchRow(
  selectedRgb: Int,
  onSelect: (Int) -> Unit,
  tagPrefix: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    OFFICE_INK_PALETTE.forEachIndexed { idx, (label, rgb) ->
      val isSelected = (selectedRgb and 0xFFFFFF) == (rgb and 0xFFFFFF)
      IconButton(onClick = { onSelect(rgb) }, modifier = Modifier.testTag("${tagPrefix}_$idx")) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.size(28.dp).background(Color(0xFF000000 or rgb.toLong()), CircleShape),
        ) {
          if (isSelected) {
            Icon(Icons.Rounded.Check, tr("$label (seleccionado)", "$label (selected)"), tint = Color.White, modifier = Modifier.size(16.dp))
          }
        }
      }
    }
  }
}

/** Franja interactiva tipo margen de papel para visualizar y editar encabezado o pie de página desde el lienzo. */
@Composable
internal fun RichDocSheetChromeStrip(
  label: String,
  value: String,
  placeholder: String,
  trailingBadge: String? = null,
  tag: String,
  onClick: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = cs.surfaceContainerLow,
    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
    modifier = Modifier.fillMaxWidth().testTag(tag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.primary, fontWeight = FontWeight.SemiBold)
        Text(
          text = value.ifBlank { placeholder },
          style = MaterialTheme.typography.bodySmall,
          color = if (value.isBlank()) cs.onSurfaceVariant else cs.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (!trailingBadge.isNullOrBlank()) {
        Text(trailingBadge, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, fontWeight = FontWeight.Medium)
      }
    }
  }
}

/** Tarjeta de vista previa en vivo sobre papel para cada bloque del documento multipágina. */
@Composable
internal fun RichDocBlockPreviewCard(
  block: RichDocBlock,
  fontFamily: RichDocFontFamily,
  index: Int,
  total: Int,
  onEdit: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val composeFont = fontFamily.toComposeFont()
  val isEditable = block !is RichDocBlock.Divider && block !is RichDocBlock.PageBreak

  Surface(
    onClick = { if (isEditable) onEdit() },
    enabled = isEditable,
    shape = RoundedCornerShape(14.dp),
    color = Color.White,
    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
    tonalElevation = 1.dp,
    modifier = Modifier.fillMaxWidth().testTag("bloque_doc_$index"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = blockBadgeLabel(block),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = cs.primary,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (isEditable) {
            IconButton(onClick = onEdit, modifier = Modifier.testTag("btn_editar_bloque_$index")) {
              Icon(Icons.Rounded.Edit, tr("Editar bloque", "Edit block"), modifier = Modifier.size(18.dp), tint = cs.primary)
            }
          }
          IconButton(onClick = onMoveUp, enabled = index > 0) {
            Icon(Icons.Rounded.ArrowUpward, tr("Subir bloque", "Move block up"), modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onMoveDown, enabled = index < total - 1) {
            Icon(Icons.Rounded.ArrowDownward, tr("Bajar bloque", "Move block down"), modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onDuplicate) {
            Icon(Icons.Rounded.ContentCopy, tr("Duplicar bloque", "Duplicate block"), modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onDelete, enabled = total > 1) {
            Icon(Icons.Rounded.DeleteOutline, tr("Eliminar bloque", "Delete block"), modifier = Modifier.size(18.dp), tint = cs.error)
          }
        }
      }
      RichDocBlockVisualBody(block = block, composeFont = composeFont)
    }
  }
}

@Composable
private fun blockBadgeLabel(block: RichDocBlock): String =
  when (block) {
    is RichDocBlock.Heading -> tr("Título H${block.level} · ${block.alignment.labelEs}", "Heading H${block.level} · ${block.alignment.labelEn}")
    is RichDocBlock.Paragraph -> tr("Párrafo · ${block.alignment.labelEs}", "Paragraph · ${block.alignment.labelEn}")
    is RichDocBlock.BulletList ->
      if (block.ordered) tr("Lista numerada (${block.items.size})", "Numbered list (${block.items.size})")
      else tr("Viñetas (${block.items.size})", "Bullet list (${block.items.size})")
    is RichDocBlock.Table -> tr("Tabla · ${block.headers.size} col. × ${block.rows.size} filas", "Table · ${block.headers.size} cols × ${block.rows.size} rows")
    is RichDocBlock.Callout -> tr("Recuadro destacado", "Callout box")
    is RichDocBlock.Divider -> tr("Línea divisoria", "Divider line")
    is RichDocBlock.PageBreak -> tr("Salto de página manual", "Manual page break")
    is RichDocBlock.SignatureBlock -> tr("Bloque de firma · ${block.alignment.labelEs}", "Signature block · ${block.alignment.labelEn}")
  }

@Composable
private fun RichDocBlockVisualBody(block: RichDocBlock, composeFont: FontFamily) {
  when (block) {
    is RichDocBlock.Heading -> {
      val sz =
        when (block.level) {
          1 -> 18.sp
          2 -> 15.sp
          else -> 13.5.sp
        }
      Text(
        text = block.text.ifBlank { tr("(Título vacío — toca para escribir)", "(Empty heading — tap to write)") },
        fontFamily = composeFont,
        fontSize = sz,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF000000 or block.colorRgb.toLong()),
        textAlign = block.alignment.toComposeAlign(),
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
      )
    }
    is RichDocBlock.Paragraph -> {
      Text(
        text = block.text.ifBlank { tr("(Párrafo vacío — toca para escribir)", "(Empty paragraph — tap to write)") },
        fontFamily = composeFont,
        fontSize = (block.fontSizePt + 1.5f).coerceIn(11f, 22f).sp,
        lineHeight = ((block.fontSizePt + 1.5f) * block.lineSpacingMult).coerceIn(15f, 36f).sp,
        fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (block.isUnderline) TextDecoration.Underline else TextDecoration.None,
        color = Color(0xFF000000 or block.colorRgb.toLong()),
        textAlign = block.alignment.toComposeAlign(),
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
      )
    }
    is RichDocBlock.BulletList -> {
      Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        block.items.forEachIndexed { idx, item ->
          Row(modifier = Modifier.fillMaxWidth()) {
            Text(
              if (block.ordered) "${idx + 1}. " else "• ",
              fontFamily = composeFont,
              fontWeight = FontWeight.SemiBold,
              color = Color(0xFF1E293B),
              fontSize = 13.sp,
            )
            Text(
              item,
              fontFamily = composeFont,
              color = Color(0xFF111114),
              fontSize = 13.sp,
              textAlign = block.alignment.toComposeAlign(),
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }
    is RichDocBlock.Table -> {
      Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        val accent = Color(0xFF000000 or block.accentRgb.toLong())
        Row(modifier = Modifier.fillMaxWidth().background(accent, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).padding(6.dp)) {
          block.headers.forEach { h ->
            Text(
              h, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
              maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 3.dp),
            )
          }
        }
        block.rows.take(5).forEachIndexed { rIdx, row ->
          val bg = if (block.stripedRows && rIdx % 2 == 1) Color(0xFFF1F5F9) else Color.White
          Row(modifier = Modifier.fillMaxWidth().background(bg).padding(6.dp)) {
            block.headers.indices.forEach { cIdx ->
              Text(
                row.getOrNull(cIdx).orEmpty(), color = Color(0xFF1E293B), fontSize = 11.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 3.dp),
              )
            }
          }
          HorizontalDivider(color = Color(0xFFE2E8F0))
        }
        if (block.rows.size > 5) {
          Text(
            tr("… y ${block.rows.size - 5} filas más (se imprimen completas en el PDF)", "… and ${block.rows.size - 5} more rows (printed in full in PDF)"),
            style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B), modifier = Modifier.padding(top = 4.dp),
          )
        }
      }
    }
    is RichDocBlock.Callout -> {
      val accent = Color(0xFF000000 or block.accentRgb.toLong())
      Row(
        modifier = Modifier.fillMaxWidth().background(accent.copy(alpha = 0.10f), RoundedCornerShape(8.dp)).padding(10.dp),
      ) {
        Box(modifier = Modifier.width(3.dp).height(42.dp).background(accent, RoundedCornerShape(2.dp)))
        Spacer(modifier = Modifier.width(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(block.title, fontWeight = FontWeight.Bold, color = accent, fontSize = 13.sp, fontFamily = composeFont)
          Text(block.body, color = Color(0xFF1E293B), fontSize = 12.sp, fontFamily = composeFont, textAlign = TextAlign.Justify)
        }
      }
    }
    is RichDocBlock.Divider -> {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Icon(Icons.Rounded.HorizontalRule, contentDescription = null, tint = Color(0xFF94A3B8))
        HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFCBD5E1))
      }
    }
    is RichDocBlock.PageBreak -> {
      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
      ) {
        Text(
          text = tr("── Salto de página: inicia una nueva hoja aquí ──", "── Page break: starts a new page here ──"),
          style = MaterialTheme.typography.labelSmall,
          textAlign = TextAlign.Center,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
      }
    }
    is RichDocBlock.SignatureBlock -> {
      Column(
        horizontalAlignment = when (block.alignment) {
          ComposerTextAlignment.CENTER -> Alignment.CenterHorizontally
          ComposerTextAlignment.RIGHT -> Alignment.End
          else -> Alignment.Start
        },
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
      ) {
        if (block.signaturePng != null) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Rounded.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Text(
              text = tr("Firma manuscrita incluida", "Handwritten signature included"),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        HorizontalDivider(modifier = Modifier.fillMaxWidth(0.55f).padding(vertical = 4.dp), color = Color(0xFF334155))
        Text(block.signerName, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF0F172A), fontFamily = composeFont)
        if (block.signerRole.isNotBlank()) {
          Text(block.signerRole, fontSize = 11.5.sp, color = Color(0xFF475569), fontFamily = composeFont)
        }
      }
    }
  }
}
