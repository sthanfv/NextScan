package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Menú contextual avanzado de acciones rápidas sobre una hoja escaneada:
 * ofrece exportación y compartición **segura** (eliminación real de metadatos EXIF y copia temporal
 * aislada) además de edición rápida con objetivos táctiles `≥ 48 dp` y estética **Liquid Glass**.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannedPageQuickActionsSheet(
  pageNumber1Based: Int,
  actionInFlight: Boolean,
  onDismiss: () -> Unit,
  onShareSafePdf: () -> Unit,
  onShareCleanImage: () -> Unit,
  onExportGalleryJpg: () -> Unit,
  onExportGalleryPng: () -> Unit,
  onPrintPage: () -> Unit,
  onRotate90: () -> Unit,
  onOpenCrop: () -> Unit,
  onRetakePage: () -> Unit,
) {
  val s = nextScanStrings()
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    modifier = Modifier.testTag("sheet_acciones_rapidas_hoja"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = s.tr("Acciones rápidas · Página $pageNumber1Based", "Quick actions · Page $pageNumber1Based"),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )

      // Insignia de privacidad en cristal líquido explicando el tratamiento seguro local.
      NextScanGlassSurface(
        shape = RoundedCornerShape(14.dp),
        visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
        modifier = Modifier.fillMaxWidth().testTag("badge_privacidad_hoja"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            Icons.Rounded.VerifiedUser,
            contentDescription = null,
            tint = Color(0xFF10B981),
            modifier = Modifier.size(18.dp),
          )
          Text(
            text =
              s.tr(
                "Metadatos EXIF/GPS eliminados · copia temporal aislada",
                "EXIF/GPS metadata stripped · isolated temp copy",
              ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Text(
        text = s.tr("Exportar y compartir seguro", "Secure export & share"),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      QuickActionRow(
        icon = Icons.Rounded.PictureAsPdf,
        title = s.tr("Compartir como PDF seguro", "Share as secure PDF"),
        subtitle = s.tr("PDF validado de 1 página listo para enviar", "Validated 1-page PDF ready to send"),
        tint = MaterialTheme.colorScheme.primary,
        enabled = !actionInFlight,
        testTag = "btn_quick_share_pdf",
        onClick = onShareSafePdf,
      )
      QuickActionRow(
        icon = Icons.Rounded.Share,
        title = s.tr("Compartir imagen limpia (sin EXIF)", "Share clean image (no EXIF)"),
        subtitle = s.tr("Sin ubicación GPS ni datos de cámara", "No GPS location or camera metadata"),
        tint = MaterialTheme.colorScheme.secondary,
        enabled = !actionInFlight,
        testTag = "btn_quick_share_image",
        onClick = onShareCleanImage,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        QuickCompactChip(
          icon = Icons.Rounded.Image,
          label = s.tr("JPG limpio", "Clean JPG"),
          enabled = !actionInFlight,
          testTag = "btn_quick_export_jpg",
          onClick = onExportGalleryJpg,
          modifier = Modifier.weight(1f),
        )
        QuickCompactChip(
          icon = Icons.Rounded.HighQuality,
          label = s.tr("PNG nítido", "Crisp PNG"),
          enabled = !actionInFlight,
          testTag = "btn_quick_export_png",
          onClick = onExportGalleryPng,
          modifier = Modifier.weight(1f),
        )
        QuickCompactChip(
          icon = Icons.Rounded.Print,
          label = s.tr("Imprimir", "Print"),
          enabled = !actionInFlight,
          testTag = "btn_quick_print_page",
          onClick = onPrintPage,
          modifier = Modifier.weight(1f),
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

      Text(
        text = s.tr("Ajustar hoja", "Adjust page"),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        QuickCompactChip(
          icon = Icons.AutoMirrored.Rounded.RotateRight,
          label = s.tr("Rotar 90°", "Rotate 90°"),
          enabled = !actionInFlight,
          testTag = "btn_quick_rotate_90",
          onClick = onRotate90,
          modifier = Modifier.weight(1f),
        )
        QuickCompactChip(
          icon = Icons.Rounded.Crop,
          label = s.tr("Recortar", "Crop"),
          enabled = !actionInFlight,
          testTag = "btn_quick_crop",
          onClick = onOpenCrop,
          modifier = Modifier.weight(1f),
        )
        QuickCompactChip(
          icon = Icons.Rounded.CameraAlt,
          label = s.tr("Retomar", "Retake"),
          enabled = !actionInFlight,
          testTag = "btn_quick_retake",
          onClick = onRetakePage,
          modifier = Modifier.weight(1f),
        )
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}

@Composable
private fun QuickActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  tint: Color,
  enabled: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(14.dp)
  Surface(
    onClick = { if (enabled) onClick() },
    enabled = enabled,
    shape = shape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.78f else 0.45f),
    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, contentDescription = null, tint = if (enabled) tint else tint.copy(alpha = 0.4f), modifier = Modifier.size(22.dp))
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun QuickCompactChip(
  icon: ImageVector,
  label: String,
  enabled: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(14.dp)
  Surface(
    onClick = { if (enabled) onClick() },
    enabled = enabled,
    shape = shape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.78f else 0.45f),
    modifier = modifier.heightIn(min = 52.dp).testTag(testTag),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
      Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
