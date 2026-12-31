package com.nextscan.app.data.pdf

import androidx.compose.runtime.Immutable
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.AutoPaginationPlan
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PdfOriginRect
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Severidad del ajuste espacial del bloque de texto editado sobre la hoja actual. */
enum class TextOverflowSeverity {
  FITS,
  AT_LIMIT,
  COLLIDES_LOWER_TEXT,
  EXCEEDS_PAGE,
  EXCEEDS_SYSTEM_LIMIT,
}

/**
 * Diagnóstico completo de capacidad y desbordamiento sin alterar nunca la tipografía original
 * (`fontSizePt` ni `lineSpacingMult`) del documento.
 */
@Immutable
data class TextOverflowAnalysis(
  val usedLines: Int,
  val slotCapacityLines: Int,
  val pageRemainingLines: Int,
  val excessSlotLines: Int,
  val excessPageLines: Int,
  val severity: TextOverflowSeverity,
  val collidesWithLowerText: Boolean,
  val lowerLines: List<DetectedPdfTextLine>,
  val directPlan: AutoPaginationPlan,
  val reflowPlan: AutoPaginationPlan?,
  val limitMessage: String? = null,
) {
  val hasOverflowOrCollision: Boolean
    get() =
      severity == TextOverflowSeverity.COLLIDES_LOWER_TEXT ||
        severity == TextOverflowSeverity.EXCEEDS_PAGE ||
        severity == TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT
}

/**
 * Planificador de capacidad, colisión con texto inferior y reflujo multipágina en la misma hoja/PDF.
 *
 * Regla estética inviolable: nunca reduce `fontSizePt` ni comprime `lineSpacingMult` para forzar
 * texto excedente en un hueco menor. En su lugar informa las líneas exactas usadas vs. disponibles
 * y ofrece: (1) continuar en páginas nuevas desplazando el texto inferior si existe colisión en
 * mitad de hoja, o (2) recortar limpiamente al espacio disponible.
 */
object PageTextOverflowPlanner {
  private const val A4_WIDTH_PT = 595f
  private const val A4_HEIGHT_PT = 842f
  private const val BOTTOM_MARGIN_NORM = 0.94f
  private const val BOX_HORIZONTAL_PADDING_PT = 6f
  private const val LOWER_LINE_GAP_NORM = 0.006f

