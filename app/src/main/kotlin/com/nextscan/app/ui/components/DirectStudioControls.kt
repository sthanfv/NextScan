package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.ocr.DocumentSmartProfile
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cápsula superior de dos líneas que informa sin cortes la fuente y el tamaño detectados en la
 * hoja, ofreciendo descarga segura con indicador circular activo y retroalimentación visible en vivo.
 */
@Composable
internal fun SmartFontDiagnosisBanner(
  smartProfile: DocumentSmartProfile?,
  activeFont: EditorFontDescriptor,
  activeFontSizePt: Float,
  missingExternalFont: String?,
  isDownloadingFont: Boolean,
  fontStatusNotice: Pair<String, Boolean>? = null,
  onDownloadMissingFont: (String) -> Unit,
) {
  val ptFormatted = String.format(Locale.US, "%.1f", activeFontSizePt).removeSuffix(".0")
  val detectedName = smartProfile?.dominantFontName?.takeIf { it.isNotBlank() }
  val isOpenEquivalentHint =
    !missingExternalFont.isNullOrBlank() &&
      detectedName != null &&
      !detectedName.equals(missingExternalFont, ignoreCase = true)
  val primaryLine =
    when {
      isOpenEquivalentHint -> "Detectada: «$detectedName» · $ptFormatted pt"
      !missingExternalFont.isNullOrBlank() -> "Detectada: «$missingExternalFont» · $ptFormatted pt"
      smartProfile != null && smartProfile.detectedLineCount > 0 -> smartProfile.summaryBadgeEs
      else -> "Estilo activo: ${activeFont.displayName} · $ptFormatted pt"
    }
  val secondaryLine =
    when {
      isDownloadingFont -> "Descargando y verificando tipografía de forma segura…"
      isOpenEquivalentHint -> "Adaptado al PDF · Equivalente: $missingExternalFont · Activa: ${activeFont.displayName}"
      !missingExternalFont.isNullOrBlank() -> "Adaptado al PDF · Equivalente local: ${activeFont.displayName}"
      smartProfile != null && !smartProfile.detectedHierarchyHintEs.isNullOrBlank() ->
        "Adaptado al PDF · ${smartProfile.detectedHierarchyHintEs} · ${activeFont.displayName}"
      smartProfile != null && smartProfile.detectedLineCount > 0 ->
        "Adaptado al PDF · Interlineado ${String.format(Locale.US, "%.2f", smartProfile.dominantLineSpacingMult)}× · ${activeFont.displayName}"
      else -> "Documento nuevo · Estilo libre"
    }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
    modifier = Modifier.fillMaxWidth().testTag("banner_diagnostico_fuente"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          Icons.Rounded.AutoAwesome,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            text = primaryLine,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (!secondaryLine.isNullOrBlank()) {
            Text(
              text = secondaryLine,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (!missingExternalFont.isNullOrBlank()) {
          TextButton(
            enabled = !isDownloadingFont,
            onClick = { onDownloadMissingFont(missingExternalFont) },
            modifier = Modifier.testTag("btn_descargar_fuente_detectada"),
          ) {
            if (isDownloadingFont) {
              CircularProgressIndicator(
                modifier = Modifier.size(15.dp).testTag("progreso_descarga_fuente"),
                strokeWidth = 2.dp,
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text("Buscando…", maxLines = 1)
            } else {
              Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Descargar", maxLines = 1)
            }
          }
        }
      }
      if (isDownloadingFont) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
      }
      if (fontStatusNotice != null && !isDownloadingFont) {
        val (msg, isError) = fontStatusNotice
        Surface(
          color =
            if (isError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
            else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
          modifier = Modifier.fillMaxWidth().testTag("estado_descarga_fuente_banner"),
        ) {
          Text(
            text = msg,
            style = MaterialTheme.typography.labelSmall,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }
    }
  }
}

/**
 * Panel inferior Material 3 (`ModalBottomSheet` con radio `28 dp`, cero scroll horizontal oculto)
 * que muestra todas las familias tipográficas, tamaño `pt`, estilo, interlineado y corrector de un vistazo.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DirectStudioStyleBottomSheet(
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
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_estilo_tipografico"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Fuente, tamaño y corrector", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar panel de estilo") }
      }

      Text("1. Familia tipográfica", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        availableFonts.forEach { font ->
          FilterChip(
            selected = font.id == selectedFont.id,
            onClick = { onSelectFont(font) },
            label = { Text(font.displayName) },
            modifier = Modifier.testTag("chip_fuente_${font.id}"),
          )
        }
        FilterChip(
          selected = false,
          onClick = onOpenAddFontDialog,
          leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text("Más fuentes") },
          modifier = Modifier.testTag("btn_mas_fuentes_estudio"),
        )
      }

      HorizontalDivider()
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "2. Tamaño: ${String.format(Locale.US, "%.1f", fontSizePt)} pt",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = { onChangeFontSizePt((fontSizePt - 0.5f).coerceAtLeast(6.5f)) }) {
            Icon(Icons.Rounded.Remove, contentDescription = "Reducir tamaño", modifier = Modifier.size(20.dp))
          }
          IconButton(onClick = { onChangeFontSizePt((fontSizePt + 0.5f).coerceAtMost(36f)) }) {
            Icon(Icons.Rounded.Add, contentDescription = "Aumentar tamaño", modifier = Modifier.size(20.dp))
          }
          FilterChip(
            selected = isBold,
            onClick = onToggleBold,
            label = { Text("Negrita", fontWeight = FontWeight.Bold) },
            modifier = Modifier.testTag("chip_negrita_estudio"),
          )
          FilterChip(
            selected = isItalic,
            onClick = onToggleItalic,
            label = { Text("Cursiva", fontStyle = FontStyle.Italic) },
            modifier = Modifier.testTag("chip_cursiva_estudio"),
          )
        }
      }
      @Suppress("DEPRECATION")
      Slider(
        value = fontSizePt,
        onValueChange = { onChangeFontSizePt((it * 2f).roundToInt() / 2f) },
        valueRange = 6.5f..36f,
        modifier = Modifier.fillMaxWidth().height(30.dp),
      )

      Text("3. Alineación e interlineado", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ComposerTextAlignment.entries.forEach { align ->
          FilterChip(
            selected = textAlignment == align,
            onClick = { onSelectAlignment(align) },
            label = { Text(align.labelEs) },
            modifier = Modifier.testTag("chip_alineacion_${align.name.lowercase()}"),
          )
        }
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(1.05f to "Compacto 1.0×", 1.22f to "Normal 1.2×", 1.45f to "Amplio 1.45×", 1.70f to "Doble 1.7×").forEach { (mult, lbl) ->
          FilterChip(
            selected = abs(lineSpacingMult - mult) < 0.08f,
            onClick = { onSelectLineSpacing(mult) },
            label = { Text(lbl) },
          )
        }
      }

      HorizontalDivider()
      Text("4. Corrector de fondo, tinta y tamaño rápido de caja", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(
          checked = coverBackground,
          onCheckedChange = onToggleCoverBackground,
          modifier = Modifier.testTag("chk_corrector_fondo"),
        )
        Text("Cubrir fondo anterior (corrector)", style = MaterialTheme.typography.bodyMedium)
      }
      if (coverBackground) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = useSampledPaperColor,
            onClick = { onToggleUseSampledPaper(true) },
            label = { Text("Tono real del papel (automático)") },
            modifier = Modifier.testTag("chip_tono_papel"),
          )
          FilterChip(
            selected = !useSampledPaperColor,
            onClick = { onToggleUseSampledPaper(false) },
            label = { Text("Blanco puro") },
            modifier = Modifier.testTag("chip_blanco_puro"),
          )
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val standardInks = listOf(0x111114, 0x1E3A8A, 0x0A84FF, 0x15803D, 0xD92D20)
        val inkOptions =
          buildList {
            if (detectedInkRgb !in standardInks) add("Tinta detectada" to detectedInkRgb)
            add("Negro" to 0x111114)
            add("Azul marino" to 0x1E3A8A)
            add("Azul" to 0x0A84FF)
            add("Verde" to 0x15803D)
            add("Rojo" to 0xD92D20)
          }
        inkOptions.forEach { (lbl, rgb) ->
          FilterChip(selected = textRgb == rgb, onClick = { onSelectTextRgb(rgb) }, label = { Text(lbl) })
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
          Triple("Palabra", 0.20f, 0.024f),
          Triple("1 línea", 0.74f, 0.025f),
          Triple("3 líneas", 0.76f, 0.068f),
          Triple("Párrafo", 0.80f, 0.14f),
        ).forEach { (lbl, pw, ph) ->
          FilterChip(
            selected = false,
            onClick = { onApplyBoxPreset(pw, ph) },
            label = { Text("Caja: $lbl") },
            modifier = Modifier.testTag("preset_caja_${lbl.lowercase().replace(' ', '_')}"),
          )
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}
