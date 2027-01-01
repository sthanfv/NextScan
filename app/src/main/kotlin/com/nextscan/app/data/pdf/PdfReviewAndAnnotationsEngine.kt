package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import com.nextscan.app.domain.model.PdfExtractedImageItem
import com.nextscan.app.domain.model.PdfReviewAnnotationSpec
import com.nextscan.app.domain.model.PdfReviewMarkupType
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Motor puro Kotlin de la **Fase 3 — Revisión y Extracción PDF**:
 * - Inyecta anotaciones estándar ISO 32000-1 (`/Underline`, `/StrikeOut`, `/Text` nota adhesiva,
 *   y `/Ink` dibujo vectorial libre) sin rasterizar la página.
 * - Extrae en masa todas las imágenes incrustadas (`/Subtype /Image`) y las empaqueta en `.zip`.
 */
object PdfReviewAndAnnotationsEngine {

  private const val MAX_EXTRACTED_IMAGES = 120
  private const val MAX_RAW_PIXELS = 6_000_000L
  private const val MAX_INFLATE_IMAGE_BYTES = 24 * 1024 * 1024
  private const val MAX_INPUT_PDF_BYTES = 64 * 1024 * 1024
  private val ANNOTS_INLINE_REGEX = Regex("""/Annots\s*\[([^]]*)]""", RegexOption.DOT_MATCHES_ALL)
  private val XOBJECT_REF_REGEX = Regex("""/XObject\s+(\d+)\s+\d+\s+R""")
  private val XOBJECT_INLINE_REGEX = Regex("""/XObject\s*<<([^>]*)>>""", RegexOption.DOT_MATCHES_ALL)
  private val REF_ENTRY_REGEX = Regex("""/([^\s/\[\]<>()]+)\s+(\d+)\s+\d+\s+R""")

  /** Inyecta una anotación de revisión o dibujo libre `/Ink` en la página indicada (1-based). */
  fun applyReviewAnnotation(pdfBytes: ByteArray, spec: PdfReviewAnnotationSpec): Result<ByteArray> =
    runCatching {
      require(pdfBytes.isNotEmpty() && pdfBytes.size <= MAX_INPUT_PDF_BYTES) {
        "El archivo PDF está vacío o supera el tamaño seguro para anotación."
      }
      val trailer = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
      val unpacked = PdfRawObjectCodec.unpackObjectStreams(trailer.objects)
      val byNum = unpacked.associateBy { it.objNum }
      val orderedPages = PdfPageTreeNavigator.collectOrderedPageObjects(byNum, trailer.rootRef)
      val pageObj = orderedPages.getOrNull(spec.page1Based - 1)
        ?: throw IllegalArgumentException("La página ${spec.page1Based} no existe en el documento.")

      val box =
        PdfPageTreeNavigator.findInheritedValue(pageObj.headerPart, byNum) { h ->
          PdfPageTreeNavigator.extractBoxValues(h, "CropBox") ?: PdfPageTreeNavigator.extractBoxValues(h, "MediaBox")
        } ?: doubleArrayOf(0.0, 0.0, 595.0, 842.0)
      val pageX0 = minOf(box[0], box[2])
      val pageY0 = minOf(box[1], box[3])
      val pageW = kotlin.math.abs(box[2] - box[0]).coerceAtLeast(72.0)
      val pageH = kotlin.math.abs(box[3] - box[1]).coerceAtLeast(72.0)

      val maxId = unpacked.maxOfOrNull { it.objNum } ?: 1
      val annotId = maxId + 1
      val annotDict = buildAnnotationDict(spec, pageX0, pageY0, pageW, pageH)

      val raw = String(pdfBytes, Charsets.ISO_8859_1)
      val xrefIdx = Regex("""(?m)^xref\r?\n""").findAll(raw).lastOrNull()?.range?.first ?: raw.length
      var body = raw.substring(0, xrefIdx)
      val pageRegex = Regex("""(?m)^${pageObj.objNum}\s+\d+\s+obj\b(.*?)endobj""", RegexOption.DOT_MATCHES_ALL)
      val match = pageRegex.find(body) ?: throw IllegalStateException("No se pudo localizar el objeto de la página.")
      val oldPage = match.groupValues[1]
      val annotsMatch = ANNOTS_INLINE_REGEX.find(oldPage)
      val newPage =
        when {
          annotsMatch != null ->
            oldPage.replaceRange(annotsMatch.range, "/Annots [${annotsMatch.groupValues[1].trim()} $annotId 0 R]")
          oldPage.contains(">>") ->
            oldPage.replaceFirst(">>", " /Annots [$annotId 0 R] >>")
          else -> oldPage
        }
      body = body.replaceRange(match.range, "${pageObj.objNum} 0 obj${newPage}endobj")
      val annotObj = "$annotId 0 obj\n$annotDict\nendobj\n"
      val rootId = trailer.rootRef?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.toIntOrNull() ?: 1
      PdfRepairEngine.rebuildCleanXref((body + annotObj).toByteArray(Charsets.ISO_8859_1), overrideRootId = rootId)
    }

