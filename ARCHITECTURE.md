# Arquitectura Técnica — NextScan (`com.nextscan.app`)

Documento vivo de arquitectura para **NextScan**, escáner de documentos, visor HD y editor PDF 100 % local en Android (**Kotlin + Jetpack Compose + Rust nativo**).

> **Regla Inmutable de Modularidad:** Todo archivo fuente `.kt` en `app/src/main/kotlin/` y todo archivo `.rs` en `rust/nextscan-core/src/` debe mantenerse estrictamente en **`≤ 400` líneas** (verificado automáticamente por `ArchitectureStandardsTest`).

---

## 1. Arquitectura Híbrida por Capas (Estándar Oficial Android + Rust)

```text
NextScan/
├── rust/nextscan-core/                  # Núcleo nativo en Rust (compila a libnextscan_core.so)
│   ├── .cargo/config.toml               # Alineación ELF 16 KB (-Wl,-z,max-page-size=16384) para Android 15+
│   ├── Cargo.toml                       # Dependencias auditadas (image, lopdf, jni, ttf-parser) — MIT/Apache-2.0
│   └── src/
│       ├── lib.rs                       # Entrada del crate y re-exportaciones
│       ├── error.rs                     # Errores tipados ScanError (cero unwrap/expect)
│       ├── geometry.rs                  # Homografía 4 puntos y recorte de perspectiva
│       ├── optics.rs                    # Filtros «Realce Pro»: de-haze, sombras, nitidez y Sauvola
│       ├── live_scan.rs                 # Detección de bordes en plano Y (4 fps) y división Modo Libro (2 páginas)
│       ├── pdf_builder.rs               # Creación de PDF multipágina y Modo Cédula A4
│       ├── pdf_compress.rs              # Compresión de PDFs existentes (< 2 MB) y recompresión de streams JPEG
│       ├── pdf_editor.rs                # Edición estructural real (unir, reordenar, rotar, dividir, limpiar)
│       ├── pdf_stamp.rs                 # Estampado vectorial de firma PNG transparente (SMask) y sello de fecha
│       ├── pdf_annotate.rs              # Anotaciones vectoriales: texto + corrector, multi-resaltador atómico, marca de agua y numeración
│       ├── pdf_text.rs                  # Extracción posicional (X, Y) de texto digital embebido sin partir palabras y página A4 en blanco
│       ├── pdf_font_meta.rs             # Clasificación de /BaseFont, /FontDescriptor y anchos reales (/FirstChar + /Widths)
│       ├── pdf_layout.rs                # Mapa tipográfico y geométrico exacto por glifo para edición directa Tap-to-Edit
│       ├── pdf_truetype.rs              # Validación SFNT, WinAnsi español completo, incrustación TrueType (/FontFile2) y ajuste multilínea
│       ├── pdf_direct_edit.rs           # Corrector elástico con tono real del papel, texto multilínea y estampado libre de imágenes
│       ├── jni_direct_edit.rs           # Frontera JNI segura para SFNT, layout de página, caja tipográfica e imágenes superpuestas
│       ├── jni_annotate.rs              # Frontera JNI segura para anotaciones, multi-resaltado, texto/página en blanco, compresión PDF y visión
│       └── jni_bridge.rs                # Frontera JNI segura (panic=unwind, catch_unwind, JSON escapado)
├── version.properties                   # Fuente única aislada de versión SemVer 2.0.0 (v1.12.0 / versionCode = 17)
├── app/
│   ├── build.gradle.kts                 # AGP 9.1.1, Kotlin 2.3.20, Compose BOM 2026.12.00, Haze 1.7.3, minSdk 26, targetSdk 37 (lee version.properties)
│   ├── proguard-rules.pro               # Reglas R8 protegiendo JNI de NextScanNativeBridge, Tesseract4Android/Leptonica y modelos de dominio
│   ├── src/main/assets/                 # CHANGELOG.md sincronizado (Keep a Changelog) + tessdata/spa.traineddata (OCR español offline)
│   └── src/main/kotlin/com/nextscan/app/
│       ├── NextScanApplication.kt       # AppContainer único (ProcessingScheduler, ResilientScanEngine, OfflineOcrEngine, Vault, ThumbnailLoader) y onTrimMemory
│       ├── MainActivity.kt              # FragmentActivity Edge-to-Edge, FLAG_SECURE, evaluación GlassCapabilityDetector en onCreate/onResume, rebloqueo en onStop, cola FIFO de intents (máx. 8) y BiometricLockGate
│       ├── NextScanRootScreen.kt        # Raíz Compose Content-First + NextScanRootHelpers.kt (selectores SAF/PhotoPicker, Biblioteca, Editor y Escáner)
│       ├── IncomingIntentParser.kt      # Extracción y validación estricta de URIs en ACTION_VIEW / ACTION_SEND / ACTION_SEND_MULTIPLE
│       ├── core/                        # DocumentSecurityValidator, MemoryGuard, ProcessingScheduler, ExifNormalizer, BiometricLockHelper, CameraHardwareProfile, DocumentTimeFormatter, GlassTier, GlassCapabilityDetector y VisualEffectsPreferences
│       ├── domain/                      # Modelos @Immutable (ScanModels: carpetas, ordenación, filtros, compresión, visor, firma y anotaciones)
│       └── data/
│           ├── export/                  # PdfUniversalConverter y OoxmlPackageWriters (.DOCX, .PPTX 16:9, PNG 300 DPI ZIP y .MD 100 % locales)
│           ├── fonts/                   # SfntFontValidator, PdfFontCatalogManager (4 familias + LruCache Typeface) y SecureGoogleFontGateway (reintentos + 100 % español)
│           ├── nativebridge/            # NativeScanEngine, NextScanNativeBridge, PageLayoutJsonParser, AndroidLocalFallbackEngine y ResilientScanEngine
│           ├── ocr/                     # OfflineOcrEngine (sesión caliente 30 s + liberación onStop), DocumentSmartDiagnosis, PageLayoutAnalyzer y VaultOcrIndexer
│           ├── pdf/                     # LocalMultiPagePdfCompiler (streaming), PdfViewerSession, PdfThumbnailLoader y PdfExportAndPrintHelper (JPG y PNG 300 DPI)
│           └── storage/                 # DocumentVaultRepository, EditorWorkingDraftManager (borrador vivo + Undo binario + recuperación), VaultMetadataStore, VaultOcrIndexStore, VaultTrashManager, VaultBackupManager y PublicDownloadsExporter
│       └── ui/
│           ├── theme/                   # NextScanTheme, NextScanGlassTokens (paleta Mica calibrada WCAG AA) y NextScanGlass (Modifier.nextScanGlass + LocalGlassTier + LocalBackdropHazeState)
│           ├── components/              # VaultManagementSheets (Bóveda y Respaldo, Papelera 30 días, OcrMatchSnippetBadge), VisualEffectsDialog (selector Skin), PageBoundsMath, PrecisionPlacementHandle, AppendPagesDialog, ChangelogHistoryDialog, SignatureInkProcessor, SignaturePadDialog, SignaturePlacementStep, PdfAnnotateDialogs, PdfHighlightDialog, EditorToolsBottomSheet, DocumentLibraryComponents, DocumentLibraryDialogs, EditorFloatingBar, PdfEditorComponents, PdfViewerOverlays, OcrResultDialog, QuadStabilityTracker, LiveQuadOverlay, ScannerBatchSheet, ScannerOverlayControls, CropQuadOverlay, ScannedPagePreviewDialog, PdfRangeDialog, BiometricLockGate, ScannerCameraComponents
│           ├── screens/                 # DocumentsLibraryScreen, ScannerScreen, PdfEditorScreen, PdfViewerDialog (HorizontalPager + inmersión)
│           └── viewmodel/               # NextScanViewModel, NextScanUiState (Undo/Redo 20 pasos + papelera + índice OCR), VaultLibraryOperations, PdfEditorMutationResolver, ScanBatchOperations, PdfDocumentOperations
├── config/detekt/detekt.yml             # Análisis estático Detekt 2.0
├── README.md / ARCHITECTURE.md / MEMORY.md / CHANGELOG.md / NOTICE.md / LICENSE
```

