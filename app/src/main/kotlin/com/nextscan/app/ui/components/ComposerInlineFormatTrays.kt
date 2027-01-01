package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.ui.theme.tr
import java.util.Locale
import kotlin.math.roundToInt

/** Bandeja expandible de tamaño numérico y slider preciso para la barra de formato en línea. */
@Composable
internal fun InlineSizeTray(
  fontSizePt: Float,
  onChangeFontSizePt: (Float) -> Unit,
  onFontSizeChangeFinished: () -> Unit = {},
  onClose: () -> Unit,
) {
  val sizeText = String.format(Locale.US, "%.1f pt", fontSizePt)
  Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = tr("Tamaño: $sizeText", "Size: $sizeText"),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = {
            onChangeFontSizePt((fontSizePt - 0.5f).coerceAtLeast(6.5f))
            onFontSizeChangeFinished()
          },
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_inline_tamano_menos"),
        ) {
          Icon(Icons.Rounded.Remove, contentDescription = tr("Reducir tamaño", "Decrease size"), modifier = Modifier.size(20.dp))
        }
        Text(
          text = String.format(Locale.US, "%.0f", fontSizePt),
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.width(30.dp),
        )
        IconButton(
          onClick = {
            onChangeFontSizePt((fontSizePt + 0.5f).coerceAtMost(36f))
            onFontSizeChangeFinished()
          },
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_inline_tamano_mas"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = tr("Aumentar tamaño", "Increase size"), modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onClose, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
          Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close"), modifier = Modifier.size(18.dp))
        }
      }
    }
    Slider(
      value = fontSizePt,
      onValueChange = { onChangeFontSizePt((it * 2f).roundToInt() / 2f) },
      onValueChangeFinished = onFontSizeChangeFinished,
      valueRange = 6.5f..36f,
      modifier = Modifier.fillMaxWidth().testTag("slider_inline_tamano"),
    )
  }
}

/** Bandeja expandible de color de tinta y fondo de cobertura (tono de papel o blanco). */
@Composable
internal fun InlineColorTray(
  textRgb: Int,
  detectedInkRgb: Int,
  coverBackground: Boolean,
  useSampledPaper: Boolean,
  onSelectTextRgb: (Int) -> Unit,
  onToggleCoverBackground: (Boolean) -> Unit,
  onToggleUseSampledPaper: (Boolean) -> Unit,
  onClose: () -> Unit,
) {
  val standardInks = listOf(0x111114, 0x1E3A8A, 0x0A84FF, 0x15803D, 0xD92D20, 0x6D28D9)
  val inkList = if (detectedInkRgb !in standardInks) listOf(detectedInkRgb) + standardInks else standardInks
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Icon(
          Icons.Rounded.Palette,
          contentDescription = null,
          modifier = Modifier.padding(end = 4.dp).size(18.dp),
          tint = MaterialTheme.colorScheme.primary,
        )
        inkList.forEach { rgb ->
          val isSel = textRgb == rgb
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable { onSelectTextRgb(rgb) }
                .testTag("color_inline_${rgb.toString(16)}"),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(32.dp)
                  .clip(CircleShape)
                  .background(Color(0xFF000000L or rgb.toLong()))
                  .border(
                    width = if (isSel) 2.5.dp else 1.dp,
                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                  ),
            ) {
              if (isSel) {
                val checkTint = if (Color(0xFF000000L or rgb.toLong()).luminance() > 0.55f) Color(0xFF111114) else Color.White
                Icon(
                  Icons.Rounded.Check,
                  contentDescription = tr("Color seleccionado", "Selected color"),
                  tint = checkTint,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
      IconButton(onClick = onClose, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
        Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close"), modifier = Modifier.size(18.dp))
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = coverBackground,
        onClick = { onToggleCoverBackground(!coverBackground) },
        label = { Text(tr("Cubrir fondo", "Cover background"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.heightIn(min = 48.dp),
      )
      if (coverBackground) {
        FilterChip(
          selected = useSampledPaper,
          onClick = { onToggleUseSampledPaper(true) },
          label = { Text(tr("Tono papel", "Paper tone"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp),
        )
        FilterChip(
          selected = !useSampledPaper,
          onClick = { onToggleUseSampledPaper(false) },
          label = { Text(tr("Blanco", "White"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp),
        )
      }
    }
  }
}

/** Bandeja expandible horizontal de selección rápida de fuentes e importación adicional. */
@Composable
internal fun InlineFontTray(
  availableFonts: List<EditorFontDescriptor>,
  activeFont: EditorFontDescriptor,
  onSelectFont: (EditorFontDescriptor) -> Unit,
  onOpenAddFontDialog: () -> Unit,
  onClose: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      availableFonts.forEach { font ->
        FilterChip(
          selected = font.id == activeFont.id,
          onClick = { onSelectFont(font) },
          label = { Text(font.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp),
        )
      }
      TextButton(onClick = onOpenAddFontDialog, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_mas_fuentes")) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(tr("Más", "More"))
      }
    }
    IconButton(onClick = onClose, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
      Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar", "Close"), modifier = Modifier.size(18.dp))
    }
  }
}
