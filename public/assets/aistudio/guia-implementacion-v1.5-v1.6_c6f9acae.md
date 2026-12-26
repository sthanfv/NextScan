# Guía Paso a Paso — Evolución Completa de NextScan (`v1.5.0` y `v1.6.0`)

Hoja de ruta técnica ejecutable para llevar **NextScan (`com.nextscan.app`)** al nivel de las mejores suites documentales de Play Store y F-Droid, manteniendo **100 % privacidad offline, licencia `GPL-3.0`, límite `≤ 400` líneas por `.kt`/`.rs`, cero `.unwrap()`/`.expect()` en Rust y cero procesos en segundo plano**.

---

## FASE 1 — Blindaje de Estándares y Cero Fallas (`v1.5.0` / `versionCode = 6`)

### Paso 1.1: Alineación de páginas nativas a 16 KB (obligatorio Google Play Android 15+)
1. Crea o actualiza `rust/nextscan-core/.cargo/config.toml`:
   ```toml
   [target.aarch64-linux-android]
   rustflags = ["-C", "link-arg=-Wl,-z,max-page-size=16384"]

   [target.x86_64-linux-android]
   rustflags = ["-C", "link-arg=-Wl,-z,max-page-size=16384"]
   ```
2. Al compilar con `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release`, verifica que los segmentos `LOAD` del `.so` ARM64 queden alineados a `0x4000` (`16384`).

### Paso 1.2: Corrección automática de rotación EXIF (evita fotos acostadas)
1. Añade `androidx.exifinterface:exifinterface:1.4.0` en `app/build.gradle.kts` (Apache-2.0; agrégala a `NOTICE.md`).
2. Crea **`app/src/main/kotlin/com/nextscan/app/core/ExifNormalizer.kt`** (`~85` líneas):
   - Lee `ExifInterface(ByteArrayInputStream(rawBytes))` → `TAG_ORIENTATION`.
   - Si es `ORIENTATION_NORMAL` o `ORIENTATION_UNDEFINED`, devuelve `rawBytes` sin re-codificar (cero costo).
   - Si es `90°`, `180°` o `270°`, decodifica con `BitmapFactory` acotado (`inSampleSize` seguro), aplica `Matrix().postRotate(...)` y re-codifica a JPEG calidad `92`.
3. Invoca `ExifNormalizer.normalizeIfNeeded(rawBytes)` al inicio de `ScanBatchOperations.processIncomingImage(...)` antes de enviarlo al motor Rust.

### Paso 1.3: Manejo explícito de PDFs cifrados y archivos gigantes (`> 40 MB`)
1. En `PdfViewerSession.kt` y `PdfThumbnailLoader.kt`: captura `SecurityException` explícitamente al abrir `PdfRenderer(pfd)` y devuelve el error tipado en español:
   - `"Este PDF está protegido con contraseña. Desbloquéalo antes de abrirlo."`
2. En `DocumentVaultRepository.kt`: si `file.length() > 40L * 1024 * 1024` y `MemoryGuard` detecta RAM ajustada, advierte con mensaje claro antes de cargar todo el archivo a memoria en operaciones estructurales.

---

## FASE 2 — Herramientas Pro de Suite PDF y Biblioteca (`v1.5.0`)

### Paso 2.1: Comprimir PDF existente (`< 2 MB`) en Rust (`pdf_compress.rs`)
1. Crea **`rust/nextscan-core/src/pdf_compress.rs`** (`~180` líneas, cero `.unwrap()`):
   - Función `pub fn compress_existing_pdf(pdf_bytes: &[u8], max_image_side: u32, jpeg_quality: u8) -> ScanResult<Vec<u8>>`.
   - Carga el documento con `load_pdf_checked`, recorre todos los objetos `Stream` cuyo `/Subtype` sea `/Image`.
   - Si el stream es `DCTDecode` (JPEG) o RGB decodificable por `image`, redimensiona respetando relación de aspecto si supera `max_image_side` (ej. `1200 px`), re-comprime a JPEG con `jpeg_quality` (ej. `62–72`), actualiza `/Width`, `/Height`, `/Filter = DCTDecode`, `/ColorSpace = DeviceRGB`, `/BitsPerComponent = 8` y limpia `/DecodeParms`.
   - **Conserva intacto** el texto vectorial, fuentes y trazos; ejecuta `doc.prune_objects()` y `doc.compress()`.
   - Si el PDF resultante no reduce tamaño, devuelve el más liviano.
2. Expón `nativeCompressExistingPdf` en `jni_annotate.rs` → `NextScanNativeBridge.kt` → `PdfDocumentOperations.kt` → `PdfEditorToolAction.CompressPdf(profile)` y agrégalo al menú `⋮` del Editor PDF y de cada tarjeta en Documentos.
3. Añade prueba real en `rust/nextscan-core/tests/engine_real_tests.rs` comprobando que un PDF con imagen grande reduce su tamaño en bytes manteniendo el mismo conteo de páginas.

### Paso 2.2: Renombrar, Ordenar y Carpetas en Documentos
1. Crea **`app/src/main/kotlin/com/nextscan/app/data/storage/VaultMetadataStore.kt`** (`~130` líneas):
   - Guarda un JSON ligero en `filesDir/documents/.vault_meta.json` (escritura atómica `.tmp → rename`) mapeando `docId → folderName` (`"Personal"`, `"Trabajo"`, `"Trámites"`).
2. En `DocumentVaultRepository.kt`: añade `renameDocument(entry, newName)` (validando nombre seguro + confinamiento de ruta + `renameTo` atómico).
3. En `DocumentsLibraryScreen.kt` y `DocumentLibraryComponents.kt`:
   - Añade fila compacta de chips de carpeta (*Todos, Personal, Trabajo, Trámites*) + botón de orden (*Recientes / A–Z / Peso*).
   - Añade *Renombrar* y *Mover a carpeta* en el menú `⋮` de cada documento.

