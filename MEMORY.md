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
