package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry

/**
 * Cabecera minimalista del Editor PDF: Volver, título, botones discretos Deshacer/Rehacer,
 * menú `⋮` de herramientas (Firmar, Comprimir, OCR, Anotar, Limpiar) y botón primario «Guardar».
 */
@Composable
fun EditorMinimalHeader(
  document: PdfDocumentEntry,
  activePageCount: Int,
  isBusy: Boolean,
  onBack: () -> Unit,
  onSaveEdited: () -> Unit,
  onOpenRange: () -> Unit,
  onOpenAppend: () -> Unit,
  onOpenSignature: () -> Unit,
  onOpenTextAnnotate: () -> Unit,
  onOpenHighlight: () -> Unit,
  onOpenWatermark: () -> Unit,
  onAddPageNumbers: () -> Unit,
  onExportImages: () -> Unit,
  onPrintPdf: () -> Unit,
  onStripMetadata: () -> Unit,
  canUndo: Boolean = false,
  canRedo: Boolean = false,
  onUndo: () -> Unit = {},
  onRedo: () -> Unit = {},
  onCompressPdf: () -> Unit = {},
  onExtractOcr: () -> Unit = {},
) {
  var toolsMenuExpanded by remember { mutableStateOf(false) }

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    IconButton(onClick = onBack, modifier = Modifier.testTag("btn_volver_editor")) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver a Documentos")
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = document.displayName,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "$activePageCount ${if (activePageCount == 1) "página" else "páginas"}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    if (canUndo || canRedo) {
      IconButton(
        onClick = onUndo,
        enabled = canUndo && !isBusy,
        modifier = Modifier.testTag("btn_editor_deshacer"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer cambio")
      }
      IconButton(
        onClick = onRedo,
        enabled = canRedo && !isBusy,
        modifier = Modifier.testTag("btn_editor_rehacer"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer cambio")
      }
    }

    Box {
      IconButton(
        onClick = { toolsMenuExpanded = true },
        enabled = !isBusy,
        modifier = Modifier.testTag("btn_editor_herramientas"),
      ) {
        Icon(Icons.Rounded.MoreVert, contentDescription = "Herramientas del PDF")
      }
      DropdownMenu(expanded = toolsMenuExpanded, onDismissRequest = { toolsMenuExpanded = false }) {
        val items =
          listOf(
            Triple("Comprimir (< 2 MB)", Icons.Rounded.Compress, onCompressPdf),
            Triple("Extraer texto (OCR)", Icons.AutoMirrored.Rounded.TextSnippet, onExtractOcr),
            Triple("Escribir / Corrector", Icons.Rounded.TextFields, onOpenTextAnnotate),
            Triple("Resaltar texto", Icons.Rounded.Highlight, onOpenHighlight),
            Triple("Firmar PDF", Icons.Rounded.Draw, onOpenSignature),
            Triple("Marca de agua", Icons.Rounded.WaterDrop, onOpenWatermark),
            Triple("Numerar páginas", Icons.Rounded.FormatListNumbered, onAddPageNumbers),
            Triple("Extraer rango", Icons.Rounded.ContentCut, onOpenRange),
            Triple("Añadir páginas", Icons.AutoMirrored.Rounded.NoteAdd, onOpenAppend),
            Triple("Exportar hojas JPG", Icons.Rounded.Image, onExportImages),
            Triple("Imprimir PDF", Icons.Rounded.Print, onPrintPdf),
            Triple("Limpiar metadatos", Icons.Rounded.PrivacyTip, onStripMetadata),
          )
        items.forEach { (label, icon, action) ->
          DropdownMenuItem(
            text = { Text(label) },
            leadingIcon = { Icon(icon, contentDescription = null) },
            onClick = { toolsMenuExpanded = false; action() },
          )
        }
      }
    }

    Button(
      onClick = onSaveEdited,
      enabled = !isBusy && activePageCount > 0,
      shape = RoundedCornerShape(50),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      modifier = Modifier.padding(end = 6.dp).testTag("btn_guardar_edicion"),
    ) {
      Text("Guardar", fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
  }
}

/**
 * Hoja limpia del Editor PDF (estándar *Content-First*): solo el papel con su miniatura real
 * `ARGB_8888`, indicador discreto de selección y el número de página debajo, sin botones repetidos.
 */
@Composable
fun CleanEditablePageTile(
  document: PdfDocumentEntry,
  index: Int,
  page: EditablePdfPage,
  isSelected: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  onSelect: () -> Unit,
  onOpenInViewer: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val thumb by produceState<Bitmap?>(initialValue = null, document.filePath, document.updatedAtMs, page.sourcePage1Based) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page.sourcePage1Based - 1, document.updatedAtMs)
  }

  Column(
    modifier = modifier.fillMaxWidth().testTag("editor_page_${page.uid}"),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = Color.Transparent,
      border =
        if (isSelected) {
          BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
          BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
        },
      shadowElevation = if (isSelected) 4.dp else 1.dp,
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(0.75f)
          .clip(RoundedCornerShape(12.dp))
          .clickable { if (isSelected) onOpenInViewer() else onSelect() }
          .testTag("editor_page_thumb_${page.uid}"),
    ) {
      Box(modifier = Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
        val bmp = thumb
        if (bmp != null) {
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Página ${index + 1}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = page.extraRotationDeg.toFloat() },
          )
        } else {
          Icon(
            Icons.Rounded.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
            modifier = Modifier.size(34.dp),
          )
        }

        if (isSelected) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                Icons.Rounded.Check,
                contentDescription = "Seleccionada",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
              )
            }
          }
        }

        if (page.extraRotationDeg != 0) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = Color(0xCC111114),
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
          ) {
            Text(
              text = "${page.extraRotationDeg}°",
              color = Color.White,
              fontSize = 10.sp,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }
    }

    Text(
      text = if (page.sourcePage1Based != index + 1) "${index + 1} (orig. ${page.sourcePage1Based})" else "${index + 1}",
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
      color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
  }
}
