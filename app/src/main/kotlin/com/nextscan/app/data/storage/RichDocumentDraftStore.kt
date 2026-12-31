package com.nextscan.app.data.storage

import android.content.Context
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DocumentMarginPreset
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocFontFamily
import com.nextscan.app.domain.model.RichDocumentDraft
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Almacén atómico local y endurecido del borrador en curso del **Redactor Profesional de Documentos**
 * (`filesDir/documents/.rich_writer_draft.json`), con confinamiento de ruta canónica, límite de
 * tamaño, saneamiento de campos y validación numérica finita ante archivos alterados o corruptos.
 */
object RichDocumentDraftStore {

  private const val DRAFT_FILE_NAME = ".rich_writer_draft.json"
  internal const val MAX_DRAFT_BYTES = 1_500_000L
  internal const val MAX_BLOCKS = 120
  internal const val MAX_LIST_ITEMS = 80
  internal const val MAX_TABLE_COLS = 8
  internal const val MAX_TABLE_ROWS = 200

  private val ioLock = Any()

  private fun confinedDraftFile(context: Context): File? {
    val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
    val target = File(docsDir, DRAFT_FILE_NAME)
    val baseCanon = runCatching { docsDir.canonicalPath }.getOrNull() ?: return null
    val targetCanon = runCatching { target.canonicalPath }.getOrNull() ?: return null
    return if (targetCanon.startsWith(baseCanon + File.separator)) target else null
  }

  /** Guarda el borrador de forma atómica y thread-safe devolviendo `true` solo si se persistió completo. */
  fun saveDraft(context: Context, draft: RichDocumentDraft): Boolean =
    synchronized(ioLock) {
      var tmpFile: File? = null
      runCatching {
        val dst = confinedDraftFile(context) ?: return@synchronized false
        val root =
          JSONObject()
            .put("title", sanitizeSingleLine(draft.title, 72))
            .put("folder", VaultMetadataStore.sanitizeFolderName(draft.folder))
            .put("pageFormat", draft.pageFormat.name)
            .put("landscape", draft.landscape)
            .put("marginPreset", draft.marginPreset.name)
            .put("fontFamily", draft.fontFamily.name)
            .put("headerText", sanitizeSingleLine(draft.headerText, 90))
            .put("footerText", sanitizeSingleLine(draft.footerText, 80))
            .put("showPageNumbers", draft.showPageNumbers)
            .put("blocks", encodeBlocks(draft.blocks.take(MAX_BLOCKS)))
        val payload = root.toString().toByteArray(Charsets.UTF_8)
        if (payload.size > MAX_DRAFT_BYTES) return@synchronized false
        val tmp = File(dst.parentFile, "$DRAFT_FILE_NAME.${UUID.randomUUID()}.tmp")
        tmpFile = tmp
        tmp.writeBytes(payload)
        if (!tmp.renameTo(dst)) {
          tmp.copyTo(dst, overwrite = true)
          tmp.delete()
        }
        tmpFile = null
        true
      }.getOrElse {
        runCatching { tmpFile?.delete() }
        false
      }
    }

  fun loadDraft(context: Context, savedSignaturePng: ByteArray? = null): RichDocumentDraft? =
    runCatching {
      val file = confinedDraftFile(context) ?: return null
      if (!file.exists() || !file.isFile) return null
      val size = file.length()
      if (size <= 2L || size > MAX_DRAFT_BYTES) return null
      val root = JSONObject(file.readText(Charsets.UTF_8))
      val blocks = decodeBlocks(root.optJSONArray("blocks"), savedSignaturePng)
      if (blocks.isEmpty()) return null
      val cleanTitle = sanitizeSingleLine(root.optString("title", "Documento profesional"), 72)
        .ifBlank { "Documento profesional" }
      RichDocumentDraft(
        title = cleanTitle,
        folder = VaultMetadataStore.sanitizeFolderName(root.optString("folder", "")),
        pageFormat = PdfPageFormat.entries.firstOrNull { it.name == root.optString("pageFormat") } ?: PdfPageFormat.CARTA,
        landscape = root.optBoolean("landscape", false),
        marginPreset = DocumentMarginPreset.entries.firstOrNull { it.name == root.optString("marginPreset") } ?: DocumentMarginPreset.NORMAL,
        fontFamily = RichDocFontFamily.entries.firstOrNull { it.name == root.optString("fontFamily") } ?: RichDocFontFamily.SANS,
        headerText = sanitizeSingleLine(root.optString("headerText", ""), 90),
        footerText = sanitizeSingleLine(root.optString("footerText", ""), 80),
        showPageNumbers = root.optBoolean("showPageNumbers", true),
        blocks = blocks,
      )
    }.getOrNull()

