# Registro de Cambios y Política de Versionado — NextScan

Este proyecto sigue estrictamente **Versionado Semántico (`SemVer 2.0.0`)** y el estándar oficial de Android (`versionCode` entero estrictamente creciente + `versionName` en formato `MAYOR.MENOR.PARCHE`), gestionados de forma **aislada** en [`version.properties`](version.properties) (fuente única de verdad auditada automáticamente contra `app/build.gradle.kts`, `rust/nextscan-core/Cargo.toml` y este `CHANGELOG.md`).

### Reglas de Versionado
- **`MAYOR` (`X.0.0`):** cambios arquitectónicos mayores o incompatibles (por ejemplo, cambio estructural de formato o salto mayor de plataforma).
- **`MENOR` (`1.X.0`):** nuevas funciones retrocompatibles (por ejemplo, OCR offline, nuevas herramientas de edición).
- **`PARCHE` (`1.0.X`):** correcciones de fallos, mejoras de seguridad o pulido interno sin funciones nuevas. Sube de forma continua (`1.0.1`, `1.0.2`, ..., `1.0.10`, `1.0.11`, ...).
- **`versionCode`:** entero único que siempre aumenta en `+1` en cada lanzamiento publicado.

---

## [1.7.0] — Compilación `12` (Actual)

### OCR Español Integrado, Menús Modernos BottomSheet, Fecha/Hora por Actividad y Cámara Adaptativa
- **OCR 100 % offline listo de fábrica + extracción nativa de texto PDF:** incluido el diccionario oficial `spa.traineddata` (*tessdata_fast*, Apache-2.0) en `assets/tessdata/` para páginas escaneadas, y extracción vectorial directa en Rust (`pdf_text.rs`, `lopdf`) para copiar texto de PDFs digitales en milisegundos sin OCR.
- **Menús modernos redondeados (`ModalBottomSheet`):** reemplazados los menús desplegables grises cuadrados (`⋮`) tanto en el **Editor PDF** (`EditorToolsBottomSheet`) como en la **Biblioteca de Documentos** (`DocumentActionsBottomSheet`) por paneles inferiores con el tema oscuro/claro de NextScan, secciones agrupadas e íconos en cápsulas.
- **Fecha y hora exacta + subida automática al tope:** cada documento muestra su hora de última actividad (`Hoy 17:12`, `Ayer 14:30`, `26 dic 17:12`) y al abrirlo o editarlo se promueve automáticamente al primer lugar de la lista; subtítulo de cabecera limpiado (sin `"• 100 % local"`).
- **Optimización adaptativa de cámara por hardware (`CameraHardwareProfile`):** consulta oficial de `CameraCharacteristics` (resolución del sensor, enfoque continuo PDAF y estabilización OIS/EIS) para seleccionar `CAPTURE_MODE_MAXIMIZE_QUALITY` en sensores de alta resolución.
- **Hoja en blanco A4 y pulido de íconos:** añadida opción *Hoja en blanco* en *Añadir páginas* (`build_blank_a4_pdf` en Rust) e ícono de lápiz simple (`Edit`) para editar desde el Visor HD.

---

## [1.6.4] — Compilación `11`

### Parche Raíz de Compatibilidad AndroidX Fragment (`Can only use lower 16 bits for requestCode`)
- **Solución definitiva a todos los selectores y permisos (`+`, Galería, Respaldo ZIP, Guardar copia y Cámara):** fijada explícitamente la dependencia `androidx.fragment:fragment-ktx:1.8.6` para sustituir `androidx.fragment:1.1.0` (traída transitivamente por `androidx.biometric:1.1.0`), eliminando el choque de `requestCode` de 32 bits con `androidx.activity:activity-compose:1.13.1`.

---

## [1.6.3] — Compilación `10`

