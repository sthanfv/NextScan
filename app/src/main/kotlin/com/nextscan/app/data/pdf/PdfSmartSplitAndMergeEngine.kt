package com.nextscan.app.data.pdf

import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.domain.model.EditablePdfPage
import com.nextscan.app.domain.model.PdfSplitPart

/**
 * Motor de división y unión inteligente de PDFs (100 % offline):
 * - División por **peso máximo** (ej. `< 2 MB` para portales de trámites).
 * - División **cada N páginas**.
 * - Separación de **páginas impares y pares** (ideal para escaneo dúplex).
 * - Unión múltiple con generación automática de **Tabla de Contenidos (`/Outlines`)** ISO 32000-1.
 */
object PdfSmartSplitAndMergeEngine {

  private val OUTLINES_EXISTING_REGEX = Regex("""/Outlines\s+\d+\s+\d+\s+R""")
  private val CATALOG_TYPE_REGEX = Regex("""/Type\s*/Catalog\b""")

  /** Divide un PDF en partes intentando mantener cada una por debajo de [maxBytesPerPart]. */
  fun splitByMaxSizeBytes(
    engine: NativeScanEngine,
    pdfBytes: ByteArray,
    totalPages: Int,
    maxBytesPerPart: Long,
  ): Result<List<PdfSplitPart>> =
    runCatching {
      require(totalPages >= 1) { "El documento no tiene páginas válidas." }
      require(maxBytesPerPart >= 1024L) { "El peso máximo debe ser al menos 1 KB." }
      if (pdfBytes.size.toLong() <= maxBytesPerPart || totalPages == 1) {
        return@runCatching listOf(
          PdfSplitPart(
            suffix = "parte_1",
            labelEs = "Parte 1 (págs. 1–$totalPages)",
            pageRangeLabel = "1–$totalPages",
            pdfBytes = pdfBytes,
            pageCount = totalPages,
            exceedsTargetSize = pdfBytes.size.toLong() > maxBytesPerPart,
          ),
        )
      }
      val parts = mutableListOf<PdfSplitPart>()
      var start = 1
      var partIdx = 1
      while (start <= totalPages) {
        var bestEnd = start
        var bestBytes = engine.splitPdfRange(pdfBytes, start, start).getOrThrow()
        var exceeds = bestBytes.size.toLong() > maxBytesPerPart

        if (!exceeds && start < totalPages) {
          var low = start + 1
          var high = totalPages
          while (low <= high) {
            val mid = (low + high) / 2
            val candidate = engine.splitPdfRange(pdfBytes, start, mid).getOrThrow()
            if (candidate.size.toLong() <= maxBytesPerPart) {
              bestEnd = mid
              bestBytes = candidate
              low = mid + 1
            } else {
              high = mid - 1
            }
          }
        }
        val count = bestEnd - start + 1
        val rangeLbl = if (start == bestEnd) "$start" else "$start–$bestEnd"
        parts += PdfSplitPart(
          suffix = "parte_${partIdx}_p${rangeLbl.replace('–', '-')}",
          labelEs = "Parte $partIdx (págs. $rangeLbl)",
          pageRangeLabel = rangeLbl,
          pdfBytes = bestBytes,
          pageCount = count,
          exceedsTargetSize = exceeds,
        )
        start = bestEnd + 1
        partIdx++
      }
      parts
    }

  /** Divide un PDF en fragmentos consecutivos de [pagesPerChunk] páginas cada uno. */
  fun splitEveryNPages(
    engine: NativeScanEngine,
    pdfBytes: ByteArray,
    totalPages: Int,
    pagesPerChunk: Int,
  ): Result<List<PdfSplitPart>> =
    runCatching {
      require(totalPages >= 1) { "El documento no tiene páginas válidas." }
      val step = pagesPerChunk.coerceIn(1, totalPages)
      val parts = mutableListOf<PdfSplitPart>()
      var start = 1
      var idx = 1
      while (start <= totalPages) {
        val end = (start + step - 1).coerceAtMost(totalPages)
        val chunkBytes = engine.splitPdfRange(pdfBytes, start, end).getOrThrow()
        val rangeLbl = if (start == end) "$start" else "$start–$end"
        parts += PdfSplitPart(
          suffix = "p${rangeLbl.replace('–', '-')}",
          labelEs = "Parte $idx (págs. $rangeLbl)",
          pageRangeLabel = rangeLbl,
          pdfBytes = chunkBytes,
          pageCount = end - start + 1,
        )
        start = end + 1
        idx++
      }
      parts
    }

  /** Separa un PDF de 2 o más páginas en dos documentos: páginas impares y páginas pares. */
  fun splitOddEven(
    engine: NativeScanEngine,
    pdfBytes: ByteArray,
    totalPages: Int,
  ): Result<List<PdfSplitPart>> =
    runCatching {
      require(totalPages >= 2) { "Se necesitan al menos 2 páginas para separar impares y pares." }
      val oddSpecs = (1..totalPages step 2).map { EditablePdfPage(uid = "odd-$it", sourcePage1Based = it) }
      val evenSpecs = (2..totalPages step 2).map { EditablePdfPage(uid = "even-$it", sourcePage1Based = it) }
      val oddBytes = engine.reorderAndTransformPdf(pdfBytes, oddSpecs).getOrThrow()
      val evenBytes = engine.reorderAndTransformPdf(pdfBytes, evenSpecs).getOrThrow()
      listOf(
        PdfSplitPart("impares", "Páginas impares (${oddSpecs.size})", "1, 3, 5…", oddBytes, oddSpecs.size),
        PdfSplitPart("pares", "Páginas pares (${evenSpecs.size})", "2, 4, 6…", evenBytes, evenSpecs.size),
      )
    }

