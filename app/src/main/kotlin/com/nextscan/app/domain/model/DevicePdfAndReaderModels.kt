package com.nextscan.app.domain.model

import androidx.compose.runtime.Immutable

/** Origen desde el cual se descubrió un archivo PDF almacenado en el teléfono fuera de la bóveda. */
enum class DevicePdfSourceType {
  LINKED_FOLDER,
  MEDIA_STORE,
}

/** Carpeta del dispositivo conectada explícitamente por el usuario vía Storage Access Framework. */
@Immutable
data class LinkedPdfFolder(
  val treeUriString: String,
  val displayLabel: String,
  val linkedAtMs: Long,
)

/** Archivo PDF detectado en el teléfono (carpetas enlazadas SAF o MediaStore) sin duplicar bytes. */
@Immutable
data class DevicePdfEntry(
  val uriString: String,
  val displayName: String,
  val folderLabel: String,
  val sizeBytes: Long,
  val modifiedAtMs: Long,
  val sourceType: DevicePdfSourceType,
)

/** Disposición visual de lectura del Visor PDF Élite. */
enum class PdfReadingLayoutMode {
  SINGLE_PAGE,
  CONTINUOUS_VERTICAL,
  TWO_PAGE_SPREAD,
}

/** Progreso persistente de lectura de un documento PDF (página, zoom y preferencias de lectura). */
@Immutable
data class PdfReadingProgress(
  val docKey: String,
  val lastPage0Based: Int,
  val zoom: Float = 1f,
  val layoutMode: PdfReadingLayoutMode = PdfReadingLayoutMode.SINGLE_PAGE,
  val autoCropMargins: Boolean = false,
  val readerTheme: PdfReaderTheme = PdfReaderTheme.NORMAL,
  val updatedAtMs: Long = 0L,
)

/** Marcador personal creado por el usuario sobre una página específica de un PDF. */
@Immutable
data class PdfUserBookmark(
  val id: String,
  val page0Based: Int,
  val label: String,
  val createdAtMs: Long,
)

/** Entrada jerárquica de la Tabla de Contenidos (`/Outlines`) embebida en un documento PDF. */
@Immutable
data class PdfOutlineItem(
  val title: String,
  val page0Based: Int,
  val level: Int,
)

/** Resultado de búsqueda de texto dentro del documento PDF abierto en el visor. */
@Immutable
data class PdfSearchHit(
  val page0Based: Int,
  val snippet: String,
  val matchCountOnPage: Int,
)

/** Zona clicable extraída de anotaciones `/Link` dentro de una página PDF (coordenadas normalizadas `[0..1]`). */
@Immutable
data class PdfInternalLinkHotspot(
  val page0Based: Int,
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val targetPage0Based: Int? = null,
  val externalHttpsUrl: String? = null,
)

/** Origen de una sesión del visor PDF (bóveda privada vs. lectura rápida directa sin duplicar). */
enum class PdfViewerOrigin {
  VAULT,
  EXTERNAL_QUICK_VIEW,
}
