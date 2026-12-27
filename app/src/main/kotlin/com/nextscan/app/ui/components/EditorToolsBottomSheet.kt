package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.nextScanSheetContainerColor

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
  onOpenImageOverlay: () -> Unit = {},
  onOpenUniversalConverter: () -> Unit = {},
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    modifier = Modifier.testTag("sheet_herramientas_editor"),
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxWidth().testTag("lista_herramientas_editor"),
      contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item {
        Column {
          Text("Herramientas del PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(documentName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
      }

      item { SheetSectionLabel("Diseñar y Anotar") }
      item {
        SheetActionRow(
          Icons.Rounded.TextFields,
          "Compositor visual (Texto, Imagen, Firma)",
          "Añade múltiples bloques, toca renglones o usa corrector elástico",
          modifier = Modifier.testTag("accion_editar_texto_directo"),
        ) {
          onDismiss(); onOpenTextAnnotate()
        }
      }
      item {
        SheetActionRow(
          Icons.Rounded.AddPhotoAlternate,
          "Insertar imagen rápida en página",
          "Coloca y redimensiona una foto, logo o sello individual",
          modifier = Modifier.testTag("accion_insertar_imagen_pagina"),
        ) {
          onDismiss(); onOpenImageOverlay()
        }
      }
      item {
        SheetActionRow(Icons.Rounded.Draw, "Firmar PDF", "Dibuja o reutiliza tu firma manuscrita con fecha") {
          onDismiss(); onOpenSignature()
        }
      }
      item {
        SheetActionRow(Icons.Rounded.Highlight, "Resaltar en lote", "Marca varias líneas en color translúcido a la vez") {
          onDismiss(); onOpenHighlight()
        }
      }
      item {
        SheetActionRow(Icons.AutoMirrored.Rounded.TextSnippet, "Extraer texto (PDF / OCR)", "Copia texto digital o escaneado en español") {
          onDismiss(); onExtractOcr()
        }
      }

      item { SheetSectionLabel("Estructura de páginas") }
      item {
        SheetActionRow(Icons.AutoMirrored.Rounded.NoteAdd, "Añadir páginas", "Hoja en blanco, imagen, otro PDF o lote del escáner") {
          onDismiss(); onOpenAppend()
        }
      }
      item {
        SheetActionRow(Icons.Rounded.ContentCut, "Extraer rango", "Crea un nuevo PDF con páginas específicas") {
          onDismiss(); onOpenRange()
        }
      }
      item {
        SheetActionRow(Icons.Rounded.FormatListNumbered, "Numerar páginas", "Agrega numeración 1 / N al pie de todas las hojas") {
          onDismiss(); onAddPageNumbers()
        }
      }
      item {
        SheetActionRow(Icons.Rounded.WaterDrop, "Marca de agua", "Texto diagonal semitransparente en todo el documento") {
          onDismiss(); onOpenWatermark()
        }
      }

      item { SheetSectionLabel("Optimizar, Convertir y Privacidad") }
      item {
        SheetActionRow(Icons.Rounded.Compress, "Comprimir PDF (< 2 MB)", "Reduce peso manteniendo la nitidez del documento") {
          onDismiss(); onCompressPdf()
        }
      }
      item {
        SheetActionRow(
          Icons.Rounded.Transform,
          "Convertir a Word, PPTX o PNG 300 DPI",
          "Exporta a .DOCX editable, presentación HD o imágenes sin pérdida",
          modifier = Modifier.testTag("accion_convertir_universal"),
        ) {
          onDismiss(); onOpenUniversalConverter()
        }
      }
      item {
        SheetActionRow(Icons.Rounded.Image, "Exportar hojas JPG", "Guarda todas las páginas en la Galería") {
          onDismiss(); onExportImages()
        }
      }
      item {
        SheetActionRow(Icons.Rounded.Print, "Imprimir PDF", "Envía el documento al servicio de impresión") {
          onDismiss(); onPrintPdf()
        }
      }
      item(key = "limpiar_metadatos") {
        SheetActionRow(
          icon = Icons.Rounded.PrivacyTip,
          title = "Limpiar metadatos",
          subtitle = "Elimina autor, equipo y datos ocultos",
          modifier = Modifier.testTag("accion_limpiar_metadatos"),
        ) {
          onDismiss(); onStripMetadata()
        }
      }
      item {
        Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        Spacer(modifier = Modifier.height(28.dp))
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
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      modifier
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