  /** Extrae todas las imágenes incrustadas (`/Subtype /Image`) del documento PDF. */
  fun extractAllEmbeddedImages(pdfBytes: ByteArray): Result<List<PdfExtractedImageItem>> =
    runCatching {
      require(pdfBytes.isNotEmpty()) { "El archivo PDF está vacío." }
      val trailer = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
      val unpacked = PdfRawObjectCodec.unpackObjectStreams(trailer.objects)
      val byNum = unpacked.associateBy { it.objNum }
      val orderedPages = PdfPageTreeNavigator.collectOrderedPageObjects(byNum, trailer.rootRef)
      val seenObjNums = HashSet<Int>()
      val results = mutableListOf<PdfExtractedImageItem>()
      var idx = 1

      orderedPages.forEachIndexed { pageIdx, pageObj ->
        if (results.size >= MAX_EXTRACTED_IMAGES) return@forEachIndexed
        val xObjDict = resolveXObjectDict(pageObj.headerPart, byNum) ?: return@forEachIndexed
        for (m in REF_ENTRY_REGEX.findAll(xObjDict)) {
          if (results.size >= MAX_EXTRACTED_IMAGES) break
          val objNum = m.groupValues[2].toIntOrNull() ?: continue
          if (!seenObjNums.add(objNum)) continue
          val obj = byNum[objNum] ?: continue
          if (!Regex("""/Subtype\s*/Image\b""").containsMatchIn(obj.headerPart)) continue
          val stream = obj.streamBytes ?: continue
          val w = PdfRawObjectParserHelpers.extractIntField(obj.headerPart, "Width") ?: continue
          val h = PdfRawObjectParserHelpers.extractIntField(obj.headerPart, "Height") ?: continue
          if (w <= 0 || h <= 0 || w.toLong() * h.toLong() > MAX_RAW_PIXELS) continue
          val encoded = decodeImageStream(obj.headerPart, stream, w, h) ?: continue
          results += PdfExtractedImageItem(idx++, objNum, pageIdx + 1, w, h, encoded.first, encoded.second)
        }
      }
      results
    }

  /** Empaqueta una lista de imágenes extraídas en un archivo `.zip` seguro. */
  fun buildImagesZipBytes(images: List<PdfExtractedImageItem>): Result<ByteArray> =
    runCatching {
      require(images.isNotEmpty()) { "No hay imágenes incrustadas para exportar." }
      val bos = ByteArrayOutputStream()
      ZipOutputStream(bos).use { zip ->
        images.forEach { img ->
          val entryName = String.format(Locale.US, "pagina_%02d_img_%02d.%s", img.page1Based, img.index, img.extension)
          zip.putNextEntry(ZipEntry(entryName))
          zip.write(img.bytes)
          zip.closeEntry()
        }
      }
      bos.toByteArray()
    }

