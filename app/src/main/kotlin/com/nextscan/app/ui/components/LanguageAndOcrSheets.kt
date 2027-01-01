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
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.data.ocr.OfficialOcrPackOption
import com.nextscan.app.data.ocr.SecureOcrLanguageGateway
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
  downloadablePacks: List<OfficialOcrPackOption> = SecureOcrLanguageGateway.OFFICIAL_CATALOG,
  downloadingCode: String? = null,
  downloadProgressPct: Int = 0,
  onDownloadOfficialPack: ((String) -> Unit)? = null,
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

      if (onDownloadOfficialPack != null) {
        val installedCodes = packs.mapTo(HashSet()) { it.code.lowercase() }
        val availableDownloads = downloadablePacks.filter { it.code.lowercase() !in installedCodes }
        if (availableDownloads.isNotEmpty()) {
          Text(
            text = strings.tr("Descargar idiomas oficiales (1 toque)", "Download official packs (1 tap)"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 6.dp),
          )
          availableDownloads.forEach { opt ->
            val isThisDownloading = downloadingCode == opt.code
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(strings.tr(opt.nameEs, opt.nameEn), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                      "${opt.code}.traineddata • ${opt.approxSizeLabel}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  FilledTonalButton(
                    enabled = downloadingCode == null,
                    onClick = { onDownloadOfficialPack(opt.code) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_descargar_ocr_${opt.code}"),
                  ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = if (isThisDownloading) "$downloadProgressPct%" else strings.tr("Descargar", "Download"),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                if (isThisDownloading) {
                  LinearProgressIndicator(
                    progress = { (downloadProgressPct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().testTag("progreso_descarga_ocr_${opt.code}"),
                  )
                }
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
