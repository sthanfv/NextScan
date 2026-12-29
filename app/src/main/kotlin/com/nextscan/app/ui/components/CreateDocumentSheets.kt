package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Hoja modal Material 3 del botón principal **«Crear»** de la biblioteca:
 * concentra en un flujo unificado de dos pasos dentro de la misma hoja crear un PDF en blanco
 * (con formato, orientación, páginas y carpeta), escanear con cámara e importar PDF o fotos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateActionBottomSheet(
  initialFolder: String = "",
  existingFolders: List<String> = emptyList(),
  startOnBlankPdfForm: Boolean = false,
  onDismiss: () -> Unit,
  onConfirmBlankPdf: (BlankPdfCreationSpec) -> Unit,
  onStartCameraScan: () -> Unit,
  onImportPdf: () -> Unit,
  onImportPhotos: () -> Unit,
  onStartRichWriter: () -> Unit = {},
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showBlankPdfForm by remember { mutableStateOf(startOnBlankPdfForm) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_menu_crear"),
  ) {
    if (!showBlankPdfForm) {
      CreateActionMenuStep(
        onDismiss = onDismiss,
        onStartRichWriter = { onDismiss(); onStartRichWriter() },
        onSelectBlankPdf = { showBlankPdfForm = true },
        onStartCameraScan = { onDismiss(); onStartCameraScan() },
        onImportPdf = { onDismiss(); onImportPdf() },
        onImportPhotos = { onDismiss(); onImportPhotos() },
      )
    } else {
      NewBlankPdfSheetStep(
        initialFolder = initialFolder,
        existingFolders = existingFolders,
        onBack = { showBlankPdfForm = false },
        onDismiss = onDismiss,
        onConfirm = { spec -> onDismiss(); onConfirmBlankPdf(spec) },
      )
    }
  }
}

@Composable
private fun CreateActionMenuStep(
  onDismiss: () -> Unit,
  onStartRichWriter: () -> Unit,
  onSelectBlankPdf: () -> Unit,
  onStartCameraScan: () -> Unit,
  onImportPdf: () -> Unit,
  onImportPhotos: () -> Unit,
) {
  val s = nextScanStrings()
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = s.tr("Crear o agregar documento", "Create or add document"),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = s.closeLabel) }
    }

    CreateOptionCard(
      icon = Icons.AutoMirrored.Rounded.Article,
      title = s.tr("Redactar documento (tipo Word → PDF)", "Write document (Word-style → PDF)"),
      subtitle = s.tr(
        "Informes, cartas o escritos multipágina con justificado, tablas y firma",
        "Multi-page reports, letters or briefs with justification, tables & signature",
      ),
      highlight = true,
      tag = "btn_crear_documento_redactado",
      onClick = onStartRichWriter,
    )
    CreateOptionCard(
      icon = Icons.Rounded.Description,
      title = s.tr("Nuevo PDF en blanco (diseño libre)", "New blank PDF (freeform canvas)"),
      subtitle = s.tr("Hojas libres con cuadros de texto, formas, sellos, fotos y firmas", "Blank sheets with text boxes, shapes, stamps, photos & signatures"),
      highlight = false,
      tag = "btn_crear_pdf_blanco",
      onClick = onSelectBlankPdf,
    )
    CreateOptionCard(
      icon = Icons.Rounded.DocumentScanner,
      title = s.tr("Escanear con cámara", "Scan with camera"),
      subtitle = s.tr("Detecta bordes automáticamente y corrige perspectiva", "Automatic edge detection & perspective correction"),
      highlight = false,
      tag = "btn_nuevo_escaneo",
      onClick = onStartCameraScan,
    )
    CreateOptionCard(
      icon = Icons.Rounded.FolderOpen,
      title = s.tr("Importar archivo PDF", "Import PDF file"),
      subtitle = s.tr("Abre, revisa o edita uno o varios PDFs existentes", "Open, review or edit one or more existing PDFs"),
      highlight = false,
      tag = "btn_importar_pdf_menu",
      onClick = onImportPdf,
    )
    CreateOptionCard(
      icon = Icons.Rounded.PhotoLibrary,
      title = s.tr("Importar fotos de galería", "Import gallery photos"),
      subtitle = s.tr("Convierte imágenes del dispositivo en un PDF limpio", "Convert device images into a clean PDF"),
      highlight = false,
      tag = "btn_importar_fotos_menu",
      onClick = onImportPhotos,
    )

    Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    Spacer(modifier = Modifier.height(8.dp))
  }
}

