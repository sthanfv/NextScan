# Memoria Persistente del Proyecto — NextScan (`com.nextscan.app`)

Registro técnico vivo de decisiones, cambios y validaciones de **NextScan** (`C:\workspace\NextScan`).

---

## Registro de Cierre — Lanzamiento Inicial `v1.0.0` (`Compilación 1`)

### Qué cambió
1. **Entorno nativo Rust + Android NDK configurado en el equipo:**
   - Instalado Rust `1.101.0` (`x86_64-pc-windows-gnu` + targets `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`), `clippy`, `cargo-ndk v4.1.2` y Android NDK r27 LTS (`27.2.12479018`).
2. **Motor nativo Rust (`rust/nextscan-core`, 100 % `≤ 400` líneas por `.rs`, cero `.unwrap()`/`.expect()`):**
   - `error.rs`: errores tipados en español (`ScanError`).
   - `geometry.rs`: homografía proyectiva 4 esquinas con pivoteo parcial, interpolación bilineal, límites anti-OOM (`6000 px` entrada, `10 MP` salida) y sugerencia automática de cuadrilátero.
   - `optics.rs`: diagnóstico óptico real (brillo, contraste efectivo, varianza del Laplaciano para detectar poca luz/lente empañada) y 5 filtros («Modo Lente Difícil» con *de-haze* + normalización de iluminación local en `O(1)` por imagen integral + `Unsharp Mask` acotado, «Texto B/N» `Bradley/Sauvola`, «Color limpio», «Grises» y «Original»).
   - `pdf_builder.rs`: creación de PDFs A4 multipágina y «Modo Cédula» (frente y reverso centrados en 1 sola hoja A4).
   - `pdf_editor.rs`: editor estructural real con `lopdf` sin rasterizar páginas vectoriales (inspección, unión de hasta 12 PDFs, reordenamiento/eliminación/rotación `0/90/180/270°`, extracción de rango y limpieza de metadatos `/Info` y XMP).
   - `jni_bridge.rs`: frontera JNI protegida con `catch_unwind` y propagación explícita de errores en español.
   - Compilados `libnextscan_core.so` en Release optimizado (`arm64-v8a`: `1.33 MB`, `armeabi-v7a`: `846 KB`).
3. **Aplicación Android nativa en Kotlin + Jetpack Compose (`app/src/main/kotlin/com/nextscan/app/`, 100 % `≤ 400` líneas por `.kt`):**
   - `NextScanNativeBridge.kt`, `MemoryGuard.kt`, `DocumentVaultRepository.kt` (escrituras atómicas `.tmp → rename`, SAF y `FileProvider`), `PdfViewerSession.kt` (`PdfRenderer` con caché LRU 3 páginas y cierre determinista).
   - `NextScanTheme.kt` (Material 3 Dynamic Color + acentos sutiles de cristal adaptables al hardware).
   - `DocumentsLibraryScreen.kt`, `ScannerScreen.kt` (CameraX con linterna, respaldo a cámara frontal/galería y liberación en `ON_STOP`), `PdfEditorScreen.kt`, `PdfViewerDialog.kt` (`1×–5×`, Normal/Nocturno/Sepia), `NextScanViewModel.kt` + `PdfDocumentOperations.kt` + `ScanBatchOperations.kt`.
4. **Pruebas reales (cero pruebas cosméticas de strings en código):**
   - `rust/nextscan-core/tests/engine_real_tests.rs`: 5 pruebas de integración reales sobre imágenes con velo/sombras/perspectiva y PDFs reales.
   - `NextScanEndToEndFlowTest.kt`: 3 pruebas E2E reales (Robolectric + Compose UI Test + disco real) cubriendo escaneo, exportación, edición, unión, Modo Cédula y reporte visible de errores.
   - `ArchitectureStandardsTest.kt`: guardia única de `≤ 400` líneas por `.kt`/`.rs` y cero `.unwrap()`/`.expect()` en Rust.

### Decisiones técnicas tomadas
- **Rust + Kotlin/Compose:** Rust provee el rendimiento y la seguridad de memoria en óptica/PDF mientras Kotlin/Compose cumple la normativa oficial de Android (CameraX, PdfRenderer, SAF, Material 3).
- **100 % offline sin permiso `INTERNET` y licencia `GPL-3.0` (`dependenciesInfo` desactivado):** Listo para GitHub Releases y compatible con F-Droid.

