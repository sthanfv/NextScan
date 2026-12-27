package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.EditorFontDescriptor
import java.util.Locale

/**
 * Controles tipográficos y de parche corrector para el Estudio Directo de Página (`v1.11.0`):
 * selector de fuentes de fábrica e instaladas, aviso seguro cuando el PDF usa una fuente externa,
 * tamaño exacto en `pt`, negrita, cursiva, interlineado, tono real del papel y presets elásticos.
 */
@Composable
internal fun DirectStudioTypographyBar(
  availableFonts: List<EditorFontDescriptor>,
  selectedFont: EditorFontDescriptor,
  missingExternalFont: String?,
  isDownloadingFont: Boolean,
  fontSizePt: Float,
  isBold: Boolean,
  isItalic: Boolean,
  lineSpacingMult: Float,
  textRgb: Int,
  detectedInkRgb: Int,
  coverBackground: Boolean,
  useSampledPaperColor: Boolean,
  onSelectFont: (EditorFontDescriptor) -> Unit,
  onRequestGoogleFontDownload: (String) -> Unit,
  onRequestLocalFontImport: () -> Unit,
  onChangeFontSizePt: (Float) -> Unit,
  onToggleBold: () -> Unit,
  onToggleItalic: () -> Unit,
  onSelectLineSpacing: (Float) -> Unit,
  onSelectTextRgb: (Int) -> Unit,
  onToggleCoverBackground: (Boolean) -> Unit,
  onToggleUseSampledPaper: (Boolean) -> Unit,
  onApplyBoxPreset: (widthNorm: Float, heightNorm: Float) -> Unit,
) {
  var showManualFontPrompt by remember { mutableStateOf(false) }

  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    if (!missingExternalFont.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Fuente detectada: «$missingExternalFont»",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Usando equivalente local. Puedes descargarla con verificación segura.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(
            enabled = !isDownloadingFont,
            onClick = { onRequestGoogleFontDownload(missingExternalFont) },
            modifier = Modifier.testTag("btn_descargar_fuente_detectada"),
          ) {
            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(if (isDownloadingFont) "Verificando…" else "Descargar")
          }
        }
      }
    }

    // Fila 1: Familia tipográfica + tamaño exacto en pt + Negrita / Cursiva + Interlineado
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      availableFonts.forEach { font ->
        FilterChip(
          selected = font.id == selectedFont.id,
          onClick = { onSelectFont(font) },
          label = { Text(font.displayName, maxLines = 1) },
          modifier = Modifier.testTag("chip_fuente_${font.id}"),
        )
      }
      FilterChip(
        selected = false,
        onClick = { showManualFontPrompt = true },
        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp)) },
        label = { Text("Más fuentes") },
        modifier = Modifier.testTag("btn_mas_fuentes_estudio"),
      )

      IconButton(
        onClick = { onChangeFontSizePt((fontSizePt - 0.5f).coerceAtLeast(6.5f)) },
        modifier = Modifier.size(34.dp),
      ) { Icon(Icons.Rounded.Remove, contentDescription = "Reducir letra", modifier = Modifier.size(16.dp)) }
      Text(
        text = "${String.format(Locale.US, "%.1f", fontSizePt)} pt",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
      )
      IconButton(
        onClick = { onChangeFontSizePt((fontSizePt + 0.5f).coerceAtMost(42f)) },
        modifier = Modifier.size(34.dp),
      ) { Icon(Icons.Rounded.Add, contentDescription = "Aumentar letra", modifier = Modifier.size(16.dp)) }

      FilterChip(
        selected = isBold,
        onClick = onToggleBold,
        label = { Text("N", fontWeight = FontWeight.ExtraBold) },
        modifier = Modifier.testTag("chip_negrita_estudio"),
      )
      FilterChip(
        selected = isItalic,
        onClick = onToggleItalic,
        label = { Text("K", fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold) },
        modifier = Modifier.testTag("chip_cursiva_estudio"),
      )

      listOf(1.05f to "1.0×", 1.22f to "1.2×", 1.45f to "1.45×", 1.70f to "1.7×").forEach { (mult, lbl) ->
        FilterChip(
          selected = kotlin.math.abs(lineSpacingMult - mult) < 0.08f,
          onClick = { onSelectLineSpacing(mult) },
          label = { Text("Línea $lbl") },
        )
      }
    }

    // Fila 2: Corrector elástico (tono real del papel vs blanco), colores de tinta y presets de caja
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
          checked = coverBackground,
          onCheckedChange = onToggleCoverBackground,
          modifier = Modifier.testTag("chk_corrector_fondo"),
        )
        Text("Corrector", style = MaterialTheme.typography.bodySmall)
      }
      if (coverBackground) {
        FilterChip(
          selected = useSampledPaperColor,
          onClick = { onToggleUseSampledPaper(true) },
          label = { Text("Tono papel") },
          modifier = Modifier.testTag("chip_tono_papel"),
        )
        FilterChip(
          selected = !useSampledPaperColor,
          onClick = { onToggleUseSampledPaper(false) },
          label = { Text("Blanco puro") },
          modifier = Modifier.testTag("chip_blanco_puro"),
        )
      }

      val inkOptions =
        buildList {
          if (detectedInkRgb !in listOf(0x111114, 0x0A84FF, 0xD92D20)) {
            add("Original" to detectedInkRgb)
          }
          add("Negro" to 0x111114)
          add("Azul" to 0x0A84FF)
          add("Rojo" to 0xD92D20)
        }
      inkOptions.forEach { (lbl, rgb) ->
        FilterChip(selected = textRgb == rgb, onClick = { onSelectTextRgb(rgb) }, label = { Text(lbl) })
      }

      listOf(
        Triple("Palabra", 0.20f, 0.024f),
        Triple("1 línea", 0.74f, 0.025f),
        Triple("3 líneas", 0.76f, 0.068f),
        Triple("Párrafo", 0.80f, 0.14f),
      ).forEach { (lbl, pw, ph) ->
        FilterChip(
          selected = false,
          onClick = { onApplyBoxPreset(pw, ph) },
          label = { Text(lbl) },
          modifier = Modifier.testTag("preset_caja_${lbl.lowercase().replace(' ', '_')}"),
        )
      }
    }
  }

  if (showManualFontPrompt) {
    AddFontChoiceDialog(
      initialQuery = missingExternalFont.orEmpty(),
      onDismiss = { showManualFontPrompt = false },
      onImportLocalFile = {
        showManualFontPrompt = false
        onRequestLocalFontImport()
      },
      onDownloadFromGoogleFonts = { query ->
        showManualFontPrompt = false
        onRequestGoogleFontDownload(query)
      },
    )
  }
}

