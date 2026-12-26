package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Panel inferior moderno (`ModalBottomSheet` redondeado) con las herramientas del Editor PDF,
 * sustituyendo el menú desplegable gris cuadrado del sistema por una hoja acorde al tema NextScan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorToolsBottomSheet(
  documentName: String,
  onDismiss: () -> Unit,
  onOpenTextAnnotate: () -> Unit,
  onOpenHighlight: () -> Unit,
  onOpenSignature: () -> Unit,
  onExtractOcr: () -> Unit,
  onOpenWatermark: () -> Unit,
  onAddPageNumbers: () -> Unit,
  onOpenRange: () -> Unit,
  onOpenAppend: () -> Unit,
  onCompressPdf: () -> Unit,
  onExportImages: () -> Unit,
  onPrintPdf: () -> Unit,
  onStripMetadata: () -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    modifier = Modifier.testTag("sheet_herramientas_editor"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column {
        Text("Herramientas del PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(documentName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
      }

      SheetSectionLabel("Anotar y Texto")
      SheetActionRow(Icons.AutoMirrored.Rounded.TextSnippet, "Extraer texto (PDF / OCR)", "Copia texto digital o escaneado en español") {
        onDismiss(); onExtractOcr()
      }
      SheetActionRow(Icons.Rounded.TextFields, "Escribir / Corrector", "Tapa un dato viejo en blanco y escribe encima") {
        onDismiss(); onOpenTextAnnotate()
      }
      SheetActionRow(Icons.Rounded.Highlight, "Resaltar texto", "Marca líneas importantes en color translúcido") {
        onDismiss(); onOpenHighlight()
      }
      SheetActionRow(Icons.Rounded.Draw, "Firmar PDF", "Estampa tu firma manuscrita y fecha") {
        onDismiss(); onOpenSignature()
      }

      SheetSectionLabel("Organizar y Optimizar")
      SheetActionRow(Icons.AutoMirrored.Rounded.NoteAdd, "Añadir páginas", "Desde otro PDF, el escáner o una hoja en blanco") {
        onDismiss(); onOpenAppend()
      }
      SheetActionRow(Icons.Rounded.ContentCut, "Extraer rango", "Crea un nuevo PDF con páginas específicas") {
        onDismiss(); onOpenRange()
      }
      SheetActionRow(Icons.Rounded.Compress, "Comprimir PDF (< 2 MB)", "Reduce peso manteniendo el texto nítido") {
        onDismiss(); onCompressPdf()
      }
      SheetActionRow(Icons.Rounded.WaterDrop, "Marca de agua", "Texto diagonal en todas las páginas") {
        onDismiss(); onOpenWatermark()
      }
      SheetActionRow(Icons.Rounded.FormatListNumbered, "Numerar páginas", "Agrega numeración 1 / N al pie") {
        onDismiss(); onAddPageNumbers()
      }

      SheetSectionLabel("Exportar y Privacidad")
      SheetActionRow(Icons.Rounded.Image, "Exportar hojas JPG", "Guarda todas las páginas en la Galería") {
        onDismiss(); onExportImages()
      }
      SheetActionRow(Icons.Rounded.Print, "Imprimir PDF", "Envía el documento al servicio de impresión") {
        onDismiss(); onPrintPdf()
      }
      SheetActionRow(Icons.Rounded.PrivacyTip, "Limpiar metadatos", "Elimina autor, equipo y datos ocultos") {
        onDismiss(); onStripMetadata()
      }
    }
  }
}

@Composable
private fun SheetSectionLabel(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(top = 4.dp),
  )
}

@Composable
fun SheetActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String? = null,
  tint: Color = MaterialTheme.colorScheme.primary,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = tint.copy(alpha = 0.14f),
      modifier = Modifier.size(38.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
      }
    }
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
      if (!subtitle.isNullOrBlank()) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
      }
    }
  }
}