  fun clearDraft(context: Context) {
    synchronized(ioLock) { runCatching { confinedDraftFile(context)?.delete() } }
  }

  private fun encodeBlocks(blocks: List<RichDocBlock>): JSONArray {
    val arr = JSONArray()
    blocks.forEach { b ->
      val o = JSONObject().put("id", b.id)
      when (b) {
        is RichDocBlock.Heading ->
          o.put("type", "heading").put("text", b.text).put("level", b.level)
            .put("align", b.alignment.name).put("color", b.colorRgb and 0xFFFFFF)
        is RichDocBlock.Paragraph ->
          o.put("type", "paragraph").put("text", b.text).put("align", b.alignment.name)
            .put("bold", b.isBold).put("italic", b.isItalic).put("underline", b.isUnderline)
            .put("size", sanitizeFloat(b.fontSizePt, 11.5f, 8f, 28f).toDouble())
            .put("spacing", sanitizeFloat(b.lineSpacingMult, 1.35f, 1.05f, 2.2f).toDouble())
            .put("indent", sanitizeFloat(b.firstLineIndentPt, 0f, 0f, 36f).toDouble())
            .put("color", b.colorRgb and 0xFFFFFF)
        is RichDocBlock.BulletList ->
          o.put("type", "list").put("ordered", b.ordered)
            .put("size", sanitizeFloat(b.fontSizePt, 11.5f, 8.5f, 22f).toDouble())
            .put("align", b.alignment.name).put("items", JSONArray(b.items.take(MAX_LIST_ITEMS)))
        is RichDocBlock.Table -> {
          val rowsArr = JSONArray()
          b.rows.take(MAX_TABLE_ROWS).forEach { r -> rowsArr.put(JSONArray(r.take(MAX_TABLE_COLS))) }
          o.put("type", "table").put("headers", JSONArray(b.headers.take(MAX_TABLE_COLS))).put("rows", rowsArr)
            .put("accent", b.accentRgb and 0xFFFFFF).put("striped", b.stripedRows)
        }
        is RichDocBlock.Callout ->
          o.put("type", "callout").put("title", b.title).put("body", b.body).put("accent", b.accentRgb and 0xFFFFFF)
        is RichDocBlock.Divider -> o.put("type", "divider")
        is RichDocBlock.PageBreak -> o.put("type", "page_break")
        is RichDocBlock.SignatureBlock ->
          o.put("type", "signature").put("name", b.signerName).put("role", b.signerRole)
            .put("date", b.includeDate).put("align", b.alignment.name).put("hasSig", b.signaturePng != null)
      }
      arr.put(o)
    }
    return arr
  }

