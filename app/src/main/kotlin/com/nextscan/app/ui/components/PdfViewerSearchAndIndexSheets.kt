package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Toc
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.PdfOutlineItem
import com.nextscan.app.domain.model.PdfSearchHit
import com.nextscan.app.domain.model.PdfUserBookmark
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState

/**
 * Barra flotante de búsqueda de texto dentro del PDF con contador en vivo (`1/N`), navegación
 * anterior/siguiente con objetivos `≥ 48 dp` y extracto de la coincidencia activa.
 */
@Composable
fun ViewerSearchOverlayBar(
  query: String,
  hits: List<PdfSearchHit>,
  activeHitIndex: Int,
  onQueryChange: (String) -> Unit,
  onPrevHit: () -> Unit,
  onNextHit: () -> Unit,
  onClose: () -> Unit,
  hazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val textState = rememberTextFieldState(initialText = query)
  val currentText = textState.text.toString()

  LaunchedEffect(currentText) {
    if (currentText != query) onQueryChange(currentText)
  }

  val shape = RoundedCornerShape(20.dp)
  val activeHit = hits.getOrNull(activeHitIndex)

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 4.dp)
        .nextScanGlass(
          shape = shape,
          hazeState = hazeState,
          forceDark = true,
          visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
        )
        .testTag("visor_barra_busqueda"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        Box(modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
          if (currentText.isEmpty()) {
            Text(
              text = s.tr("Buscar en este PDF…", "Search in this PDF…"),
              color = Color.White.copy(alpha = 0.6f),
              style = MaterialTheme.typography.bodyMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          BasicTextField(
            state = textState,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().testTag("visor_input_buscar"),
          )
        }
        val counterText =
          when {
            currentText.isBlank() -> ""
            hits.isEmpty() -> "0/0"
            else -> "${activeHitIndex + 1}/${hits.size}"
          }
        if (counterText.isNotEmpty()) {
          AdaptiveSingleLineText(
            text = counterText,
            color = if (hits.isEmpty()) Color(0xFFFCA5A5) else Color(0xFFFDE68A),
            fontSize = 11.5.sp,
            minFontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp).testTag("visor_contador_busqueda"),
          )
        }
        IconButton(
          onClick = onPrevHit,
          enabled = hits.isNotEmpty(),
          modifier = Modifier.testTag("visor_buscar_anterior"),
        ) {
          Icon(
            Icons.Rounded.KeyboardArrowUp,
            contentDescription = s.tr("Coincidencia anterior", "Previous match"),
            tint = if (hits.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f),
          )
        }
        IconButton(
          onClick = onNextHit,
          enabled = hits.isNotEmpty(),
          modifier = Modifier.testTag("visor_buscar_siguiente"),
        ) {
          Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = s.tr("Coincidencia siguiente", "Next match"),
            tint = if (hits.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f),
          )
        }
        IconButton(
          onClick = {
            textState.clearText()
            onClose()
          },
          modifier = Modifier.testTag("visor_cerrar_busqueda"),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = s.tr("Cerrar búsqueda", "Close search"), tint = Color.White)
        }
      }
      if (activeHit != null) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = Color(0xFFFACC15).copy(alpha = 0.18f),
          modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        ) {
          Text(
            text = s.tr("Pág. ${activeHit.page0Based + 1}: ${activeHit.snippet}", "Page ${activeHit.page0Based + 1}: ${activeHit.snippet}"),
            color = Color(0xFFFEF08A),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).testTag("visor_snippet_busqueda"),
          )
        }
      }
    }
  }
}

/**
 * Hoja modal de **Índice (Tabla de Contenidos `/Outlines`)** y **Marcadores personales** del PDF.
 * Permite saltar a cualquier capítulo o página guardada y añadir/quitar marcadores en la página actual.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerOutlineAndBookmarksSheet(
  currentPage0Based: Int,
  outlines: List<PdfOutlineItem>,
  bookmarks: List<PdfUserBookmark>,
  onJumpToPage: (Int) -> Unit,
  onSaveBookmarkAtCurrentPage: (String) -> Unit,
  onRemoveBookmarkAtPage: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedTab by remember { mutableIntStateOf(if (outlines.isNotEmpty()) 0 else 1) }
  var noteText by remember(currentPage0Based) {
    mutableStateOf(bookmarks.firstOrNull { it.page0Based == currentPage0Based }?.label.orEmpty())
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("visor_hoja_indice"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      AdaptiveSingleLineText(
        text = s.tr("Índice y marcadores", "Table of contents & bookmarks"),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Toc, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(s.tr("Índice (${outlines.size})", "Contents (${outlines.size})"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.testTag("visor_tab_indice"),
        )
        FilterChip(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(s.tr("Marcadores (${bookmarks.size})", "Bookmarks (${bookmarks.size})"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.testTag("visor_tab_marcadores"),
        )
      }

      if (selectedTab == 0) {
        if (outlines.isEmpty()) {
          Text(
            text = s.tr(
              "Este PDF no incluye tabla de contenidos integrada. Puedes crear tus propios marcadores en la pestaña Marcadores.",
              "This PDF has no embedded outline. Create personal bookmarks in the Bookmarks tab.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp),
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            items(outlines) { item ->
              val indent = (item.level.coerceIn(0, 4) * 14).dp
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                      onJumpToPage(item.page0Based)
                      onDismiss()
                    }
                    .padding(start = 8.dp + indent, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = item.title,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = if (item.level == 0) FontWeight.SemiBold else FontWeight.Normal,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                AdaptiveSingleLineText(
                  text = s.tr("Pág. ${item.page0Based + 1}", "P. ${item.page0Based + 1}"),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it.take(64) },
            singleLine = true,
            label = { Text(s.tr("Nota para pág. ${currentPage0Based + 1}", "Note for page ${currentPage0Based + 1}")) },
            modifier = Modifier.weight(1f).testTag("visor_input_nota_marcador"),
          )
          FilledTonalButton(
            onClick = { onSaveBookmarkAtCurrentPage(noteText) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("visor_btn_guardar_marcador"),
          ) {
            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            AdaptiveSingleLineText(text = s.tr("Guardar", "Save"), style = MaterialTheme.typography.labelLarge)
          }
        }
        if (bookmarks.isEmpty()) {
          Text(
            text = s.tr("Aún no guardaste marcadores en este PDF.", "No bookmarks saved for this PDF yet."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 10.dp),
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(bookmarks, key = { it.id }) { bm ->
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    .clickable {
                      onJumpToPage(bm.page0Based)
                      onDismiss()
                    }
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    .testTag("visor_marcador_${bm.page0Based}"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = bm.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = s.tr("Página ${bm.page0Based + 1}", "Page ${bm.page0Based + 1}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(
                  onClick = { onRemoveBookmarkAtPage(bm.page0Based) },
                  modifier = Modifier.testTag("visor_borrar_marcador_${bm.page0Based}"),
                ) {
                  Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = s.tr("Quitar marcador", "Remove bookmark"),
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }
        }
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
  }
}
