package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.ocr.DetectedPdfParagraph
import com.nextscan.app.data.ocr.OcrFragmentSelection
import com.nextscan.app.data.ocr.OcrRangeSelectionEngine
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Renderiza las guías interactivas de texto OCR sobre la hoja según el modo activo:
 * párrafos completos, renglones sueltos o selección táctil por sección con tiradores de arrastre.
 */
@Composable
internal fun ComposerDetectedGuidesLayer(
  selectionMode: PageSelectionMode,
  detectedLines: List<DetectedPdfTextLine>,
  detectedParagraphs: List<DetectedPdfParagraph>,
  layers: List<PageComposerLayer>,
  fittedRect: Rect,
  canvasZoom: Float,
  primary: Color,
  activeRangeSelection: OcrFragmentSelection?,
  onSelectDetectedParagraph: ((DetectedPdfParagraph) -> Unit)?,
  onSelectDetectedLine: (DetectedPdfTextLine) -> Unit,
  onRangeSelectionChange: (OcrFragmentSelection?) -> Unit,
  onEditRangeSelection: (OcrFragmentSelection) -> Unit,
  onEraseRangeSelection: (OcrFragmentSelection) -> Unit,
  onCopyRangeSelection: (OcrFragmentSelection) -> Unit,
) {
  val density = LocalDensity.current
  when (selectionMode) {
    PageSelectionMode.HIDDEN -> Unit
    PageSelectionMode.RANGE -> {
      ComposerRangeSelectionOverlay(
        detectedLines = detectedLines,
        layers = layers,
        fittedRect = fittedRect,
        canvasZoom = canvasZoom,
        primary = primary,
        selection = activeRangeSelection,
        onSelectionChange = onRangeSelectionChange,
        onEditSelection = onEditRangeSelection,
        onEraseSelection = onEraseRangeSelection,
        onCopySelection = onCopyRangeSelection,
      )
    }
    PageSelectionMode.PARAGRAPHS, PageSelectionMode.LINES -> {
      val useParagraphs = selectionMode == PageSelectionMode.PARAGRAPHS && detectedParagraphs.isNotEmpty() && onSelectDetectedParagraph != null
      if (useParagraphs) {
        detectedParagraphs.forEachIndexed { idx, para ->
          if (DirectStudioFontActions.isGuideCoveredByLayers(para.xNorm, para.yNorm, para.widthNorm, para.heightNorm, layers)) return@forEachIndexed
          val lx = (fittedRect.left + para.xNorm * fittedRect.width).roundToInt()
          val ly = (fittedRect.top + para.yNorm * fittedRect.height).roundToInt()
          val lw = with(density) { (fittedRect.width * para.widthNorm).toDp().coerceAtLeast(18.dp) }
          val lh = with(density) { (fittedRect.height * para.heightNorm).toDp().coerceAtLeast(12.dp) }
          Box(
            modifier = Modifier.zIndex(0.4f).offset { IntOffset(lx, ly) }.size(lw, lh)
              .background(primary.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
              .border(0.9.dp, primary.copy(alpha = 0.42f), RoundedCornerShape(4.dp))
              .clickable { onSelectDetectedParagraph(para) }.testTag("linea_detectada_$idx"),
          )
        }
      } else {
        detectedLines.forEachIndexed { idx, ln ->
          if (DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, layers)) return@forEachIndexed
          val lx = (fittedRect.left + ln.xNorm * fittedRect.width).roundToInt()
          val ly = (fittedRect.top + ln.yNorm * fittedRect.height).roundToInt()
          val lw = with(density) { (fittedRect.width * ln.widthNorm).toDp().coerceAtLeast(14.dp) }
          val lh = with(density) { (fittedRect.height * ln.heightNorm).toDp().coerceAtLeast(8.dp) }
          Box(
            modifier = Modifier.zIndex(0.4f).offset { IntOffset(lx, ly) }.size(lw, lh)
              .background(primary.copy(alpha = 0.08f), RoundedCornerShape(2.dp))
              .border(0.75.dp, primary.copy(alpha = 0.38f), RoundedCornerShape(2.dp))
              .clickable { onSelectDetectedLine(ln) }.testTag("linea_detectada_$idx"),
          )
        }
      }
    }
  }
}

