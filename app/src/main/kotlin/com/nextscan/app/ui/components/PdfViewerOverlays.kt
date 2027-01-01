package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Cápsula superior del Visor PDF con acceso directo a Editar, Compartir y menú explícito `⋮`
 * («Guardar esta página como JPG» e «Imprimir PDF»), eliminando iconos ambiguos.
 */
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
  onExportCurrentPageJpg: () -> Unit = {},
  hazeState: HazeState? = null,
) {
  val s = nextScanStrings()
  var moreExpanded by remember { mutableStateOf(false) }
  val capsuleShape = RoundedCornerShape(50)
  val viewerAccent = MaterialTheme.colorScheme.primary
  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 10.dp, vertical = 6.dp)
        .nextScanGlass(
          shape = capsuleShape,
          hazeState = hazeState,
          forceDark = true,
          visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
        ),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cerrar_visor")) {
        Icon(Icons.Rounded.Close, contentDescription = s.tr("Cerrar visor", "Close viewer"), tint = Color.White, modifier = Modifier.size(20.dp))
      }
      AdaptiveSingleLineText(
        text = title,
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.weight(1f),
      )
      AdaptiveSingleLineText(
        text = "$currentPage1Based/$totalPages",
        color = Color(0xFFCBD5E1),
        fontSize = 11.sp,
        minFontSize = 8.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 3.dp).testTag("visor_page_counter"),
      )
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onResetZoom)
            .testTag("visor_zoom_pill"),
      ) {
        Surface(
          shape = RoundedCornerShape(50),
          color = viewerAccent.copy(alpha = 0.28f),
        ) {
          AdaptiveSingleLineText(
            text = "${String.format(Locale.US, "%.1f", zoom)}×",
            color = Color.White,
            fontSize = 11.sp,
            minFontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
          )
        }
      }
      IconButton(onClick = onOpenEditor, modifier = Modifier.testTag("visor_btn_editar")) {
        Icon(Icons.Rounded.Edit, contentDescription = s.tr("Editar PDF", "Edit PDF"), tint = Color.White, modifier = Modifier.size(19.dp))
      }
      IconButton(onClick = onShare) {
        Icon(Icons.Rounded.Share, contentDescription = s.tr("Compartir PDF", "Share PDF"), tint = Color.White, modifier = Modifier.size(18.dp))
      }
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
  }
}

/**
 * Cápsula inferior limpia del Visor PDF: modos de lectura (*Normal / Noche / Sepia*), botón
 * explícito «OCR» con etiqueta clara y flechas de navegación (sin iconos mudos ambiguos).
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ViewerBottomGlassCapsule(
  readerTheme: PdfReaderTheme,
  currentPage0Based: Int,
  totalPages: Int,
  onSelectTheme: (PdfReaderTheme) -> Unit,
  onJumpToPage: (Int) -> Unit,
  onExportCurrentPageJpg: () -> Unit = {},
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
  onExtractPageOcr: () -> Unit = {},
  hazeState: HazeState? = null,
) {
  val s = nextScanStrings()
  val canGoPrev = currentPage0Based > 0
  val canGoNext = currentPage0Based < totalPages - 1
  val bottomShape = RoundedCornerShape(24.dp)
  val viewerAccent = MaterialTheme.colorScheme.primary

  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 10.dp, vertical = 8.dp)
        .nextScanGlass(
          shape = bottomShape,
          hazeState = hazeState,
          forceDark = true,
          visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
        ),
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
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PdfReaderTheme.entries.forEach { mode ->
            val active = readerTheme == mode
            val shortLabel =
              when (mode) {
                PdfReaderTheme.NORMAL -> s.tr("Normal", "Normal")
                PdfReaderTheme.NOCTURNO -> s.tr("Noche", "Night")
                PdfReaderTheme.SEPIA -> s.tr("Sepia", "Sepia")
              }
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .heightIn(min = 48.dp)
                  .clip(RoundedCornerShape(50))
                  .clickable(role = Role.RadioButton, onClick = { onSelectTheme(mode) }),
            ) {
              Surface(
                shape = RoundedCornerShape(50),
                color = if (active) viewerAccent else Color.White.copy(alpha = 0.12f),
              ) {
                AdaptiveSingleLineText(
                  text = shortLabel,
                  color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
                  fontSize = 11.sp,
                  minFontSize = 8.5.sp,
                  fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
              }
            }
          }
        }

        val display = LocalNextScanDisplay.current
        Row(
          horizontalArrangement = Arrangement.spacedBy(display.controlSpacing.coerceAtMost(4.dp)),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClick = onExtractPageOcr)
                .testTag("visor_btn_ocr"),
          ) {
            Surface(
              shape = RoundedCornerShape(50),
              color = Color.White.copy(alpha = 0.14f),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = if (display.useUltraCompactChrome) 7.dp else 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.TextSnippet,
                  contentDescription = s.tr("Extraer texto OCR", "Extract OCR text"),
                  tint = Color.White,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                AdaptiveSingleLineText(text = "OCR", color = Color.White, fontSize = 11.sp, minFontSize = 8.5.sp, fontWeight = FontWeight.SemiBold)
              }
            }
          }
          CompactViewerOrbButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            description = s.tr("Página anterior", "Previous page"),
            enabled = canGoPrev,
            onClick = onPrevPage,
            modifier = Modifier.testTag("visor_btn_prev"),
          )
          CompactViewerOrbButton(
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
            description = s.tr("Página siguiente", "Next page"),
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
