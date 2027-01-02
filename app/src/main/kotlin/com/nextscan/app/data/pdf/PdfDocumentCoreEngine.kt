package com.nextscan.app.data.pdf

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs

/**
 * Núcleo compartido del motor PDF local de NextScan (fuente única de verdad en Kotlin puro):
 * - Centraliza validación de cabecera `%PDF-`, huella SHA-256 `/ID`, análisis estructural unificado
 *   (con desempaquetado `/ObjStm` y árbol `/Catalog -> /Pages -> /Kids`), geometría heredada de
 *   página (`/CropBox` > `/MediaBox` y `/Rotate`), parcheo seguro de objetos indirectos, reconstrucción
 *   canónica de tablas `xref` con `/ID` y sesiones temporales `PdfRenderer` con limpieza garantizada.
 * - Elimina duplicaciones históricas repartidas entre el motor de respaldo, v2, reparación, revisión,
 *   formularios, división inteligente, impresión e inteligencia documental.
 */
internal object PdfDocumentCoreEngine {

  private const val DEFAULT_A4_WIDTH_PT = 595.0
  private const val DEFAULT_A4_HEIGHT_PT = 842.0
  private val XREF_TABLE_REGEX = Regex("""(?m)^xref\r?\n""")
  private val ROOT_REF_REGEX = Regex("""/Root\s+(\d+)\s+\d+\s+R""")
  private val CATALOG_TYPE_REGEX = Regex("""/Type\s*/Catalog\b""")
  private val LINE_OBJ_START_REGEX = Regex("""(?m)^(\d+)\s+\d+\s+obj\b""")

  /** Representación estructural ya desempaquetada y ordenada de un documento PDF en memoria. */
  data class ParsedPdfDocument(
    val trailer: PdfRawObjectCodec.ParsedTrailerInfo,
    val objects: List<PdfRawObjectCodec.ParsedPdfObject>,
    val byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    val orderedPages: List<PdfRawObjectCodec.ParsedPdfObject>,
    val rootId: Int?,
    val maxObjNum: Int,
  )

  /** Geometría real de una página PDF en puntos (incluye origen, tamaño físico y rotación efectiva). */
  data class PdfPageBoxMetrics(
    val x0: Double,
    val y0: Double,
    val widthPt: Double,
    val heightPt: Double,
    val rotateDeg: Int,
  ) {
    val visualWidthPt: Double
      get() = if (rotateDeg == 90 || rotateDeg == 270) heightPt else widthPt

    val visualHeightPt: Double
      get() = if (rotateDeg == 90 || rotateDeg == 270) widthPt else heightPt
  }

  /** Verifica de forma acotada que los bytes contengan una cabecera `%PDF-` válida al inicio. */
  fun isValidPdfHeader(pdfBytes: ByteArray): Boolean {
    if (pdfBytes.size < 5) return false
    val headLen = minOf(1024, pdfBytes.size)
    return String(pdfBytes, 0, headLen, Charsets.ISO_8859_1).contains("%PDF-")
  }

