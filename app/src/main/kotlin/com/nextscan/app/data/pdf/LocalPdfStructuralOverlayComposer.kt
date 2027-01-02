package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.PageCompositionBatch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Compositor vectorial estructural no destructivo en Kotlin puro: inyecta un flujo de
 * superposición aislado (`q <visual_cm> ... Q`) directamente sobre el diccionario `/Contents`
 * y `/Resources` clonado de la página objetivo sin rasterizar jamás el PDF original a JPEG.
 *
 * Preserva íntegros el texto vectorial seleccionable, tipografías incrustadas, vectores y demás
 * páginas del documento, respetando `/CropBox`, `/MediaBox` y `/Rotate` (`0°/90°/180°/270°`).
 */
internal object LocalPdfStructuralOverlayComposer {

  private val INDIRECT_REF_AT_START = Regex("""^(\d+)\s+(\d+)\s+R(?=$|[\s/\[\]()<>%])""")
  private val ANY_INDIRECT_REF = Regex("""(\d+\s+\d+\s+R)""")

  private data class DictEntryRange(val keyStart: Int, val valStart: Int, val valEnd: Int)

  /**
   * Compone [batch] sobre [pdfBytes] de forma puramente vectorial.
   *
   * Devuelve `null` únicamente si el PDF está cifrado o carece de estructura navegable válida,
   * permitiendo al llamador aplicar un respaldo controlado. Lanza [IllegalArgumentException] si
   * la página solicitada está fuera de rango.
   */
  fun composeOverlayOnPdf(pdfBytes: ByteArray, batch: PageCompositionBatch): ByteArray? {
    if (!PdfDocumentCoreEngine.isValidPdfHeader(pdfBytes)) return null
    val doc = PdfDocumentCoreEngine.openDocumentStructure(pdfBytes)
    if (doc.trailer.encryptRef != null) return null
    if (doc.orderedPages.isEmpty()) return null
    val rootRef = doc.trailer.rootRef ?: doc.rootId?.let { "$it 0 R" } ?: return null

    require(batch.page1Based in 1..doc.orderedPages.size) {
      "La página ${batch.page1Based} está fuera de rango (el PDF tiene ${doc.orderedPages.size} páginas)."
    }

    val targetPage = doc.orderedPages[batch.page1Based - 1]
    val box = PdfDocumentCoreEngine.resolvePageBoxPt(targetPage.headerPart, doc.byNum)
    val visualW = box.visualWidthPt.toFloat().coerceIn(72f, 4000f)
    val visualH = box.visualHeightPt.toFloat().coerceIn(72f, 4000f)

    val objectsMap = doc.objects.associateByTo(LinkedHashMap()) { it.objNum }
    var nextObjNum = doc.maxObjNum + 1
    val tag = "NsOv${doc.maxObjNum + 1}"

    fun addDictObj(body: String): Int {
      val id = nextObjNum++
      objectsMap[id] = PdfRawObjectCodec.ParsedPdfObject(id, 0, body, null)
      return id
    }

    fun addStreamObj(dict: String, bytes: ByteArray): Int {
      val id = nextObjNum++
      objectsMap[id] = PdfRawObjectCodec.ParsedPdfObject(id, 0, dict, bytes)
      return id
    }

    val fontRefs = LinkedHashMap<String, Int>()
    val gsRefs = LinkedHashMap<String, Int>()
    val xObjRefs = LinkedHashMap<String, Int>()

    fun resolveFont(familyClass: String, bold: Boolean, italic: Boolean): String {
      val suffix = LocalPdfLayerOpsEmitter.resolveFontResource(familyClass, bold, italic)
      val resName = "F$tag$suffix"
      if (!fontRefs.containsKey(resName)) {
        val baseFont = LocalPdfLayerOpsEmitter.baseFontForSuffix(suffix)
        fontRefs[resName] = addDictObj("<< /Type /Font /Subtype /Type1 /BaseFont /$baseFont /Encoding /WinAnsiEncoding >>")
      }
      return resName
    }

    fun resolveAlphaGs(alpha: Float): String {
      val pct = (alpha.coerceIn(0.02f, 1.0f) * 100f).roundToInt().coerceIn(2, 100)
      val resName = "GS${tag}A$pct"
      if (!gsRefs.containsKey(resName)) {
        val a = pct / 100f
        gsRefs[resName] = addDictObj(fmt("<< /Type /ExtGState /ca %.2f /CA %.2f >>", a, a))
      }
      return resName
    }

    val baseResDict = resolveEffectiveResourcesDict(targetPage.headerPart, objectsMap)
    val existingExtGsSub =
      findTopLevelEntry(baseResDict, "ExtGState")?.let { entry ->
        resolveDictString(baseResDict.substring(entry.valStart, entry.valEnd).trim(), objectsMap)
      }

    fun resolveHighlightGs(): String {
      val existingHi = existingExtGsSub?.let { findTopLevelEntry(it, "GSHi") }
      if (existingHi == null) {
        if (!gsRefs.containsKey("GSHi")) {
          gsRefs["GSHi"] = addDictObj("<< /Type /ExtGState /ca 0.35 /CA 0.35 >>")
        }
        return "GSHi"
      }
      val existingVal = existingExtGsSub.substring(existingHi.valStart, existingHi.valEnd).trim()
      val existingBody = resolveDictString(existingVal, objectsMap).orEmpty()
      return if (existingBody.contains("/ca 0.35")) "GSHi" else resolveAlphaGs(0.35f)
    }

    val ops = StringBuilder()
    var imgIdx = 1
    for (layer in batch.layers) {
      when (layer) {
        is PageComposerLayer.HighlightBox ->
          LocalPdfLayerOpsEmitter.appendHighlightOps(ops, layer, visualW, visualH, resolveHighlightGs())
        is PageComposerLayer.TextBox ->
          LocalPdfLayerOpsEmitter.appendTextBoxOps(ops, layer, visualW, visualH, ::resolveFont)
        is PageComposerLayer.ShapeBox -> {
          val opq = layer.opacity.coerceIn(0.05f, 1f)
          val strokeGs = if (opq < 0.99f) resolveAlphaGs(opq) else null
          val effFill = (layer.fillAlpha.coerceIn(0.02f, 1f) * opq).coerceIn(0.02f, 1f)
          val fillGs = if (layer.filled) resolveAlphaGs(effFill) else resolveAlphaGs(0.16f)
          LocalPdfShapeOps.appendShapeOps(ops, layer, visualW, visualH, strokeGs, fillGs)
        }
        is PageComposerLayer.StampBox ->
          LocalPdfShapeOps.appendStampOps(ops, layer, visualW, visualH, resolveAlphaGs(0.16f), ::resolveFont)
        is PageComposerLayer.ImageBox -> {
          LocalPdfVectorWriter.encodeOverlayImage(layer.imageBytes, maxSidePx = 2200, preferAlpha = true)?.let { enc ->
            val name = "Im${tag}L${imgIdx++}"
            xObjRefs[name] = LocalPdfVectorWriter.buildImageXObjectStreams(enc, ::addStreamObj)
            LocalPdfLayerOpsEmitter.appendImageOps(
              ops, name, enc, layer.xNorm, layer.yNorm, layer.widthNorm, layer.heightNorm,
              layer.keepAspectRatio, visualW, visualH, layer.rotationDeg,
            )
          }
        }
        is PageComposerLayer.SignatureBox -> {
          LocalPdfVectorWriter.encodeOverlayImage(layer.signaturePng, maxSidePx = 1400, preferAlpha = true)?.let { enc ->
            val name = "Im${tag}S${imgIdx++}"
            xObjRefs[name] = LocalPdfVectorWriter.buildImageXObjectStreams(enc, ::addStreamObj)
            val dateFont = if (!layer.dateLabel.isNullOrBlank()) resolveFont("sans", false, false) else "FReg"
            LocalPdfLayerOpsEmitter.appendSignatureOps(ops, name, enc, layer, visualW, visualH, dateFont)
          }
        }
      }
    }

    val overlayText = "q ${visualToPdfCm(box)}\n${ops}Q\n"
    val overlayBytes = overlayText.toByteArray(Charsets.ISO_8859_1)
    val overlayStreamId = addStreamObj("<< /Length ${overlayBytes.size} >>", overlayBytes)

    // Fusionar `/Resources` clonado en un objeto nuevo para no contaminar otras páginas
    var mergedResDict = baseResDict
    mergedResDict = mergeResourceSubDict(mergedResDict, "Font", fontRefs, objectsMap)
    mergedResDict = mergeResourceSubDict(mergedResDict, "ExtGState", gsRefs, objectsMap)
    mergedResDict = mergeResourceSubDict(mergedResDict, "XObject", xObjRefs, objectsMap)
    val newResId = addDictObj(mergedResDict)

    // Aislar los flujos `/Contents` previos entre `q` y `Q` antes de anexar nuestra capa vectorial
    val existingRefs = extractExistingContentRefs(targetPage.headerPart, objectsMap)
    val newContentsValue =
      if (existingRefs.isEmpty()) {
        "$overlayStreamId 0 R"
      } else {
        val qOpenBytes = "q\n".toByteArray(Charsets.ISO_8859_1)
        val qCloseBytes = "\nQ\n".toByteArray(Charsets.ISO_8859_1)
        val qOpenId = addStreamObj("<< /Length ${qOpenBytes.size} >>", qOpenBytes)
        val qCloseId = addStreamObj("<< /Length ${qCloseBytes.size} >>", qCloseBytes)
        val combined = buildList(existingRefs.size + 3) {
          add("$qOpenId 0 R")
          addAll(existingRefs)
          add("$qCloseId 0 R")
          add("$overlayStreamId 0 R")
        }
        "[ ${combined.joinToString(" ")} ]"
      }

    var updatedPageHeader = setOrInsertTopLevelEntry(targetPage.headerPart.trim(), "Resources", "$newResId 0 R")
    updatedPageHeader = setOrInsertTopLevelEntry(updatedPageHeader, "Contents", newContentsValue)
    objectsMap[targetPage.objNum] = targetPage.copy(headerPart = updatedPageHeader)

    val fileIdHex = PdfDocumentCoreEngine.computePdfFileIdHex(pdfBytes + overlayBytes)
    return PdfRawObjectCodec.writePdfDocument(
      objects = objectsMap.values.toList(),
      rootRef = rootRef,
      infoRef = doc.trailer.infoRef,
      encryptRef = null,
      fileIdHex = fileIdHex,
      pdfVersion = "1.4",
    )
  }

