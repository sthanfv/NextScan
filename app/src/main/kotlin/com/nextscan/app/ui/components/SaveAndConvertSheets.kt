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
import androidx.compose.ui.unit.dp
import com.nextscan.app.data.export.ExportConversionFormat
import com.nextscan.app.data.storage.RecoverableDraftInfo
import com.nextscan.app.ui.theme.nextScanSheetContainerColor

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
          text = "Edición autoguardada: «${draftInfo.sourceDisplayName}»",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "${draftInfo.editStepCount} ${if (draftInfo.editStepCount == 1) "cambio pendiente" else "cambios pendientes"} sin guardar",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TextButton(onClick = onDiscardDraft, modifier = Modifier.testTag("btn_descartar_borrador")) {
        Text("Descartar")
      }
      TextButton(onClick = onResumeDraft, modifier = Modifier.testTag("btn_recuperar_borrador")) {
        Text("Continuar", fontWeight = FontWeight.Bold)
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
        text = if (isNewDocument) "Guardar nuevo documento" else "Guardar o exportar cambios",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text =
          if (isNewDocument) "«$documentDisplayName» — guárdalo en tu biblioteca local o expórtalo al instante:"
          else "«$documentDisplayName» — elige cómo finalizar sin llenar tu biblioteca de copias repetidas:",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      SheetActionRow(
        icon = Icons.Rounded.Save,
        title = if (isNewDocument) "Guardar «$documentDisplayName» en Documentos" else "Guardar sobre «$documentDisplayName»",
        subtitle =
          if (isNewDocument) "Guarda este nuevo PDF directamente en tu bóveda local"
          else "Actualiza este archivo y conserva el anterior 30 días en Papelera",
        modifier = Modifier.testTag("btn_guardar_reemplazar_original"),
      ) {
        onDismiss()
        onOverwriteOriginal()
      }

      SheetActionRow(
        icon = Icons.Rounded.CopyAll,
        title = if (isNewDocument) "Guardar con otro nombre…" else "Guardar como copia nueva…",
        subtitle = "Elige el nombre exacto del PDF en tu biblioteca",
        modifier = Modifier.testTag("btn_guardar_como_copia"),
      ) {
        showCopyNameDialog = true
      }

      HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

      SheetActionRow(
        icon = Icons.Rounded.Share,
        title = "Compartir PDF ahora",
        subtitle = "Envía el documento editado por WhatsApp, correo o Drive",
        modifier = Modifier.testTag("btn_compartir_borrador"),
      ) {
        onDismiss()
        onShareCurrentPdf()
      }

      SheetActionRow(
        icon = Icons.Rounded.Transform,
        title = "Convertir a Word, Presentación o PNG HD…",
        subtitle = "Exporta a .DOCX editable, .PPTX panorámico o imágenes 300 DPI",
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
    var copyName by remember { mutableStateOf("${documentDisplayName}_copia") }
    AlertDialog(
      onDismissRequest = { showCopyNameDialog = false },
      title = { Text("Guardar como copia nueva") },
      text = {
        OutlinedTextField(
          value = copyName,
          onValueChange = { copyName = it.take(72) },
          singleLine = true,
          label = { Text("Nombre del nuevo documento") },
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
        ) { Text("Guardar copia") }
      },
      dismissButton = {
        TextButton(onClick = { showCopyNameDialog = false }) { Text("Cancelar") }
      },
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
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text("Convertir / Exportar «$documentDisplayName»", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      Text(
        text = "Conversión 100 % local en tu teléfono (sin subir tus archivos a ningún servidor):",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      SheetActionRow(
        icon = Icons.Rounded.Description,
        title = ExportConversionFormat.WORD_DOCX.titleEs,
        subtitle = ExportConversionFormat.WORD_DOCX.subtitleEs,
        modifier = Modifier.testTag("opcion_convertir_WORD_DOCX"),
      ) {
        onDismiss()
        onSelectSafFormat(ExportConversionFormat.WORD_DOCX)
      }

      SheetActionRow(
        icon = Icons.Rounded.Slideshow,
        title = ExportConversionFormat.PRESENTACION_PPTX.titleEs,
        subtitle = ExportConversionFormat.PRESENTACION_PPTX.subtitleEs,
        modifier = Modifier.testTag("opcion_convertir_PRESENTACION_PPTX"),
      ) {
        onDismiss()
        onSelectSafFormat(ExportConversionFormat.PRESENTACION_PPTX)
      }

      SheetActionRow(
        icon = Icons.Rounded.HighQuality,
        title = "Guardar páginas PNG 300 DPI en Galería",
        subtitle = "Imágenes sin pérdida de máxima nitidez en Pictures/NextScan",
        modifier = Modifier.testTag("opcion_convertir_png_galeria"),
      ) {
        onDismiss()
        onExportGalleryPng300Dpi()
      }

      SheetActionRow(
        icon = Icons.Rounded.HighQuality,
        title = ExportConversionFormat.PNG_300DPI_ZIP.titleEs,
        subtitle = ExportConversionFormat.PNG_300DPI_ZIP.subtitleEs,
        modifier = Modifier.testTag("opcion_convertir_PNG_300DPI_ZIP"),
      ) {
        onDismiss()
        onSelectSafFormat(ExportConversionFormat.PNG_300DPI_ZIP)
      }

      SheetActionRow(
        icon = Icons.Rounded.Image,
        title = "Guardar páginas JPG ligeras en Galería",
        subtitle = "Ideal para enviar hojas sueltas rápido por mensajería",
        modifier = Modifier.testTag("opcion_convertir_jpg_galeria"),
      ) {
        onDismiss()
        onExportGalleryJpg()
      }

      SheetActionRow(
        icon = Icons.AutoMirrored.Rounded.Article,
        title = ExportConversionFormat.MARKDOWN_MD.titleEs,
        subtitle = ExportConversionFormat.MARKDOWN_MD.subtitleEs,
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
