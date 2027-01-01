package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.PdfInternalLinkHotspot
import com.nextscan.app.domain.model.PdfReadingLayoutMode
import com.nextscan.app.ui.theme.nextScanStrings
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Superficie de lectura del Visor PDF Élite con 3 modos nativos fluidos:
 * 1. [PdfReadingLayoutMode.SINGLE_PAGE]: página a página (`HorizontalPager`).
 * 2. [PdfReadingLayoutMode.CONTINUOUS_VERTICAL]: desplazamiento vertical continuo (`LazyColumn`).
 * 3. [PdfReadingLayoutMode.TWO_PAGE_SPREAD]: vista libro de 2 páginas lado a lado.
 * Incluye zonas interactivas para enlaces internos/externos `/Annot /Link` sanitizados.
 */
@Composable
fun PdfViewerReadingSurface(
  layoutMode: PdfReadingLayoutMode, totalPages: Int, pagerState: PagerState, continuousListState: LazyListState,
  pageBitmaps: Map<Int, Bitmap>, pageErrors: Map<Int, String>, sessionError: String?, zoom: Float,
  offsetX: Float, offsetY: Float, safeInitialPage: Int, previewExtraRotationDeg: Int, colorFilter: ColorFilter?,
  linksByPage: Map<Int, List<PdfInternalLinkHotspot>>, autoCropMargins: Boolean, onRequestRenderPage: (Int) -> Unit,
  onContinuousPageChanged: (Int) -> Unit, onJumpToInternalPage: (Int) -> Unit, onRequestOpenExternalUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  when (layoutMode) {
    PdfReadingLayoutMode.SINGLE_PAGE -> {
      HorizontalPager(
        state = pagerState,
        userScrollEnabled = zoom <= 1.02f,
        beyondViewportPageCount = 1,
        modifier = modifier.fillMaxSize().testTag("visor_pdf_pager"),
      ) { pageIdx ->
        LaunchedEffect(pageIdx, autoCropMargins) { onRequestRenderPage(pageIdx) }
        val isCurrent = pageIdx == pagerState.currentPage
        val appliedRotation = if (pageIdx == safeInitialPage) previewExtraRotationDeg.toFloat() else 0f
        PdfSinglePageCanvas(
          pageIdx = pageIdx,
          bitmap = pageBitmaps[pageIdx],
          errorMessage = sessionError ?: pageErrors[pageIdx],
          zoom = if (isCurrent) zoom else 1f,
          offsetX = if (isCurrent) offsetX else 0f,
          offsetY = if (isCurrent) offsetY else 0f,
          rotationDeg = appliedRotation,
          colorFilter = colorFilter,
          links = if (autoCropMargins) emptyList() else linksByPage[pageIdx].orEmpty(),
          onJumpToInternalPage = onJumpToInternalPage,
          onRequestOpenExternalUrl = onRequestOpenExternalUrl,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    PdfReadingLayoutMode.CONTINUOUS_VERTICAL -> {
      LaunchedEffect(continuousListState) {
        snapshotFlow { continuousListState.firstVisibleItemIndex }
          .distinctUntilChanged()
          .collect { idx -> onContinuousPageChanged(idx) }
      }
      LazyColumn(
        state = continuousListState,
        contentPadding = PaddingValues(top = 84.dp, bottom = 128.dp, start = 8.dp, end = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
          modifier
            .fillMaxSize()
            .graphicsLayer {
              scaleX = zoom
              scaleY = zoom
              translationX = offsetX
              translationY = offsetY
            }
            .testTag("visor_pdf_continuo"),
      ) {
        items(count = totalPages.coerceAtLeast(1), key = { it }) { pageIdx ->
          LaunchedEffect(pageIdx, autoCropMargins) { onRequestRenderPage(pageIdx) }
          val bmp = pageBitmaps[pageIdx]
          val err = sessionError ?: pageErrors[pageIdx]
          Column(
            modifier = Modifier.fillMaxWidth().testTag("visor_pagina_continua_$pageIdx"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Box(
              modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp),
              contentAlignment = Alignment.Center,
            ) {
              PdfContinuousPageTile(
                pageIdx = pageIdx,
                bitmap = bmp,
                errorMessage = err,
                colorFilter = colorFilter,
                links = if (autoCropMargins) emptyList() else linksByPage[pageIdx].orEmpty(),
                onJumpToInternalPage = onJumpToInternalPage,
                onRequestOpenExternalUrl = onRequestOpenExternalUrl,
              )
            }
            Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.12f)) {
              Text(
                text = "${pageIdx + 1} / $totalPages",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
      }
    }

    PdfReadingLayoutMode.TWO_PAGE_SPREAD -> {
      val spreadCount = ((totalPages.coerceAtLeast(1) + 1) / 2).coerceAtLeast(1)
      val currentPairIndex = (pagerState.currentPage / 2).coerceIn(0, spreadCount - 1)
      val leftPage = currentPairIndex * 2
      val rightPage = (leftPage + 1).takeIf { it < totalPages }
      LaunchedEffect(leftPage, rightPage, autoCropMargins) {
        onRequestRenderPage(leftPage)
        if (rightPage != null) onRequestRenderPage(rightPage)
      }
      Row(
        modifier =
          modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 68.dp)
            .graphicsLayer {
              scaleX = zoom
              scaleY = zoom
              translationX = offsetX
              translationY = offsetY
            }
            .testTag("visor_pdf_doble_pagina"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PdfSinglePageCanvas(
          pageIdx = leftPage,
          bitmap = pageBitmaps[leftPage],
          errorMessage = sessionError ?: pageErrors[leftPage],
          zoom = 1f,
          offsetX = 0f,
          offsetY = 0f,
          rotationDeg = 0f,
          colorFilter = colorFilter,
          links = if (autoCropMargins) emptyList() else linksByPage[leftPage].orEmpty(),
          onJumpToInternalPage = onJumpToInternalPage,
          onRequestOpenExternalUrl = onRequestOpenExternalUrl,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        if (rightPage != null) {
          PdfSinglePageCanvas(
            pageIdx = rightPage,
            bitmap = pageBitmaps[rightPage],
            errorMessage = sessionError ?: pageErrors[rightPage],
            zoom = 1f,
            offsetX = 0f,
            offsetY = 0f,
            rotationDeg = 0f,
            colorFilter = colorFilter,
            links = if (autoCropMargins) emptyList() else linksByPage[rightPage].orEmpty(),
            onJumpToInternalPage = onJumpToInternalPage,
            onRequestOpenExternalUrl = onRequestOpenExternalUrl,
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
        }
      }
    }
  }
}

@Composable
private fun PdfSinglePageCanvas(
  pageIdx: Int,
  bitmap: Bitmap?,
  errorMessage: String?,
  zoom: Float,
  offsetX: Float,
  offsetY: Float,
  rotationDeg: Float,
  colorFilter: ColorFilter?,
  links: List<PdfInternalLinkHotspot>,
  onJumpToInternalPage: (Int) -> Unit,
  onRequestOpenExternalUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = nextScanStrings()
  BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
    val boxW = constraints.maxWidth.toFloat()
    val boxH = constraints.maxHeight.toFloat()
    when {
      bitmap != null -> {
        Box(
          modifier =
            Modifier.fillMaxSize().graphicsLayer {
              scaleX = zoom
              scaleY = zoom
              translationX = offsetX
              translationY = offsetY
              rotationZ = rotationDeg
            },
          contentAlignment = Alignment.Center,
        ) {
          Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = strings.tr("Página ${pageIdx + 1}", "Page ${pageIdx + 1}"),
            contentScale = ContentScale.Fit,
            colorFilter = colorFilter,
            modifier = Modifier.fillMaxSize(),
          )
          if (links.isNotEmpty() && rotationDeg == 0f) {
            PdfLinkHotspotsLayer(
              bitmap = bitmap,
              containerWidthPx = boxW,
              containerHeightPx = boxH,
              links = links,
              onJumpToInternalPage = onJumpToInternalPage,
              onRequestOpenExternalUrl = onRequestOpenExternalUrl,
            )
          }
        }
      }
      errorMessage != null ->
        Text(text = errorMessage, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(20.dp))
      else ->
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
          Text(
            text = strings.tr("Renderizando página ${pageIdx + 1}…", "Rendering page ${pageIdx + 1}…"),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.82f),
          )
        }
    }
  }
}

@Composable
private fun PdfContinuousPageTile(
  pageIdx: Int,
  bitmap: Bitmap?,
  errorMessage: String?,
  colorFilter: ColorFilter?,
  links: List<PdfInternalLinkHotspot>,
  onJumpToInternalPage: (Int) -> Unit,
  onRequestOpenExternalUrl: (String) -> Unit,
) {
  val strings = nextScanStrings()
  when {
    bitmap != null -> {
      val aspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 2.2f)
      BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color.White),
        contentAlignment = Alignment.Center,
      ) {
        val density = LocalDensity.current
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = (widthPx / aspect).coerceAtLeast(1f)
        val heightDp = with(density) { heightPx.toDp() }
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = heightDp)) {
          Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = strings.tr("Página ${pageIdx + 1}", "Page ${pageIdx + 1}"),
            contentScale = ContentScale.FillWidth,
            colorFilter = colorFilter,
            modifier = Modifier.fillMaxWidth(),
          )
          if (links.isNotEmpty()) {
            PdfLinkHotspotsLayer(
              bitmap = bitmap,
              containerWidthPx = widthPx,
              containerHeightPx = heightPx,
              links = links,
              onJumpToInternalPage = onJumpToInternalPage,
              onRequestOpenExternalUrl = onRequestOpenExternalUrl,
            )
          }
        }
      }
    }
    errorMessage != null ->
      Text(text = errorMessage, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
    else ->
      CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(24.dp))
  }
}