  /** Mapea coordenadas visuales derechas `[0..visualW, 0..visualH]` al espacio de usuario PDF (paridad con Rust). */
  private fun visualToPdfCm(box: PdfDocumentCoreEngine.PdfPageBoxMetrics): String {
    val cx0 = box.x0
    val cy0 = box.y0
    val cx1 = box.x0 + box.widthPt
    val cy1 = box.y0 + box.heightPt
    return when (box.rotateDeg) {
      90 -> fmt("0 1 -1 0 %.2f %.2f cm", cx1, cy0)
      180 -> fmt("-1 0 0 -1 %.2f %.2f cm", cx1, cy1)
      270 -> fmt("0 -1 1 0 %.2f %.2f cm", cx0, cy1)
      else -> fmt("1 0 0 1 %.2f %.2f cm", cx0, cy0)
    }
  }

  private fun resolveEffectiveResourcesDict(
    pageHeader: String,
    objectsMap: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): String {
    val rawValue =
      PdfPageTreeNavigator.findInheritedValue(pageHeader, objectsMap) { header ->
        val trimmed = header.trim()
        val entry = findTopLevelEntry(trimmed, "Resources") ?: return@findInheritedValue null
        trimmed.substring(entry.valStart, entry.valEnd).trim()
      } ?: return "<< >>"

    val resolved = resolveDictString(rawValue, objectsMap)
    return if (resolved != null && resolved.startsWith("<<") && resolved.endsWith(">>")) resolved else "<< >>"
  }

