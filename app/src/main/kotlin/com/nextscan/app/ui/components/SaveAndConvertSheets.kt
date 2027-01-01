package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.export.ExportConversionFormat
import com.nextscan.app.data.storage.RecoverableDraftInfo
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Tarjeta de recuperación automática en la biblioteca cuando quedó un borrador vivo con cambios
 * sin finalizar tras agotarse la batería o cerrarse la app.
 */
@Composable
fun RecoverableDraftBanner(
  draftInfo: RecoverableDraftInfo,
  onResumeDraft: () -> Unit,
  onDiscardDraft: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    modifier = modifier.fillMaxWidth().testTag("banner_borrador_recuperable"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = s.tr("Edición autoguardada: «${draftInfo.sourceDisplayName}»", "Autosaved draft: \"${draftInfo.sourceDisplayName}\""),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text =
            if (draftInfo.editStepCount == 1) s.tr("1 cambio pendiente sin guardar", "1 unsaved pending change")
            else s.tr("${draftInfo.editStepCount} cambios pendientes sin guardar", "${draftInfo.editStepCount} unsaved pending changes"),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TextButton(onClick = onDiscardDraft, modifier = Modifier.testTag("btn_descartar_borrador")) {
        Text(s.tr("Descartar", "Discard"), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      TextButton(onClick = onResumeDraft, modifier = Modifier.testTag("btn_recuperar_borrador")) {
        Text(s.tr("Continuar", "Resume"), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/**
 * Panel Material 3 (`28 dp`) al pulsar «Guardar» en el Editor PDF: permite reemplazar el original
 * limpiamente (respaldando el previo en Papelera 30 días), guardar como copia con nombre propio,
 * compartir al instante o convertir a Word/Presentación/PNG HD.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveOrExportDraftBottomSheet(
  documentDisplayName: String,
  isNewDocument: Boolean = false,
  onDismiss: () -> Unit,
  onOverwriteOriginal: () -> Unit,
  onSaveAsNewCopy: (String) -> Unit,
  onShareCurrentPdf: () -> Unit,
  onOpenConverter: () -> Unit,
) {
  val s = nextScanStrings()
  var showCopyNameDialog by remember { mutableStateOf(false) }
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_guardar_o_exportar"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = if (isNewDocument) s.tr("Guardar nuevo documento", "Save new document") else s.tr("Guardar o exportar cambios", "Save or export changes"),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text =
          if (isNewDocument) {
            s.tr(
              "«$documentDisplayName» — guárdalo en tu biblioteca local o expórtalo al instante:",
              "\"$documentDisplayName\" — save to your local vault or export now:",
            )
          } else {
            s.tr(
              "«$documentDisplayName» — elige cómo finalizar sin llenar tu biblioteca de copias repetidas:",
              "\"$documentDisplayName\" — choose how to finish without cluttering your library:",
            )
          },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      SheetActionRow(
        icon = Icons.Rounded.Save,
        title =
          if (isNewDocument) s.tr("Guardar «$documentDisplayName» en Documentos", "Save \"$documentDisplayName\" to Documents")
          else s.tr("Guardar sobre «$documentDisplayName»", "Save over \"$documentDisplayName\""),
        subtitle =
          if (isNewDocument) {
            s.tr(
              "Se guarda en tu Bóveda privada interna (usa el menú ⋮ del documento para dejar copia visible en Descargas/NextScan)",
              "Saved in your private internal Vault (use the document ⋮ menu to save a visible copy in Downloads/NextScan)",
            )
          } else {
            s.tr(
              "Actualiza en tu Bóveda privada y conserva el anterior 30 días en Papelera",
              "Updates in your private Vault and keeps the previous version in Trash for 30 days",
            )
          },
        modifier = Modifier.testTag("btn_guardar_reemplazar_original"),
      ) {
        onDismiss()
        onOverwriteOriginal()
      }

      SheetActionRow(
        icon = Icons.Rounded.CopyAll,
        title = if (isNewDocument) s.tr("Guardar con otro nombre…", "Save with another name…") else s.tr("Guardar como copia nueva…", "Save as new copy…"),
        subtitle = s.tr("Elige el nombre exacto del PDF en tu biblioteca", "Choose the exact PDF name in your library"),
        modifier = Modifier.testTag("btn_guardar_como_copia"),
      ) { showCopyNameDialog = true }

      HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

      SheetActionRow(
        icon = Icons.Rounded.Share,
        title = s.tr("Compartir PDF ahora", "Share PDF now"),
        subtitle = s.tr("Envía el documento editado por WhatsApp, correo o Drive", "Send the edited PDF via messaging, email or Drive"),
        modifier = Modifier.testTag("btn_compartir_borrador"),
      ) {
        onDismiss()
        onShareCurrentPdf()
      }

      SheetActionRow(
        icon = Icons.Rounded.Transform,
        title = s.tr("Convertir a Word, Presentación o PNG HD…", "Convert to Word, Slides or HD PNG…"),
        subtitle = s.tr("Exporta a .DOCX editable, .PPTX panorámico o imágenes 300 DPI", "Export to editable .DOCX, widescreen .PPTX or 300 DPI images"),
        modifier = Modifier.testTag("btn_abrir_convertidor_universal"),
      ) {
        onDismiss()
        onOpenConverter()
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(20.dp))
    }
  }

  if (showCopyNameDialog) {
    var copyName by remember { mutableStateOf(s.tr("${documentDisplayName}_copia", "${documentDisplayName}_copy")) }
    AlertDialog(
      onDismissRequest = { showCopyNameDialog = false },
      title = { Text(s.tr("Guardar como copia nueva", "Save as new copy")) },
      text = {
        OutlinedTextField(
          value = copyName,
          onValueChange = { copyName = it.take(72) },
          singleLine = true,
          label = { Text(s.tr("Nombre del nuevo documento", "New document name")) },
          modifier = Modifier.fillMaxWidth().testTag("input_nombre_copia_pdf"),
        )
      },
      confirmButton = {
        TextButton(
          enabled = copyName.trim().isNotEmpty(),
          onClick = {
            val chosen = copyName.trim()
            showCopyNameDialog = false
            onDismiss()
            onSaveAsNewCopy(chosen)
          },
          modifier = Modifier.testTag("btn_confirmar_nombre_copia"),
        ) { Text(s.actionSaveCopy) }
      },
      dismissButton = { TextButton(onClick = { showCopyNameDialog = false }) { Text(s.cancelButton) } },
    )
  }
}

/**
 * Panel Material 3 (`28 dp`) del Convertidor Universal Local (`v1.12.0`): exporta cualquier PDF
 * a Word editable (`.docx`), Presentación (`.pptx`), PNG `300 DPI` sin pérdida, JPG o Markdown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalConverterBottomSheet(
  documentDisplayName: String,
  onDismiss: () -> Unit,
  onSelectSafFormat: (ExportConversionFormat) -> Unit,
  onExportGalleryPng300Dpi: () -> Unit,
  onExportGalleryJpg: () -> Unit,
) {
  val s = nextScanStrings()
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_convertidor_universal"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = s.tr("Convertir / Exportar «$documentDisplayName»", "Convert / Export \"$documentDisplayName\""),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = s.tr(
          "Conversión 100 % local en tu teléfono (sin subir tus archivos a ningún servidor):",
          "100% local on-device conversion (files never leave your phone):",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      SheetActionRow(
        icon = Icons.Rounded.Description,
        title = s.tr(ExportConversionFormat.WORD_DOCX.titleEs, "Word Document (.docx)"),
        subtitle = s.tr(ExportConversionFormat.WORD_DOCX.subtitleEs, "Editable text, paragraphs and layout"),
        modifier = Modifier.testTag("opcion_convertir_WORD_DOCX"),
      ) {
        onDismiss()
        onSelectSafFormat(ExportConversionFormat.WORD_DOCX)
      }

      SheetActionRow(
        icon = Icons.Rounded.Slideshow,
        title = s.tr(ExportConversionFormat.PRESENTACION_PPTX.titleEs, "Presentation (.pptx)"),
        subtitle = s.tr(ExportConversionFormat.PRESENTACION_PPTX.subtitleEs, "Widescreen 16:9 HD slides"),
        modifier = Modifier.testTag("opcion_convertir_PRESENTACION_PPTX"),
      ) {
        onDismiss()
        onSelectSafFormat(ExportConversionFormat.PRESENTACION_PPTX)
      }

      SheetActionRow(
        icon = Icons.Rounded.HighQuality,
        title = s.tr("Guardar páginas PNG 300 DPI en Galería", "Save 300 DPI PNG pages to Gallery"),
        subtitle = s.tr("Imágenes sin pérdida de máxima nitidez en Pictures/NextScan", "Lossless crisp images saved to Pictures/NextScan"),
        modifier = Modifier.testTag("opcion_convertir_png_galeria"),
      ) {
        onDismiss()
        onExportGalleryPng300Dpi()
      }

      SheetActionRow(
        icon = Icons.Rounded.HighQuality,
        title = s.tr(ExportConversionFormat.PNG_300DPI_ZIP.titleEs, "300 DPI PNG package (.zip)"),
        subtitle = s.tr(ExportConversionFormat.PNG_300DPI_ZIP.subtitleEs, "All pages lossless in a single ZIP archive"),
        modifier = Modifier.testTag("opcion_convertir_PNG_300DPI_ZIP"),
      ) {
        onDismiss()
        onSelectSafFormat(ExportConversionFormat.PNG_300DPI_ZIP)
      }

      SheetActionRow(
        icon = Icons.Rounded.Image,
        title = s.tr("Guardar páginas JPG ligeras en Galería", "Save lightweight JPG pages to Gallery"),
        subtitle = s.tr("Ideal para enviar hojas sueltas rápido por mensajería", "Great for sharing individual pages quickly"),
        modifier = Modifier.testTag("opcion_convertir_jpg_galeria"),
      ) {
        onDismiss()
        onExportGalleryJpg()
      }

      SheetActionRow(
        icon = Icons.AutoMirrored.Rounded.Article,
        title = s.tr(ExportConversionFormat.MARKDOWN_MD.titleEs, "Plain Markdown text (.md)"),
        subtitle = s.tr(ExportConversionFormat.MARKDOWN_MD.subtitleEs, "Clean extracted text ready for notes or docs"),
        modifier = Modifier.testTag("opcion_convertir_MARKDOWN_MD"),
      ) {
        onDismiss()
        onSelectSafFormat(ExportConversionFormat.MARKDOWN_MD)
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(20.dp))
    }
  }
}
