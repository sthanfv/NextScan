package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import com.nextscan.app.ui.theme.LocalGlassEffectsEnabled
import com.nextscan.app.ui.theme.LocalIsDarkTheme
import com.nextscan.app.ui.theme.NextScanGlassCard
import com.nextscan.app.ui.theme.liquidGlassBorder

/**
 * Cabecera compacta Liquid Glass del Editor PDF: nombre + botón cápsula Guardar y fila de 4 chips
 * cortos (Rango, Añadir, Firmar y Limpiar) con íconos temáticos Rounded.
 */
@Composable
fun EditorCompactHeader(
  document: PdfDocumentEntry,
  activePageCount: Int,
  isBusy: Boolean,
  onSaveEdited: () -> Unit,
  onOpenRange: () -> Unit,
  onOpenAppend: () -> Unit,
  onOpenSignature: () -> Unit,
  onStripMetadata: () -> Unit,
) {
  NextScanGlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = document.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "$activePageCount págs • Toca una hoja para HD",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Button(
          onClick = onSaveEdited,
          enabled = !isBusy && activePageCount > 0,
          shape = RoundedCornerShape(50),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
          modifier = Modifier.testTag("btn_guardar_edicion"),
        ) {
          Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Guardar", maxLines = 1)
        }
      }

      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          EditorGlassToolChip(
            label = "Rango",
            icon = Icons.Rounded.ContentCut,
            enabled = !isBusy && document.pageCount >= 1,
            testTag = "btn_extraer_rango",
            onClick = onOpenRange,
          )
        }
        item {
          EditorGlassToolChip(
            label = "Añadir",
            icon = Icons.AutoMirrored.Rounded.NoteAdd,
            enabled = !isBusy,
            testTag = "btn_anadir_paginas",
            onClick = onOpenAppend,
          )
        }
        item {
          EditorGlassToolChip(
            label = "Firmar",
            icon = Icons.Rounded.Draw,
            enabled = !isBusy,
            testTag = "btn_firmar_pdf",
            onClick = onOpenSignature,
          )
        }
        item {
          EditorGlassToolChip(
            label = "Limpiar",
            icon = Icons.Rounded.PrivacyTip,
            enabled = !isBusy,
            testTag = "btn_limpiar_metadatos",
            onClick = onStripMetadata,
          )
        }
      }
    }
  }
}

@Composable
private fun EditorGlassToolChip(
  label: String,
  icon: ImageVector,
  enabled: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val glass = LocalGlassEffectsEnabled.current
  val bg =
    when {
      glass && isDark -> Color.White.copy(alpha = 0.11f)
      glass && !isDark -> Color.White.copy(alpha = 0.78f)
      else -> MaterialTheme.colorScheme.surfaceVariant
    }
  Surface(
    shape = RoundedCornerShape(50),
    color = if (enabled) bg else bg.copy(alpha = 0.45f),
    border = liquidGlassBorder(selected = false),
    modifier =
      Modifier
        .clip(RoundedCornerShape(50))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
      )
    }
  }
}

/**
 * Tarjeta compacta de hoja PDF para la cuadrícula de 2 columnas: miniatura real `ARGB_8888`,
 * badges flotantes de posición/rotación y micro-barra directa de 5 acciones.
 */
@Composable
fun CompactEditablePageCard(
  document: PdfDocumentEntry,
  index: Int,
  total: Int,
  page: EditablePdfPage,
  thumbnailLoader: PdfThumbnailLoader,
  onOpenPage: () -> Unit,
  onMovePage: (Int) -> Unit,
  onRotatePage: () -> Unit,
  onDuplicatePage: () -> Unit,
  onRemovePage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val thumb by produceState<Bitmap?>(initialValue = null, document.filePath, document.updatedAtMs, page.sourcePage1Based) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page.sourcePage1Based - 1, document.updatedAtMs)
  }
  val badgeLabel =
    if (page.sourcePage1Based != index + 1) "#${index + 1} (p.${page.sourcePage1Based})" else "#${index + 1}"

  NextScanGlassCard(
    shape = RoundedCornerShape(18.dp),
    modifier = modifier.fillMaxWidth().testTag("editor_page_${page.uid}"),
  ) {
    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(0.75f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .clickable(onClick = onOpenPage)
            .testTag("editor_page_thumb_${page.uid}"),
        contentAlignment = Alignment.Center,
      ) {
        val bmp = thumb
        if (bmp != null) {
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Miniatura página ${page.sourcePage1Based}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = page.extraRotationDeg.toFloat() },
          )
        } else {
          Icon(
            Icons.Rounded.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
            modifier = Modifier.size(34.dp),
          )
        }

        Surface(
          shape = RoundedCornerShape(8.dp),
          color = Color(0xBD090E1A),
          modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
        ) {
          Text(
            text = badgeLabel,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }

        if (page.extraRotationDeg != 0) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
          ) {
            Text(
              text = "${page.extraRotationDeg}°",
              color = MaterialTheme.colorScheme.onPrimary,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().height(34.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CompactPageAction(
          icon = Icons.Rounded.ArrowUpward,
          contentDescription = "Subir página",
          enabled = index > 0,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_up_$index",
          onClick = { onMovePage(-1) },
          modifier = Modifier.weight(1f),
        )
        CompactPageAction(
          icon = Icons.Rounded.ArrowDownward,
          contentDescription = "Bajar página",
          enabled = index < total - 1,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_down_$index",
          onClick = { onMovePage(1) },
          modifier = Modifier.weight(1f),
        )
        CompactPageAction(
          icon = Icons.AutoMirrored.Rounded.RotateRight,
          contentDescription = "Rotar 90 grados",
          enabled = true,
          tint = MaterialTheme.colorScheme.primary,
          testTag = "btn_editor_rotate_$index",
          onClick = onRotatePage,
          modifier = Modifier.weight(1f),
        )
        CompactPageAction(
          icon = Icons.Rounded.ContentCopy,
          contentDescription = "Duplicar página",
          enabled = true,
          tint = MaterialTheme.colorScheme.onSurface,
          testTag = "btn_editor_dup_$index",
          onClick = onDuplicatePage,
          modifier = Modifier.weight(1f),
        )
        CompactPageAction(
          icon = Icons.Rounded.DeleteOutline,
          contentDescription = "Eliminar página",
          enabled = total > 1,
          tint = MaterialTheme.colorScheme.error,
          testTag = "btn_editor_del_$index",
          onClick = onRemovePage,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun CompactPageAction(
  icon: ImageVector,
  contentDescription: String,
  enabled: Boolean,
  tint: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .fillMaxHeight()
        .clip(RoundedCornerShape(8.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = if (enabled) tint else tint.copy(alpha = 0.28f),
      modifier = Modifier.size(18.dp),
    )
  }
}
