package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier
import com.nextscan.app.ui.theme.tr

/**
 * Tira viva de miniaturas del **Modo Lote** sobre el visor de cámara:
 * muestra en tiempo real cada hoja escaneada (`#1`, `#2`…), espacios animados para fotos aún en
 * cola de procesamiento óptico y un acceso directo **«Revisar / PDF»** para empaquetar todo en 1 toque.
 */
@Composable
internal fun ScannerLiveBatchFilmstrip(
  scannedPages: List<ScannedPageItem>,
  pendingCaptures: Int,
  thumbnailLoader: PdfThumbnailLoader,
  onInspectPage: (String) -> Unit,
  onOpenBatchReview: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val motionTier = rememberMotionPerformanceTier()
  val isVisible = scannedPages.isNotEmpty() || pendingCaptures > 0
  val listState = rememberLazyListState()
  LaunchedEffect(scannedPages.size, pendingCaptures) {
    if (isVisible) {
      val target = (scannedPages.size + pendingCaptures - 1).coerceAtLeast(0)
      listState.animateScrollToItem(target)
    }
  }

  AnimatedVisibility(
    visible = isVisible,
    enter = NextScanMotion.sharedAxisYEnter(fromBottom = true, performanceTier = motionTier),
    exit = NextScanMotion.sharedAxisYExit(toTop = false, performanceTier = motionTier),
    modifier = modifier.fillMaxWidth(),
  ) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    LazyRow(
      state = listState,
      modifier = Modifier.weight(1f).testTag("tira_lote_vivo"),
      contentPadding = PaddingValues(horizontal = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      itemsIndexed(scannedPages, key = { _, p -> p.id }) { idx, page ->
        FilmstripMiniTile(
          pageNumber = idx + 1,
          page = page,
          thumbnailLoader = thumbnailLoader,
          onClick = { onInspectPage(page.id) },
        )
      }
      items(pendingCaptures) { slot ->
        Box(
          modifier =
            Modifier
              .size(width = 48.dp, height = 58.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f))
              .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
              .testTag("tile_lote_cola_$slot"),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }

    if (scannedPages.isNotEmpty()) {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primary)
            .clickable(enabled = pendingCaptures == 0, role = Role.Button, onClick = onOpenBatchReview)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("btn_lote_listo_pdf"),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
          Text(
            text = "PDF (${scannedPages.size})",
            color = MaterialTheme.colorScheme.onPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
  }
}

@Composable
private fun FilmstripMiniTile(
  pageNumber: Int,
  page: ScannedPageItem,
  thumbnailLoader: PdfThumbnailLoader,
  onClick: () -> Unit,
) {
  val thumb by produceState<Bitmap?>(initialValue = null, page.processedJpegPath) {
    value = thumbnailLoader.loadSampledImage(page.processedJpegPath, sampleSize = 6)
  }
  val tileDesc = tr("Inspeccionar página $pageNumber del lote", "Inspect batch page $pageNumber")
  Box(
    modifier =
      Modifier
        .size(width = 48.dp, height = 58.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(Color.White)
        .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
        .semantics { contentDescription = tileDesc }
        .clickable(onClickLabel = tileDesc, role = Role.Button, onClick = onClick)
        .testTag("filmstrip_page_$pageNumber"),
    contentAlignment = Alignment.Center,
  ) {
    val bmp = thumb
    if (bmp != null) {
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = tr("Página $pageNumber del lote", "Batch page $pageNumber"),
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
    }
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
      modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).size(18.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Text("$pageNumber", color = MaterialTheme.colorScheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
      }
    }
  }
}