  private fun mergeResourceSubDict(
    resDict: String,
    subKey: String,
    newEntries: Map<String, Int>,
    objectsMap: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): String {
    if (newEntries.isEmpty()) return resDict
    val additions = newEntries.entries.joinToString(" ") { "/${it.key} ${it.value} 0 R" }
    val existingEntry = findTopLevelEntry(resDict, subKey)
    if (existingEntry == null) {
      return setOrInsertTopLevelEntry(resDict, subKey, "<< $additions >>")
    }
    val rawVal = resDict.substring(existingEntry.valStart, existingEntry.valEnd).trim()
    val existingSub = resolveDictString(rawVal, objectsMap)
    val mergedSub =
      if (existingSub != null && existingSub.startsWith("<<") && existingSub.endsWith(">>")) {
        "${existingSub.dropLast(2).trimEnd()} $additions >>"
      } else {
        "<< $additions >>"
      }
    return resDict.replaceRange(existingEntry.valStart, existingEntry.valEnd, mergedSub)
  }

  private fun extractExistingContentRefs(
    pageHeader: String,
    objectsMap: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): List<String> {
    val trimmed = pageHeader.trim()
    val entry = findTopLevelEntry(trimmed, "Contents") ?: return emptyList()
    val rawVal = trimmed.substring(entry.valStart, entry.valEnd).trim()
    if (rawVal.startsWith("[")) {
      return ANY_INDIRECT_REF.findAll(rawVal).map { it.groupValues[1] }.toList()
    }
    val refMatch = INDIRECT_REF_AT_START.find(rawVal) ?: return emptyList()
    val targetNum = refMatch.groupValues[1].toIntOrNull() ?: return emptyList()
    val targetBody = objectsMap[targetNum]?.headerPart?.trim().orEmpty()
    return if (targetBody.startsWith("[") && targetBody.endsWith("]")) {
      ANY_INDIRECT_REF.findAll(targetBody).map { it.groupValues[1] }.toList()
    } else {
      listOf("${refMatch.groupValues[1]} ${refMatch.groupValues[2]} R")
    }
  }