  /** Analiza el uso real de renglones, la colisión con texto OCR inferior y los planes multipágina. */
  fun analyze(
    layer: PageComposerLayer.TextBox,
    detectedLines: List<DetectedPdfTextLine> = emptyList(),
    existingLayers: List<PageComposerLayer> = emptyList(),
    pageWidthPt: Float = A4_WIDTH_PT,
    pageHeightPt: Float = A4_HEIGHT_PT,
  ): TextOverflowAnalysis {
    val effW = if (pageWidthPt.isFinite()) pageWidthPt.coerceIn(144f, 1684f) else A4_WIDTH_PT
    val effH = if (pageHeightPt.isFinite()) pageHeightPt.coerceIn(144f, 2384f) else A4_HEIGHT_PT
    val safeFontPt = layer.fontSizePt.coerceIn(6f, AutoPaginationLimits.MAX_FONT_SIZE_PT)
    val leadingPt = (safeFontPt * layer.lineSpacingMult.coerceIn(0.9f, 2.5f)).coerceAtLeast(safeFontPt * 0.95f)
    val wrappedLines = wrapLinesWithLayerMetrics(layer.text, layer, effW)
    val usedLines = if (layer.text.isBlank()) 0 else wrappedLines.size

    val lowerLines = findUntouchedLowerLines(layer, detectedLines, existingLayers)
    val startY = layer.yNorm.coerceIn(0.02f, 0.92f)
    val pageRemainingLines =
      floor(((BOTTOM_MARGIN_NORM - startY).coerceAtLeast(0.02f) * effH) / leadingPt)
        .toInt()
        .coerceAtLeast(1)

    val slotLimitYNorm =
      if (lowerLines.isNotEmpty()) {
        (lowerLines.minOf { it.yNorm } - LOWER_LINE_GAP_NORM).coerceIn(startY + 0.012f, BOTTOM_MARGIN_NORM)
      } else {
        BOTTOM_MARGIN_NORM
      }
    val slotCapacityLines =
      floor(((slotLimitYNorm - startY).coerceAtLeast(0.012f) * effH) / leadingPt)
        .toInt()
        .coerceIn(1, pageRemainingLines)

    val fullPageLines = floor(((effH - 108f).coerceAtLeast(safeFontPt)) / leadingPt).toInt().coerceAtLeast(1)
    val rawDirectPlan =
      AutoTextPaginator.plan(
        rawText = layer.text,
        fontSizePt = layer.fontSizePt,
        lineSpacingMult = layer.lineSpacingMult,
        isBold = layer.isBold,
        widthNorm = layer.widthNorm,
        firstPageStartYNorm = startY,
        pageWidthPt = effW,
        pageHeightPt = effH,
      )
    val directPlan =
      if (rawDirectPlan.isWithinLimits && !rawDirectPlan.requiresExtraPages && usedLines > pageRemainingLines) {
        buildExactHeightPlan(
          wrappedLines = wrappedLines,
          totalChars = rawDirectPlan.totalChars,
          safeFontPt = safeFontPt,
          firstPageLines = pageRemainingLines,
          nextPageLines = fullPageLines,
        )
      } else {
        rawDirectPlan
      }

    val collidesWithLower = lowerLines.isNotEmpty() && usedLines > slotCapacityLines
    val reflowPlan =
      if (lowerLines.isNotEmpty() && layer.text.isNotBlank()) {
        val mergedText = buildReflowMergedText(layer.text, lowerLines)
        val rawReflow =
          AutoTextPaginator.plan(
            rawText = mergedText,
            fontSizePt = layer.fontSizePt,
            lineSpacingMult = layer.lineSpacingMult,
            isBold = layer.isBold,
            widthNorm = layer.widthNorm,
            firstPageStartYNorm = startY,
            pageWidthPt = effW,
            pageHeightPt = effH,
          )
        val mergedWrapped = wrapLinesWithLayerMetrics(mergedText, layer, effW)
        if (rawReflow.isWithinLimits && !rawReflow.requiresExtraPages && mergedWrapped.size > pageRemainingLines) {
          buildExactHeightPlan(
            wrappedLines = mergedWrapped,
            totalChars = rawReflow.totalChars,
            safeFontPt = safeFontPt,
            firstPageLines = pageRemainingLines,
            nextPageLines = fullPageLines,
          )
        } else {
          rawReflow
        }
      } else {
        null
      }

    val excessSlot = (usedLines - slotCapacityLines).coerceAtLeast(0)
    val excessPage = (usedLines - pageRemainingLines).coerceAtLeast(0)
    val activeLimitMsg =
      directPlan.limitExceededMessage
        ?: if (collidesWithLower) reflowPlan?.limitExceededMessage else null

    val severity =
      when {
        activeLimitMsg != null -> TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT
        collidesWithLower -> TextOverflowSeverity.COLLIDES_LOWER_TEXT
        excessPage > 0 || directPlan.requiresExtraPages -> TextOverflowSeverity.EXCEEDS_PAGE
        usedLines > 0 && usedLines >= slotCapacityLines -> TextOverflowSeverity.AT_LIMIT
        else -> TextOverflowSeverity.FITS
      }

    return TextOverflowAnalysis(
      usedLines = usedLines,
      slotCapacityLines = slotCapacityLines,
      pageRemainingLines = pageRemainingLines,
      excessSlotLines = excessSlot,
      excessPageLines = excessPage,
      severity = severity,
      collidesWithLowerText = collidesWithLower,
      lowerLines = lowerLines,
      directPlan = directPlan,
      reflowPlan = reflowPlan,
      limitMessage = activeLimitMsg,
    )
  }

  /** Pagina usando el cupo real restante cerca del borde inferior sin modificar tamaño ni interlineado. */
  private fun buildExactHeightPlan(
    wrappedLines: List<String>,
    totalChars: Int,
    safeFontPt: Float,
    firstPageLines: Int,
    nextPageLines: Int,
  ): AutoPaginationPlan {
    val chunks = ArrayList<String>()
    var idx = 0
    while (idx < wrappedLines.size) {
      val cap = if (chunks.isEmpty()) firstPageLines.coerceAtLeast(1) else nextPageLines.coerceAtLeast(1)
      val end = (idx + cap).coerceAtMost(wrappedLines.size)
      chunks.add(wrappedLines.subList(idx, end).joinToString("\n"))
      idx = end
      if (chunks.size - 1 > AutoPaginationLimits.MAX_EXTRA_PAGES) {
        return AutoPaginationPlan(
          chunks = emptyList(),
          extraPagesNeeded = chunks.size - 1,
          fontSizePt = safeFontPt,
          totalChars = totalChars,
          limitExceededMessage =
            "Con tamaño ${safeFontPt.toInt()} pt este texto necesitaría más de " +
              "${AutoPaginationLimits.MAX_EXTRA_PAGES} páginas nuevas. Divide el texto para cuidar la memoria.",
        )
      }
    }
    val safeChunks = chunks.ifEmpty { listOf("") }
    return AutoPaginationPlan(
      chunks = safeChunks,
      extraPagesNeeded = (safeChunks.size - 1).coerceAtLeast(0),
      fontSizePt = safeFontPt,
      totalChars = totalChars,
    )
  }

  /**
   * Recorta limpiamente el texto a `maxLines` renglones exactos usando la tipografía actual
   * sin modificar `fontSizePt` ni `lineSpacingMult`.
   */
  fun trimTextToFitLines(
    layer: PageComposerLayer.TextBox,
    maxLines: Int,
    pageWidthPt: Float = A4_WIDTH_PT,
  ): String {
    val safeMax = maxLines.coerceAtLeast(1)
    if (layer.text.isBlank()) return ""
    val effW = if (pageWidthPt.isFinite()) pageWidthPt.coerceIn(144f, 1684f) else A4_WIDTH_PT
    val wrapped = wrapLinesWithLayerMetrics(layer.text, layer, effW)
    return wrapped.take(safeMax).joinToString("\n").trimEnd()
  }

