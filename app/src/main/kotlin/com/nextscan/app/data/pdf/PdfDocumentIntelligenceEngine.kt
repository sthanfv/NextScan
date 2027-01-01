package com.nextscan.app.data.pdf

import androidx.compose.runtime.Immutable
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.storage.PdfReadingStateStore
import com.nextscan.app.domain.model.PdfInternalLinkHotspot
import com.nextscan.app.domain.model.PdfOutlineItem
import com.nextscan.app.domain.model.PdfSearchHit
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Snapshot inteligente del documento PDF analizado en memoria para alimentar el Visor PDF Élite:
 * Tabla de Contenidos (`/Outlines`), texto digital por página (búsqueda, Reflow y TTS) y enlaces
 * internos/externos clicables (`/Annot /Subtype /Link`) estrictamente sanitizados.
 */
@Immutable
data class PdfDocumentIntelligenceSnapshot(
  val pageCount: Int,
  val outlines: List<PdfOutlineItem> = emptyList(),
  val pagesText: List<String> = emptyList(),
  val linksByPage: Map<Int, List<PdfInternalLinkHotspot>> = emptyMap(),
) {
  /** Busca texto dentro del snapshot pre-extraído sin volver a leer disco. */
  fun search(query: String): List<PdfSearchHit> = PdfTextSearchExtractor.searchPages(pagesText, query)

  /** Devuelve el texto digital de [page0Based], o cadena vacía si la página es solo imagen. */
  fun textForPage(page0Based: Int): String = pagesText.getOrNull(page0Based).orEmpty()
}

/**
 * Analizador estructural PDF 100 % local y seguro (cero librerías pesadas, cero red).
 * Aplica límites defensivos estrictos contra bucles `/Outlines`, archivos gigantes (`> 32 MB`),
 * enlaces con esquemas peligrosos (`javascript:`, `file:`, `intent:`) y bombas de descompresión.
 */
object PdfDocumentIntelligenceEngine {

  private const val MAX_INSPECT_FILE_BYTES = 32L * 1024 * 1024
  private const val MAX_OUTLINE_ITEMS = 300
  private const val MAX_OUTLINE_DEPTH = 6
  private const val MAX_LINKS_PER_PAGE = 60

  private val OUTLINES_REF = Regex("""/Outlines\s+(\d+)\s+\d+\s+R""")
  private val FIRST_REF = Regex("""/First\s+(\d+)\s+\d+\s+R""")
  private val NEXT_REF = Regex("""/Next\s+(\d+)\s+\d+\s+R""")
  private val ACTION_REF = Regex("""/A\s+(\d+)\s+\d+\s+R""")
  private val ACTION_INLINE_KEY = Regex("""/A(?![A-Za-z0-9_])\s*<<""")
  private val ANY_REF = Regex("""(\d+)\s+\d+\s+R""")
  private val DEST_PAGE_REF = Regex("""/(?:Dest|D)\s*\[\s*(\d+)\s+\d+\s+R""")
  private val LINK_SUBTYPE = Regex("""/Subtype\s*/Link\b""")
  private val NUM_PATTERN = Regex("""-?\d+(?:\.\d+)?""")

  /** Analiza de forma asíncrona un archivo PDF local respetando el límite de memoria seguro. */
  suspend fun analyzeFile(pdfFile: File): Result<PdfDocumentIntelligenceSnapshot> =
    withContext(Dispatchers.IO) {
      runCancelSafeCatching {
        if (!pdfFile.isFile || pdfFile.length() == 0L) {
          throw IllegalArgumentException("El archivo PDF no está disponible para analizar.")
        }
        if (pdfFile.length() > MAX_INSPECT_FILE_BYTES) {
          return@runCancelSafeCatching PdfDocumentIntelligenceSnapshot(pageCount = 0)
        }
        analyzeBytes(pdfFile.readBytes())
      }
    }

  /** Analiza directamente los bytes de un PDF ya cargado en memoria (ideal para pruebas y motor puro). */
  fun analyzeBytes(pdfBytes: ByteArray): PdfDocumentIntelligenceSnapshot {
    if (pdfBytes.isEmpty() || pdfBytes.size > MAX_INSPECT_FILE_BYTES) {
      return PdfDocumentIntelligenceSnapshot(pageCount = 0)
    }
    val trailer = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
    val unpacked = PdfRawObjectCodec.unpackObjectStreams(trailer.objects)
    val byNum = unpacked.associateBy { it.objNum }
    val orderedPages = PdfPageTreeNavigator.collectOrderedPageObjects(byNum, trailer.rootRef)
    val pageObjNumToIndex = LinkedHashMap<Int, Int>(orderedPages.size)
    orderedPages.forEachIndexed { idx, pageObj -> pageObjNumToIndex[pageObj.objNum] = idx }

    val outlines = extractOutlines(byNum, trailer.rootRef, pageObjNumToIndex)
    val pagesText = PdfTextSearchExtractor.extractPagesText(byNum, orderedPages)
    val linksByPage = extractLinkHotspots(byNum, orderedPages, pageObjNumToIndex)
    return PdfDocumentIntelligenceSnapshot(
      pageCount = orderedPages.size,
      outlines = outlines,
      pagesText = pagesText,
      linksByPage = linksByPage,
    )
  }

