package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable
import java.util.UUID

/** Perfiles de márgenes profesionales en puntos PDF (`1 cm ≈ 28.35 pt`). */
enum class DocumentMarginPreset(
  val labelEs: String,
  val detailEs: String,
  val leftPt: Float,
  val rightPt: Float,
  val topPt: Float,
  val bottomPt: Float,
) {
  NORMAL("Normal", "2.5 cm", 70f, 70f, 68f, 64f),
  ESTRECHO("Estrecho", "1.5 cm", 42f, 42f, 48f, 48f),
  AMPLIO("Amplio", "3.2 cm", 90f, 90f, 76f, 72f),
  JURIDICO("Jurídico", "3.0 cm izq.", 85f, 64f, 72f, 66f),
}

/** Familia tipográfica base para la redacción de documentos multipágina. */
enum class RichDocFontFamily(
  val labelEs: String,
  val familyClass: String,
) {
  SANS("Arial / Moderna", "sans"),
  SERIF("Times / Formal", "serif"),
  MONO("Courier / Técnica", "mono"),
}

/**
 * Bloque estructurado del **Redactor Profesional de Documentos Multipágina**:
 * soporta encabezados, párrafos alineados/justificados, listas, tablas con encabezados,
 * recuadros destacados, separadores, saltos de página manuales y bloques de firma.
 */
@Immutable
sealed interface RichDocBlock {
  val id: String

  /** Título o subtítulo jerárquico (`level = 1..3`) protegido contra quedar huérfano al pie de página. */
  @Immutable
  data class Heading(
    override val id: String = UUID.randomUUID().toString(),
    val text: String,
    val level: Int = 1,
    val alignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
    val colorRgb: Int = 0x111114,
  ) : RichDocBlock

  /** Párrafo enriquecido con alineación completa (incluido justificado), estilo, sangría e interlineado. */
  @Immutable
  data class Paragraph(
    override val id: String = UUID.randomUUID().toString(),
    val text: String,
    val alignment: ComposerTextAlignment = ComposerTextAlignment.JUSTIFY,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val fontSizePt: Float = 11.5f,
    val lineSpacingMult: Float = 1.35f,
    val firstLineIndentPt: Float = 0f,
    val colorRgb: Int = 0x111114,
  ) : RichDocBlock

  /** Lista con viñetas o numeración automática y sangría francesa. */
  @Immutable
  data class BulletList(
    override val id: String = UUID.randomUUID().toString(),
    val items: List<String>,
    val ordered: Boolean = false,
    val fontSizePt: Float = 11.5f,
    val alignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
  ) : RichDocBlock

  /** Tabla vectorial con fila de encabezados sombreada, ajuste multilínea por celda y repetición entre hojas. */
  @Immutable
  data class Table(
    override val id: String = UUID.randomUUID().toString(),
    val headers: List<String>,
    val rows: List<List<String>>,
    val accentRgb: Int = 0x1E3A8A,
    val stripedRows: Boolean = true,
  ) : RichDocBlock

  /** Recuadro destacado (resumen ejecutivo, nota legal o advertencia) con borde lateral de acento. */
  @Immutable
  data class Callout(
    override val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val accentRgb: Int = 0x1D4ED8,
  ) : RichDocBlock

  /** Línea divisoria horizontal limpia. */
  @Immutable
  data class Divider(
    override val id: String = UUID.randomUUID().toString(),
  ) : RichDocBlock

  /** Salto de página explícito para iniciar una nueva hoja. */
  @Immutable
  data class PageBreak(
    override val id: String = UUID.randomUUID().toString(),
  ) : RichDocBlock

