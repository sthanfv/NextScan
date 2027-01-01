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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState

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
  onOpenImageOverlay: () -> Unit = {},
  onOpenUniversalConverter: () -> Unit = {},
  onMakeSearchableOcr: () -> Unit = {},
  onOpenDestructiveRedaction: () -> Unit = {},
  onOpenProtectPdfPassword: () -> Unit = {},
  onToggleMultiSelect: () -> Unit = {},
  onOpenAdvancedTools: () -> Unit = {},
  hazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  var toolsMenuExpanded by remember { mutableStateOf(false) }
  val strings = nextScanStrings()
  val headerShape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
  val glassTier = LocalGlassTier.current

  val display = LocalNextScanDisplay.current
  val hasUndoControls = canUndo || canRedo
  val stackTitleBelow = display.effectiveWidthDp < 410f && (hasUndoControls || activePageCount > 1)
  val moveUndoToSecondRow = stackTitleBelow && display.useUltraCompactChrome && hasUndoControls && activePageCount > 1
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .zIndex(1f)
        .then(
          if (glassTier == GlassTier.FLAT) Modifier.background(MaterialTheme.colorScheme.background, headerShape)
          else Modifier.nextScanGlass(shape = headerShape, hazeState = hazeState),
        ),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = display.compactHorizontalPadding, vertical = 4.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (display.useUltraCompactChrome) 0.dp else 2.dp),
      ) {
        IconButton(onClick = onBack, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_volver_editor")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.tr("Volver a Documentos", "Back to Documents"))
        }
        if (!stackTitleBelow) {
          Column(modifier = Modifier.weight(1f)) {
            AdaptiveSingleLineText(document.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            AdaptiveSingleLineText(
              text = "$activePageCount ${if (activePageCount == 1) strings.pageSingular else strings.pagePlural}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
        }

        if (hasUndoControls && !moveUndoToSecondRow) {
          IconButton(
            onClick = onUndo, enabled = canUndo && !isBusy,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_editor_deshacer"),
          ) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = strings.tr("Deshacer cambio", "Undo change")) }
          IconButton(
            onClick = onRedo, enabled = canRedo && !isBusy,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_editor_rehacer"),
          ) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = strings.tr("Rehacer cambio", "Redo change")) }
        }

        if (activePageCount > 1) {
          IconButton(
            onClick = onToggleMultiSelect, enabled = !isBusy,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_editor_seleccion_multiple"),
          ) { Icon(Icons.Rounded.Checklist, contentDescription = strings.tr("Seleccionar varias páginas", "Select multiple pages")) }
        }

        Box {
          IconButton(
            onClick = { toolsMenuExpanded = true }, enabled = !isBusy,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_editor_herramientas"),
          ) { Icon(Icons.Rounded.MoreVert, contentDescription = strings.tr("Herramientas del PDF", "PDF Tools")) }
          if (toolsMenuExpanded) {
            EditorToolsBottomSheet(
              documentName = document.displayName,
              onDismiss = { toolsMenuExpanded = false },
              onOpenTextAnnotate = onOpenTextAnnotate,
              onOpenHighlight = onOpenHighlight,
              onOpenSignature = onOpenSignature,
              onExtractOcr = onExtractOcr,
              onOpenWatermark = onOpenWatermark,
              onAddPageNumbers = onAddPageNumbers,
              onOpenRange = onOpenRange,
              onOpenAppend = onOpenAppend,
              onCompressPdf = onCompressPdf,
              onExportImages = onExportImages,
              onPrintPdf = onPrintPdf,
              onStripMetadata = onStripMetadata,
              onOpenImageOverlay = onOpenImageOverlay,
              onOpenUniversalConverter = onOpenUniversalConverter,
              onMakeSearchableOcr = onMakeSearchableOcr,
              onOpenDestructiveRedaction = onOpenDestructiveRedaction,
              onOpenProtectPdfPassword = onOpenProtectPdfPassword,
              onOpenAdvancedTools = onOpenAdvancedTools,
            )
          }
        }

        Button(
          onClick = onSaveEdited, enabled = !isBusy && activePageCount > 0, shape = RoundedCornerShape(50),
          contentPadding = PaddingValues(horizontal = display.buttonHorizontalPadding, vertical = 8.dp),
          modifier = Modifier.padding(end = 4.dp).testTag("btn_guardar_edicion"),
        ) { AdaptiveSingleLineText(text = strings.saveLabel, fontWeight = FontWeight.SemiBold) }
      }
      if (stackTitleBelow) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, bottom = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Column(modifier = Modifier.weight(1f)) {
            AdaptiveSingleLineText(document.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            AdaptiveSingleLineText(
              text = "$activePageCount ${if (activePageCount == 1) strings.pageSingular else strings.pagePlural}",
              style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (moveUndoToSecondRow) {
            IconButton(
              onClick = onUndo, enabled = canUndo && !isBusy,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_editor_deshacer"),
            ) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = strings.tr("Deshacer cambio", "Undo change")) }
            IconButton(
              onClick = onRedo, enabled = canRedo && !isBusy,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_editor_rehacer"),
            ) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = strings.tr("Rehacer cambio", "Redo change")) }
          }
        }
      }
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
  isMultiSelectMode: Boolean = false,
  selectionNumber: Int? = null,
  isDragging: Boolean = false,
  dragOffset: Offset = Offset.Zero,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val thumb by produceState<Bitmap?>(initialValue = null, document.filePath, document.updatedAtMs, page.sourcePage1Based) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page.sourcePage1Based - 1, document.updatedAtMs)
  }
  val highlighted = isDragging || (if (isMultiSelectMode) selectionNumber != null else isSelected)

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .zIndex(if (isDragging) 8f else 0f)
        .graphicsLayer {
          if (isDragging) {
            translationX = dragOffset.x
            translationY = dragOffset.y
            scaleX = 1.04f
            scaleY = 1.04f
          }
        }
        .testTag("editor_page_${page.uid}"),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = Color.Transparent,
      border =
        when {
          isDragging -> BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
          highlighted -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
          else -> BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
        },
      shadowElevation =
        when {
          isDragging -> 12.dp
          highlighted -> 4.dp
          else -> 1.dp
        },
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(0.75f)
          .clip(RoundedCornerShape(12.dp))
          .clickable {
            if (isMultiSelectMode) {
              onSelect()
            } else if (isSelected) {
              onOpenInViewer()
            } else {
              onSelect()
            }
          }
          .testTag("editor_page_thumb_${page.uid}"),
    ) {
      Box(modifier = Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
        val bmp = thumb
        if (bmp != null) {
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = s.tr("Página ${index + 1}", "Page ${index + 1}"),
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

        if (isMultiSelectMode) {
          val badgeColor =
            if (selectionNumber != null) MaterialTheme.colorScheme.primary
            else Color(0x99111114)
          Surface(
            shape = CircleShape,
            color = badgeColor,
            border = if (selectionNumber == null) BorderStroke(1.5.dp, Color.White) else null,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              if (selectionNumber != null) {
                Text(
                  text = selectionNumber.toString(),
                  color = MaterialTheme.colorScheme.onPrimary,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        } else if (isSelected) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                Icons.Rounded.Check,
                contentDescription = s.tr("Seleccionada", "Selected"),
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
      fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
      color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