  private fun extractOutlines(
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    rootRef: String?,
    pageIndexByObjNum: Map<Int, Int>,
  ): List<PdfOutlineItem> {
    val rootNum = rootRef?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.toIntOrNull() ?: return emptyList()
    val catalogHeader = byNum[rootNum]?.headerPart ?: return emptyList()
    val outlinesRootNum = OUTLINES_REF.find(catalogHeader)?.groupValues?.get(1)?.toIntOrNull() ?: return emptyList()
    val firstItemNum = byNum[outlinesRootNum]?.headerPart?.let { FIRST_REF.find(it)?.groupValues?.get(1)?.toIntOrNull() }
      ?: return emptyList()

    val visited = HashSet<Int>()
    val items = ArrayList<PdfOutlineItem>()
    fun walkSiblings(startNum: Int, level: Int) {
      var cur: Int? = startNum
      while (cur != null && items.size < MAX_OUTLINE_ITEMS && level <= MAX_OUTLINE_DEPTH) {
        if (!visited.add(cur)) break
        val obj = byNum[cur] ?: break
        val header = obj.headerPart
        val title = extractDecodedDictString(header, "Title")
        val targetPage = resolveDestinationPage0Based(header, byNum, pageIndexByObjNum)
        if (title.isNotBlank() && targetPage != null) {
          items.add(PdfOutlineItem(title = title, page0Based = targetPage, level = level))
        }
        val childNum = FIRST_REF.find(header)?.groupValues?.get(1)?.toIntOrNull()
        if (childNum != null && level + 1 <= MAX_OUTLINE_DEPTH) {
          walkSiblings(childNum, level + 1)
        }
        cur = NEXT_REF.find(header)?.groupValues?.get(1)?.toIntOrNull()
      }
    }
    walkSiblings(firstItemNum, 0)
    return items
  }

  private fun extractLinkHotspots(
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    orderedPages: List<PdfRawObjectCodec.ParsedPdfObject>,
    pageIndexByObjNum: Map<Int, Int>,
  ): Map<Int, List<PdfInternalLinkHotspot>> {
    val result = LinkedHashMap<Int, List<PdfInternalLinkHotspot>>()
    for ((pageIdx, pageObj) in orderedPages.withIndex()) {
      val annotRefs = resolveAnnotRefs(pageObj.headerPart, byNum)
      if (annotRefs.isEmpty()) continue
      val box =
        PdfPageTreeNavigator.findInheritedValue(pageObj.headerPart, byNum) { PdfPageTreeNavigator.extractBoxValues(it, "CropBox") }
          ?: PdfPageTreeNavigator.findInheritedValue(pageObj.headerPart, byNum) { PdfPageTreeNavigator.extractBoxValues(it, "MediaBox") }
          ?: doubleArrayOf(0.0, 0.0, 595.0, 842.0)
      val pageW = (box[2] - box[0]).coerceAtLeast(1.0)
      val pageH = (box[3] - box[1]).coerceAtLeast(1.0)
      val hotspots = ArrayList<PdfInternalLinkHotspot>()
      for (annotNum in annotRefs) {
        if (hotspots.size >= MAX_LINKS_PER_PAGE) break
        val annotHeader = byNum[annotNum]?.headerPart ?: continue
        if (!LINK_SUBTYPE.containsMatchIn(annotHeader)) continue
        val rect = extractRectDoubles(annotHeader) ?: continue
        val targetPage = resolveDestinationPage0Based(annotHeader, byNum, pageIndexByObjNum)
        val httpsUrl = if (targetPage == null) resolveSafeHttpsUri(annotHeader, byNum) else null
        if (targetPage == null && httpsUrl == null) continue
        val xNorm = ((rect[0] - box[0]) / pageW).toFloat().coerceIn(0f, 0.99f)
        val yNorm = ((box[3] - rect[3]) / pageH).toFloat().coerceIn(0f, 0.99f)
        val wNorm = ((rect[2] - rect[0]) / pageW).toFloat().coerceIn(0.02f, 1f - xNorm)
        val hNorm = ((rect[3] - rect[1]) / pageH).toFloat().coerceIn(0.015f, 1f - yNorm)
        hotspots.add(
          PdfInternalLinkHotspot(
            page0Based = pageIdx,
            xNorm = xNorm,
            yNorm = yNorm,
            widthNorm = wNorm,
            heightNorm = hNorm,
            targetPage0Based = targetPage,
            externalHttpsUrl = httpsUrl,
          ),
        )
      }
      if (hotspots.isNotEmpty()) result[pageIdx] = hotspots
    }
    return result
  }

