package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.AutoPaginationPlan
import kotlin.math.floor

/**
 * Calcula cuántas hojas A4 hacen falta para alojar un texto completo según la fuente,
 * el tamaño en `pt` (incluidos títulos gigantes hasta `200 pt`), el interlineado y los márgenes.
 */
object AutoTextPaginator {
  private const val A4_WIDTH_PT = 595f
  private const val A4_HEIGHT_PT = 842f
  private const val VERTICAL_MARGIN_PT = 54f
  private const val BOX_HORIZONTAL_PADDING_PT = 6f
  private const val FIRST_PAGE_MIN_HEIGHT_PT = 120f

  /**
   * Divide `rawText` en trozos exactos por hoja usando la misma medición de `LocalPdfStreamBuilder.wrapText`.
   * Nunca crea más de [AutoPaginationLimits.MAX_EXTRA_PAGES] hojas nuevas ni procesa más de
   * [AutoPaginationLimits.MAX_TOTAL_CHARS] caracteres por operación.
   */
  fun plan(
    rawText: String,
    fontSizePt: Float,
    lineSpacingMult: Float = 1.25f,
    isBold: Boolean = false,
    widthNorm: Float = 0.86f,
    firstPageStartYNorm: Float = 0.08f,
    pageWidthPt: Float = A4_WIDTH_PT,
    pageHeightPt: Float = A4_HEIGHT_PT,
  ): AutoPaginationPlan {
    val clean = rawText.replace("\r\n", "\n").filter { it == '\n' || !it.isISOControl() }.trimEnd()
    val safeFontPt = fontSizePt.coerceIn(6f, AutoPaginationLimits.MAX_FONT_SIZE_PT)
    if (clean.isEmpty()) {
      return AutoPaginationPlan(
        chunks = listOf(""),
        extraPagesNeeded = 0,
        fontSizePt = safeFontPt,
        totalChars = 0,
      )
    }

    if (clean.length > AutoPaginationLimits.MAX_TOTAL_CHARS) {
      return AutoPaginationPlan(
        chunks = emptyList(),
        extraPagesNeeded = 0,
        fontSizePt = safeFontPt,
        totalChars = clean.length,
        limitExceededMessage =
          "Este texto tiene ${clean.length} caracteres y supera el límite seguro de " +
            "${AutoPaginationLimits.MAX_TOTAL_CHARS} caracteres por operación para cuidar la memoria del teléfono. " +
            "Divídelo en partes más pequeñas o usa el Redactor multipágina.",
      )
    }

    val effW = if (pageWidthPt.isFinite()) pageWidthPt.coerceIn(144f, 1684f) else A4_WIDTH_PT
    val effH = if (pageHeightPt.isFinite()) pageHeightPt.coerceIn(144f, 2384f) else A4_HEIGHT_PT
    val safeWidthPt = (effW * widthNorm.coerceIn(0.20f, 0.92f) - BOX_HORIZONTAL_PADDING_PT)
      .coerceAtLeast(safeFontPt * 1.1f)
    val boldFactor = if (isBold) 0.88f else 0.92f
    val leadingPt = (safeFontPt * lineSpacingMult.coerceIn(0.9f, 2.5f)).coerceAtLeast(safeFontPt * 0.95f)

    val allLines = LocalPdfStreamBuilder.wrapText(clean, safeWidthPt * boldFactor, safeFontPt)
    val firstAvailPt = (effH * (0.94f - firstPageStartYNorm.coerceIn(0.04f, 0.80f)))
      .coerceAtLeast(FIRST_PAGE_MIN_HEIGHT_PT)
    val fullPageAvailPt = (effH - VERTICAL_MARGIN_PT * 2f).coerceAtLeast(safeFontPt)

    val linesFirstPage = floor(firstAvailPt / leadingPt).toInt().coerceAtLeast(1)
    val linesPerNextPage = floor(fullPageAvailPt / leadingPt).toInt().coerceAtLeast(1)

    val chunks = ArrayList<String>()
    var idx = 0
    while (idx < allLines.size) {
      val capacity = if (chunks.isEmpty()) linesFirstPage else linesPerNextPage
      val end = (idx + capacity).coerceAtMost(allLines.size)
      chunks.add(allLines.subList(idx, end).joinToString("\n"))
      idx = end
      if (chunks.size - 1 > AutoPaginationLimits.MAX_EXTRA_PAGES) {
        return AutoPaginationPlan(
          chunks = emptyList(),
          extraPagesNeeded = chunks.size - 1,
          fontSizePt = safeFontPt,
          totalChars = clean.length,
          limitExceededMessage =
            "Con tamaño ${safeFontPt.toInt()} pt este texto necesitaría más de " +
              "${AutoPaginationLimits.MAX_EXTRA_PAGES} páginas nuevas. Reduce el tamaño de la fuente " +
              "o divide el texto para no sobrecargar el teléfono.",
        )
      }
    }

    val safeChunks = chunks.ifEmpty { listOf(clean) }
    return AutoPaginationPlan(
      chunks = safeChunks,
      extraPagesNeeded = (safeChunks.size - 1).coerceAtLeast(0),
      fontSizePt = safeFontPt,
      totalChars = clean.length,
    )
  }

  /** Estima cuántos caracteres caben en la hoja actual según el tamaño de fuente, ancho e interlineado. */
  fun estimateFirstPageCharCapacity(
    fontSizePt: Float,
    lineSpacingMult: Float = 1.25f,
    isBold: Boolean = false,
    widthNorm: Float = 0.86f,
    firstPageStartYNorm: Float = 0.08f,
    pageWidthPt: Float = A4_WIDTH_PT,
    pageHeightPt: Float = A4_HEIGHT_PT,
  ): Int {
    val safeFontPt = fontSizePt.coerceIn(6f, AutoPaginationLimits.MAX_FONT_SIZE_PT)
    val safeWidthPt = (pageWidthPt * widthNorm.coerceIn(0.20f, 0.92f) - BOX_HORIZONTAL_PADDING_PT)
      .coerceAtLeast(safeFontPt * 1.1f)
    val boldFactor = if (isBold) 0.88f else 0.92f
    val avgCharWidthPt = (safeFontPt * 0.52f).coerceAtLeast(2.5f)
    val charsPerLine = floor((safeWidthPt * boldFactor) / avgCharWidthPt).toInt().coerceAtLeast(1)
    val leadingPt = (safeFontPt * lineSpacingMult.coerceIn(0.9f, 2.5f)).coerceAtLeast(safeFontPt * 0.95f)
    val firstAvailPt = (pageHeightPt * (0.94f - firstPageStartYNorm.coerceIn(0.04f, 0.80f)))
      .coerceAtLeast(FIRST_PAGE_MIN_HEIGHT_PT)
    val linesFirstPage = floor(firstAvailPt / leadingPt).toInt().coerceAtLeast(1)
    return (charsPerLine * linesFirstPage).coerceIn(10, AutoPaginationLimits.MAX_TOTAL_CHARS)
  }
}