@Composable
private fun CreateOptionCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  highlight: Boolean,
  tag: String,
  onClick: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(18.dp),
    color = if (highlight) cs.primaryContainer.copy(alpha = 0.72f) else cs.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth().testTag(tag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlight) cs.primary else cs.secondaryContainer,
        modifier = Modifier.size(44.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (highlight) cs.onPrimary else cs.onSecondaryContainer,
            modifier = Modifier.size(22.dp),
          )
        }
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = if (highlight) cs.onPrimaryContainer else cs.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = if (highlight) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant,
        )
      }
    }
  }
}

/**
 * Paso de configuración inicial para crear un nuevo PDF en blanco dentro de la hoja modal:
 * permite definir título, formato de papel (`A4`, `Carta`, `Oficio`), orientación, páginas iniciales y carpeta.
 */
@Composable
private fun NewBlankPdfSheetStep(
  initialFolder: String,
  existingFolders: List<String>,
  onBack: () -> Unit,
  onDismiss: () -> Unit,
  onConfirm: (BlankPdfCreationSpec) -> Unit,
) {
  val s = nextScanStrings()
  var title by remember { mutableStateOf(s.tr("Nuevo documento", "New document")) }
  var format by remember { mutableStateOf(PdfPageFormat.A4) }
  var landscape by remember { mutableStateOf(false) }
  var pageCount by remember { mutableIntStateOf(1) }
  var folder by remember { mutableStateOf(initialFolder) }
  val suggestedFolders = remember(existingFolders) { (listOf("", "Trabajo", "Personal", "Trámites") + existingFolders).distinct().take(6) }

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("btn_volver_menu_crear")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.tr("Volver al menú crear", "Back to create menu"))
        }
        Text(
          text = s.tr("Nuevo PDF en blanco", "New blank PDF"),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = s.closeLabel) }
    }

    OutlinedTextField(
      value = title,
      onValueChange = { title = it.take(64) },
      singleLine = true,
      label = { Text(s.tr("Título del documento", "Document title")) },
      placeholder = { Text(s.tr("Ej. Contrato de servicios", "e.g. Service Agreement")) },
      modifier = Modifier.fillMaxWidth().testTag("input_titulo_nuevo_pdf"),
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(s.tr("Tamaño de hoja", "Page size"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PdfPageFormat.entries.forEach { option ->
          FilterChip(
            selected = format == option,
            onClick = { format = option },
            label = { Text(option.label, maxLines = 1) },
            modifier = Modifier.testTag("chip_formato_${option.name.lowercase()}"),
          )
        }
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(s.tr("Orientación", "Orientation"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = !landscape,
          onClick = { landscape = false },
          label = { Text(s.tr("Vertical", "Portrait"), maxLines = 1) },
          modifier = Modifier.testTag("chip_orientacion_vertical"),
        )
        FilterChip(
          selected = landscape,
          onClick = { landscape = true },
          label = { Text(s.tr("Horizontal", "Landscape"), maxLines = 1) },
          modifier = Modifier.testTag("chip_orientacion_horizontal"),
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(s.tr("Hojas iniciales", "Initial pages"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(
          s.tr("Luego puedes añadir más", "You can add more later"),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          enabled = pageCount > 1,
          onClick = { pageCount = (pageCount - 1).coerceAtLeast(1) },
          modifier = Modifier.testTag("btn_menos_hojas_nuevo_pdf"),
        ) { Icon(Icons.Rounded.Remove, contentDescription = s.tr("Menos hojas", "Fewer pages")) }
        Text(
          text = pageCount.toString(),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
        IconButton(
          enabled = pageCount < 20,
          onClick = { pageCount = (pageCount + 1).coerceAtMost(20) },
          modifier = Modifier.testTag("btn_mas_hojas_nuevo_pdf"),
        ) { Icon(Icons.Rounded.Add, contentDescription = s.tr("Más hojas", "More pages")) }
      }
    }

    if (suggestedFolders.size > 1) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(s.tr("Carpeta (opcional)", "Folder (optional)"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          suggestedFolders.forEach { f ->
            FilterChip(selected = folder == f, onClick = { folder = f }, label = { Text(f.ifBlank { s.tr("Sin carpeta", "No folder") }, maxLines = 1) })
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(onClick = onDismiss) { Text(s.cancelButton, maxLines = 1) }
      Button(
        onClick = {
          val safeTitle = title.trim().ifBlank { s.tr("Documento_Nuevo", "New_Document") }
          onConfirm(BlankPdfCreationSpec(safeTitle, format, landscape, pageCount, folder))
        },
        modifier = Modifier.testTag("btn_confirmar_crear_pdf"),
      ) { Text(s.tr("Crear y diseñar", "Create & design"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }

    Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    Spacer(modifier = Modifier.height(8.dp))
  }
}