### Parche de Contraste en Modo Oscuro, Respaldo Directo a Descargas y Selector Universal
- **Contraste garantizado en modo oscuro:** `NextScanLiquidBackdrop` provee `LocalContentColor = MaterialTheme.colorScheme.onBackground` y el título **«Documentos»** fija `onBackground` explícitamente para que nunca salga oscuro sobre fondo grafito.
- **Exportación directa a `Descargas/NextScan/` sin depender de `DocumentsUI` (`PublicDownloadsExporter`):** si el selector del sistema (`CreateDocument`) no está disponible en el teléfono, el **Respaldo ZIP** y **Guardar copia** escriben automáticamente en `Descargas/NextScan/` mediante `MediaStore.Downloads` (Android 10+).
- **Selector universal `*/*` en `+` y Añadir PDF:** respaldo adicional con `GetContent("*/*")` para abrir gestores de archivos de terceros que no anuncian `application/pdf`, manteniendo la validación estricta de PDF real con `DocumentSecurityValidator`.

---

## [1.6.2] — Compilación `9`

### Parche de Estabilidad de Importación y Biometría Automática
- **Corrección de crash al pulsar `+` (Importar PDF) y selectores del sistema:** todos los lanzadores SAF y PhotoPicker en `NextScanRootScreen` ahora están blindados con `runCatching` y respaldo en cascada (`OpenMultipleDocuments → OpenDocument → GetContent` y `PickMultipleVisualMedia → GetContent`), además de suprimir el rebloqueo automático de `MainActivity.onStop()` durante pickers del sistema y mantener `NextScanRootScreen` montado bajo `BiometricLockGate` para no destruir los `ActivityResultLauncher`.
- **Verificación biométrica automática al abrir (patrón NextTools):** en Android 11+ usa `android.hardware.biometrics.BiometricPrompt` nativo del framework (sin dependencia AppCompat) con `BIOMETRIC_STRONG | BIOMETRIC_WEAK | DEVICE_CREDENTIAL` (huella, rostro y PIN/patrón del sistema), disparándose automáticamente en `onResume` vía `window.decorView.post`; el botón en `BiometricLockGate` («Usar huella, rostro o PIN») queda como plan B si falla o se cancela la huella.

---

## [1.6.1] — Compilación `8`

### Escudo Estricto de Entradas/Salidas, Accesos Directos Android sin Pérdidas, Versionado Aislado y Mensajes Claros
- **Sistema de versionado aislado (`version.properties`):**
  - Extraídas `VERSION_MAJOR`, `VERSION_MINOR`, `VERSION_PATCH` y `VERSION_CODE` fuera de `app/build.gradle.kts` hacia `version.properties`.
  - `ArchitectureStandardsTest` valida automáticamente el formato SemVer 2.0.0, su sincronización con `rust/nextscan-core/Cargo.toml` y `CHANGELOG.md`, y que `AndroidManifest.xml` nunca solicite `INTERNET` ni permisos amplios de almacenamiento.
- **Validación estricta tipo Zod de entradas y salidas (`DocumentSecurityValidator`):**
  - Escáner lineal `O(n)` de PDFs (sin riesgo de ReDoS y omitiendo cuerpos binarios `stream..endstream`) que verifica firma `%PDF-`, cierre `%%EOF`, bytes nulos iniciales, límite de tamaño (`45 MB`), cifrado `/Encrypt`, y bloquea contenido activo peligroso (`/JavaScript`, `/JS`, nombres ofuscados `#XX`, `/Launch`, `/SubmitForm`, `/ImportData`, `/GoToR`, `/GoToE`, `/RichMedia`, `/XFA` y `/OpenAction`+`/URI`).
  - Validación de imágenes mediante firma mágica real (JPG, PNG, WEBP, HEIC) y lectura de dimensiones sin asignar píxeles (`≤ 12 000 px` y `≤ 64 MP`), bloqueando archivos renombrados o bombas de píxeles.
  - Verificación de integridad post-escritura en `savePdfAtomic` (tamaño exacto, cabecera `%PDF-` y cierre `%%EOF`) y conteo exacto de bytes en `exportPdfToSafUri`, además de validación defensiva antes de abrir `PdfRenderer` o compartir con otras apps.
  - Filtrado estricto de URIs entrantes (`content://` seguro, bloqueo de esquemas peligrosos `http`/`https`/`javascript`/`file` externo, bloqueo de autoreflexión contra el propio `FileProvider`, deduplicación y tope de lote de `12` PDFs / `50` fotos).
