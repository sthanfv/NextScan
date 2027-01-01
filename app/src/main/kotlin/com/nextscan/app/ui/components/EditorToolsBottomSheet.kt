package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Panel inferior moderno (`ModalBottomSheet` redondeado con grupos en tarjetas Material 3)
 * con las herramientas del Editor PDF organizadas por flujo de trabajo.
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
  onMakeSearchableOcr: () -> Unit = {},
  onOpenDestructiveRedaction: () -> Unit = {},
  onOpenProtectPdfPassword: () -> Unit = {},
  onOpenAdvancedTools: () -> Unit = {},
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
    modifier = Modifier.testTag("sheet_herramientas_editor"),
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxWidth().testTag("lista_herramientas_editor"),
      contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 36.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        Column {
          Text(strings.tr("Herramientas del PDF", "PDF Tools"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            documentName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      item {
        SheetToolsGroupCard(title = strings.tr("Editar esta hoja", "Edit this page")) {
          SheetActionRow(
            Icons.Rounded.TextFields,
            strings.tr("Editar hoja (Texto, Sellos, Imagen, Firma)", "Edit page (Text, Stamps, Image, Signature)"),
            strings.tr(
              "Editor visual completo: texto alineado, corrector, formas, sellos y resaltador",
              "Full visual editor: aligned text, whiteout, shapes, stamps & highlighter",
            ),
            modifier = Modifier.testTag("accion_editar_texto_directo"),
          ) {
            onDismiss()
            onOpenTextAnnotate()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.Draw,
            strings.tr("Firmar rápido", "Quick sign"),
            strings.tr("Estampa tu firma manuscrita con fecha en 1 paso", "Stamp your handwritten signature with date in 1 step"),
          ) {
            onDismiss()
            onOpenSignature()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.AutoMirrored.Rounded.TextSnippet,
            strings.tr("Extraer texto (PDF / OCR)", "Extract text (PDF / OCR)"),
            strings.tr("Copia texto digital o escaneado sin conexión", "Copy digital or scanned text offline"),
          ) {
            onDismiss()
            onExtractOcr()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.Highlight,
            strings.tr("Resaltar varias líneas", "Highlight multiple lines"),
            strings.tr("Marca múltiples líneas seguidas con marcador translúcido", "Mark consecutive lines with a translucent highlighter"),
          ) {
            onDismiss()
            onOpenHighlight()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.AddPhotoAlternate,
            strings.tr("Insertar foto suelta", "Insert standalone photo"),
            strings.tr("Coloca una imagen individual sin abrir el editor completo", "Place a single image without opening the full editor"),
            modifier = Modifier.testTag("accion_insertar_imagen_pagina"),
          ) {
            onDismiss()
            onOpenImageOverlay()
          }
        }
      }

      item {
        SheetToolsGroupCard(title = strings.tr("Estructura de páginas", "Page structure")) {
          SheetActionRow(
            Icons.AutoMirrored.Rounded.NoteAdd,
            strings.tr("Añadir páginas", "Add pages"),
            strings.tr("Hoja en blanco, imagen, otro PDF o lote del escáner", "Blank page, image, another PDF, or scanner batch"),
          ) {
            onDismiss()
            onOpenAppend()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.ContentCut,
            strings.tr("Extraer rango", "Extract page range"),
            strings.tr("Crea un nuevo PDF con páginas específicas", "Create a new PDF with specific pages"),
          ) {
            onDismiss()
            onOpenRange()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.FormatListNumbered,
            strings.tr("Numerar páginas", "Number pages"),
            strings.tr("Agrega numeración 1 / N al pie de todas las hojas", "Add 1 / N page numbering to all pages"),
          ) {
            onDismiss()
            onAddPageNumbers()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.WaterDrop,
            strings.tr("Marca de agua", "Watermark"),
            strings.tr("Texto diagonal semitransparente en todo el documento", "Semi-transparent diagonal text across the document"),
          ) {
            onDismiss()
            onOpenWatermark()
          }
        }
      }

      item {
        SheetToolsGroupCard(title = strings.tr("Optimizar y convertir", "Optimize & convert")) {
          SheetActionRow(
            Icons.Rounded.Compress,
            strings.tr("Comprimir PDF (< 2 MB)", "Compress PDF (< 2 MB)"),
            strings.tr("Reduce peso manteniendo la nitidez del documento", "Reduce file size while preserving clarity"),
          ) {
            onDismiss()
            onCompressPdf()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.AutoFixHigh,
            strings.tr("Arsenal PDF Avanzado (Fase 2)", "Advanced PDF Arsenal"),
            strings.tr("Comparar, aplanar, dividir, N-Up, folleto, grises y reparar", "Compare, flatten, split, N-Up, booklet, grayscale & repair"),
            modifier = Modifier.testTag("accion_arsenal_pdf_avanzado"),
          ) {
            onDismiss()
            onOpenAdvancedTools()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.Transform,
            strings.tr("Convertir a Word, PPTX o PNG 300 DPI", "Convert to Word, PPTX, or 300 DPI PNG"),
            strings.tr("Exporta a .DOCX editable, presentación HD o imágenes sin pérdida", "Export to editable .DOCX, HD presentation, or lossless images"),
            modifier = Modifier.testTag("accion_convertir_universal"),
          ) {
            onDismiss()
            onOpenUniversalConverter()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.FindInPage,
            strings.toolMakeSearchableTitle,
            strings.toolMakeSearchableSubtitle,
            modifier = Modifier.testTag("accion_hacer_pdf_buscable"),
          ) {
            onDismiss()
            onMakeSearchableOcr()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.Image,
            strings.tr("Exportar hojas JPG", "Export pages as JPG"),
            strings.tr("Guarda todas las páginas en la Galería", "Save all pages to Gallery"),
          ) {
            onDismiss()
            onExportImages()
          }
          SheetRowDivider()
          SheetActionRow(
            Icons.Rounded.Print,
            strings.tr("Imprimir PDF", "Print PDF"),
            strings.tr("Envía el documento al servicio de impresión", "Send document to print service"),
          ) {
            onDismiss()
            onPrintPdf()
          }
        }
      }

      item(key = "limpiar_metadatos") {
        SheetToolsGroupCard(title = strings.tr("Privacidad", "Privacy")) {
          SheetActionRow(
            icon = Icons.Rounded.Block,
            title = strings.toolRedactTitle,
            subtitle = strings.toolRedactSubtitle,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("accion_censura_irreversible"),
          ) {
            onDismiss()
            onOpenDestructiveRedaction()
          }
          SheetRowDivider()
          SheetActionRow(
            icon = Icons.Rounded.Lock,
            title = strings.toolProtectPdfTitle,
            subtitle = strings.toolProtectPdfSubtitle,
            modifier = Modifier.testTag("accion_proteger_pdf_clave"),
          ) {
            onDismiss()
            onOpenProtectPdfPassword()
          }
          SheetRowDivider()
          SheetActionRow(
            icon = Icons.Rounded.PrivacyTip,
            title = strings.tr("Limpiar metadatos", "Strip metadata"),
            subtitle = strings.tr("Elimina autor, equipo y datos ocultos", "Remove author, device, and hidden metadata"),
            modifier = Modifier.testTag("accion_limpiar_metadatos"),
          ) {
            onDismiss()
            onStripMetadata()
          }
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
private fun SheetToolsGroupCard(title: String, content: @Composable ColumnScope.() -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(start = 4.dp),
    )
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), content = content)
    }
  }
}

@Composable
private fun SheetRowDivider() {
  HorizontalDivider(
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    modifier = Modifier.padding(horizontal = 12.dp),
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
        .padding(horizontal = 10.dp, vertical = 10.dp),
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
      Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (!subtitle.isNullOrBlank()) {
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
