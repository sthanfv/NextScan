package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable

/** Modos ópticos sincronizados con el motor nativo Rust (`ScanFilterMode`). */
enum class ScanFilterMode(
  val nativeCode: Int,
  val label: String,
  val hint: String,
) {
  MODO_LENTE_DIFICIL(3, "Realce Pro", "Elimina sombras, mejora contraste y nitidez"),
  DOCUMENTO_BLANCO_NEGRO(2, "Blanco y negro", "Letras negras nítidas sobre fondo blanco"),
  DOCUMENTO_COLOR(1, "Color", "Limpia sombras conservando sellos y firmas"),
  ESCALA_GRISES(4, "Grises", "Contraste editorial equilibrado"),
  ORIGINAL(0, "Original", "Sin alteración de color ni contraste"),
}

/** Perfiles deterministas de compresión al exportar documentos PDF (incluye modo trámites `< 2 MB`). */
enum class PdfExportProfile(
  val label: String,
  val detail: String,
  val maxSidePx: Int,
  val jpegQuality: Int,
) {
  ALTA("Alta", "Máximo detalle (2200 px)", 2200, 88),
  EQUILIBRADA("Equilibrada", "Balance calidad y peso (1600 px)", 1600, 78),
  LIGERA("Ligera (< 2 MB)", "Ideal para trámites web (1200 px)", 1200, 65),
}

/** Punto normalizado en rango `[0f..1f]` respecto al ancho y alto de la captura. */
@Immutable
data class NormalizedCorner(
  val x: Float,
  val y: Float,
)

/** Cuadrilátero de recorte de 4 esquinas en orden horario. */
@Immutable
data class DocumentQuadModel(
  val topLeft: NormalizedCorner = NormalizedCorner(0.06f, 0.06f),
  val topRight: NormalizedCorner = NormalizedCorner(0.94f, 0.06f),
  val bottomRight: NormalizedCorner = NormalizedCorner(0.94f, 0.94f),
  val bottomLeft: NormalizedCorner = NormalizedCorner(0.06f, 0.94f),
) {
  fun toFloatArray(): FloatArray =
    floatArrayOf(
      topLeft.x, topLeft.y,
      topRight.x, topRight.y,
      bottomRight.x, bottomRight.y,
      bottomLeft.x, bottomLeft.y,
    )

  companion object {
    val FULL_FRAME =
      DocumentQuadModel(
        topLeft = NormalizedCorner(0f, 0f),
        topRight = NormalizedCorner(1f, 0f),
        bottomRight = NormalizedCorner(1f, 1f),
        bottomLeft = NormalizedCorner(0f, 1f),
      )
  }
}

/** Diagnóstico óptico devuelto por el motor Rust antes de aplicar el recorte. */
@Immutable
data class OpticalDiagnosis(
  val suggestedQuad: DocumentQuadModel,
  val meanBrightness: Float,
  val effectiveContrast: Float,
  val sharpnessScore: Float,
  val isLowLight: Boolean,
  val isHazyOrBlurry: Boolean,
  val adviceEs: String,
)

/** Página capturada o importada en el lote activo antes de generar el PDF. */
@Immutable
data class ScannedPageItem(
  val id: String,
  val rawImagePath: String,
  val processedJpegPath: String,
  val quad: DocumentQuadModel,
  val filterMode: ScanFilterMode,
  val adviceEs: String = "",
)

/** Documento PDF guardado localmente en la biblioteca de NextScan. */
@Immutable
data class PdfDocumentEntry(
  val id: String,
  val displayName: String,
  val filePath: String,
  val pageCount: Int,
  val sizeBytes: Long,
  val updatedAtMs: Long,
  val folder: String = "",
  val isPinned: Boolean = false,
)

/** Filtro rápido virtual para documentos modificados o abiertos en los últimos 7 días. */
const val LIBRARY_FILTER_RECENT = "__RECENT__"

/** Filtro rápido virtual para documentos fijados/favoritos en la parte superior. */
const val LIBRARY_FILTER_PINNED = "__PINNED__"