- **Accesos directos Android y colas serializadas sin bloqueos ni reintentos fallidos:**
  - Actualizados los selectores nativos a selección múltiple (`OpenMultipleDocuments` para PDFs y `PickMultipleVisualMedia` para fotos sin permisos amplios), manteniendo exportación directa vía SAF (`CreateDocument`), impresión nativa, exportación a Galería y apertura/recepción desde otras apps (`ACTION_VIEW`, `ACTION_SEND`, `ACTION_SEND_MULTIPLE`).
  - Cola FIFO acotada (`MAX_QUEUED_TASKS = 8`) en `NextScanViewModel` y cola de intents bloqueados (`MAX_LOCKED_INTENT_QUEUE = 8`) en `MainActivity` para drenar secuencialmente importaciones y exportaciones sin perder archivos ni atascar la interfaz.
- **Mensajes cotidianos en español sin tecnicismos:**
  - Eliminada toda jerga técnica de mensajes visibles al usuario (reemplazando referencias a motores internos, comandos de compilación, rutas internas o excepciones crudas mediante `DocumentSecurityValidator.toFriendlyMessage` y avisos por nombre de archivo `«archivo»: motivo`).
- **Pruebas estrictas de seguridad e integración E2E (`NextScanSecurityAndIoIntegrationTest`):**
  - Añadida suite dedicada con pruebas adversariales de PDFs maliciosos/ofuscados/corruptos, imágenes falsas, URIs peligrosas, colas concurrentes serializadas, rechazo E2E en importación y visor, e integridad bit a bit en almacenamiento local, exportación SAF, respaldo ZIP y compartir.

---

## [1.6.0] — Compilación `7`

### Suite Pro Offline: Estándar Android 15+, Carpetas, Biometría, Visión en Vivo, OCR Local y Modo Libro
- **Fase 1 — Estándares y blindaje cero fallas:**
  - Alineación nativa **ELF 16 KB** en `rust/nextscan-core/.cargo/config.toml` (`-Wl,-z,max-page-size=16384`) compatible con Android 15+.
  - Normalización automática **EXIF** (`ExifNormalizer`, `androidx.exifinterface:1.4.0`) con paso directo de coste cero para fotos sin rotación y transformación acotada para capturas `90°/180°/270°` y espejo.
  - Manejo explícito de PDFs protegidos por contraseña (`SecurityException` → `ENCRYPTED_PDF_MESSAGE`) en `PdfViewerSession` y `PdfThumbnailLoader`, más guardia de memoria (`40 MB`) en equipos de baja RAM al leer PDFs completos.
- **Fase 2 — Suite PDF Pro y Biblioteca Organizada:**
  - **Compresión de PDFs existentes (`pdf_compress.rs` + fallback Android):** reduce el peso de cualquier PDF guardado (perfiles *Equilibrada* y *Ligera < 2 MB*) desde la Biblioteca o el Editor.
  - **Carpetas locales, ordenación y renombrado atómico (`VaultMetadataStore`):** organización en carpetas (*Personal*, *Trabajo*, *Trámites* o personalizadas sanitizadas), filtros de orden (fecha, nombre, tamaño), herencia automática de carpeta en copias editadas y renombrado atómico sincronizado con el editor y visor activos.
  - **Historial Deshacer / Rehacer (`20` pasos)** en el Editor PDF para reordenamiento, rotaciones, duplicados y eliminaciones.
  - **Bloqueo biométrico opcional (`BiometricLockHelper` + `BiometricLockGate`)** con `FLAG_SECURE`, rebloqueo al pasar a segundo plano, confirmación al desactivarlo, cola segura para intents compartidos mientras está bloqueado y **respaldo local ZIP en *streaming*** (`exportVaultToZipUri`).
