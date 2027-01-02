package com.nextscan.app.data.pdf

import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.domain.model.BlankPageInsertPosition
import com.nextscan.app.domain.model.EditablePdfPage
import java.util.UUID

/**
 * Inserta una hoja en blanco dentro de un PDF existente respetando la posición elegida
 * (**antes**, **después** o **al final**) y heredando las dimensiones reales de la página de
 * referencia mediante `PdfPageTreeNavigator` (`/CropBox` > `/MediaBox` y `/Rotate`).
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

  /** Resuelve `(widthPt, heightPt)` reales de [page1Based] prefiriendo `/CropBox` y aplicando `/Rotate`. */
  internal fun extractReferencePageSizePt(pdfBytes: ByteArray, page1Based: Int): Pair<Float, Float> {
    val doc = runCatching { PdfDocumentCoreEngine.openDocumentStructure(pdfBytes) }.getOrNull()
    val pageObj = doc?.orderedPages?.getOrNull(page1Based - 1) ?: doc?.orderedPages?.firstOrNull()
    if (doc != null && pageObj != null) {
      val box = PdfDocumentCoreEngine.resolvePageBoxPt(pageObj.headerPart, doc.byNum)
      return box.visualWidthPt.toFloat().coerceIn(144f, 1684f) to box.visualHeightPt.toFloat().coerceIn(144f, 2384f)
    }
    return 595f to 842f
  }
}
