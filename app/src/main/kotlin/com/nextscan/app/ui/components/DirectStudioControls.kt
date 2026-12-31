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
import com.nextscan.app.ui.theme.tr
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
  detectedImageCount: Int = 0,
  onDismiss: (() -> Unit)? = null,
) {
  val ptFormatted = String.format(Locale.US, "%.1f", activeFontSizePt).removeSuffix(".0")
  val detectedName = smartProfile?.dominantFontName?.takeIf { it.isNotBlank() }
  val isOpenEquivalentHint =
    !missingExternalFont.isNullOrBlank() &&
      detectedName != null &&
      !detectedName.equals(missingExternalFont, ignoreCase = true)
  val primaryLine =
    when {
      isOpenEquivalentHint -> tr("Detectada: «$detectedName» · $ptFormatted pt", "Detected: \"$detectedName\" · $ptFormatted pt")
      !missingExternalFont.isNullOrBlank() -> tr("Detectada: «$missingExternalFont» · $ptFormatted pt", "Detected: \"$missingExternalFont\" · $ptFormatted pt")
      smartProfile != null && smartProfile.detectedLineCount > 0 -> smartProfile.summaryBadgeEs
      else -> tr("Estilo activo: ${activeFont.displayName} · $ptFormatted pt", "Active style: ${activeFont.displayName} · $ptFormatted pt")
    }
  val secondaryLine =
    when {
      isDownloadingFont -> tr("Descargando y verificando tipografía de forma segura…", "Downloading and verifying font securely…")
      isOpenEquivalentHint ->
        tr(
          "Adaptado al PDF · Equivalente: $missingExternalFont · Activa: ${activeFont.displayName}",
          "Adapted to PDF · Equivalent: $missingExternalFont · Active: ${activeFont.displayName}",
        )
      !missingExternalFont.isNullOrBlank() ->
        tr(
          "Adaptado al PDF · Equivalente local: ${activeFont.displayName}",
          "Adapted to PDF · Local equivalent: ${activeFont.displayName}",
        )
      smartProfile != null && !smartProfile.detectedHierarchyHintEs.isNullOrBlank() ->
        tr(
          "Adaptado al PDF · ${smartProfile.detectedHierarchyHintEs} · ${activeFont.displayName}",
          "Adapted to PDF · ${smartProfile.detectedHierarchyHintEs} · ${activeFont.displayName}",
        )
      smartProfile != null && smartProfile.detectedLineCount > 0 -> {
        val ls = String.format(Locale.US, "%.2f", smartProfile.dominantLineSpacingMult)
        val imgExtra = if (detectedImageCount > 0) " · $detectedImageCount img/sello" else ""
        val esTxt = "Adaptado al PDF · Interlineado ${ls}× · ${activeFont.displayName}$imgExtra"
        tr(esTxt, "Adapted to PDF · Line spacing ${ls}× · ${activeFont.displayName}$imgExtra")
      }
      else -> tr("Documento nuevo · Estilo libre", "New document · Free style")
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
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(primaryLine, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (!secondaryLine.isNullOrBlank()) {
            Text(
              text = secondaryLine, style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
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
              Text(tr("Buscando…", "Searching…"), maxLines = 1)
            } else {
              Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(tr("Descargar", "Download"), maxLines = 1)
            }
          }
        }
        if (onDismiss != null && !isDownloadingFont) {
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("btn_cerrar_banner_diagnostico"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = tr("Ocultar aviso", "Hide notice"), modifier = Modifier.size(16.dp))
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
      modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(tr("Fuente, tamaño y corrector", "Font, size & cover"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar panel de estilo", "Close style panel")) }
      }

      Text(tr("1. Familia tipográfica", "1. Font family"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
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
          label = { Text(tr("Más fuentes", "More fonts")) },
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
          text = tr("2. Tamaño: ${String.format(Locale.US, "%.1f", fontSizePt)} pt", "2. Size: ${String.format(Locale.US, "%.1f", fontSizePt)} pt"),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = { onChangeFontSizePt((fontSizePt - 0.5f).coerceAtLeast(6.5f)) }) {
            Icon(Icons.Rounded.Remove, contentDescription = tr("Reducir tamaño", "Decrease size"), modifier = Modifier.size(20.dp))
          }
          IconButton(onClick = { onChangeFontSizePt((fontSizePt + 0.5f).coerceAtMost(36f)) }) {
            Icon(Icons.Rounded.Add, contentDescription = tr("Aumentar tamaño", "Increase size"), modifier = Modifier.size(20.dp))
          }
          FilterChip(
            selected = isBold,
            onClick = onToggleBold,
            label = { Text(tr("Negrita", "Bold"), fontWeight = FontWeight.Bold) },
            modifier = Modifier.testTag("chip_negrita_estudio"),
          )
          FilterChip(
            selected = isItalic,
            onClick = onToggleItalic,
            label = { Text(tr("Cursiva", "Italic"), fontStyle = FontStyle.Italic) },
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

      Text(
        text = tr("3. Alineación e interlineado", "3. Alignment & line spacing"),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
      )
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ComposerTextAlignment.entries.forEach { align ->
          FilterChip(
            selected = textAlignment == align,
            onClick = { onSelectAlignment(align) },
            label = { Text(tr(align.labelEs, align.labelEn)) },
            modifier = Modifier.testTag("chip_alineacion_${align.name.lowercase()}"),
          )
        }
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
          1.05f to tr("Compacto 1.0×", "Compact 1.0×"),
          1.22f to tr("Normal 1.2×", "Normal 1.2×"),
          1.45f to tr("Amplio 1.45×", "Wide 1.45×"),
          1.70f to tr("Doble 1.7×", "Double 1.7×"),
        ).forEach { (mult, lbl) ->
          FilterChip(
            selected = abs(lineSpacingMult - mult) < 0.08f,
            onClick = { onSelectLineSpacing(mult) },
            label = { Text(lbl) },
          )
        }
      }

      HorizontalDivider()
      Text(
        text = tr("4. Corrector de fondo, tinta y tamaño rápido de caja", "4. Background cover, ink & quick box size"),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
      )
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(
          checked = coverBackground,
          onCheckedChange = onToggleCoverBackground,
          modifier = Modifier.testTag("chk_corrector_fondo"),
        )
        Text(tr("Cubrir fondo anterior (corrector)", "Cover previous background (whiteout)"), style = MaterialTheme.typography.bodyMedium)
      }
      if (coverBackground) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = useSampledPaperColor,
            onClick = { onToggleUseSampledPaper(true) },
            label = { Text(tr("Tono real del papel (automático)", "Real paper tone (auto)")) },
            modifier = Modifier.testTag("chip_tono_papel"),
          )
          FilterChip(
            selected = !useSampledPaperColor,
            onClick = { onToggleUseSampledPaper(false) },
            label = { Text(tr("Blanco puro", "Pure white")) },
            modifier = Modifier.testTag("chip_blanco_puro"),
          )
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val standardInks = listOf(0x111114, 0x1E3A8A, 0x0A84FF, 0x15803D, 0xD92D20)
        val inkOptions =
          buildList {
            if (detectedInkRgb !in standardInks) add(tr("Tinta detectada", "Detected ink") to detectedInkRgb)
            add(tr("Negro", "Black") to 0x111114)
            add(tr("Azul marino", "Navy") to 0x1E3A8A)
            add(tr("Azul", "Blue") to 0x0A84FF)
            add(tr("Verde", "Green") to 0x15803D)
            add(tr("Rojo", "Red") to 0xD92D20)
          }
        inkOptions.forEach { (lbl, rgb) ->
          FilterChip(selected = textRgb == rgb, onClick = { onSelectTextRgb(rgb) }, label = { Text(lbl) })
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
          Triple("palabra", tr("Palabra", "Word"), 0.20f to 0.024f),
          Triple("1_línea", tr("1 línea", "1 line"), 0.74f to 0.025f),
          Triple("3_líneas", tr("3 líneas", "3 lines"), 0.76f to 0.068f),
          Triple("párrafo", tr("Párrafo", "Paragraph"), 0.80f to 0.14f),
        ).forEach { (tagSuffix, lbl, dims) ->
          FilterChip(
            selected = false,
            onClick = { onApplyBoxPreset(dims.first, dims.second) },
            label = { Text(tr("Caja: $lbl", "Box: $lbl")) },
            modifier = Modifier.testTag("preset_caja_$tagSuffix"),
          )
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}
