package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.ui.theme.nextScanGlass
import dev.chrisbanes.haze.HazeState
import java.util.Locale
import kotlin.math.roundToInt

/** Cápsula superior estilizada del Visor PDF con acceso directo a Editar, Compartir e Imprimir. */
@Composable
fun ViewerTopGlassCapsule(
  title: String,
  currentPage1Based: Int,
  totalPages: Int,
  zoom: Float,
  onResetZoom: () -> Unit,
  onOpenEditor: () -> Unit,
  onShare: () -> Unit,
  onPrint: () -> Unit,
  onDismiss: () -> Unit,
  hazeState: HazeState? = null,
) {
  val capsuleShape = RoundedCornerShape(50)
  val viewerAccent = Color(0xFF0A84FF)
  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 10.dp, vertical = 6.dp)
        .nextScanGlass(shape = capsuleShape, hazeState = hazeState, forceDark = true),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_visor")) {
        Icon(Icons.Rounded.Close, contentDescription = "Cerrar visor", tint = Color.White, modifier = Modifier.size(20.dp))
      }
      Text(
        text = title,
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = "$currentPage1Based/$totalPages",
        color = Color(0xFFCBD5E1),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 4.dp).testTag("visor_page_counter"),
      )
      Surface(
        shape = RoundedCornerShape(50),
        color = viewerAccent.copy(alpha = 0.28f),
        modifier =
          Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onResetZoom)
            .testTag("visor_zoom_pill"),
      ) {
        Text(
          text = "${String.format(Locale.US, "%.1f", zoom)}×",
          color = Color(0xFFD6EAFF),
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
      IconButton(onClick = onOpenEditor, modifier = Modifier.testTag("visor_btn_editar")) {
        Icon(Icons.Rounded.Edit, contentDescription = "Editar PDF", tint = Color.White, modifier = Modifier.size(19.dp))
      }
      IconButton(onClick = onShare) {
        Icon(Icons.Rounded.Share, contentDescription = "Compartir PDF", tint = Color.White, modifier = Modifier.size(18.dp))
      }
      IconButton(onClick = onPrint) {
        Icon(Icons.Rounded.Print, contentDescription = "Imprimir PDF", tint = Color.White, modifier = Modifier.size(18.dp))
      }
    }
  }
}

/**
 * Cápsula inferior compacta del Visor PDF con deslizador rápido de páginas (*scrubber*),
 * modos de lectura Normal/Noche/Sepia, exportación de hoja a JPG y flechas de apoyo.
 */
@Composable
fun ViewerBottomGlassCapsule(
  readerTheme: PdfReaderTheme,
  currentPage0Based: Int,
  totalPages: Int,
  onSelectTheme: (PdfReaderTheme) -> Unit,
  onJumpToPage: (Int) -> Unit,
  onExportCurrentPageJpg: () -> Unit,
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
  onExtractPageOcr: () -> Unit = {},
  hazeState: HazeState? = null,
) {
  val canGoPrev = currentPage0Based > 0
  val canGoNext = currentPage0Based < totalPages - 1
  val bottomShape = RoundedCornerShape(24.dp)
  val viewerAccent = Color(0xFF0A84FF)

  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 10.dp, vertical = 8.dp)
        .nextScanGlass(shape = bottomShape, hazeState = hazeState, forceDark = true),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
      if (totalPages > 2) {
        @Suppress("DEPRECATION")
        Slider(
          value = currentPage0Based.toFloat(),
          onValueChange = { onJumpToPage(it.roundToInt().coerceIn(0, totalPages - 1)) },
          valueRange = 0f..(totalPages - 1).toFloat(),
          colors =
            SliderDefaults.colors(
              thumbColor = viewerAccent,
              activeTrackColor = viewerAccent,
              inactiveTrackColor = Color.White.copy(alpha = 0.24f),
            ),
          modifier = Modifier.fillMaxWidth().height(28.dp),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
          PdfReaderTheme.entries.forEach { mode ->
            val active = readerTheme == mode
            val shortLabel = if (mode == PdfReaderTheme.NOCTURNO) "Noche" else mode.label
            Surface(
              shape = RoundedCornerShape(50),
              color = if (active) viewerAccent else Color.White.copy(alpha = 0.12f),
              modifier =
                Modifier
                  .clip(RoundedCornerShape(50))
                  .clickable(role = Role.RadioButton, onClick = { onSelectTheme(mode) }),
            ) {
              Text(
                text = shortLabel,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              )
            }
          }
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CompactViewerOrbButton(
            icon = Icons.AutoMirrored.Rounded.TextSnippet,
            description = "Extraer texto (OCR)",
            enabled = true,
            onClick = onExtractPageOcr,
            modifier = Modifier.testTag("visor_btn_ocr"),
          )
          CompactViewerOrbButton(
            icon = Icons.Rounded.Image,
            description = "Guardar página como JPG",
            enabled = true,
            onClick = onExportCurrentPageJpg,
            modifier = Modifier.testTag("visor_btn_jpg"),
          )
          CompactViewerOrbButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            description = "Página anterior",
            enabled = canGoPrev,
            onClick = onPrevPage,
            modifier = Modifier.testTag("visor_btn_prev"),
          )
          CompactViewerOrbButton(
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
            description = "Página siguiente",
            enabled = canGoNext,
            onClick = onNextPage,
            modifier = Modifier.testTag("visor_btn_next"),
          )
        }
      }
    }
  }
}

@Composable
private fun CompactViewerOrbButton(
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
        .size(36.dp)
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
      modifier = Modifier.size(18.dp),
    )
  }
}

/** Construye la matriz de color de lectura para los modos Normal, Nocturno y Sepia. */
fun buildReaderColorFilter(readerTheme: PdfReaderTheme): ColorFilter? =
  when (readerTheme) {
    PdfReaderTheme.NORMAL -> null
    PdfReaderTheme.NOCTURNO ->
      ColorFilter.colorMatrix(
        ColorMatrix(
          floatArrayOf(
            -1f, 0f, 0f, 0f, 245f,
            0f, -1f, 0f, 0f, 245f,
            0f, 0f, -1f, 0f, 245f,
            0f, 0f, 0f, 1f, 0f,
          ),
        ),
      )
    PdfReaderTheme.SEPIA ->
      ColorFilter.colorMatrix(
        ColorMatrix(
          floatArrayOf(
            0.96f, 0f, 0f, 0f, 10f,
            0f, 0.90f, 0f, 0f, 5f,
            0f, 0f, 0.78f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
          ),
        ),
      )
  }