  /** Calcula los 16 bytes hexadecimales (32 dígitos) usados como `/ID` estándar ISO 32000-1. */
  fun computePdfFileIdHex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val sb = StringBuilder(32)
    for (i in 0 until 16) {
      sb.append(String.format(Locale.US, "%02X", digest[i].toInt() and 0xFF))
    }
    return sb.toString()
  }

  /**
   * Analiza el documento PDF completo: extrae objetos respetando `/Length`, desempaqueta `/ObjStm`
   * comprimidos, indexa por número de objeto y recorre el árbol lógico de páginas `/Kids`.
   */
  fun openDocumentStructure(pdfBytes: ByteArray): ParsedPdfDocument {
    val trailer = PdfRawObjectCodec.parseIndirectObjectsWithTrailer(pdfBytes)
    val unpacked = PdfRawObjectCodec.unpackObjectStreams(trailer.objects)
    val byNum = unpacked.associateBy { it.objNum }
    val orderedPages = PdfPageTreeNavigator.collectOrderedPageObjects(byNum, trailer.rootRef)
    val rootId =
      trailer.rootRef?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.toIntOrNull()
        ?: unpacked.firstOrNull { CATALOG_TYPE_REGEX.containsMatchIn(it.headerPart) }?.objNum
    val maxObjNum = unpacked.maxOfOrNull { it.objNum } ?: 1
    return ParsedPdfDocument(
      trailer = trailer,
      objects = unpacked,
      byNum = byNum,
      orderedPages = orderedPages,
      rootId = rootId,
      maxObjNum = maxObjNum,
    )
  }

  /** Resuelve la caja efectiva de una página prefiriendo `/CropBox` heredado sobre `/MediaBox` y `/Rotate`. */
  fun resolvePageBoxPt(
    pageHeader: String,
    byNum: Map<Int, PdfRawObjectCodec.ParsedPdfObject>,
    minDimPt: Double = 72.0,
  ): PdfPageBoxMetrics {
    val box =
      PdfPageTreeNavigator.findInheritedValue(pageHeader, byNum) {
        PdfPageTreeNavigator.extractBoxValues(it, "CropBox")
      }
        ?: PdfPageTreeNavigator.findInheritedValue(pageHeader, byNum) {
          PdfPageTreeNavigator.extractBoxValues(it, "MediaBox")
        }
        ?: doubleArrayOf(0.0, 0.0, DEFAULT_A4_WIDTH_PT, DEFAULT_A4_HEIGHT_PT)
    val rawRot =
      PdfPageTreeNavigator.findInheritedValue(pageHeader, byNum) {
        PdfRawObjectParserHelpers.extractIntField(it, "Rotate")
      } ?: 0
    return PdfPageBoxMetrics(
      x0 = minOf(box[0], box[2]),
      y0 = minOf(box[1], box[3]),
      widthPt = abs(box[2] - box[0]).coerceAtLeast(minDimPt),
      heightPt = abs(box[3] - box[1]).coerceAtLeast(minDimPt),
      rotateDeg = PdfPageTreeNavigator.normalizeRotationDeg(rawRot),
    )
  }

  /** Localiza la última tabla `xref` real al inicio de línea (sin confundirla jamás con `startxref`). */
  fun findLastXrefTableIndex(raw: String): Int =
    XREF_TABLE_REGEX.findAll(raw).lastOrNull()?.range?.first ?: -1

  /** Extrae el cuerpo del PDF previo a la última tabla `xref` listo para anexar o parchear objetos. */
  fun sliceBodyBeforeXref(pdfBytes: ByteArray): String {
    val raw = String(pdfBytes, Charsets.ISO_8859_1)
    val xrefIdx = findLastXrefTableIndex(raw)
    return if (xrefIdx > 0) raw.substring(0, xrefIdx) else raw
  }

  /**
   * Parchea un objeto indirecto (`N G obj ... endobj`) anclado al inicio de línea preservando su
   * número de generación. Devuelve `null` si el objeto no existe en el cuerpo proporcionado.
   */
  fun patchIndirectObject(
    body: String,
    objNum: Int,
    transform: (String) -> String,
  ): String? {
    if (objNum <= 0) return null
    val objRegex = Regex("""(?m)^$objNum\s+(\d+)\s+obj\b(.*?)endobj""", RegexOption.DOT_MATCHES_ALL)
    val match = objRegex.find(body) ?: return null
    val genNum = match.groupValues[1]
    val newContent = transform(match.groupValues[2])
    return body.replaceRange(match.range, "$objNum $genNum obj${newContent}endobj")
  }

  /**
   * Reescribe una tabla `xref` limpia con offsets exactos en bytes, `startxref`, `/Root` e `/ID`
   * de 16 bytes conforme a ISO 32000-1.
   */
  fun rebuildCleanXref(bytes: ByteArray, overrideRootId: Int? = null): ByteArray {
    val raw = String(bytes, Charsets.ISO_8859_1)
    val xrefIdx = findLastXrefTableIndex(raw)
    val bodyBytes = if (xrefIdx > 0) bytes.copyOfRange(0, xrefIdx) else bytes
    val bodyStr = String(bodyBytes, Charsets.ISO_8859_1)
    val rootId = overrideRootId ?: ROOT_REF_REGEX.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 1
    val offsets = LinkedHashMap<Int, Int>()
    for (m in LINE_OBJ_START_REGEX.findAll(bodyStr)) {
      m.groupValues[1].toIntOrNull()?.let { offsets[it] = m.range.first }
    }
    val maxId = offsets.keys.maxOrNull() ?: return bytes
    val fileIdHex = computePdfFileIdHex(bodyBytes)
    val sb = StringBuilder("xref\n0 ${maxId + 1}\n0000000000 65535 f \n")
    for (id in 1..maxId) {
      val off = offsets[id]
      sb.append(
        if (off != null) String.format(Locale.US, "%010d 00000 n \n", off)
        else "0000000000 65535 f \n",
      )
    }
    sb.append(
      "trailer\n<< /Size ${maxId + 1} /Root $rootId 0 R /ID [<$fileIdHex> <$fileIdHex>] >>\n" +
        "startxref\n${bodyBytes.size}\n%%EOF\n",
    )
    return bodyBytes + sb.toString().toByteArray(Charsets.ISO_8859_1)
  }

  /**
   * Abre una sesión segura de [PdfRenderer] a partir de bytes en memoria mediante un archivo temporal
   * confinado en [cacheDir] y garantiza el cierre de descriptor/renderizador y el borrado del temporal.
   */
  fun <T> withTempPdfRenderer(
    cacheDir: File,
    pdfBytes: ByteArray,
    tempPrefix: String = "nextscan_pdf",
    requirePages: Boolean = true,
    block: (PdfRenderer) -> T?,
  ): Result<T?> =
    runCatching {
      val tmp = File(cacheDir, "${tempPrefix}_${System.nanoTime()}.pdf")
      try {
        tmp.writeBytes(pdfBytes)
        ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            if (requirePages && renderer.pageCount <= 0) null else block(renderer)
          }
        }
      } finally {
        runCatching { tmp.delete() }
      }
    }
}