---

## 2. Concurrencia Controlada, Resiliencia y Seguridad

1. **Planificación de CPU y E/S sin saturación (`ProcessingScheduler` + `MemoryGuard`):**
   - Limita el paralelismo real en `Dispatchers.Default.limitedParallelism(maxConcurrentCpuTasks)` y `Dispatchers.IO.limitedParallelism(maxConcurrentIoTasks)` respaldados por `Semaphore`.
   - En dispositivos de baja RAM (`isLowRamDevice = true`), restringe a `1` tarea pesada de CPU y `2` de E/S con respiros cooperativos (`yield` + `delay`), recorta la resolución cuando `isHeapPressureHigh()` supera `78 %` y bloquea lecturas completas de PDFs `> 40 MB` (`MAX_SAFE_LOW_RAM_PDF_BYTES`) tanto al abrir como al contar páginas en la biblioteca para evitar cierres OOM.
   - Respeta `currentCoroutineContext().ensureActive()` para cancelar trabajo de miniaturas, OCR o exportación en cuanto una pantalla sale de composición.
2. **Motor Híbrido, Visión en Vivo y Compresión PDF (`ResilientScanEngine` + `LocalMultiPagePdfCompiler`):**
   - Delega automáticamente al motor nativo Rust (`NextScanNativeBridge`) cuando `libnextscan_core.so` está presente y conmuta de forma determinista a `AndroidLocalFallbackEngine` para óptica, recorte, visión en vivo, división Modo Libro, compresión de PDFs existentes y compilación multipágina PDF si el `.so` no fue empaquetado.
   - `ExifNormalizer` corrige fotos rotadas (90°/180°/270°/espejo) en galería y cámara con coste cero cuando la orientación ya es `NORMAL`, mientras `live_scan.rs` + `QuadStabilityTracker` analizan el plano Y a `4 fps` reutilizando búferes, rotando coordenadas según `rotationDegrees` de CameraX y disparando autocaptura tras `3` fotogramas estables.
   - `pdf_compress.rs` utiliza exclusivamente la API real de `lopdf 0.34` (`as_name()`), acota dimensiones y tamaño en RAM (`6000 px` / `36 MB`) y evita descomprimir flujos Flate sin límite (protección contra bombas de descompresión).
