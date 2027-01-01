package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Toc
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.nextScanStrings

/** Píldora compacta accesible (`≥ 48 dp`) para herramientas del visor PDF (Diseño, Recorte, Reflow, Voz, OCR). */
@Composable
internal fun ViewerActionPillButton(
  icon: ImageVector,
  label: String,
  description: String,
  active: Boolean,
  tag: String,
  onClick: () -> Unit,
) {
  val display = LocalNextScanDisplay.current
  val accent = MaterialTheme.colorScheme.primary
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(50))
        .clickable(role = Role.Button, onClick = onClick)
        .testTag(tag),
  ) {
    Surface(shape = RoundedCornerShape(50), color = if (active) accent else Color.White.copy(alpha = 0.14f)) {
      Row(
        modifier = Modifier.padding(horizontal = if (display.useUltraCompactChrome) 7.dp else 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = description,
          tint = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        AdaptiveSingleLineText(
          text = label,
          color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
          fontSize = 11.sp,
          minFontSize = 8.5.sp,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

/** Botón circular táctil (`48×48 dp`) para flechas de navegación del visor PDF. */
@Composable
internal fun CompactViewerOrbButton(
  icon: ImageVector,
  description: String,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .size(48.dp)
        .clip(CircleShape)
        .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
        .semantics {
          contentDescription = description
          role = Role.Button
        },
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (enabled) Color.White else Color.White.copy(alpha = 0.28f),
      modifier = Modifier.size(20.dp),
    )
  }
}

/** Menú desbordado `⋮` de la cápsula superior con Índice/Marcadores, Voz alta, Compartir, JPG e Imprimir. */
@Composable
internal fun ViewerTopOverflowMenu(
  isExternalQuickView: Boolean,
  onOpenOutlineSheet: () -> Unit,
  onToggleReadAloud: () -> Unit,
  onOpenEditor: () -> Unit,
  onShare: () -> Unit,
  onExportCurrentPageJpg: () -> Unit,
  onPrint: () -> Unit,
) {
  val s = nextScanStrings()
  var moreExpanded by remember { mutableStateOf(false) }
  Box {
    IconButton(onClick = { moreExpanded = true }, modifier = Modifier.testTag("visor_btn_mas")) {
      Icon(
        Icons.Rounded.MoreVert,
        contentDescription = s.tr("Más acciones de la página", "More page actions"),
        tint = Color.White,
        modifier = Modifier.size(19.dp),
      )
    }
    DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
      DropdownMenuItem(
        text = { Text(s.tr("Índice y marcadores", "Contents & bookmarks")) },
        leadingIcon = { Icon(Icons.Rounded.Toc, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = {
          moreExpanded = false
          onOpenOutlineSheet()
        },
        modifier = Modifier.testTag("visor_menu_indice"),
      )
      DropdownMenuItem(
        text = { Text(s.tr("Leer en voz alta", "Read aloud")) },
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = {
          moreExpanded = false
          onToggleReadAloud()
        },
        modifier = Modifier.testTag("visor_menu_tts"),
      )
      if (isExternalQuickView) {
        DropdownMenuItem(
          text = { Text(s.tr("Guardar y editar en bóveda", "Save and edit in vault")) },
          leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
          onClick = {
            moreExpanded = false
            onOpenEditor()
          },
          modifier = Modifier.testTag("visor_menu_editar_externo"),
        )
      }
      DropdownMenuItem(
        text = { Text(s.tr("Compartir PDF", "Share PDF")) },
        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = {
          moreExpanded = false
          onShare()
        },
        modifier = Modifier.testTag("visor_menu_compartir"),
      )
      DropdownMenuItem(
        text = { Text(s.tr("Guardar esta página como JPG", "Save this page as JPG")) },
        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = {
          moreExpanded = false
          onExportCurrentPageJpg()
        },
        modifier = Modifier.testTag("visor_menu_guardar_jpg"),
      )
      DropdownMenuItem(
        text = { Text(s.tr("Imprimir PDF", "Print PDF")) },
        leadingIcon = { Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = {
          moreExpanded = false
          onPrint()
        },
        modifier = Modifier.testTag("visor_menu_imprimir"),
      )
    }
  }
}

/** Construye el filtro cromático en GPU para los modos Nocturno y Sepia del visor PDF. */
fun buildReaderColorFilter(theme: PdfReaderTheme): ColorFilter? =
  when (theme) {
    PdfReaderTheme.NORMAL -> null
    PdfReaderTheme.NOCTURNO ->
      ColorFilter.colorMatrix(
        ColorMatrix(
          floatArrayOf(
            -0.88f, 0f, 0f, 0f, 240f,
            0f, -0.88f, 0f, 0f, 240f,
            0f, 0f, -0.86f, 0f, 245f,
            0f, 0f, 0f, 1f, 0f,
          ),
        ),
      )
    PdfReaderTheme.SEPIA ->
      ColorFilter.colorMatrix(
        ColorMatrix(
          floatArrayOf(
            0.94f, 0.04f, 0.0f, 0f, 6f,
            0.02f, 0.88f, 0.02f, 0f, 2f,
            0.0f, 0.04f, 0.74f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f,
          ),
        ),
      )
  }
