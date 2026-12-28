# NextScan

![Estado](https://img.shields.io/badge/versión-v1.17.1-2563EB?style=flat-square)
![Licencia](https://img.shields.io/badge/licencia-GPL--3.0-16A34A?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--37)-3DDC84?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?style=flat-square)
![Rust](https://img.shields.io/badge/Rust-Nativo%20JNI-F97316?style=flat-square)
![Privacidad](https://img.shields.io/badge/privacidad-100%25%20local-0EA5E9?style=flat-square)

**NextScan** (`com.nextscan.app`) es un **escáner de documentos, visor HD, OCR offline y editor PDF 100 % local y en español** diseñado para funcionar con fluidez incluso en **teléfonos antiguos, con poca RAM, tablets o cámaras con lentes sucias, rayadas o poca luz**.

Combina una interfaz nativa **Content-First** con **Skin Adaptativo «Mica / Cristal»** (desenfoque GPU real vía **Haze `1.7.3`** en Android 12+, degradado Mica ligero en equipos modestos y modo plano ante ahorro de batería en **Kotlin + Jetpack Compose Material 3**) y un **backend resiliente de concurrencia controlada** (`ProcessingScheduler` + `ResilientScanEngine`) respaldado por el **núcleo nativo Rust (`nextscan-core`, alineado a páginas ELF de 16 KB)**, **OCR 100 % local (`Tesseract4Android`)** y un **compilador PDF multipágina en *streaming*** (`LocalMultiPagePdfCompiler`).

---

## Principios de Ingeniería y Privacidad

- **Privacidad local estricta y red confinada bajo tu permiso:** tus cédulas, facturas, contratos y firmas nunca salen del teléfono. Sin anuncios, sin rastreadores y sin Google Play Services; la conexión HTTPS cifrada solo existe en una única pasarela aislada (`SecureGoogleFontGateway`) si tú decides explícitamente descargar una fuente tipográfica verificada desde Google Fonts.
- **Concurrencia controlada sin saturar el procesador:** `ProcessingScheduler` dosifica tareas de CPU y E/S según el hardware real (`Semaphore` + `limitedParallelism`), cede tiempo entre páginas pesadas (`yield` / respiro térmico ante presión de heap), protege equipos de baja RAM ante PDFs gigantes (`> 40 MB`) y compila PDFs multipágina en *streaming*.
- **Cero consumo en segundo plano:** cada módulo arranca solo cuando lo usas, verifica su resultado y se detiene al terminar (`ON_STOP` y `DisposableEffect` desvinculan CameraX y liberan memoria al instante).
- **Cero fallas silenciosas:** el motor Rust prohíbe `.unwrap()`/`.expect()` en producción; PDFs protegidos por contraseña, imágenes rotadas por EXIF o modelos OCR ausentes se gestionan con mensajes claros y recuperables en español.
- **Escudo estricto de entradas y salidas (`DocumentSecurityValidator`):** valida firma real, integridad (`%PDF-`/`%%EOF` y conteo exacto de bytes), dimensiones seguras de fotos (`≤ 64 MP`), esquemas de URIs entrantes y bloquea PDFs maliciosos con scripts activos, acciones externas (`/JavaScript`, `/JS`, ofuscación `#XX`, `/Launch`, `/SubmitForm`, `/RichMedia`, `/XFA`, `/OpenAction`+`/URI`) o archivos truncados, informando siempre en español cotidiano qué archivo falló y por qué.
- **Accesos directos Android con colas seguras:** integración directa con otras apps y almacenamiento del equipo mediante selectores nativos multiarchivo (`OpenMultipleDocuments`, `PickMultipleVisualMedia`, `CreateDocument`, `FileProvider`, `ACTION_VIEW`/`ACTION_SEND`/`ACTION_SEND_MULTIPLE`) con colas FIFO serializadas que evitan pérdidas, bloqueos o archivos corruptos.
- **Calidad estricta:** límite inmutable **`≤ 400` líneas** por archivo `.kt` y `.rs`, versionado aislado en [`version.properties`](version.properties), análisis estático (`Detekt` + `Android Lint` + `cargo clippy`) y pruebas reales de comportamiento y seguridad (`cargo test` + JUnit/Robolectric/Compose UI).

---

## Capacidades Principales (`v1.17.1`)

1. **Redactor Profesional Multipágina (tipo Word → PDF) y Compositor Visual Multi-Capa:**
   - **Botón unificado «Crear» en la biblioteca:** ofrece *Redactar documento (tipo Word → PDF)*, *Nuevo PDF en blanco (diseño libre)*, *Escanear con cámara*, *Importar archivo PDF* e *Importar fotos de galería*.
   - **Redactor Multipágina 100 % Offline (`RichDocumentWriterDialog` + `RichDocumentPdfCompiler`):** redacta informes, cartas y escritos jurídicos de `1..N` páginas con títulos H1–H3 anti-huérfanos, párrafos con **Izquierda / Centro / Derecha / Justificado real (`Tw`)**, negrita/cursiva/subrayado, paleta corporativa de colores, inserción rápida de fecha, listas con viñetas o numeradas, **tablas vectoriales con cabeceras repetidas y ajuste automático de códigos/URLs largos**, recuadros destacados multipágina, saltos de página, bloque de firma manuscrita, franjas interactivas de encabezado/pie con `Página X de Y`, estimación de páginas, 4 plantillas en un toque, reinicio con confirmación y autoguardado atómico endurecido.
   - **Editor Visual de Hojas («Editar hoja») con Paridad Real de Alineación, Marco de Márgenes Magnéticos, Formas y Sellos:** combina cuadros de texto con **Izquierda / Centro / Derecha / Justificado (`Tw`)** con paridad garantizada en modo nativo y respaldo, diagnóstico tipográfico transparente (*Verdana* → equivalente descargable *Open Sans*) con descarga HTTPS resiliente incluso en Modo Avión + Wi-Fi, tintas corporativas, formas y casillas (`□ ○ ─ → ✓ ✗ ☑`), sellos rápidos profesionales, imágenes, firmas, guardia al cambiar de hoja, marco azul magnético de márgenes y cajón de herramientas agrupado en tarjetas Material 3.
   - **Motor híbrido con paridad vectorial 100 % en Kotlin y Rust:** todas las operaciones de creación, composición multi-capa vectorial (`pdf_shapes.rs` / `LocalPdfShapeOps.kt`), unión, reordenamiento, rotación, extracción, marca de agua, numeración y limpieza funcionan de forma nativa en Rust (`libnextscan_core.so`) y mediante respaldo vectorial puro en Kotlin sin rasterizar.
2. **Escáner Profesional con Modo Lote Fluido, Visión en Vivo y Compilación Multipágina PDF:**
   - **Modo Lote Fluido (`ScanBatchQueueCoordinator` + `ScannerLiveBatchFilmstrip`):** dispara página tras página sin bloquear el obturador gracias a una cola secuencial no bloqueante en segundo plano, con baja latencia en cámara, destello + háptica de confirmación, enfoque táctil (`FocusMeteringAction`), tira viva de miniaturas con indicador de cola y acceso directo **«PDF (N)»**.
   - **Revisión completa del lote (`ScannerBatchReviewDialog` + `ScannedPagePreviewDialog`):** reordenar, rotar `90°`, **retomar cualquier hoja en su posición exacta**, aplicar un filtro óptico a todo el lote en un toque, añadir más páginas, elegir carpeta de destino y compilar hasta `50` páginas en un solo PDF A4 (o **Modo Cédula** frente/reverso) con perfiles *Alta*, *Equilibrada* y *Ligera (< 2 MB)*.
   - **Detección de bordes en vivo y Autocaptura anti-duplicados (`live_scan.rs` + `QuadStabilityTracker`):** analiza el plano Y a `4 fps`, muestra progreso de estabilidad y exige cambio real de hoja antes de disparar la siguiente captura automática en Modo Lote.
   - **Modo Libro (2 páginas por foto)** y **recorte interactivo de 4 esquinas** con lupa circular y filtros profesionales (*Realce Pro*, *Blanco y negro*, *Color*, *Grises* y *Original*).
3. **Bóveda Inteligente, Búsqueda por Contenido OCR, Papelera 30 Días y Respaldo ZIP Bidireccional:**
   - **Búsqueda por contenido OCR 100 % offline (`VaultOcrIndexStore` + `VaultOcrIndexer`):** busca por título o por cualquier palabra dentro de tus PDFs indexados sin distinguir tildes ni mayúsculas, mostrando el fragmento hallado (`Pág. N`) y abriendo el Visor HD directamente en esa página.
   - **Papelera temporal de 30 días (`VaultTrashManager` + `TrashBottomSheet`):** protege contra borrados accidentales conservando el PDF, su carpeta y su índice OCR durante 30 días con restauración íntegra y purga automática al vencer.
   - **Respaldo local ZIP bidireccional seguro (`VaultBackupManager` + `VaultToolsBottomSheet`):** exporta y restaura toda tu bóveda vía SAF (PDFs + carpetas + índice OCR) con protección *Zip Slip* / *Zip Bomb* y deduplicación SHA-256 sin sobrescribir archivos existentes.
   - **Cabecera limpia Material 3 y Ajustes/Acerca de (`GlassCapabilityDetector` + Haze `1.7.3`):** muestra bajo «Documentos» únicamente el conteo de archivos y centraliza en **Ajustes (`⚙️`)** la apariencia adaptativa con **indicadores de impacto CPU/GPU por equipo** (*Automático, Transparencia dinámica, Translúcido ligero y Alto contraste sólido*), las tipografías con 10 sugerencias populares y el **Historial de versiones Material 3** 100 % en español por categorías (`v1.16.0`).
   - **Carpetas, ordenación, renombrado atómico y bloqueo biométrico:** organiza en carpetas locales (`.vault_meta.json`), renombra preservando carpeta e índice OCR, y protege el acceso con huella, rostro o PIN (`FLAG_SECURE` + rebloqueo automático).
4. **Visor HD, OCR Offline y Editor PDF Estructural (`lopdf` en Rust + respaldo Kotlin):**
   - **Visor PDF HD con `HorizontalPager`:** desplazamiento lateral fluido, doble toque `1× ↔ 2.5×`, pellizco/arrastre hasta `5×`, toque inmersivo, *scrubber* rápido, modos *Normal / Noche / Sepia*, cápsulas flotantes Mica/Cristal, verificación estricta de confinamiento local, protección explícita ante PDFs cifrados y acciones directas (*Editar*, *OCR*, *Compartir*, *Imprimir*, *Exportar página a JPG*).
   - **OCR 100 % sin conexión + extracción digital posicional (`OfflineOcrEngine` + `pdf_text.rs`):** incluye de fábrica el diccionario oficial `spa.traineddata` (`tessdata_fast`, Apache-2.0) para hojas escaneadas y reconstruye renglones por coordenadas `(X, Y)` en PDFs digitales sin partir palabras ni duplicar espacios.
   - **Reordenamiento táctil por arrastre y Selección Múltiple por Lote (`EditorGridDragSupport` + `EditorMultiSelectBars`):** mantén pulsada y arrastra cualquier miniatura en la cuadrícula del Editor con elevación, háptica y auto-scroll para reordenar en un único paso Deshacer/Rehacer, o activa el modo selección múltiple para **Rotar 90°**, **Duplicar**, **Extraer páginas seleccionadas (incluso no contiguas) a nuevo PDF** y **Borrar en lote** protegiendo siempre la última página.
   - **Estudio Material 3 (*Tap-to-Edit*), Borrador Vivo con Guardia de Salida y Herramientas Reorganizadas:** diagnostica al abrir la hoja la fuente dominante y su tamaño en `pt`, conserva giros/reordenamientos pendientes antes de editar contenido, organiza las herramientas en 3 grupos claros (*Diseñar y Anotar*, *Estructura de páginas* y *Optimizar, Convertir y Privacidad*), incluye barra flotante de 5 botones accesibles (`≥ 48 dp`), guardia `BackHandler` ante cambios sin guardar y guardado limpio sin duplicar archivos.
   - **Convertidor Universal 100 % Local (`PdfUniversalConverter`):** exporta cualquier PDF sin internet hacia **Word editable (`.docx`)**, **Presentación panorámica HD (`.pptx`)**, **Imágenes PNG `300 DPI` sin pérdida** (Galería o `.zip`), **JPG** y **Markdown (`.md`)**, liberando motores OCR y cachés tipográficas automáticamente al salir (`onStop` / `onTrimMemory`).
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
cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release

# 3. (Opcional OCR offline) Copiar el diccionario spa.traineddata (tessdata_fast):
# app/src/main/assets/tessdata/spa.traineddata

# 4. Validación Android (Detekt + pruebas unitarias + Lint + Release R8):
cd ../..
./gradlew verifyAll
./gradlew :app:assembleRelease
```

---

## Licencia y Terceros

Licenciado bajo **GNU General Public License v3.0 ([`LICENSE`](LICENSE))**. Todas las librerías de terceros (Apache-2.0 / MIT / BSD) se acreditan en [`NOTICE.md`](NOTICE.md).
