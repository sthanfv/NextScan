package com.nextscan.app.data.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.pdf.PdfPageTreeNavigator
import com.nextscan.app.data.pdf.PdfRawObjectCodec
import com.nextscan.app.data.pdf.PdfRawObjectParserHelpers
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import kotlin.math.abs

/**
 * Detector puro Kotlin de imágenes, sellos y emblemas XObject (`/Subtype /Image` y `/Subtype /Form`
 * recursivo) embebidos en una página PDF, respetando `/Rotate`, `/CropBox` y `PdfContentStreamTokenizer`.
 */
object PdfEmbeddedImageDetector {

  private const val MAX_INFLATED_CONTENT_BYTES = 4 * 1024 * 1024
  private const val MAX_OBJECTS_PER_PAGE = 48
  private const val MAX_FORM_DEPTH = 4
  private const val MIN_SIDE_NORM = 0.022f
  private const val FULL_PAGE_COVERAGE = 0.85f

  private data class Matrix2D(
    val a: Double = 1.0, val b: Double = 0.0, val c: Double = 0.0,
    val d: Double = 1.0, val e: Double = 0.0, val f: Double = 0.0,
  ) {
    /** Multiplica `newM × this` siguiendo la convención matricial posfija de ISO 32000-1 (`cm`). */
    fun preConcat(m: Matrix2D): Matrix2D =
      Matrix2D(
        a = m.a * a + m.b * c, b = m.a * b + m.b * d,
        c = m.c * a + m.d * c, d = m.c * b + m.d * d,
        e = m.e * a + m.f * c + e, f = m.e * b + m.f * d + f,
      )

    fun mapPoint(x: Double, y: Double): Pair<Double, Double> = (a * x + c * y + e) to (b * x + d * y + f)
  }

  private sealed interface XObjectEntry {
    data class Image(
      val objNum: Int, val pixelWidth: Int, val pixelHeight: Int, val formatLabel: String,
      val isJpeg: Boolean, val hasAlphaMask: Boolean, val streamBytes: ByteArray?,
    ) : XObjectEntry

    data class Form(
      val objNum: Int, val headerPart: String, val matrix: Matrix2D, val streamBytes: ByteArray?,
    ) : XObjectEntry
  }

