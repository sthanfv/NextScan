package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.ui.theme.liquidGlassBorder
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
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = Color(0xE01A1A1F),
    border = liquidGlassBorder(selected = false),
    shadowElevation = 6.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 10.dp, vertical = 6.dp),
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
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
        modifier =
          Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onResetZoom)
            .testTag("visor_zoom_pill"),
      ) {
        Text(
          text = "${String.format(Locale.US, "%.1f", zoom)}×",
          color = Color(0xFFA8D1FF),
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
      IconButton(onClick = onOpenEditor, modifier = Modifier.testTag("visor_btn_editar")) {
        Icon(Icons.Rounded.EditNote, contentDescription = "Editar PDF", tint = Color.White, modifier = Modifier.size(19.dp))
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
) {
  val canGoPrev = currentPage0Based > 0
  val canGoNext = currentPage0Based < totalPages - 1

  Surface(
    shape = RoundedCornerShape(24.dp),
    color = Color(0xE01A1A1F),
    border = liquidGlassBorder(selected = false),
    shadowElevation = 6.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 10.dp, vertical = 8.dp),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
      if (totalPages > 2) {
        @Suppress("DEPRECATION")
        Slider(
          value = currentPage0Based.toFloat(),
          onValueChange = { onJumpToPage(it.roundToInt().coerceIn(0, totalPages - 1)) },
          valueRange = 0f..(totalPages - 1).toFloat(),
          modifier = Modifier.fillMaxWidth().height(28.dp),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
          PdfReaderTheme.entries.forEach { mode ->
            val active = readerTheme == mode
            val shortLabel = if (mode == PdfReaderTheme.NOCTURNO) "Noche" else mode.label
            Surface(
              shape = RoundedCornerShape(50),
              color = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.10f),
              modifier =
                Modifier
                  .clip(RoundedCornerShape(50))
                  .clickable(role = Role.RadioButton, onClick = { onSelectTheme(mode) }),
            ) {
              Text(
                text = shortLabel,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
              )
            }
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onExtractPageOcr, modifier = Modifier.testTag("visor_btn_ocr")) {
            Icon(Icons.AutoMirrored.Rounded.TextSnippet, contentDescription = "Extraer texto (OCR)", tint = Color.White, modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onExportCurrentPageJpg) {
            Icon(Icons.Rounded.Image, contentDescription = "Guardar página como JPG", tint = Color.White, modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onPrevPage, enabled = canGoPrev, modifier = Modifier.testTag("visor_btn_prev")) {
            Icon(
              Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Página anterior",
              tint = if (canGoPrev) Color.White else Color.White.copy(alpha = 0.30f),
              modifier = Modifier.size(19.dp),
            )
          }
          IconButton(onClick = onNextPage, enabled = canGoNext, modifier = Modifier.testTag("visor_btn_next")) {
            Icon(
              Icons.AutoMirrored.Rounded.ArrowForward,
              contentDescription = "Página siguiente",
              tint = if (canGoNext) Color.White else Color.White.copy(alpha = 0.30f),
              modifier = Modifier.size(19.dp),
            )
          }
        }
      }
    }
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