  private fun buildAnnotationDict(
    spec: PdfReviewAnnotationSpec,
    pageX0: Double,
    pageY0: Double,
    pageW: Double,
    pageH: Double,
  ): String {
    val c = String.format(Locale.US, "[%.3f %.3f %.3f]", spec.colorRgb.first, spec.colorRgb.second, spec.colorRgb.third)
    val note = LocalPdfStreamBuilder.pdfWinAnsiLiteral(spec.noteText.trim().take(1200))
    return when (spec.type) {
      PdfReviewMarkupType.UNDERLINE, PdfReviewMarkupType.STRIKEOUT -> {
        val x1 = pageX0 + spec.xNorm.coerceIn(0f, 0.96f) * pageW
        val x2 = pageX0 + (spec.xNorm + spec.widthNorm).coerceIn(0.04f, 1f) * pageW
        val yTop = pageY0 + (1f - spec.yNorm.coerceIn(0f, 0.98f)) * pageH
        val yBot = (yTop - spec.heightNorm.coerceIn(0.015f, 0.35f) * pageH).coerceAtLeast(pageY0)
        val subtype = if (spec.type == PdfReviewMarkupType.UNDERLINE) "Underline" else "StrikeOut"
        val rect = fmtRect(x1, yBot, x2, yTop)
        val quads = String.format(Locale.US, "[%.2f %.2f %.2f %.2f %.2f %.2f %.2f %.2f]", x1, yTop, x2, yTop, x1, yBot, x2, yBot)
        val extraContents = if (spec.noteText.isNotBlank()) " /Contents $note" else ""
        "<< /Type /Annot /Subtype /$subtype /Rect $rect /QuadPoints $quads /C $c /F 4$extraContents >>"
      }
      PdfReviewMarkupType.STICKY_NOTE -> {
        val x1 = pageX0 + spec.xNorm.coerceIn(0f, 0.95f) * pageW
        val yTop = pageY0 + (1f - spec.yNorm.coerceIn(0f, 0.95f)) * pageH
        val size = 24.0
        val rect = fmtRect(x1, (yTop - size).coerceAtLeast(pageY0), (x1 + size).coerceAtMost(pageX0 + pageW), yTop)
        "<< /Type /Annot /Subtype /Text /Name /Comment /Rect $rect /C $c /Open false /F 4 /Contents $note >>"
      }
      PdfReviewMarkupType.FREEHAND_INK -> {
        val validStrokes = spec.inkStrokes.filter { it.size >= 2 }
        require(validStrokes.isNotEmpty()) { "Dibuja al menos un trazo antes de guardar." }
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        val inkLists =
          validStrokes.joinToString(" ") { stroke ->
            val pts =
              stroke.joinToString(" ") { pt ->
                val px = pageX0 + pt.xNorm.coerceIn(0f, 1f) * pageW
                val py = pageY0 + (1f - pt.yNorm.coerceIn(0f, 1f)) * pageH
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py < minY) minY = py
                if (py > maxY) maxY = py
                String.format(Locale.US, "%.2f %.2f", px, py)
              }
            "[$pts]"
          }
        val pad = spec.strokeWidthPt.coerceIn(1f, 12f).toDouble() + 2.0
        val rect = fmtRect(minX - pad, minY - pad, maxX + pad, maxY + pad)
        val wStr = String.format(Locale.US, "%.2f", spec.strokeWidthPt.coerceIn(1f, 12f))
        "<< /Type /Annot /Subtype /Ink /Rect $rect /InkList [$inkLists] /BS << /W $wStr >> /C $c /F 4 >>"
      }
    }
  }

  private fun resolveXObjectDict(
    pageHeader: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): String? {
    val resources =
      PdfPageTreeNavigator.findInheritedValue(pageHeader, byNum) { h ->
        Regex("""/Resources\s*<<(.*)>>""", RegexOption.DOT_MATCHES_ALL).find(h)?.groupValues?.get(1)
          ?: Regex("""/Resources\s+(\d+)\s+\d+\s+R""").find(h)?.groupValues?.get(1)?.toIntOrNull()?.let { byNum[it]?.headerPart }
      } ?: return null
    return XOBJECT_REF_REGEX.find(resources)?.groupValues?.get(1)?.toIntOrNull()?.let { byNum[it]?.headerPart }
      ?: XOBJECT_INLINE_REGEX.find(resources)?.groupValues?.get(1)
  }

  private fun decodeImageStream(header: String, stream: ByteArray, w: Int, h: Int): Pair<String, ByteArray>? {
    if (header.contains("/DCTDecode")) {
      return "jpg" to stream
    }
    if (!header.contains("/FlateDecode")) return null
    val maxInflate = minOf(w.toLong() * h.toLong() * 4L + 1024L, MAX_INFLATE_IMAGE_BYTES.toLong()).toInt()
    val raw = inflateBounded(stream, maxInflate) ?: return null
    val isGray = header.contains("/DeviceGray")
    val bpc = PdfRawObjectParserHelpers.extractIntField(header, "BitsPerComponent") ?: 8
    if (bpc != 8) return null
    return runCatching {
      val pixels = IntArray(w * h)
      if (isGray && raw.size >= w * h) {
        for (i in pixels.indices) {
          val v = raw[i].toInt() and 0xFF
          pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
      } else if (!isGray && raw.size >= w * h * 3) {
        for (i in pixels.indices) {
          val base = i * 3
          val r = raw[base].toInt() and 0xFF
          val g = raw[base + 1].toInt() and 0xFF
          val b = raw[base + 2].toInt() and 0xFF
          pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
      } else {
        return null
      }
      val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      try {
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        "png" to out.toByteArray()
      } finally {
        bmp.recycle()
      }
    }.getOrNull()
  }

  private fun inflateBounded(data: ByteArray, maxBytes: Int): ByteArray? =
    runCatching {
      val inflater = Inflater()
      try {
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (!inflater.finished()) {
          val count = inflater.inflate(buf)
          if (count == 0) {
            if (inflater.needsInput() || inflater.needsDictionary()) break
          } else {
            total += count
            if (total > maxBytes) return null
            out.write(buf, 0, count)
          }
        }
        out.toByteArray()
      } finally {
        inflater.end()
      }
    }.getOrNull()

  private fun fmtRect(x1: Double, y1: Double, x2: Double, y2: Double): String =
    String.format(Locale.US, "[%.2f %.2f %.2f %.2f]", minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))
}
