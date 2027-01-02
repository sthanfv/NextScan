# NextScan

![Estado](https://img.shields.io/badge/versión-v2.7.2-2563EB?style=flat-square)
![Licencia](https://img.shields.io/badge/licencia-GPL--3.0-16A34A?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--37)-3DDC84?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?style=flat-square)
![Rust](https://img.shields.io/badge/Rust-Nativo%20JNI-F97316?style=flat-square)
![Privacidad](https://img.shields.io/badge/privacidad-100%25%20local-0EA5E9?style=flat-square)

**NextScan** (`com.nextscan.app`) es un **escáner de documentos, visor HD, OCR offline y editor PDF 100 % local y bilingüe (Español / Inglés)** diseñado para funcionar con fluidez incluso en **teléfonos antiguos, con poca RAM, tablets o cámaras con lentes sucias, rayadas o poca luz**.

> **Estado actual:** **Versión `v2.7.2` (`versionCode = 53`) — Negrita/cursiva multi-peso real (`FontListFontFamily`) y botón «Aa» de mayúsculas/minúsculas por fragmento, arrastre translúcido de párrafos (sin losa blanca opaca al reubicarlos), posicionador inteligente libre de colisiones entre barra flotante/sujetador/rotación (`ComposerSmartPlacement`), cabecera `360 dp` pulida y prioridad alta al abrir PDFs externos (`application/pdf`, `application/x-pdf` y `.pdf` como `octet-stream`).** Consulta también la lista de cierre pre-lanzamiento en [`docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md`](docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md).

Combina una interfaz nativa **Content-First** con **Skin Adaptativo «Mica / Cristal»** (desenfoque GPU real vía **Haze `1.7.3`** en Android 12+, degradado Mica ligero en equipos modestos y modo plano ante ahorro de batería en **Kotlin + Jetpack Compose Material 3**) y un **backend resiliente de concurrencia controlada** (`ProcessingScheduler` + `ResilientScanEngine`) respaldado por el **núcleo nativo Rust (`nextscan-core`, alineado a páginas ELF de 16 KB)**, **OCR 100 % local (`Tesseract4Android`)** y un **compilador PDF multipágina en *streaming*** (`LocalMultiPagePdfCompiler`).

---

## Principios de Ingeniería y Privacidad

- **Privacidad local estricta y red confinada bajo tu permiso:** tus cédulas, facturas, contratos y firmas nunca salen del teléfono. Sin anuncios, sin rastreadores y sin Google Play Services; la red HTTPS cifrada únicamente se activa si tú pulsas explícitamente descargar una fuente en Google Fonts (`SecureGoogleFontGateway`), comprobar actualizaciones oficiales en GitHub Releases (`SecureAppUpdateChecker`, verificación *fail-closed*) o descargar un diccionario OCR oficial verificado por SHA-256 (`SecureOcrLanguageGateway`, `tessdata_fast` `4.1.0`).
- **Concurrencia controlada sin saturar el procesador:** `ProcessingScheduler` dosifica tareas de CPU y E/S según el hardware real (`Semaphore` + `limitedParallelism`), cede tiempo entre páginas pesadas (`yield` / respiro térmico ante presión de heap), protege equipos de baja RAM ante PDFs gigantes (`> 40 MB`) y compila PDFs multipágina en *streaming*.
- **Cero consumo en segundo plano:** cada módulo arranca solo cuando lo usas, verifica su resultado y se detiene al terminar (`ON_STOP` y `DisposableEffect` desvinculan CameraX y liberan memoria al instante).
- **Cero fallas silenciosas:** el motor Rust prohíbe `.unwrap()`/`.expect()` en producción; PDFs protegidos por contraseña, imágenes rotadas por EXIF o modelos OCR ausentes se gestionan con mensajes claros y recuperables en español.
- **Escudo estricto de entradas y salidas (`DocumentSecurityValidator` + `PdfDictionaryTokenScanner`):** valida firma real, integridad (`%PDF-`/`%%EOF` y conteo exacto de bytes), dimensiones seguras de fotos (`≤ 64 MP`), esquemas de URIs entrantes, inspecciona `/ObjStm` comprimidos (máx. `16 MB`, *fail-closed*), escanea archivos grandes en *streaming* (`> 45 MB` hasta `180 MB`), bloquea smuggling por comentarios/literales y contenido activo (`/JavaScript`, `/JS`, ofuscación `#XX`, `/Launch`, `/SubmitForm`, `/RichMedia`, `/XFA`, `/OpenAction`+`/URI`), confina el intercambio temporal a `cacheDir/shared_docs/` y desactiva extracción/backup en la nube (`data_extraction_rules.xml`).
- **Accesos directos Android con colas seguras:** integración directa con otras apps y almacenamiento del equipo mediante selectores nativos multiarchivo (`OpenMultipleDocuments`, `PickMultipleVisualMedia`, `CreateDocument`, `FileProvider`, `ACTION_VIEW`/`ACTION_SEND`/`ACTION_SEND_MULTIPLE`) con colas FIFO serializadas y estado transitorio retenido en `ViewModel` (`SafExportStagingHolder`).
- **Calidad estricta y auditoría automática Compose:** límite inmutable **`≤ 400` líneas**, prohibición de punto y coma (`;`/`;;`) y auditoría estática automática de componentes Jetpack Compose mediante reglas personalizadas de **Detekt 2.0** (`:detekt-rules`: `MaxFileLines`, `NoSemicolons`, `ComposeTextOverflowGuard`, `ComposeFixedHeightClipGuard` y `ComposeSelectorTouchAndOverlapGuard` para prevenir desbordamientos de texto, recortes por altura rígida y selectores/deslizadores menores a `48 dp`), además de **`≤ 400` líneas** en `.rs`, versionado aislado en [`version.properties`](version.properties), análisis estático (`Detekt` + `Android Lint` + `cargo clippy`) y pruebas reales de comportamiento y seguridad (`cargo test` + JUnit/Robolectric/Compose UI).

---

## Capacidades Principales (`v2.6.3`)

1. **Redactor Profesional Multipágina (tipo Word → PDF) y Compositor Visual Multi-Capa:**
   - **Botón unificado «Crear» en la biblioteca:** ofrece *Redactar documento (tipo Word → PDF)*, *Nuevo PDF en blanco (diseño libre)*, *Escanear con cámara*, *Importar archivo PDF* e *Importar fotos de galería*.
   - **Redactor Multipágina 100 % Offline (`RichDocumentWriterDialog` + `RichDocumentPdfCompiler`):** redacta informes, cartas y escritos jurídicos de `1..N` páginas con títulos H1–H3 anti-huérfanos, párrafos con **Izquierda / Centro / Derecha / Justificado real (`Tw`)**, negrita/cursiva/subrayado, paleta corporativa de colores, inserción rápida de fecha, listas con viñetas o numeradas, **tablas vectoriales con cabeceras repetidas y ajuste automático de códigos/URLs largos**, recuadros destacados multipágina sin solapamientos, saltos de página, **compatibilidad universal ISO 32000-1** (`/FlateDecode` en producción para páginas y firmas PNG + `/SMask`, `/CropBox`, `/Info`, `/ID` de 16 bytes y normalización WinAnsi de símbolos), bloque de firma manuscrita, franjas interactivas de encabezado/pie con `Página X de Y` / `Page X of Y`, carga asíncrona del borrador y autoguardado atómico con *debounce*.
   - **Estudio Visual de Hojas («Editar hoja») con Tarjeta de Edición sin Escala (`1:1`), Barra Flotante por Fragmento, Líneas Magnéticas Inteligentes y Formato Parcial Multi-Estilo (Kotlin + Rust):** separa automáticamente títulos centrados, subtítulos cortos en mayúsculas, listas y párrafos independientes conservando su alineación original (`PageParagraphGrouper`); al tocar para escribir abre una **tarjeta de edición sin escala (`1:1`, fuera del zoom del lienzo)** (`ComposerFocusedTextCard`) donde las **2 gotas nativas de Android** y el menú del sistema funcionan con precisión exacta; al seleccionar cualquier palabra o frase despliega una **barra flotante rápida** (`ComposerFragmentQuickBar`, objetivos `≥ 48 dp`) para aplicar **negrita, cursiva, color y escala relativa (`70 %–200 %` con restablecimiento en 1 toque)** únicamente al fragmento elegido (`richSpans` con `fontScale`, vista previa en vivo, borrador, autoguardado SHA-256 y exportación PDF vectorial con tamaño real en `LocalPdfStyledTextOps`), además de **separar cualquier fragmento en su propia caja móvil independiente** (`Separar` + `ExtractedTextSplitResult`); sobre el lienzo ofrece **cápsulas flotantes de alto contraste garantizado (`≥ 11:1`)**, **líneas magnéticas inteligentes bloque-a-bloque** (`ComposerMagneticGuides` + `ComposerMagneticGuidesOverlay` con marcas editoriales de esquina, anclajes de borde y háptica sutil al encajar) y una **lupa circular de 4 cuadrantes con retícula abierta y cápsula HUD de ubicación en vivo** (`PrecisionPageMagnifier`), reordenamiento Z por arrastre en Capas (`DragHandle ≥ 48 dp`), paneles **«Cristal Vivo» WCAG 2.1 AA**, selección táctil OCR con auto-desplazamiento, conservación de tono de papel, formas y sellos personalizados.
   - **Motor híbrido ISO 32000-1/2 con paridad vectorial en Rust y Kotlin:** creación, composición multi-capa, geometría heredada de página (`/CropBox`, `/MediaBox`, `/Rotate`), PDF buscable (`3 Tr`), censura destructiva (incluyendo *Form XObjects*), unión con preservación de `/Resources` heredados, reordenamiento, rotación, extracción, marca de agua, numeración y limpieza funcionan de forma nativa en Rust (`libnextscan_core.so`) y mediante respaldo vectorial puro en Kotlin.
2. **Escáner Profesional con Visión Sobel + Casco Convexo, Modo Lote Fluido y PDF Buscable (`3 Tr`):**
   - **Detección de bordes real con Sobel 3×3 y casco convexo de 4 esquinas (`edge_detector.rs` + `SobelEdgeDetector.kt` + `QuadStabilityTracker`):** detecta polígonos reales de documentos inclinados y sobre fondos complejos a `4 fps` en plano Y y fotos estáticas sin sumar librerías pesadas, exigiendo cambio real de hoja antes de disparar la siguiente autocaptura.
   - **Modo Lote Fluido y PDF Buscable opcional (`ScanBatchQueueCoordinator` + `SearchablePdfComposer`):** dispara página tras página sin bloquear el obturador con invalidación generacional anti-páginas zombi, permite reordenar, rotar `90°` conservando el recorte personalizado, retomar cualquier hoja en su posición exacta, descartar el lote desde el diálogo de salida, aplicar filtros a todo el lote y activar el interruptor **«PDF buscable con texto OCR»** para incrustar capa invisible (`3 Tr`) con submuestreo seguro anti-OOM al compilar hasta `50` páginas A4 (o **Modo Cédula** frente/reverso).
   - **Modo Libro (2 páginas por foto)** y **recorte interactivo de 4 esquinas** con lupa circular y filtros profesionales (*Realce Pro*, *Blanco y negro* con binarización adaptativa en malla 16×16 + dilatación 3×3 resistente a sombras e iluminación interior, *Color*, *Grises* y *Original*).
3. **Bóveda Inteligente, Bilingüe ES/EN, Diccionarios OCR Offline, Seguridad AES-128/AES-256 y Lectura Segura:**
   - **Cifrado AES-128 (`/V 4 /R 4 /AESV2`) y Desbloqueo en Memoria AES-128 / AES-256 (`PdfPasswordCryptoEngine` + `PdfAes256Crypto` + `PdfRawObjectCodec`):** desbloquea PDFs protegidos con `R2/R3 RC4`, `R4 AES-128` y **`R5/R6 AES-256` (ISO 32000-2 Algoritmo 2.B)** respetando `/EncryptMetadata false`, `/Identity`, `/XRef` streams y desempaquetado `/ObjStm`, sin crear `String` de contraseña en heap ni escribir claves en disco.
   - **Validación contextual sin falsos positivos y Modo Lectura Segura (`DocumentSecurityValidator` + `PdfDictionaryTokenScanner` + `PdfSecurityClassifier`):** distingue destinos benignos (`/OpenAction [3 0 R /Fit]` + enlaces `/URI` clicables) de ataques reales (`/OpenAction`/`/AA` con `/URI` inline o indirecto), y ofrece abrir formularios con scripts (`/JS`, `/AA`, `/XFA`) neutralizando disparadores activos.
   - **Censura Destructiva Irreversible (`LocalPdfV2Operations` + `pdf_searchable_redact.rs` + `pdf_redact_ops.rs`):** elimina operadores de texto reales dentro del área censurada (incluyendo *Form XObjects*) y quema un rectángulo negro opaco permanente imposible de copiar o revelar.
   - **Interfaz Bilingüe Completa Español / Inglés, Presupuesto Adaptativo de Disco y Gestor OCR Multi-Idioma (`AppLanguagePreferences` + `NextScanI18n` + `EditorWorkingDraftManager` + `OcrLanguageManager`):** cambia el idioma completo de la interfaz en vivo desde Ajustes (blindado para pantallas estrechas `360 dp` y `fontScale 1.3×`, reaccionando a cambios del sistema), administra un presupuesto adaptativo de disco para instantáneas Undo/Redo con purga automática de temporales huérfanos al arranque sin servicios en segundo plano, muestra progreso de cola/renderizado para equipos modestos e importa diccionarios `.traineddata` locales acotados (máx. `25 MB`) vía SAF para OCR simultáneo en múltiples idiomas (`spa+eng`).
   - **Búsqueda por contenido OCR offline, Papelera 30 días, Respaldo ZIP Bidireccional, Carpetas y Bloqueo Biométrico:** búsqueda instantánea persistente ante rotación sin tildes con salto a página exacta, limpieza automática de carpetas vacías, guardado atómico en dos fases, respaldo ZIP seguro contra *Zip Slip* / *Zip Bomb* y protección biométrica con `FLAG_SECURE` persistente ante giros de pantalla.
4. **Visor PDF Élite, Explorador «PDFs en tu teléfono», OCR Offline, Editor PDF Estructural, Impresión Asíncrona y Convertidor Office Profesional:**
   - **Explorador «PDFs en tu teléfono» y Modo Lectura Rápida (`DevicePdfDiscoveryRepository` + `DevicePdfExplorerSheet` + `DevicePdfExplorerController`):** descubre PDFs públicos (`MediaStore` con consultas parametrizadas) y carpetas externas autorizadas una sola vez vía SAF (`ACTION_OPEN_DOCUMENT_TREE` con permiso persistente de solo lectura, sin pedir `MANAGE_EXTERNAL_STORAGE`). Permite abrir archivos al instante sin duplicarlos en `cacheDir/quick_viewer/` (purga automática al bloquear la bóveda) o guardar una copia explícita en la bóveda.
   - **Visor PDF Élite HD y Miniaturas Proporcionales (`PdfViewerSession` + `PdfViewerRenderController` + `PdfThumbnailLoader` + `PdfReadingStateStore` + `PdfDocumentIntelligenceEngine` + `PdfTextSearchExtractor` + `PdfSmartMarginCropper` + `PdfReadAloudController`):** tres modos de vista (*Página*, *Continuo* con purga automática de bitmaps fuera de ventana y *2 páginas* con `HorizontalPager` táctil bidireccional), renderizado reactivo al abrir la sesión y recorte inteligente de márgenes con control generacional sin condiciones de carrera, búsqueda de texto con resaltado y salto exacto, marcadores personales e índice PDF (`/Outlines`), enlace externo `/URI` restringido exclusivamente a `https://` con confirmación explícita, Modo Reflow y Lectura en Voz Alta (`TextToSpeech` local) con estado de análisis en vivo y acceso directo a OCR en páginas escaneadas, memoria atómica de página/zoom/disposición/marcadores, cápsulas Mica/Cristal con objetivos `≥ 48 dp` e impresión en segundo plano con conteo real de páginas y rangos `PageRange` (`PdfExportAndPrintHelper`).
   - **Reordenamiento táctil por arrastre, Selección Múltiple por Lote y PDF Buscable bajo demanda (`EditorGridDragSupport` + `EditorMultiSelectBars`):** reordenamiento con háptica en un paso Undo/Redo, operaciones por lote protegiendo siempre la última página, generación bajo demanda de PDF buscable (`3 Tr`) y botón **«Unir + Índice»** desde la Biblioteca.
   - **Arsenal Avanzado de Manipulación PDF 100 % Offline (Fase 2 — `PdfAdvancedToolsSheet`, `PdfCompareDialog`, `PdfPhase2ToolkitController`):** accesible tanto desde el Editor PDF como desde las acciones de cada documento en la Biblioteca. Incluye **Comparar 2 PDFs** (texto `+`/`−` y superposición visual `PdfRenderer`), **Aplanar PDF (Flatten)** (fija firmas, sellos y formularios eliminando `/AcroForm`/`/Annots`/`/JS`), **Reparar PDF dañado** (elimina basura inicial y reconstruye `/Catalog`, `/Pages`, `xref` y `%%EOF`), **División inteligente** (por peso máximo `< 1/2/5/10 MB`, cada `N` páginas o separación de impares/pares), **Unión con Tabla de Contenidos (`/Outlines`)** legible automáticamente por el Visor PDF Élite, **Normalización A4/Carta**, imposición **N-Up (2 o 4 por hoja)**, **Folleto (Booklet)** de grapado central y conversión real a **Escala de Grises**.
   - **Revisión, Formularios `AcroForm` y Estudio de Sellos (Fase 3 — `PdfReviewToolsDialog`, `PdfAcroFormDialog`, `StampStudioDialog`, `PdfPhase3Controller`):** integrados como Grupo 4 en `PdfAdvancedToolsSheet`. Incluye anotaciones estándar PDF (`/Underline`, `/StrikeOut`, notas adhesivas `/Text` `/Comment` y dibujo vectorial `/Ink`), extracción masiva de imágenes incrustadas (`/Subtype /Image`) a `.zip`, rellenado interactivo de formularios `AcroForm` (`/Tx`, `/Btn`, `/Ch`) con **«Mis datos frecuentes»** y puerta biométrica opcional, y **Estudio de Sellos y Firmas Limpias** (Android Photo Picker sin permisos, deslizador de umbral `60..245` a PNG transparente y biblioteca local **«Mis sellos»**).
   - **Convertidor Universal 100 % Local (`PdfUniversalConverter` + `DocxTableAndImageWriter` + `PptxThemeTemplateWriter`):** exporta cualquier PDF sin internet hacia **Word editable (`.docx`) con tablas reales `<w:tbl>` e imagen de respaldo `<w:drawing>` en hojas escaneadas sin texto**, **Presentación panorámica HD (`.pptx`) con notas del orador editables (`notesSlideN.xml`)**, **Imágenes PNG `300 DPI`**, **JPG** y **Markdown (`.md`)**.
5. **Tema Oscuro Dinámico Material 3, Transiciones Shared Axis para Gama Baja, Diseño Responsivo y Accesible:**
   - **Selector dinámico de tema oscuro y Material You (`ThemePreferences` + `NextScanTheme` + `ThemeModeControls`):** alternancia instantánea (`Sistema / Claro / Oscuro`) y soporte de color dinámico Material 3 en Android 12+ (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) desde la Biblioteca/Galería, Escáner, Revisión de Lote, Vista Previa de Página y Ajustes, sincronizando iconos de barras del sistema (`WindowCompat.getInsetsController`) y cumpliendo objetivos táctiles `≥ 48 dp` con semántica TalkBack completa.
   - **Transiciones Material 3 Shared Axis y Resorte de Paneles adaptadas a gama baja (`NextScanMotion`):** conmutan automáticamente entre perfil completo (`300 ms` Shared Axis y resorte espacial suave `0.82f` en el panel lateral de Capas), perfil ligero GPU para baja RAM o ahorro de batería (`180 ms`, recorrido `6 %`, sin `SizeTransform`/escalado ni reflows verticales, blur Haze pausado durante el cambio y arranque diferido de CameraX con `TextureView` compatible) y modo instantáneo si Android tiene animaciones desactivadas. Endurecido además con auditoría forense integral (confinamiento estricto de bóveda y exportación ZIP con purga al bloquear, validación estricta `URI` de enlaces HTTPS, protección biométrica estricta en autorrelleno AcroForm, liberación determinista de `Inflater`, lecturas SAF acotadas y decodificación asíncrona de sellos en `Dispatchers.IO`).
   - **Soporte nativo multi-densidad y motor centralizado de adaptabilidad total multipantalla (`app/build.gradle.kts` + `AndroidManifest.xml` + `NextScanAdaptiveDisplay` + `AdaptiveSingleLineText`):** habilita soporte vectorial nativo (`vectorDrawables`), particionamiento por densidad/ABI preservando ES/EN, `<supports-screens anyDensity="true" resizeable="true" />`, manejo reactivo de `density|fontScale|uiMode` sin recreación destructiva y constantes `BuildConfig` (`MIN_ADAPTIVE_FONT_SCALE = 0.85f` .. `MAX_ADAPTIVE_FONT_SCALE = 2.0f`). Mide en vivo el contenedor real (`BoxWithConstraints`), `fontScale`, `densityDpi`, `smallestScreenWidthDp` y multiventana para reajustar espaciados, cabeceras, barras flotantes, bandejas y escalado tipográfico de una sola línea (`TextAutoSize.StepBased`) evitando cortes, saltos a 2 líneas o solapamientos desde `280–320 dp` a `fontScale 2.0×` (`mdpi` hasta `xxxhdpi`) hasta tablets `≥ 840 dp`.
   - **Teléfono (`< 600 dp`):** abre directo en Documentos con FAB principal unificado **«Crear»**; Escáner, Compositor y Editor PDF operan a pantalla completa con márgenes Edge-to-Edge estables sin saltos al cambiar de vista.
   - **Tablet / Horizontal (`≥ 600 dp`):** `NavigationRail` lateral transparente con insets de borde a borde, ancho máximo equilibrado (`1120 dp`) y cuadrículas adaptativas.

---

## Versionado Oficial Aislado (`SemVer 2.0.0`)

NextScan gestiona su versión de forma aislada en [`version.properties`](version.properties) (`VERSION_MAJOR`, `VERSION_MINOR`, `VERSION_PATCH` y `VERSION_CODE`), consumida por `app/build.gradle.kts` y auditada automáticamente por `ArchitectureStandardsTest` frente a `rust/nextscan-core/Cargo.toml` y `CHANGELOG.md`:
- **`MAYOR` (`X.0.0`):** cambios arquitectónicos mayores o incompatibles.
- **`MENOR` (`1.X.0`):** nuevas funciones retrocompatibles.
- **`PARCHE` (`1.0.X`):** correcciones de fallos, mejoras de seguridad o ajustes internos.

---

## Compilación y Pruebas Locales

```bash
# 1. Pruebas reales y linter del motor nativo Rust:
cd rust/nextscan-core
cargo test
cargo clippy -- -D warnings

# 2. Compilar librerías nativas Android (.so ARM64 y ARMv7 con alineación ELF 16 KB):
# En Linux / macOS / CI:
./scripts/build_rust_android.sh
# En Windows (PowerShell):
.\scripts\build_rust_android.ps1
# Opcional: añadir --include-x86_64 (-IncludeX86_64) para emuladores o Chromebooks x86_64.

# 3. (Opcional OCR offline) Copiar el diccionario spa.traineddata (tessdata_fast):
# app/src/main/assets/tessdata/spa.traineddata

# 4. Validación Android (pruebas de :detekt-rules + Detekt + pruebas unitarias + Lint):
cd ../..
./gradlew verifyAll
./gradlew :app:assembleRelease

# 5. Baseline Profile y Macrobenchmarks (requiere dispositivo físico o emulador API 33+):
./gradlew :app:generateBaselineProfile
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest

# 6. Pruebas automáticas E2E Smoke en tu propio teléfono por USB (100 % gratis, sin minutos de pago en GitHub Actions):
# Requiere Maestro CLI (https://maestro.mobile.dev) y un teléfono Android con Depuración USB activa:
# En Windows (PowerShell):
.\scripts\run_smoke_local.ps1
# En Linux / macOS:
./scripts/run_smoke_local.sh
# Las compilaciones debug también activan StrictMode automáticamente (NextScanDebugStrictMode)
# para reportar bloqueos de disco en pantalla o recursos nativos sin cerrar en Logcat.
```

### ABIs nativas publicadas y red opcional

- **ABIs en el APK oficial:** `arm64-v8a` y `armeabi-v7a` (alineación ELF de 16 KB para Android 15+). Los equipos `x86_64` funcionan mediante el respaldo puro en Kotlin o pueden compilar `libnextscan_core.so` con `./scripts/build_rust_android.sh --include-x86_64`.
- **Permiso `INTERNET`:** NextScan nunca sube tus documentos ni realiza conexiones automáticas en segundo plano. La red solo se usa si pulsas **Descargar fuente** (`SecureGoogleFontGateway`, Google Fonts con verificación SFNT), **Buscar actualizaciones** (`SecureAppUpdateChecker`, GitHub Releases con verificación *fail-closed* de propietario y SHA-256) o **Descargar idioma OCR** (`SecureOcrLanguageGateway`, `tessdata_fast` `4.1.0` anclado a commit inmutable y verificado por SHA-256); también puedes importar fuentes `.TTF` / `.OTF` y diccionarios `.traineddata` sin conexión. Consulta [`PRIVACY.md`](PRIVACY.md).

---

## Alcance actual y limitaciones conocidas

Para mantener expectativas claras, estas capacidades **no** forman parte del alcance actual:
- Edición en línea de PDFs complejos de terceros con fuentes subconjuntadas o tablas/columnas anidadas.
- Formularios `XFA` heredados con lógica dinámica (se abren en Modo Lectura Segura neutralizando scripts activos; los formularios estándar `AcroForm` `/Tx`, `/Btn` y `/Ch` sí se rellenan interactivamente en Fase 3).
- OCR de escritura manuscrita o reconstrucción automática de tablas complejas desde fotos muy inclinadas.
- Sincronización en la nube (excluida por diseño de privacidad).

---

## Licencia y Terceros

Licenciado bajo **GNU General Public License v3.0 ([`LICENSE`](LICENSE))**. Todas las librerías de terceros (Apache-2.0 / MIT / BSD) se acreditan en [`NOTICE.md`](NOTICE.md).
