package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.ui.theme.tr
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Panel inferior compacto y 100 % opaco con 4 pestañas (`Fuente | Tamaño | Párrafo | Corrector`)
 * que permanece acoplado bajo el lienzo para ver cada cambio **en vivo sobre la hoja real**.
 */
@Composable
internal fun DirectStudioInlineStylePanel(
  availableFonts: List<EditorFontDescriptor>,
  selectedFont: EditorFontDescriptor,
  fontSizePt: Float,
  isBold: Boolean,
  isItalic: Boolean,
  lineSpacingMult: Float,
  textRgb: Int,
  detectedInkRgb: Int,
  coverBackground: Boolean,
  useSampledPaperColor: Boolean,
  textAlignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
  onSelectFont: (EditorFontDescriptor) -> Unit,
  onOpenAddFontDialog: () -> Unit,
  onChangeFontSizePt: (Float) -> Unit,
  onToggleBold: () -> Unit,
  onToggleItalic: () -> Unit,
  onSelectLineSpacing: (Float) -> Unit,
  onSelectTextRgb: (Int) -> Unit,
  onToggleCoverBackground: (Boolean) -> Unit,
  onToggleUseSampledPaper: (Boolean) -> Unit,
  onSelectAlignment: (ComposerTextAlignment) -> Unit = {},
  onApplyBoxPreset: (widthNorm: Float, heightNorm: Float) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  val tabs =
    listOf(
      "fuente" to tr("Fuente", "Font"),
      "tamaño" to tr("Tamaño", "Size"),
      "párrafo" to tr("Párrafo", "Paragraph"),
      "corrector" to tr("Corrector", "Whiteout"),
    )
  val chipColors =
    FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
      selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )

  Surface(
    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor = MaterialTheme.colorScheme.onSurface,
    tonalElevation = 4.dp,
    shadowElevation = 8.dp,
    modifier = Modifier.fillMaxWidth().testTag("sheet_estilo_tipografico"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = tr("Estilo en vivo", "Live style"),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_panel_estilo")) {
          Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar panel de estilo", "Close style panel"), modifier = Modifier.size(20.dp))
        }
      }

      PrimaryTabRow(
        selectedTabIndex = selectedTab,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth(),
      ) {
        tabs.forEachIndexed { idx, (tagKey, title) ->
          Tab(
            selected = selectedTab == idx,
            onClick = { selectedTab = idx },
            modifier = Modifier.heightIn(min = 48.dp).testTag("tab_estilo_$tagKey"),
            text = {
              Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
          )
        }
      }

      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = 128.dp, max = 188.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when (selectedTab) {
          0 -> {
            // Pestaña 1: Familia tipográfica en cuadrícula simétrica de 2 columnas
            val fontItems = availableFonts.map { it to false }
            val allPairs = (fontItems + (null to true)).chunked(2)
            allPairs.forEach { rowPair ->
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowPair.forEach { (font, isMoreBtn) ->
                  if (isMoreBtn || font == null) {
                    FilterChip(
                      selected = false,
                      onClick = onOpenAddFontDialog,
                      leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                      label = { Text(tr("Más fuentes", "More fonts"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                      modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_mas_fuentes_estudio"),
                    )
                  } else {
                    FilterChip(
                      selected = font.id == selectedFont.id,
                      onClick = { onSelectFont(font) },
                      colors = chipColors,
                      label = { Text(font.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                      modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chip_fuente_${font.id}"),
                    )
                  }
                }
                if (rowPair.size == 1) Spacer(modifier = Modifier.weight(1f))
              }
            }
          }

          1 -> {
            // Pestaña 2: Tamaño pt + Negrita / Cursiva
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              val sizeStr = String.format(Locale.US, "%.1f", fontSizePt)
              Text(
                text = tr("Tamaño: $sizeStr pt", "Size: $sizeStr pt"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onChangeFontSizePt((fontSizePt - 0.5f).coerceAtLeast(6.5f)) }) {
                  Icon(Icons.Rounded.Remove, contentDescription = tr("Reducir tamaño", "Decrease size"), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { onChangeFontSizePt((fontSizePt + 0.5f).coerceAtMost(36f)) }) {
                  Icon(Icons.Rounded.Add, contentDescription = tr("Aumentar tamaño", "Increase size"), modifier = Modifier.size(20.dp))
                }
              }
            }
            @Suppress("DEPRECATION")
            Slider(
              value = fontSizePt,
              onValueChange = { onChangeFontSizePt((it * 2f).roundToInt() / 2f) },
              valueRange = 6.5f..36f,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = isBold,
                onClick = onToggleBold,
                colors = chipColors,
                label = { Text(tr("Negrita", "Bold"), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chip_negrita_estudio"),
              )
              FilterChip(
                selected = isItalic,
                onClick = onToggleItalic,
                colors = chipColors,
                label = { Text(tr("Cursiva", "Italic"), fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chip_cursiva_estudio"),
              )
            }
          }

          2 -> {
            // Pestaña 3: Alineación (2x2 simétrico) + Interlineado (2x2 simétrico)
            ComposerTextAlignment.entries.chunked(2).forEach { pair ->
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { align ->
                  val alignLabel =
                    when (align) {
                      ComposerTextAlignment.LEFT -> tr("Izquierda", "Left")
                      ComposerTextAlignment.CENTER -> tr("Centro", "Center")
                      ComposerTextAlignment.RIGHT -> tr("Derecha", "Right")
                      ComposerTextAlignment.JUSTIFY -> tr("Justificado", "Justify")
                    }
                  FilterChip(
                    selected = textAlignment == align,
                    onClick = { onSelectAlignment(align) },
                    colors = chipColors,
                    label = { Text(alignLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chip_alineacion_${align.name.lowercase()}"),
                  )
                }
              }
            }
            val spacingOpts =
              listOf(
                1.05f to tr("Compacto 1.0×", "Compact 1.0×"),
                1.22f to tr("Normal 1.2×", "Normal 1.2×"),
                1.45f to tr("Amplio 1.45×", "Wide 1.45×"),
                1.70f to tr("Doble 1.7×", "Double 1.7×"),
              )
            spacingOpts.chunked(2).forEach { pair ->
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (mult, lbl) ->
                  FilterChip(
                    selected = abs(lineSpacingMult - mult) < 0.08f,
                    onClick = { onSelectLineSpacing(mult) },
                    colors = chipColors,
                    label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  )
                }
              }
            }
          }

          else -> {
            // Pestaña 4: Corrector de fondo + Tintas (muestras circulares) + Caja (2x2 simétrico)
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Checkbox(
                checked = coverBackground,
                onCheckedChange = onToggleCoverBackground,
                modifier = Modifier.testTag("chk_corrector_fondo"),
              )
              Text(tr("Cubrir fondo anterior", "Cover previous background"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
            if (coverBackground) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                  selected = useSampledPaperColor,
                  onClick = { onToggleUseSampledPaper(true) },
                  colors = chipColors,
                  label = { Text(tr("Tono del papel", "Paper tone"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chip_tono_papel"),
                )
                FilterChip(
                  selected = !useSampledPaperColor,
                  onClick = { onToggleUseSampledPaper(false) },
                  colors = chipColors,
                  label = { Text(tr("Blanco puro", "Pure white"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chip_blanco_puro"),
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(tr("Tinta:", "Ink:"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
              val standardInks = listOf(0x111114, 0x1E3A8A, 0x0A84FF, 0x15803D, 0xD92D20)
              val inkList = if (detectedInkRgb !in standardInks) listOf(detectedInkRgb) + standardInks else standardInks
              inkList.forEach { rgb ->
                val isSel = textRgb == rgb
                Box(
                  contentAlignment = Alignment.Center,
                  modifier =
                    Modifier
                      .minimumInteractiveComponentSize()
                      .size(30.dp)
                      .clip(CircleShape)
                      .background(Color(0xFF000000L or rgb.toLong()))
                      .border(
                        width = if (isSel) 2.5.dp else 1.dp,
                        color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                      )
                      .clickable { onSelectTextRgb(rgb) },
                ) {
                  if (isSel) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
              }
            }
            val presets =
              listOf(
                Triple("palabra" to tr("Palabra", "Word"), 0.20f, 0.024f),
                Triple("1_línea" to tr("1 línea", "1 line"), 0.74f, 0.025f),
                Triple("3_líneas" to tr("3 líneas", "3 lines"), 0.76f, 0.068f),
                Triple("párrafo" to tr("Párrafo", "Paragraph"), 0.80f, 0.14f),
              )
            presets.chunked(2).forEach { pair ->
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (keyAndLbl, pw, ph) ->
                  val (key, lbl) = keyAndLbl
                  FilterChip(
                    selected = false,
                    onClick = { onApplyBoxPreset(pw, ph) },
                    label = { Text(tr("Caja: $lbl", "Box: $lbl"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("preset_caja_$key"),
                  )
                }
              }
            }
          }
        }
      }
      Spacer(modifier = Modifier.height(4.dp))
    }
  }
}
