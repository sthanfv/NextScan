package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable

/**
 * Límites seguros y modelo de resultado de la paginación automática para textos largos
 * en «Editar hoja». Evitan saturar la memoria en dispositivos modestos manteniendo fluidez.
 */
object AutoPaginationLimits {
  const val SINGLE_PAGE_RECOMMENDED_CHARS = 2_400
  const val MAX_TOTAL_CHARS = 60_000
  const val MAX_EXTRA_PAGES = 40
  const val MAX_FONT_SIZE_PT = 200f
}

/** Plan calculado antes de crear nuevas hojas PDF para abarcar un texto largo. */
@Immutable
data class AutoPaginationPlan(
  val chunks: List<String>,
  val extraPagesNeeded: Int,
  val fontSizePt: Float,
  val totalChars: Int,
  val limitExceededMessage: String? = null,
) {
  val requiresExtraPages: Boolean
    get() = extraPagesNeeded > 0

  val isWithinLimits: Boolean
    get() = limitExceededMessage == null && chunks.isNotEmpty()
}

/** Lote multipágina generado desde un solo texto largo con estilo heredado entre hojas. */
@Immutable
data class AutoPaginatedTextBatch(
  val startPage1Based: Int,
  val templateTextBox: PageComposerLayer.TextBox,
  val chunks: List<String>,
  val linkStyleAcrossPages: Boolean,
  val firstPageErasePatches: List<PageComposerLayer.TextBox> = emptyList(),
)