- **Fase 3 — Visión en Vivo, OCR Offline y Modo Libro:**
  - **Detección de bordes en tiempo real y Autocaptura (`live_scan.rs` + `QuadStabilityTracker` + `LiveQuadOverlay`):** analiza el plano Y de CameraX a `4 fps` reutilizando búferes, rota coordenadas según la orientación del sensor (`0°/90°/180°/270°`), dibuja un cuadrilátero guía suavizado y dispara captura automática tras `3` fotogramas estables (`Δ < 0.025`).
  - **OCR 100 % sin conexión (`OfflineOcrEngine` + `Tesseract4Android 4.9.0` + `OcrResultDialog`):** extrae texto en español de cualquier página PDF con copia rápida al portapapeles, compartir directo y reglas ProGuard/R8 JNI dedicadas.
  - **Modo Libro (2 páginas por captura):** divide automáticamente la doble página en izquierda/derecha (`split_book_spread_jpeg` / fallback Kotlin) y aplica el filtro óptico a ambas páginas.
- **Blindaje Forense Integral (`C1–C4`, `A1–A4`, `M1–M4`):**
  - Corregido `rust/nextscan-core/src/pdf_compress.rs` para usar `as_name()` de `lopdf 0.34`, soportar filtros `/DCTDecode` en nombre o arreglo y proteger contra bombas de descompresión (`6000 px` / `36 MB` máx.), alineando `Cargo.toml` a `1.6.0`.
  - Corregidos `countPdfPagesLightweight` (guardia `> 40 MB` anti-OOM), limpieza de registros `IS_PENDING` huérfanos en `MediaStore`, permisos del chooser al compartir, sufijo UUID anti-colisión en `uniquePdfFile`, reciclaje de `Bitmap` de firma fuera del hilo principal, confinamiento en `PdfViewerDialog` y eliminación de operadores `!!` y acoplamiento estático.

---

## [1.5.0] — Compilación `6`

### Backend de Concurrencia Controlada, Compilación Multipágina en *Streaming* y Pulido de Precisión
- **Planificador anti-saturación de CPU/E/S (`ProcessingScheduler` + `MemoryGuard`):** limita el paralelismo real según el hardware (`Semaphore` + `limitedParallelism`), monitorea presión de heap (`isHeapPressureHigh`), aplica respiros cooperativos (`yield`/`delay`) entre páginas pesadas y reporta progreso en vivo por página durante importaciones, compilación y unión de PDFs.
- **Compilación multipágina PDF en *streaming* y motor híbrido (`LocalMultiPagePdfCompiler` + `AndroidLocalFallbackEngine` + `ResilientScanEngine`):** compila imágenes capturadas hacia PDFs A4 multipágina (y Modo Cédula) decodificando una sola página a la vez con reciclaje inmediato de bitmaps y guardado atómico en almacenamiento local (`compileImageFilesToPdf` / `exportScanBatchToPdf`), funcionando incluso sin `.so` nativo mientras prioriza Rust cuando está compilado.
- **Caché de metadatos y confinamiento de seguridad:** `DocumentVaultRepository` cachea el conteo de páginas por versión de archivo (`path#lastModified#length`) con cesión cooperativa y comparte `isPathConfinedToVault` con `PdfExportAndPrintHelper` para bloquear rutas fuera de la bóveda privada.
- **Proyección exacta `1:1` en vistas previas (`PageBoundsMath`):** unificado `computeFittedContentRect` en `CropQuadOverlay`, `SignaturePlacementStep` y `PdfAnnotateDialogs` para eliminar desviaciones de coordenadas en texto, resaltador y firma manuscrita.
- **Accesibilidad y modularización (`≤ 400` líneas):** garantizados objetivos táctiles `≥ 48 dp` en `PdfViewerOverlays` y `DocumentLibraryComponents`, eliminados parámetros/imports muertos en `ScannerCameraComponents` y modularizados `SignaturePlacementStep`, `ScannerOverlayControls` e `IncomingIntentParser`.

---

## [1.4.0] — Compilación `5`

