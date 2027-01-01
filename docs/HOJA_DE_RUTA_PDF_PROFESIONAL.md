# Hoja de Ruta Oficial PDF Profesional — NextScan (`com.nextscan.app`)

Documento vivo de producto e ingeniería que define la evolución de **NextScan** como **visor PDF sin publicidad, editor, manipulador y creador PDF 100 % local** de clase mundial en Android (**Kotlin + Jetpack Compose + Rust nativo**).

> **Identidad inviolable del producto:** NextScan es una suite pura de documentos PDF (leer, explorar los PDFs del teléfono, editar, manipular, firmar, organizar y crear PDFs). No incluye publicidad, rastreadores, nube obligatoria ni funciones ajenas de diseño gráfico.

---

## Principios Obligatorios para Cada Fase

1. **Aprovechamiento máximo de APIs nativas Android + Rust:** `PdfRenderer`, Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE` con permisos persistentes), `MediaStore`, `PrintManager`, `TextToSpeech`, `BiometricPrompt`, `FileProvider` confinado y núcleo nativo Rust (`libnextscan_core.so`).
2. **Seguridad paranoica y flexibilidad con otras apps:** validación estricta de firmas mágicas, límites de memoria y descompresión, clasificación de contenido activo (`/JavaScript`, `/Launch`, `/XFA`), bloqueo de *path traversal* y URIs inseguras, sin pedir permisos invasivos innecesarios (`MANAGE_EXTERNAL_STORAGE` prohibido).
3. **Calidad y pruebas al estándar estricto de Android/Google:** cada función nace terminada con pruebas unitarias, pruebas de integración/seguridad y pruebas E2E en Jetpack Compose (`Robolectric`, desde `280–320 dp` hasta tablets `840 dp`, objetivos `≥ 48 dp` y `0` incidencias en Detekt/Lint).

---

## Fase 1 — Presencia de PDFs del Teléfono y Visor PDF Élite *(Completada y verificada — 283/283 pruebas)*

### 1.1 Descubrimiento nativo de PDFs en el dispositivo y apertura sin duplicar
- **Explorador «En tu teléfono»:** conexión en 1 toque de carpetas reales del dispositivo vía SAF persistente (`ACTION_OPEN_DOCUMENT_TREE`, ej. *Descargas*, *Documentos*, *WhatsApp Documents*) + listado automático de PDFs públicos vía `MediaStore` sin duplicar archivos ni solicitar permisos invasivos.
- **Modo Lectura Rápida (`ACTION_VIEW` y archivos del dispositivo):** abre cualquier PDF externo al instante en el Visor HD pasando por el escudo de seguridad (`DocumentSecurityValidator` + `PdfSecurityClassifier`) en un área efímera aislada, con botón directo **«Guardar en bóveda»** si el usuario desea conservarlo o editarlo.
- **Memoria automática de lectura:** recuerda por documento la última página leída, el zoom, el modo de vista y el recorte inteligente de márgenes.

### 1.2 Visor PDF Élite
- **Tres modos de lectura fluidos:** página a página horizontal (`HorizontalPager`), desplazamiento vertical continuo (`LazyColumn` sincronizado) y vista de 2 páginas (libro) ideal para tablets/horizontal.
- **Recorte inteligente de márgenes blancos:** detecta el área real de tinta en cada página y aprovecha toda la pantalla en PDFs con márgenes excesivos.
- **Modo Lectura Cómoda (Texto / Reflow):** muestra el texto de la página en lectura fluida adaptable (con tamaño de letra configurable `14–28 sp`, temas *Normal / Noche / Sepia* y respaldo OCR automático en hojas escaneadas).
- **Búsqueda de texto dentro del PDF:** motor offline sobre texto digital embebido con contador (`1/N`), navegación anterior/siguiente y extracto de coincidencia por página.
- **Tabla de Contenidos (`/Outlines`), Marcadores personales y Enlaces internos clicables (`/Annot /Link`):** navegación jerárquica de capítulos, marcadores guardados por el usuario con nota y saltos internos seguros.
- **Lectura en Voz Alta 100 % offline (`TextToSpeech`):** lectura por frases con reproducir/pausar/detener, control de velocidad (`0.75×` a `2.0×`) y avance automático de página.

---

## Fase 2 — Arsenal Avanzado de Manipulación PDF 100 % Offline *(Completada y verificada — 295/295 pruebas)*

- **Comparar 2 PDFs (`PdfCompareEngine` + `PdfCompareDialog`):** comparación página por página resaltando diferencias visuales (`PdfRenderer` en dispositivo) y de texto exactas (líneas añadidas `+`, eliminadas `−`, idénticas y exclusivas de A/B) con filtros rápidos.
- **Aplanar PDF (Flatten) (`PdfLayoutAndPrintEngine.flattenPdf`):** fija permanentemente firmas, sellos, resaltados, anotaciones y campos de formulario eliminando `/AcroForm`, `/Annots`, `/JS`, `/AA`, `/OpenAction` y `/XFA`.
- **División y unión inteligente (`PdfSmartSplitAndMergeEngine`):** dividir PDF por peso máximo (`< 1/2/5/10 MB` con búsqueda binaria y alerta de página individual sobredimensionada), dividir cada `N` páginas, separar impares/pares y unir `2+` PDFs con generación automática de Tabla de Contenidos (`/Outlines`) ISO 32000-1 compatible con la Fase 1.
- **Normalización e impresión profesional (`PdfLayoutAndPrintEngine` + `PdfRepairEngine`):** unificar tamaños mixtos a A4/Carta, **N-Up** (2 o 4 páginas por hoja), imposición de **Folleto (Booklet)** con orden exacto de grapado central, conversión real a **Escala de Grises** (ahorro de tinta) y **Reparador de PDFs dañados** (eliminación de bytes basura iniciales, reconstrucción de `/Catalog`, `/Pages`, `xref` y `%%EOF`).

---

## Fase 3 — Revisión, Formularios Interactivos y Sellos PDF *(Completada y verificada — 304/304 pruebas)*

- **Anotaciones completas estándar PDF y extracción de imágenes (`PdfReviewAndAnnotationsEngine` + `PdfReviewToolsDialog`):** subrayado (`/Underline`), tachado (`/StrikeOut`), notas adhesivas colapsables (`/Text` `/Comment`), dibujo a mano alzada vectorial (`/Ink`) con deshacer/limpiar y extracción masiva de imágenes incrustadas (`/Subtype /Image`, JPEG y FlateDecode RGB/Gray) empaquetadas en `.zip`.
- **Formularios `AcroForm` interactivos + «Mis datos frecuentes» (`PdfAcroFormEngine` + `FrequentProfileStore` + `PdfAcroFormDialog`):** inspección y rellenado de campos de texto (`/FT /Tx`), casillas (`/FT /Btn`) y listas desplegables (`/FT /Ch`) con `/NeedAppearances true`, decodificación octal `\ddd`, saneamiento contra caracteres de control/BiDi y autorrelleno inteligente protegido opcionalmente por biometría (`BiometricLockHelper`).
- **Estudio de Sellos y Firmas limpias (`StampLibraryStore` + `StampStudioDialog`):** importación con **Android Photo Picker** (cero permisos de almacenamiento), eliminación interactiva del fondo blanco con deslizador de umbral (`60..245`) y tintas (*Original / Azul / Negro / Rojo*) a PNG transparente y biblioteca reutilizable confinada **«Mis sellos»** (`filesDir/stamps/`) con estampado directo en el PDF.