/**
 * Superposición de selección táctil precisa por rango/fragmento sobre los bloques OCR fraccionados:
 * muestra guías suaves clicables, resalta cada renglón o fragmento elegido, ofrece dos tiradores
 * arrastrables (`>= 48 dp`) y una barra Liquid Glass contextual para Editar, Borrar o Copiar.
 */
@Composable
internal fun ComposerRangeSelectionOverlay(
  detectedLines: List<DetectedPdfTextLine>,
  layers: List<PageComposerLayer>,
  fittedRect: Rect,
  canvasZoom: Float,
  primary: Color,
  selection: OcrFragmentSelection?,
  onSelectionChange: (OcrFragmentSelection?) -> Unit,
  onEditSelection: (OcrFragmentSelection) -> Unit,
  onEraseSelection: (OcrFragmentSelection) -> Unit,
  onCopySelection: (OcrFragmentSelection) -> Unit,
) {
  val density = LocalDensity.current
  val orderedLines = remember(detectedLines, layers) {
    OcrRangeSelectionEngine.sortLinesInReadingOrder(
      detectedLines.filterNot { ln ->
        DirectStudioFontActions.isGuideCoveredByLayers(ln.xNorm, ln.yNorm, ln.widthNorm, ln.heightNorm, layers)
      },
    )
  }
  if (orderedLines.isEmpty() || fittedRect.width <= 1f || fittedRect.height <= 1f) return

  val normalized = remember(orderedLines, selection) {
    OcrRangeSelectionEngine.normalizeSelection(selection, orderedLines)
  }
  val slices = remember(orderedLines, normalized) {
    OcrRangeSelectionEngine.computeSelectedSlices(orderedLines, normalized)
  }

  orderedLines.forEachIndexed { idx, ln ->
    val lx = (fittedRect.left + ln.xNorm * fittedRect.width).roundToInt()
    val ly = (fittedRect.top + ln.yNorm * fittedRect.height).roundToInt()
    val lw = with(density) { (fittedRect.width * ln.widthNorm).toDp().coerceAtLeast(16.dp) }
    val lh = with(density) { (fittedRect.height * ln.heightNorm).toDp().coerceAtLeast(10.dp) }
    Box(
      modifier =
        Modifier
          .zIndex(0.42f)
          .offset { IntOffset(lx, ly) }
          .size(width = lw, height = lh)
          .background(primary.copy(alpha = 0.04f), RoundedCornerShape(2.dp))
          .border(0.65.dp, primary.copy(alpha = 0.28f), RoundedCornerShape(2.dp))
          .clickable {
            onSelectionChange(OcrRangeSelectionEngine.createInitialSelectionForLine(orderedLines, idx))
          }
          .testTag("linea_rango_ocr_$idx"),
    )
  }

  if (normalized == null || slices.isEmpty()) return

  slices.forEachIndexed { sIdx, slice ->
    val sx = (fittedRect.left + slice.xNorm * fittedRect.width).roundToInt()
    val sy = (fittedRect.top + slice.line.yNorm * fittedRect.height).roundToInt()
    val sw = with(density) { (fittedRect.width * slice.widthNorm).toDp().coerceAtLeast(12.dp) }
    val sh = with(density) { (fittedRect.height * slice.line.heightNorm).toDp().coerceAtLeast(10.dp) }
    Box(
      modifier =
        Modifier
          .zIndex(4.5f)
          .offset { IntOffset(sx, sy) }
          .size(width = sw, height = sh)
          .background(primary.copy(alpha = 0.26f), RoundedCornerShape(3.dp))
          .border(1.1.dp, primary.copy(alpha = 0.72f), RoundedCornerShape(3.dp))
          .testTag("resaltado_rango_ocr_$sIdx"),
    )
  }

  val firstSlice = slices.first()
  val lastSlice = slices.last()
  val handleSizePx = with(density) { 48.dp.toPx() }
  val latestSelection by rememberUpdatedState(normalized)
  val latestOnChange by rememberUpdatedState(onSelectionChange)

  RangeDragHandle(
    anchorXNorm = firstSlice.xNorm,
    anchorYNorm = firstSlice.line.yNorm,
    fittedRect = fittedRect,
    handleSizePx = handleSizePx,
    canvasZoom = canvasZoom,
    primary = primary,
    isEndHandle = false,
    tag = "manija_rango_inicio",
    desc = tr("Tirador inicial de selección", "Start selection handle"),
    fixedAnchorProvider = { latestSelection.end },
    onDragWithFixedAnchor = { fixedEnd, nextX, nextY ->
      val moving = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(orderedLines, nextX, nextY, isEndHandle = false)
      if (moving != null) {
        latestOnChange(OcrRangeSelectionEngine.normalizeSelection(OcrFragmentSelection(moving, fixedEnd), orderedLines))
      }
    },
  )

  RangeDragHandle(
    anchorXNorm = (lastSlice.xNorm + lastSlice.widthNorm).coerceAtMost(0.995f),
    anchorYNorm = (lastSlice.line.yNorm + lastSlice.line.heightNorm).coerceAtMost(0.985f),
    fittedRect = fittedRect,
    handleSizePx = handleSizePx,
    canvasZoom = canvasZoom,
    primary = primary,
    isEndHandle = true,
    tag = "manija_rango_fin",
    desc = tr("Tirador final de selección", "End selection handle"),
    fixedAnchorProvider = { latestSelection.start },
    onDragWithFixedAnchor = { fixedStart, nextX, nextY ->
      val moving = OcrRangeSelectionEngine.resolveAnchorAtNormPoint(orderedLines, nextX, nextY, isEndHandle = true)
      if (moving != null) {
        latestOnChange(OcrRangeSelectionEngine.normalizeSelection(OcrFragmentSelection(fixedStart, moving), orderedLines))
      }
    },
  )

  val barHeightPx = with(density) { 56.dp.toPx() }
  val selTopPx = fittedRect.top + firstSlice.line.yNorm * fittedRect.height
  val selBottomPx = fittedRect.top + (lastSlice.line.yNorm + lastSlice.line.heightNorm) * fittedRect.height
  val placeAbove = selTopPx - barHeightPx - 14f >= fittedRect.top
  val barY =
    if (placeAbove) (selTopPx - barHeightPx - 10f).coerceAtLeast(fittedRect.top + 4f)
    else (selBottomPx + 26f).coerceAtMost((fittedRect.bottom - barHeightPx - 4f).coerceAtLeast(fittedRect.top + 4f))
  val barX = (fittedRect.left + 8f).roundToInt()
  val maxBarWidth = with(density) { (fittedRect.width - 16f).toDp().coerceAtLeast(220.dp) }

  RangeSelectionActionBar(
    lineCount = slices.size,
    offset = IntOffset(barX, barY.roundToInt()),
    maxWidth = maxBarWidth,
    onEdit = { onEditSelection(normalized) },
    onErase = { onEraseSelection(normalized) },
    onCopy = { onCopySelection(normalized) },
    onCancel = { onSelectionChange(null) },
  )
}

