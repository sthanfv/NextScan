package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.domain.model.PdfReadingLayoutMode
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Cápsula superior del Visor PDF Élite: título, progreso `pág/total`, zoom, acceso directo a
 * Búsqueda, Marcador rápido, Editar / Guardar en bóveda y menú `⋮` con Índice, Voz alta,
 * Compartir, Guardar JPG e Imprimir.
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
  isExternalQuickView: Boolean = false,
  isCurrentPageBookmarked: Boolean = false,
  onToggleSearch: () -> Unit = {},
  onToggleBookmark: () -> Unit = {},
  onOpenOutlineSheet: () -> Unit = {},
  onToggleReadAloud: () -> Unit = {},
  onSaveExternalToVault: () -> Unit = {},
  hazeState: HazeState? = null,
) {
  val s = nextScanStrings()
  val display = LocalNextScanDisplay.current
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
      horizontalArrangement = Arrangement.spacedBy(if (display.useUltraCompactChrome) 0.dp else 2.dp),
    ) {
      IconButton(
        onClick = onDismiss,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_cerrar_visor"),
      ) {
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
      if (!display.useUltraCompactChrome) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(50))
              .clickable(role = Role.Button, onClick = onResetZoom)
              .testTag("visor_zoom_pill"),
        ) {
          Surface(shape = RoundedCornerShape(50), color = viewerAccent.copy(alpha = 0.28f)) {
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
      }
      IconButton(
        onClick = onToggleSearch,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_btn_buscar"),
      ) {
        Icon(Icons.Rounded.Search, contentDescription = s.tr("Buscar en el PDF", "Search in PDF"), tint = Color.White, modifier = Modifier.size(19.dp))
      }
      IconButton(
        onClick = onToggleBookmark,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_btn_marcador"),
      ) {
        Icon(
          imageVector = if (isCurrentPageBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
          contentDescription =
            if (isCurrentPageBookmarked) s.tr("Quitar marcador", "Remove bookmark")
            else s.tr("Marcar esta página", "Bookmark this page"),
          tint = if (isCurrentPageBookmarked) Color(0xFFFACC15) else Color.White,
          modifier = Modifier.size(19.dp),
        )
      }
      if (isExternalQuickView) {
        IconButton(
          onClick = onSaveExternalToVault,
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_btn_guardar_boveda"),
        ) {
          Icon(
            Icons.Rounded.LibraryAdd,
            contentDescription = s.tr("Guardar en bóveda", "Save to vault"),
            tint = Color(0xFF93C5FD),
            modifier = Modifier.size(19.dp),
          )
        }
      } else {
        IconButton(
          onClick = onOpenEditor,
          modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_btn_editar"),
        ) {
          Icon(Icons.Rounded.Edit, contentDescription = s.tr("Editar PDF", "Edit PDF"), tint = Color.White, modifier = Modifier.size(19.dp))
        }
      }
      ViewerTopOverflowMenu(
        isExternalQuickView = isExternalQuickView,
        onOpenOutlineSheet = onOpenOutlineSheet,
        onToggleReadAloud = onToggleReadAloud,
        onOpenEditor = onOpenEditor,
        onShare = onShare,
        onExportCurrentPageJpg = onExportCurrentPageJpg,
        onPrint = onPrint,
      )
    }
  }
}

/**
 * Cápsula inferior del Visor PDF Élite: deslizador rápido, modos de lectura (*Normal / Noche / Sepia*),
 * selector de disposición (*Página / Continuo / 2 págs*), recorte inteligente de márgenes, modo
 * Texto/Reflow, Voz alta, OCR y flechas de navegación (`≥ 48 dp` garantizado en cualquier pantalla).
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
  layoutMode: PdfReadingLayoutMode = PdfReadingLayoutMode.SINGLE_PAGE,
  onCycleLayoutMode: () -> Unit = {},
  autoCropMargins: Boolean = false,
  onToggleAutoCrop: () -> Unit = {},
  onOpenReflowMode: () -> Unit = {},
  isReadAloudActive: Boolean = false,
  onToggleReadAloud: () -> Unit = {},
  hazeState: HazeState? = null,
) {
  val s = nextScanStrings()
  val canGoPrev = currentPage0Based > 0
  val canGoNext = currentPage0Based < totalPages - 1
  val bottomShape = RoundedCornerShape(24.dp)
  val viewerAccent = MaterialTheme.colorScheme.primary

  val (layoutIcon, layoutLabel) =
    when (layoutMode) {
      PdfReadingLayoutMode.SINGLE_PAGE -> Icons.Rounded.ViewCarousel to s.tr("Página", "Page")
      PdfReadingLayoutMode.CONTINUOUS_VERTICAL -> Icons.Rounded.ViewAgenda to s.tr("Continuo", "Scroll")
      PdfReadingLayoutMode.TWO_PAGE_SPREAD -> Icons.AutoMirrored.Rounded.MenuBook to s.tr("2 págs", "2-page")
    }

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
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ViewerActionPillButton(
            icon = layoutIcon,
            label = layoutLabel,
            description = s.tr("Cambiar vista de lectura", "Switch reading layout"),
            active = layoutMode != PdfReadingLayoutMode.SINGLE_PAGE,
            tag = "visor_btn_disposicion",
            onClick = onCycleLayoutMode,
          )
          ViewerActionPillButton(
            icon = Icons.Rounded.Crop,
            label = s.tr("Márgenes", "Margins"),
            description = s.tr("Recortar márgenes blancos", "Smart margin crop"),
            active = autoCropMargins,
            tag = "visor_btn_recorte",
            onClick = onToggleAutoCrop,
          )
          ViewerActionPillButton(
            icon = Icons.AutoMirrored.Rounded.Subject,
            label = s.tr("Texto", "Reflow"),
            description = s.tr("Modo lectura cómoda", "Reflow text mode"),
            active = false,
            tag = "visor_btn_reflow",
            onClick = onOpenReflowMode,
          )
          ViewerActionPillButton(
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            label = s.tr("Voz", "Listen"),
            description = s.tr("Leer página en voz alta", "Read page aloud"),
            active = isReadAloudActive,
            tag = "visor_btn_tts",
            onClick = onToggleReadAloud,
          )
          ViewerActionPillButton(
            icon = Icons.AutoMirrored.Rounded.TextSnippet,
            label = "OCR",
            description = s.tr("Extraer texto OCR", "Extract OCR text"),
            active = false,
            tag = "visor_btn_ocr",
            onClick = onExtractPageOcr,
          )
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
                  .clickable(role = Role.RadioButton, onClick = { onSelectTheme(mode) })
                  .testTag("visor_tema_${mode.name.lowercase()}"),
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

        Row(verticalAlignment = Alignment.CenterVertically) {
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
