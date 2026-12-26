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

### Estado actual del sistema
- **Versión:** `1.1.0` (`versionCode = 2`).
- `./gradlew verifyAll`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` 0 incidencias, `:app:testDebugUnitTest` 5/5 pruebas reales y arquitectura aprobadas, `:app:lintDebug` 0 errores).
- **Pendiente en equipo local con Rust/NDK:** ejecutar `cargo clippy --all-targets -- -D warnings && cargo test` en `rust/nextscan-core` y recompilar `.so` con `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release`.

---

## Registro de Cierre — Renovación Liquid Glass `v1.2.0` (`Compilación 3`)

### Qué cambió y por qué
1. **Sistema visual Liquid Glass (`NextScanTheme.kt`):**
   - Reemplazados los colores dinámicos dependientes del wallpaper por la paleta fija Liquid Glass (oscuro `#090E1A` / `#111A2E` / `#60A5FA` / `#2DD4BF` / `#FB7185`; claro `#E6EFFA` / `#FFFFFF` / `#2563EB` / `#0D9488` / `#E11D48`).
   - Añadido `NextScanLiquidBackdrop` (dos halos radiales en un solo pase `drawBehind`, cero blur costoso), `liquidGlassBorder` refractivo vertical y renovado `NextScanGlassCard` (radio `22.dp` y degradación limpia en hardware modesto). Eliminado `NextScanFloatingBarSurface`.
2. **Navegación inferior nativa sin píldora (`LiquidNavigationDock.kt` + `MainActivity.kt`):**
   - 3 orbes independientes (`CircleShape`) sobre degradado vertical transparente → fondo con `navigationBarsPadding()`: Documentos (`50 dp`, `FolderCopy`), Escanear central destacado (`58 dp`, `DocumentScanner`) y Editor (`50 dp`, `EditNote`).
   - `MainActivity.kt` envuelve la raíz con `NextScanLiquidBackdrop`, `Scaffold(containerColor = Color.Transparent)`, `TopAppBar` transparente, `SnackbarHost` elevado por encima de los orbes y `NavigationRail` transparente en pantallas `≥ 600 dp`.
3. **Fix crítico de miniaturas PDF reales (`PdfThumbnailLoader.kt`):**
   - Cambiado `Bitmap.Config.RGB_565` → `Bitmap.Config.ARGB_8888` en `loadPdfPageThumbnail` (obligatorio para `PdfRenderer.Page.render()` en Android real), ancho por defecto elevado a `260 px` sobre fondo `Color.WHITE` manteniendo el caché `LruCache(24)` (`< 9 MB`).
4. **Editor PDF compacto en cuadrícula de 2 columnas (`PdfEditorScreen.kt` + `PdfEditorComponents.kt`):**
   - Cabecera condensada con botón cápsula *Guardar* y 4 chips cortos Liquid Glass (*Rango*, *Añadir* con `Icons.AutoMirrored.Rounded.NoteAdd`, *Firmar*, *Limpiar*).
   - Cuadrícula `LazyVerticalGrid` siempre en `GridCells.Fixed(2)` en móvil (`GridCells.Adaptive(176.dp)` en tablet) con `CompactEditablePageCard`: miniatura `aspectRatio(0.75f)` protagonista, badges flotantes `#N` / `90°` y micro-barra directa de 5 acciones (`↑`, `↓`, `↻`, `❐`, `🗑`).
5. **Visor PDF HD con swipe lateral e inmersión (`PdfViewerDialog.kt` + `PdfViewerOverlays.kt`):**
   - Implementado `HorizontalPager` (`userScrollEnabled = zoom <= 1.02f`, `beyondViewportPageCount = 1`) con mapa de caché acotado (`≤ 5` hojas alrededor de la página actual) para deslizar sin parpadeos.
   - Arbitraje táctil personalizado (`awaitEachGesture` + `detectTapGestures`): swipe libre con 1 dedo en `1×`, pellizco/pan hasta `5×`, doble toque `1× ↔ 2.5×` y toque simple inmersivo que oculta/muestra con `AnimatedVisibility` las cápsulas Liquid Glass superior e inferior.

### Archivos afectados
- **Modificados:** `app/build.gradle.kts` (`versionCode = 3`, `versionName = "1.2.0"`), `NextScanTheme.kt`, `PdfThumbnailLoader.kt`, `MainActivity.kt`, `DocumentsLibraryScreen.kt`, `PdfEditorScreen.kt`, `PdfViewerDialog.kt`, `NextScanEndToEndFlowTest.kt`, `README.md`, `CHANGELOG.md`, `ARCHITECTURE.md`, `MEMORY.md`.
- **Nuevos:** `ui/components/LiquidNavigationDock.kt`, `ui/components/PdfEditorComponents.kt`, `ui/components/PdfViewerOverlays.kt`.