/** Ventana temporal del filtro rápido de Recientes (7 días en milisegundos). */
const val LIBRARY_RECENT_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L

/** Criterios de ordenación local de la biblioteca de documentos. */
enum class DocumentSortOrder(val label: String) {
  RECIENTES("Recientes"),
  NOMBRE_AZ("A–Z"),
  PESO("Peso"),
}

/** Carpetas locales sugeridas para clasificar documentos sin dependencias externas. */
val DEFAULT_DOCUMENT_FOLDERS: List<String> = listOf("Personal", "Trabajo", "Trámites")

/** Estado editable de una página dentro del organizador estructural PDF. */
@Immutable
data class EditablePdfPage(
  val uid: String,
  val sourcePage1Based: Int,
  val extraRotationDeg: Int = 0,
)

/** Petición estructurada para abrir el visor PDF HD en una página y rotación inicial concretas. */
@Immutable
data class PdfViewerRequest(
  val document: PdfDocumentEntry,
  val initialPageIndex: Int = 0,
  val previewExtraRotationDeg: Int = 0,
  val origin: PdfViewerOrigin = PdfViewerOrigin.VAULT,
  val sourceUriString: String? = null,
  val explicitPageRequested: Boolean = false,
)

/** Parámetros normalizados para estampar una firma manuscrita y sello opcional sobre una página PDF. */
@Immutable
data class PdfSignaturePlacement(
  val page1Based: Int,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val dateLabel: String? = null,
  val rotationDeg: Float = 0f,
)

/** Parámetros normalizados para escribir texto libre (con corrector blanco opcional) en un PDF. */
@Immutable
data class PdfTextAnnotation(
  val page1Based: Int,
  val xNorm: Float,
  val yNorm: Float,
  val fontSizePt: Float,
  val colorRgb: Int,
  val coverBackground: Boolean,
  val text: String,
)

/** Parámetros normalizados para resaltar un área translúcida en un PDF. */
@Immutable
data class PdfHighlightPlacement(
  val page1Based: Int,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val colorRgb: Int,
)

/** Modo visual del visor PDF HD (sin consumir RAM extra). */
enum class PdfReaderTheme(val label: String) {
  NORMAL("Normal"),
  NOCTURNO("Nocturno"),
  SEPIA("Sepia"),
}

/** Pestaña principal de la aplicación. */
enum class NextScanTab(val label: String) {
  DOCUMENTOS("Documentos"),
  ESCANEAR("Escanear"),
  EDITOR_PDF("Editor PDF"),
}

/** Documento movido a la papelera temporal local con retención de 30 días antes de la purga automática. */
@Immutable
data class TrashedDocumentEntry(
  val trashId: String,
  val originalFileName: String,
  val displayName: String,
  val originalFolder: String,
  val pageCount: Int,
  val sizeBytes: Long,
  val deletedAtMs: Long,
  val expiresAtMs: Long,
) {
  /** Calcula los días completos restantes antes de la eliminación definitiva (0 si ya venció). */
  fun remainingDays(nowMs: Long = System.currentTimeMillis()): Int {
    val diff = expiresAtMs - nowMs
    if (diff <= 0L) return 0
    return ((diff + MILLIS_PER_DAY - 1L) / MILLIS_PER_DAY).toInt().coerceAtLeast(1)
  }

  companion object {
    const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
    const val RETENTION_DAYS = 30
  }
}

/** Coincidencia de texto hallada dentro del índice OCR local de un PDF de la biblioteca. */
@Immutable
data class OcrSearchMatch(
  val docId: String,
  val pageIndex0Based: Int,
  val snippet: String,
)

/** Resumen estructurado del resultado de restaurar un respaldo ZIP en la bóveda local. */
@Immutable
data class ZipRestoreSummary(
  val restoredCount: Int,
  val skippedDuplicates: Int,
  val rejectedEntries: Int,
  val restoredFoldersCount: Int,
  val restoredOcrCount: Int,
)

