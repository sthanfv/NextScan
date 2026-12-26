# Arquitectura Técnica — NextScan (`com.nextscan.app`)

Documento vivo de arquitectura para **NextScan**, escáner de documentos, visor y editor PDF 100 % local en Android (**Kotlin + Jetpack Compose + Rust nativo**).

> **Regla Inmutable de Modularidad:** Todo archivo fuente `.kt` en `app/src/main/kotlin/` y todo archivo `.rs` en `rust/nextscan-core/src/` debe mantenerse estrictamente en **`≤ 400` líneas** (verificado automáticamente por prueba de arquitectura).

---

## 1. Arquitectura Híbrida por Capas (Estándar Oficial Android + Rust)

```text
C:\workspace\NextScan\
├── rust/nextscan-core/                  # Núcleo nativo en Rust (compila a libnextscan_core.so)
│   ├── Cargo.toml                       # Dependencias auditadas (image, lopdf, jni) — MIT/Apache-2.0
│   └── src/
│       ├── lib.rs                       # Entrada del crate y re-exportaciones
│       ├── error.rs                     # Errores tipados ScanError (cero unwrap/expect)
│       ├── geometry.rs                  # Homografía 4 puntos y recorte de perspectiva
│       ├── optics.rs                    # Filtros «Realce Pro»: de-haze, sombras, nitidez y Sauvola
│       ├── pdf_builder.rs               # Creación de PDF multipágina y Modo Cédula A4
│       ├── pdf_editor.rs                # Edición estructural real (unir, reordenar, rotar, dividir, limpiar)
│       ├── pdf_stamp.rs                 # Estampado vectorial de firma PNG transparente (SMask) y sello de fecha
│       ├── pdf_annotate.rs              # Anotaciones vectoriales: texto + corrector blanco, resaltador, marca de agua y numeración
│       ├── jni_annotate.rs              # Frontera JNI segura para anotaciones vectoriales
│       └── jni_bridge.rs                # Frontera JNI segura (panic=unwind, catch_unwind, JSON escapado)
├── app/
│   ├── build.gradle.kts                 # AGP 9.1.1, Kotlin 2.3.20, Compose BOM 2026.12.00, minSdk 26, targetSdk 37
│   ├── proguard-rules.pro               # Reglas R8 estrictas protegiendo firma JNI de NextScanNativeBridge
│   └── src/main/kotlin/com/nextscan/app/
│       ├── NextScanApplication.kt       # AppContainer único (incluye PdfThumbnailLoader) y limpieza en onTrimMemory
│       ├── MainActivity.kt              # Edge-to-Edge, flujo Content-First (Biblioteca + FAB Escanear + Editor/Escáner full-screen) y NavigationRail (≥ 600 dp)
│       ├── core/                        # Presupuesto RAM (MemoryGuard) y constantes defensivas
│       ├── domain/                      # Modelos @Immutable (ScanModels: filtros, perfiles de compresión, visor y firma)
│       ├── data/                        # NextScanNativeBridge, DocumentVaultRepository, PdfViewerSession, PdfThumbnailLoader y PdfExportAndPrintHelper (JPG/Imprimir)
│       └── ui/
│           ├── theme/                   # NextScanTheme (paleta neutra Content-First #0B0B0D/#F4F4F6, acento #0A84FF y cristal sutil solo en barras flotantes)
│           ├── components/              # DocumentLibraryComponents, PdfEditorComponents, PdfAnnotateDialogs, PdfViewerOverlays, ScannerBatchSheet, CropQuadOverlay, ScannedPagePreviewDialog, PdfRangeDialog, SignaturePadDialog, ScannerCameraComponents
│           ├── screens/                 # DocumentsLibraryScreen, ScannerScreen, PdfEditorScreen, PdfViewerDialog (HorizontalPager + inmersión)
│           └── viewmodel/               # NextScanViewModel, NextScanUiState, ScanBatchOperations, PdfDocumentOperations
├── config/detekt/detekt.yml             # Análisis estático Detekt 2.0
├── README.md / ARCHITECTURE.md / MEMORY.md / CHANGELOG.md / NOTICE.md / LICENSE
```

---

## 2. Principios de Seguridad, Resiliencia y Cero Procesos Zombis

1. **Cero fallas silenciosas:** Toda operación en Rust devuelve `Result<T, ScanError>` (`panic = "unwind"` en release para que `catch_unwind` capture fallos sin tumbar el proceso) y el puente JNI lanza `IllegalStateException` con mensaje comprensible en español.
2. **Gestión determinista de ciclo de vida:** `CameraPreviewSurface` desvincula `ProcessCameraProvider.unbindAll()` en `DisposableEffect.onDispose`; `PdfViewerDialog` cierra `PdfViewerSession` dentro de `try/finally` con `NonCancellable`; `NextScanApplication.onTrimMemory` vacía el caché de miniaturas ante presión de memoria.
3. **Límites defensivos anti-OOM y confinamiento de archivos:**
   - Conteo de páginas en biblioteca mediante `PdfRenderer` ligero sin leer archivos completos a RAM; miniaturas reales `ARGB_8888` de `260 px` sobre fondo blanco en `LruCache(24)` (`< 9 MB` máximo) y caché acotada de hasta 5 hojas en el visor `HorizontalPager`.
   - Topes estrictos en Rust (`90 MB` totales al unir, `300` páginas por transformación, `4 MB` por firma PNG) y verificación de magic bytes (`%PDF-`, JPEG/PNG/WebP).
   - Escrituras atómicas (`.tmp` → `rename`) y validación de ruta canónica confinada al directorio interno de documentos (`DocumentVaultRepository`).
   - Selección de fotos mediante `ActivityResultContracts.PickVisualMedia` sin solicitar permisos amplios de almacenamiento.
4. **Diseño *Content-First* (Minimalismo Documental + Cristal Sutil):** fondos neutros puros (`#0B0B0D` grafito OLED / `#F4F4F6` blanco humo) con acento único `#0A84FF` para que el papel blanco sea protagonista; en `< 600 dp` abre en Biblioteca con buscador y FAB único «Escanear», mientras Editor PDF y Escáner operan a pantalla completa (con barra contextual flotante en cristal sutil en el Editor); `≥ 600 dp` añade `NavigationRail` lateral y ancho acotado (`1120 dp`).

---

## 3. Estrategia de Pruebas Reales

- **Rust (`cargo test`):** pruebas reales sobre imágenes con velo/sombras/perspectiva, archivos corruptos, edición estructural PDF y estampado vectorial de firma PNG transparente con fecha.
- **Android (`testDebugUnitTest` con JUnit + Robolectric + Compose UI Test):** pruebas E2E reales de flujo completo (navegación por los 3 orbes `LiquidNavigationDock`, toque en tarjeta de documento, cuadrícula de 2 columnas y reordenamiento del editor, visor `HorizontalPager` con página inicial y avance, extracción de rango, recorte 4 esquinas, compresión ligera, firma manuscrita y reporte visible de errores).
- **Prohibición de pruebas cosméticas:** ninguna prueba funcional valida código buscando texto en archivos `.kt`; la única inspección estática permitida es la guardia automática del límite `≤ 400` líneas y cero `.unwrap()`/`.expect()` en Rust.
