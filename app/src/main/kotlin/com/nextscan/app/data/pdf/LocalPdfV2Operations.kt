package com.nextscan.app.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import com.nextscan.app.core.PdfDictionaryTokenScanner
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
      require(PdfDocumentCoreEngine.isValidPdfHeader(pdfBytes)) {
        "El documento no tiene una cabecera PDF válida."
      }
      if (words.isEmpty()) return@runCatching pdfBytes
      val doc = PdfDocumentCoreEngine.openDocumentStructure(pdfBytes)
      require(page1Based in 1..doc.orderedPages.size) {
        "La página $page1Based está fuera de rango (el PDF tiene ${doc.orderedPages.size} páginas)."
      }
      val targetPage = doc.orderedPages[page1Based - 1]
      val box = PdfDocumentCoreEngine.resolvePageBoxPt(targetPage.headerPart, doc.byNum)
      val ocrStreamOps = buildInvisibleOcrOps(words, box.widthPt.toFloat(), box.heightPt.toFloat())
      if (ocrStreamOps.isEmpty()) return@runCatching pdfBytes
      injectStreamIntoPage(pdfBytes, targetPage.objNum, doc.maxObjNum, doc.rootId, ocrStreamOps)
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
    PdfDocumentCoreEngine.withTempPdfRenderer(cacheDir, pdfBytes, tempPrefix = "redact_src") { renderer ->
      if (page1Based !in 1..renderer.pageCount) return@withTempPdfRenderer null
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
    }.getOrNull()

  private fun redactDigitalPdfStreams(pdfBytes: ByteArray, page1Based: Int, rects: List<PdfRedactionRect>): ByteArray {
    val doc = PdfDocumentCoreEngine.openDocumentStructure(pdfBytes)
    require(page1Based in 1..doc.orderedPages.size) {
      "La página $page1Based está fuera de rango (el PDF tiene ${doc.orderedPages.size} páginas)."
    }
    val targetPage = doc.orderedPages[page1Based - 1]
    val box = PdfDocumentCoreEngine.resolvePageBoxPt(targetPage.headerPart, doc.byNum)
    val pageW = box.widthPt.toFloat()
    val pageH = box.heightPt.toFloat()
    val contentObjNums = extractContentObjectNumbers(targetPage.headerPart)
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
    var body = PdfDocumentCoreEngine.sliceBodyBeforeXref(pdfBytes)
    for (contentObjNum in contentObjNums) {
      body =
        PdfDocumentCoreEngine.patchIndirectObject(body, contentObjNum) { inner ->
          stripRedactedTextFromContentObj(inner, pdfRects, blackOps)
        } ?: body
    }
    return PdfDocumentCoreEngine.rebuildCleanXref(body.toByteArray(Charsets.ISO_8859_1), overrideRootId = doc.rootId)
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
      PdfDictionaryTokenScanner.inflateBounded(rawBytes, MAX_REDACT_STREAM_BYTES)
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

  private fun injectStreamIntoPage(
    pdfBytes: ByteArray,
    pageObjNum: Int,
    maxObjNum: Int,
    rootId: Int?,
    streamData: ByteArray,
  ): ByteArray {
    val bodyPart = PdfDocumentCoreEngine.sliceBodyBeforeXref(pdfBytes)
    val fontObjNum = maxObjNum + 1
    val streamObjNum = maxObjNum + 2
    val contentsArrRegex = Regex("""/Contents\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL)
    val contentsRefRegex = Regex("""/Contents\s+(\d+\s+\d+\s+R)""")
    val patchedBody =
      PdfDocumentCoreEngine.patchIndirectObject(bodyPart, pageObjNum) { oldPageDict ->
        var pageDict =
          when {
            oldPageDict.contains("/Font <<") -> oldPageDict.replaceFirst("/Font <<", "/Font << /FNextScanOcr $fontObjNum 0 R ")
            oldPageDict.contains("/Resources <<") ->
              oldPageDict.replaceFirst("/Resources <<", "/Resources << /Font << /FNextScanOcr $fontObjNum 0 R >> ")
            else -> oldPageDict
          }
        val arrMatch = contentsArrRegex.find(pageDict)
        val refMatch = if (arrMatch == null) contentsRefRegex.find(pageDict) else null
        pageDict =
          when {
            arrMatch != null -> pageDict.replaceRange(arrMatch.range, "/Contents [${arrMatch.groupValues[1]} $streamObjNum 0 R]")
            refMatch != null -> pageDict.replaceRange(refMatch.range, "/Contents [${refMatch.groupValues[1]} $streamObjNum 0 R]")
            else -> pageDict.replaceFirst(">>", " /Contents $streamObjNum 0 R >>")
          }
        pageDict
      } ?: return pdfBytes
    val extra =
      "$fontObjNum 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n" +
        "$streamObjNum 0 obj\n<< /Length ${streamData.size} >>\nstream\n${String(streamData, Charsets.ISO_8859_1)}\nendstream\nendobj\n"
    return PdfDocumentCoreEngine.rebuildCleanXref(
      (patchedBody + extra).toByteArray(Charsets.ISO_8859_1),
      overrideRootId = rootId,
    )
  }

  /** Localiza la última tabla `xref` real delegando en [PdfDocumentCoreEngine]. */
  internal fun findLastXrefTableIndex(raw: String): Int =
    PdfDocumentCoreEngine.findLastXrefTableIndex(raw)

  private fun extractContentObjectNumbers(pageDict: String): Set<Int> {
    val out = HashSet<Int>()
    Regex("""/Contents\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL).find(pageDict)?.let { m ->
      Regex("""(\d+)\s+\d+\s+R""").findAll(m.groupValues[1]).forEach { r -> r.groupValues[1].toIntOrNull()?.let(out::add) }
    }
    Regex("""/Contents\s+(\d+)\s+\d+\s+R""").find(pageDict)?.groupValues?.get(1)?.toIntOrNull()?.let(out::add)
    return out
  }
}
