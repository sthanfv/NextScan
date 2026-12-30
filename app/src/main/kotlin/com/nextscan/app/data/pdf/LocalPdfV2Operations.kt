package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.nextscan.app.domain.model.OcrWordBoxSpec
import com.nextscan.app.domain.model.PdfRedactionRect
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Operaciones estructurales PDF v2.0.0 en Kotlin puro (paridad total con `pdf_searchable_redact.rs`):
 * - Incrustación de capa invisible de texto OCR (`3 Tr`) para PDFs buscables.
 * - Censura irreversible (redacción destructiva): quema bloques negros sobre píxeles escaneados
 *   y purga físicamente los operadores de texto subyacentes en PDFs digitales.
 * - Delega el saneamiento de Modo Lectura Segura a [LocalPdfSanitizer].
 */
object LocalPdfV2Operations {

  fun sanitizeActivePdfContent(pdfBytes: ByteArray): Result<ByteArray> =
    LocalPdfSanitizer.sanitizeActivePdfContent(pdfBytes)

  /** Incrusta una capa invisible de texto OCR (`3 Tr`) sobre la página indicada de un PDF existente. */
  fun embedInvisibleOcrLayerOnPdf(
    pdfBytes: ByteArray,
    page1Based: Int,
    words: List<OcrWordBoxSpec>,
  ): Result<ByteArray> =
    runCatching {
      require(pdfBytes.size >= 14 && String(pdfBytes.copyOfRange(0, minOf(1024, pdfBytes.size))).contains("%PDF-")) {
        "El documento no tiene una cabecera PDF válida."
      }
      if (words.isEmpty()) return@runCatching pdfBytes
      val raw = String(pdfBytes, Charsets.ISO_8859_1)
      val pageMatches = findPageObjects(raw)
      require(page1Based in 1..pageMatches.size) {
        "La página $page1Based está fuera de rango (el PDF tiene ${pageMatches.size} páginas)."
      }
      val targetPage = pageMatches[page1Based - 1]
      val (pageW, pageH) = parseMediaBox(targetPage.dict)
      val ocrStreamOps = buildInvisibleOcrOps(words, pageW, pageH)
      if (ocrStreamOps.isEmpty()) return@runCatching pdfBytes
      injectStreamIntoPage(pdfBytes, targetPage.objNum, ocrStreamOps)
    }

  /** Aplica censura irreversible (redacción destructiva) en las zonas indicadas. */
  fun redactRegionsDestructivelyOnPdf(
    cacheDir: File,
    pdfBytes: ByteArray,
    page1Based: Int,
    rects: List<PdfRedactionRect>,
  ): Result<ByteArray> =
    runCatching {
      require(rects.isNotEmpty()) { "Selecciona al menos una zona para aplicar censura irreversible." }
      val validRects = rects.filter { it.widthNorm >= 0.005f && it.heightNorm >= 0.005f }
      require(validRects.isNotEmpty()) { "Las zonas de censura están fuera de los márgenes válidos." }
      val burnedPdf = tryBurnedBitmapRedaction(cacheDir, pdfBytes, page1Based, validRects)
      if (burnedPdf != null) return@runCatching burnedPdf
      redactDigitalPdfStreams(pdfBytes, page1Based, validRects)
    }

