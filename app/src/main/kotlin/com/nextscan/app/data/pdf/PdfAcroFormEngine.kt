package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.FrequentUserProfile
import com.nextscan.app.domain.model.PdfAcroFieldType
import com.nextscan.app.domain.model.PdfAcroFieldUpdate
import com.nextscan.app.domain.model.PdfAcroFormField

/**
 * Motor puro Kotlin para formularios interactivos `AcroForm` (ISO 32000-1):
 * - Detecta campos de texto (`/FT /Tx`), casillas (`/FT /Btn`) y listas/desplegables (`/FT /Ch`).
 * - Escribe los valores `/V` (y `/AS` en casillas) y fija `/NeedAppearances true` de forma segura,
 *   sin ejecutar nunca scripts (`/JS`, `/AA`, `/XFA`).
 * - Sugiere autorrelleno desde **«Mis datos frecuentes»** según la etiqueta del campo.
 */
object PdfAcroFormEngine {

  private const val MAX_FIELDS = 120
  private const val MAX_INPUT_PDF_BYTES = 64 * 1024 * 1024
  private val FT_REGEX = Regex("""/FT\s*/(Tx|Btn|Ch)\b""")
  private val FF_REGEX = Regex("""/Ff\s+(\d+)""")
  private val FIELD_NAME_REGEX = Regex("""/T\s*\(((?:\\.|[^\\)])*)\)""")
  private val FIELD_LABEL_REGEX = Regex("""/TU\s*\(((?:\\.|[^\\)])*)\)""")
  private val VALUE_STR_REGEX = Regex("""/V\s*\(((?:\\.|[^\\)])*)\)""")
  private val VALUE_NAME_REGEX = Regex("""/V\s*/([^\s/\[\]<>()]+)""")
  private val AS_NAME_REGEX = Regex("""/AS\s*/([^\s/\[\]<>()]+)""")
  private val OPT_ARRAY_REGEX = Regex("""/Opt\s*\[([^]]*)]""", RegexOption.DOT_MATCHES_ALL)
  private val OPT_ITEM_REGEX = Regex("""\(((?:\\.|[^\\)])*)\)""")
  private val ACROFORM_REF_REGEX = Regex("""/AcroForm\s+(\d+)\s+\d+\s+R""")
  private val NEED_APPEARANCES_REGEX = Regex("""/NeedAppearances\s+(?:true|false)""")

  /** Detecta todos los campos editables `AcroForm` dentro del PDF. */
  fun inspectFormFields(pdfBytes: ByteArray): List<PdfAcroFormField> {
    if (pdfBytes.isEmpty()) return emptyList()
    return runCatching {
      val trailer = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
      val unpacked = PdfRawObjectCodec.unpackObjectStreams(trailer.objects)
      val fields = mutableListOf<PdfAcroFormField>()
      for (obj in unpacked) {
        if (fields.size >= MAX_FIELDS) break
        val h = obj.headerPart
        val ftMatch = FT_REGEX.find(h) ?: continue
        val type =
          when (ftMatch.groupValues[1]) {
            "Tx" -> PdfAcroFieldType.TEXT
            "Btn" -> PdfAcroFieldType.CHECKBOX
            "Ch" -> PdfAcroFieldType.CHOICE
            else -> continue
          }
        val rawName = FIELD_NAME_REGEX.find(h)?.groupValues?.get(1)?.let(::unescapePdfString).orEmpty()
        val rawLabel = FIELD_LABEL_REGEX.find(h)?.groupValues?.get(1)?.let(::unescapePdfString).orEmpty()
        val displayLabel = rawLabel.ifBlank { rawName }.ifBlank { "Campo ${obj.objNum}" }
        val ff = FF_REGEX.find(h)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val isReadOnly = (ff and 1) != 0
        val textVal = VALUE_STR_REGEX.find(h)?.groupValues?.get(1)?.let(::unescapePdfString).orEmpty()
        val vName = VALUE_NAME_REGEX.find(h)?.groupValues?.get(1).orEmpty()
        val asName = AS_NAME_REGEX.find(h)?.groupValues?.get(1).orEmpty()
        val checked =
          type == PdfAcroFieldType.CHECKBOX &&
            ((vName.isNotEmpty() && !vName.equals("Off", ignoreCase = true)) ||
              (asName.isNotEmpty() && !asName.equals("Off", ignoreCase = true)))
        val options =
          if (type == PdfAcroFieldType.CHOICE) {
            OPT_ARRAY_REGEX.find(h)?.groupValues?.get(1)?.let { arr ->
              OPT_ITEM_REGEX.findAll(arr).map { unescapePdfString(it.groupValues[1]) }.toList()
            }.orEmpty()
          } else {
            emptyList()
          }
        fields +=
          PdfAcroFormField(
            objNum = obj.objNum,
            fieldName = rawName.ifBlank { "campo_${obj.objNum}" },
            label = displayLabel,
            type = type,
            textValue = textVal,
            isChecked = checked,
            options = options,
            isReadOnly = isReadOnly,
          )
      }
      fields
    }.getOrDefault(emptyList())
  }

