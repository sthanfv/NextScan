package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LastPage
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.nextscan.app.data.ocr.DetectedPdfImageObject
import com.nextscan.app.data.ocr.PdfEmbeddedObjectKind
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Superposición interactiva de **sellos, emblemas e imágenes detectados dentro del PDF**:
 * permite tocar cualquier objeto gráfico incrustado para extraerlo como capa editable (mover,
 * redimensionar, girar `0°..359°`, reemplazar o borrar) mostrando su formato y calidad de escala.
 */
@Composable
internal fun ComposerDetectedImagesOverlay(
  detectedImages: List<DetectedPdfImageObject>,
  fittedRect: Rect,
  accentColor: Color,
  onSelectDetectedImage: (DetectedPdfImageObject) -> Unit,
  hasSelectedLayer: Boolean = false,
) {
  if (detectedImages.isEmpty() || fittedRect.width <= 1f || fittedRect.height <= 1f) return
  val density = LocalDensity.current
  Box(modifier = Modifier.fillMaxSize().zIndex(0.75f)) {
    detectedImages.forEach { obj ->
      val leftPx = fittedRect.left + obj.xNorm * fittedRect.width
      val topPx = fittedRect.top + obj.yNorm * fittedRect.height
      val rawW = (obj.widthNorm * fittedRect.width).coerceAtLeast(4f)
      val rawH = (obj.heightNorm * fittedRect.height).coerceAtLeast(4f)
      val minHitPx = with(density) { 48.dp.toPx() }
      val hitW = rawW.coerceAtLeast(minHitPx)
      val hitH = rawH.coerceAtLeast(minHitPx)
      val hitLeft = leftPx - (hitW - rawW) * 0.5f
      val hitTop = topPx - (hitH - rawH) * 0.5f
      val badgeLabel =
        if (obj.kind == PdfEmbeddedObjectKind.SEAL_OR_LOGO) tr("Sello", "Seal")
        else tr("Imagen", "Image")
      val a11yDesc =
        tr(
          "$badgeLabel detectado (${obj.formatLabel}, ${obj.pixelWidth}×${obj.pixelHeight}). Toca para editar.",
          "Detected $badgeLabel (${obj.formatLabel}, ${obj.pixelWidth}×${obj.pixelHeight}). Tap to edit.",
        )
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .offset { IntOffset(hitLeft.roundToInt(), hitTop.roundToInt()) }
            .size(width = with(density) { hitW.toDp() }, height = with(density) { hitH.toDp() })
            .semantics { contentDescription = a11yDesc }
            .testTag("guia_imagen_pdf_${obj.resourceName}")
            .clickable { onSelectDetectedImage(obj) },
      ) {
        Box(
          modifier =
            Modifier
              .size(width = with(density) { rawW.toDp() }, height = with(density) { rawH.toDp() })
              .background(if (hasSelectedLayer) Color.Transparent else accentColor.copy(alpha = 0.02f), RoundedCornerShape(4.dp)),
        )
        if (!hasSelectedLayer) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = accentColor.copy(alpha = 0.72f),
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(2.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Icon(
                imageVector = if (obj.kind == PdfEmbeddedObjectKind.SEAL_OR_LOGO) Icons.Rounded.Verified else Icons.Rounded.Image,
                contentDescription = null,
                modifier = Modifier.size(10.dp),
              )
              Text(
                text = "$badgeLabel · ${obj.formatLabel}",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Diálogo breve que informa las propiedades del sello/imagen detectado en el PDF y ofrece
 * convertirlo en capa editable (con parche del tono del papel debajo) o reemplazarlo.
 */
@Composable
internal fun DetectedPdfImageActionDialog(
  obj: DetectedPdfImageObject,
  onLiftToEditableLayer: () -> Unit,
  onReplaceWithGalleryImage: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp).testTag("dialog_imagen_pdf_detectada"),
    icon = {
      Icon(
        imageVector = if (obj.kind == PdfEmbeddedObjectKind.SEAL_OR_LOGO) Icons.Rounded.Verified else Icons.Rounded.Image,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = { Text(tr("${obj.kind.labelEs} detectado", "Detected ${obj.kind.labelEn}"), fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Formato: ${obj.formatLabel}", "Format: ${obj.formatLabel}"), style = MaterialTheme.typography.bodyMedium)
        val enHint =
          if (obj.safeToRescale) "High quality (${obj.pixelWidth}×${obj.pixelHeight} px) · Rescalable"
          else "Moderate res (${obj.pixelWidth}×${obj.pixelHeight} px) · Avoid > ${obj.maxSafeZoom}×"
        Text(
          text = tr(obj.rescaleHintEs, enHint),
          style = MaterialTheme.typography.bodySmall,
          color = if (obj.safeToRescale) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = tr(
            "Al editarlo se cubrirá su posición original con el tono real del papel para que puedas moverlo, girarlo 0°–359° o eliminarlo.",
            "Editing it covers its original spot with real paper tone so you can move, rotate 0°–359°, or delete it.",
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Cancelar", "Cancel")) }
        TextButton(onClick = onReplaceWithGalleryImage, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_reemplazar_imagen_pdf")) {
          Text(tr("Reemplazar", "Replace"))
        }
      }
    },
    confirmButton = {
      Button(onClick = onLiftToEditableLayer, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_editar_imagen_pdf")) {
        Text(tr("Mover / Editar", "Move / Edit"))
      }
    },
  )
}

/**
 * Selector limpio de posición al **Agregar hoja** dentro del editor sin expulsar al usuario:
 * permite elegir antes de la hoja actual, después de la hoja actual o al final del documento.
 */
@Composable
internal fun InsertBlankPagePositionDialog(
  currentPage: Int,
  totalPages: Int,
  onConfirmInsert: (position: BlankPageInsertPosition, jumpToNewPage: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var selected by remember { mutableStateOf(BlankPageInsertPosition.AFTER_CURRENT) }
  var jumpToNewPage by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 440.dp).testTag("dialog_insertar_hoja_posicion"),
    icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
    title = { Text(tr("¿Dónde agregar la nueva hoja?", "Where to add the new page?"), fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = tr(
            "Hereda el tamaño de la hoja $currentPage y guarda tu trabajo actual antes de insertarla sin sacarte del editor.",
            "Inherits page $currentPage size and saves your current work before inserting without leaving the editor.",
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InsertPositionOption(
          icon = Icons.Rounded.ArrowUpward,
          title = tr("Antes de la hoja $currentPage", "Before page $currentPage"),
          subtitle = tr("Se insertará como nueva pág. $currentPage", "Inserted as new page $currentPage"),
          selected = selected == BlankPageInsertPosition.BEFORE_CURRENT,
          onClick = { selected = BlankPageInsertPosition.BEFORE_CURRENT },
          tag = "opcion_hoja_antes",
        )
        InsertPositionOption(
          icon = Icons.Rounded.ArrowDownward,
          title = tr("Después de la hoja $currentPage", "After page $currentPage"),
          subtitle = tr("Se insertará como pág. ${currentPage + 1}", "Inserted as page ${currentPage + 1}"),
          selected = selected == BlankPageInsertPosition.AFTER_CURRENT,
          onClick = { selected = BlankPageInsertPosition.AFTER_CURRENT },
          tag = "opcion_hoja_despues",
        )
        InsertPositionOption(
          icon = Icons.AutoMirrored.Rounded.LastPage,
          title = tr("Al final del documento", "At end of document"),
          subtitle = tr("Se añadirá como pág. ${totalPages + 1}", "Added as page ${totalPages + 1}"),
          selected = selected == BlankPageInsertPosition.AT_END,
          onClick = { selected = BlankPageInsertPosition.AT_END },
          tag = "opcion_hoja_final",
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .toggleable(
                value = jumpToNewPage,
                role = Role.Checkbox,
                onValueChange = { jumpToNewPage = it },
              )
              .padding(top = 2.dp),
        ) {
          Checkbox(checked = jumpToNewPage, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp).testTag("chk_ir_a_nueva_hoja"))
          Text(tr("Ir a la nueva hoja al crearla", "Jump to new page after adding"), style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("Cancelar", "Cancel")) }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmInsert(selected, jumpToNewPage) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_confirmar_insertar_hoja"),
      ) { Text(tr("Agregar hoja", "Add page")) }
    },
  )
}

@Composable
private fun InsertPositionOption(
  icon: ImageVector,
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
  tag: String,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color =
      if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
      else MaterialTheme.colorScheme.surfaceContainerLow,
    border =
      BorderStroke(
        width = if (selected) 1.5.dp else 0.8.dp,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
      ),
    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(tag).clickable { onClick() },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
