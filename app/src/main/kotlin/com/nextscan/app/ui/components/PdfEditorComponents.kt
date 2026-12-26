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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.floatingGlassSurfaceColor
import com.nextscan.app.ui.theme.liquidGlassBorder

/**
 * Cabecera minimalista del Editor PDF: botón Volver, título del documento, menú `⋮` de herramientas
 * (Rango, Añadir, Firmar, Limpiar) y único botón primario «Guardar».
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
) {
  var toolsMenuExpanded by remember { mutableStateOf(false) }

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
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

/**
 * Barra contextual flotante única en cristal sutil para actuar sobre la hoja seleccionada en el
 * Editor PDF (estándar M3 Expressive FloatingToolbar / Apple Files).
 */
@Composable
fun EditorFloatingActionBar(
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  canDelete: Boolean,
  onOpenViewer: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onRotate: () -> Unit,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = floatingGlassSurfaceColor(),
    border = liquidGlassBorder(selected = false),
    shadowElevation = 10.dp,
    modifier =
      modifier
        .navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = 14.dp)
        .fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FloatingBarAction(
        icon = Icons.Rounded.Visibility,
        label = "Ver",
        enabled = true,
        tint = MaterialTheme.colorScheme.onSurface,
        testTag = "btn_editor_view",
        onClick = onOpenViewer,
      )
      FloatingBarAction(
        icon = Icons.Rounded.ArrowUpward,
        label = "Subir",
        enabled = canMoveUp,
        tint = MaterialTheme.colorScheme.onSurface,
        testTag = "btn_editor_up",
        onClick = onMoveUp,
      )
      FloatingBarAction(
        icon = Icons.Rounded.ArrowDownward,
        label = "Bajar",
        enabled = canMoveDown,
        tint = MaterialTheme.colorScheme.onSurface,
        testTag = "btn_editor_down",
        onClick = onMoveDown,
      )
      FloatingBarAction(
        icon = Icons.AutoMirrored.Rounded.RotateRight,
        label = "Rotar",
        enabled = true,
        tint = MaterialTheme.colorScheme.primary,
        testTag = "btn_editor_rotate",
        onClick = onRotate,
      )
      FloatingBarAction(
        icon = Icons.Rounded.ContentCopy,
        label = "Copiar",
        enabled = true,
        tint = MaterialTheme.colorScheme.onSurface,
        testTag = "btn_editor_dup",
        onClick = onDuplicate,
      )
      FloatingBarAction(
        icon = Icons.Rounded.DeleteOutline,
        label = "Borrar",
        enabled = canDelete,
        tint = MaterialTheme.colorScheme.error,
        testTag = "btn_editor_del",
        onClick = onDelete,
      )
    }
  }
}

@Composable
private fun FloatingBarAction(
  icon: ImageVector,
  label: String,
  enabled: Boolean,
  tint: Color,
  testTag: String,
  onClick: () -> Unit,
) {
  val effectiveTint = if (enabled) tint else tint.copy(alpha = 0.28f)
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp),
    modifier =
      Modifier
        .clip(RoundedCornerShape(12.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .testTag(testTag),
  ) {
    Icon(imageVector = icon, contentDescription = label, tint = effectiveTint, modifier = Modifier.size(20.dp))
    Text(text = label, fontSize = 10.sp, color = effectiveTint, maxLines = 1)
  }
}
