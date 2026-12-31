package com.nextscan.app.data.pdf

import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.EditablePdfPage
import java.util.UUID

/**
 * Inserta una hoja en blanco dentro de un PDF existente respetando la posición elegida
 * (**antes**, **después** o **al final**) y heredando el tamaño de página de referencia
 * (p. ej. A4, Carta, Oficio o apaisado) a partir de su `/MediaBox` o `/CropBox`.
 */
internal object PdfBlankPageInserter {

  fun insertAt(
    engine: NativeScanEngine,
    rawPdfBytes: ByteArray,
    totalExistingPages: Int,
    position: BlankPageInsertPosition,
    referencePage1Based: Int,
  ): Result<ByteArray> {
    val totalOld = totalExistingPages.coerceAtLeast(1)
    val refClamped = referencePage1Based.coerceIn(1, totalOld)
    val (refW, refH) = extractReferencePageSizePt(rawPdfBytes, refClamped)
    val blank =
      runCatching { LocalPdfVectorWriter.buildBlankPdf(refW, refH, 1) }
        .getOrElse { return Result.failure(it) }
    val merged = engine.mergePdfs(listOf(rawPdfBytes, blank)).getOrElse { return Result.failure(it) }
    val targetIndex0 =
      when (position) {
        BlankPageInsertPosition.BEFORE_CURRENT -> refClamped - 1
        BlankPageInsertPosition.AFTER_CURRENT -> refClamped
        BlankPageInsertPosition.AT_END -> totalOld
      }
    if (targetIndex0 >= totalOld) return Result.success(merged)
    val newOrder = (1..totalOld).map { EditablePdfPage(UUID.randomUUID().toString(), it) }.toMutableList()
    newOrder.add(targetIndex0, EditablePdfPage(UUID.randomUUID().toString(), totalOld + 1))
    return engine.reorderAndTransformPdf(merged, newOrder)
  }

  /** Estima `(widthPt, heightPt)` de la página de referencia leyendo su `/CropBox` o `/MediaBox`. */
  internal fun extractReferencePageSizePt(pdfBytes: ByteArray, page1Based: Int): Pair<Float, Float> {
    val text = String(pdfBytes, Charsets.ISO_8859_1)
    val regex = Regex("""/(?:CropBox|MediaBox)\s*\[\s*(-?\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s*]""")
    val boxes =
      regex.findAll(text).mapNotNull { m ->
        val x0 = m.groupValues[1].toFloatOrNull() ?: return@mapNotNull null
        val y0 = m.groupValues[2].toFloatOrNull() ?: return@mapNotNull null
        val x1 = m.groupValues[3].toFloatOrNull() ?: return@mapNotNull null
        val y1 = m.groupValues[4].toFloatOrNull() ?: return@mapNotNull null
        val w = kotlin.math.abs(x1 - x0).coerceIn(144f, 1684f)
        val h = kotlin.math.abs(y1 - y0).coerceIn(144f, 2384f)
        w to h
      }.toList()
    return boxes.getOrNull(page1Based - 1) ?: boxes.firstOrNull() ?: (595f to 842f)
  }
}
