package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.PdfRepairReport
import java.util.Locale

/**
 * Reparador forense de PDFs dañados (100 % Kotlin puro):
 * - Recupera objetos indirectos sobrevivientes (`N G obj ... endobj`) aunque falte `xref` o `%%EOF`.
 * - Reconstruye `/Catalog` o `/Pages` si se perdieron, vinculando las páginas `/Type /Page` halladas.
 * - Elimina bytes basura tras el último `endobj` y recalcula offsets exactos de bytes en `xref`.
 */
object PdfRepairEngine {

  private const val MAX_REPAIR_BYTES = 180 * 1024 * 1024
  private val OBJ_START_REGEX = Regex("""(?m)(?:^|\s)(\d+)\s+(\d+)\s+obj\b""")
  private val TYPE_PAGE_REGEX = Regex("""/Type\s*/Page\b(?!s)""")
  private val TYPE_CATALOG_REGEX = Regex("""/Type\s*/Catalog\b""")
  private val TYPE_PAGES_REGEX = Regex("""/Type\s*/Pages\b""")
  private val ROOT_REF_REGEX = Regex("""/Root\s+(\d+)\s+\d+\s+R""")
  private val PAGES_REF_REGEX = Regex("""/Pages\s+(\d+)\s+\d+\s+R""")

  /** Repara un PDF truncado, con tabla `xref` corrupta o sin cierre `%%EOF`. */
  fun repairPdfBytes(rawInput: ByteArray): Result<PdfRepairReport> =
    runCatching {
      require(rawInput.isNotEmpty()) { "El archivo está vacío." }
      require(rawInput.size <= MAX_REPAIR_BYTES) { "El archivo supera el límite seguro de reparación." }
      val issues = mutableListOf<String>()
      val rawLatin = String(rawInput, Charsets.ISO_8859_1)

      val headerIdx = rawLatin.indexOf("%PDF-")
      val workingLatin =
        when {
          headerIdx < 0 -> {
            issues += "Cabecera %PDF- ausente; se reconstruyó %PDF-1.4."
            "%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n$rawLatin"
          }
          headerIdx > 0 -> {
            issues += "Se eliminaron $headerIdx bytes corruptos antes de la cabecera %PDF-."
            rawLatin.substring(headerIdx)
          }
          else -> rawLatin
        }

      if (!workingLatin.contains("%%EOF")) issues += "Cierre %%EOF ausente; se reconstruyó."
      if (PdfDocumentCoreEngine.findLastXrefTableIndex(workingLatin) < 0) {
        issues += "Tabla xref ausente o dañada; se recalculó por completo."
      }

      val objects = extractRecoverableObjects(workingLatin, issues)
      require(objects.isNotEmpty()) { "No se encontraron objetos PDF válidos para recuperar." }

      val pageIds = objects.entries.filter { (_, p) -> TYPE_PAGE_REGEX.containsMatchIn(p.second) }.map { it.key }
      require(pageIds.isNotEmpty()) { "El archivo no contiene ninguna página PDF recuperable." }

      val (rootId, maxId) = ensureCatalogAndPages(objects, pageIds, workingLatin, issues)
      val originalVersion = Regex("""%PDF-(1\.\d|2\.0)""").find(workingLatin)?.groupValues?.get(1) ?: "1.4"
      val repairedBytes = serializeRepairedPdf(originalVersion, objects, maxId, rootId)
      if (issues.isEmpty()) issues += "Tabla xref y estructura verificadas y reescritas de forma limpia."

      PdfRepairReport(
        repairedBytes = repairedBytes,
        recoveredObjects = objects.size,
        recoveredPages = pageIds.size,
        issuesFixed = issues,
      )
    }

  private fun extractRecoverableObjects(
    workingLatin: String,
    issues: MutableList<String>,
  ): LinkedHashMap<Int, Pair<Int, String>> {
    val objects = LinkedHashMap<Int, Pair<Int, String>>()
    var searchPos = 0
    while (searchPos < workingLatin.length) {
      val m = OBJ_START_REGEX.find(workingLatin, searchPos) ?: break
      val objNum = m.groupValues[1].toIntOrNull()
      val genNum = m.groupValues[2].toIntOrNull() ?: 0
      val objKeywordStart = workingLatin.indexOf(m.groupValues[1], m.range.first)
      val endIdx = findMatchingEndObj(workingLatin, m.range.last + 1)
      if (objNum != null && objNum > 0 && endIdx > objKeywordStart) {
        objects[objNum] = genNum to workingLatin.substring(m.range.last + 1, endIdx)
        searchPos = endIdx + 6
      } else {
        if (endIdx < 0) issues += "Se recuperó el tramo anterior a un objeto truncado."
        break
      }
    }
    return objects
  }