### Suite PDF Completa, Cámara a Pantalla Completa e Integración Total con Android
- **Anotaciones vectoriales en Rust (`pdf_annotate.rs`, sin rasterizar el PDF):** escribir texto libre con **corrector blanco opcional** (tapa texto anterior y escribe encima), **resaltador translúcido** (`/ExtGState` `/ca 0.35`), **marca de agua diagonal** en todas las páginas y **numeración automática** (`1 / N`) al pie.
- **Cámara profesional a pantalla completa (`ScannerScreen` + `ScannerBatchReviewDialog`):** visor `100 %` inmersivo sin zonas negras muertas, obturador circular blanco con doble anillo, tira flotante de filtros, acceso rápido a Galería y hoja dedicada de revisión/recorte de lote.
- **Visor PDF HD mejorado:** cápsulas más finas, deslizador rápido de página (*scrubber*) para documentos largos y botones directos a **Editar, Compartir, Imprimir y Exportar página a JPG**.
- **Exportación e integración de sistema (`PdfExportAndPrintHelper` + `AndroidManifest`):** exportar hojas PDF a imágenes JPG en la Galería (`Pictures/NextScan/`), impresión nativa con `PrintManager`, apertura directa de cualquier PDF externo (`ACTION_VIEW` directo al Visor HD) y soporte `ACTION_SEND_MULTIPLE` para unir varios PDFs o importar lotes de fotos desde WhatsApp/Gmail.
- **Nuevo icono profesional vectorial:** Adaptive Icon geométrico (esquinas de escáner + hoja doblada + haz azul zafiro) con capa monocroma oficial para Android 13–16.

---

## [1.3.0] — Compilación `4`

### Estándar Visual *Content-First* (Minimalismo Documental + Cristal Sutil)
- **Paleta neutra profesional:** grafito OLED (`#0B0B0D`) en oscuro y blanco humo (`#F4F4F6`) en claro con un único acento Azul Zafiro (`#0A84FF` / `#0066CC`), dejando el papel blanco como protagonista absoluto y reservando el cristal translúcido solo para capas flotantes.
- **Arquitectura de flujo real sin pestañas vacías:** la app abre directamente en **Documentos** (con buscador local instantáneo, tarjetas limpias de 1 fila con miniatura real + menú `⋮` y un único FAB principal **«Escanear»**); el **Escáner** y el **Editor PDF** abren a pantalla completa con botón de retorno `←`.
- **Editor PDF sin ruido visual:** cuadrícula limpia de hojas (`CleanEditablePageTile`) sin 5 botones repetidos debajo de cada página; al seleccionar una hoja se opera desde **una única barra contextual flotante en cristal sutil** (`EditorFloatingActionBar`: Ver, Subir, Bajar, Rotar, Copiar, Borrar), con cabecera minimalista (`←`, título, menú `⋮` de herramientas y botón único «Guardar»).
- **Visor PDF HD neutro:** fondo `#0B0B0D` y cápsulas flotantes en cristal grafito (`#1C1C21`), conservando swipe lateral (`HorizontalPager`), doble toque `1× ↔ 2.5×`, pellizco/pan y modo inmersivo.

---

## [1.2.0] — Compilación `3`

### Rediseño Liquid Glass, Miniaturas Reales y Visor con Swipe
- **Tema Liquid Glass con identidad fija:** nueva paleta azul zafiro (`#60A5FA`/`#2563EB`) + turquesa (`#2DD4BF`/`#0D9488`) independiente del fondo de pantalla, telón `NextScanLiquidBackdrop` con dos auras radiales en un solo pase `drawBehind` y tarjetas `NextScanGlassCard` con borde refractivo degradado.
- **Navegación inferior nativa sin píldora (`LiquidNavigationDock`):** 3 orbes de cristal independientes flotando sobre degradado inferior con botón central destacado de Escáner (`58 dp`) e íconos temáticos Rounded (`FolderCopy`, `DocumentScanner`, `EditNote`), conservando `NavigationRail` transparente en tablets (`≥ 600 dp`).
- **Corrección crítica de miniaturas PDF reales (`PdfThumbnailLoader`):** cambio de `Bitmap.Config.RGB_565` a `Bitmap.Config.ARGB_8888` (requisito obligatorio de `PdfRenderer.Page.render()` en dispositivos Android reales) a `260 px` sobre fondo blanco.
- **Editor PDF compacto en cuadrícula de 2 columnas:** cabecera condensada con botón cápsula *Guardar* y 4 chips cortos en cristal (*Rango*, *Añadir*, *Firmar*, *Limpiar*), cuadrícula de 2 columnas en móvil (`176 dp` adaptativa en tablet) y tarjetas `CompactEditablePageCard` con miniatura protagonista, badges flotantes y micro-barra directa de 5 acciones (`↑`, `↓`, `↻`, `❐`, `🗑`).
- **Visor PDF HD con swipe fluido e inmersión:** `HorizontalPager` con precarga vecina (`beyondViewportPageCount = 1`) y caché por página para evitar parpadeos, arbitraje táctil que separa swipe en `1×` de pellizco/pan hasta `5×`, doble toque `1× ↔ 2.5×`, toque simple inmersivo para ocultar/mostrar las cápsulas flotantes Liquid Glass y controles rápidos *Normal / Noche / Sepia*.