3. **Cero fallas silenciosas, OCR offline y privacidad biométrica:**
   - Toda operación en Rust devuelve `Result<T, ScanError>` (`panic = "unwind"` + `catch_unwind`), `PdfViewerSession`, `PdfThumbnailLoader` y `PdfExportAndPrintHelper` distinguen `SecurityException` en PDFs protegidos por contraseña (`ENCRYPTED_PDF_MESSAGE`), y `OfflineOcrEngine` valida explícitamente la presencia de `spa.traineddata` sin descargar datos de red.
   - `BiometricLockHelper` + `BiometricLockGate` + `MainActivity` ofrecen bloqueo local opcional (`BIOMETRIC_STRONG | DEVICE_CREDENTIAL` en API 30+, compatibilidad `BIOMETRIC_WEAK | DEVICE_CREDENTIAL` en API 26–29), activan `FLAG_SECURE`, rebloquean al pasar a segundo plano (`onStop`), exigen confirmación al desactivar el candado y ponen en cola los intents entrantes hasta completar el desbloqueo.
4. **Escudo estricto de E/S, integridad post-escritura y colas sin pérdida (`DocumentSecurityValidator`):**
   - Toda entrada externa (`ACTION_VIEW`, `ACTION_SEND`, `ACTION_SEND_MULTIPLE`, `OpenMultipleDocuments`, `PickMultipleVisualMedia`) pasa por `DocumentSecurityValidator` antes de procesarse: valida esquemas y autoridades de URI (bloquea `http`/`https`/`javascript`/`file` externo y autoreflexión del propio `FileProvider`), aplica topes por lote (`12` PDFs / `50` fotos), escanea diccionarios PDF en `O(n)` sin ReDoS (omitiendo `stream..endstream` y decodificando escapes `#XX`) bloqueando `/Encrypt`, `/JavaScript`, `/JS`, `/Launch`, `/SubmitForm`, `/ImportData`, `/GoToR`, `/GoToE`, `/RichMedia`, `/XFA` y `/OpenAction`+`/URI`, y valida firma mágica y dimensiones de imágenes (`≤ 12 000 px`, `≤ 64 MP`) sin asignar píxeles.
   - Escrituras atómicas (`.tmp` → `rename`) con verificación post-escritura (`validateOutputPdfFile`: tamaño exacto, cabecera `%PDF-` y cierre `%%EOF`), verificación de bytes exactos al exportar por SAF (`exportPdfToSafUri`), cola FIFO serializada (`MAX_QUEUED_TASKS = 8`) en `NextScanViewModel` y `MainActivity`, metadatos locales sanitizados en `.vault_meta.json` e índice OCR atómico `.vault_ocr_index.json`, papelera confinada de 30 días en `filesDir/trash/`, respaldo `.zip` bidireccional con manifiesto opcional y blindaje *Zip Slip* / *Zip Bomb* / deduplicación SHA-256, limpieza de `IS_PENDING` en `MediaStore` y traducción de fallos técnicos a español cotidiano (`toFriendlyMessage`).
5. **Precisión visual, skin adaptativo Mica/Cristal, historial Undo/Redo y accesibilidad:**
   - `PageBoundsMath.computeFittedContentRect` unifica la proyección `1:1` para recorte, firma, texto y resaltador; `NextScanUiState` mantiene una pila *Deshacer / Rehacer* acotada a `20` pasos; todos los botones interactivos cumplen objetivos táctiles `≥ 48 dp`.
   - `GlassCapabilityDetector` + `NextScanGlass` (`Haze 1.7.3`) aplican desenfoque GPU real en cápsulas del Visor HD, cabecera/barra flotante del Editor PDF y tarjetas/buscador sobre fondo Mica en Documentos, degradando a `LITE` en `ModalBottomSheet`/Escáner/Android 8–11/RAM baja/batería `< 15 %` y a `FLAT` en ahorro de batería o animaciones reducidas; hojas PDF, miniaturas, recorte, firma y lupa permanecen siempre 100 % planos.