### Paso 2.3: Deshacer / Rehacer (`Undo / Redo`) en el Editor PDF
1. En `NextScanUiState.kt`: añade `editorUndoStack: List<List<EditablePdfPage>> = emptyList()` y `editorRedoStack: List<List<EditablePdfPage>> = emptyList()` (máximo `20` pasos; ocupa `< 50 KB` en RAM).
2. Antes de cada mutación en `moveEditorPage`, `rotateEditorPage`, `removeEditorPage` y `duplicateEditorPage`, empuja el estado actual a `editorUndoStack` y limpia `editorRedoStack`.
3. Añade `undoEditorChange()` y `redoEditorChange()` en `NextScanViewModel.kt` y dos botones discretos (`Undo` / `Redo`) en `EditorMinimalHeader` (visibles solo cuando hay historial).

### Paso 2.4: Bloqueo biométrico opcional y respaldo ZIP local
1. **Biometría:** añade `androidx.biometric:biometric:1.1.0` (Apache-2.0) y crea **`app/src/main/kotlin/com/nextscan/app/core/BiometricLockHelper.kt`** (`~95` líneas).
   - Preferencia booleana local en `SharedPreferences` (`"lock_enabled"`, desactivada por defecto).
   - Al activar el candado (icono discreto en cabecera de Documentos), solicita `BiometricPrompt` (`BIOMETRIC_WEAK or DEVICE_CREDENTIAL`) al abrir la app.
2. **Respaldo ZIP local:** crea `exportVaultToZipUri(destUri)` en `DocumentVaultRepository.kt` usando `java.util.zip.ZipOutputStream` nativo de Java (cero librerías) + `ActivityResultContracts.CreateDocument("application/zip")` para exportar todos los PDFs en 1 archivo portátil.

---

## FASE 3 — Visión en Vivo, OCR Offline y Modo Libro (`v1.6.0` / `versionCode = 7`)

### Paso 3.1: Detección de bordes en vivo sobre la cámara + Auto-captura
1. En Rust (`rust/nextscan-core/src/geometry.rs`): añade `detect_live_quad_luma(luma: &[u8], w: u32, h: u32) -> Option<DocumentQuad>` trabajando sobre el plano `Y` (luma) de `ImageProxy` submuestreado a `160×120` (`< 2 ms` por cuadro en Rust).
2. En `ScannerCameraComponents.kt`: añade `ImageAnalysis` a `CameraX` (`STRATEGY_KEEP_ONLY_LATEST`), analizando como máximo 4 cuadros por segundo (`250 ms` de intervalo) y cerrando `imageProxy.close()` siempre en `finally`.
3. Dibuja el cuadrilátero detectado con `Canvas` animado (resorte suave) encima del visor; si los 4 vértices se mantienen estables (`Δ < 0.025`) durante 3 análisis seguidos y el modo *Auto* está activo, dispara la captura automáticamente.

### Paso 3.2: OCR 100 % Offline (compatible F-Droid)
1. Integra **`cz.adaptech.tesseract4android:tesseract4android:4.8.0`** (Apache-2.0, sin Google Play Services) + modelo `spa.traineddata` (`tessdata_fast`, ~1.9 MB en `assets/tessdata/`).
2. Crea **`app/src/main/kotlin/com/nextscan/app/data/ocr/OfflineOcrEngine.kt`** (`~120` líneas):
   - Copia `spa.traineddata` a `filesDir/tessdata/` una sola vez en `Dispatchers.IO`.
   - Inicializa `TessBaseAPI`, ejecuta OCR sobre la página renderizada (`ARGB_8888`, `1400 px`) y **siempre llama `tess.recycle()` en `finally`** (cero fugas de memoria nativa).
3. Añade botón **«Extraer texto (OCR)»** en el Visor HD y en el Editor PDF, mostrando un diálogo limpio con `SelectionContainer` + botón «Copiar texto» y «Compartir texto».

### Paso 3.3: Modo Libro (doble página automática)
1. En `rust/nextscan-core/src/geometry.rs`: añade `split_book_spread_jpeg(jpeg_bytes: &[u8]) -> ScanResult<(Vec<u8>, Vec<u8>)>` que divide una foto horizontal de libro abierto exactamente por el centro en página izquierda y página derecha listas para el lote del escáner.
2. En `ScannerScreen.kt`: añade un chip discreto *Libro (2 págs)* en la barra superior de cámara; al capturar en ese modo, inserta ambas páginas automáticamente en orden.

---

## Checklist Obligatorio antes de cada Release

1. **Límite arquitectónico `≤ 400` líneas** en todos los `.kt` y `.rs`, y **cero `.unwrap()`/`.expect()`** en producción Rust.
2. **Validación Rust (en `C:\workspace\NextScan\rust\nextscan-core`):**
   ```powershell
   cargo clippy --all-targets -- -D warnings && cargo test
   cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release
   ```
3. **Validación Android (en `C:\workspace\NextScan`):**
   ```powershell
   .\gradlew.bat verifyAll --console=plain
   .\gradlew.bat :app:assembleRelease --console=plain
   # Opcional para Google Play:
   .\gradlew.bat :app:bundleRelease --console=plain
   ```
4. **Licencias y documentación 100 % en español:** actualizar `NOTICE.md` (por `exifinterface`, `biometric` y `tesseract4android`), `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md` y `MEMORY.md`.
5. **Commits y publicación:** prefijos estrictamente en español (`característica:`, `corrección:`, `seguridad:`, `documentación:`) y publicación del tag/release en GitHub con el APK firmado + SHA-256.