---

## [1.1.0] — Compilación `2`

### Nuevas Funciones y Mejoras
- **Estabilidad de CameraX:** desvinculación determinista (`boundProvider.unbindAll()`) en `DisposableEffect.onDispose` y lectura de capturas fuera del hilo principal para eliminar `BufferQueue has been abandoned` al cambiar de pestaña.
- **Miniaturas reales y animaciones físicas:** nuevo `PdfThumbnailLoader` (`PdfRenderer` 220 px `RGB_565` con `LruCache(24)`), miniaturas muestreadas en el lote de escaneo, giro instantáneo en tiempo real (`rotationZ`), reordenamiento animado con `Modifier.animateItem()`, transiciones `AnimatedContent` entre pestañas y elevación animada en tarjetas seleccionadas.
- **Toque directo en todo el flujo:** toque en cualquier tarjeta de Documentos para abrir el visor HD (con arrastre cuando hay zoom y cierre determinista de descriptores), toque en cada página del Editor PDF para abrir el visor en esa página exacta con su rotación, y vista previa ampliada al tocar miniaturas del escáner.
- **Vocabulario profesional:** etiqueta visible actualizada a **«Realce Pro»** (*Elimina sombras, mejora contraste y nitidez*), junto con *Blanco y negro*, *Color*, *Grises* y *Original* (sincronizado con avisos ópticos de Rust).
- **Diseño responsivo real:** barra inferior flotante redondeada con acento sutil de cristal en móviles (`< 600 dp`) y `NavigationRail` lateral + cuadrículas adaptativas (`300 dp`) + escáner dividido cámara/controles en tablets y horizontal (`≥ 600 dp`).
- **Editor PDF y Escáner avanzados:**
  - Extracción de rangos de páginas (`splitPdfRange`).
  - Recorte táctil interactivo de 4 esquinas con lupa circular (`CropQuadOverlay`).
  - Inserción de páginas en un PDF existente desde otro PDF (SAF) o desde el lote actual del escáner.
  - Firma manuscrita local transparente + sello de fecha estampados vectorialmente en Rust (`pdf_stamp.rs`, `XObject` + `SMask`, sin rasterizar el PDF).
  - Perfiles de compresión PDF para trámites (*Alta*, *Equilibrada* y *Ligera < 2 MB*).
- **Endurecimiento de seguridad y memoria:** validación estricta de rutas en la bóveda (`DocumentVaultRepository`), conteo ligero de páginas con `PdfRenderer` para evitar picos OOM, `PickVisualMedia` sin permisos amplios, limpieza en `onTrimMemory`, escape JSON completo en JNI, `panic = "unwind"` en Rust y topes de carga al unir/transformar PDFs.

---

## [1.0.0] — Compilación `1`

### Lanzamiento Inicial
- Motor óptico nativo en Rust (`nextscan-core`) preparado para lentes sucias, rayadas o poca luz (homografía 4 esquinas, eliminación de velo/sombras, nitidez sin ruido y binarización `Sauvola`).
- Motor estructural PDF en Rust (`lopdf`): creación multipágina, Modo Cédula A4, unión de PDFs, reordenamiento, rotación, eliminación, división/extracción y limpieza de metadatos.
- Interfaz Android nativa en Jetpack Compose (Material 3 + acentos sutiles de cristal adaptables al hardware), escáner CameraX resiliente, visor PDF HD (`1×–5×`) y base de biblioteca local.
