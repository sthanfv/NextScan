package com.nextscan.app.data.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nextscan.app.data.pdf.PdfRawObjectCodec
import com.nextscan.app.data.pdf.PdfRawObjectParserHelpers
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Detector puro Kotlin de imágenes, sellos y emblemas XObject (`/Subtype /Image`) embebidos en una
 * página PDF, con seguimiento ligero de la matriz de transformación gráfica (`q`, `Q`, `cm`, `Do`).
 * - Ignora fondos escaneados de página completa (`> 85 %` del área) para evitar falsos positivos.
 * - Identifica formato real (`JPEG`, `PNG/Flate`, `JPEG2000`, `TIFF/FAX`, `JBIG2`), presencia de
 *   `/SMask` y margen seguro de reescalado.
 * - Extrae bytes JPEG directos cuando están disponibles o recorta desde `renderedPageBitmap` como respaldo.
 */
object PdfEmbeddedImageDetector {

  private const val MAX_INFLATED_CONTENT_BYTES = 4 * 1024 * 1024
  private const val MAX_OBJECTS_PER_PAGE = 48
  private const val MIN_SIDE_NORM = 0.022f
  private const val FULL_PAGE_COVERAGE = 0.85f

  private data class Matrix2D(
    val a: Double = 1.0,
    val b: Double = 0.0,
    val c: Double = 0.0,
    val d: Double = 1.0,
    val e: Double = 0.0,
    val f: Double = 0.0,
  ) {
    /** Multiplica `newM × this` siguiendo la convención matricial posfija de ISO 32000-1 (`cm`). */
    fun preConcat(m: Matrix2D): Matrix2D =
      Matrix2D(
        a = m.a * a + m.b * c,
        b = m.a * b + m.b * d,
        c = m.c * a + m.d * c,
        d = m.c * b + m.d * d,
        e = m.e * a + m.f * c + e,
        f = m.e * b + m.f * d + f,
      )

    fun mapPoint(x: Double, y: Double): Pair<Double, Double> = (a * x + c * y + e) to (b * x + d * y + f)
  }

  private data class XObjectMeta(
    val objNum: Int,
    val pixelWidth: Int,
    val pixelHeight: Int,
    val formatLabel: String,
    val isJpeg: Boolean,
    val hasAlphaMask: Boolean,
    val streamBytes: ByteArray?,
  )

  /** Detecta todos los sellos, logotipos e imágenes incrustados dentro de [page1Based]. */
  fun detectImagesOnPage(
    pdfBytes: ByteArray,
    page1Based: Int,
    renderedPageBitmap: Bitmap? = null,
  ): List<DetectedPdfImageObject> {
    if (pdfBytes.size < 16 || page1Based <= 0) return emptyList()
    return runCatching {
      val info = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
      val byNum = info.objects.associateBy { it.objNum }
      val orderedPages = collectOrderedPageObjects(byNum, info.rootRef)
      val pageObj = orderedPages.getOrNull(page1Based - 1) ?: return emptyList()
      val (x0, y0, pageW, pageH) = resolvePageBox(pageObj.headerPart, byNum)
      val xObjectRefs = resolveXObjectMap(pageObj.headerPart, byNum)
      if (xObjectRefs.isEmpty()) return emptyList()
      val contentText = readPageContentsText(pageObj.headerPart, byNum)
      if (contentText.isBlank()) return emptyList()

      val rawFound = scanContentStreamForImages(contentText, xObjectRefs, byNum, x0, y0, pageW, pageH, renderedPageBitmap)
      deduplicateOverlapping(rawFound).take(MAX_OBJECTS_PER_PAGE)
    }.getOrDefault(emptyList())
  }

  /** Recorta de forma segura la región normalizada del bitmap renderizado como imagen PNG reutilizable. */
  fun cropBitmapRegionAsPng(
    bitmap: Bitmap?,
    xNorm: Float,
    yNorm: Float,
    widthNorm: Float,
    heightNorm: Float,
  ): ByteArray? {
    val bmp = bitmap?.takeIf { !it.isRecycled && it.width >= 32 && it.height >= 32 } ?: return null
    val left = (xNorm * bmp.width).toInt().coerceIn(0, bmp.width - 2)
    val top = (yNorm * bmp.height).toInt().coerceIn(0, bmp.height - 2)
    val cropW = (widthNorm * bmp.width).toInt().coerceIn(2, bmp.width - left)
    val cropH = (heightNorm * bmp.height).toInt().coerceIn(2, bmp.height - top)
    return runCatching {
      val cropped = Bitmap.createBitmap(bmp, left, top, cropW, cropH)
      try {
        val out = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
      } finally {
        if (cropped !== bmp) cropped.recycle()
      }
    }.getOrNull()
  }

