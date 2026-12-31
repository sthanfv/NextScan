package com.nextscan.app.data.pdf

/**
 * Navegador reutilizable del árbol de páginas PDF (`/Catalog -> /Pages -> /Kids`) con límite de
 * profundidad, protección contra ciclos y herencia de atributos `/CropBox`, `/MediaBox` y `/Rotate`.
 */
internal object PdfPageTreeNavigator {

  const val MAX_TREE_DEPTH = 16
  val ANCHORED_REF = Regex("""^\s*(\d+)\s+\d+\s+R""")
  private val PARENT_REF = Regex("""/Parent\s+(\d+)\s+\d+\s+R""")
  private val PAGES_REF = Regex("""/Pages\s+(\d+)\s+\d+\s+R""")
  private val TYPE_PAGES = Regex("""/Type\s*/Pages\b""")
  private val TYPE_PAGE = Regex("""/Type\s*/Page\b(?!s)""")
  private val ANY_REF = Regex("""(\d+)\s+\d+\s+R""")
  private val NUM_PATTERN = Regex("""-?\d+(?:\.\d+)?""")

  fun collectOrderedPageObjects(
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    rootRef: String?,
  ): List<PdfRawObjectCodec.ParsedPdfObject> {
    val rootNum = rootRef?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.toIntOrNull()
    val pagesRef = rootNum?.let { byNum[it]?.headerPart }?.let { PAGES_REF.find(it)?.groupValues?.get(1)?.toIntOrNull() }
    val visited = HashSet<Int>()
    val result = ArrayList<PdfRawObjectCodec.ParsedPdfObject>()
    fun walk(nodeNum: Int, depth: Int) {
      if (depth > MAX_TREE_DEPTH || !visited.add(nodeNum)) return
      val node = byNum[nodeNum] ?: return
      val h = node.headerPart
      if (TYPE_PAGES.containsMatchIn(h)) {
        ANY_REF.findAll(extractArraySlice(h, "Kids").orEmpty()).forEach { m ->
          m.groupValues[1].toIntOrNull()?.let { walk(it, depth + 1) }
        }
      } else if (TYPE_PAGE.containsMatchIn(h)) {
        result += node
      }
    }
    if (pagesRef != null) walk(pagesRef, 0)
    if (result.isEmpty()) {
      byNum.values.forEach { obj ->
        if (TYPE_PAGE.containsMatchIn(obj.headerPart)) result += obj
      }
    }
    return result
  }

  fun <T> findInheritedValue(
    header: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    extractor: (String) -> T?,
  ): T? {
    var cur: String? = header
    var depth = 0
    val visited = HashSet<Int>()
    while (cur != null && depth <= MAX_TREE_DEPTH) {
      extractor(cur)?.let { return it }
      val parentNum = PARENT_REF.find(cur)?.groupValues?.get(1)?.toIntOrNull() ?: return null
      if (!visited.add(parentNum)) return null
      cur = byNum[parentNum]?.headerPart
      depth++
    }
    return null
  }

  fun extractArraySlice(header: String, key: String): String? {
    val idx = header.indexOf("/$key")
    if (idx < 0) return null
    val open = header.indexOf('[', idx + key.length + 1)
    if (open < 0 || open - idx > 24) return null
    val close = header.indexOf(']', open + 1)
    return if (close > open) header.substring(open + 1, close) else null
  }

  fun extractBoxValues(header: String, key: String): DoubleArray? {
    val slice = extractArraySlice(header, key) ?: return null
    val nums = NUM_PATTERN.findAll(slice).mapNotNull { it.value.toDoubleOrNull() }.toList()
    if (nums.size < 4) return null
    return doubleArrayOf(
      minOf(nums[0], nums[2]),
      minOf(nums[1], nums[3]),
      maxOf(nums[0], nums[2]),
      maxOf(nums[1], nums[3]),
    )
  }

  fun normalizeRotationDeg(rawRotate: Int): Int {
    val mod = ((rawRotate % 360) + 360) % 360
    return if (mod == 90 || mod == 180 || mod == 270) mod else 0
  }
}
