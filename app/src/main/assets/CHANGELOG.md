# Registro de Cambios (Changelog) — NextScan

Todos los cambios relevantes de **NextScan** (`com.nextscan.app`) se documentan en este archivo.

El formato sigue el estándar oficial **[Keep a Changelog 1.1.0](https://keepachangelog.com/es-ES/1.1.0/)** y este proyecto cumple estrictamente **[Versionado Semántico 2.0.0](https://semver.org/lang/es/)**, gestionado desde [`version.properties`](version.properties) y auditado automáticamente por `ArchitectureStandardsTest`.

## Índice Navegable de Versiones

| Versión | Compilación | Fecha | Tipo | Enlaces en GitHub |
| :--- | :---: | :---: | :--- | :--- |
| **[1.8.0](#180---2026-12-26)** | `13` | `2026-12-26` | Menor (Actual) | [Release v1.8.0](https://github.com/sthanfv/NextScan/releases/tag/v1.8.0) · [Cambios vs v1.7.0][1.8.0] |
| **[1.7.0](#170---2026-12-26)** | `12` | `2026-12-26` | Menor | [Release v1.7.0](https://github.com/sthanfv/NextScan/releases/tag/v1.7.0) · [Cambios vs v1.6.4][1.7.0] |
| **[1.6.4](#164---2026-12-26)** | `11` | `2026-12-26` | Parche | [Release v1.6.4](https://github.com/sthanfv/NextScan/releases/tag/v1.6.4) · [Cambios vs v1.6.3][1.6.4] |
| **[1.6.3](#163---2026-12-26)** | `10` | `2026-12-26` | Parche | [Release v1.6.3](https://github.com/sthanfv/NextScan/releases/tag/v1.6.3) · [Cambios vs v1.6.2][1.6.3] |
| **[1.6.2](#162---2026-12-26)** | `9` | `2026-12-26` | Parche | [Release v1.6.2](https://github.com/sthanfv/NextScan/releases/tag/v1.6.2) · [Cambios vs v1.6.1][1.6.2] |
| **[1.6.1](#161---2026-12-26)** | `8` | `2026-12-26` | Parche | [Release v1.6.1](https://github.com/sthanfv/NextScan/releases/tag/v1.6.1) · [Cambios vs v1.4.0][1.6.1] |
| **[1.6.0](#160---2026-12-26)** | `7` | `2026-12-26` | Menor (Integrada en v1.6.1) | [Árbol v1.6.1][1.6.0] |
| **[1.5.0](#150---2026-12-26)** | `6` | `2026-12-26` | Menor (Integrada en v1.6.1) | [Árbol v1.6.1][1.5.0] |
| **[1.4.0](#140---2026-12-26)** | `5` | `2026-12-26` | Menor | [Release v1.4.0](https://github.com/sthanfv/NextScan/releases/tag/v1.4.0) · [Cambios vs v1.3.0][1.4.0] |
| **[1.3.0](#130---2026-12-26)** | `4` | `2026-12-26` | Menor | [Release v1.3.0](https://github.com/sthanfv/NextScan/releases/tag/v1.3.0) · [Cambios vs v1.2.0][1.3.0] |
| **[1.2.0](#120---2026-12-26)** | `3` | `2026-12-26` | Menor | [Release v1.2.0](https://github.com/sthanfv/NextScan/releases/tag/v1.2.0) · [Cambios vs v1.1.0][1.2.0] |
| **[1.1.0](#110---2026-12-26)** | `2` | `2026-12-26` | Menor | [Release v1.1.0](https://github.com/sthanfv/NextScan/releases/tag/v1.1.0) · [Cambios vs v1.0.0][1.1.0] |
| **[1.0.0](#100---2026-12-26)** | `1` | `2026-12-26` | Inicial | [Release v1.0.0][1.0.0] |

---

## [1.8.0] - 2026-12-26

Compilación `13` — Ergonomía Táctil con Manija Desplazada, Resaltador Elástico Multi-trazo, Firma Bézier HD + Foto, Inserción de Imagen sin Pérdida, Edge-to-Edge M3 e Historial Navegable.

### Añadido
- **Manija desplazada de precisión + Lupa circular HD (`PrecisionPlacementHandle.kt`):** botón de agarre separado `46 dp` debajo del objeto y lupa `2.4×` sobre miniatura de `1080 px` en *Escribir / Corrector*, *Resaltar texto* y *Ubicar firma*, evitando que el dedo tape el renglón donde se coloca el elemento.
- **Resaltador elástico y multi-trazo (`PdfHighlightDialog.kt` + `add_highlights_batch_on_pdf` en Rust):** tirador de esquina `⤡` para estirar libremente ancho y alto, atajos rápidos (*Palabra*, *1 línea*, *3 líneas*, *Párrafo*) y botón *«+ Fijar y otro»* para aplicar múltiples resaltados en una sola operación atómica.
- **Importación de foto de firma en papel (`SignatureInkProcessor.kt`):** plan B ante pantallas táctiles dañadas; convierte cualquier foto de una firma sobre papel blanco en un PNG transparente HD recortado automáticamente.
- **Inserción directa de imagen en el Editor con resolución original (`AppendPagesDialog.kt`, `LocalMultiPagePdfCompiler.kt`):** permite anexar imágenes desde Galería eligiendo el tamaño en la hoja A4 (*100 % Completa*, *Con margen*, *Mediana 68 %*, *Compacta 45 %*) e incrustando el JPEG original hasta `4096 px` sin recodificar ni perder nitidez.
- **Visor local de Historial de Versiones (`ChangelogHistoryDialog.kt`):** accesible desde la píldora `v1.8.0` en la cabecera de Documentos para consultar cualquier versión o parche anterior sin conexión.

### Cambiado
- **Firma manuscrita caligráfica HD (`SignatureInkProcessor.kt`, `SignaturePadDialog.kt`):** sustituidos los trazos rectos (`lineTo` a `640 px`) por curvas suaves de Bézier cuadráticas (`quadraticTo`) con línea guía base, botón *Deshacer trazo*, recorte automático al contorno de la tinta a `1400 px` y texto claro *«Siguiente: ubicar firma en la hoja →»*.
- **Altura calibrada del resaltador:** reducida la altura inicial de `4.5 %` (`38 pt`, que cubría más de dos renglones) a `1.9 %` (`~16 pt`, equivalente exacto a 1 renglón estándar).
- **Reestructuración oficial de `CHANGELOG.md`:** adoptado el formato *Keep a Changelog 1.1.0* con índice navegable y enlaces GitHub `compare` entre todas las etiquetas.

### Corregido
- **Elementos tapados por la barra de navegación de 3 botones (`EditorToolsBottomSheet.kt`, `DocumentLibraryComponents.kt`):** activado `skipPartiallyExpanded = true` y espaciador interno `WindowInsets.navigationBars` al final del scroll para que *Limpiar metadatos* y *Eliminar* queden siempre visibles y clicables.
- **Protección `systemBarsPadding` + `imePadding` en diálogos a pantalla completa:** aplicada en *Firma*, *Escribir/Corrector*, *Resaltar*, *Vista previa* y *Recorte de 4 esquinas*.
- **Flechas `←` y `→` recortadas en la barra inferior del Visor HD (`PdfViewerOverlays.kt`):** rediseñados los controles en orbes compactos de `36 dp` para que *Normal/Noche/Sepia*, *OCR*, *JPG* y las flechas quepan completos en pantallas desde `320 dp`.
- **Palabras partidas y dobles espacios al extraer texto digital (`pdf_text.rs`):** nuevo motor posicional con matrices afines `(X, Y)` que une sílabas del mismo renglón separadas por bloques `BT..ET` y limpia espacios repetidos de textos justificados.

---

## [1.7.0] - 2026-12-26

Compilación `12` — OCR Español Integrado, Menús BottomSheet, Fecha/Hora Exacta y Cámara Adaptativa.

### Añadido
- **Diccionario OCR español offline de fábrica (`spa.traineddata`):** incluido modelo oficial *tessdata_fast* (Apache-2.0) en `assets/tessdata/` junto con extracción directa en Rust (`pdf_text.rs`) para PDFs digitales.
- **Hoja en blanco A4 en el Editor (`build_blank_a4_pdf`):** opción para anexar páginas limpias donde escribir o firmar.
- **Perfil adaptativo de cámara (`CameraHardwareProfile.kt`):** inspección oficial de `CameraCharacteristics` para activar `CAPTURE_MODE_MAXIMIZE_QUALITY` en sensores de alta resolución con enfoque continuo.
- **Fecha y hora de actividad (`DocumentTimeFormatter.kt`):** muestra `Hoy HH:mm`, `Ayer HH:mm` o `d MMM HH:mm` en cada documento y lo sube al tope al abrirlo o editarlo.

### Cambiado
- **Menús modernos `ModalBottomSheet`:** reemplazados los `DropdownMenu` grises cuadrados (`⋮`) del Editor PDF y la Biblioteca por paneles inferiores redondeados con categorías e iconos claros, y simplificado el icono de editar del visor a un lápiz (`Icons.Rounded.Edit`).
- **Cabecera limpia en Documentos:** retirado el texto redundante `• 100 % local`.

---

## [1.6.4] - 2026-12-26

Compilación `11` — Parche Raíz de Compatibilidad AndroidX Fragment.

### Corregido
- **Cierre inesperado (`IllegalArgumentException: Can only use lower 16 bits for requestCode`) en todos los selectores y permisos:** fijada explícitamente `androidx.fragment:fragment-ktx:1.8.6` para sustituir `fragment:1.1.0` arrastrada transitivamente por `androidx.biometric:1.1.0` frente a `activity-compose:1.13.1`.

---

## [1.6.3] - 2026-12-26

Compilación `10` — Contraste en Modo Oscuro, Respaldo Directo a Descargas y Selector Universal.

### Añadido
- **Exportación directa a `Descargas/NextScan/` (`PublicDownloadsExporter.kt`):** respaldo automático vía `MediaStore.Downloads` cuando el teléfono no dispone del selector `CreateDocument` (`DocumentsUI`).
- **Selector universal `*/*` de respaldo:** permite importar PDFs desde gestores de archivos de terceros que no anuncian `application/pdf`, validando siempre la firma real del archivo.

### Corregido
- **Título «Documentos» oscuro sobre fondo grafito:** provisto `LocalContentColor = MaterialTheme.colorScheme.onBackground` en `NextScanLiquidBackdrop`.

---

## [1.6.2] - 2026-12-26

Compilación `9` — Estabilidad de Selectores SAF y Biometría Automática.

### Cambiado
- **Salto automático del lector de huella al abrir (`BiometricLockHelper.kt`, `MainActivity.kt`):** en Android 11+ invoca `android.hardware.biometrics.BiometricPrompt` nativo automáticamente en `onResume`, dejando el botón en pantalla como plan B para rostro o PIN.

### Corregido
- **Respaldo en cascada para lanzadores SAF/Galería (`NextScanRootScreen.kt`):** protección `runCatching` y supresión de rebloqueo biométrico temporal mientras el usuario elige un archivo del sistema.

---

## [1.6.1] - 2026-12-26

Compilación `8` — Escudo Estricto de E/S, Colas Serializadas y Versionado Aislado.

### Añadido
- **Fuente única de versión (`version.properties`):** sincronizada automáticamente con `app/build.gradle.kts`, `Cargo.toml` y `CHANGELOG.md`.
- **Colas FIFO sin pérdidas (`MAX_QUEUED_TASKS = 8`):** importación multiarchivo (`OpenMultipleDocuments`, `PickMultipleVisualMedia`) y cola de intents recibidos mientras la bóveda está bloqueada.

### Seguridad
- **Escudo lineal `O(n)` de entradas y salidas (`DocumentSecurityValidator.kt`):** validación post-escritura `%PDF-`/`%%EOF`, bloqueo de PDFs con `/JavaScript`, `/JS`, `#XX`, `/Launch`, `/RichMedia`, `/XFA`, `/Encrypt` y validación de dimensiones de imágenes (`≤ 12 000 px`, `≤ 64 MP`).

---

## [1.6.0] - 2026-12-26

Compilación `7` — Suite Pro Offline: Alineación 16 KB, Carpetas, Biometría, Visión en Vivo y Modo Libro.

### Añadido
- **Carpetas locales, ordenación, renombrado atómico y respaldo ZIP en *streaming*** (`VaultMetadataStore.kt`).
- **Compresión de PDFs existentes (`pdf_compress.rs`)** e **historial Deshacer / Rehacer de 20 pasos** en el Editor PDF.
- **Detección de bordes en vivo a 4 fps + Autocaptura (`live_scan.rs`)**, **Modo Libro (2 páginas por foto)**, normalización **EXIF** y **bloqueo biométrico local** con `FLAG_SECURE`.
- **Alineación ELF de 16 KB (`0x4000`)** para Android 15+.

---

## [1.5.0] - 2026-12-26

Compilación `6` — Concurrencia Controlada y Compilación PDF en *Streaming*.

### Añadido
- **Planificador anti-saturación (`ProcessingScheduler.kt`, `MemoryGuard.kt`):** control de paralelismo por semáforos y respiros térmicos en equipos con poca RAM.
- **Compilador PDF multipágina en *streaming* (`LocalMultiPagePdfCompiler.kt`)** y proyección exacta `1:1` (`PageBoundsMath.kt`).

---

## [1.4.0] - 2026-12-26

Compilación `5` — Anotaciones Vectoriales PDF, Cámara Inmersiva e Integración Android.

### Añadido
- **Anotaciones vectoriales en Rust (`pdf_annotate.rs`):** texto con corrector blanco, resaltador translúcido, marca de agua diagonal y numeración `1 / N`.
- **Cámara a pantalla completa (`100 %`)**, exportación de hojas a JPG, impresión nativa `PrintManager`, apertura directa `ACTION_VIEW`/`ACTION_SEND_MULTIPLE` y nuevo Adaptive Icon vectorial.

---

## [1.3.0] - 2026-12-26

Compilación `4` — Estándar Visual *Content-First*.

### Cambiado
- **Paleta neutra grafito OLED (`#0B0B0D`) / blanco humo (`#F4F4F6`) + Azul Zafiro (`#0A84FF`)**, apertura directa en Documentos con FAB único *Escanear* y barra contextual flotante única en el Editor PDF.

---

## [1.2.0] - 2026-12-26

Compilación `3` — Miniaturas Reales `ARGB_8888` y Visor HD con `HorizontalPager`.

### Añadido
- **Visor PDF HD con desplazamiento lateral (`HorizontalPager`)**, pellizco `1×–5×`, doble toque `1× ↔ 2.5×` y modos *Normal / Noche / Sepia*.

### Corregido
- **Miniaturas PDF en blanco en dispositivos reales:** migrado `PdfThumbnailLoader` de `RGB_565` a `ARGB_8888`.

---

## [1.1.0] - 2026-12-26

Compilación `2` — Recorte de 4 Esquinas, Firma Vectorial y Diseño Responsivo.

### Añadido
- **Recorte interactivo de 4 esquinas con lupa (`CropQuadOverlay.kt`)**, **firma manuscrita PNG transparente (`pdf_stamp.rs`)**, **extracción de rangos**, perfiles `< 2 MB` y soporte `NavigationRail` para tablets.

### Corregido
- **Fuga `BufferQueue` en CameraX:** desvinculación determinista `unbindAll()` en `onDispose`.

---

## [1.0.0] - 2026-12-26

Compilación `1` — Lanzamiento Inicial Open-Source (`GPL-3.0`).

### Añadido
- **Motor óptico y estructural PDF 100 % local en Rust (`nextscan-core`, `lopdf`)**: homografía de 4 puntos, filtro *Realce Pro*, binarización *Sauvola*, Modo Cédula A4, unión, rotación, reordenamiento y limpieza de metadatos.
- **Aplicación Android nativa en Kotlin + Jetpack Compose Material 3** sin permisos de red ni rastreadores.

[1.8.0]: https://github.com/sthanfv/NextScan/compare/v1.7.0...v1.8.0
[1.7.0]: https://github.com/sthanfv/NextScan/compare/v1.6.4...v1.7.0
[1.6.4]: https://github.com/sthanfv/NextScan/compare/v1.6.3...v1.6.4
[1.6.3]: https://github.com/sthanfv/NextScan/compare/v1.6.2...v1.6.3
[1.6.2]: https://github.com/sthanfv/NextScan/compare/v1.6.1...v1.6.2
[1.6.1]: https://github.com/sthanfv/NextScan/compare/v1.4.0...v1.6.1
[1.6.0]: https://github.com/sthanfv/NextScan/commit/1ea242e
[1.5.0]: https://github.com/sthanfv/NextScan/commit/1ea242e
[1.4.0]: https://github.com/sthanfv/NextScan/compare/v1.3.0...v1.4.0
[1.3.0]: https://github.com/sthanfv/NextScan/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/sthanfv/NextScan/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/sthanfv/NextScan/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/sthanfv/NextScan/releases/tag/v1.0.0