  private fun decodeBlocks(arr: JSONArray?, savedSignaturePng: ByteArray?): List<RichDocBlock> {
    if (arr == null) return emptyList()
    val count = arr.length().coerceAtMost(MAX_BLOCKS)
    return buildList {
      for (i in 0 until count) {
        val o = arr.optJSONObject(i) ?: continue
        val id = sanitizeSingleLine(o.optString("id"), 64).ifBlank { UUID.randomUUID().toString() }
        val align = ComposerTextAlignment.entries.firstOrNull { it.name == o.optString("align") } ?: ComposerTextAlignment.LEFT
        when (o.optString("type")) {
          "heading" -> add(
            RichDocBlock.Heading(
              id = id,
              text = sanitizeMultiLine(o.optString("text"), 300),
              level = o.optInt("level", 1).coerceIn(1, 3),
              alignment = align,
              colorRgb = o.optInt("color", 0x111114) and 0xFFFFFF,
            ),
          )
          "paragraph" -> add(
            RichDocBlock.Paragraph(
              id = id,
              text = sanitizeMultiLine(o.optString("text"), 4000),
              alignment = align,
              isBold = o.optBoolean("bold", false),
              isItalic = o.optBoolean("italic", false),
              isUnderline = o.optBoolean("underline", false),
              fontSizePt = sanitizeFloat(o.optDouble("size", 11.5).toFloat(), 11.5f, 8f, 28f),
              lineSpacingMult = sanitizeFloat(o.optDouble("spacing", 1.35).toFloat(), 1.35f, 1.05f, 2.2f),
              firstLineIndentPt = sanitizeFloat(o.optDouble("indent", 0.0).toFloat(), 0f, 0f, 36f),
              colorRgb = o.optInt("color", 0x111114) and 0xFFFFFF,
            ),
          )
          "list" -> {
            val itemsJson = o.optJSONArray("items")
            val itemCount = (itemsJson?.length() ?: 0).coerceAtMost(MAX_LIST_ITEMS)
            val items = List(itemCount) { idx -> sanitizeMultiLine(itemsJson?.optString(idx).orEmpty(), 500) }
            add(
              RichDocBlock.BulletList(
                id = id,
                items = items.ifEmpty { listOf("") },
                ordered = o.optBoolean("ordered", false),
                fontSizePt = sanitizeFloat(o.optDouble("size", 11.5).toFloat(), 11.5f, 8.5f, 22f),
                alignment = align,
              ),
            )
          }
          "table" -> {
            val hJson = o.optJSONArray("headers")
            val colCount = (hJson?.length() ?: 0).coerceIn(1, MAX_TABLE_COLS)
            val headers = List(colCount) { idx -> sanitizeSingleLine(hJson?.optString(idx).orEmpty(), 60) }
            val rJson = o.optJSONArray("rows")
            val rowCount = (rJson?.length() ?: 0).coerceAtMost(MAX_TABLE_ROWS)
            val rows = List(rowCount) { rIdx ->
              val rowArr = rJson?.optJSONArray(rIdx)
              List(colCount) { cIdx -> sanitizeMultiLine(rowArr?.optString(cIdx).orEmpty(), 240) }
            }
            add(
              RichDocBlock.Table(
                id = id,
                headers = headers,
                rows = rows,
                accentRgb = o.optInt("accent", 0x1E3A8A) and 0xFFFFFF,
                stripedRows = o.optBoolean("striped", true),
              ),
            )
          }
          "callout" -> add(
            RichDocBlock.Callout(
              id = id,
              title = sanitizeSingleLine(o.optString("title"), 120),
              body = sanitizeMultiLine(o.optString("body"), 1200),
              accentRgb = o.optInt("accent", 0x1D4ED8) and 0xFFFFFF,
            ),
          )
          "divider" -> add(RichDocBlock.Divider(id))
          "page_break" -> add(RichDocBlock.PageBreak(id))
          "signature" -> add(
            RichDocBlock.SignatureBlock(
              id = id,
              signerName = sanitizeSingleLine(o.optString("name"), 120),
              signerRole = sanitizeSingleLine(o.optString("role"), 140),
              includeDate = o.optBoolean("date", true),
              alignment = align,
              signaturePng = if (o.optBoolean("hasSig", false)) savedSignaturePng else null,
            ),
          )
        }
      }
    }
  }

  private fun sanitizeFloat(value: Float, fallback: Float, min: Float, max: Float): Float =
    if (value.isFinite()) value.coerceIn(min, max) else fallback

  private fun isDangerousBidiOrControl(ch: Char): Boolean {
    val code = ch.code
    return ch.isISOControl() || code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F
  }

  internal fun sanitizeSingleLine(raw: String, maxLen: Int): String =
    raw.filter { !isDangerousBidiOrControl(it) }.trim().take(maxLen)

  internal fun sanitizeMultiLine(raw: String, maxLen: Int): String =
    raw.replace("\r\n", "\n").filter { it == '\n' || !isDangerousBidiOrControl(it) }.take(maxLen)
}
