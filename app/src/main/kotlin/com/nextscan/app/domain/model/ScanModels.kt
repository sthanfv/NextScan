package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable

/** Modos ópticos sincronizados con el motor nativo Rust (`ScanFilterMode`). */
enum class ScanFilterMode(
  val nativeCode: Int,
  val label: String,
  val hint: String,
) {
  MODO_LENTE_DIFICIL(3, "Lente difícil", "Elimina velo gris, sombras y mejora nitidez"),
  DOCUMENTO_BLANCO_NEGRO(2, "Texto B/N", "Letras negras nítidas sobre fondo blanco"),
  DOCUMENTO_COLOR(1, "Color limpio", "Limpia sombras conservando sellos y firmas"),
  ESCALA_GRISES(4, "Grises", "Contraste editorial equilibrado"),
  ORIGINAL(0, "Original", "Sin alteración de color ni contraste"),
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
)

/** Estado editable de una página dentro del organizador estructural PDF. */
@Immutable
data class EditablePdfPage(
  val uid: String,
  val sourcePage1Based: Int,
  val extraRotationDeg: Int = 0,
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
