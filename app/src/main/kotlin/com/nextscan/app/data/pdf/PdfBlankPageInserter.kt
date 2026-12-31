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
    val parsed = runCatching { PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes) }.getOrNull()
    if (parsed != null && parsed.objects.isNotEmpty()) {
      val byNum = parsed.objects.associateBy { it.objNum }
      val pages = PdfPageTreeNavigator.collectOrderedPageObjects(byNum, parsed.rootRef)
      val pageObj = pages.getOrNull(page1Based - 1) ?: pages.firstOrNull()
      if (pageObj != null) {
        val box =
          PdfPageTreeNavigator.findInheritedValue(pageObj.headerPart, byNum) { h ->
            PdfPageTreeNavigator.extractBoxValues(h, "CropBox") ?: PdfPageTreeNavigator.extractBoxValues(h, "MediaBox")
          }
        val rot =
          PdfPageTreeNavigator.findInheritedValue(pageObj.headerPart, byNum) { h ->
            PdfRawObjectParserHelpers.extractIntField(h, "Rotate")
          } ?: 0
        if (box != null) {
          val rawW = (box[2] - box[0]).toFloat()
          val rawH = (box[3] - box[1]).toFloat()
          val normRot = PdfPageTreeNavigator.normalizeRotationDeg(rot)
          val (w, h) = if (normRot == 90 || normRot == 270) rawH to rawW else rawW to rawH
          return w.coerceIn(144f, 1684f) to h.coerceIn(144f, 2384f)
        }
      }
    }
    return 595f to 842f
  }
}