  /** Bloque formal de firma con línea, nombre, cargo, fecha opcional e imagen manuscrita opcional. */
  @Immutable
  data class SignatureBlock(
    override val id: String = UUID.randomUUID().toString(),
    val signerName: String,
    val signerRole: String,
    val includeDate: Boolean = true,
    val alignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
    val signaturePng: ByteArray? = null,
  ) : RichDocBlock {
    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is SignatureBlock) return false
      return id == other.id &&
        signerName == other.signerName &&
        signerRole == other.signerRole &&
        includeDate == other.includeDate &&
        alignment == other.alignment &&
        ((signaturePng == null && other.signaturePng == null) ||
          (signaturePng != null && other.signaturePng != null && signaturePng.contentEquals(other.signaturePng)))
    }

    override fun hashCode(): Int {
      var res = id.hashCode()
      res = 31 * res + signerName.hashCode()
      res = 31 * res + signerRole.hashCode()
      res = 31 * res + (signaturePng?.contentHashCode() ?: 0)
      return res
    }
  }
}

/** Genera una copia independiente del bloque con un identificador único nuevo. */
fun RichDocBlock.duplicate(): RichDocBlock {
  val newId = UUID.randomUUID().toString()
  return when (this) {
    is RichDocBlock.Heading -> copy(id = newId)
    is RichDocBlock.Paragraph -> copy(id = newId)
    is RichDocBlock.BulletList -> copy(id = newId)
    is RichDocBlock.Table -> copy(id = newId)
    is RichDocBlock.Callout -> copy(id = newId)
    is RichDocBlock.Divider -> copy(id = newId)
    is RichDocBlock.PageBreak -> copy(id = newId)
    is RichDocBlock.SignatureBlock -> copy(id = newId)
  }
}

/** Documento completo redactable desde cero y compilable a PDF multipágina vectorial. */
@Immutable
data class RichDocumentDraft(
  val title: String = "Documento profesional",
  val folder: String = "",
  val pageFormat: PdfPageFormat = PdfPageFormat.CARTA,
  val landscape: Boolean = false,
  val marginPreset: DocumentMarginPreset = DocumentMarginPreset.NORMAL,
  val fontFamily: RichDocFontFamily = RichDocFontFamily.SANS,
  val headerText: String = "",
  val footerText: String = "",
  val showPageNumbers: Boolean = true,
  val blocks: List<RichDocBlock> = RichDocumentTemplate.EN_BLANCO.createBlocks(),
) {
  val pageWidthPt: Float
    get() = if (landscape) pageFormat.heightPt else pageFormat.widthPt

  val pageHeightPt: Float
    get() = if (landscape) pageFormat.widthPt else pageFormat.heightPt

  /** Estima el conteo total de palabras redactadas para retroalimentación en vivo. */
  fun estimateWordCount(): Int =
    blocks.sumOf { block ->
      when (block) {
        is RichDocBlock.Heading -> countWords(block.text)
        is RichDocBlock.Paragraph -> countWords(block.text)
        is RichDocBlock.BulletList -> block.items.sumOf(::countWords)
        is RichDocBlock.Table -> block.headers.sumOf(::countWords) + block.rows.sumOf { r -> r.sumOf(::countWords) }
        is RichDocBlock.Callout -> countWords(block.title) + countWords(block.body)
        is RichDocBlock.SignatureBlock -> countWords(block.signerName) + countWords(block.signerRole)
        is RichDocBlock.Divider, is RichDocBlock.PageBreak -> 0
      }
    }

  /** Estima cuántas páginas ocupará el documento al compilarse a PDF vectorial. */
  fun estimatePageCount(): Int {
    val explicitBreaks = blocks.count { it is RichDocBlock.PageBreak }
    val tableLines = blocks.filterIsInstance<RichDocBlock.Table>().sumOf { it.rows.size + 2 }
    val listLines = blocks.filterIsInstance<RichDocBlock.BulletList>().sumOf { it.items.size }
    val wordPages = (estimateWordCount() / 360) + (tableLines / 22) + (listLines / 28)
    return (1 + explicitBreaks + wordPages).coerceIn(1, 120)
  }

  private fun countWords(text: String): Int = text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
}