  private fun resolveDictString(
    rawVal: String,
    objectsMap: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
  ): String? {
    val trimmed = rawVal.trim()
    if (trimmed.startsWith("<<") && trimmed.endsWith(">>")) return trimmed
    val refMatch = INDIRECT_REF_AT_START.find(trimmed) ?: return null
    val num = refMatch.groupValues[1].toIntOrNull() ?: return null
    return objectsMap[num]?.headerPart?.trim()
  }

  private fun setOrInsertTopLevelEntry(dict: String, key: String, newValue: String): String {
    val existing = findTopLevelEntry(dict, key)
    if (existing != null) {
      return dict.replaceRange(existing.valStart, existing.valEnd, newValue)
    }
    if (!dict.endsWith(">>")) return dict
    return "${dict.dropLast(2).trimEnd()} /$key $newValue >>"
  }

  private fun findTopLevelEntry(dict: String, targetKey: String): DictEntryRange? {
    if (!dict.startsWith("<<") || !dict.endsWith(">>")) return null
    val limit = dict.length - 2
    var i = 2
    while (i < limit) {
      i = skipWsAndComments(dict, i, limit)
      if (i >= limit) break
      if (dict[i] != '/') return null
      val keyStart = i
      val nameEnd = scanTokenEnd(dict, i + 1, limit)
      val keyName = dict.substring(i + 1, nameEnd)
      val valStart = skipWsAndComments(dict, nameEnd, limit)
      if (valStart >= limit) return null
      val valEnd = parseValueEnd(dict, valStart, limit)
      if (valEnd <= valStart) return null
      if (keyName == targetKey) return DictEntryRange(keyStart, valStart, valEnd)
      i = valEnd
    }
    return null
  }

  private fun parseValueEnd(s: String, start: Int, limit: Int): Int {
    if (start >= limit) return -1
    val ch = s[start]
    if (ch == '<' && start + 1 < limit && s[start + 1] == '<') {
      return PdfRawObjectCodec.findBalancedDictEnd(s, start)
    }
    if (ch == '[') return findBalancedArrayEnd(s, start, limit)
    if (ch == '(') return PdfRawObjectParserHelpers.parsePdfLiteralString(s, start)?.second ?: -1
    if (ch == '<') {
      val close = s.indexOf('>', start + 1)
      return if (close in (start + 1) until limit) close + 1 else -1
    }
    if (ch == '/') return scanTokenEnd(s, start + 1, limit)
    val refMatch = INDIRECT_REF_AT_START.find(s.substring(start, limit))
    if (refMatch != null) return start + refMatch.range.last + 1
    return scanTokenEnd(s, start, limit)
  }

  private fun findBalancedArrayEnd(s: String, openIdx: Int, limit: Int): Int {
    var depth = 0
    var i = openIdx
    while (i < limit) {
      val ch = s[i]
      when (ch) {
        '(' -> i = PdfRawObjectParserHelpers.parsePdfLiteralString(s, i)?.second ?: (i + 1)
        '[' -> {
          depth++
          i++
        }
        ']' -> {
          depth--
          i++
          if (depth == 0) return i
        }
        else -> i++
      }
    }
    return -1
  }

  private fun skipWsAndComments(s: String, start: Int, limit: Int): Int {
    var i = start
    while (i < limit) {
      val ch = s[i]
      if (ch in " \t\r\n\u000C") {
        i++
      } else if (ch == '%') {
        while (i < limit && s[i] != '\n' && s[i] != '\r') i++
      } else {
        break
      }
    }
    return i
  }

  private fun scanTokenEnd(s: String, start: Int, limit: Int): Int {
    var i = start
    while (i < limit && s[i] !in " \t\r\n\u000C()<>[]{}/%") i++
    return i
  }

  private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)
}
