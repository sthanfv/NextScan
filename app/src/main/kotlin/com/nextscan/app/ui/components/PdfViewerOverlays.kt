package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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

/** Cápsula superior Liquid Glass del Visor PDF con cerrar, título, contador y pill de zoom. */
@Composable
fun ViewerTopGlassCapsule(
  title: String,
  currentPage1Based: Int,
  totalPages: Int,
  zoom: Float,
  onResetZoom: () -> Unit,
  onDismiss: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = Color(0xCC0D1526),
    border = liquidGlassBorder(selected = false),
    shadowElevation = 8.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 12.dp, vertical = 10.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_visor")) {
        Icon(Icons.Rounded.Close, contentDescription = "Cerrar visor", tint = Color.White)
      }
      Text(
        text = title,
        color = Color.White,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = "$currentPage1Based/$totalPages",
        color = Color(0xFFCBD5E1),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag("visor_page_counter"),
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
          color = Color(0xFF93C5FD),
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
      }
    }
  }
}

/** Cápsula inferior Liquid Glass del Visor PDF con modos Normal/Noche/Sepia y flechas rápidas. */
@Composable
fun ViewerBottomGlassCapsule(
  readerTheme: PdfReaderTheme,
  canGoPrev: Boolean,
  canGoNext: Boolean,
  onSelectTheme: (PdfReaderTheme) -> Unit,
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = Color(0xCC0D1526),
    border = liquidGlassBorder(selected = false),
    shadowElevation = 8.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 12.dp, vertical = 12.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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
              color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
              fontSize = 12.sp,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onPrevPage,
          enabled = canGoPrev,
          modifier = Modifier.testTag("visor_btn_prev"),
        ) {
          Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Página anterior",
            tint = if (canGoPrev) Color.White else Color.White.copy(alpha = 0.30f),
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onNextPage,
          enabled = canGoNext,
          modifier = Modifier.testTag("visor_btn_next"),
        ) {
          Icon(
            Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = "Página siguiente",
            tint = if (canGoNext) Color.White else Color.White.copy(alpha = 0.30f),
            modifier = Modifier.size(20.dp),
          )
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