  /**
   * Une múltiples PDFs y añade automáticamente una **Tabla de Contenidos (`/Outlines`)** estándar
   * donde cada marcador apunta exactamente a la primera página del documento original unido.
   */
  fun mergeWithOutlines(
    engine: NativeScanEngine,
    documents: List<Pair<String, ByteArray>>,
  ): Result<ByteArray> =
    runCatching {
      require(documents.size >= 2) { "Selecciona al menos 2 documentos PDF para unir con índice." }
      val chapters = ArrayList<Pair<String, Int>>(documents.size)
      var runningOffset = 0
      for ((idx, pair) in documents.withIndex()) {
        val (rawTitle, bytes) = pair
        val count = engine.inspectPdfPageCount(bytes).getOrDefault(0).coerceAtLeast(1)
        val cleanTitle = rawTitle.trim().removeSuffix(".pdf").ifBlank { "Documento ${idx + 1}" }.take(96)
        chapters += cleanTitle to runningOffset
        runningOffset += count
      }
      val mergedBytes = engine.mergePdfs(documents.map { it.second }).getOrThrow()
      injectOutlinesIntoPdf(mergedBytes, chapters)
    }

  /** Inyecta un árbol `/Outlines` válido apuntando a los índices 0-based dados. */
  internal fun injectOutlinesIntoPdf(pdfBytes: ByteArray, chapters: List<Pair<String, Int>>): ByteArray {
    if (chapters.isEmpty()) return pdfBytes
    val trailer = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
    val unpacked = PdfRawObjectCodec.unpackObjectStreams(trailer.objects)
    val byNum = unpacked.associateBy { it.objNum }
    val orderedPages = PdfPageTreeNavigator.collectOrderedPageObjects(byNum, trailer.rootRef)
    val rootId = trailer.rootRef?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.toIntOrNull()
      ?: unpacked.firstOrNull { CATALOG_TYPE_REGEX.containsMatchIn(it.headerPart) }?.objNum
      ?: return pdfBytes
    val validChapters = chapters.mapNotNull { (title, page0) ->
      orderedPages.getOrNull(page0)?.objNum?.let { pageObjNum -> title to pageObjNum }
    }
    if (validChapters.isEmpty()) return pdfBytes

    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val xrefIdx = Regex("""(?m)^xref\r?\n""").findAll(raw).lastOrNull()?.range?.first ?: raw.length
    var body = raw.substring(0, xrefIdx)
    val maxExistingId = unpacked.maxOfOrNull { it.objNum } ?: 1
    val outlinesRootId = maxExistingId + 1
    val firstItemId = outlinesRootId + 1
    val lastItemId = firstItemId + validChapters.size - 1

    // Actualiza el diccionario /Catalog para apuntar al nuevo /Outlines
    val catalogRegex = Regex("""(?m)^$rootId\s+\d+\s+obj\b(.*?)endobj""", RegexOption.DOT_MATCHES_ALL)
    val catalogMatch = catalogRegex.find(body) ?: return pdfBytes
    val oldCatalog = catalogMatch.groupValues[1]
    val newCatalog =
      when {
        OUTLINES_EXISTING_REGEX.containsMatchIn(oldCatalog) ->
          OUTLINES_EXISTING_REGEX.replaceFirst(oldCatalog, "/Outlines $outlinesRootId 0 R")
        oldCatalog.contains(">>") ->
          oldCatalog.replaceFirst(">>", " /Outlines $outlinesRootId 0 R >>")
        else -> oldCatalog
      }
    body = body.replaceRange(catalogMatch.range, "$rootId 0 obj${newCatalog}endobj")

    val extra = StringBuilder()
    extra.append(
      "$outlinesRootId 0 obj\n<< /Type /Outlines /First $firstItemId 0 R /Last $lastItemId 0 R /Count ${validChapters.size} >>\nendobj\n",
    )
    validChapters.forEachIndexed { idx, (title, pageObjNum) ->
      val itemId = firstItemId + idx
      val prevPart = if (idx > 0) " /Prev ${itemId - 1} 0 R" else ""
      val nextPart = if (idx < validChapters.size - 1) " /Next ${itemId + 1} 0 R" else ""
      val literal = LocalPdfStreamBuilder.pdfWinAnsiLiteral(title)
      extra.append(
        "$itemId 0 obj\n<< /Title $literal /Parent $outlinesRootId 0 R$prevPart$nextPart /Dest [$pageObjNum 0 R /Fit] >>\nendobj\n",
      )
    }
    val combined = (body + extra.toString()).toByteArray(Charsets.ISO_8859_1)
    return PdfRepairEngine.rebuildCleanXref(combined, overrideRootId = rootId)
  }
}