  /** Resuelve los bytes listos para mover/reemplazar una capa `ImageBox` a partir del objeto detectado. */
  fun resolveEditableImageBytes(obj: DetectedPdfImageObject, renderedPageBitmap: Bitmap?): ByteArray? {
    val direct = obj.extractedBytes?.takeIf { bytes ->
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
      opts.outWidth > 0 && opts.outHeight > 0
    }
    if (direct != null) return direct
    return cropBitmapRegionAsPng(renderedPageBitmap, obj.xNorm, obj.yNorm, obj.widthNorm, obj.heightNorm)
  }

  private fun collectOrderedPageObjects(
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    rootRef: String?,
  ): List<PdfRawObjectCodec.ParsedPdfObject> {
    val rootObj = parseRefNum(rootRef)?.let { byNum[it] }
    val pagesRef = rootObj?.headerPart?.let { Regex("""/Pages\s+(\d+)\s+\d+\s+R""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
    val visited = HashSet<Int>()
    val result = ArrayList<PdfRawObjectCodec.ParsedPdfObject>()
    fun walk(nodeNum: Int) {
      if (!visited.add(nodeNum)) return
      val node = byNum[nodeNum] ?: return
      val h = node.headerPart
      if (Regex("""/Type\s*/Pages\b""").containsMatchIn(h)) {
        Regex("""(\d+)\s+\d+\s+R""").findAll(extractArraySlice(h, "Kids").orEmpty()).forEach { m ->
          m.groupValues[1].toIntOrNull()?.let(::walk)
        }
      } else if (Regex("""/Type\s*/Page\b""").containsMatchIn(h)) {
        result += node
      }
    }
    if (pagesRef != null) walk(pagesRef)
    if (result.isEmpty()) {
      byNum.values.forEach { obj ->
        if (Regex("""/Type\s*/Page\b(?!s)""").containsMatchIn(obj.headerPart)) result += obj
      }
    }
    return result
  }

  private fun resolvePageBox(pageHeader: String, byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>): DoubleArray {
    var raw = extractBoxValues(pageHeader, "CropBox") ?: extractBoxValues(pageHeader, "MediaBox")
    if (raw == null) {
      val parentNum = Regex("""/Parent\s+(\d+)\s+\d+\s+R""").find(pageHeader)?.groupValues?.get(1)?.toIntOrNull()
      val parentH = parentNum?.let { byNum[it]?.headerPart }
      if (parentH != null) raw = extractBoxValues(parentH, "CropBox") ?: extractBoxValues(parentH, "MediaBox")
    }
    val box = raw ?: doubleArrayOf(0.0, 0.0, 595.0, 842.0)
    val w = (box[2] - box[0]).coerceAtLeast(72.0)
    val h = (box[3] - box[1]).coerceAtLeast(72.0)
    return doubleArrayOf(box[0], box[1], w, h)
  }

  private fun extractBoxValues(header: String, key: String): DoubleArray? {
    val slice = extractArraySlice(header, key) ?: return null
    val nums = Regex("""-?\d+(?:\.\d+)?""").findAll(slice).mapNotNull { it.value.toDoubleOrNull() }.toList()
    if (nums.size < 4) return null
    val x0 = min(nums[0], nums[2])
    val y0 = min(nums[1], nums[3])
    val x1 = max(nums[0], nums[2])
    val y1 = max(nums[1], nums[3])
    return doubleArrayOf(x0, y0, x1, y1)
  }

  private fun resolveXObjectMap(
    pageHeader: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): Map<String, XObjectMeta> {
    val resSlice = extractResourcesDict(pageHeader, byNum) ?: return emptyMap()
    val xObjIdx = resSlice.indexOf("/XObject")
    if (xObjIdx < 0) return emptyMap()
    val afterKey = PdfRawObjectParserHelpers.skipWs(resSlice, xObjIdx + 8)
    val xObjDict =
      if (resSlice.startsWith("<<", afterKey)) {
        val end = PdfRawObjectParserHelpers.findBalancedDictEnd(resSlice, afterKey)
        if (end > afterKey) resSlice.substring(afterKey, end) else ""
      } else {
        Regex("""(\d+)\s+\d+\s+R""").find(resSlice.substring(afterKey))?.groupValues?.get(1)?.toIntOrNull()
          ?.let { byNum[it]?.headerPart }.orEmpty()
      }
    val map = LinkedHashMap<String, XObjectMeta>()
    Regex("""/([A-Za-z0-9_.+-]+)\s+(\d+)\s+\d+\s+R""").findAll(xObjDict).forEach { m ->
      val name = m.groupValues[1]
      val num = m.groupValues[2].toIntOrNull() ?: return@forEach
      val target = byNum[num] ?: return@forEach
      if (Regex("""/Subtype\s*/Image\b""").containsMatchIn(target.headerPart)) {
        val pw = PdfRawObjectParserHelpers.extractIntField(target.headerPart, "Width") ?: 0
        val ph = PdfRawObjectParserHelpers.extractIntField(target.headerPart, "Height") ?: 0
        val filter = Regex("""/Filter\s*(?:\[?\s*/([A-Za-z0-9]+))""").find(target.headerPart)?.groupValues?.get(1).orEmpty()
        val (fmt, isJpg) = classifyPdfImageFilterFormat(filter)
        val hasMask = target.headerPart.contains("/SMask") || target.headerPart.contains("/Mask")
        map[name] = XObjectMeta(num, pw, ph, fmt, isJpg, hasMask, target.streamBytes)
      }
    }
    return map
  }

  private fun extractResourcesDict(pageHeader: String, byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>): String? {
    val idx = pageHeader.indexOf("/Resources")
    if (idx >= 0) {
      val after = PdfRawObjectParserHelpers.skipWs(pageHeader, idx + 10)
      if (pageHeader.startsWith("<<", after)) {
        val end = PdfRawObjectParserHelpers.findBalancedDictEnd(pageHeader, after)
        if (end > after) return pageHeader.substring(after, end)
      }
      Regex("""(\d+)\s+\d+\s+R""").find(pageHeader.substring(after))?.groupValues?.get(1)?.toIntOrNull()
        ?.let { return byNum[it]?.headerPart }
    }
    val parentNum = Regex("""/Parent\s+(\d+)\s+\d+\s+R""").find(pageHeader)?.groupValues?.get(1)?.toIntOrNull()
    return parentNum?.let { byNum[it]?.headerPart }?.let { extractResourcesDict(it, byNum) }
  }

  private fun readPageContentsText(pageHeader: String, byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>): String {
    val arraySlice = extractArraySlice(pageHeader, "Contents")
    val refs =
      if (arraySlice != null) {
        Regex("""(\d+)\s+\d+\s+R""").findAll(arraySlice).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
      } else {
        Regex("""/Contents\s+(\d+)\s+\d+\s+R""").find(pageHeader)?.groupValues?.get(1)?.toIntOrNull()?.let(::listOf).orEmpty()
      }
    val sb = StringBuilder()
    for (num in refs) {
      val obj = byNum[num] ?: continue
      val raw = obj.streamBytes ?: continue
      val decoded =
        if (obj.headerPart.contains("/FlateDecode")) inflateBounded(raw)
        else raw
      if (decoded != null) {
        sb.append(String(decoded, Charsets.ISO_8859_1)).append('\n')
      }
      if (sb.length > MAX_INFLATED_CONTENT_BYTES) break
    }
    return sb.toString()
  }

  private fun scanContentStreamForImages(
    stream: String,
    xObjects: Map<String, XObjectMeta>,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    boxX0: Double,
    boxY0: Double,
    pageW: Double,
    pageH: Double,
    renderedBmp: Bitmap?,
  ): List<DetectedPdfImageObject> {
    val found = ArrayList<DetectedPdfImageObject>()
    val stack = ArrayDeque<Matrix2D>()
    var ctm = Matrix2D()
    val nums = ArrayDeque<Double>()
    var lastName: String? = null
    val tokenRegex = Regex("""-?\d+(?:\.\d+)?|/[A-Za-z0-9_.+-]+|\bq\b|\bQ\b|\bcm\b|\bDo\b""")

    tokenRegex.findAll(stream).forEach { m ->
      val tok = m.value
      when {
        tok == "q" -> stack.addLast(ctm)
        tok == "Q" -> if (stack.isNotEmpty()) ctm = stack.removeLast()
        tok == "cm" -> {
          if (nums.size >= 6) {
            val vals = List(6) { nums.removeLast() }.reversed()
            ctm = ctm.preConcat(Matrix2D(vals[0], vals[1], vals[2], vals[3], vals[4], vals[5]))
          }
          nums.clear()
        }
        tok == "Do" -> {
          val name = lastName
          if (name != null) {
            val meta = xObjects[name]
            if (meta != null) {
              buildDetectedImage(meta, name, ctm, boxX0, boxY0, pageW, pageH, renderedBmp, found.size)?.let(found::add)
            }
          }
          lastName = null
          nums.clear()
        }
        tok.startsWith("/") -> lastName = tok.drop(1)
        else -> {
          tok.toDoubleOrNull()?.let { d ->
            nums.addLast(d)
            if (nums.size > 12) nums.removeFirst()
          }
        }
      }
    }
    return found.takeIf { it.isNotEmpty() || byNum.isEmpty() } ?: emptyList()
  }

  private fun buildDetectedImage(
    meta: XObjectMeta,
    name: String,
    ctm: Matrix2D,
    boxX0: Double,
    boxY0: Double,
    pageW: Double,
    pageH: Double,
    renderedBmp: Bitmap?,
    index: Int,
  ): DetectedPdfImageObject? {
    val corners = listOf(ctm.mapPoint(0.0, 0.0), ctm.mapPoint(1.0, 0.0), ctm.mapPoint(1.0, 1.0), ctm.mapPoint(0.0, 1.0))
    val minX = corners.minOf { it.first }
    val maxX = corners.maxOf { it.first }
    val minY = corners.minOf { it.second }
    val maxY = corners.maxOf { it.second }
    val xn = ((minX - boxX0) / pageW).toFloat().coerceIn(0f, 0.98f)
    val wn = ((maxX - minX) / pageW).toFloat().coerceIn(0f, 1f - xn)
    val yn = (1.0 - (maxY - boxY0) / pageH).toFloat().coerceIn(0f, 0.98f)
    val hn = ((maxY - minY) / pageH).toFloat().coerceIn(0f, 1f - yn)
    if (wn < MIN_SIDE_NORM || hn < MIN_SIDE_NORM) return null
    if (wn * hn > FULL_PAGE_COVERAGE) return null

    val aspect = (wn / hn.coerceAtLeast(0.01f))
    val kind =
      when {
        meta.hasAlphaMask || (wn <= 0.38f && hn <= 0.34f && aspect in 0.45f..2.2f) -> PdfEmbeddedObjectKind.SEAL_OR_LOGO
        aspect > 4.2f || aspect < 0.2f -> PdfEmbeddedObjectKind.GRAPHIC_BAND
        else -> PdfEmbeddedObjectKind.IMAGE
      }
    val effectiveDpi = if (wn > 0.01f && meta.pixelWidth > 0) meta.pixelWidth / (wn * 8.27f) else 150f
    val safeRescale = effectiveDpi >= 130f
    val maxSafeZoom = (effectiveDpi / 96f).coerceIn(1.0f, 4.0f)
    val directBytes = if (meta.isJpeg && meta.streamBytes != null && meta.streamBytes.size <= 4 * 1024 * 1024) meta.streamBytes else null
    val fallbackCrop = if (directBytes == null && renderedBmp != null) cropBitmapRegionAsPng(renderedBmp, xn, yn, wn, hn) else null
    return DetectedPdfImageObject(
      id = "pdf_img_${meta.objNum}_$index",
      resourceName = name,
      xNorm = xn,
      yNorm = yn,
      widthNorm = wn,
      heightNorm = hn,
      pixelWidth = meta.pixelWidth,
      pixelHeight = meta.pixelHeight,
      formatLabel = meta.formatLabel,
      kind = kind,
      hasAlphaMask = meta.hasAlphaMask,
      safeToRescale = safeRescale,
      maxSafeZoom = ((maxSafeZoom * 10f).toInt() / 10f),
      extractedBytes = directBytes ?: fallbackCrop,
    )
  }

  private fun deduplicateOverlapping(list: List<DetectedPdfImageObject>): List<DetectedPdfImageObject> {
    val out = ArrayList<DetectedPdfImageObject>(list.size)
    for (item in list) {
      val dup = out.any {
        abs(it.xNorm - item.xNorm) < 0.01f && abs(it.yNorm - item.yNorm) < 0.01f &&
          abs(it.widthNorm - item.widthNorm) < 0.01f && abs(it.heightNorm - item.heightNorm) < 0.01f
      }
      if (!dup) out += item
    }
    return out
  }

  private fun extractArraySlice(header: String, key: String): String? {
    val idx = header.indexOf("/$key")
    if (idx < 0) return null
    val open = header.indexOf('[', idx + key.length + 1)
    if (open < 0 || open - idx > 24) return null
    val close = header.indexOf(']', open + 1)
    return if (close > open) header.substring(open + 1, close) else null
  }

  private fun parseRefNum(ref: String?): Int? =
    ref?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.toIntOrNull()

  private fun inflateBounded(data: ByteArray): ByteArray? {
    val inflater = Inflater()
    return runCatching {
      inflater.setInput(data)
      val out = ByteArrayOutputStream()
      val buf = ByteArray(8192)
      while (!inflater.finished()) {
        val count = inflater.inflate(buf)
        if (count == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) break
        } else {
          out.write(buf, 0, count)
          if (out.size() > MAX_INFLATED_CONTENT_BYTES) break
        }
      }
      out.toByteArray()
    }.getOrNull().also { inflater.end() }
  }
}
