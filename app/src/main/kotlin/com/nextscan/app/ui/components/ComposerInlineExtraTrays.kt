package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.WidthFull
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val BULLET_PREFIX_REGEX = Regex("^\\s*[•\\-*]\\s+")
private val NUMBERED_PREFIX_REGEX = Regex("^\\s*\\d+\\.\\s+")
private val SPANISH_LOCALE: Locale = Locale.forLanguageTag("es-ES")

/**
 * Alterna viñetas (`• `) en todas las líneas no vacías del bloque de texto.
 * Si el texto está vacío, inserta el primer marcador de viñeta listo para escribir.
 */
internal fun toggleBulletLines(text: String): String {
  if (text.isBlank()) return "• "
  val lines = text.split("\n")
  val nonBlank = lines.filter { it.isNotBlank() }
  val allBulleted = nonBlank.isNotEmpty() && nonBlank.all { it.trimStart().startsWith("• ") }
  return lines.joinToString("\n") { line ->
    when {
      line.isBlank() -> line
      allBulleted -> line.replaceFirst(BULLET_PREFIX_REGEX, "")
      else -> "• " + line.replaceFirst(NUMBERED_PREFIX_REGEX, "").replaceFirst(BULLET_PREFIX_REGEX, "")
    }
  }
}

/**
 * Alterna numeración secuencial (`1. `, `2. `, ...) en las líneas no vacías del texto.
 * Si el texto está vacío, inserta `"1. "` para iniciar una lista de inmediato.
 */
internal fun toggleNumberedLines(text: String): String {
  if (text.isBlank()) return "1. "
  val lines = text.split("\n")
  val nonBlank = lines.filter { it.isNotBlank() }
  val allNumbered = nonBlank.isNotEmpty() && nonBlank.all { NUMBERED_PREFIX_REGEX.containsMatchIn(it) }
  var index = 1
  return lines.joinToString("\n") { line ->
    when {
      line.isBlank() -> line
      allNumbered -> line.replaceFirst(NUMBERED_PREFIX_REGEX, "")
      else -> {
        val clean = line.replaceFirst(NUMBERED_PREFIX_REGEX, "").replaceFirst(BULLET_PREFIX_REGEX, "")
        "${index++}. $clean"
      }
    }
  }
}

/**
 * Rota el uso de mayúsculas/minúsculas siguiendo el ciclo `MAYÚSCULAS -> minúsculas -> Tipo Título`,
 * respetando acentos y ñ mediante localización en español.
 */
internal fun cycleTextCase(text: String): String {
  if (text.isBlank()) return text
  val upper = text.uppercase(SPANISH_LOCALE)
  val lower = text.lowercase(SPANISH_LOCALE)
  return when {
    text == upper && text != lower -> lower
    text == lower && text != upper -> toSpanishTitleCase(lower)
    else -> upper
  }
}

private fun toSpanishTitleCase(lowerText: String): String {
  val out = StringBuilder(lowerText.length)
  var capNext = true
  for (ch in lowerText) {
    if (capNext && ch.isLetter()) {
      out.append(ch.toString().uppercase(SPANISH_LOCALE))
      capNext = false
    } else {
      out.append(ch)
      capNext = ch.isWhitespace() || ch == '-' || ch == '/' || ch == '('
    }
  }
  return out.toString()
}

/** Devuelve la fecha actual formateada como `dd/MM/yyyy` para inserción rápida sobre documentos. */
internal fun formatTodayDateLabel(now: Date = Date()): String =
  SimpleDateFormat("dd/MM/yyyy", SPANISH_LOCALE).format(now)

/**
 * Bandeja expandible de espaciado tipográfico en vivo (interlineado, espaciado entre caracteres
 * `charSpacingPt`) y encuadre instantáneo del cuadro sobre la hoja (`Ancho hoja`, `Centrar`, `Ajustar`).
 */