  /**
   * Construye parches limpiadores (`isErasePatch = true`) con tono de papel sobre los renglones
   * inferiores desplazados, de modo que desaparezcan de la hoja de inicio al pasar a la hoja nueva.
   */
  fun buildLowerTextErasePatches(
    lowerLines: List<DetectedPdfTextLine>,
    coverRgb: Int,
  ): List<PageComposerLayer.TextBox> =
    lowerLines.map { ln ->
      val px = (ln.xNorm - 0.004f).coerceAtLeast(0.002f)
      val py = (ln.yNorm - 0.003f).coerceAtLeast(0.002f)
      val pw = (ln.widthNorm + 0.008f).coerceIn(0.02f, (0.995f - px).coerceAtLeast(0.02f))
      val ph = (ln.heightNorm + 0.006f).coerceIn(0.012f, (0.985f - py).coerceAtLeast(0.012f))
      PageComposerLayer.TextBox(
        xNorm = px,
        yNorm = py,
        widthNorm = pw,
        heightNorm = ph,
        text = "",
        coverBackground = true,
        coverRgb = coverRgb,
        isErasePatch = true,
      )
    }

  /** Combina el bloque editado con los renglones inferiores en orden de lectura para paginar sin solapar. */
  fun buildReflowMergedText(
    editedText: String,
    lowerLines: List<DetectedPdfTextLine>,
  ): String {
    val ordered = lowerLines.sortedWith(compareBy({ it.yNorm }, { it.xNorm }))
    val lowerBody = ordered.joinToString("\n") { it.text }.trim()
    val head = editedText.trimEnd()
    return when {
      head.isEmpty() -> lowerBody
      lowerBody.isEmpty() -> head
      else -> "$head\n\n$lowerBody"
    }
  }

  private fun wrapLinesWithLayerMetrics(
    rawText: String,
    layer: PageComposerLayer.TextBox,
    pageWidthPt: Float,
  ): List<String> {
    val clean = rawText.replace("\r\n", "\n").filter { it == '\n' || !it.isISOControl() }.trimEnd()
    if (clean.isEmpty()) return emptyList()
    val safeFontPt = layer.fontSizePt.coerceIn(6f, AutoPaginationLimits.MAX_FONT_SIZE_PT)
    val safeWidthPt = (pageWidthPt * layer.widthNorm.coerceIn(0.20f, 0.92f) - BOX_HORIZONTAL_PADDING_PT)
      .coerceAtLeast(safeFontPt * 1.1f)
    val boldFactor = if (layer.isBold) 0.88f else 0.92f
    return LocalPdfStreamBuilder.wrapText(clean, safeWidthPt * boldFactor, safeFontPt)
  }

  private fun findUntouchedLowerLines(
    layer: PageComposerLayer.TextBox,
    detectedLines: List<DetectedPdfTextLine>,
    existingLayers: List<PageComposerLayer>,
  ): List<DetectedPdfTextLine> {
    if (detectedLines.isEmpty()) return emptyList()
    val originBottom =
      layer.originBounds?.let { it.yNorm + it.heightNorm }
        ?: (layer.yNorm + layer.heightNorm)
    val boxLeft = layer.originBounds?.xNorm ?: layer.xNorm
    val boxRight = boxLeft + (layer.originBounds?.widthNorm ?: layer.widthNorm)
    val otherLayers = existingLayers.filterNot { it.id == layer.id }

    return detectedLines
      .asSequence()
      .filter { ln ->
        val belowOrigin = ln.yNorm >= originBottom - 0.004f
        if (!belowOrigin) return@filter false
        val lineRight = ln.xNorm + ln.widthNorm
        val overlapX = min(boxRight, lineRight) - max(boxLeft, ln.xNorm)
        val sameColumn = overlapX > -0.04f
        sameColumn && !isLineCoveredByOtherLayers(ln, otherLayers)
      }
      .sortedWith(compareBy({ it.yNorm }, { it.xNorm }))
      .toList()
  }

  private fun isLineCoveredByOtherLayers(
    line: DetectedPdfTextLine,
    otherLayers: List<PageComposerLayer>,
  ): Boolean {
    val cx = line.xNorm + line.widthNorm * 0.5f
    val cy = line.yNorm + line.heightNorm * 0.5f
    return otherLayers.any { candidate ->
      val tb = candidate as? PageComposerLayer.TextBox ?: return@any false
      val rect =
        when {
          tb.isErasePatch -> PdfOriginRect(tb.xNorm, tb.yNorm, tb.widthNorm, tb.heightNorm)
          tb.originBounds != null -> tb.originBounds
          else -> null
        } ?: return@any false
      cx >= rect.xNorm - 0.005f &&
        cx <= rect.xNorm + rect.widthNorm + 0.005f &&
        cy >= rect.yNorm - 0.005f &&
        cy <= rect.yNorm + rect.heightNorm + 0.005f
    }
  }
}
