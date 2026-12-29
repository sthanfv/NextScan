# NextScan

![Estado](https://img.shields.io/badge/versión-v2.2.2-2563EB?style=flat-square)
![Licencia](https://img.shields.io/badge/licencia-GPL--3.0-16A34A?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--37)-3DDC84?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?style=flat-square)
![Rust](https://img.shields.io/badge/Rust-Nativo%20JNI-F97316?style=flat-square)
![Privacidad](https://img.shields.io/badge/privacidad-100%25%20local-0EA5E9?style=flat-square)

**NextScan** (`com.nextscan.app`) es un **escáner de documentos, visor HD, OCR offline y editor PDF 100 % local y bilingüe (Español / Inglés)** diseñado para funcionar con fluidez incluso en **teléfonos antiguos, con poca RAM, tablets o cámaras con lentes sucias, rayadas o poca luz**.

> **Estado actual:** **Fase de estabilización pre-release (`v2.0.1`).** Antes de abrir el lanzamiento público masivo, consulta las brechas conocidas, soluciones recomendadas y lista de cierre en [`docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md`](docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md).

Combina una interfaz nativa **Content-First** con **Skin Adaptativo «Mica / Cristal»** (desenfoque GPU real vía **Haze `1.7.3`** en Android 12+, degradado Mica ligero en equipos modestos y modo plano ante ahorro de batería en **Kotlin + Jetpack Compose Material 3**) y un **backend resiliente de concurrencia controlada** (`ProcessingScheduler` + `ResilientScanEngine`) respaldado por el **núcleo nativo Rust (`nextscan-core`, alineado a páginas ELF de 16 KB)**, **OCR 100 % local (`Tesseract4Android`)** y un **compilador PDF multipágina en *streaming*** (`LocalMultiPagePdfCompiler`).

---

## Principios de Ingeniería y Privacidad

- **Privacidad local estricta y red confinada bajo tu permiso:** tus cédulas, facturas, contratos y firmas nunca salen del teléfono. Sin anuncios, sin rastreadores y sin Google Play Services; la conexión HTTPS cifrada solo existe en una única pasarela aislada (`SecureGoogleFontGateway`) si tú decides explícitamente descargar una fuente tipográfica verificada desde Google Fonts.
- **Concurrencia controlada sin saturar el procesador:** `ProcessingScheduler` dosifica tareas de CPU y E/S según el hardware real (`Semaphore` + `limitedParallelism`), cede tiempo entre páginas pesadas (`yield` / respiro térmico ante presión de heap), protege equipos de baja RAM ante PDFs gigantes (`> 40 MB`) y compila PDFs multipágina en *streaming*.
- **Cero consumo en segundo plano:** cada módulo arranca solo cuando lo usas, verifica su resultado y se detiene al terminar (`ON_STOP` y `DisposableEffect` desvinculan CameraX y liberan memoria al instante).
- **Cero fallas silenciosas:** el motor Rust prohíbe `.unwrap()`/`.expect()` en producción; PDFs protegidos por contraseña, imágenes rotadas por EXIF o modelos OCR ausentes se gestionan con mensajes claros y recuperables en español.
- **Escudo estricto de entradas y salidas (`DocumentSecurityValidator` + `PdfDictionaryTokenScanner`):** valida firma real, integridad (`%PDF-`/`%%EOF` y conteo exacto de bytes), dimensiones seguras de fotos (`≤ 64 MP`), esquemas de URIs entrantes, inspecciona `/ObjStm` comprimidos (máx. `16 MB`, *fail-closed*), escanea archivos grandes en *streaming* (`> 45 MB` hasta `180 MB`), bloquea smuggling por comentarios/literales y contenido activo (`/JavaScript`, `/JS`, ofuscación `#XX`, `/Launch`, `/SubmitForm`, `/RichMedia`, `/XFA`, `/OpenAction`+`/URI`), confina el intercambio temporal a `cacheDir/shared_docs/` y desactiva extracción/backup en la nube (`data_extraction_rules.xml`).
- **Accesos directos Android con colas seguras:** integración directa con otras apps y almacenamiento del equipo mediante selectores nativos multiarchivo (`OpenMultipleDocuments`, `PickMultipleVisualMedia`, `CreateDocument`, `FileProvider`, `ACTION_VIEW`/`ACTION_SEND`/`ACTION_SEND_MULTIPLE`) con colas FIFO serializadas y estado transitorio retenido en `ViewModel` (`SafExportStagingHolder`).
- **Calidad estricta:** límite inmutable **`≤ 400` líneas** por archivo `.kt` y `.rs`, versionado aislado en [`version.properties`](version.properties), análisis estático (`Detekt` + `Android Lint` + `cargo clippy`) y pruebas reales de comportamiento y seguridad (`cargo test` + JUnit/Robolectric/Compose UI).

---

## Capacidades Principales (`v2.0.1`)

1. **Redactor Profesional Multipágina (tipo Word → PDF) y Compositor Visual Multi-Capa:**
   - **Botón unificado «Crear» en la biblioteca:** ofrece *Redactar documento (tipo Word → PDF)*, *Nuevo PDF en blanco (diseño libre)*, *Escanear con cámara*, *Importar archivo PDF* e *Importar fotos de galería*.
   - **Redactor Multipágina 100 % Offline (`RichDocumentWriterDialog` + `RichDocumentPdfCompiler`):** redacta informes, cartas y escritos jurídicos de `1..N` páginas con títulos H1–H3 anti-huérfanos, párrafos con **Izquierda / Centro / Derecha / Justificado real (`Tw`)**, negrita/cursiva/subrayado, paleta corporativa de colores, inserción rápida de fecha, listas con viñetas o numeradas, **tablas vectoriales con cabeceras repetidas y ajuste automático de códigos/URLs largos**, recuadros destacados multipágina, saltos de página, bloque de firma manuscrita, franjas interactivas de encabezado/pie con `Página X de Y`, estimación de páginas, 4 plantillas en un toque, reinicio con confirmación y autoguardado atómico endurecido.
   - **Editor Visual de Hojas («Editar hoja») con Paridad Vectorial Nativa Rust, Márgenes Magnéticos, Formas y Sellos:** combina cuadros de texto con **Izquierda / Centro / Derecha / Justificado (`Tw`)** y deduplicación de fuentes TrueType (`/FontFile2` con FNV-1a) tanto en Rust nativo (`pdf_truetype.rs` / `pdf_direct_edit.rs`) como en respaldo Kotlin, diagnóstico tipográfico transparente (*Verdana* → *Open Sans*), tintas corporativas, formas y casillas (`□ ○ ─ → ✓ ✗ ☑`), sellos rápidos profesionales, imágenes, firmas y guardia al cambiar de hoja.
   - **Motor híbrido con paridad vectorial 100 % en Kotlin y Rust:** todas las operaciones de creación, composición multi-capa vectorial, PDF buscable (`3 Tr`), censura destructiva, unión, reordenamiento, rotación, extracción, marca de agua, numeración y limpieza funcionan de forma nativa en Rust (`libnextscan_core.so`) y mediante respaldo vectorial puro en Kotlin sin rasterizar.
2. **Escáner Profesional con Visión Sobel + Casco Convexo, Modo Lote Fluido y PDF Buscable (`3 Tr`):**
   - **Detección de bordes real con Sobel 3×3 y casco convexo de 4 esquinas (`edge_detector.rs` + `SobelEdgeDetector.kt` + `QuadStabilityTracker`):** detecta polígonos reales de documentos inclinados y sobre fondos complejos a `4 fps` en plano Y y fotos estáticas sin sumar librerías pesadas, exigiendo cambio real de hoja antes de disparar la siguiente autocaptura.
   - **Modo Lote Fluido y PDF Buscable opcional (`ScanBatchQueueCoordinator` + `SearchablePdfComposer`):** dispara página tras página sin bloquear el obturador, permite reordenar, rotar `90°`, retomar cualquier hoja en su posición exacta, aplicar filtros a todo el lote y activar el interruptor **«PDF buscable con texto OCR»** para incrustar capa invisible (`3 Tr`) al compilar hasta `50` páginas A4 (o **Modo Cédula** frente/reverso).
   - **Modo Libro (2 páginas por foto)** y **recorte interactivo de 4 esquinas** con lupa circular y filtros profesionales (*Realce Pro*, *Blanco y negro*, *Color*, *Grises* y *Original*).
3. **Bóveda Inteligente, Bilingüe ES/EN, Diccionarios OCR Offline, Seguridad AES-128 y Lectura Segura:**
   - **Cifrado AES-128 (`/V 4 /R 4 /AESV2`) y Desbloqueo en Memoria (`PdfPasswordCryptoEngine` + `PdfSecurityDialogs`):** desbloquea PDFs protegidos por contraseña sin guardar claves en disco y permite exportar cualquier documento cifrado con contraseña de usuario/propietario 100 % local.
   - **Modo Lectura Segura para Formularios Oficiales (`PdfSecurityClassifier` + `LocalPdfSanitizer`):** ofrece abrir documentos con scripts de formulario (`/JS`, `/AA`, `/XFA`) neutralizando todos los disparadores activos en una copia segura, manteniendo bloqueo absoluto ante amenazas críticas (`/Launch`, `/SubmitForm`, `/RichMedia`).
   - **Censura Destructiva Irreversible (`LocalPdfV2Operations` + `pdf_searchable_redact.rs`):** elimina operadores de texto reales dentro del área censurada y quema un rectángulo negro opaco permanente imposible de copiar o revelar.
   - **Interfaz Bilingüe Español / Inglés y Gestor OCR Multi-Idioma (`AppLanguagePreferences` + `NextScanI18n` + `OcrLanguageManager`):** cambia el idioma de la interfaz en vivo desde Ajustes y administra o importa diccionarios `.traineddata` locales vía SAF para OCR simultáneo en múltiples idiomas (`spa+eng`).
   - **Búsqueda por contenido OCR offline, Papelera 30 días, Respaldo ZIP Bidireccional, Carpetas y Bloqueo Biométrico:** búsqueda instantánea sin tildes con salto a página exacta, papelera temporal de 30 días, respaldo ZIP seguro contra *Zip Slip* / *Zip Bomb* con deduplicación SHA-256 y protección biométrica con `FLAG_SECURE`.
4. **Visor HD, OCR Offline, Editor PDF Estructural y Convertidor Office Profesional:**
   - **Visor PDF HD con `HorizontalPager`:** desplazamiento lateral fluido, zoom `1× ↔ 2.5×` hasta `5×`, modos *Normal / Noche / Sepia*, cápsulas Mica/Cristal, soporte de apertura de PDFs cifrados y formularios en Modo Lectura Segura y acciones directas (*Editar*, *OCR*, *Compartir*, *Imprimir*, *Exportar JPG*).
   - **Reordenamiento táctil por arrastre, Selección Múltiple por Lote y PDF Buscable bajo demanda (`EditorGridDragSupport` + `EditorMultiSelectBars`):** reordenamiento con háptica en un paso Undo/Redo, operaciones por lote protegiendo siempre la última página y generación bajo demanda de PDF buscable (`3 Tr`) desde el Editor o Biblioteca.
   - **Convertidor Universal 100 % Local (`PdfUniversalConverter` + `DocxTableAndImageWriter` + `PptxThemeTemplateWriter`):** exporta cualquier PDF sin internet hacia **Word editable (`.docx`) con tablas reales `<w:tbl>` e imagen de respaldo `<w:drawing>` en hojas escaneadas sin texto**, **Presentación panorámica HD (`.pptx`) con notas del orador editables (`notesSlideN.xml`)**, **Imágenes PNG `300 DPI`**, **JPG** y **Markdown (`.md`)**.
5. **Diseño Responsivo y Accesible:**
   - **Teléfono (`< 600 dp`):** abre directo en Documentos con FAB principal unificado **«Crear»**; Escáner, Compositor y Editor PDF operan a pantalla completa con objetivos táctiles accesibles (`≥ 48 dp`).
   - **Tablet / Horizontal (`≥ 600 dp`):** `NavigationRail` lateral transparente, ancho máximo equilibrado (`1120 dp`) y cuadrículas adaptativas.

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

# 4. Validación Android (Detekt + pruebas unitarias + Lint + Release R8):
cd ../..
./gradlew verifyAll
./gradlew :app:assembleRelease
```

### ABIs nativas publicadas y red opcional

- **ABIs en el APK oficial:** `arm64-v8a` y `armeabi-v7a` (alineación ELF de 16 KB para Android 15+). Los equipos `x86_64` funcionan mediante el respaldo puro en Kotlin o pueden compilar `libnextscan_core.so` con `./scripts/build_rust_android.sh --include-x86_64`.
- **Permiso `INTERNET`:** NextScan nunca sube tus documentos. La red solo se usa si pulsas **Descargar fuente** (Google Fonts por HTTPS + verificación SFNT en `SecureGoogleFontGateway`); también puedes importar un archivo `.TTF` / `.OTF` sin conexión. Consulta [`PRIVACY.md`](PRIVACY.md).

---

## Alcance actual y limitaciones conocidas

Para mantener expectativas claras, estas capacidades **no** forman parte del alcance actual:
- Edición en línea de PDFs complejos de terceros con fuentes subconjuntadas o tablas/columnas anidadas.
- Rellenado interactivo campo por campo de formularios `AcroForm` / `XFA` (se abren en Modo Lectura Segura neutralizando scripts activos).
- OCR de escritura manuscrita o reconstrucción automática de tablas complejas desde fotos muy inclinadas.
- Sincronización en la nube (excluida por diseño de privacidad).
- Traducción completa al inglés (`EN`): el selector está marcado como *en progreso* mientras se migran los textos restantes de la interfaz.

---

## Licencia y Terceros

Licenciado bajo **GNU General Public License v3.0 ([`LICENSE`](LICENSE))**. Todas las librerías de terceros (Apache-2.0 / MIT / BSD) se acreditan en [`NOTICE.md`](NOTICE.md).
