package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.ScanFilterMode

/** Barra superior flotante sobre la cámara: volver, modos Auto/Libro, consejo óptico y linterna. */
@Composable
fun ScannerTopFloatingBar(
  opticalAdvice: String,
  torchEnabled: Boolean,
  onBack: () -> Unit,
  onToggleTorch: () -> Unit,
  bookModeEnabled: Boolean = false,
  autoCaptureEnabled: Boolean = false,
  onToggleBookMode: () -> Unit = {},
  onToggleAutoCapture: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent)))
        .statusBarsPadding()
        .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Surface(shape = CircleShape, color = Color(0x88141418)) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("btn_volver_documentos")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver a Documentos", tint = Color.White)
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ScannerModePill(
          label = "Auto",
          active = autoCaptureEnabled,
          activeColor = Color(0xFF059669),
          icon = Icons.Rounded.AutoAwesome,
          testTag = "chip_autocaptura",
          onClick = onToggleAutoCapture,
        )
        ScannerModePill(
          label = "Libro (2 págs)",
          active = bookModeEnabled,
          activeColor = MaterialTheme.colorScheme.primary,
          icon = Icons.AutoMirrored.Rounded.MenuBook,
          testTag = "chip_modo_libro",
          onClick = onToggleBookMode,
        )
      }
      Surface(shape = CircleShape, color = Color(0x88141418)) {
        IconButton(onClick = onToggleTorch) {
          Icon(
            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
            contentDescription = "Linterna",
            tint = if (torchEnabled) Color(0xFFFACC15) else Color.White,
          )
        }
      }
    }

    if (opticalAdvice.isNotBlank()) {
      Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xB81C1C21),
        modifier = Modifier.padding(horizontal = 8.dp),
      ) {
        Text(
          text = opticalAdvice,
          color = Color.White,
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
      }
    }
  }
}

@Composable
private fun ScannerModePill(
  label: String,
  active: Boolean,
  activeColor: Color,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = if (active) activeColor else Color(0x88141418),
    border = if (active) null else BorderStroke(0.7.dp, Color.White.copy(alpha = 0.25f)),
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(50))
        .clickable(role = Role.Checkbox, onClick = onClick)
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
      Text(
        text = label,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
      )
    }
  }
}

/** Panel inferior flotante del escáner: tira de filtros, Galería, obturador y miniatura del lote. */
@Composable
fun ScannerBottomControlBar(
  activeFilter: ScanFilterMode,
  scannedCount: Int,
  lastThumb: Bitmap?,
  hasCameraPermission: Boolean,
  isBusy: Boolean,
  isWideLayout: Boolean,
  onSelectFilter: (ScanFilterMode) -> Unit,
  onImportFromGallery: () -> Unit,
  onCaptureClick: () -> Unit,
  onOpenBatchReview: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000), Color(0xF2000000))))
        .navigationBarsPadding()
        .padding(top = 20.dp, bottom = if (isWideLayout) 16.dp else 18.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(ScanFilterMode.entries.size) { i ->
        val mode = ScanFilterMode.entries[i]
        val selected = activeFilter == mode
        Surface(
          shape = RoundedCornerShape(50),
          color = if (selected) MaterialTheme.colorScheme.primary else Color(0x881C1C21),
          border = if (selected) null else BorderStroke(0.7.dp, Color.White.copy(alpha = 0.20f)),
          modifier =
            Modifier
              .clip(RoundedCornerShape(50))
              .clickable(role = Role.RadioButton) { onSelectFilter(mode) },
        ) {
          Text(
            text = mode.label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Surface(
        shape = CircleShape,
        color = Color(0x991C1C21),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
        modifier = Modifier.size(52.dp),
      ) {
        IconButton(onClick = onImportFromGallery, enabled = !isBusy, modifier = Modifier.testTag("btn_galeria_escaner")) {
          Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Importar de galería", tint = Color.White)
        }
      }

      Box(
        modifier =
          Modifier
            .size(76.dp)
            .clip(CircleShape)
            .border(3.dp, Color.White, CircleShape)
            .padding(6.dp)
            .clip(CircleShape)
            .background(if (isBusy || !hasCameraPermission) Color.White.copy(alpha = 0.45f) else Color.White)
            .clickable(enabled = !isBusy && hasCameraPermission, role = Role.Button, onClick = onCaptureClick)
            .testTag("btn_capturar_camara"),
      )

      if (scannedCount == 0) {
        Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
          Text("0", color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
      } else {
        BatchReviewThumbButton(
          scannedCount = scannedCount,
          lastThumb = lastThumb,
          onClick = onOpenBatchReview,
        )
      }
    }
  }
}

@Composable
private fun BatchReviewThumbButton(
  scannedCount: Int,
  lastThumb: Bitmap?,
  onClick: () -> Unit,
) {
  Box(
    modifier =
      Modifier
        .size(54.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(Color.White)
        .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .testTag("btn_revisar_lote"),
    contentAlignment = Alignment.Center,
  ) {
    lastThumb?.let { bmp ->
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "Revisar lote de $scannedCount páginas",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Text("$scannedCount", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
      }
    }
    Surface(
      shape = RoundedCornerShape(topStart = 6.dp),
      color = Color(0xCC0A84FF),
      modifier = Modifier.align(Alignment.BottomEnd),
    ) {
      Icon(Icons.Rounded.Check, contentDescription = "Guardar lote", tint = Color.White, modifier = Modifier.size(16.dp))
    }
  }
}