### Decisiones técnicas tomadas
- **Iconografía Material Icons Extended:** `Icons.Rounded.EditDocument` pertenece a Material Symbols y no existe en `material-icons-extended`; se adoptó `Icons.Rounded.EditNote` (documento con lápiz) y `Icons.AutoMirrored.Rounded.NoteAdd` para compilación limpia sin advertencias.
- **Modularización estricta `≤ 400` líneas:** se separaron `PdfEditorComponents.kt` y `PdfViewerOverlays.kt` para mantener cada archivo Kotlin cómodamente por debajo del límite arquitectónico.
- **Pruebas reales en viewport móvil real:** configurado `@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")` en `NextScanEndToEndFlowTest` para validar clicks reales en la cuadrícula de 2 columnas, los 3 orbes `LiquidNavigationDock` y el avance de páginas en `HorizontalPager`.

### Estado actual del sistema
- **Versión:** `1.2.0` (`versionCode = 3`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `.\gradlew.bat verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 2m 53s` (`0` warnings Kotlin main, `:app:detekt` 0 incidencias, `:app:testDebugUnitTest` 6/6 pruebas reales y arquitectura aprobadas, `:app:lintDebug` 0 errores).
- `.\gradlew.bat :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 5m 13s` (R8 Full Mode + `lintVitalRelease` limpios, reutilizando `libnextscan_core.so` compilado en `v1.1.0` sin cambios en Rust).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.2.0-R8-instalable.apk`: `4,764,116` bytes (`4.54 MB`) | SHA-256 `45BE04EAB8A793D53FF6A5B91A80EF1F3E53D2E0D8AC4DD2264319D3D1681A9B`.


---

## Registro de Cierre — Estándar Visual *Content-First* `v1.3.0` (`Compilación 4`)

### Qué cambió y por qué
1. **Minimalismo Documental + Cristal Sutil (`NextScanTheme.kt`):**
   - Paleta neutra profesional centrada en el documento: grafito OLED `#0B0B0D` / superficie `#16161A` en oscuro y blanco humo `#F4F4F6` / blanco `#FFFFFF` en claro, con acento único Azul Zafiro `#0A84FF` (`#0066CC` en claro) y rojo coral `#FF453A` solo para acciones destructivas.
   - Cristal translúcido (`floatingGlassSurfaceColor` + `liquidGlassBorder`) reservado únicamente a barras flotantes contextuales (Editor PDF y Visor HD).
2. **Arquitectura de flujo real sin pestañas vacías (`MainActivity.kt` + `DocumentsLibraryScreen.kt` + `DocumentLibraryComponents.kt`):**
   - Eliminada la barra inferior de 3 pestañas (`LiquidNavigationDock.kt` removido): la app abre en **Documentos** con buscador local (`BasicTextField` con `TextFieldState`, `0` warnings), tarjetas limpias de 1 fila con miniatura real `ARGB_8888` + menú `⋮`, y un único FAB flotante **«Escanear»** en el slot oficial `floatingActionButton` de `Scaffold`.
   - **Escáner** y **Editor PDF** abren a pantalla completa con botón `←` para volver a Documentos; en `≥ 600 dp` se conserva `NavigationRail` lateral.
3. **Editor PDF sin controles repetidos (`PdfEditorScreen.kt` + `PdfEditorComponents.kt`):**
   - Cabecera minimalista (`EditorMinimalHeader`: `←`, título, menú `⋮` con *Extraer rango*, *Añadir páginas*, *Firmar PDF*, *Limpiar metadatos* y botón único «Guardar»).
   - Cuadrícula de hojas limpias (`CleanEditablePageTile`: solo papel + check de selección + número debajo) y una única barra contextual flotante abajo (`EditorFloatingActionBar`: Ver, Subir, Bajar, Rotar, Copiar, Borrar).
4. **Visor PDF HD neutro (`PdfViewerDialog.kt` + `PdfViewerOverlays.kt`):**
   - Fondo `#0B0B0D` y cápsulas flotantes en cristal grafito (`#1C1C21`), conservando swipe lateral `HorizontalPager`, doble toque `1× ↔ 2.5×`, pellizco/pan hasta `5×` y toque inmersivo.

### Archivos afectados
- **Modificados:** `app/build.gradle.kts` (`versionCode = 4`, `versionName = "1.3.0"`), `NextScanTheme.kt`, `MainActivity.kt`, `DocumentsLibraryScreen.kt`, `PdfEditorScreen.kt`, `PdfEditorComponents.kt`, `PdfViewerDialog.kt`, `PdfViewerOverlays.kt`, `NextScanEndToEndFlowTest.kt`, `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `MEMORY.md`.
- **Nuevos:** `ui/components/DocumentLibraryComponents.kt`.
- **Eliminados:** `ui/components/LiquidNavigationDock.kt`.

### Estado actual del sistema
- **Versión:** `1.3.0` (`versionCode = 4`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `.\gradlew.bat verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 2m 20s` (`0` warnings Kotlin main, `:app:detekt` 0 incidencias, `:app:testDebugUnitTest` 6/6 pruebas reales y arquitectura aprobadas, `:app:lintDebug` 0 errores).
- `.\gradlew.bat :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 5m 15s` (R8 Full Mode + `lintVitalRelease` limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.3.0-R8-instalable.apk`: `4,846,036` bytes (`4.62 MB`) | SHA-256 `2988AAED6FC777EE7E80F033A996A28ED816D7C1274BBE55D7F7586C6981AB92`.


---

## Registro de Cierre — Suite PDF Completa y Cámara Pro `v1.4.0` (`Compilación 5`)

### Qué cambió y por qué
1. **Motor nativo Rust ampliado (`pdf_annotate.rs` + `jni_annotate.rs`, 0 `.unwrap()`/`expect()`, `≤ 400` líneas):**
   - Texto libre vectorial con **corrector blanco opcional** (`add_text_annotation_on_pdf`), **resaltador translúcido** (`/ExtGState` `/ca 0.35`, `add_highlight_on_pdf`), **marca de agua diagonal** en todas las páginas (`add_watermark_to_pdf`) y **numeración automática** `1 / N` centrada al pie (`add_page_numbers_to_pdf`), todo sin rasterizar el PDF original.
   - Recompilados `libnextscan_core.so` con `cargo ndk` (`arm64-v8a`: `1,611,568` bytes / `1.54 MB`, `armeabi-v7a`: `962,900` bytes / `940 KB`).
2. **Cámara pro a pantalla completa (`ScannerScreen.kt` + `ScannerBatchSheet.kt`):**
   - Visor de cámara `100 %` inmersivo sin zonas negras muertas, barra superior flotante (`←`, aviso óptico, linterna) y controles inferiores de cámara real (tira flotante de filtros, botón circular Galería, obturador circular blanco de doble anillo y miniatura/contador del lote con hoja dedicada `ScannerBatchReviewDialog`).
3. **Visor HD mejorado y Editor PDF completo (`PdfViewerOverlays.kt`, `PdfViewerDialog.kt`, `PdfAnnotateDialogs.kt`, `PdfEditorComponents.kt`, `PdfEditorScreen.kt`):**
   - Cápsulas más estilizadas en el visor, deslizador rápido (*scrubber*) para PDFs largos y botones directos a **Editar, Compartir, Imprimir y Exportar página a JPG**.
   - Menú completo de herramientas en el Editor PDF: *Escribir / Corrector*, *Resaltar texto*, *Firmar PDF*, *Marca de agua*, *Numerar páginas*, *Extraer rango*, *Añadir páginas*, *Exportar hojas JPG*, *Imprimir PDF* y *Limpiar metadatos*.
4. **Exportación e integración de sistema (`PdfExportAndPrintHelper.kt` + `AndroidManifest.xml` + `MainActivity.kt`):**
   - Exportación de páginas PDF a JPG HD (`1600 px` `ARGB_8888`) en `Pictures/NextScan/` (`MediaStore`) e impresión nativa Android (`PrintManager`).
   - Filtros `ACTION_VIEW` (`CATEGORY_DEFAULT` + `CATEGORY_BROWSABLE` + `application/pdf`, abriendo directo al Visor HD) y `ACTION_SEND` / `ACTION_SEND_MULTIPLE` (une automáticamente varios PDFs compartidos o añade múltiples fotos al lote).
5. **Nuevo icono profesional vectorial (`ic_launcher_foreground.xml`, `ic_launcher_background.xml`, `ic_launcher_monochrome.xml`):**
   - Adaptive Icon geométrico (esquinas de escáner + hoja doblada + haz azul zafiro) con soporte monocromo oficial Android 13–16.

### Estado actual del sistema
- **Versión:** `1.4.0` (`versionCode = 5`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `7/7` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 2m 46s` (`0` warnings Kotlin main, `:app:detekt` `0` incidencias, `6/6` pruebas reales E2E + arquitectura `≤ 400` líneas aprobadas, `:app:lintDebug` `0` errores).
- `.\gradlew.bat :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 5m 27s` (R8 Full Mode + `lintVitalRelease` limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.4.0-R8-instalable.apk`: `4,897,472` bytes (`4.67 MB`) | SHA-256 `674129766AE3790463036AD546AA615CEABF67148611931F9D62604B94FE94A9`.
