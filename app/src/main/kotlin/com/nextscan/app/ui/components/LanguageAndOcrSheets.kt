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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.OcrLanguagePack
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Selector de idioma de la interfaz (Sistema, Español, English) con actualización inmediata.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLanguagePickerSheet(
  selectedOption: AppLanguageOption,
  onSelectLanguage: (AppLanguageOption) -> Unit,
  onDismiss: () -> Unit,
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
    modifier = Modifier.testTag("sheet_idioma_app"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(strings.languagePickerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = strings.closeLabel)
        }
      }

      val options =
        listOf(
          AppLanguageOption.SYSTEM to strings.languageSystem,
          AppLanguageOption.SPANISH to strings.languageSpanish,
          AppLanguageOption.ENGLISH to strings.languageEnglish,
        )
      options.forEach { (opt, label) ->
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.RadioButton) {
                onSelectLanguage(opt)
                onDismiss()
              }
              .padding(horizontal = 8.dp, vertical = 8.dp)
              .testTag("opcion_idioma_${opt.code}"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          RadioButton(selected = selectedOption == opt, onClick = null)
          Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

/**
 * Gestor local de diccionarios OCR sin conexión: muestra los paquetes disponibles, permite activar
 * múltiples idiomas simultáneos (`spa+eng`) e importar archivos `.traineddata` desde SAF.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrLanguagesManagerSheet(
  packs: List<OcrLanguagePack>,
  onTogglePack: (String) -> Unit,
  onImportDictionary: () -> Unit,
  onDeletePack: (String) -> Unit,
  onDismiss: () -> Unit,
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
    modifier = Modifier.testTag("sheet_idiomas_ocr"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text(strings.ocrManagerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = strings.closeLabel)
        }
      }

      Text(strings.ocrManagerHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

      packs.forEach { pack ->
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(role = Role.Checkbox) { onTogglePack(pack.code) }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("ocr_pack_row_${pack.code}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Checkbox(
              checked = pack.isActive,
              onCheckedChange = null,
              modifier = Modifier.testTag("ocr_pack_check_${pack.code}"),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(pack.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              val badge = if (pack.isBundled) strings.ocrBundledBadge else MemoryGuard.formatSizeHuman(pack.sizeBytes)
              Text("${pack.code}.traineddata • $badge", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!pack.isBundled) {
              IconButton(
                onClick = { onDeletePack(pack.code) },
                modifier = Modifier.testTag("btn_borrar_ocr_${pack.code}"),
              ) {
                Icon(
                  Icons.Rounded.DeleteOutline,
                  contentDescription = strings.tr("Eliminar idioma ${pack.displayName}", "Remove language ${pack.displayName}"),
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }
      }

      Button(
        onClick = onImportDictionary,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_importar_diccionario_ocr"),
      ) {
        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(strings.ocrImportButton)
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}