@Composable
private fun PdfLinkHotspotsLayer(
  bitmap: Bitmap,
  containerWidthPx: Float,
  containerHeightPx: Float,
  links: List<PdfInternalLinkHotspot>,
  onJumpToInternalPage: (Int) -> Unit,
  onRequestOpenExternalUrl: (String) -> Unit,
) {
  val strings = nextScanStrings()
  val density = LocalDensity.current
  val fitted =
    computeFittedContentRect(
      containerSize = Size(containerWidthPx, containerHeightPx),
      contentWidth = bitmap.width,
      contentHeight = bitmap.height,
    )
  val linkAccent = MaterialTheme.colorScheme.primary
  Box(modifier = Modifier.fillMaxSize()) {
    links.forEachIndexed { idx, link ->
      val leftPx = fitted.left + link.xNorm * fitted.width
      val topPx = fitted.top + link.yNorm * fitted.height
      val widthDp = with(density) { (link.widthNorm * fitted.width).toDp() }.coerceAtLeast(48.dp)
      val heightDp = with(density) { (link.heightNorm * fitted.height).toDp() }.coerceAtLeast(48.dp)
      val desc =
        if (link.targetPage0Based != null) {
          strings.tr("Ir a página ${link.targetPage0Based + 1}", "Jump to page ${link.targetPage0Based + 1}")
        } else {
          strings.tr("Abrir enlace seguro", "Open safe link")
        }
      Box(
        modifier =
          Modifier
            .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
            .size(width = widthDp, height = heightDp)
            .clip(RoundedCornerShape(4.dp))
            .background(linkAccent.copy(alpha = 0.14f))
            .border(1.dp, linkAccent.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
            .clickable {
              link.targetPage0Based?.let(onJumpToInternalPage)
                ?: link.externalHttpsUrl?.let(onRequestOpenExternalUrl)
            }
            .semantics {
              contentDescription = desc
              role = Role.Button
            }
            .testTag("visor_enlace_${link.page0Based}_$idx"),
      )
    }
  }
}