---

## 3. Estrategia de Pruebas Reales

- **Rust (`cargo test`):** pruebas reales sobre imágenes con velo/sombras/perspectiva, detección de bordes en plano Y (`detect_live_quad_luma`), división Modo Libro (`split_book_spread_jpeg`), compresión de PDFs existentes (`compress_existing_pdf_bytes`), archivos corruptos, edición estructural PDF, anotaciones vectoriales y estampado de firma PNG transparente.
- **Android (`testDebugUnitTest` con JUnit + Robolectric + Compose UI Test):**
  - `NextScanEndToEndFlowTest`: flujos completos (escaneo, recorte, compresión ligera, exportación multipágina, editor en 2 columnas, visor `HorizontalPager`, firma, anotaciones y errores visibles).
  - `NextScanBackendResilienceTest`: verificación real del límite de concurrencia de `ProcessingScheduler`, compilación multipágina hacia almacenamiento local, caché de conteo de páginas, bloqueo de *path traversal* y proyección `computeFittedContentRect`.
  - `NextScanSuiteV16Test`: verificación real de normalización EXIF `90°`, carpetas + renombrado atómico + respaldo ZIP + guardia de archivo gigante `> 40 MB`, historial Deshacer/Rehacer (`20` pasos) + Modo Libro + compresión + OCR sin modelo, detección en vivo Y-plane + estabilidad `3` frames + preferencias biométricas y UI Compose de biblioteca/editor v1.6.
  - `NextScanForensicRemediationTest`: pruebas de regresión forense cubriendo rotación de cuadrilátero (`0°/90°/180°/270°`), máscaras biométricas por API, sanitización y creación de carpetas personalizadas, guardia anti-OOM al listar PDFs gigantes corruptos, permisos del chooser, herencia de carpetas y sincronización al renombrar un PDF abierto.
  - `NextScanSecurityAndIoIntegrationTest`: pruebas estrictas de seguridad defensiva e integración E2E (PDFs maliciosos/ofuscados `#XX`/cifrados/truncados/falsos sin falsos positivos en streams binarios, validación de imágenes reales vs falsas, bloqueo de URIs peligrosas y autoreflexión, colas serializadas concurrentes sin pérdidas, rechazo E2E en importación y visor, integridad bit a bit en bóveda/SAF/ZIP/compartir y traductor de errores sin jerga técnica).
  - `NextScanPrecisionAndChangelogV18Test`: verificación real de firma Bézier HD + extracción desde foto, imagen 4K sin pérdida, barra inferior del Visor HD en `360 dp`, resaltador multi-trazo de 1 renglón y visor local de `CHANGELOG.md`.
  - `GlassSkinStandardsTest`: verificación de la matriz completa de decisiones de `GlassCapabilityDetector`, contraste matemático WCAG 2.1 AA (`≥ 4.5:1`) en el peor escenario para ambos temas y niveles, persistencia con recuperación ante valores corruptos y objetivos táctiles `≥ 48 dp` del selector «Apariencia / Efectos visuales».
  - `NextScanVaultV110Test`: verificación integral de índice OCR atómico y búsqueda sin tildes con salto a página exacta, papelera de 30 días con restauración de carpeta/OCR y purga por expiración, ciclo completo exportar → restaurar ZIP con deduplicación SHA-256 y bloqueo *Zip Slip*, y flujo UI Compose en `360 dp`.
  - `NextScanDirectStudioAndFontsV111Test`: validación SFNT de las 4 familias métricas de fábrica, defensa de ida y vuelta en `SecureGoogleFontGateway` (hosts no permitidos, CSS infiltrado y binarios corruptos), muestreo real de papel crema, HOCR y flujo UI Compose *Tap-to-Edit* + corrector puro sin texto.
  - `NextScanProStudioAndConverterV112Test`: verificación real de reintentos exponenciales y traducción 100 % en español ante bloqueos DNS/Wi-Fi, sesión de borrador vivo sin copias duplicadas con Deshacer binario y recuperación ante fallos, conversión local a `.docx`/`.pptx`/`.png 300 DPI`/`.md` y estudio Material 3 en `360 dp`.
  - `ArchitectureStandardsTest`: guardia automática del límite `≤ 400` líneas por `.kt`/`.rs`, cero `.unwrap()`/`.expect()` en Rust, versionado aislado `version.properties` sincronizado con `Cargo.toml` y `CHANGELOG.md`, `network_security_config.xml` sin HTTP plano y prohibición de conexiones de red fuera de `SecureGoogleFontGateway.kt`.