@Composable
private fun RangeDragHandle(
  anchorXNorm: Float,
  anchorYNorm: Float,
  fittedRect: Rect,
  handleSizePx: Float,
  canvasZoom: Float,
  primary: Color,
  isEndHandle: Boolean,
  tag: String,
  desc: String,
  fixedAnchorProvider: () -> com.nextscan.app.data.ocr.OcrTextAnchor,
  onDragWithFixedAnchor: (com.nextscan.app.data.ocr.OcrTextAnchor, Float, Float) -> Unit,
) {
  val latestFixedProvider by rememberUpdatedState(fixedAnchorProvider)
  val latestOnDrag by rememberUpdatedState(onDragWithFixedAnchor)
  val latestAnchorX by rememberUpdatedState(anchorXNorm)
  val latestAnchorY by rememberUpdatedState(anchorYNorm)
  val px = fittedRect.left + anchorXNorm * fittedRect.width - handleSizePx * 0.5f
  val py =
    if (isEndHandle) fittedRect.top + anchorYNorm * fittedRect.height - handleSizePx * 0.35f
    else fittedRect.top + anchorYNorm * fittedRect.height - handleSizePx * 0.65f
  val dropShape =
    if (isEndHandle) RoundedCornerShape(topStart = 2.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 12.dp)
    else RoundedCornerShape(topStart = 12.dp, topEnd = 2.dp, bottomEnd = 12.dp, bottomStart = 12.dp)
  val strokeDp = (2f / canvasZoom.coerceIn(1f, 3.5f)).dp

  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.zIndex(6.5f).offset { IntOffset(px.roundToInt(), py.roundToInt()) }
      .sizeIn(minWidth = 48.dp, minHeight = 48.dp).size(48.dp)
      .semantics { contentDescription = desc }
      .pointerInput(fittedRect, isEndHandle) {
        var dragX = 0f
        var dragY = 0f
        var fixedAnchor: com.nextscan.app.data.ocr.OcrTextAnchor? = null
        detectDragGestures(
          onDragStart = {
            dragX = latestAnchorX
            dragY = latestAnchorY
            fixedAnchor = latestFixedProvider()
          },
          onDragEnd = { fixedAnchor = null },
          onDragCancel = { fixedAnchor = null },
          onDrag = { change, dragAmount ->
            change.consume()
            val w = fittedRect.width.coerceAtLeast(1f)
            val h = fittedRect.height.coerceAtLeast(1f)
            dragX = (dragX + dragAmount.x / w).coerceIn(0f, 1f)
            dragY = (dragY + dragAmount.y / h).coerceIn(0f, 1f)
            val anchor = fixedAnchor ?: latestFixedProvider()
            latestOnDrag(anchor, dragX, dragY)
          },
        )
      }
      .testTag(tag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.size(22.dp).shadow(4.dp, dropShape).clip(dropShape).background(primary).border(strokeDp, Color.White, dropShape),
    ) {
      Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color.White))
    }
  }
}