  private fun buildInvisibleOcrOps(words: List<OcrWordBoxSpec>, pageW: Float, pageH: Float): ByteArray {
    val sb = StringBuilder(words.size * 48 + 32)
    sb.append("q\nBT\n3 Tr\n")
    for (word in words) {
      val clean = word.text.filter { !it.isISOControl() }.trim().take(128)
      if (clean.isEmpty()) continue
      val targetW = (pageW * word.widthNorm.coerceIn(0.004f, 1f)).coerceAtLeast(2f)
      val targetH = (pageH * word.heightNorm.coerceIn(0.004f, 0.5f)).coerceAtLeast(4f)
      val fontPt = (targetH * 0.85f).coerceIn(4f, 96f)
      val estW = (clean.length.coerceAtLeast(1) * 0.52f * fontPt).coerceAtLeast(1f)
      val tz = ((targetW / estW) * 100f).coerceIn(25f, 350f)
      val x = (pageW * word.xNorm.coerceIn(0f, 0.99f)).coerceIn(0f, pageW - 2f)
      val yTop = pageH * (1f - word.yNorm.coerceIn(0f, 0.99f))
      val baselineY = (yTop - targetH * 0.82f).coerceIn(1f, pageH - 1f)
      sb.append(String.format(Locale.US, "/FNextScanOcr %.2f Tf %.1f Tz 1 0 0 1 %.2f %.2f Tm ", fontPt, tz, x, baselineY))
      sb.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(clean)).append(" Tj\n")
    }
    sb.append("0 Tr\nET\nQ\n")
    return sb.toString().toByteArray(Charsets.ISO_8859_1)
  }

  private fun tryBurnedBitmapRedaction(
    cacheDir: File,
    pdfBytes: ByteArray,
    page1Based: Int,
    rects: List<PdfRedactionRect>,
  ): ByteArray? =
    runCatching {
      val tmp = File(cacheDir, "redact_src_${System.nanoTime()}.pdf")
      try {
        tmp.writeBytes(pdfBytes)
        ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            if (renderer.pageCount <= 0 || page1Based !in 1..renderer.pageCount) return null
            val specs =
              (0 until renderer.pageCount).map { idx ->
                renderer.openPage(idx).use { page ->
                  val pw = page.width.toFloat().coerceAtLeast(144f)
                  val ph = page.height.toFloat().coerceAtLeast(144f)
                  val scale = (1800f / maxOf(pw, ph)).coerceIn(1f, 3f)
                  val bw = (pw * scale).roundToInt().coerceAtLeast(64)
                  val bh = (ph * scale).roundToInt().coerceAtLeast(64)
                  val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                  try {
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    if (idx + 1 == page1Based) {
                      val blackPaint = Paint().apply {
                        color = Color.BLACK
                        style = Paint.Style.FILL
                      }
                      for (r in rects) {
                        canvas.drawRect(
                          r.xNorm.coerceIn(0f, 1f) * bw,
                          r.yNorm.coerceIn(0f, 1f) * bh,
                          (r.xNorm + r.widthNorm).coerceIn(0f, 1f) * bw,
                          (r.yNorm + r.heightNorm).coerceIn(0f, 1f) * bh,
                          blackPaint,
                        )
                      }
                    }
                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    LocalPdfVectorWriter.VectorPageSpec(
                      widthPt = pw,
                      heightPt = ph,
                      backgroundJpeg = LocalPdfVectorWriter.EncodedImage(out.toByteArray(), bw, bh, isJpeg = true),
                    )
                  } finally {
                    bmp.recycle()
                  }
                }
              }
            LocalPdfVectorWriter.assemblePages(specs)
          }
        }
      } finally {
        runCatching { tmp.delete() }
      }
    }.getOrNull()

  private fun redactDigitalPdfStreams(pdfBytes: ByteArray, page1Based: Int, rects: List<PdfRedactionRect>): ByteArray {
    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val pages = findPageObjects(raw)
    require(page1Based in 1..pages.size) {
      "La página $page1Based está fuera de rango (el PDF tiene ${pages.size} páginas)."
    }
    val targetPage = pages[page1Based - 1]
    val (pageW, pageH) = parseMediaBox(targetPage.dict)
    val contentObjNums = extractContentObjectNumbers(targetPage.dict)
    val pdfRects =
      rects.map { r ->
        val x0 = pageW * r.xNorm.coerceIn(0f, 0.99f)
        val w = pageW * r.widthNorm.coerceIn(0.005f, 1f)
        val top = pageH * (1f - r.yNorm.coerceIn(0f, 0.99f))
        val h = pageH * r.heightNorm.coerceIn(0.005f, 1f)
        floatArrayOf(x0, (top - h).coerceAtLeast(0f), (x0 + w).coerceAtMost(pageW), top.coerceAtMost(pageH))
      }
    val blackOps =
      buildString {
        append("\nq 0 0 0 rg ")
        for (rc in pdfRects) {
          append(String.format(Locale.US, "%.2f %.2f %.2f %.2f re f ", rc[0], rc[1], (rc[2] - rc[0]).coerceAtLeast(2f), (rc[3] - rc[1]).coerceAtLeast(2f)))
        }
        append("Q\n")
      }
    val sb = StringBuilder(raw.length + blackOps.length + 64)
    val objRegex = Regex("""(\d+)\s+\d+\s+obj\b""")
    var cursor = 0
    while (cursor < raw.length) {
      val match = objRegex.find(raw, cursor)
      if (match == null) {
        sb.append(raw, cursor, raw.length)
        break
      }
      val objNum = match.groupValues[1].toIntOrNull() ?: -1
      val endObj = raw.indexOf("endobj", match.range.last + 1)
      if (endObj < 0) {
        sb.append(raw, cursor, raw.length)
        break
      }
      sb.append(raw, cursor, match.range.first)
      val fullObj = raw.substring(match.range.first, endObj + 6)
      sb.append(if (objNum in contentObjNums) stripRedactedTextFromContentObj(fullObj, pdfRects, blackOps) else fullObj)
      cursor = endObj + 6
    }
    return rebuildXrefOffsets(sb.toString().toByteArray(Charsets.ISO_8859_1))
  }

  private fun stripRedactedTextFromContentObj(objText: String, rects: List<FloatArray>, blackOps: String): String {
    val streamStart = Regex("""\bstream\r?\n""").find(objText) ?: return objText
    val endStream = objText.lastIndexOf("endstream")
    if (endStream <= streamStart.range.last) return objText
    val header = objText.substring(0, streamStart.range.first)
    val rawBody = objText.substring(streamStart.range.last + 1, endStream)
    val tail = objText.substring(endStream)

    val (plainBody, headerWithoutFilter) = decodeContentStreamOrFail(header, rawBody)
    val cleanedBody = stripOperatorsStateful(plainBody, rects) + blackOps
    val newLen = cleanedBody.toByteArray(Charsets.ISO_8859_1).size
    val updatedHeader =
      if (Regex("""/Length\s+\d+""").containsMatchIn(headerWithoutFilter)) {
        Regex("""/Length\s+\d+""").replaceFirst(headerWithoutFilter, "/Length $newLen")
      } else {
        headerWithoutFilter
      }
    return updatedHeader + "stream\n" + cleanedBody + tail
  }

  private fun decodeContentStreamOrFail(header: String, rawBody: String): Pair<String, String> {
    if (!header.contains("/Filter")) return rawBody to header
    require(header.contains("/FlateDecode")) {
      "El stream PDF usa un filtro no verificable para censura digital; se requiere renderizado seguro."
    }
    val rawBytes = rawBody.trimEnd('\r', '\n').toByteArray(Charsets.ISO_8859_1)
    val inflated =
      com.nextscan.app.core.PdfDictionaryTokenScanner.inflateBounded(rawBytes, MAX_REDACT_STREAM_BYTES)
        ?: throw IllegalStateException("No se pudo descomprimir el flujo de contenido para garantizar censura irreversible.")
    val strippedHeader =
      Regex("""/Filter\s*(?:\[\s*/FlateDecode\s*]|/FlateDecode)""").replaceFirst(header, "")
    return String(inflated, Charsets.ISO_8859_1) to strippedHeader
  }

  private fun stripOperatorsStateful(body: String, rects: List<FloatArray>): String {
    var tx = 0f
    var ty = 0f
    var leading = 12f
    val tdRegex = Regex("""([\d.-]+)\s+([\d.-]+)\s+(T[dD])\b""")
    val tmRegex = Regex("""[\d.-]+\s+[\d.-]+\s+[\d.-]+\s+[\d.-]+\s+([\d.-]+)\s+([\d.-]+)\s+Tm\b""")
    val tlRegex = Regex("""([\d.-]+)\s+TL\b""")
    val textOpRegex = Regex("""(?:\bTj\b|\bTJ\b|(?<=\))\s*['"])""")

    return body.split('\n').joinToString("\n") { line ->
      if (Regex("""\bBT\b""").containsMatchIn(line)) {
        tx = 0f
        ty = 0f
      }
      tlRegex.find(line)?.groupValues?.get(1)?.toFloatOrNull()?.let { leading = it }
      tdRegex.findAll(line).forEach { m ->
        val dx = m.groupValues[1].toFloatOrNull() ?: 0f
        val dy = m.groupValues[2].toFloatOrNull() ?: 0f
        tx += dx
        ty += dy
        if (m.groupValues[3] == "TD") leading = -dy
      }
      tmRegex.findAll(line).forEach { m ->
        tx = m.groupValues[1].toFloatOrNull() ?: tx
        ty = m.groupValues[2].toFloatOrNull() ?: ty
      }
      if (line.contains("T*")) ty -= leading
      if (!textOpRegex.containsMatchIn(line)) {
        line
      } else {
        val inside =
          rects.any { rc ->
            tx >= rc[0] - 8f && tx <= rc[2] + 8f && ty >= rc[1] - 8f && ty <= rc[3] + 8f
          }
        if (inside) "" else line
      }
    }
  }

  private const val MAX_REDACT_STREAM_BYTES = 16 * 1024 * 1024

  private fun injectStreamIntoPage(pdfBytes: ByteArray, pageObjNum: Int, streamData: ByteArray): ByteArray {
    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val maxObj = Regex("""(\d+)\s+\d+\s+obj\b""").findAll(raw).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1
    val fontObjNum = maxObj + 1
    val streamObjNum = maxObj + 2
    val pageRegex = Regex("""$pageObjNum\s+0\s+obj\b(.*?)endobj""", RegexOption.DOT_MATCHES_ALL)
    val pageMatch = pageRegex.find(raw) ?: return pdfBytes
    var pageDict = pageMatch.groupValues[1]
    pageDict =
      when {
        pageDict.contains("/Font <<") -> pageDict.replaceFirst("/Font <<", "/Font << /FNextScanOcr $fontObjNum 0 R ")
        pageDict.contains("/Resources <<") -> pageDict.replaceFirst("/Resources <<", "/Resources << /Font << /FNextScanOcr $fontObjNum 0 R >> ")
        else -> pageDict
      }
    val contentsArrRegex = Regex("""/Contents\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL)
    val contentsRefRegex = Regex("""/Contents\s+(\d+\s+\d+\s+R)""")
    val arrMatch = contentsArrRegex.find(pageDict)
    val refMatch = if (arrMatch == null) contentsRefRegex.find(pageDict) else null
    pageDict =
      when {
        arrMatch != null -> pageDict.replaceRange(arrMatch.range, "/Contents [${arrMatch.groupValues[1]} $streamObjNum 0 R]")
        refMatch != null -> pageDict.replaceRange(refMatch.range, "/Contents [${refMatch.groupValues[1]} $streamObjNum 0 R]")
        else -> pageDict.replaceFirst(">>", " /Contents $streamObjNum 0 R >>")
      }
    val updatedRaw = raw.substring(0, pageMatch.range.first) + "$pageObjNum 0 obj${pageDict}endobj" + raw.substring(pageMatch.range.last + 1)
    val xrefIdx = findLastXrefTableIndex(updatedRaw)
    val bodyPart = if (xrefIdx > 0) updatedRaw.substring(0, xrefIdx) else updatedRaw
    val rootRef = Regex("""/Root\s+(\d+\s+\d+\s+R)""").find(updatedRaw)?.groupValues?.get(1) ?: "1 0 R"
    val extra =
      "$fontObjNum 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n" +
        "$streamObjNum 0 obj\n<< /Length ${streamData.size} >>\nstream\n${String(streamData, Charsets.ISO_8859_1)}\nendstream\nendobj\n" +
        "xref\n0 1\n0000000000 65535 f \ntrailer\n<< /Size ${streamObjNum + 1} /Root $rootRef >>\nstartxref\n0\n%%EOF\n"
    return rebuildXrefOffsets((bodyPart + extra).toByteArray(Charsets.ISO_8859_1))
  }

  private fun rebuildXrefOffsets(bytes: ByteArray): ByteArray {
    val raw = String(bytes, Charsets.ISO_8859_1)
    val xrefIdx = findLastXrefTableIndex(raw)
    if (xrefIdx < 0) return bytes
    val bodyBytes = bytes.copyOfRange(0, xrefIdx)
    val bodyStr = String(bodyBytes, Charsets.ISO_8859_1)
    val rootRef = Regex("""/Root\s+(\d+\s+\d+\s+R)""").find(raw)?.groupValues?.get(1) ?: "1 0 R"
    val offsets = LinkedHashMap<Int, Int>()
    for (m in Regex("""(\d+)\s+\d+\s+obj\b""").findAll(bodyStr)) {
      m.groupValues[1].toIntOrNull()?.let { offsets[it] = m.range.first }
    }
    val maxId = offsets.keys.maxOrNull() ?: return bytes
    val xrefSb = StringBuilder("xref\n0 ${maxId + 1}\n0000000000 65535 f \n")
    for (id in 1..maxId) {
      val off = offsets[id]
      xrefSb.append(if (off != null) String.format(Locale.US, "%010d 00000 n \n", off) else "0000000000 65535 f \n")
    }
    xrefSb.append("trailer\n<< /Size ${maxId + 1} /Root $rootRef >>\nstartxref\n${bodyBytes.size}\n%%EOF\n")
    return bodyBytes + xrefSb.toString().toByteArray(Charsets.ISO_8859_1)
  }

  /** Localiza la última tabla `xref` real al inicio de línea (sin confundirla jamás con `startxref`). */
  internal fun findLastXrefTableIndex(raw: String): Int =
    Regex("""(?m)^xref\r?\n""").findAll(raw).lastOrNull()?.range?.first ?: -1

  private data class PageObjectInfo(val objNum: Int, val dict: String)

  private fun findPageObjects(raw: String): List<PageObjectInfo> {
    val allObjs = LinkedHashMap<Int, String>()
    val regex = Regex("""(\d+)\s+\d+\s+obj\b(.*?)endobj""", RegexOption.DOT_MATCHES_ALL)
    for (m in regex.findAll(raw)) {
      m.groupValues[1].toIntOrNull()?.let { allObjs[it] = m.groupValues[2] }
    }
    val isPageRegex = Regex("""/Type\s*/Page\b(?!s)""")
    val rootId = Regex("""/Root\s+(\d+)\s+\d+\s+R""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
    val pagesId = rootId?.let { allObjs[it] }?.let { Regex("""/Pages\s+(\d+)\s+\d+\s+R""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
    if (pagesId != null) {
      val ordered = ArrayList<PageObjectInfo>()
      val visited = HashSet<Int>()
      fun walkKids(nodeId: Int) {
        if (!visited.add(nodeId)) return
        val body = allObjs[nodeId] ?: return
        val kidsMatch = Regex("""/Kids\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL).find(body)
        if (kidsMatch != null && Regex("""/Type\s*/Pages\b""").containsMatchIn(body)) {
          Regex("""(\d+)\s+\d+\s+R""").findAll(kidsMatch.groupValues[1]).forEach { km ->
            km.groupValues[1].toIntOrNull()?.let(::walkKids)
          }
        } else if (isPageRegex.containsMatchIn(body)) {
          ordered.add(PageObjectInfo(nodeId, body))
        }
      }
      walkKids(pagesId)
      if (ordered.isNotEmpty()) return ordered
    }
    return allObjs.entries.mapNotNull { (id, body) -> if (isPageRegex.containsMatchIn(body)) PageObjectInfo(id, body) else null }
  }

  private fun parseMediaBox(dict: String): Pair<Float, Float> {
    val m = Regex("""/MediaBox\s*\[\s*([\d.-]+)\s+([\d.-]+)\s+([\d.-]+)\s+([\d.-]+)\s*]""").find(dict)
    if (m != null) {
      val x0 = m.groupValues[1].toFloatOrNull() ?: 0f
      val y0 = m.groupValues[2].toFloatOrNull() ?: 0f
      val x1 = m.groupValues[3].toFloatOrNull() ?: 595f
      val y1 = m.groupValues[4].toFloatOrNull() ?: 842f
      return (x1 - x0).coerceAtLeast(72f) to (y1 - y0).coerceAtLeast(72f)
    }
    return 595f to 842f
  }

  private fun extractContentObjectNumbers(pageDict: String): Set<Int> {
    val out = HashSet<Int>()
    Regex("""/Contents\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL).find(pageDict)?.let { m ->
      Regex("""(\d+)\s+\d+\s+R""").findAll(m.groupValues[1]).forEach { r -> r.groupValues[1].toIntOrNull()?.let(out::add) }
    }
    Regex("""/Contents\s+(\d+)\s+\d+\s+R""").find(pageDict)?.groupValues?.get(1)?.toIntOrNull()?.let(out::add)
    return out
  }
}