  /** Escribe los nuevos valores de los campos `AcroForm` y activa `/NeedAppearances true`. */
  fun fillFormFields(pdfBytes: ByteArray, updates: List<PdfAcroFieldUpdate>): Result<ByteArray> =
    runCatching {
      require(pdfBytes.isNotEmpty() && pdfBytes.size <= MAX_INPUT_PDF_BYTES) {
        "El archivo PDF está vacío o supera el tamaño seguro para formularios."
      }
      require(updates.isNotEmpty()) { "No hay cambios de formulario para guardar." }
      val trailer = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
      val rootId = trailer.rootRef?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.toIntOrNull() ?: 1
      val raw = String(pdfBytes, Charsets.ISO_8859_1)
      val xrefIdx = Regex("""(?m)^xref\r?\n""").findAll(raw).lastOrNull()?.range?.first ?: raw.length
      var body = raw.substring(0, xrefIdx)
      var applied = 0

      for (upd in updates.take(MAX_FIELDS)) {
        if (upd.objNum <= 0) continue
        val objRegex = Regex("""(?m)^${upd.objNum}\s+\d+\s+obj\b(.*?)endobj""", RegexOption.DOT_MATCHES_ALL)
        val m = objRegex.find(body) ?: continue
        val oldDict = m.groupValues[1]
        if (!FT_REGEX.containsMatchIn(oldDict)) continue
        val ff = FF_REGEX.find(oldDict)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if ((ff and 1) != 0) continue
        val newDict = updateFieldDict(oldDict, upd)
        body = body.replaceRange(m.range, "${upd.objNum} 0 obj${newDict}endobj")
        applied++
      }
      require(applied > 0) { "No se encontraron campos actualizables en el documento." }

      body = ensureNeedAppearances(body)
      PdfRepairEngine.rebuildCleanXref(body.toByteArray(Charsets.ISO_8859_1), overrideRootId = rootId)
    }

  /** Empareja un campo de formulario con un dato frecuente guardado del usuario. */
  fun suggestProfileValue(field: PdfAcroFormField, profile: FrequentUserProfile): String? {
    if (field.type != PdfAcroFieldType.TEXT) return null
    val key = "${field.fieldName} ${field.label}".lowercase()
    return when {
      listOf("email", "correo", "e-mail", "mail").any { key.contains(it) } -> profile.email.takeIf { it.isNotBlank() }
      listOf("telefono", "teléfono", "phone", "cel", "movil", "móvil", "tel").any { key.contains(it) } ->
        profile.phone.takeIf { it.isNotBlank() }
      listOf("cedula", "cédula", "dni", "documento", "identificacion", "identificación", "nit", "ruc", "id").any {
        key.contains(it)
      } -> profile.idDocument.takeIf { it.isNotBlank() }
      listOf("direccion", "dirección", "address", "domicilio").any { key.contains(it) } ->
        profile.address.takeIf { it.isNotBlank() }
      listOf("empresa", "company", "organizacion", "organización", "razon").any { key.contains(it) } ->
        profile.company.takeIf { it.isNotBlank() }
      listOf("nombre", "name", "titular", "solicitante", "firma").any { key.contains(it) } ->
        profile.fullName.takeIf { it.isNotBlank() }
      else -> null
    }
  }

  private fun updateFieldDict(dict: String, upd: PdfAcroFieldUpdate): String =
    when (upd.type) {
      PdfAcroFieldType.TEXT, PdfAcroFieldType.CHOICE -> {
        val literal = LocalPdfStreamBuilder.pdfWinAnsiLiteral(upd.textValue.take(500))
        val strMatch = VALUE_STR_REGEX.find(dict)
        val nameMatch = VALUE_NAME_REGEX.find(dict)
        when {
          strMatch != null -> dict.replaceRange(strMatch.range, "/V $literal")
          nameMatch != null -> dict.replaceRange(nameMatch.range, "/V $literal")
          dict.contains(">>") -> dict.replaceFirst(">>", " /V $literal >>")
          else -> dict
        }
      }
      PdfAcroFieldType.CHECKBOX -> {
        val stateName = if (upd.isChecked) "/Yes" else "/Off"
        val vMatch = VALUE_NAME_REGEX.find(dict)
        var next =
          when {
            vMatch != null -> dict.replaceRange(vMatch.range, "/V $stateName")
            dict.contains(">>") -> dict.replaceFirst(">>", " /V $stateName >>")
            else -> dict
          }
        val asMatch = AS_NAME_REGEX.find(next)
        next =
          when {
            asMatch != null -> next.replaceRange(asMatch.range, "/AS $stateName")
            next.contains(">>") -> next.replaceFirst(">>", " /AS $stateName >>")
            else -> next
          }
        next
      }
    }

  private fun ensureNeedAppearances(body: String): String {
    val acroId = ACROFORM_REF_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()
    if (acroId != null) {
      val rx = Regex("""(?m)^$acroId\s+\d+\s+obj\b(.*?)endobj""", RegexOption.DOT_MATCHES_ALL)
      val m = rx.find(body) ?: return body
      val oldAcro = m.groupValues[1]
      val newAcro =
        when {
          NEED_APPEARANCES_REGEX.containsMatchIn(oldAcro) ->
            NEED_APPEARANCES_REGEX.replaceFirst(oldAcro, "/NeedAppearances true")
          oldAcro.contains(">>") -> oldAcro.replaceFirst(">>", " /NeedAppearances true >>")
          else -> oldAcro
        }
      return body.replaceRange(m.range, "$acroId 0 obj${newAcro}endobj")
    }
    return body
  }

  private fun unescapePdfString(s: String): String {
    val withOctal =
      Regex("""\\([0-7]{1,3})""").replace(s) { m ->
        val code = m.groupValues[1].toIntOrNull(8) ?: 32
        code.toChar().toString()
      }
    return withOctal.replace("""\(""", "(").replace("""\)""", ")").replace("""\\""", "\\").trim()
  }
}