  private fun ensureCatalogAndPages(
    objects: LinkedHashMap<Int, Pair<Int, String>>,
    pageIds: List<Int>,
    workingLatin: String,
    issues: MutableList<String>,
  ): Pair<Int, Int> {
    var maxId = objects.keys.maxOrNull() ?: 1
    var pagesId = objects.entries.firstOrNull { (_, p) -> TYPE_PAGES_REGEX.containsMatchIn(p.second) }?.key
    if (pagesId == null) {
      maxId++
      pagesId = maxId
      val kidsStr = pageIds.joinToString(" ") { "$it 0 R" }
      objects[pagesId] = 0 to "\n<< /Type /Pages /Kids [$kidsStr] /Count ${pageIds.size} >>\n"
      issues += "Nodo /Pages reconstruido con ${pageIds.size} página(s)."
    }
    val trailerRoot = ROOT_REF_REGEX.find(workingLatin)?.groupValues?.get(1)?.toIntOrNull()
    var rootId =
      if (trailerRoot != null && objects.containsKey(trailerRoot)) trailerRoot
      else objects.entries.firstOrNull { (_, p) -> TYPE_CATALOG_REGEX.containsMatchIn(p.second) }?.key
    if (rootId == null) {
      maxId++
      rootId = maxId
      objects[rootId] = 0 to "\n<< /Type /Catalog /Pages $pagesId 0 R >>\n"
      issues += "Catálogo /Catalog reconstruido."
    } else {
      val (gen, body) = objects[rootId] ?: (0 to "")
      if (!PAGES_REF_REGEX.containsMatchIn(body) && body.contains(">>")) {
        objects[rootId] = gen to body.replaceFirst(">>", " /Pages $pagesId 0 R >>")
        issues += "Referencia /Pages reparada en el catálogo."
      }
    }
    return rootId to maxId
  }

  private fun serializeRepairedPdf(
    originalVersion: String,
    objects: LinkedHashMap<Int, Pair<Int, String>>,
    maxId: Int,
    rootId: Int,
  ): ByteArray {
    val out = java.io.ByteArrayOutputStream(objects.size * 128 + 512)
    fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
    writeAscii("%PDF-$originalVersion\n%\u00E2\u00E3\u00CF\u00D3\n")
    val offsets = LinkedHashMap<Int, Int>()
    for (id in objects.keys.sorted()) {
      val (gen, body) = objects[id] ?: continue
      offsets[id] = out.size()
      val cleanBody = if (body.startsWith("\n") || body.startsWith("\r")) body else "\n$body"
      val endPad = if (cleanBody.endsWith("\n") || cleanBody.endsWith("\r")) "" else "\n"
      writeAscii("$id $gen obj${cleanBody}${endPad}endobj\n")
    }
    val fileIdHex = PdfDocumentCoreEngine.computePdfFileIdHex(out.toByteArray())
    val xrefOffset = out.size()
    val size = maxId + 1
    writeAscii("xref\n0 $size\n0000000000 65535 f \n")
    for (id in 1..maxId) {
      val off = offsets[id]
      writeAscii(if (off != null) String.format(Locale.US, "%010d 00000 n \n", off) else "0000000000 65535 f \n")
    }
    writeAscii("trailer\n<< /Size $size /Root $rootId 0 R /ID [<$fileIdHex> <$fileIdHex>] >>\nstartxref\n$xrefOffset\n%%EOF\n")
    return out.toByteArray()
  }

  /** Reescribe la tabla `xref` exacta delegando en el núcleo unificado [PdfDocumentCoreEngine]. */
  internal fun rebuildCleanXref(bytes: ByteArray, overrideRootId: Int? = null): ByteArray =
    PdfDocumentCoreEngine.rebuildCleanXref(bytes, overrideRootId)

  private fun findMatchingEndObj(raw: String, fromIndex: Int): Int {
    var cursor = fromIndex
    while (cursor < raw.length) {
      val nextStream = raw.indexOf("stream", cursor)
      val nextEndObj = raw.indexOf("endobj", cursor)
      if (nextEndObj < 0) return -1
      if (nextStream in cursor until nextEndObj) {
        val afterEndStream = raw.indexOf("endstream", nextStream + 6)
        cursor = if (afterEndStream > nextStream) afterEndStream + 9 else nextEndObj
      } else {
        return nextEndObj
      }
    }
    return -1
  }
}