@Composable
internal fun InlineSpacingTray(
  lineSpacingMult: Float,
  charSpacingPt: Float,
  onChangeLineSpacing: (Float) -> Unit,
  onChangeCharSpacingPt: (Float) -> Unit,
  onAlignBoxOnPage: (LayerPageAlignMode) -> Unit,
  onAutoFitBox: () -> Unit,
  onClose: () -> Unit,
) {
  val linePresets = listOf(1.0f to "1.0×", 1.2f to "1.2×", 1.45f to "1.45×", 1.7f to "1.7×")
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          Icons.Rounded.FormatLineSpacing,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        linePresets.forEach { (preset, label) ->
          val tagSuffix = (preset * 100f).roundToInt()
          FilterChip(
            selected = abs(lineSpacingMult - preset) < 0.05f,
            onClick = { onChangeLineSpacing(preset) },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("chip_inline_interlineado_$tagSuffix"),
          )
        }
      }
      IconButton(onClick = onClose, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
        Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close"), modifier = Modifier.size(18.dp))
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = tr("Letras:", "Tracking:"),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      IconButton(
        onClick = { onChangeCharSpacingPt((charSpacingPt - 0.25f).coerceIn(-0.5f, 4.0f)) },
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_inline_tracking_menos"),
      ) {
        Icon(Icons.Rounded.Remove, contentDescription = tr("Juntar letras", "Tighten tracking"), modifier = Modifier.size(18.dp))
      }
      Text(
        text = String.format(Locale.US, "%+.2f", charSpacingPt),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.widthIn(min = 42.dp),
      )
      IconButton(
        onClick = { onChangeCharSpacingPt((charSpacingPt + 0.25f).coerceIn(-0.5f, 4.0f)) },
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_inline_tracking_mas"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = tr("Separar letras", "Loosen tracking"), modifier = Modifier.size(18.dp))
      }
      TextButton(
        onClick = { onChangeCharSpacingPt(0f) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_tracking_cero"),
      ) {
        Text("0", fontWeight = FontWeight.SemiBold)
      }
      AssistChip(
        onClick = { onAlignBoxOnPage(LayerPageAlignMode.FULL_WIDTH) },
        leadingIcon = { Icon(Icons.Rounded.WidthFull, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Ancho hoja", "Full width"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_ancho_hoja"),
      )
      AssistChip(
        onClick = { onAlignBoxOnPage(LayerPageAlignMode.CENTER_H) },
        leadingIcon = { Icon(Icons.Rounded.FormatAlignCenter, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Centrar", "Center"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_centrar_caja"),
      )
      AssistChip(
        onClick = onAutoFitBox,
        leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Ajustar", "Auto-fit"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_ajustar_caja"),
      )
    }
  }
}

/**
 * Bandeja expandible de utilidades de redacción directa: viñetas, listas numeradas, cambio de
 * mayúsculas/minúsculas, inserción de fecha actual y copiar/pegar estilo entre bloques.
 */
@Composable
internal fun InlineTextUtilsTray(
  hasCopiedStyle: Boolean,
  onToggleBullets: () -> Unit,
  onToggleNumbered: () -> Unit,
  onCycleCase: () -> Unit,
  onInsertDate: () -> Unit,
  onCopyStyle: () -> Unit,
  onPasteStyle: () -> Unit,
  onClose: () -> Unit,
  onPasteReplaceText: (() -> Unit)? = null,
  onCopyText: (() -> Unit)? = null,
  onClearText: (() -> Unit)? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (onPasteReplaceText != null) {
        AssistChip(
          onClick = onPasteReplaceText,
          leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("Pegar y reemplazar", "Paste & replace"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_pegar_reemplazar"),
        )
      }
      if (onCopyText != null) {
        AssistChip(
          onClick = onCopyText,
          leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("Copiar texto", "Copy text"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_copiar_texto"),
        )
      }
      if (onClearText != null) {
        AssistChip(
          onClick = onClearText,
          leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("Vaciar", "Clear"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_vaciar"),
        )
      }
      AssistChip(
        onClick = onToggleBullets,
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Viñetas", "Bullets"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_vinetas"),
      )
      AssistChip(
        onClick = onToggleNumbered,
        leadingIcon = { Icon(Icons.Rounded.FormatListNumbered, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Numerar", "Numbered"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_numerada"),
      )
      AssistChip(
        onClick = onCycleCase,
        leadingIcon = { Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Aa Mayús.", "Aa Case"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_mayus"),
      )
      AssistChip(
        onClick = onInsertDate,
        leadingIcon = { Icon(Icons.Rounded.Today, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Fecha", "Date"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_fecha"),
      )
      AssistChip(
        onClick = onCopyStyle,
        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("Copiar estilo", "Copy style"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_copiar_estilo"),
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
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_pegar_estilo"),
        )
      }
    }
    IconButton(onClick = onClose, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
      Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close"), modifier = Modifier.size(18.dp))
    }
  }
}