@Composable
private fun RangeSelectionActionBar(
  lineCount: Int,
  offset: IntOffset,
  maxWidth: androidx.compose.ui.unit.Dp,
  onEdit: () -> Unit,
  onErase: () -> Unit,
  onCopy: () -> Unit,
  onCancel: () -> Unit,
) {
  val tier = LocalGlassTier.current
  val haze = LocalBackdropHazeState.current
  NextScanGlassSurface(
    shape = RoundedCornerShape(16.dp),
    hazeState = haze,
    overrideTier = if (tier == GlassTier.FLAT) GlassTier.FLAT else tier,
    visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
    modifier = Modifier.zIndex(7f).offset { offset }.widthIn(max = maxWidth).testTag("barra_rango_ocr"),
  ) {
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      val editLabel = if (lineCount == 1) tr("Editar (1)", "Edit (1)") else tr("Editar ($lineCount)", "Edit ($lineCount)")
      FilledTonalButton(onClick = onEdit, shape = RoundedCornerShape(12.dp), modifier = Modifier.heightIn(min = 48.dp).testTag("btn_rango_editar")) {
        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = editLabel, fontWeight = FontWeight.SemiBold, maxLines = 1)
      }
      TextButton(onClick = onErase, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_rango_borrar")) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(3.dp))
        Text(tr("Borrar", "Delete"), maxLines = 1)
      }
      TextButton(onClick = onCopy, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_rango_copiar")) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(3.dp))
        Text(tr("Copiar", "Copy"), maxLines = 1)
      }
      IconButton(onClick = onCancel, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_rango_cancelar")) {
        Icon(Icons.Rounded.Close, contentDescription = tr("Cancelar selección", "Cancel selection"), modifier = Modifier.size(18.dp))
      }
    }
  }
}