### Estado actual del sistema
- **Versión:** `1.0.0` (`versionCode = 1`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `5/5` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll`: ✅ `BUILD SUCCESSFUL in 3m 15s` (`0` incidencias Detekt, `0` warnings Kotlin main, pruebas E2E/Compose + `≤ 400` líneas + `lintDebug` limpios).
- `.\gradlew.bat :app:assembleRelease`: ✅ `BUILD SUCCESSFUL in 7m 42s` (R8 Full Mode + `lintVitalRelease` limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.0.0-R8-instalable.apk`: `4,367,708` bytes (`4.17 MB`) | SHA-256 `A2E69BFF56ED3DF07E2EA8AAC5EFB7C98774CA00CED12F1303CACEAFD194CF3B`.

---

## Registro de Cierre — Evolución `v1.1.0` (`Compilación 2`)

### Qué cambió y por qué
1. **Estabilidad de CameraX y ciclo de vida:**
   - `ScannerCameraComponents.kt`: `CameraPreviewSurface` guarda `boundProvider` y ejecuta `DisposableEffect(Unit) { onDispose { runCatching { boundProvider?.unbindAll() } } }` para eliminar `BufferQueue has been abandoned` al cambiar de pestaña; la lectura del archivo capturado se ejecuta fuera del hilo principal.
   - `PdfViewerDialog.kt`: cierre determinista de `PdfViewerSession` dentro de `LaunchedEffect` + `try/finally` con `NonCancellable`, además de soporte de arrastre (`pan`) al hacer zoom `1×–5×` y apertura directa en `initialPageIndex` con vista previa de rotación.
   - `NextScanApplication.kt`: limpieza automática de caché de miniaturas en `onTrimMemory`.
2. **Miniaturas reales, toque directo y animaciones físicas:**
   - `PdfThumbnailLoader.kt`: renderizado ligero de miniaturas PDF a `220 px` en `Bitmap.Config.RGB_565` sobre `Dispatchers.IO` con `LruCache(24)` y carga muestreada de imágenes del escáner (`inSampleSize`).
   - `DocumentsLibraryScreen.kt`, `PdfEditorScreen.kt` y `ScannerScreen.kt`: tarjetas clicables completas para abrir el visor HD o la vista previa ampliada, giro visual en tiempo real (`graphicsLayer { rotationZ }`) en el editor, `Modifier.animateItem()` en listas/cuadrículas, `AnimatedContent` en pestañas y `animateDpAsState` en tarjetas seleccionadas.
3. **Vocabulario limpio orientado al usuario:**
   - `ScanModels.kt` y `optics.rs`: renombradas las etiquetas visibles a **«Realce Pro»** (*Elimina sombras, mejora contraste y nitidez*), *Blanco y negro*, *Color*, *Grises* y *Original*, manteniendo intacto el algoritmo óptico en Rust.
4. **Diseño responsivo real (`< 600 dp` vs `≥ 600 dp`):**
   - `MainActivity.kt` + `NextScanTheme.kt`: `BoxWithConstraints` cambia entre barra inferior flotante translúcida (`alpha = 0.90f`, `border = 0.8.dp`) en móvil y `NavigationRail` lateral + `widthIn(max = 1120.dp)` en tablet/horizontal, con `LazyVerticalGrid(GridCells.Adaptive(300.dp))` en Documentos/Editor y vista dividida cámara (`weight(1.2f)`) + controles (`weight(1f)`) en Escáner, además de `BackHandler` para volver a Documentos.
5. **Herramientas completas de Escáner y Editor PDF:**
   - `PdfRangeDialog.kt`: extracción de rangos de páginas vía `splitPdfRange`.
   - `CropQuadOverlay.kt` + `ScannedPagePreviewDialog.kt`: recorte táctil interactivo de 4 esquinas con lupa circular y cambio rápido de filtro en cada página escaneada.
   - Inserción de páginas en un PDF existente desde otro PDF (SAF) o desde el lote actual del escáner (`mergePdfs`).
   - `SignaturePadDialog.kt` + `rust/nextscan-core/src/pdf_stamp.rs`: lienzo de firma manuscrita guardado en PNG transparente en `filesDir/signatures/` y estampado vectorial en Rust (`XObject` + `SMask` + texto Helvetica para fecha opcional, con nombre de recurso único por firma para soportar varias firmas por página).
   - Perfiles de compresión PDF (`PdfExportProfile`: *Alta*, *Equilibrada*, *Ligera < 2 MB*).
6. **Endurecimiento de seguridad y arquitectura:**
   - `DocumentVaultRepository.kt`: confinamiento canónico de rutas al directorio de documentos, conteo ligero de páginas con `PdfRenderer` (anti-OOM) y almacenamiento privado atómico de firmas.
   - `MainActivity.kt`: migración de galería a `ActivityResultContracts.PickVisualMedia` (cero permisos amplios de almacenamiento).
   - `rust/nextscan-core/`: `panic = "unwind"` en `Cargo.toml` para que `catch_unwind` en JNI proteja al proceso, escape JSON completo y validación de longitudes en `jni_bridge.rs`, topes defensivos en `pdf_editor.rs` (`90 MB` merge / `300` páginas) y prueba de integración real de estampado de firma en `engine_real_tests.rs`.

### Archivos afectados
- **Rust:** `rust/nextscan-core/Cargo.toml`, `src/lib.rs`, `src/optics.rs`, `src/pdf_editor.rs`, `src/pdf_stamp.rs` (nuevo), `src/jni_bridge.rs`, `tests/engine_real_tests.rs`.
- **Android / Kotlin:** `app/build.gradle.kts` (`versionCode = 2`, `versionName = "1.1.0"`), `config/detekt/detekt.yml`, `NextScanApplication.kt`, `MainActivity.kt`, `domain/model/ScanModels.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/pdf/PdfThumbnailLoader.kt` (nuevo), `data/pdf/PdfViewerSession.kt`, `data/storage/DocumentVaultRepository.kt`, `ui/theme/NextScanTheme.kt`, `ui/components/CropQuadOverlay.kt` (nuevo), `ui/components/ScannedPagePreviewDialog.kt` (nuevo), `ui/components/PdfRangeDialog.kt` (nuevo), `ui/components/SignaturePadDialog.kt` (nuevo), `ui/components/ScannerCameraComponents.kt` (nuevo), `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/ScannerScreen.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/viewmodel/NextScanUiState.kt` (nuevo), `ui/viewmodel/NextScanViewModel.kt`, `ui/viewmodel/ScanBatchOperations.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanEndToEndFlowTest.kt`.
- **Documentación:** `README.md`, `CHANGELOG.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Modularización `≤ 400` líneas:** Se extrajeron `ScannerCameraComponents.kt` y `NextScanUiState.kt` y se unificó `runDocumentMutation` en `NextScanViewModel.kt` para cumplir estrictamente el límite arquitectónico de `≤ 400` líneas en todos los `.kt` y `.rs`.
- **Firma sin rasterizar:** Se implementó `pdf_stamp.rs` con `XObject` RGB + `SMask` en escala de grises y stream de contenido anexado para conservar intacto el texto y vectores del PDF original.
- **Compilación nativa Rust en entorno local:** El contenedor cloud Android no incluye `cargo`/`cargo-ndk`, por lo que las librerías `.so` (`arm64-v8a` / `armeabi-v7a`) y `cargo clippy`/`cargo test` deben compilarse en el equipo local con NDK antes de generar el APK Release final.

### Correcciones y validación final local (`v1.1.0` — `Compilación 2`)
- **Rust (`pdf_stamp.rs` + `engine_real_tests.rs`):** corregidas dos advertencias `clippy::map_clone` (`.map(Clone::clone)` → `.cloned()`) y ajustada la aserción del XObject de firma en la prueba de integración al prefijo dinámico `ImNextScanSig` (soporte multifirma).
- **Android (`SignaturePadDialog.kt`):** corregido el arrastre táctil del recuadro de firma (`detectDragGestures` ahora envía deltas incrementales `onDragSignature` al estado mutable padre en lugar de capturar `posX`/`posY` congelados por valor).
- **Binarios nativos compilados (`cargo ndk` + NDK r27 LTS):** `libnextscan_core.so` actualizado para `arm64-v8a` (`1,592,624` bytes / `1.52 MB`) y `armeabi-v7a` (`949,572` bytes / `927 KB`).

### Estado actual del sistema
- **Versión:** `1.1.0` (`versionCode = 2`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `6/6` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 4m 39s` (`:app:detekt` 0 incidencias, `:app:testDebugUnitTest` E2E/Compose + guardia `≤ 400` líneas aprobadas, `:app:lintDebug` 0 errores).
- `.\gradlew.bat :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 7m 54s` (R8 Full Mode + `lintVitalRelease` limpios).
- **Prueba en vivo (Redmi Note 10 Pro `583dcc77`):** `0` crashes/errores en `logcat`, `Dalvik Heap` `3.8 MB`, `Native Heap` `8.1 MB`, `TOTAL PSS` `25.1 MB`.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.1.0-R8-instalable.apk`: `4,760,928` bytes (`4.54 MB`) | SHA-256 `17F6CEC71E104BA75B646032B3EBE4443118D447ECBF501FA1A1DCABB6C01690`.
