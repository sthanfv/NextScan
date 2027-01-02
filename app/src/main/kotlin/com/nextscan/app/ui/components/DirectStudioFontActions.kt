package com.nextscan.app.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ExifNormalizer
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Helpers de carga, verificación de imágenes/fuentes y preparación de lotes de composición
 * para mantener `DirectPageStudioDialog.kt` modular y legible (`≤ 320` líneas).
 */
internal object DirectStudioFontActions {
  private const val MAX_PICKED_IMAGE_BYTES = 16 * 1024 * 1024
  private const val MAX_IMPORTED_FONT_BYTES = 12 * 1024 * 1024

  suspend fun loadAndValidatePickedImage(context: Context, uri: Uri): Result<ByteArray> =
    runCancelSafeCatching {
      val raw =
        withContext(Dispatchers.IO) {
          context.contentResolver.openInputStream(uri)?.use { stream ->
            DocumentSecurityValidator.readStreamBounded(stream, MAX_PICKED_IMAGE_BYTES)
          }
        } ?: throw IllegalStateException("No se pudo leer la imagen elegida.")
      DocumentSecurityValidator.validateImageBytes(raw).getOrThrow()
      withContext(Dispatchers.Default) { ExifNormalizer.normalizeIfNeeded(raw) }
    }

  fun createPickedImageBox(
    layerCount: Int,
    imageBytes: ByteArray,
    pageHeightPt: Float = 842f,
  ): PageComposerLayer.ImageBox {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, opts)
    val imgAspect =
      if (opts.outWidth > 0 && opts.outHeight > 0) {
        (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.15f, 6.5f)
      } else {
        1.0f
      }
    val pageAspectWOverH = (595f / pageHeightPt.coerceIn(200f, 2000f)).coerceIn(0.30f, 3.0f)
    val normWOverH = (imgAspect / pageAspectWOverH).coerceIn(0.15f, 6.5f)
    val (boxW, boxH) =
      if (normWOverH >= 1f) {
        val w0 = 0.50f
        val h0 = (w0 / normWOverH).coerceIn(0.06f, 0.72f)
        (h0 * normWOverH).coerceIn(0.06f, 0.88f) to h0
      } else {
        val h0 = 0.36f
        val w0 = (h0 * normWOverH).coerceIn(0.06f, 0.86f)
        w0 to (w0 / normWOverH).coerceIn(0.06f, 0.76f)
      }
    val x = ((1f - boxW) * 0.5f).coerceIn(0.02f, (0.99f - boxW).coerceAtLeast(0.02f))
    val y = (0.14f + (layerCount * 0.05f) % 0.40f).coerceAtMost((0.94f - boxH).coerceAtLeast(0.04f))
    return PageComposerLayer.ImageBox(xNorm = x, yNorm = y, widthNorm = boxW, heightNorm = boxH, imageBytes = imageBytes)
  }

  /** Redimensiona una imagen conservando su proporción exacta sin dejar aire vacío alrededor. */
  fun computeAspectLockedImageResize(
    active: PageComposerLayer.ImageBox,
    rawResizeW: Float,
    dwN: Float,
    dhN: Float,
  ): Pair<Float, Float> {
    val ratioHOverW = (active.heightNorm / active.widthNorm.coerceAtLeast(0.01f)).coerceIn(0.12f, 8.0f)
    val maxW = (0.995f - active.xNorm).coerceAtLeast(0.04f)
    val maxH = (0.992f - active.yNorm).coerceAtLeast(0.04f)
    val deltaDriver = if (kotlin.math.abs(dwN) >= kotlin.math.abs(dhN)) dwN else (dhN / ratioHOverW)
    var nextW = (rawResizeW + deltaDriver).coerceIn(0.04f, maxW)
    var nextH = nextW * ratioHOverW
    if (nextH > maxH) {
      nextH = maxH
      nextW = (nextH / ratioHOverW).coerceIn(0.04f, maxW)
    }
    return nextW to nextH
  }

  suspend fun importLocalFontBytes(
    context: Context,
    uri: Uri,
    fontCatalog: PdfFontCatalogManager,
  ): Result<EditorFontDescriptor> =
    runCancelSafeCatching {
      val bytes =
        withContext(Dispatchers.IO) {
          context.contentResolver.openInputStream(uri)?.use { stream ->
            DocumentSecurityValidator.readStreamBounded(stream, MAX_IMPORTED_FONT_BYTES)
          }
        } ?: throw IllegalStateException("No se pudo leer el archivo de fuente.")
      fontCatalog.registerVerifiedFont(bytes).getOrThrow()
    }

  /** Indica si un cuadro extraído del PDF ya se desplazó significativamente desde su origen. */
  fun hasMovedFromOriginBounds(tb: PageComposerLayer.TextBox): Boolean {
    val o = tb.originBounds ?: return false
    return kotlin.math.abs(tb.xNorm - o.xNorm) > 0.012f || kotlin.math.abs(tb.yNorm - o.yNorm) > 0.012f
  }

  /**
   * Expande automáticamente cualquier bloque movido o achicado desde un texto original del PDF
   * anteponiendo un parche limpiador sobre `originBounds` para evitar duplicados al estampar.
   */
  fun expandOriginEraseLayers(layers: List<PageComposerLayer>): List<PageComposerLayer> {
    val erasePatches = ArrayList<PageComposerLayer>()
    val contentLayers = ArrayList<PageComposerLayer>(layers.size)
    for (l in layers) {
      if (l is PageComposerLayer.TextBox && l.isErasePatch) {
        erasePatches.add(l)
        continue
      }
      if (l is PageComposerLayer.TextBox && l.originBounds != null) {
        val o = l.originBounds
        val movedOrShrunk =
          kotlin.math.abs(l.xNorm - o.xNorm) > 0.002f ||
            kotlin.math.abs(l.yNorm - o.yNorm) > 0.002f ||
            l.widthNorm + 0.002f < o.widthNorm ||
            l.heightNorm + 0.002f < o.heightNorm
        if (movedOrShrunk) {
          erasePatches.add(
            PageComposerLayer.TextBox(
              xNorm = o.xNorm,
              yNorm = o.yNorm,
              widthNorm = o.widthNorm,
              heightNorm = o.heightNorm,
              text = "",
              coverBackground = true,
              coverRgb = l.coverRgb,
              isErasePatch = true,
            ),
          )
        }
        // El parche ya cubre el hueco original; al moverlo no debe tapar con blanco otros párrafos
        contentLayers.add(if (hasMovedFromOriginBounds(l)) l.copy(coverBackground = false) else l)
        continue
      }
      contentLayers.add(l)
    }
    return erasePatches + contentLayers
  }

  /**
   * Elimina una capa: si provenía de texto existente del PDF (`originBounds != null`), deja un
   * parche limpiador silencioso en su posición original para borrarlo realmente del PDF (reversible
   * con Deshacer); si era un elemento nuevo, lo quita de la lista.
   */
  fun deleteLayerWithOriginCleanup(
    layers: List<PageComposerLayer>,
    targetId: String,
    effectiveCoverRgb: Int,
  ): Pair<List<PageComposerLayer>, String?> {
    val target = layers.firstOrNull { it.id == targetId } ?: return layers to null
    if (target is PageComposerLayer.TextBox && target.originBounds != null && !target.isErasePatch) {
      val o = target.originBounds
      val erasePatch =
        PageComposerLayer.TextBox(
          xNorm = o.xNorm,
          yNorm = o.yNorm,
          widthNorm = o.widthNorm,
          heightNorm = o.heightNorm,
          text = "",
          coverBackground = true,
          coverRgb = effectiveCoverRgb,
          isErasePatch = true,
        )
      val updated = layers.map { if (it.id == targetId) erasePatch else it }
      return updated to null
    }
    val linkedEraseId =
      when {
        targetId.startsWith("lifted_img_") -> "erase_img_${targetId.removePrefix("lifted_img_")}"
        targetId.startsWith("replaced_img_") -> "erase_img_${targetId.removePrefix("replaced_img_")}"
        else -> null
      }
    val remaining =
      layers.filterNot { layer ->
        layer.id == targetId || (linkedEraseId != null && layer.id == linkedEraseId && layer is PageComposerLayer.TextBox && layer.isErasePatch)
      }
    val nextSelect = remaining.lastOrNull { !(it is PageComposerLayer.TextBox && it.isErasePatch) }?.id
    return remaining to nextSelect
  }

  /** Comprueba si el centro de una guía de texto ya fue borrado o capturado por una capa activa. */
  fun isGuideCoveredByLayers(
    gx: Float,
    gy: Float,
    gw: Float,
    gh: Float,
    layers: List<PageComposerLayer>,
  ): Boolean {
    val cx = gx + gw * 0.5f
    val cy = gy + gh * 0.5f
    return layers.any { layer ->
      val tb = layer as? PageComposerLayer.TextBox ?: return@any false
      val rect =
        when {
          tb.isErasePatch -> com.nextscan.app.domain.model.PdfOriginRect(tb.xNorm, tb.yNorm, tb.widthNorm, tb.heightNorm)
          tb.originBounds != null -> tb.originBounds
          else -> null
        } ?: return@any false
      cx >= rect.xNorm - 0.005f &&
        cx <= rect.xNorm + rect.widthNorm + 0.005f &&
        cy >= rect.yNorm - 0.005f &&
        cy <= rect.yNorm + rect.heightNorm + 0.005f
    }
  }

  private suspend fun loadDualFontBytes(
    fontCatalog: PdfFontCatalogManager,
    descriptor: EditorFontDescriptor,
    baseBold: Boolean,
    hasRichSpans: Boolean,
  ): Pair<ByteArray?, ByteArray?> {
    if (!hasRichSpans) return fontCatalog.loadFontBytesForPdf(descriptor, baseBold) to null
    val regBytes = fontCatalog.loadFontBytesForPdf(descriptor, bold = false)
    val boldBytes = if (fontCatalog.hasDistinctBoldFont(descriptor)) fontCatalog.loadFontBytesForPdf(descriptor, bold = true) else null
    val primaryBytes = if (baseBold && boldBytes == null) fontCatalog.loadFontBytesForPdf(descriptor, bold = true) else regBytes
    return primaryBytes to boldBytes
  }

  suspend fun enrichAndApplyLayers(
    page: Int,
    applicableLayers: List<PageComposerLayer>,
    availableFonts: List<EditorFontDescriptor>,
    selectedFont: EditorFontDescriptor,
    fontCatalog: PdfFontCatalogManager,
    onApplyComposedLayers: ((PageCompositionBatch) -> Unit)?,
    onConfirmSingle: (PdfRichTextBoxSpec) -> Unit,
  ) {
    val expanded = expandOriginEraseLayers(applicableLayers)
    val needsFontIo =
      expanded.any { (it is PageComposerLayer.TextBox && it.text.isNotBlank()) || it is PageComposerLayer.StampBox }
    val enriched =
      if (!needsFontIo) {
        expanded
      } else {
        withContext(Dispatchers.IO) {
          expanded.map { l ->
            when {
              l is PageComposerLayer.TextBox && l.text.isNotBlank() -> {
                val d = availableFonts.firstOrNull { it.id == l.fontId } ?: selectedFont
                val (regBytes, boldBytes) = loadDualFontBytes(fontCatalog, d, l.isBold, l.richSpans.isNotEmpty())
                l.copy(customTtfBytes = regBytes, customBoldTtfBytes = boldBytes, familyClass = d.familyClass)
              }
              l is PageComposerLayer.StampBox -> {
                val d = l.fontId?.let { fid -> availableFonts.firstOrNull { it.id == fid } } ?: selectedFont
                l.copy(customTtfBytes = fontCatalog.loadFontBytesForPdf(d, true), familyClass = d.familyClass)
              }
              else -> l
            }
          }
        }
      }
    if (onApplyComposedLayers != null) {
      onApplyComposedLayers(PageCompositionBatch(page1Based = page, layers = enriched))
    } else {
      enriched.filterIsInstance<PageComposerLayer.TextBox>().lastOrNull { !it.isErasePatch }
        ?.let { onConfirmSingle(it.toRichTextBoxSpec(page)) }
    }
  }

  suspend fun buildAutoPaginatedBatch(
    page: Int,
    base: PageComposerLayer.TextBox,
    availableFonts: List<EditorFontDescriptor>,
    selectedFont: EditorFontDescriptor,
    fontCatalog: PdfFontCatalogManager,
    alignment: com.nextscan.app.domain.model.ComposerTextAlignment,
    isBold: Boolean,
    isItalic: Boolean,
    coverRgb: Int,
    chunks: List<String>,
    linkStyle: Boolean,
    firstPageErasePatches: List<PageComposerLayer.TextBox> = emptyList(),
  ): com.nextscan.app.domain.model.AutoPaginatedTextBatch {
    val desc = availableFonts.firstOrNull { it.id == base.fontId } ?: selectedFont
    val (ttf, boldTtf) = withContext(Dispatchers.IO) { loadDualFontBytes(fontCatalog, desc, isBold, base.richSpans.isNotEmpty()) }
    val tpl =
      base.copy(
        alignment = alignment,
        isBold = isBold,
        isItalic = isItalic,
        coverRgb = coverRgb,
        customTtfBytes = ttf,
        customBoldTtfBytes = boldTtf,
        familyClass = desc.familyClass,
      )
    return com.nextscan.app.domain.model.AutoPaginatedTextBatch(page, tpl, chunks, linkStyle, firstPageErasePatches)
  }

  fun applySmartProfileToTextBox(
    box: PageComposerLayer.TextBox,
    prof: com.nextscan.app.data.ocr.DocumentSmartProfile,
  ): PageComposerLayer.TextBox =
    box.copy(
      fontId = prof.matchedFont.id,
      familyClass = prof.matchedFont.familyClass,
      fontSizePt = prof.dominantFontSizePt,
      lineSpacingMult = prof.dominantLineSpacingMult,
      charSpacingPt = prof.dominantCharSpacingPt,
      textRgb = prof.dominantInkRgb,
    )

  /**
   * Construye un bloque editable para un **párrafo completo** detectado del PDF, guardando su
   * `originBounds` para que moverlo o borrarlo limpie el original sin duplicarlo.
   */
  fun buildParagraphTextLayer(
    paragraph: com.nextscan.app.data.ocr.DetectedPdfParagraph,
    matchedFont: EditorFontDescriptor,
    coverRgb: Int,
  ): PageComposerLayer.TextBox {
    val bx = (paragraph.xNorm - 0.004f).coerceAtLeast(0.003f)
    val by = (paragraph.yNorm - 0.004f).coerceAtLeast(0.003f)
    val bw = (paragraph.widthNorm + 0.010f).coerceIn(0.06f, (0.995f - bx).coerceAtLeast(0.06f))
    val bh = (paragraph.heightNorm + 0.008f).coerceIn(0.02f, (0.95f - by).coerceAtLeast(0.02f))
    return PageComposerLayer.TextBox(
      xNorm = bx,
      yNorm = by,
      widthNorm = bw,
      heightNorm = bh,
      text = paragraph.text,
      fontId = matchedFont.id,
      familyClass = matchedFont.familyClass,
      fontSizePt = paragraph.fontSizePt,
      lineSpacingMult = paragraph.lineSpacingMultiplier,
      charSpacingPt = paragraph.charSpacingPt,
      wordSpacingPt = paragraph.wordSpacingPt,
      textRgb = paragraph.colorRgb,
      coverBackground = true,
      coverRgb = coverRgb,
      alignment = paragraph.alignment,
      isBold = paragraph.isBold,
      isItalic = paragraph.isItalic,
      originBounds = com.nextscan.app.domain.model.PdfOriginRect(bx, by, bw, bh),
    )
  }

  /**
   * Construye un único bloque de texto editable que abarca **todos** los renglones detectados de
   * la hoja en orden de lectura, heredando el perfil editorial de la página para mover, editar o
   * cambiar fuente/tamaño en bloque sin duplicar el texto original.
   */
  fun buildSelectAllTextLayer(
    detectedLines: List<com.nextscan.app.domain.model.DetectedPdfTextLine>,
    fallbackFont: EditorFontDescriptor,
    smartProfile: com.nextscan.app.data.ocr.DocumentSmartProfile?,
    coverRgb: Int,
  ): PageComposerLayer.TextBox? {
    if (detectedLines.isEmpty()) return null
    val ordered = detectedLines.sortedWith(compareBy({ it.yNorm }, { it.xNorm }))
    val minX = (ordered.minOf { it.xNorm } - 0.004f).coerceIn(0.005f, 0.85f)
    val minY = (ordered.minOf { it.yNorm } - 0.004f).coerceIn(0.005f, 0.85f)
    val maxX = (ordered.maxOf { it.xNorm + it.widthNorm } + 0.008f).coerceAtMost(0.992f)
    val maxY = (ordered.maxOf { it.yNorm + it.heightNorm } + 0.008f).coerceAtMost(0.975f)
    val bw = (maxX - minX).coerceIn(0.18f, (0.992f - minX).coerceAtLeast(0.18f))
    val bh = (maxY - minY).coerceIn(0.06f, (0.975f - minY).coerceAtLeast(0.06f))
    val font = smartProfile?.matchedFont ?: fallbackFont
    return PageComposerLayer.TextBox(
      xNorm = minX,
      yNorm = minY,
      widthNorm = bw,
      heightNorm = bh,
      text = ordered.joinToString("\n") { it.text },
      fontId = font.id,
      familyClass = font.familyClass,
      fontSizePt = smartProfile?.dominantFontSizePt ?: ordered.first().fontSizePt,
      lineSpacingMult = smartProfile?.dominantLineSpacingMult ?: 1.25f,
      charSpacingPt = smartProfile?.dominantCharSpacingPt ?: 0f,
      textRgb = smartProfile?.dominantInkRgb ?: ordered.first().colorRgb,
      coverBackground = true,
      coverRgb = coverRgb,
      isBold = smartProfile?.dominantIsBold ?: false,
      originBounds = com.nextscan.app.domain.model.PdfOriginRect(minX, minY, bw, bh),
    )
  }

  /** Crea un nuevo cuadro de texto adaptado al perfil del PDF existente o limpio en documento nuevo. */
  fun createAdaptedTextBox(
    layerCount: Int,
    selectedFont: EditorFontDescriptor,
    activeTextLayer: PageComposerLayer.TextBox?,
    smartProfile: com.nextscan.app.data.ocr.DocumentSmartProfile?,
    isNewBlankDocument: Boolean,
  ): PageComposerLayer.TextBox {
    val sp = if (isNewBlankDocument) 1.25f else (activeTextLayer?.lineSpacingMult ?: smartProfile?.dominantLineSpacingMult ?: 1.25f)
    val ink = if (isNewBlankDocument) 0x111114 else (activeTextLayer?.textRgb ?: smartProfile?.dominantInkRgb ?: 0x111114)
    val pt = if (isNewBlankDocument) 12f else (activeTextLayer?.fontSizePt ?: smartProfile?.dominantFontSizePt ?: 11.5f)
    return createAddedTextBox(layerCount, selectedFont, pt, isNewBlankDocument, sp, ink)
  }
}
