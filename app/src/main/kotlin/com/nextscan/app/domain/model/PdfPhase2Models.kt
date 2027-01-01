package com.nextscan.app.domain.model

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable

/** Formato de hoja estándar para normalización, N-Up y folleto (en puntos PDF). */
enum class PdfStandardPageSize(
  val labelEs: String,
  val labelEn: String,
  val widthPt: Float,
  val heightPt: Float,
) {
  A4("A4 (210 × 297 mm)", "A4 (210 × 297 mm)", 595f, 842f),
  LETTER("Carta (216 × 279 mm)", "Letter (8.5 × 11 in)", 612f, 792f),
}

/** Estado comparativo de cada página entre dos PDFs. */
enum class PdfPageDiffStatus {
  IDENTICAL,
  MODIFIED,
  ONLY_IN_FIRST,
  ONLY_IN_SECOND,
}

/** Resultado por página de la comparación visual y textual entre 2 PDFs. */
@Immutable
data class PdfPageComparisonResult(
  val page1Based: Int,
  val status: PdfPageDiffStatus,
  val visualDiffPercent: Float?,
  val addedLines: List<String>,
  val removedLines: List<String>,
  val diffPreviewBitmap: Bitmap? = null,
)

/** Informe consolidado de la comparación página por página entre 2 PDFs. */
@Immutable
data class PdfComparisonReport(
  val firstDocName: String,
  val secondDocName: String,
  val firstPageCount: Int,
  val secondPageCount: Int,
  val pages: List<PdfPageComparisonResult>,
  val visualComparisonUsed: Boolean,
) {
  val identicalCount: Int get() = pages.count { it.status == PdfPageDiffStatus.IDENTICAL }
  val modifiedCount: Int get() = pages.count { it.status == PdfPageDiffStatus.MODIFIED }
  val onlyInFirstCount: Int get() = pages.count { it.status == PdfPageDiffStatus.ONLY_IN_FIRST }
  val onlyInSecondCount: Int get() = pages.count { it.status == PdfPageDiffStatus.ONLY_IN_SECOND }
  val changedCount: Int get() = pages.size - identicalCount
}

/** Parte PDF resultante de una división inteligente (peso máximo, cada N páginas o pares/impares). */
data class PdfSplitPart(
  val suffix: String,
  val labelEs: String,
  val pageRangeLabel: String,
  val pdfBytes: ByteArray,
  val pageCount: Int,
  val exceedsTargetSize: Boolean = false,
)

/** Informe de diagnóstico y reconstrucción del Reparador de PDFs dañados. */
@Immutable
data class PdfRepairReport(
  val repairedBytes: ByteArray,
  val recoveredObjects: Int,
  val recoveredPages: Int,
  val issuesFixed: List<String>,
) {
  override fun equals(other: Any?): Boolean =
    this === other || (
      other is PdfRepairReport && recoveredObjects == other.recoveredObjects &&
        recoveredPages == other.recoveredPages && issuesFixed == other.issuesFixed &&
        repairedBytes.contentEquals(other.repairedBytes)
      )

  override fun hashCode(): Int =
    31 * (31 * recoveredObjects + recoveredPages) + issuesFixed.hashCode()
}

/** Modalidad de división inteligente de PDFs. */
enum class PdfSmartSplitMode(val labelEs: String, val labelEn: String) {
  BY_MAX_SIZE("Por peso máximo", "By max size"),
  EVERY_N_PAGES("Cada N páginas", "Every N pages"),
  ODD_EVEN("Pares e impares", "Odd & even"),
}

/** Modalidad de imposición de impresión profesional. */
enum class PdfImpositionMode(val labelEs: String, val labelEn: String) {
  N_UP_2("2 por hoja", "2-up"),
  N_UP_4("4 por hoja", "4-up"),
  BOOKLET("Folleto (libro)", "Booklet"),
}
