package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.ThemeModePreference
import com.nextscan.app.ui.theme.LocalThemeController
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Botón accesible (`>= 48 dp`) para alternar al instante entre tema oscuro y claro Material 3
 * desde las vistas de Biblioteca/Galería, Escáner y Vista Previa.
 */
@Composable
fun ThemeModeQuickToggleButton(
  testTag: String,
  modifier: Modifier = Modifier,
  tint: Color? = null,
) {
  val controller = LocalThemeController.current
  val strings = nextScanStrings()
  val icon = if (controller.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode
  val label = if (controller.isDarkTheme) strings.switchToLightTheme else strings.switchToDarkTheme
  val resolvedTint =
    tint ?: if (controller.isDarkTheme) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant

  IconButton(
    onClick = controller.onToggleDarkTheme,
    modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag(testTag),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = resolvedTint,
    )
  }
}

/**
 * Sección Material 3 de selección de tema (`Sistema`, `Claro`, `Oscuro`) e interruptor opcional de
 * color dinámico del sistema (Android 12+) embebida en el panel de Ajustes.
 */
@Composable
fun ThemeSettingsSection(modifier: Modifier = Modifier) {
  val controller = LocalThemeController.current
  val strings = nextScanStrings()
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = strings.themeSectionTitle,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.primary,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ThemeModePreference.entries.forEach { mode ->
        val selected = controller.themeMode == mode
        val icon =
          when (mode) {
            ThemeModePreference.SYSTEM -> Icons.Rounded.BrightnessAuto
            ThemeModePreference.LIGHT -> Icons.Rounded.LightMode
            ThemeModePreference.DARK -> Icons.Rounded.DarkMode
          }
        val label = if (strings.isEnglish) mode.labelEn else mode.labelEs
        FilterChip(
          selected = selected,
          onClick = { controller.onSelectThemeMode(mode) },
          leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier =
            Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("chip_tema_${mode.storageKey}"),
        )
      }
    }

    if (controller.supportsDynamicColor) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 52.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.Switch) {
                controller.onToggleDynamicColor(!controller.dynamicColorEnabled)
              }
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .testTag("switch_color_dinamico"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Palette,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = strings.dynamicColorTitle,
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = strings.dynamicColorSubtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = controller.dynamicColorEnabled,
            onCheckedChange = null,
          )
        }
      }
    }
  }
}