/** Diálogo explícito y transparente para importar `.ttf`/`.otf` local o consultar Google Fonts bajo permiso. */
@Composable
internal fun AddFontChoiceDialog(
  initialQuery: String = "",
  onDismiss: () -> Unit,
  onImportLocalFile: () -> Unit,
  onDownloadFromGoogleFonts: (String) -> Unit,
) {
  var familyQuery by remember { mutableStateOf(initialQuery) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Añadir fuente tipográfica", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "1. Descarga verificada desde Google Fonts (HTTPS cifrado + auditoría binaria SFNT sin enviar datos de tu documento):",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = familyQuery,
          onValueChange = { familyQuery = it.take(44) },
          singleLine = true,
          label = { Text("Nombre de la fuente") },
          placeholder = { Text("Ej. Montserrat, Lora, Merriweather, Oswald") },
          modifier = Modifier.fillMaxWidth().testTag("input_buscar_google_font"),
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf("Montserrat", "Lora", "Open Sans", "Merriweather").forEach { suggestion ->
            FilterChip(
              selected = familyQuery.equals(suggestion, ignoreCase = true),
              onClick = { familyQuery = suggestion },
              label = { Text(suggestion) },
            )
          }
        }
        OutlinedButton(
          onClick = onImportLocalFile,
          modifier = Modifier.fillMaxWidth().testTag("btn_importar_fuente_archivo"),
        ) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("O importar archivo .TTF / .OTF del teléfono")
        }
      }
    },
    confirmButton = {
      TextButton(
        enabled = familyQuery.trim().length >= 2,
        onClick = { onDownloadFromGoogleFonts(familyQuery.trim()) },
        modifier = Modifier.testTag("btn_confirmar_descarga_fuente"),
      ) { Text("Descargar y verificar") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