  private data class PageGeom(val x0: Double, val y0: Double, val w: Double, val h: Double, val rotateDeg: Int)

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
      val pageObj = PdfPageTreeNavigator.collectOrderedPageObjects(byNum, info.rootRef).getOrNull(page1Based - 1) ?: return emptyList()
      val geom = resolvePageGeom(pageObj.headerPart, byNum)
      val xObjects = resolveXObjectMap(pageObj.headerPart, byNum)
      if (xObjects.isEmpty()) return emptyList()
      val contentText = readPageContentsText(pageObj.headerPart, byNum)
      if (contentText.isBlank()) return emptyList()
      val found = ArrayList<DetectedPdfImageObject>()
      scanStream(contentText, xObjects, byNum, geom, renderedPageBitmap, Matrix2D(), emptySet(), 0, found)
      deduplicateOverlapping(found).take(MAX_OBJECTS_PER_PAGE)
    }.getOrDefault(emptyList())
  }

  /** Recorta de forma segura la región normalizada del bitmap renderizado como imagen PNG reutilizable. */
  fun cropBitmapRegionAsPng(
    bitmap: Bitmap?, xNorm: Float, yNorm: Float, widthNorm: Float, heightNorm: Float,
  ): ByteArray? {
    val bmp = bitmap?.takeIf { !it.isRecycled && it.width >= 32 && it.height >= 32 } ?: return null
    val left = (xNorm * bmp.width).toInt().coerceIn(0, bmp.width - 2)
    val top = (yNorm * bmp.height).toInt().coerceIn(0, bmp.height - 2)
    val cropW = (widthNorm * bmp.width).toInt().coerceIn(2, bmp.width - left)
    val cropH = (heightNorm * bmp.height).toInt().coerceIn(2, bmp.height - top)
    return runCatching {
      val cropped = Bitmap.createBitmap(bmp, left, top, cropW, cropH)
      try {
        ByteArrayOutputStream().also { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
      } finally {
        if (cropped !== bmp) cropped.recycle()
      }
    }.getOrNull()
  }

  /** Resuelve y valida por seguridad los bytes listos para mover/reemplazar una capa `ImageBox`. */
  fun resolveEditableImageBytes(obj: DetectedPdfImageObject, renderedPageBitmap: Bitmap?): ByteArray? {
    val direct =
      if (obj.hasAlphaMask && obj.formatLabel == "JPEG") {
        null
      } else {
        obj.extractedBytes?.takeIf { bytes ->
          DocumentSecurityValidator.validateImageBytes(bytes).isSuccess && run {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.outWidth > 0 && opts.outHeight > 0
          }
        }
      }
    return direct ?: cropBitmapRegionAsPng(renderedPageBitmap, obj.xNorm, obj.yNorm, obj.widthNorm, obj.heightNorm)
  }

  private fun resolvePageGeom(pageHeader: String, byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>): PageGeom {
    val box =
      PdfPageTreeNavigator.findInheritedValue(pageHeader, byNum) { h ->
        PdfPageTreeNavigator.extractBoxValues(h, "CropBox") ?: PdfPageTreeNavigator.extractBoxValues(h, "MediaBox")
      } ?: doubleArrayOf(0.0, 0.0, 595.0, 842.0)
    val rotRaw =
      PdfPageTreeNavigator.findInheritedValue(pageHeader, byNum) { h ->
        PdfRawObjectParserHelpers.extractIntField(h, "Rotate")
      } ?: 0
    return PageGeom(
      box[0], box[1], (box[2] - box[0]).coerceAtLeast(72.0), (box[3] - box[1]).coerceAtLeast(72.0),
      PdfPageTreeNavigator.normalizeRotationDeg(rotRaw),
    )
  }

  private fun resolveXObjectMap(
    header: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    depth: Int = 0,
  ): Map<String, XObjectEntry> {
    if (depth > PdfPageTreeNavigator.MAX_TREE_DEPTH) return emptyMap()
    val resSlice = extractResourcesDict(header, byNum, depth) ?: return emptyMap()
    val xObjIdx = resSlice.indexOf("/XObject")
    if (xObjIdx < 0) return emptyMap()
    val afterKey = PdfRawObjectParserHelpers.skipWs(resSlice, xObjIdx + 8)
    val xObjDict =
      if (resSlice.startsWith("<<", afterKey)) {
        val end = PdfRawObjectParserHelpers.findBalancedDictEnd(resSlice, afterKey)
        if (end > afterKey) resSlice.substring(afterKey, end) else ""
      } else {
        PdfPageTreeNavigator.ANCHORED_REF.find(resSlice.substring(afterKey))?.groupValues?.get(1)?.toIntOrNull()
          ?.let { byNum[it]?.headerPart }.orEmpty()
      }
    val map = LinkedHashMap<String, XObjectEntry>()
    Regex("""/([A-Za-z0-9_.+-]+)\s+(\d+)\s+\d+\s+R""").findAll(xObjDict).forEach { m ->
      val name = m.groupValues[1]
      val num = m.groupValues[2].toIntOrNull() ?: return@forEach
      val target = byNum[num] ?: return@forEach
      val th = target.headerPart
      if (Regex("""/Subtype\s*/Image\b""").containsMatchIn(th)) {
        val pw = PdfRawObjectParserHelpers.extractIntField(th, "Width") ?: 0
        val ph = PdfRawObjectParserHelpers.extractIntField(th, "Height") ?: 0
        val filter = Regex("""/Filter\s*(?:\[?\s*/([A-Za-z0-9]+))""").find(th)?.groupValues?.get(1).orEmpty()
        val (fmt, isJpg) = classifyPdfImageFilterFormat(filter)
        val hasMask = th.contains("/SMask") || th.contains("/Mask")
        map[name] = XObjectEntry.Image(num, pw, ph, fmt, isJpg, hasMask, target.streamBytes)
      } else if (Regex("""/Subtype\s*/Form\b""").containsMatchIn(th)) {
        map[name] = XObjectEntry.Form(num, th, parseFormMatrix(th), target.streamBytes)
      }
    }
    return map
  }

  private fun parseFormMatrix(header: String): Matrix2D {
    val slice = PdfPageTreeNavigator.extractArraySlice(header, "Matrix") ?: return Matrix2D()
    val v = Regex("""-?\d+(?:\.\d+)?""").findAll(slice).mapNotNull { it.value.toDoubleOrNull() }.toList()
    return if (v.size >= 6) Matrix2D(v[0], v[1], v[2], v[3], v[4], v[5]) else Matrix2D()
  }

  private fun extractResourcesDict(
    header: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    depth: Int = 0,
  ): String? {
    if (depth > PdfPageTreeNavigator.MAX_TREE_DEPTH) return null
    val idx = header.indexOf("/Resources")
    if (idx >= 0) {
      val after = PdfRawObjectParserHelpers.skipWs(header, idx + 10)
      if (header.startsWith("<<", after)) {
        val end = PdfRawObjectParserHelpers.findBalancedDictEnd(header, after)
        if (end > after) return header.substring(after, end)
      }
      PdfPageTreeNavigator.ANCHORED_REF.find(header.substring(after))?.groupValues?.get(1)?.toIntOrNull()
        ?.let { return byNum[it]?.headerPart }
    }
    val parentNum = Regex("""/Parent\s+(\d+)\s+\d+\s+R""").find(header)?.groupValues?.get(1)?.toIntOrNull()
    return parentNum?.let { byNum[it]?.headerPart }?.let { extractResourcesDict(it, byNum, depth + 1) }
  }

  private fun readPageContentsText(pageHeader: String, byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>): String {
    val arraySlice = PdfPageTreeNavigator.extractArraySlice(pageHeader, "Contents")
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
      val remaining = MAX_INFLATED_CONTENT_BYTES - sb.length
      if (remaining <= 0) break
      val decoded = if (obj.headerPart.contains("/FlateDecode")) inflateBounded(raw, remaining) else raw.takeIf { it.size <= remaining }
      if (decoded != null) sb.append(String(decoded, Charsets.ISO_8859_1)).append('\n')
    }
    return sb.toString()
  }

  private fun scanStream(
    stream: String,
    xObjects: Map<String, XObjectEntry>,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    geom: PageGeom,
    renderedBmp: Bitmap?,
    initialCtm: Matrix2D,
    visitedForms: Set<Int>,
    depth: Int,
    out: MutableList<DetectedPdfImageObject>,
  ) {
    val stack = ArrayDeque<Matrix2D>()
    var ctm = initialCtm
    val nums = ArrayDeque<Double>()
    var lastName: String? = null
    for (tok in PdfContentStreamTokenizer.tokenize(stream)) {
      when (tok) {
        is PdfContentToken.Name -> lastName = tok.value
        is PdfContentToken.Number -> {
          nums.addLast(tok.value)
          if (nums.size > 12) nums.removeFirst()
        }
        is PdfContentToken.Operator ->
          when (tok.value) {
            "q" -> stack.addLast(ctm)
            "Q" -> if (stack.isNotEmpty()) ctm = stack.removeLast()
            "cm" -> {
              if (nums.size >= 6) {
                val vals = List(6) { nums.removeLast() }.reversed()
                ctm = ctm.preConcat(Matrix2D(vals[0], vals[1], vals[2], vals[3], vals[4], vals[5]))
              }
              nums.clear()
            }
            "Do" -> {
              val name = lastName
              lastName = null
              nums.clear()
              if (name == null || out.size >= MAX_OBJECTS_PER_PAGE) continue
              when (val entry = xObjects[name]) {
                is XObjectEntry.Image -> buildDetectedImage(entry, name, ctm, geom, renderedBmp, out.size)?.let(out::add)
                is XObjectEntry.Form -> {
                  if (depth < MAX_FORM_DEPTH && entry.objNum !in visitedForms) {
                    val raw = entry.streamBytes ?: continue
                    val decoded = if (entry.headerPart.contains("/FlateDecode")) inflateBounded(raw) else raw.takeIf { it.size <= MAX_INFLATED_CONTENT_BYTES }
                    if (decoded != null) {
                      val formXObjs = resolveXObjectMap(entry.headerPart, byNum, depth + 1).ifEmpty { xObjects }
                      val formText = String(decoded, Charsets.ISO_8859_1)
                      scanStream(
                        formText, formXObjs, byNum, geom, renderedBmp,
                        ctm.preConcat(entry.matrix), visitedForms + entry.objNum, depth + 1, out,
                      )
                    }
                  }
                }
                null -> Unit
              }
            }
            else -> nums.clear()
          }
      }
    }
  }

  private fun mapCornerToVisualNorm(px: Double, py: Double, geom: PageGeom): Pair<Double, Double> {
    val ux = (px - geom.x0) / geom.w
    val uy = 1.0 - (py - geom.y0) / geom.h
    return when (geom.rotateDeg) {
      90 -> (1.0 - uy) to ux
      180 -> (1.0 - ux) to (1.0 - uy)
      270 -> uy to (1.0 - ux)
      else -> ux to uy
    }
  }

  private fun buildDetectedImage(
    meta: XObjectEntry.Image, name: String, ctm: Matrix2D, geom: PageGeom, renderedBmp: Bitmap?, index: Int,
  ): DetectedPdfImageObject? {
    val corners = listOf(ctm.mapPoint(0.0, 0.0), ctm.mapPoint(1.0, 0.0), ctm.mapPoint(1.0, 1.0), ctm.mapPoint(0.0, 1.0))
      .map { mapCornerToVisualNorm(it.first, it.second, geom) }
    val minX = corners.minOf { it.first }
    val maxX = corners.maxOf { it.first }
    val minY = corners.minOf { it.second }
    val maxY = corners.maxOf { it.second }
    val xn = minX.toFloat().coerceIn(0f, 0.98f)
    val yn = minY.toFloat().coerceIn(0f, 0.98f)
    val wn = (maxX - minX).toFloat().coerceIn(0f, 1f - xn)
    val hn = (maxY - minY).toFloat().coerceIn(0f, 1f - yn)
    if (wn < MIN_SIDE_NORM || hn < MIN_SIDE_NORM || wn * hn > FULL_PAGE_COVERAGE) return null

    val aspect = wn / hn.coerceAtLeast(0.01f)
    val kind =
      when {
        meta.hasAlphaMask || (wn <= 0.38f && hn <= 0.34f && aspect in 0.45f..2.2f) -> PdfEmbeddedObjectKind.SEAL_OR_LOGO
        aspect > 4.2f || aspect < 0.2f -> PdfEmbeddedObjectKind.GRAPHIC_BAND
        else -> PdfEmbeddedObjectKind.IMAGE
      }
    val visualPageWidthIn = (if (geom.rotateDeg == 90 || geom.rotateDeg == 270) geom.h else geom.w) / 72.0
    val effectiveDpi = if (wn > 0.01f && meta.pixelWidth > 0) (meta.pixelWidth / (wn * visualPageWidthIn)).toFloat() else 150f
    val maxSafeZoom = ((effectiveDpi / 96f).coerceIn(1.0f, 4.0f) * 10f).toInt() / 10f
    val directBytes =
      if (meta.isJpeg && !meta.hasAlphaMask && meta.streamBytes != null && meta.streamBytes.size <= MAX_INFLATED_CONTENT_BYTES) {
        meta.streamBytes
      } else {
        null
      }
    val fallbackCrop = if (directBytes == null && renderedBmp != null) cropBitmapRegionAsPng(renderedBmp, xn, yn, wn, hn) else null
    return DetectedPdfImageObject(
      id = "pdf_img_${meta.objNum}_$index", resourceName = name, xNorm = xn, yNorm = yn, widthNorm = wn, heightNorm = hn,
      pixelWidth = meta.pixelWidth, pixelHeight = meta.pixelHeight, formatLabel = meta.formatLabel, kind = kind,
      hasAlphaMask = meta.hasAlphaMask, safeToRescale = effectiveDpi >= 130f, maxSafeZoom = maxSafeZoom,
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

  private fun inflateBounded(data: ByteArray, maxBytes: Int = MAX_INFLATED_CONTENT_BYTES): ByteArray? {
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
          if (out.size() + count > maxBytes) return@runCatching null
          out.write(buf, 0, count)
        }
      }
      out.toByteArray()
    }.getOrNull().also { inflater.end() }
  }
}