  private fun resolveAnnotRefs(
    pageHeader: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): List<Int> {
    val inlineSlice = PdfPageTreeNavigator.extractArraySlice(pageHeader, "Annots")
    if (inlineSlice != null) {
      return ANY_REF.findAll(inlineSlice).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
    }
    val indirectRef = Regex("""/Annots\s+(\d+)\s+\d+\s+R""").find(pageHeader)?.groupValues?.get(1)?.toIntOrNull() ?: return emptyList()
    val arrHeader = byNum[indirectRef]?.headerPart ?: return emptyList()
    return ANY_REF.findAll(arrHeader).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
  }

  private fun resolveDestinationPage0Based(
    dict: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    pageIndexByObjNum: Map<Int, Int>,
  ): Int? {
    DEST_PAGE_REF.find(dict)?.groupValues?.get(1)?.toIntOrNull()?.let { objNum ->
      pageIndexByObjNum[objNum]?.let { return it }
    }
    val actionHeader = resolveActionDict(dict, byNum) ?: return null
    if (!actionHeader.contains("/GoTo")) return null
    DEST_PAGE_REF.find(actionHeader)?.groupValues?.get(1)?.toIntOrNull()?.let { objNum ->
      pageIndexByObjNum[objNum]?.let { return it }
    }
    return null
  }

  private fun resolveSafeHttpsUri(
    dict: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): String? {
    val actionHeader = resolveActionDict(dict, byNum) ?: return null
    val rawUrl = extractDecodedDictString(actionHeader, "URI").trim()
    return sanitizeSafeHttpsUrl(rawUrl)
  }

  private fun resolveActionDict(
    dict: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): String? {
    ACTION_REF.find(dict)?.groupValues?.get(1)?.toIntOrNull()?.let { num ->
      return byNum[num]?.headerPart
    }
    val match = ACTION_INLINE_KEY.find(dict) ?: return null
    val open = dict.indexOf("<<", match.range.first)
    if (open < 0) return null
    val end = PdfRawObjectCodec.findBalancedDictEnd(dict, open)
    return if (end > open) dict.substring(open, end) else null
  }

  private fun extractRectDoubles(dict: String): DoubleArray? {
    val slice = PdfPageTreeNavigator.extractArraySlice(dict, "Rect") ?: return null
    val nums = NUM_PATTERN.findAll(slice).mapNotNull { it.value.toDoubleOrNull() }.toList()
    if (nums.size < 4) return null
    return doubleArrayOf(
      minOf(nums[0], nums[2]),
      minOf(nums[1], nums[3]),
      maxOf(nums[0], nums[2]),
      maxOf(nums[1], nums[3]),
    )
  }

  private fun extractDecodedDictString(dict: String, key: String): String {
    val rawBytes = PdfRawObjectCodec.extractBinaryField(dict, key) ?: return ""
    return PdfReadingStateStore.sanitizeLabel(PdfTextSearchExtractor.decodePdfStringBytes(rawBytes))
  }

  /**
   * Valida estrictamente URLs externas encontradas en anotaciones `/URI` de un PDF:
   * solo admite `https://` limpio con host público sin credenciales ni direcciones locales/privadas
   * (IPv4 RFC1918/loopback/link-local/CGNAT, IPv6 local o dominios `.local`/`.internal`).
   */
  fun sanitizeSafeHttpsUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true) || trimmed.length > 512) return null
    if (trimmed.any { isForbiddenUrlChar(it) }) return null
    val parsed = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
    if (!parsed.scheme.equals("https", ignoreCase = true)) return null
    if (!parsed.rawUserInfo.isNullOrEmpty() || parsed.rawAuthority?.contains('@') == true) return null
    val host = parsed.host?.lowercase()?.trimEnd('.') ?: return null
    if (host.isBlank() || !host.contains('.') || host.contains(':')) return null
    if (isPrivateOrLocalHost(host)) return null
    return trimmed
  }

  private fun isPrivateOrLocalHost(host: String): Boolean {
    if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) return true
    if (host.startsWith("[") || host.endsWith("]")) return true
    val parts = host.split('.')
    if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
      val a = parts[0].toInt()
      val b = parts[1].toInt()
      if (a == 0 || a == 10 || a == 127) return true
      if (a == 169 && b == 254) return true
      if (a == 192 && b == 168) return true
      if (a == 172 && b in 16..31) return true
      if (a == 100 && b in 64..127) return true
    }
    return false
  }

  private fun isForbiddenUrlChar(ch: Char): Boolean = ch.code < 0x21 || ch in "<>\"'\\"
}