/** Paleta tipográfica y de acentos corporativos para títulos, párrafos, tablas y recuadros. */
val OFFICE_INK_PALETTE: List<Pair<String, Int>> =
  listOf(
    "Negro tinta" to 0x111114,
    "Azul corporativo" to 0x1E3A8A,
    "Azul real" to 0x1D4ED8,
    "Verde institucional" to 0x15803D,
    "Rojo alerta" to 0xB91C1C,
    "Gris pizarra" to 0x334155,
  )

/** Plantillas de oficina listas en un toque para redactar documentos profesionales desde cero. */
enum class RichDocumentTemplate(
  val labelEs: String,
  val subtitleEs: String,
) {
  EN_BLANCO("En blanco", "Título y párrafo justificado"),
  CARTA_FORMAL("Carta / Oficio", "Fecha a la derecha, cuerpo y firma"),
  INFORME_TABLA("Informe con tabla", "Resumen, viñetas, tabla y cierre"),
  ESCRITO_JURIDICO("Escrito jurídico", "Membrete, hechos, tabla y peticiones");

  fun createDraft(folder: String = "", savedSignaturePng: ByteArray? = null): RichDocumentDraft =
    when (this) {
      EN_BLANCO ->
        RichDocumentDraft(
          title = "Nuevo documento",
          folder = folder,
          blocks = createBlocks(savedSignaturePng),
        )
      CARTA_FORMAL ->
        RichDocumentDraft(
          title = "Carta formal",
          folder = folder,
          fontFamily = RichDocFontFamily.SERIF,
          marginPreset = DocumentMarginPreset.NORMAL,
          footerText = "Documento redactado con NextScan",
          blocks = createBlocks(savedSignaturePng),
        )
      INFORME_TABLA ->
        RichDocumentDraft(
          title = "Informe ejecutivo",
          folder = folder,
          fontFamily = RichDocFontFamily.SANS,
          marginPreset = DocumentMarginPreset.NORMAL,
          headerText = "INFORME EJECUTIVO DE GESTIÓN",
          footerText = "Uso interno",
          blocks = createBlocks(savedSignaturePng),
        )
      ESCRITO_JURIDICO ->
        RichDocumentDraft(
          title = "Escrito formal",
          folder = folder,
          pageFormat = PdfPageFormat.OFICIO,
          fontFamily = RichDocFontFamily.SERIF,
          marginPreset = DocumentMarginPreset.JURIDICO,
          showPageNumbers = true,
          blocks = createBlocks(savedSignaturePng),
        )
    }

  fun createBlocks(savedSignaturePng: ByteArray? = null): List<RichDocBlock> =
    when (this) {
      EN_BLANCO ->
        listOf(
          RichDocBlock.Heading(text = "Título del documento", level = 1, alignment = ComposerTextAlignment.CENTER),
          RichDocBlock.Paragraph(
            text = "Escribe aquí el contenido de tu documento. Puedes justificar párrafos, alinear títulos, añadir tablas, listas y tu firma.",
            alignment = ComposerTextAlignment.JUSTIFY,
          ),
        )
      CARTA_FORMAL ->
        listOf(
          RichDocBlock.Paragraph(text = "Ciudad, fecha de hoy", alignment = ComposerTextAlignment.RIGHT, fontSizePt = 11f),
          RichDocBlock.Paragraph(text = "Señores:\nDESTINATARIO / ENTIDAD\nCiudad", alignment = ComposerTextAlignment.LEFT, isBold = true),
          RichDocBlock.Paragraph(text = "Asunto: Solicitud formal", alignment = ComposerTextAlignment.LEFT, isBold = true, isUnderline = true),
          RichDocBlock.Paragraph(
            text = "Por medio de la presente me permito presentar de manera respetuosa la siguiente solicitud con los soportes correspondientes.",
            alignment = ComposerTextAlignment.JUSTIFY,
            firstLineIndentPt = 18f,
          ),
          RichDocBlock.Paragraph(text = "Agradezco de antemano su pronta atención y quedo atento a su respuesta.", alignment = ComposerTextAlignment.JUSTIFY),
          RichDocBlock.Paragraph(text = "Cordialmente,", alignment = ComposerTextAlignment.LEFT),
          RichDocBlock.SignatureBlock(signerName = "Nombre completo", signerRole = "Cargo / Documento de identidad", signaturePng = savedSignaturePng),
        )
      INFORME_TABLA ->
        listOf(
          RichDocBlock.Heading(text = "INFORME EJECUTIVO", level = 1, alignment = ComposerTextAlignment.CENTER, colorRgb = 0x1E3A8A),
          RichDocBlock.Divider(),
          RichDocBlock.Callout(
            title = "Resumen ejecutivo",
            body = "Este informe consolida los avances del periodo, los indicadores principales y el plan de acción recomendado.",
          ),
          RichDocBlock.Heading(text = "1. Hallazgos principales", level = 2),
          RichDocBlock.BulletList(
            items = listOf(
              "Cumplimiento de metas operativas dentro del cronograma.",
              "Optimización de tiempos de atención documental.",
              "Seguimiento activo de pendientes prioritarios.",
            ),
            ordered = false,
          ),
          RichDocBlock.Heading(text = "2. Cuadro resumen de resultados", level = 2),
          RichDocBlock.Table(
            headers = listOf("Concepto", "Meta", "Resultado", "Estado"),
            rows = listOf(
              listOf("Entregas del mes", "100 %", "98 %", "Cumplido"),
              listOf("Tiempo de respuesta", "< 24 h", "14 h", "Óptimo"),
              listOf("Auditoría documental", "100 %", "100 %", "Aprobado"),
            ),
          ),
          RichDocBlock.Heading(text = "3. Conclusiones", level = 2),
          RichDocBlock.Paragraph(
            text = "Los resultados demuestran estabilidad operativa y permiten proyectar el siguiente trimestre con prioridades claras.",
            alignment = ComposerTextAlignment.JUSTIFY,
          ),
          RichDocBlock.SignatureBlock(signerName = "Responsable del informe", signerRole = "Dirección / Coordinación", signaturePng = savedSignaturePng),
        )
      ESCRITO_JURIDICO ->
        listOf(
          RichDocBlock.Heading(text = "SEÑOR JUEZ / AUTORIDAD COMPETENTE (REPARTO)", level = 1, alignment = ComposerTextAlignment.CENTER),
          RichDocBlock.Table(
            headers = listOf("REFERENCIA", "DETALLE DEL EXPEDIENTE"),
            rows = listOf(
              listOf("ASUNTO", "Solicitud / Escrito formal"),
              listOf("SOLICITANTE", "Nombre completo del solicitante"),
              listOf("ENTIDAD", "Nombre de la entidad destinataria"),
            ),
            accentRgb = 0x1E293B,
          ),
          RichDocBlock.Heading(text = "I. HECHOS RELEVANTES", level = 2),
          RichDocBlock.BulletList(
            items = listOf(
              "Primero: Describa aquí el hecho inicial con fecha y soporte documental.",
              "Segundo: Detalle las actuaciones realizadas y el estado actual del trámite.",
            ),
            ordered = true,
            alignment = ComposerTextAlignment.JUSTIFY,
          ),
          RichDocBlock.Heading(text = "II. PETICIONES", level = 2),
          RichDocBlock.Paragraph(
            text = "Con fundamento en lo expuesto, solicito respetuosamente se sirva dar trámite favorable " +
              "a la presente petición y notificar la decisión correspondiente.",
            alignment = ComposerTextAlignment.JUSTIFY,
          ),
          RichDocBlock.SignatureBlock(signerName = "Nombre del firmante", signerRole = "C.C. / Tarjeta Profesional", signaturePng = savedSignaturePng),
        )
    }
}
