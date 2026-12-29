package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.BuildConfig
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Panel oficial de «Ajustes y acerca de» siguiendo el estándar Android / Material 3:
 * centraliza la apariencia adaptativa, las tipografías instaladas del editor y la sección
 * «Acerca de NextScan» con versión, número de compilación e historial de cambios.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualEffectsBottomSheet(
  selectedPreference: GlassPreference,
  activeDecision: GlassDecision,
  onSelectPreference: (GlassPreference) -> Unit,
  onDismiss: () -> Unit,
  installedFontsSummary: String = "4 familias métricas de oficina incluidas de fábrica",
  onOpenAddFont: (() -> Unit)? = null,
  appLanguageSummary: String = "Español",
  ocrLanguagesSummary: String = "Español (spa)",
  onOpenLanguagePicker: (() -> Unit)? = null,
  onOpenOcrLanguagesManager: (() -> Unit)? = null,
  onOpenChangelog: () -> Unit = {},
  onCheckUpdates: (() -> Unit)? = null,
) {
  val strings = nextScanStrings()
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    modifier = Modifier.testTag("sheet_efectos_visuales"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = strings.settingsTitle,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_skin")) {
          Icon(Icons.Rounded.Close, contentDescription = strings.closeLabel)
        }
      }

      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ThemeSettingsSection()

        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

      Text(
        text = strings.settingsAppearanceSection,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text =
            if (strings.isEnglish) "Active status: ${activeDecision.effectiveTier.shortLabelEn}"
            else "Estado actual: ${activeDecision.effectiveTier.shortLabel} — ${activeDecision.reasonEs}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }

      val supportsRealBlur = android.os.Build.VERSION.SDK_INT >= com.nextscan.app.core.GlassCapabilityDetector.MIN_SDK_FOR_REAL_BLUR
      GlassPreference.entries.forEach { option ->
        val impact = option.estimateImpactForDevice(activeDecision, supportsRealBlur)
        val badgeBg =
          if (impact.elevatedGpuLoad) MaterialTheme.colorScheme.secondaryContainer
          else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
        val badgeFg =
          if (impact.elevatedGpuLoad) MaterialTheme.colorScheme.onSecondaryContainer
          else MaterialTheme.colorScheme.onTertiaryContainer
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.RadioButton) { onSelectPreference(option) }
              .padding(horizontal = 6.dp, vertical = 8.dp)
              .testTag("opcion_skin_${option.storageKey}"),
          verticalAlignment = Alignment.Top,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          RadioButton(selected = selectedPreference == option, onClick = null)
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(strings.tr(option.label, option.labelEn), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                Text(
                  text = strings.tr("${impact.cpuLabelEs} • ${impact.gpuLabelEs}", "${impact.cpuLabelEn} • ${impact.gpuLabelEn}"),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Medium,
                  color = badgeFg,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp).testTag("impacto_skin_${option.storageKey}"),
                )
              }
            }
            Text(
              text = strings.tr(option.description, option.descriptionEn),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = strings.tr(impact.guidanceEs, impact.guidanceEn),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag("aviso_consumo_solo_app_abierta"),
      ) {
        Text(
          text =
            strings.tr(
              "Nota de rendimiento: el efecto visual solo trabaja mientras NextScan está abierta en pantalla. " +
                "Al cerrar o cambiar de app, el uso de CPU y GPU vuelve a cero.",
              "Performance note: visual effects only run while NextScan is open on screen. " +
                "Closing or switching apps drops CPU and GPU usage to zero.",
            ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }

      if (onOpenAddFont != null) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        Text(
          text = strings.settingsFontsSection,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.Button) { onOpenAddFont() }
              .padding(horizontal = 8.dp, vertical = 10.dp)
              .testTag("btn_ajustes_fuentes"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Rounded.FontDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = strings.tr("Añadir o descargar fuente", "Add or download font"),
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(installedFontsSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }

      if (onOpenLanguagePicker != null || onOpenOcrLanguagesManager != null) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        Text(
          text = strings.settingsLanguageSection,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
        if (onOpenLanguagePicker != null) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button) { onOpenLanguagePicker() }
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .testTag("btn_ajustes_idioma"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(strings.settingsLanguageTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text(appLanguageSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        if (onOpenOcrLanguagesManager != null) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button) { onOpenOcrLanguagesManager() }
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .testTag("btn_ajustes_idiomas_ocr"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Rounded.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(strings.settingsOcrLanguagesTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text(ocrLanguagesSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }

      HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
      Text(
        text = strings.settingsAboutSection,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )

      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button) {
              onDismiss()
              onOpenChangelog()
            }
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag("btn_ver_changelog"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              strings.tr(
                "Versión ${BuildConfig.VERSION_NAME} (Compilación ${BuildConfig.VERSION_CODE})",
                "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
              ),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text =
              strings.tr(
                "Toca para ver el historial de cambios • Licencia GPL-3.0",
                "Tap to view changelog • GPL-3.0 License",
              ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }

      if (onCheckUpdates != null) {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.Button) {
                onDismiss()
                onCheckUpdates()
              }
              .padding(horizontal = 8.dp, vertical = 10.dp)
              .testTag("btn_buscar_actualizaciones"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = strings.tr("Buscar actualizaciones", "Check for updates"),
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text =
                strings.tr(
                  "Consulta manual en GitHub Releases (sin procesos en segundo plano)",
                  "Manual check on GitHub Releases (no background polling)",
                ),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text(
          text =
            strings.tr(
              "Tus documentos se procesan 100 % en tu teléfono. Solo se usa conexión segura si autorizas descargar una fuente.",
              "Your documents are processed 100% on-device. Network is only used when you explicitly download a font or check updates.",
            ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(20.dp))
      }
    }
  }
}
