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

---

## Registro de Cierre — Backend Controlado, Compilación Multipágina y Pulido de Precisión `v1.5.0` (`Compilación 6`)

### Qué cambió y por qué
1. **Concurrencia controlada y anti-saturación de CPU/E/S (`ProcessingScheduler.kt` + `MemoryGuard.kt`):**
   - `DevicePerformanceProfile` incorpora `maxConcurrentCpuTasks`, `maxConcurrentIoTasks` y `batchBreatherMs`, más `MemoryGuard.isHeapPressureHigh()` (umbral > 78 % del heap máximo).
   - `ProcessingScheduler` limita el paralelismo real mediante `Dispatchers.Default.limitedParallelism(...)`, `Dispatchers.IO.limitedParallelism(...)` y `Semaphore`, ejecuta el respiro cooperativo (`yield` + `delay`) en el dispatcher de fondo sin bloquear el `MainLooper` y ofrece `mapSequentiallyThrottled` con progreso por página.
2. **Compilación multipágina PDF en *streaming* y motor híbrido (`LocalMultiPagePdfCompiler.kt` + `AndroidLocalFallbackEngine.kt` + `ResilientScanEngine.kt`):**
   - `LocalMultiPagePdfCompiler` compila imágenes capturadas hacia documentos PDF 1.4 multipágina A4 (y Modo Cédula) con incrustación directa `/DCTDecode` y tabla `xref` exacta, decodificando una sola página a la vez con reciclaje inmediato en `finally` y produciendo archivos compactos.
   - `ResilientScanEngine` delega en Rust (`NextScanNativeBridge`) cuando `libnextscan_core.so` está cargado y conmuta de forma determinista a `AndroidLocalFallbackEngine` si el `.so` no fue empaquetado.
   - `ScanBatchOperations` y `NextScanViewModel` añaden `compileImageFilesToPdf` / `compileCapturedImageFilesToLocalPdf` con progreso en tiempo real y guardado atómico local, además de recorte adaptativo de resolución ante presión de heap.
3. **Caché de metadatos, cancelación cooperativa y confinamiento de seguridad:**
   - `DocumentVaultRepository` cachea el conteo de páginas por firma (`path#lastModified#length`) con `ensureActive()`/`yield()`, evitando relecturas redundantes de disco al listar la biblioteca, y expone `isPathConfinedToVault` compartido con `PdfExportAndPrintHelper` (exportación a galería dosificada y confinada a la bóveda).
   - `PdfThumbnailLoader` opera bajo `ProcessingScheduler` y verifica `ensureActive()` antes y dentro del mutex de renderizado.
4. **Proyección exacta `1:1`, accesibilidad (`≥ 48 dp`) y modularización (`≤ 400` líneas):**
   - `PageBoundsMath.kt` unifica `computeFittedContentRect` en `CropQuadOverlay.kt`, `SignaturePlacementStep.kt` y `PdfAnnotateDialogs.kt` para eliminar desalineaciones de coordenadas en texto, resaltador y firma manuscrita.
   - Eliminados parámetros/imports sin uso en `ScannerCameraComponents.kt`.
   - Eliminadas restricciones `.size(< 48.dp)` en `IconButton` de `PdfViewerOverlays.kt` y `DocumentLibraryComponents.kt` para garantizar objetivos táctiles accesibles `≥ 48 dp`.
   - Extraídos `SignaturePlacementStep.kt`, `ScannerOverlayControls.kt` e `IncomingIntentParser.kt` para mantener todos los archivos cómodamente bajo el límite inmutable de `400` líneas.

### Archivos afectados
- **Nuevos:** `core/ProcessingScheduler.kt`, `data/pdf/LocalMultiPagePdfCompiler.kt`, `data/nativebridge/AndroidLocalFallbackEngine.kt`, `data/nativebridge/ResilientScanEngine.kt`, `ui/components/PageBoundsMath.kt`, `ui/components/SignaturePlacementStep.kt`, `ui/components/ScannerOverlayControls.kt`, `IncomingIntentParser.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanBackendResilienceTest.kt`.
- **Modificados:** `app/build.gradle.kts` (`versionCode = 6`, `versionName = "1.5.0"`), `NextScanApplication.kt`, `MainActivity.kt`, `core/MemoryGuard.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/storage/DocumentVaultRepository.kt`, `data/pdf/PdfThumbnailLoader.kt`, `data/pdf/PdfExportAndPrintHelper.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/viewmodel/ScanBatchOperations.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/components/CropQuadOverlay.kt`, `ui/components/PdfAnnotateDialogs.kt`, `ui/components/SignaturePadDialog.kt`, `ui/components/ScannerCameraComponents.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/screens/ScannerScreen.kt`, `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Escritor PDF 1.4 `/DCTDecode` puro en Kotlin:** evita el inflado en RAM/disco de `android.graphics.pdf.PdfDocument` al no expandir JPEGs a RGBA sobre Skia y funciona de manera determinista tanto en teléfonos Android como en pruebas Robolectric JVM.
- **Respiro cooperativo en dispatcher de fondo:** al ejecutar `delay(pauseMs)` en `cpuDispatcher` en lugar del `MainLooper`, se evita bloquear la UI en dispositivos lentos y se mantiene compatibilidad total con `ShadowLooper` en Robolectric.
- **Compatibilidad híbrida sin `.so`:** si un entorno de compilación no cuenta con `cargo-ndk`, la app compila y guarda PDFs multipágina de forma local sin fallas, activando automáticamente Rust al empaquetar `libnextscan_core.so`.

### Estado actual del sistema
- **Versión:** `1.5.0` (`versionCode = 6`).
- `compile_applet`: ✅ Compilación Android exitosa.
- `./gradlew verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 47s` (`:app:detekt` `0` incidencias, `0` warnings Kotlin main, `:app:testDebugUnitTest` `10/10` pruebas reales y arquitectura `≤ 400` líneas aprobadas, `:app:lintDebug` `0` errores).
- **Sin cambios en Rust:** `rust/nextscan-core/` conserva su motor nativo intacto; para generar el APK Release final con edición estructural Rust basta compilar las librerías `.so` con `cargo ndk` y ejecutar `./gradlew :app:assembleRelease`.

---

## Registro de Cierre — Suite Pro Offline `v1.6.0` (`Compilación 7`)

### Qué cambió y por qué
1. **Fase 1 — Estándares Android 15+ y blindaje cero fallas:**
   - Añadido `rust/nextscan-core/.cargo/config.toml` con `-C link-arg=-Wl,-z,max-page-size=16384` para `aarch64-linux-android` y `x86_64-linux-android` (requisito 16 KB Android 15+).
   - Creado `ExifNormalizer.kt` (`androidx.exifinterface:1.4.0`) integrado en `ScanBatchOperations.processIncomingImage` y `processBookSpread` (paso directo sin decodificar si la orientación es `NORMAL`/`UNDEFINED`; rotación/espejo con `inSampleSize` acotado y reciclaje en `finally` si existe giro EXIF).
   - `PdfViewerSession.kt` y `PdfThumbnailLoader.kt` capturan `SecurityException` explícitamente y devuelven `ENCRYPTED_PDF_MESSAGE` en español (`verifyPdfReadable`).
   - `DocumentVaultRepository.kt` aplica la guardia `MAX_SAFE_LOW_RAM_PDF_BYTES` (`40 MB`) en equipos de baja RAM antes de leer un PDF completo a memoria.
2. **Fase 2 — Suite PDF Pro, Biblioteca con Carpetas y Privacidad Biométrica:**
   - **Compresión de PDFs existentes:** nuevo módulo Rust `pdf_compress.rs` (`compress_existing_pdf_bytes` + `jni_annotate.rs`) y respaldo híbrido en `AndroidLocalFallbackEngine.kt` / `ResilientScanEngine.kt`, accesible desde el Editor y el menú `⋮` de Documentos.
   - **Carpetas locales, renombrado atómico y respaldo ZIP en *streaming*:** nuevo `VaultMetadataStore.kt` (`.vault_meta.json` con escritura atómica `.tmp → rename`), `DocumentVaultRepository.setDocumentFolder`, `renameDocument` y `exportVaultToZipUri` (`ZipOutputStream` con búfer `32 KB`), más `DocumentSortOrder` y `DEFAULT_DOCUMENT_FOLDERS` en `ScanModels.kt`.
   - **Historial Deshacer / Rehacer (`20` pasos):** implementado en `NextScanUiState.kt` (`withEditorPagesChange`, `undoEditorPages`, `redoEditorPages`) y expuesto en `PdfEditorComponents.kt` / `PdfEditorScreen.kt`.
   - **Bloqueo biométrico opcional:** `BiometricLockHelper.kt` (`androidx.biometric:1.1.0`, `BIOMETRIC_STRONG | DEVICE_CREDENTIAL`), `BiometricLockGate.kt` y migración de `MainActivity.kt` a `FragmentActivity` (con raíz modularizada en `NextScanRootScreen.kt`).
3. **Fase 3 — Visión en Vivo, OCR 100 % Offline y Modo Libro:**
   - **Detección de bordes en vivo y Autocaptura:** `rust/nextscan-core/src/live_scan.rs` (`detect_live_quad_luma` sobre plano Y, `split_book_spread_jpeg`), `QuadStabilityTracker.kt` (`3` fotogramas estables `Δ < 0.025`), `LiveQuadOverlay.kt` (interpolación animada suave + halo verde de disparo), análisis CameraX `ImageAnalysis` limitado a `4 fps` en `ScannerCameraComponents.kt` y toggles en `ScannerOverlayControls.kt` / `ScannerScreen.kt`.
   - **OCR 100 % sin conexión:** `OfflineOcrEngine.kt` (`cz.adaptech.tesseract4android:tesseract4android:4.9.0` resuelto desde JitPack acotado en `settings.gradle.kts`), inicialización *lazy* de `spa.traineddata` desde `assets/tessdata/` y diálogo `OcrResultDialog.kt` accesible desde el Visor HD, Editor PDF y Biblioteca.
   - **Modo Libro (2 páginas por captura):** `ScanBatchOperations.processBookSpread` + `AndroidLocalFallbackEngine.splitBookSpreadJpeg` + `NextScanViewModel.addImageBytesToScanBatch(..., bookMode)` dividen automáticamente la captura en página izquierda y derecha.
4. **Suite de pruebas reales ampliada (`15/15` pruebas aprobadas):**
   - Creado `app/src/test/kotlin/com/nextscan/app/NextScanSuiteV16Test.kt` (`5` pruebas reales cubriendo EXIF `90°`, carpetas/renombrado atómico/ZIP/guardia `40 MB`, Undo-Redo `20` pasos/Modo Libro/compresión/OCR sin modelo, detección Y-plane/`3` frames/división libro/biometría y UI Compose v1.6).
   - Añadidas pruebas reales Rust en `rust/nextscan-core/tests/engine_real_tests.rs` para compresión PDF, detección de bordes Y-plane y división Modo Libro.

### Archivos afectados
- **Rust:** `rust/nextscan-core/.cargo/config.toml` (nuevo), `src/pdf_compress.rs` (nuevo), `src/live_scan.rs` (nuevo), `src/geometry.rs`, `src/lib.rs`, `src/jni_annotate.rs`, `tests/engine_real_tests.rs`.
- **Configuración y avisos:** `settings.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts` (`versionCode = 7`, `versionName = "1.6.0"`), `NOTICE.md`.
- **Kotlin nuevos:** `core/ExifNormalizer.kt`, `core/BiometricLockHelper.kt`, `data/ocr/OfflineOcrEngine.kt`, `data/storage/VaultMetadataStore.kt`, `NextScanRootScreen.kt`, `ui/viewmodel/PdfEditorMutationResolver.kt`, `ui/components/BiometricLockGate.kt`, `ui/components/DocumentLibraryDialogs.kt`, `ui/components/EditorFloatingBar.kt`, `ui/components/LiveQuadOverlay.kt`, `ui/components/QuadStabilityTracker.kt`, `ui/components/OcrResultDialog.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanSuiteV16Test.kt`.
- **Kotlin modificados:** `NextScanApplication.kt`, `MainActivity.kt`, `domain/model/ScanModels.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/nativebridge/AndroidLocalFallbackEngine.kt`, `data/nativebridge/ResilientScanEngine.kt`, `data/pdf/PdfViewerSession.kt`, `data/pdf/PdfThumbnailLoader.kt`, `data/storage/DocumentVaultRepository.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/viewmodel/ScanBatchOperations.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/PdfEditorComponents.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/components/ScannerCameraComponents.kt`, `ui/components/ScannerOverlayControls.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/screens/ScannerScreen.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanEndToEndFlowTest.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanBackendResilienceTest.kt`.
- **Documentación:** `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **JitPack estrictamente acotado para `tesseract4android:4.9.0`:** en `settings.gradle.kts` se restringió `maven("https://jitpack.io")` mediante `content { includeGroup("cz.adaptech.tesseract4android") }` para evitar contaminación de resolución y aprovechar la versión `4.9.0` con soporte nativo de alineación 16 KB.
- **Modularización `≤ 400` líneas y Detekt 2.0 `0` incidencias:** se extrajeron `NextScanRootScreen.kt`, `PdfEditorMutationResolver.kt`, `EditorFloatingBar.kt`, `DocumentLibraryDialogs.kt` y `QuadStabilityTracker.kt` para mantener todos los archivos `.kt` y `.rs` bajo `≤ 400` líneas (`NextScanViewModel.kt` en `385` líneas) y cumplir `MatchingDeclarationName` + `TooManyFunctions`.
- **OCR sin red y degradación limpia:** `OfflineOcrEngine` jamás descarga modelos ni solicita `INTERNET`; si `spa.traineddata` no está empaquetado en `app/src/main/assets/tessdata/`, devuelve un error claro en español guiando su inclusión.

### Estado actual del sistema
- **Versión:** `1.6.0` (`versionCode = 7`).
- `./gradlew verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 41s` (`:app:detekt` `0` incidencias, `0` warnings Kotlin main, `:app:testDebugUnitTest` `15/15` pruebas reales y arquitectura `≤ 400` líneas aprobadas, `:app:lintDebug` `0` errores).
- `compile_applet`: ✅ Validado en el cierre de la entrega.
- **Pendiente en equipo local con Rust/NDK antes del APK Release final:**
  1. Ejecutar `cargo clippy --all-targets -- -D warnings && cargo test` en `rust/nextscan-core/`.
  2. Recompilar los binarios `.so` alineados a 16 KB con `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release`.
  3. Opcionalmente copiar `spa.traineddata` (*tessdata_fast*) en `app/src/main/assets/tessdata/` para habilitar OCR offline de fábrica y compilar `./gradlew :app:assembleRelease`.

---

## Registro de Cierre — Remediación Forense Integral `v1.6.0` (`Compilación 7`)

### Qué cambió y por qué
Se resolvieron de raíz todos los hallazgos Críticos (`C1–C4`), Altos (`A1–A4`) y Medios (`M1–M4`) detectados en la auditoría forense completa:
1. **Motor Rust (`C1`, `A4`):**
   - `rust/nextscan-core/src/pdf_compress.rs`: reemplazado el método inexistente `as_name_str()` por la API real de `lopdf 0.34` (`as_name()`), soportados filtros `/DCTDecode` tanto como `Name` como `Array`, impuestas cotas anti-OOM (`6000 px` y `36 MB` RGB) y eliminada la descompresión Flate sin límite (protección contra bombas de descompresión).
   - `rust/nextscan-core/Cargo.toml`: alineada versión del crate `1.4.0` → `1.6.0`.
2. **Cámara en vivo y auto-captura (`C2`):**
   - `QuadStabilityTracker.kt`: añadido `rotateNormalizedQuad(quad, rotationDegrees)` para transformar coordenadas normalizadas del sensor CameraX (`0°/90°/180°/270°`) manteniendo el orden horario canónico de pantalla.
   - `ScannerCameraComponents.kt` y `ScannerScreen.kt`: `onAnalyzeLuma` recibe `imageProxy.imageInfo.rotationDegrees`, envuelve callbacks con `rememberUpdatedState` (evita cierres congelados dentro de `AndroidView`), reutiliza búferes de luminancia (`LumaScratchBuffers`) y exige `imageCapture != null` antes de disparar auto-captura.
3. **Blindaje biométrico, ventana segura e intents entrantes (`C3`):**
   - `BiometricLockHelper.kt`: selecciona `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` en Android 11+ (manteniendo compatibilidad `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` en API 26–29) y expone `applyWindowSecurityFlag` (`FLAG_SECURE`).
   - `MainActivity.kt`: aplica `FLAG_SECURE` al activar el candado, rebloquea automáticamente en `onStop` (cuando `!isChangingConfigurations`), exige confirmación biométrica antes de desactivar el bloqueo y encola intents entrantes (`pendingSharePayload`) hasta completar el desbloqueo.
4. **Bóveda, exportación MediaStore, carpetas, renombrado y ProGuard (`C4`, `A1–A3`, `M1–M4`):**
   - `DocumentVaultRepository.kt`: guardia `> 40 MB` antes de `readBytes()` en `countPdfPagesLightweight` (anti-OOM al listar), parámetro `initialFolder` en `savePdfAtomic`, `FLAG_GRANT_READ_URI_PERMISSION` + `clipData` en el `chooser` de compartir y sufijo UUID anti-colisión tras 1000 archivos en `uniquePdfFile`.
   - `PdfExportAndPrintHelper.kt`: manejo explícito de `SecurityException` para PDFs cifrados (`ENCRYPTED_PDF_MESSAGE`) y limpieza automática del URI `IS_PENDING` en `MediaStore` ante fallos de escritura.
   - `PdfDocumentOperations.kt` y `NextScanViewModel.kt`: herencia de carpeta en copias generadas por el editor y uniones en misma carpeta; sincronización inmediata de `editorDocument`, `viewerRequest` y `selectedMergeIds` al renombrar un PDF activo.
   - `VaultMetadataStore.kt`, `DocumentLibraryDialogs.kt` y `DocumentsLibraryScreen.kt`: sanitización de carpetas (`sanitizeFolderName`, sin caracteres de control, máx. `28` caracteres) y creación/filtrado dinámico de carpetas personalizadas.
   - `SignaturePlacementStep.kt`, `PdfViewerDialog.kt`, `NextScanNativeBridge.kt`, `ScanBatchOperations.kt` y `app/proguard-rules.pro`: eliminados operadores `!!`, reciclaje de `Bitmap` de firma fuera del hilo principal, validación `isPathConfinedToVault` en el visor PDF, propiedad `supportsNativePdfBatch` en `NativeScanEngine` para eliminar acoplamiento estático y reglas R8/ProGuard para `Tesseract4Android` / `Leptonica` JNI.

### Archivos afectados
- **Rust:** `rust/nextscan-core/src/pdf_compress.rs`, `rust/nextscan-core/Cargo.toml`.
- **Android / Kotlin:** `core/BiometricLockHelper.kt`, `MainActivity.kt`, `data/storage/DocumentVaultRepository.kt`, `data/storage/VaultMetadataStore.kt`, `data/pdf/PdfExportAndPrintHelper.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/viewmodel/ScanBatchOperations.kt`, `ui/components/QuadStabilityTracker.kt`, `ui/components/ScannerCameraComponents.kt`, `ui/components/DocumentLibraryDialogs.kt`, `ui/components/SignaturePlacementStep.kt`, `ui/screens/ScannerScreen.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/PdfViewerDialog.kt`, `app/proguard-rules.pro`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/NextScanForensicRemediationTest.kt` (nuevo).
- **Documentación:** `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `MEMORY.md` y artefacto `walkthrough.md`.

### Estado actual del sistema
- **Versión:** `1.6.0` (`versionCode = 7`).
- `./gradlew verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 25s` (`:app:detekt` `0` incidencias, `:app:testDebugUnitTest` `20/20` pruebas reales y arquitectura `≤ 400` líneas aprobadas, `:app:lintDebug` `0` errores).
- `compile_applet`: ✅ Validado en el cierre de la entrega.
- **Pendiente únicamente en equipo local con Rust/NDK:** compilar `.so` (`cargo test && cargo clippy -- -D warnings` y `cargo ndk`) y generar el APK Release final con `./gradlew :app:assembleRelease`.

---

## Registro de Cierre — Escudo Estricto de E/S, Accesos Android Sin Pérdidas y Versionado Aislado `v1.6.1` (`Compilación 8`)

### Qué cambió y por qué
1. **Sistema de versionado aislado (`version.properties`):**
   - Creado `/version.properties` como fuente única SemVer 2.0.0 (`VERSION_MAJOR=1`, `VERSION_MINOR=6`, `VERSION_PATCH=1`, `VERSION_CODE=8`), consumida dinámicamente por `app/build.gradle.kts` y alineada con `rust/nextscan-core/Cargo.toml` y `CHANGELOG.md`.
   - `ArchitectureStandardsTest` audita automáticamente `version.properties`, su sincronización con Rust y `CHANGELOG.md`, el límite `≤ 400` líneas por archivo fuente, cero `.unwrap()`/`.expect()` en Rust y que `AndroidManifest.xml` no declare `INTERNET` ni permisos amplios de almacenamiento.
2. **Validación estricta tipo Zod de entradas y salidas (`DocumentSecurityValidator.kt`):**
   - Escáner lineal `O(n)` sin ReDoS (omitiendo `stream..endstream` y decodificando escapes `#XX`) que bloquea PDFs vacíos, sobredimensionados (`> 45 MB`), truncados (sin `%%EOF`), falsos (sin `%PDF-` o con bytes nulos), cifrados (`/Encrypt`) o con contenido activo peligroso (`/JavaScript`, `/JS`, `/Launch`, `/SubmitForm`, `/ImportData`, `/GoToR`, `/GoToE`, `/RichMedia`, `/XFA`, `/OpenAction`+`/URI`).
   - Validación de imágenes con firma mágica real (JPG/PNG/WEBP/HEIC) y lectura segura de dimensiones (`inJustDecodeBounds` envuelto en `runCatching`, máx. `12 000 px` y `64 MP`).
   - Validación post-escritura en `savePdfAtomic` (`validateOutputPdfFile`), conteo exacto de bytes en `exportPdfToSafUri`, validación previa en `PdfViewerSession.open` y `createSharePdfIntent`, y bloqueo de URIs peligrosas (`http`/`https`/`javascript`/rutas externas/autoreflexión `FileProvider`).
3. **Accesos directos Android, colas serializadas sin pérdida y español cotidiano:**
   - Migrados los selectores nativos a multiarchivo (`OpenMultipleDocuments` y `PickMultipleVisualMedia`) en `NextScanRootScreen.kt`.
   - Añadidas colas FIFO acotadas (`MAX_QUEUED_TASKS = 8` en `NextScanViewModel.kt`, `MAX_LOCKED_INTENT_QUEUE = 8` en `MainActivity.kt`) para drenar secuencialmente importaciones y exportaciones sin perder archivos ni bloquear reintentos.
   - Eliminada toda jerga técnica de los mensajes visibles (`DocumentSecurityValidator.toFriendlyMessage`, `OfflineOcrEngine.kt`, `NextScanNativeBridge.kt`, `AndroidLocalFallbackEngine.kt`, `PdfDocumentOperations.kt`, `ScanBatchOperations.kt`), informando siempre qué archivo falló y por qué.
4. **Suite estricta de seguridad e integración E2E (`NextScanSecurityAndIoIntegrationTest.kt`):**
   - 6 pruebas nuevas cubriendo PDFs hostiles/ofuscados/corruptos sin falsos positivos, imágenes falsas vs reales, filtrado de URIs e Intents, colas serializadas concurrentes, rechazo E2E en importación y visor, integridad bit a bit en bóveda/SAF/ZIP/compartir y traductor de errores sin tecnicismos.

### Archivos afectados
- **Nuevos:** `version.properties`, `app/src/main/kotlin/com/nextscan/app/core/DocumentSecurityValidator.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanSecurityAndIoIntegrationTest.kt`.
- **Modificados:** `app/build.gradle.kts`, `rust/nextscan-core/Cargo.toml`, `IncomingIntentParser.kt`, `MainActivity.kt`, `NextScanRootScreen.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/viewmodel/PdfEditorMutationResolver.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/viewmodel/ScanBatchOperations.kt`, `data/storage/DocumentVaultRepository.kt`, `data/pdf/PdfViewerSession.kt`, `data/ocr/OfflineOcrEngine.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/nativebridge/AndroidLocalFallbackEngine.kt`, `app/src/test/kotlin/com/nextscan/app/ArchitectureStandardsTest.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanSuiteV16Test.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanForensicRemediationTest.kt`, `CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md` y artefacto `walkthrough.md`.

### Decisiones técnicas tomadas
- **Escaneo PDF lineal `O(n)` sin expresiones regulares vulnerables:** omite bloques `stream..endstream` para evitar falsos positivos sobre datos de imagen/fuentes mientras decodifica nombres hexadecimales `#XX` en diccionarios.
- **Protección de decodificador en imágenes corruptas:** `BitmapFactory.decodeByteArray` envuelto en `runCatching` para garantizar respuesta controlada ante cabeceras JPEG dañadas en cualquier dispositivo o entorno JVM.
- **Aislamiento de pruebas con `FileProvider`:** limpieza del caché estático `FileProvider.sCache` en pruebas Robolectric para garantizar independencia total respecto al orden de ejecución.

### Estado actual del sistema
- **Versión:** `1.6.1` (`versionCode = 8`, gestionada exclusivamente en `version.properties`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- **Auditoría y correcciones en cierre local:**
  - `DocumentVaultRepository.kt` + pruebas Robolectric: inyectado `shareUriResolver` por defecto (`FileProvider.getUriForFile` intacto en producción) para compatibilidad multiplataforma de pruebas en Windows/Linux.
  - Migrados 4 íconos deprecados a `Icons.AutoMirrored.Rounded` (`DriveFileMove`, `TextSnippet`, `MenuBook`) eliminando warnings en Kotlin main.
  - Verificada alineación real de páginas nativas a **16 KB (`0x4000`)** en los 4 segmentos `LOAD` de `arm64-v8a/libnextscan_core.so` vía `llvm-readelf`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `9/9` pruebas reales aprobadas, `0` warnings.
- `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release`: ✅ `arm64-v8a` (`1,644,792` bytes / `1.57 MB`, alineación `0x4000` 16 KB) y `armeabi-v7a` (`983,980` bytes / `961 KB`).
- `.\gradlew.bat verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 3m 24s` (`:app:detekt` `0` incidencias, `28/28` pruebas reales/seguridad/arquitectura `≤ 400` líneas aprobadas, `:app:lintDebug` `0` errores).
- `.\gradlew.bat :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 6m 18s` (R8 Full Mode + `lintVitalRelease` limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.6.1-R8-instalable.apk`: `18,409,501` bytes (`17.56 MB`) | SHA-256 `6555892030064D5711AB2E8A1F194612CD7CC050E0AD227A5849321B139ECA59`.






---

## Registro de Cierre — Parche de Estabilidad SAF y Biometría Automática `v1.6.2` (`Compilación 9`)

### Qué cambió y por qué
1. **Reparación del crash al pulsar `+` (Importar PDF) y selectores del sistema:**
   - `NextScanRootScreen.kt`: todos los lanzadores SAF y PhotoPicker ahora están envueltos en `runCatching` con respaldo automático en cascada (`OpenMultipleDocuments → OpenDocument → GetContent` y `PickMultipleVisualMedia → GetContent`), además de notificar `onSystemPickerLaunching()` para suprimir el rebloqueo de la bóveda al abrir selectores nativos.
   - `MainActivity.kt`: `NextScanRootScreen` permanece montado bajo `BiometricLockGate` dentro de un `Box` (nunca se desmontan los `ActivityResultLauncher` cuando se activa el candado) y `suppressNextRelock` impide que `onStop()` bloquee al abrir el selector de archivos, compartir o exportar.
2. **Verificación biométrica automática al abrir (patrón NextTools):**
   - `BiometricLockHelper.kt`: en Android 11+ (API 30+) usa `android.hardware.biometrics.BiometricPrompt` directo del framework (sin dependencia AppCompat) con `BIOMETRIC_STRONG | BIOMETRIC_WEAK | DEVICE_CREDENTIAL` (huella, rostro y PIN/patrón del sistema); en API 26–29 usa `androidx.biometric.BiometricPrompt` con `BIOMETRIC_WEAK | DEVICE_CREDENTIAL`.
   - `MainActivity.onResume()` dispara automáticamente el prompt vía `window.decorView.post` con guard `promptInFlight`; el botón en `BiometricLockGate.kt` («Usar huella, rostro o PIN») queda como plan B si falla o se cancela la huella.

### Estado actual del sistema
- **Versión:** `1.6.2` (`versionCode = 9`, gestionada en `version.properties`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `.\gradlew.bat verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL in 3m 18s` (`0` warnings Kotlin main, `:app:detekt` `0` incidencias, `28/28` pruebas reales/seguridad/arquitectura aprobadas, `:app:lintDebug` `0` errores).
- `.\gradlew.bat :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 5m 36s` (R8 Full Mode + `lintVitalRelease` limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.6.2-R8-instalable.apk`: `18,409,425` bytes (`17.56 MB`) | SHA-256 `C51CA2E63F83718B85AB3A5E3CFB3E87E77411E7DB47493B5592CF3EB9EC5AC3`.


---

## Registro de Cierre — Parche de Contraste, Descargas Directas y Selector Universal `v1.6.3` (`Compilación 10`)

### Qué cambió y por qué
1. **Contraste blanco garantizado en modo oscuro (`NextScanTheme.kt` + `DocumentsLibraryScreen.kt`):**
   - `NextScanLiquidBackdrop` provee `LocalContentColor provides MaterialTheme.colorScheme.onBackground` y el título **«Documentos»** fija `color = MaterialTheme.colorScheme.onBackground` para que nunca se muestre texto oscuro sobre fondo grafito `#0B0B0D`.
2. **Exportación directa a `Descargas/NextScan/` sin depender de `DocumentsUI` (`PublicDownloadsExporter.kt` + `NextScanRootScreen.kt`):**
   - Si el selector `CreateDocument` del sistema no está disponible en el dispositivo, **Respaldo ZIP** y **Guardar copia** escriben automáticamente en `Descargas/NextScan/` vía `MediaStore.Downloads` (Android 10+) con limpieza de entrada `IS_PENDING` ante fallos.
3. **Selector universal `*/*` en `+` y Añadir PDF (`NextScanRootScreen.kt`):**
   - Añadido respaldo `GetContent("*/*")` para abrir gestores de archivos de terceros que no anuncian `application/pdf`, conservando la validación estricta de PDF real mediante `DocumentSecurityValidator`.

### Estado actual del sistema
- **Versión:** `1.6.3` (`versionCode = 10`, gestionada en `version.properties`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 7m 37s` (`0` warnings Kotlin main, `:app:detekt` `0` incidencias, `28/28` pruebas reales/seguridad/arquitectura `≤ 400` líneas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.6.3-R8-instalable.apk`: `18,409,425` bytes (`17.56 MB`) | SHA-256 `AD64D6933A12998F6F240865FF906A4A9B60DB85A59903B80450D23A5FEB021D`.


---

## Registro de Cierre — Parche Raíz `androidx.fragment:1.8.6` `v1.6.4` (`Compilación 11`)

### Qué cambió y por qué
- **Causa raíz cazada por ADB en Redmi Note 10 Pro (`583dcc77`):** `androidx.biometric:1.1.0` arrastraba transitivamente `androidx.fragment:1.1.0`, cuya validación obsoleta (`Can only use lower 16 bits for requestCode`) rompía **todos** los `ActivityResultLauncher` de `activity-compose:1.13.1` (`+ Importar PDF`, Galería, Respaldo ZIP, Guardar copia y Permiso de Cámara).
- **Solución definitiva:** fijada explícitamente `androidx.fragment:fragment-ktx:1.8.6` en `gradle/libs.versions.toml` y `app/build.gradle.kts`, resolviendo el conflicto de raíz para toda la aplicación.

### Estado actual del sistema
- **Versión:** `1.6.4` (`versionCode = 11`, gestionada en `version.properties`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` `0` incidencias, `28/28` pruebas reales/seguridad/arquitectura `≤ 400` líneas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **Prueba en vivo (Redmi Note 10 Pro `583dcc77`):** instalación y arranque limpios, `0` crashes, `Dalvik Heap` `2.1 MB`, `Native Heap` `9.4 MB`, `TOTAL PSS` `32.4 MB`.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.6.4-R8-instalable.apk`: `18,429,647` bytes (`17.58 MB`) | SHA-256 `D921808777F816E8CFE9D9A9892C6E0005BE54C819FD92EBA240C19D267F6A5F`.


---

## Registro de Cierre — OCR Español Integrado, Menús BottomSheet, Fecha/Hora y Cámara Adaptativa `v1.7.0` (`Compilación 12`)

### Qué cambió y por qué
1. **OCR sin conexión listo de fábrica + extracción nativa de texto digital (`pdf_text.rs`, `OfflineOcrEngine.kt`, `spa.traineddata`):**
   - Empaquetado el modelo oficial `tesseract-ocr/tessdata_fast/spa.traineddata` (`2.19 MB`, Apache-2.0) en `app/src/main/assets/tessdata/spa.traineddata` (documentado en `NOTICE.md`).
   - Añadido `extract_pdf_page_text` en Rust (`lopdf`) para extraer instantáneamente el texto de PDFs digitales generados en PC/Word y usar Tesseract 4.9 offline en español como motor óptico para hojas escaneadas.
2. **Menús modernos redondeados (`EditorToolsBottomSheet.kt`, `DocumentLibraryComponents.kt`, `PdfViewerOverlays.kt`):**
   - Reemplazado el `DropdownMenu` gris cuadrado de `⋮` tanto en el Editor PDF (herramientas agrupadas en *Edición y texto*, *Páginas y estructura* y *Exportar y privacidad* con subtítulos explicativos) como en la biblioteca de Documentos (`DocumentActionsBottomSheet`).
   - Simplificado el icono de editar en el visor HD a un lápiz claro (`Icons.Rounded.Edit`).
3. **Fecha y hora exacta de actividad + cabecera limpia (`DocumentTimeFormatter.kt`, `NextScanViewModel.kt`, `DocumentsLibraryScreen.kt`):**
   - Cada tarjeta en Documentos muestra `Hoy HH:mm`, `Ayer HH:mm` o `d MMM HH:mm` junto a páginas y peso.
   - Al abrir un PDF en el visor o editor se actualiza `updatedAtMs` y `File.setLastModified`, promoviéndolo automáticamente a la parte superior de *Recientes*.
   - Eliminado el texto redundante `• 100 % local` de la cabecera de Documentos.
4. **Cámara adaptativa según hardware (`CameraHardwareProfile.kt`, `ScannerCameraComponents.kt`):**
   - Inspecciona las capacidades oficiales de `CameraCharacteristics` (megapíxeles del sensor, nivel de hardware y autoenfoque PDAF/continuo) para activar `CAPTURE_MODE_MAXIMIZE_QUALITY` en sensores de alta resolución (como Redmi Note 10 Pro) sin usar APIs privadas ni permisos extra.
5. **Hoja en blanco A4 en el Editor PDF (`pdf_text.rs`, `PdfEditorScreen.kt`, `PdfDocumentOperations.kt`):**
   - Añadida la opción **«Hoja en blanco»** dentro de *Añadir páginas* (`build_blank_a4_pdf` en Rust) para intercalar hojas limpias donde luego escribir texto o firmar.

### Archivos afectados
- **Rust:** `rust/nextscan-core/src/pdf_text.rs` (nuevo), `lib.rs`, `jni_annotate.rs`, `Cargo.toml`, `tests/engine_real_tests.rs`, `app/src/main/jniLibs/` recompiladas (ARM64 16 KB + ARMv7).
- **Android / Kotlin:** `core/CameraHardwareProfile.kt` (nuevo), `core/DocumentTimeFormatter.kt` (nuevo), `ui/components/EditorToolsBottomSheet.kt` (nuevo), `app/src/main/assets/tessdata/spa.traineddata` (nuevo), `NextScanNativeBridge.kt`, `ResilientScanEngine.kt`, `OfflineOcrEngine.kt`, `NextScanApplication.kt`, `ScannerCameraComponents.kt`, `PdfViewerOverlays.kt`, `PdfEditorComponents.kt`, `DocumentLibraryComponents.kt`, `DocumentsLibraryScreen.kt`, `NextScanUiState.kt`, `PdfDocumentOperations.kt`, `PdfEditorMutationResolver.kt`, `PdfEditorScreen.kt`, `NextScanRootScreen.kt`, `NextScanViewModel.kt`, `NextScanSuiteV16Test.kt`.
- **Documentación y versión:** `version.properties` (`1.7.0` / `VERSION_CODE=12`), `CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `NOTICE.md`, `MEMORY.md`.

### Estado actual del sistema
- **Versión:** `1.7.0` (`versionCode = 12`, gestionada en `version.properties`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `10/10` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 8m 20s` (`:app:detekt` `0` incidencias, `28/28` pruebas reales/seguridad/arquitectura `≤ 400` líneas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **Nota ADB:** Redmi Note 10 Pro (`583dcc77`) desconectado al cierre; APK firmado disponible directamente en GitHub Release `v1.7.0`.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.7.0-R8-instalable.apk`: `20,055,132` bytes (`19.13 MB`) | SHA-256 `A7472480A1617124676F814D9F60B739E9056F5E052EAC72B5AF9219DEE3308C`.


---

## Registro de Cierre — Ergonomía Táctil con Manija Desplazada, Resaltador Elástico Multi-trazo, Firma Bézier HD + Foto, Imagen 4K sin Pérdida, Edge-to-Edge M3 y Changelog Navegable `v1.8.0` (`Compilación 13`)

### Qué cambió y por qué
1. **Manija desplazada de precisión + Lupa circular HD (`PrecisionPlacementHandle.kt`):**
   - Soluciona el problema ergonómico de que el dedo tapa el renglón al mover *Escribir / Corrector*, *Resaltar texto* o *Ubicar firma*: incorpora una manija circular `46 dp` separada debajo (o arriba cerca del pie de página) conectada por guía punteada y una lupa `2.4×` sobre miniatura subida de `420 px` a **`1080 px`**.
2. **Resaltador elástico de 1 renglón real y multi-trazo atómico (`PdfHighlightDialog.kt`, `pdf_annotate.rs`):**
   - Reducida la altura inicial de `0.045f` (`38 pt`) a `0.019f` (`~16 pt`, 1 renglón real), añadido tirador de esquina `⤡` para estirar libremente ancho y alto, presets (*Palabra*, *1 línea*, *3 líneas*, *Párrafo*) y botón *«+ Fijar y otro»* respaldado por `add_highlights_batch_on_pdf` en Rust.
3. **Firma caligráfica Bézier HD + Importación de foto de firma (`SignatureInkProcessor.kt`, `SignaturePadDialog.kt`, `SignaturePlacementStep.kt`):**
   - Trazado suavizado con curvas de Bézier cuadráticas (`quadraticTo`), línea guía base, botón *Deshacer trazo*, recorte automático a `1400 px` y botón **«Foto de firma»** (plan B si falla el táctil) que elimina automáticamente el fondo blanco del papel.
4. **Inserción directa de imagen en el Editor con resolución original (`AppendPagesDialog.kt`, `LocalMultiPagePdfCompiler.kt`):**
   - Nueva opción *Elegir imagen de Galería* en *Añadir páginas* con selector de tamaño en la hoja A4 (*100 % Completa*, *Con margen*, *Mediana 68 %*, *Compacta 45 %*) y modo *Original sin pérdida* (incrusta JPEGs hasta `4096 px` sin recodificar) frente a *Ligera A4* (`scaleCompressAndRecycle` exacto a `2000 px`).
5. **Estándar Android Edge-to-Edge / Material 3 y extracción posicional `(X, Y)` en Rust (`pdf_text.rs`):**
   - `EditorToolsBottomSheet` migrado a `LazyColumn` con `skipPartiallyExpanded = true` y espaciador `WindowInsets.navigationBars` para que *Limpiar metadatos* nunca quede oculto tras la barra de 3 botones; `systemBarsPadding()` añadido a todos los diálogos fullscreen; barra inferior del Visor HD compactada en orbes de `36 dp` para caber completa desde `320 dp`.
   - `pdf_text.rs` reconstruye renglones mediante matrices afines `(X, Y)`, uniendo sílabas de la misma palabra partidas en bloques `BT..ET` y colapsando espacios dobles de textos justificados.
6. **Changelog oficial Keep a Changelog 1.1.0 + Visor local en la app (`CHANGELOG.md`, `ChangelogHistoryDialog.kt`):**
   - Reestructurado `CHANGELOG.md` con tabla índice navegable, fechas ISO, categorías estándar y enlaces GitHub `compare` verificados contra los tags reales de `origin`, sincronizado automáticamente con `app/src/main/assets/CHANGELOG.md` y consultable sin conexión desde la píldora `v1.8.0 • Cambios` en Documentos.

### Archivos afectados
- **Rust:** `rust/nextscan-core/src/pdf_text.rs`, `pdf_annotate.rs`, `jni_annotate.rs`, `lib.rs`, `Cargo.toml`, `tests/engine_real_tests.rs`, `app/src/main/jniLibs/` recompiladas (ARM64 `0x4000` 16 KB + ARMv7).
- **Android / Kotlin:** `ui/components/PrecisionPlacementHandle.kt` (nuevo), `ui/components/PdfHighlightDialog.kt` (nuevo), `ui/components/SignatureInkProcessor.kt` (nuevo), `ui/components/AppendPagesDialog.kt` (nuevo), `ui/components/ChangelogHistoryDialog.kt` (nuevo), `NextScanRootHelpers.kt` (nuevo), `app/src/main/assets/CHANGELOG.md` (nuevo), `PdfAnnotateDialogs.kt`, `SignaturePadDialog.kt`, `SignaturePlacementStep.kt`, `EditorToolsBottomSheet.kt`, `DocumentLibraryComponents.kt`, `PdfViewerOverlays.kt`, `ScannedPagePreviewDialog.kt`, `CropQuadOverlay.kt`, `LocalMultiPagePdfCompiler.kt`, `DocumentsLibraryScreen.kt`, `PdfEditorScreen.kt`, `NextScanRootScreen.kt`, `NextScanNativeBridge.kt`, `ResilientScanEngine.kt`, `NextScanUiState.kt`, `PdfDocumentOperations.kt`, `PdfEditorMutationResolver.kt`.
- **Pruebas y Documentación:** `NextScanPrecisionAndChangelogV18Test.kt` (nuevo, 5 pruebas reales), `ArchitectureStandardsTest.kt`, `version.properties` (`1.8.0` / `VERSION_CODE=13`), `CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- **Versión:** `1.8.0` (`versionCode = 13`, gestionada en `version.properties`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `10/10` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL` (`0` warnings Kotlin main, `:app:detekt` `0` incidencias, `33/33` pruebas reales/E2E/seguridad/precisión/arquitectura `≤ 400` líneas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **Auditoría en vivo en Redmi Note 10 Pro (`583dcc77` / `M2101K6R`):** instalación limpia, arranque en frío en `339 ms`, `0` crashes, `Native Heap` `6.8 MB`, `Dalvik Heap` `4.1 MB`, `TOTAL PSS` `32.4 MB`.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.8.0-R8-instalable.apk`: `20,126,525` bytes (`19.19 MB`) | SHA-256 `48269C91E1688DC513D305B1D3DEDED3B3AE5A0323F7FBC28E7E627A94203B39`.

---

## Registro de Cierre — Skin Adaptativo «Mica / Cristal» con Contraste WCAG AA `v1.9.0` (`Compilación 14`)

### Qué cambió y por qué
1. **Motor adaptativo de 3 niveles de hardware (`GlassTier`, `GlassCapabilityDetector`, `VisualEffectsPreferences`):**
   - Evaluado al arrancar y al retomar (`onCreate`/`onResume` en `MainActivity.kt`) combinando API Android (`≥ 31` para `RenderEffect` GPU), perfil RAM (`MemoryGuard`), modo Ahorro de Batería, nivel de batería (`< 15 %` sin cargador), accesibilidad (`ANIMATOR_DURATION_SCALE == 0f`) y preferencia manual persistida (`nextscan_appearance` en `SharedPreferences`).
   - Niveles efectivos: **`REAL`** (desenfoque GPU nativo vía **Haze `1.7.3`**), **`LITE`** (degradado Mica suave de cero blur para Android 8–11, baja RAM o batería `< 15 %`) y **`FLAT`** (modo plano clásico 100 % opaco).
2. **Tokens Mica y modificador unificado con contraste WCAG 2.1 AA (`NextScanGlassTokens.kt`, `NextScanGlass.kt`, `NextScanTheme.kt`):**
   - Paleta ambiental Windows 11 Mica azul/violeta en modo oscuro (`#0A1128 → #10193F → #18113E`) y claro (`#EAF1FC → #F0ECFB → #E6F4FA`) calibrada matemáticamente a contraste `≥ 4.5:1` incluso sobre el peor fondo PDF posible (hoja blanca detrás de panel oscuro y fondo negro detrás de panel claro).
   - `Modifier.nextScanGlass(shape, hazeState, overrideTier, forceDark)` centraliza la lógica para `REAL`, `LITE` y `FLAT`, con soporte `forceDark = true` para lienzos oscuros fijos (Visor HD y Escáner).
   - `NextScanLiquidBackdrop` renderiza el degradado Mica en una capa hermana dedicada con `hazeSource` (evitando desenfocar los ítems en movimiento del `LazyColumn`/`LazyVerticalGrid` para máxima fluidez).
3. **Selector de apariencia y aplicación estricta por zonas aprobadas:**
   - Nuevo `VisualEffectsBottomSheet` accesible desde la píldora compacta `btn_apariencia_skin` junto a `v1.9.0 • Cambios` en `DocumentsLibraryScreen` (cabecera limpia en `360 dp`), mostrando el nivel efectivo activo, el motivo en español y 4 opciones con objetivos táctiles `≥ 48 dp` (*Automático*, *Cristal*, *Ligero*, *Plano*).
   - **Blur real GPU (`Haze`):** cápsulas superior/inferior del Visor HD (`PdfViewerDialog` + `PdfViewerOverlays`), cabecera y barra flotante del Editor PDF (`PdfEditorScreen` + `PdfEditorComponents` + `EditorFloatingBar`), y tarjetas/buscador de Documentos sobre el fondo Mica (`DocumentsLibraryScreen` + `DocumentLibraryComponents`).
   - **Cristal ligero sin blur:** hojas modales (`EditorToolsBottomSheet`, `DocumentActionsBottomSheet`, `VisualEffectsBottomSheet`) y controles flotantes sobre la cámara `SurfaceView` (`ScannerOverlayControls`).
   - **100 % planos (nunca desenfocados):** hojas PDF, miniaturas `ARGB_8888`, recorte de 4 esquinas, lienzo/ubicación de firma, resaltador y lupa HD.
4. **Suite de pruebas de estándares (`GlassSkinStandardsTest.kt`, `38/38` pruebas reales):**
   - 5 pruebas nuevas cubriendo la matriz completa de hardware/batería/overrides, contraste matemático WCAG 2.1 AA `≥ 4.5:1`, persistencia y recuperación ante valores corruptos, objetivos táctiles `≥ 48 dp` en `VisualEffectsBottomSheet` y flujo real de la píldora en `DocumentsLibraryScreen`.
   - Extraída `DocumentsEmptyStateCard` a `DocumentLibraryDialogs.kt` para mantener todos los archivos Kotlin estrictamente `≤ 400` líneas.

### Archivos afectados
- **Versión y dependencias:** `version.properties` (`1.9.0` / `VERSION_CODE=14`), `rust/nextscan-core/Cargo.toml`, `gradle/libs.versions.toml` (`haze = "1.7.3"`), `app/build.gradle.kts`, `NOTICE.md`.
- **Kotlin nuevos:** `core/GlassTier.kt`, `core/GlassCapabilityDetector.kt`, `core/VisualEffectsPreferences.kt`, `ui/theme/NextScanGlassTokens.kt`, `ui/theme/NextScanGlass.kt`, `ui/components/VisualEffectsDialog.kt`, `app/src/test/kotlin/com/nextscan/app/GlassSkinStandardsTest.kt`.
- **Kotlin modificados:** `MainActivity.kt`, `NextScanRootScreen.kt`, `ui/theme/NextScanTheme.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/DocumentLibraryDialogs.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/components/PdfEditorComponents.kt`, `ui/components/EditorFloatingBar.kt`, `ui/components/EditorToolsBottomSheet.kt`, `ui/components/ScannerOverlayControls.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanPrecisionAndChangelogV18Test.kt`.
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idéntico byte a byte), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Haze `1.7.3` frente a `2.3.0`:** se seleccionó la rama estable `1.7.3` de `dev.chrisbanes.haze` por compatibilidad probada con Kotlin `2.3.x` + Compose BOM `2026.12.00` + Android Gradle Plugin del proyecto (sin dependencias experimentales ni errores de resolución).
- **Regla de hermanos (`hazeSource` vs `hazeEffect`):** todas las zonas con desenfoque real colocan el origen (`NextScanLiquidBackdrop`, `HorizontalPager`, `LazyVerticalGrid`) como hermano de las superficies con `hazeEffect`, condicionando el `hazeSource` del editor a `GlassTier.REAL` y usando `Box` + `zIndex(1f)` en `EditorMinimalHeader` para preservar el flujo táctil limpio.
- **Sin cambios en código fuente Rust:** las librerías nativas `libnextscan_core.so` (`arm64-v8a` 16 KB + `armeabi-v7a`) no requieren cambios algorítmicos; solo se sincronizó `version = "1.9.0"` en `Cargo.toml`.

### Remediación forense posterior al cierre (`v1.9.0` — 9 hallazgos corregidos)
- **C1 (Sombras fantasma sobre cristal):** eliminados `shadowElevation` sobre `Surface(color = Color.Transparent)` en `PdfViewerOverlays.kt`, `EditorFloatingBar.kt` y `NextScanGlassCard` (`NextScanTheme.kt`), sustituidos por `Box` limpio sin sangrado de sombra gris detrás del fondo translúcido.
- **C2 (Ripple tapado en tarjetas de Documentos):** añadido parámetro `onClick` en `NextScanGlassCard` aplicando `.nextScanGlass(...)` **antes** de `.clickable(...)` para dibujar el ripple Material encima del cristal.
- **C3 (Capas `GraphicsLayer` Haze en `FLAT`/`LITE`):** condicionado `.hazeSource(...)` exclusivamente a `GlassTier.REAL` en `NextScanLiquidBackdrop` y `PdfViewerDialog` con sincronización en vivo de `blurEnabled` vía `LaunchedEffect(tier)`.
- **C4 (Contraste WCAG AA en subtítulos y `Slider` del Visor HD):** calibrados `DARK_TINT_REAL` (`0.82f`), `LIGHT_TINT_REAL` (`0.84f`) y `onSurfaceVariant` (`#B0B5C3` / `#4D505C`) para `≥ 4.5:1` tanto en texto primario como secundario sobre `tintColor` y ambos extremos de `liteBrush`; fijados colores de alto contraste en `Slider` y píldoras del Visor HD incluso en tema claro.
- **A1–A2 (Cabecera `360 dp` y píldoras 48 dp sin inflado):** movido el `FlowRow` de Documentos a ancho completo bajo el título y separado el contenedor táctil transparente `heightIn(min = 48.dp)` de la cápsula visual compacta en `DocumentsLibraryScreen.kt` y `ScannerModePill`; unificada la barra inferior del Escáner al skin Mica ligero.
- **A3–A4 (Altura dinámica del Editor y cero alocaciones):** `PdfEditorScreen` mide la altura real de `EditorMinimalHeader` vía `onSizeChanged` para respetar `fontScale` grandes; `NextScanGlassPalette` pre-instancia los 6 `NextScanGlassTokens`, los 2 `HazeStyle` y los `Brush` Mica (cero alocaciones por frame).
- **M1 (Limpieza y usabilidad):** eliminadas funciones muertas `liquidGlassBorder`/`floatingGlassSurfaceColor`, retirada la dependencia no utilizada `haze-materials` (`app/build.gradle.kts`, `gradle/libs.versions.toml`, `NOTICE.md`, `CHANGELOG.md`), añadido botón de cierre accesible `btn_cerrar_skin` en `VisualEffectsBottomSheet` y `coerceIn(0, 100)` en porcentaje de batería.

### Estado actual del sistema
- **Versión:** `1.9.0` (`versionCode = 14`, gestionada en `version.properties`).
- `./gradlew verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` `0` incidencias, `:app:testDebugUnitTest` `38/38` pruebas reales/forenses/WCAG AA/arquitectura `≤ 400` líneas aprobadas, `:app:lintDebug` `0` errores).
- `:app:minifyReleaseWithR8` + `:app:lintVitalRelease`: ✅ Verificados sin errores con Haze `1.7.3`.
- `compile_applet`: ✅ Compilación Android verificada sin errores.
- **Pendiente únicamente en equipo local con dispositivo físico:** generar APK Release firmado (`./gradlew :app:assembleRelease`) y ejecutar benchmark opcional de fluidez (`dumpsys gfxinfo`) en Redmi Note 10 Pro antes de publicar el tag `v1.9.0` en GitHub Releases.

---

## Registro de Cierre — Bóveda Inteligente y Resiliente `v1.10.0` (`Compilación 15`)

### Qué cambió y por qué
1. **Índice local de texto OCR y búsqueda dentro de PDFs (`VaultOcrIndexStore`, `VaultOcrIndexer`):**
   - Persistencia atómica 100 % offline en `filesDir/documents/.vault_ocr_index.json` (`.tmp` → `renameTo`) con huella `sizeBytes:pageCount` inmune a `File.setLastModified(...)` del Visor HD y portable al restaurar desde Papelera o ZIP.
   - Búsqueda híbrida en `DocumentsLibraryScreen` (título + carpeta + contenido OCR) insensible a tildes y mayúsculas (`Normalizer.Form.NFD`), con fragmento contextual `OcrMatchSnippetBadge` (`Pág. N: «…»`) que abre el Visor HD directamente en la página coincidente (`onOpenViewerAtPage`).
   - Indexación cooperativa por documento o por lote de pendientes con `ProcessingScheduler.breatheBetweenHeavySteps()`, tope por perfil RAM (`10` págs. en gama baja / `25` estándar) y registro automático al extraer texto OCR manual en el visor.
2. **Papelera temporal de 30 días (`VaultTrashManager`, `TrashedDocumentEntry`, `TrashBottomSheet`):**
   - Eliminar un documento en la biblioteca ahora lo mueve atómicamente a `filesDir/trash/` con metadatos en `.trash_meta.json` (preservando carpeta original e índice OCR), en lugar de borrado irreversible.
   - Restauración íntegra (PDF + carpeta + OCR), eliminación definitiva individual, vaciado total con doble confirmación y purga automática de entradas vencidas (`> 30 días`) con limpieza de huérfanos al cargar la bóveda.
3. **Respaldo ZIP bidireccional seguro (`VaultBackupManager`, `PublicDownloadsExporter`):**
   - Exportación ZIP enriquecida escribiendo primero los PDFs (100 % retrocompatible con lectores ZIP previos y pruebas existentes) y al final `nextscan_manifest.json` con carpetas e índice OCR.
   - Restauración desde SAF (`OpenDocument`) con blindaje OWASP completo: rechazo de *Zip Slip* (`..`, rutas absolutas, subdirectorios), límites anti-*Zip Bomb* (`500` entradas, `5 MB` manifiesto, `350 MB` descomprimidos totales), validación binaria real con `DocumentSecurityValidator.validatePdfBytes` y deduplicación por `SHA-256` sin sobrescribir PDFs locales.
4. **Interfaz modular, ergonomía `360 dp` y suite `v1.10.0` (`NextScanVaultV110Test`, `42/42` pruebas):**
   - Hoja unificada `VaultToolsBottomSheet` («Bóveda y respaldo local») accesible siempre desde el icono de bóveda (`btn_respaldo_zip`), más píldora rápida `Papelera (N)` (`btn_papelera_pildora`, `≥ 48 dp`) en `LibraryHeaderStatusPills` cuando hay elementos recuperables.
   - 4 pruebas reales nuevas validando búsqueda OCR sin tildes + migración al renombrar, ciclo completo de papelera 30 días + purga al día 31, round-trip ZIP + deduplicación SHA-256 + rechazo de ZIP hostil, y flujo UI Compose en `360 dp`.

### Archivos afectados
- **Versión:** `version.properties` (`1.10.0` / `VERSION_CODE=15`), `rust/nextscan-core/Cargo.toml`.
- **Kotlin nuevos:** `data/storage/VaultOcrIndexStore.kt`, `data/ocr/VaultOcrIndexer.kt`, `data/storage/VaultTrashManager.kt`, `data/storage/VaultBackupManager.kt`, `ui/viewmodel/VaultLibraryOperations.kt`, `ui/components/VaultManagementSheets.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanVaultV110Test.kt`.
- **Kotlin modificados:** `domain/model/ScanModels.kt`, `data/storage/DocumentVaultRepository.kt`, `data/storage/PublicDownloadsExporter.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/DocumentLibraryDialogs.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `NextScanRootScreen.kt`.
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idéntico byte a byte), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Huella `sizeBytes:pageCount`:** evita falsas invalidaciones del índice OCR cuando el Visor HD o el Editor tocan `lastModified` para ordenar por actividad reciente.
- **Manifiesto ZIP al final del archivo:** preserva 100 % la compatibilidad con utilidades externas y pruebas de exportación existentes que leen los PDFs desde la raíz del ZIP.
- **0 dependencias nuevas y 0 permisos nuevos:** toda la funcionalidad se implementó sobre JDK/Android SDK (`java.util.zip`, `org.json`, `MessageDigest`, SAF `OpenDocument`) manteniendo el límite estricto de `≤ 400` líneas en cada `.kt` y modo 100 % offline.

### Estado actual del sistema
- **Versión:** `1.10.0` (`versionCode = 15`, gestionada en `version.properties`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- **Auditoría y cierre local post-importación desde GitHub (`c9640c3`):**
  - Corregido `VaultManagementSheets.kt` (`TrashBottomSheet` y `TrashDocumentRow`): pasado explícitamente `hazeState = null` a `NextScanGlassCard` dentro del `ModalBottomSheet` para impedir cruce de `GraphicsLayer` entre la ventana de diálogo y la `Activity` principal en `GlassTier.REAL`.
  - Eliminado el directorio temporal `public/assets/aistudio/` generado por Google AI Studio.
  - Ajustados los enlaces de `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` (`[1.10.0]: compare/v1.8.0...v1.10.0` y `[1.9.0]: commit/c9640c3`) para evitar enlaces 404 en GitHub al haberse integrado `v1.9.0` dentro del lanzamiento `v1.10.0`.
  - Recompiladas y sincronizadas las librerías nativas Rust `nextscan-core v1.10.0` (`Cargo.lock` + `jniLibs` ARM64 16 KB y ARMv7).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `10/10` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL` (`0` warnings Kotlin main, `:app:detekt` `0` incidencias, `:app:testDebugUnitTest` `42/42` pruebas reales/forenses/WCAG AA/bóveda `v1.10.0`/arquitectura `≤ 400` líneas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.10.0-R8-instalable.apk`: `20,201,034` bytes (`19.27 MB`, solo `+74 KB` sobre `v1.8.0`) | SHA-256 `C519D5F3F786E1FB3FF6C74438DDA985245B57B8294E920F3CA503C459C35050`.


---

## Registro de Cierre — Estudio Directo sobre la Página y Motor Tipográfico `v1.11.0` (`Compilación 16`)

### Qué cambió y por qué
1. **Motor tipográfico TrueType nativo y diseño de página en Rust (`rust/nextscan-core`):**
   - `pdf_truetype.rs` (`ttf-parser 0.25`): validador binario SFNT (`validate_sfnt_font_bytes`), codificador completo UTF-8 → `WinAnsiEncoding` (Windows-1252) de 1 byte para español (`áéíóúÁÉÍÓÚñÑ¿¡€«»“”`), incrustación vectorial real `/Subtype /TrueType` (`/FontFile2` + `/Widths` reales `32..=255` + `/FontDescriptor`) y ajuste multilínea por ancho de glifo (`wrap_text_lines_to_width`).
   - `pdf_font_meta.rs` + `pdf_layout.rs`: inspección tipográfica y geométrica por página (`inspect_pdf_page_layout`) extrayendo coordenadas normalizadas `(x, y, w, h)`, nombre limpio de `/BaseFont`, clase (`sans`/`serif`/`mono`), `is_bold`, `is_italic`, `font_size_pt` real, `line_spacing_pt`, `Tc`/`Tw` y color de tinta (`rg`/`g`/`k`), separando columnas distantes.
   - `pdf_direct_edit.rs` + `jni_direct_edit.rs`: `apply_rich_text_box_on_pdf` (parche corrector elástico del tono real del papel con o sin texto + texto multilínea ajustado con fuente `.ttf` incrustada o Base-14) y `stamp_image_on_pdf` (estampado y redimensionado libre de imágenes sobre páginas existentes con vía rápida JPEG `/DCTDecode` sin pérdida hasta `4096 px` o PNG/WebP con `SMask`).
   - Corregido en `pdf_annotate.rs` y `pdf_stamp.rs` el uso de `pdf_winansi_literal` para evitar deformación UTF-8 de tildes en marcas de agua, numeración y sellos.
2. **4 familias métricas incluidas de fábrica + Pasarela Segura Google Fonts bajo permiso (`data/fonts/`):**
   - Empaquetadas en `app/src/main/assets/fonts/`: `Arimo` (métrica exacta Arial/Helvetica), `Tinos` (métrica exacta Times New Roman), `Carlito` (métrica exacta Calibri) y `Cousine` (métrica exacta Courier New).
   - `PdfFontCatalogManager.kt` + `SfntFontValidator.kt` + `SecureGoogleFontGateway.kt` + `network_security_config.xml`: cero conexiones automáticas; si el PDF usa una fuente externa no instalada (ej. *Montserrat* o *Lora*), el usuario puede autorizar su descarga segura con lista blanca HTTPS estricta (`fonts.googleapis.com` y `fonts.gstatic.com`), `cleartextTrafficPermitted="false"`, `instanceFollowRedirects = false`, tope `2 MB` y doble validación binaria SFNT (Kotlin + Rust) antes de guardarla en `filesDir/fonts_cache/`.
   - `ArchitectureStandardsTest.kt` prohíbe automáticamente cualquier uso de APIs de red fuera de `SecureGoogleFontGateway.kt` (cero colados).
3. **Estudio Directo *Tap-to-Edit*, Corrector Puro e Imágenes Redimensionables (`ui/components/`):**
   - `DirectPageStudioDialog.kt` + `DirectStudioCanvas.kt` + `DirectStudioControls.kt` + `PageLayoutAnalyzer.kt`: muestra guías sobre los renglones detectados (digitales en Rust o escaneados vía HOCR lineal `O(n)`); al tocar cualquier renglón, copia texto, posición, fuente, tamaño exacto en `pt`, negrita/cursiva, interlineado, tinta y muestrea la mediana RGB del papel debajo (`samplePaperBackgroundRgb`). Incluye tirador de esquina `⤡` para estirar ancho/alto libremente y permite aplicar **solo parche corrector** con texto vacío.
   - `PdfImageOverlayDialog.kt`: permite colocar y redimensionar cualquier imagen de Galería directamente sobre una página existente con tirador de esquina, bloqueo opcional de proporción, manija desplazada y lupa HD.
4. **Limpieza Material 3 según estándar Google / Android:**
   - `DocumentsLibraryScreen.kt` + `DocumentLibraryDialogs.kt`: debajo de «Documentos» solo aparece el conteo limpio de archivos (y `Papelera (N)` cuando contiene elementos). Eliminadas de la cabecera las píldoras `v1.10.0 • Cambios` y `✨ Cristal`.
   - `VisualEffectsDialog.kt` + `GlassTier.kt`: unificado en el icono `⚙️` (`btn_ajustes_app`) el panel oficial **«Ajustes y acerca de»** con vocabulario limpio sin jerga (*Automático*, *Transparencia dinámica*, *Translúcido ligero*, *Alto contraste sólido*), gestión de tipografías y fila **«Acerca de NextScan → Versión 1.11.0 (Compilación 16)»** que abre el historial de cambios.
   - `PdfViewerOverlays.kt`: eliminado el icono mudo de imagen de la barra inferior del Visor HD, dejando etiqueta explícita **«OCR»** abajo y moviendo **«Guardar esta página como JPG»** con texto claro al menú superior `⋮`.

### Archivos afectados
- **Versión y configuración:** `version.properties` (`1.11.0` / `VERSION_CODE=16`), `rust/nextscan-core/Cargo.toml`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml`.
- **Rust nuevos/modificados:** `src/pdf_truetype.rs`, `src/pdf_font_meta.rs`, `src/pdf_layout.rs`, `src/pdf_direct_edit.rs`, `src/jni_direct_edit.rs`, `src/pdf_annotate.rs`, `src/pdf_stamp.rs`, `src/lib.rs`, `tests/engine_real_tests.rs`.
- **Activos tipográficos:** `app/src/main/assets/fonts/` (`Arimo`, `Tinos`, `Carlito`, `Cousine` Regular/Bold).
- **Kotlin nuevos/modificados:** `domain/model/DirectEditModels.kt`, `data/fonts/SfntFontValidator.kt`, `data/fonts/PdfFontCatalogManager.kt`, `data/fonts/SecureGoogleFontGateway.kt`, `data/nativebridge/NativeScanEngine.kt`, `data/nativebridge/PageLayoutJsonParser.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/nativebridge/ResilientScanEngine.kt`, `data/ocr/PageLayoutAnalyzer.kt`, `ui/components/DirectStudioControls.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/DirectPageStudioDialog.kt`, `ui/components/PdfImageOverlayDialog.kt`, `ui/components/VisualEffectsDialog.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/components/EditorFloatingBar.kt`, `ui/components/EditorToolsBottomSheet.kt`, `ui/components/PdfEditorComponents.kt`, `ui/components/DocumentLibraryDialogs.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/screens/PdfViewerDialog.kt`, `core/GlassTier.kt`, `core/GlassCapabilityDetector.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/viewmodel/PdfEditorMutationResolver.kt`, `NextScanApplication.kt`, `NextScanRootHelpers.kt`, `NextScanRootScreen.kt`, `MainActivity.kt`.
- **Pruebas y documentación:** `NextScanDirectStudioAndFontsV111Test.kt`, `ArchitectureStandardsTest.kt`, `GlassSkinStandardsTest.kt`, `NextScanPrecisionAndChangelogV18Test.kt`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `NOTICE.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- **Versión:** `1.11.0` (`versionCode = 16`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `11/11` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL` (`0` warnings Kotlin main, `:app:detekt` `0` incidencias, `:app:testDebugUnitTest` `46/46` pruebas reales/forenses/seguridad/WCAG AA/estudio directo `v1.11.0`/arquitectura `≤ 400` líneas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.11.0-R8-instalable.apk`: `22,299,067` bytes (`21.27 MB`) | SHA-256 `A5748D91E402F9722E99E2579EC4802812514EBDD9FF5BF8374D8E750C3801CA`.


---

## Registro de Cierre — Estudio Material 3, Borrador Vivo y Convertidor Universal `v1.12.0` (`Compilación 17`)

### Qué cambió y por qué
1. **Rediseño Material 3 Document Editor y diagnóstico automático al abrir la hoja (`DirectPageStudioDialog`, `DocumentSmartDiagnosis`):**
   - Eliminadas las dos barras horizontales recortadas de fuentes/tamaños y el formulario superior gigante de `v1.11.0`; ahora la hoja ocupa ~`85 %` del viewport con pellizco de zoom (`1×..3.5×`) y doble toque (`DirectStudioCanvas.kt`).
   - Al abrir una página, `DocumentSmartDiagnosis` analiza automáticamente los renglones, identifica la familia tipográfica dominante y su tamaño mediano en `pt`, preconfigura las herramientas de inmediato y muestra `SmartFontDiagnosisBanner` ofreciendo descargar la fuente original en 1 toque si es externa.
   - El texto se edita bajo demanda en `FloatingInlineTextEditorDialog` y todas las familias, tamaños `pt`, estilos, interlineados y opciones del corrector se organizan sin recortes con `FlowRow` dentro de `DirectStudioStyleBottomSheet` (`ModalBottomSheet` de `28 dp`).
2. **Anchos exactos de glifos en Rust (`pdf_font_meta.rs` + `pdf_layout.rs`):**
   - Los diccionarios `/Font` ahora extraen `/FirstChar` y `/Widths` reales (resolviendo referencias indirectas en `lopdf`), calculando el ancho exacto hasta la última letra de cada renglón para que el recuadro de selección no corte ~8 % antes en palabras anchas o mayúsculas.
3. **Sesión de Borrador Vivo, recuperación ante fallos y Deshacer/Rehacer binario real (`EditorWorkingDraftManager.kt`, `SaveAndConvertSheets.kt`):**
   - Resuelto el spam de copias intermedias (`_editado_resaltado_firmado.pdf`) en `Documentos`: al abrir el Editor PDF se inicia una sesión atómica en `filesDir/documents/.draft_session/active_working_draft.pdf` (confinada para Visor/OCR pero oculta en la lista principal) con pila binaria de hasta `8` instantáneas completas para Deshacer/Rehacer firmas, textos, correctores, imágenes y páginas.
   - Si el teléfono se apaga con cambios sin guardar, `RecoverableDraftBanner` permite reanudar o descartar la sesión al volver a abrir NextScan.
   - Al pulsar **«Guardar»**, `SaveOrExportDraftBottomSheet` ofrece: *Guardar sobre el original* (enviando la versión previa 30 días a Papelera), *Guardar como copia nueva…*, *Compartir PDF ahora* o *Convertir…*.
4. **Convertidor Universal 100 % Local (`PdfUniversalConverter.kt`, `OoxmlPackageWriters.kt`, `PdfExportAndPrintHelper.kt`):**
   - Conversión nativa sin internet y sin dependencias pesadas hacia **Word editable (`.docx`)** (párrafos agrupados con fuente, tamaño `w:sz`, negrita, cursiva, centrado y respaldo OCR en español), **Presentación panorámica HD (`.pptx` 16:9)** (árbol completo `presentation.xml` + `slideMaster1.xml` + `slideLayout1.xml` + `theme1.xml`), **Imágenes PNG `300 DPI` (`2480 px`) sin pérdida** (en Galería `Pictures/NextScan` o paquete `.zip`), **JPG** y **Markdown (`.md`)**.
5. **Resiliencia de red 100 % en español y ciclo de vida de memoria (`SecureGoogleFontGateway.kt`, `OfflineOcrEngine.kt`, `PdfFontCatalogManager.kt`):**
   - Añadido `ACCESS_NETWORK_STATE`, verificación previa de `ConnectivityManager`, `2` reintentos con *backoff* exponencial (`350 ms → 800 ms`) ante microcortes y `translateNetworkErrorToSpanish` para explicar en español claro bloqueos de Wi-Fi/cortafuegos MIUI sin filtrar jamás inglés técnico (`Unable to resolve host`).
   - `OfflineOcrEngine` mantiene `TessBaseAPI` caliente bajo `Mutex` con desalojo automático a los `30 s` de inactividad; `PdfFontCatalogManager` cachea `Typeface` en `LruCache(12)`; y tanto `MainActivity.onStop()` como `NextScanApplication.onTrimMemory()` liberan de inmediato motores nativos y cachés cuando el usuario sale de la app.

### Archivos afectados
- **Versión y manifiesto:** `version.properties` (`1.12.0` / `VERSION_CODE=17`), `rust/nextscan-core/Cargo.toml`, `app/src/main/AndroidManifest.xml`.
- **Rust modificados:** `rust/nextscan-core/src/pdf_font_meta.rs`, `rust/nextscan-core/src/pdf_layout.rs`, binarios `.so` en `app/src/main/jniLibs/`.
- **Kotlin nuevos:** `data/ocr/DocumentSmartDiagnosis.kt`, `data/storage/EditorWorkingDraftManager.kt`, `data/export/OoxmlPackageWriters.kt`, `data/export/PdfUniversalConverter.kt`, `ui/components/DirectStudioDialogs.kt`, `ui/components/SaveAndConvertSheets.kt`, `ui/components/LibraryTopHeader.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanProStudioAndConverterV112Test.kt`.
- **Kotlin modificados:** `data/fonts/SecureGoogleFontGateway.kt`, `data/fonts/PdfFontCatalogManager.kt`, `data/ocr/OfflineOcrEngine.kt`, `data/ocr/PageLayoutAnalyzer.kt`, `data/pdf/PdfExportAndPrintHelper.kt`, `ui/components/DirectStudioControls.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/DirectPageStudioDialog.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/EditorToolsBottomSheet.kt`, `ui/components/PdfEditorComponents.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/viewmodel/PdfEditorMutationResolver.kt`, `ui/viewmodel/NextScanViewModel.kt`, `NextScanApplication.kt`, `MainActivity.kt`, `NextScanRootHelpers.kt`, `NextScanRootScreen.kt`.
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Confinamiento canónico del borrador vivo (`filesDir/documents/.draft_session/`):** ubicar el borrador dentro de una subcarpeta oculta de `documents/` cumple `isPathConfinedToVault` para Visor HD, OCR y Convertidor sin aparecer en `listSavedDocuments()` (que filtra solo `f.isFile` en primer nivel).
- **OOXML nativo sobre `ZipOutputStream`:** evita añadir decenas de megabytes de Apache POI (incompatible y propenso a OOM en Android gama baja), produciendo paquetes `.docx` y `.pptx` ISO/IEC 29500 limpios en *streaming*.

### Estado actual del sistema
- **Versión:** `1.12.0` (`versionCode = 17`) — `C:\workspace\NextScan` · Repositorio `sthanfv/NextScan`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `11/11` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL` (`0` warnings Kotlin main, `:app:detekt` `0` incidencias, `:app:testDebugUnitTest` `50/50` pruebas reales/forenses/seguridad/WCAG AA/estudio M3 + borrador vivo + convertidor `v1.12.0`/arquitectura `≤ 400` líneas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.12.0-R8-instalable.apk`: `22,349,839` bytes (`21.31 MB`) | SHA-256 `B32CD905923C19E49451077F9EA0E94AE13272CF5502762ABA219AD969EF018C`.

---

## Registro de Cierre — Creación de PDFs desde Cero, Compositor Multi-Capa y Auditoría Integral `v1.13.0` (`Compilación 18`)

### Qué cambió y por qué
1. **Creación real de PDFs desde cero y punto de entrada unificado «Crear» (`CreateDocumentSheets.kt`, `PageComposerModels.kt`, `NextScanRootScreen.kt`, `NextScanRootHelpers.kt`):**
   - Reemplazado el FAB exclusivo «Escanear» y el botón redundante `+` de cabecera (`LibraryTopHeader.kt`) por un único FAB **«Crear»** (`btn_crear_menu`) con hoja modal Material 3 en dos pasos (`CreateActionBottomSheet`): menú inicial (*Nuevo PDF en blanco*, *Escanear con cámara*, *Importar archivo PDF*, *Importar fotos de galería*) y paso integrado de configuración (*título*, *carpeta*, formato *A4* / *Carta* / *Oficio*, orientación *Vertical* / *Horizontal* y *1..20* páginas iniciales) sin encadenar diálogos superpuestos, iniciando una sesión de borrador vivo nueva (`EditorWorkingDraftManager.startNewBlankSession`) que abre automáticamente el Compositor Visual Multi-Capa listo para escribir e insertar imágenes o firmas.
2. **Compositor Visual Multi-Capa sobre lienzo (`DirectPageStudioDialog.kt`, `DirectStudioCanvas.kt`, `ComposerLayerNode.kt`, `PageComposerToolbar.kt`, `PageComposerOverlaysHost.kt`):**
   - Evolucionado el estudio de 1 sola caja a un compositor libre de múltiples capas simultáneas (`TextBox` con alineación izquierda/centro/derecha, `ImageBox` vía `PickVisualMedia`, `SignatureBox` vía `SignaturePadDialog`, `HighlightBox`) con guías magnéticas de centrado, zoom calibrado (`dx / (w * canvasZoom)`), botón `+ Hoja` e historial local Deshacer/Rehacer de capas, conservando total retrocompatibilidad con *Tap-to-Edit* y `onConfirm(PdfRichTextBoxSpec)`.
3. **Paridad completa del motor local Kotlin + sincronización Rust (`LocalPdfVectorWriter.kt`, `LocalPdfStreamBuilder.kt`, `LocalPdfFallbackOperations.kt`, `AndroidLocalFallbackEngine.kt`, `pdf_text.rs`, `jni_annotate.rs`):**
   - Implementado escritor vectorial PDF 1.4 puro en Kotlin (`xref` exacto, fuentes Base-14 `WinAnsiEncoding` para español completo, `/DCTDecode`, `/SMask` alfa y `/ExtGState`) que cubre todas las operaciones PDF cuando no está empaquetado `libnextscan_core.so`, eliminando todos los bloqueos «requiere motor nativo».
   - Sincronizado el núcleo Rust (`build_blank_pdf_with_size` + `nativeBuildBlankPdfWithSize`, `Cargo.toml = 1.13.0`, cero `.unwrap()`/`.expect()`).
4. **Auditoría funcional, accesibilidad Material 3 (`≥ 48 dp`) y reorganización de herramientas (`EditorFloatingBar.kt`, `EditorToolsBottomSheet.kt`, `PdfDocumentOperations.kt`, `PdfEditorScreen.kt`, `DirectStudioControls.kt`, `PdfImageOverlayDialog.kt`, `PdfViewerOverlays.kt`, `SaveAndConvertSheets.kt`, `PdfUniversalConverter.kt`, `detekt.yml`):**
   - Corregida la pérdida de giros/reordenamientos pendientes antes de editar contenido mediante `readPdfMaterialized`, y endurecida la lectura de capa digital en `PdfUniversalConverter.kt` para PDFs pequeños (`≤ 4 MB`) ante picos transitorios de heap.
   - Añadida guardia `BackHandler` + diálogo de confirmación ante salida con cambios sin guardar en el Editor PDF, y omitido el envío innecesario a Papelera al guardar por primera vez un PDF nuevo.
   - Depurada la barra flotante del Editor a 5 botones accesibles `≥ 48 dp` (*Componer*, *Ver*, *Rotar*, *Página* con hoja de orden/duplicar/OCR y *Borrar*) y agrupada la hoja **«Herramientas»** en 3 bloques claros (*Diseñar y Anotar*, *Estructura de páginas* y *Optimizar, Convertir y Privacidad*).
   - Corregidos todos los objetivos táctiles `< 48 dp` (steppers de fuente, `CompactViewerOrbButton`, tiradores de redimensión con hit-box `48×48 dp`), eliminados operadores `!!` y código muerto (`encodePagesJson`, exclusión huérfana `NextToolsIcons.kt`).

### Archivos afectados
- **Versión y configuración:** `version.properties` (`1.13.0` / `VERSION_CODE=18`), `rust/nextscan-core/Cargo.toml`, `config/detekt/detekt.yml`.
- **Rust modificados:** `rust/nextscan-core/src/pdf_text.rs`, `rust/nextscan-core/src/lib.rs`, `rust/nextscan-core/src/jni_annotate.rs`.
- **Kotlin nuevos:** `domain/model/PageComposerModels.kt`, `data/pdf/LocalPdfVectorWriter.kt`, `data/pdf/LocalPdfStreamBuilder.kt`, `data/pdf/LocalPdfFallbackOperations.kt`, `ui/components/CreateDocumentSheets.kt`, `ui/components/PageComposerToolbar.kt`, `ui/components/PageComposerOverlaysHost.kt`, `ui/components/ComposerLayerNode.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanCreatorAndAuditV113Test.kt`.
- **Kotlin modificados:** `data/nativebridge/NativeScanEngine.kt`, `data/nativebridge/ResilientScanEngine.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/nativebridge/AndroidLocalFallbackEngine.kt`, `data/export/PdfUniversalConverter.kt`, `data/storage/EditorWorkingDraftManager.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/viewmodel/PdfEditorMutationResolver.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/components/DirectStudioControls.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/DirectPageStudioDialog.kt`, `ui/components/LibraryTopHeader.kt`, `ui/components/EditorFloatingBar.kt`, `ui/components/EditorToolsBottomSheet.kt`, `ui/components/SaveAndConvertSheets.kt`, `ui/components/PdfImageOverlayDialog.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/PdfEditorScreen.kt`, `NextScanRootHelpers.kt`, `NextScanRootScreen.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanEndToEndFlowTest.kt`.
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Modularización estricta `≤ 400` líneas:** se separaron `LocalPdfStreamBuilder.kt`, `ComposerLayerNode.kt`, `PageComposerToolbar.kt`, `PageComposerOverlaysHost.kt` y `RootCreateDocumentDialogsHost` para cumplir el límite arquitectónico en el 100 % de los archivos `.kt` y `.rs`.
- **Flujo de creación en una sola `ModalBottomSheet` de dos pasos:** evita encadenar un `ModalBottomSheet` con un `AlertDialog` en el mismo fotograma, mejorando la fluidez visual en pantallas compactas (`360 dp`) y eliminando colisiones de ventana.
- **Respaldo Kotlin híbrido con detección estructural `/MediaBox`:** permite ejecutar todas las pruebas JVM/Robolectric y garantizar operatividad total en equipos donde no exista librería `.so` compilada, conservando la máxima velocidad nativa en Rust al compilar con `cargo ndk`.

### Estado actual del sistema
- **Versión:** `1.13.0` (`versionCode = 18`).
- `./gradlew verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` 0 incidencias, `:app:testDebugUnitTest` **55/55 pruebas aprobadas** incluyendo `ArchitectureStandardsTest`, `GlassSkinStandardsTest`, `NextScanEndToEndFlowTest`, `NextScanVaultV110Test`, `NextScanProStudioAndConverterV112Test` y `NextScanCreatorAndAuditV113Test`, y `:app:lintDebug` 0 errores).
- `compile_applet`: ✅ compilación Android Debug exitosa.
- **Pendiente en equipo local con Rust/NDK al generar el APK Release final:** ejecutar `cargo clippy --all-targets -- -D warnings && cargo test` en `rust/nextscan-core` y recompilar los binarios `.so` con `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release` (la app ya opera al 100 % mientras tanto gracias al motor de respaldo puro Kotlin).

---

## Registro de Cierre — Auditoría Forense del Escáner y Modo Lote Continuo `v1.14.0` (`Compilación 19`)

### Qué cambió y por qué
1. **Auditoría forense y remediación de raíz del flujo de escaneo y compilación:**
   - **Pérdida silenciosa de capturas en ráfaga (`NextScanViewModel.kt`, `ScanBatchQueueCoordinator.kt`):** anteriormente `addImageBytesToScanBatch` usaba `launchBusyTask(..., queueIfBusy = false)` mientras el obturador se bloqueaba con `isBusy`, descartando disparos rápidos. Se implementó una cola FIFO secuencial no bloqueante (`Channel`, `MAX_PENDING_QUEUE = 12`, tope seguro `MAX_BATCH_PAGES = 50`) que procesa en segundo plano sin frenar el obturador y limpia temporales huérfanos secuencialmente al inicio del consumidor (sin condiciones de carrera con la primera captura).
   - **Bucle infinito de duplicados en autocaptura (`QuadStabilityTracker.kt`, `LiveQuadOverlay.kt`):** tras cumplir `cooldownMs`, la autocaptura volvía a disparar indefinidamente sobre la misma hoja inmóvil. Se incorporó `requireSceneChangeAfterTrigger` (`sceneChangeDelta = 0.09f` o retirada de hoja `null`) y aviso visual *«Cambia a la siguiente hoja…»*.
   - **Riesgos de estabilidad y fugas (`ScanBatchOperations.kt`, `ScannerScreen.kt`, `NextScanRootScreen.kt`):** añadida guardia explícita para Modo Cédula (`pages.size == 2` evitando `IndexOutOfBoundsException`), reescalado rápido directo en `resolvePageJpeg` para perfiles ligeros (con respaldo automático en el motor si el decodificador no aplica), limpieza determinista de archivos temporales al retomar o descartar hojas, `BackHandler` + diálogo de salida segura al abandonar el escáner con hojas sin guardar, y retorno automático a la revisión del lote tras inspeccionar una hoja individual.
   - **Accesibilidad Material 3 (`≥ 48 dp`) y pantallas compactas (`360 dp`):** corregidos los chips de filtro (`heightIn(min = 48.dp)` en `ScannerOverlayControls.kt`), añadidos `verticalScroll + imePadding()` en `ScannerBatchSheet.kt` y controles táctiles `≥ 48 dp` en `ScannerCameraComponents.kt` y `ScannerBatchFilmstripBar.kt`.
2. **Modo Lote Continuo (`v1.14.0`) para capturar y empaquetar múltiples hojas en un solo PDF sin fricción:**
   - **Captura veloz y enfoque táctil (`CameraHardwareProfile.kt`, `ScannerCameraComponents.kt`, `LiveQuadOverlay.kt`):** `ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY` cuando el Modo Lote está activo, toque para enfocar (`FocusMeteringAction`) con anillo visual en el visor, destello breve del obturador y vibración háptica (`HapticFeedbackType.LongPress`).
   - **HUD de ráfaga y tira viva (`ScannerOverlayControls.kt`, `ScannerBatchFilmstripBar.kt`, `ScannerScreen.kt`):** selector **«Lote / 1 pág.»** (`chip_modo_lote`), tira horizontal viva auto-desplazable (`tira_lote_vivo`) con miniaturas y espacios animados para fotos en cola, botón directo **«PDF (N)»** (`btn_lote_listo_pdf`) y banner dedicado de retoma en su lugar (`banner_retomar_pagina`).
   - **Revisión integral y empaquetado 1 toque (`ScannerBatchSheet.kt`, `ScannedPagePreviewDialog.kt`, `ScanBatchOperations.kt`):** botón **«+ Añadir hojas»**, rotación `90°` por hoja (`RotatePage90`), retoma en la posición exacta (`StartRetake`), barra **«Filtro a todas»** (`ApplyFilterToAll`), selector de carpeta destino, **«Vaciar lote»** y exportación multipágina directa **«Crear PDF (N)»**.

### Archivos afectados
- **Versión y configuración:** `version.properties` (`1.14.0` / `VERSION_CODE=19`), `rust/nextscan-core/Cargo.toml`.
- **Kotlin nuevos:** `ui/viewmodel/ScanBatchQueueCoordinator.kt`, `ui/components/ScannerBatchFilmstripBar.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanBatchScannerV114Test.kt`.
- **Kotlin modificados:** `core/CameraHardwareProfile.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/ScanBatchOperations.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/components/QuadStabilityTracker.kt`, `ui/components/LiveQuadOverlay.kt`, `ui/components/ScannerCameraComponents.kt`, `ui/components/ScannerOverlayControls.kt`, `ui/components/ScannerBatchSheet.kt`, `ui/components/ScannedPagePreviewDialog.kt`, `ui/screens/ScannerScreen.kt`, `NextScanRootHelpers.kt`, `NextScanRootScreen.kt`.
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Cola FIFO en `ScanBatchQueueCoordinator`:** separar el estado del sensor (`isSensorShooting` en `ScannerScreen`) del procesamiento óptico (`pendingBatchCaptures` / `Channel`) permite disparar en ráfaga continua sin perder fotos y, a la vez, mantiene `isBusy = pending > 0` para preservar total retrocompatibilidad con flujos y pruebas existentes.
- **Limpieza secuencial de borradores al arrancar el consumidor:** ejecutar `repository.clearDrafts()` como primer paso del bucle del canal garantiza cero carreras entre la limpieza de temporales huérfanos y una primera captura inmediata.
- **Modularización `≤ 400` líneas:** la extracción de `ScanBatchQueueCoordinator.kt`, `ScannerBatchFilmstripBar.kt` y `RootScannerTabContent` mantiene el 100 % de los archivos Kotlin y Rust bajo el límite arquitectónico.

### Estado actual del sistema
- **Versión:** `1.14.0` (`versionCode = 19`).
- `./gradlew verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` `0` incidencias, `0` warnings Kotlin main, `:app:testDebugUnitTest` **59/59 pruebas aprobadas** incluyendo `ArchitectureStandardsTest`, `GlassSkinStandardsTest`, `NextScanEndToEndFlowTest`, `NextScanSuiteV16Test`, `NextScanCreatorAndAuditV113Test` y `NextScanBatchScannerV114Test`, y `:app:lintDebug` `0` errores).
- `compile_applet`: ✅ Compilación Android Debug validada en el cierre de la entrega.

---

## Registro de Cierre — Auditoría y Optimización R8 / ProGuard (`v1.14.0`)

### Qué cambió y por qué
1. **Inspección binaria forense de `tesseract4android-4.9.0.aar` y frontera JNI Rust:**
   - Se comprobó que `tesseract4android-4.9.0.aar` **no incluye `proguard.txt` propio**, expone `47` símbolos JNI en `libtesseract.so` y `66` en `libleptonica.so`, e invoca el callback C++ `TessBaseAPI.onProgressValues(int, int, int, int, int, int, int, int, int)` desde `nativeClassInit()` vía `GetMethodID`.
   - Se comprobó que `NextScanNativeBridge` solo requiere preservar su nombre de clase, sus `26` métodos `native` y sus tipos de descriptor (`includedescriptorclasses`), y que `com.nextscan.app.domain.model.**` no usa reflexión (todo JSON usa `org.json.JSONObject`/`JSONArray` explícito).
2. **Optimización quirúrgica de `app/proguard-rules.pro`:**
   - Reemplazadas las retenciones amplias (`-keep class ... { *; }` sobre Tesseract, Leptonica, `NextScanNativeBridge` completo y `domain.model.**`) por `-keepclasseswithmembernames,includedescriptorclasses` sobre métodos `native`, regla dedicada `-keep,includedescriptorclasses` para `NextScanNativeBridge`, preservación explícita del callback JNI `TessBaseAPI.onProgressValues(int, int, int, int, int, int, int, int, int)` + tipos `ProgressValues`/`ProgressNotifier`, y `-keepattributes SourceFile,LineNumberTable` + `-renamesourcefileattribute SourceFile` para trazas seguras en producción.

### Archivos afectados
- **Modificados:** `app/proguard-rules.pro`, `MEMORY.md`.

### Estado actual del sistema
- `./gradlew verifyAll :app:minifyReleaseWithR8 --console=plain`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` `0` incidencias, `:app:testDebugUnitTest` **59/59 pruebas aprobadas**, `:app:lintDebug` `0` errores, `:app:minifyReleaseWithR8` limpio en 1 solo archivo DEX).
- **Verificación real sobre DEX Release minificado:** confirmada la preservación intacta de `NextScanNativeBridge` + sus métodos `native*`, `TessBaseAPI` + `nativeClassInit` + `onProgressValues` + `nativeGetHOCRText`, `ReadFile.nativeReadBitmap` y `Pix`, mientras que las clases no usadas (`AdaptiveMap`, `Skew`, `TessPdfRenderer`) y `domain.model.*` fueron podadas/ofuscadas correctamente por R8 Full Mode.

---

## Registro de Cierre — Endurecimiento de Concurrencia y Memoria del Motor OCR Tesseract4Android (`v1.14.0`)

### Qué cambió y por qué
1. **Protección nativa contra *Use-After-Free* y cancelación cooperativa real (`OfflineOcrEngine.kt`, `OcrNativeSession.kt`):**
   - `releaseWarmResources()` (invocado desde `MainActivity.onStop()` y `NextScanApplication.onTrimMemory()`) ya nunca invoca `recycle()` fuera de `warmMutex`: activa `releaseRequested`, señaliza `activeSessionRef?.stop()` sin bloquear el hilo principal y difiere `recycle()` dentro de `warmMutex` sobre `ocrDispatcher`.
   - `runCancellableNative()` lanza un centinela estructurado en `Dispatchers.Default` (`CoroutineStart.UNDISPATCHED` + `awaitCancellation()`) fuera del hilo serial de OCR para invocar `TessBaseAPI.stop()` en milisegundos ante cualquier cancelación de corrutina, propagando correctamente `CancellationException`.
   - Inicialización de `RealTesseractNativeSession` ajustada con `OEM_LSTM_ONLY` (con respaldo a `init` estándar), `PSM_AUTO`, `user_defined_dpi = 200` y `omp_thread_limit = 1` en baja RAM (`2` en estándar).
2. **Aislamiento de concurrencia y eliminación de interbloqueo reentrante (`OfflineOcrEngine.kt`, `PdfUniversalConverter.kt`, `PageLayoutAnalyzer.kt`):**
   - `OfflineOcrEngine` usa su propio dispatcher serial (`Dispatchers.Default.limitedParallelism(1)`) independiente de `ProcessingScheduler.cpuSemaphore`, eliminando el interbloqueo reentrante que ocurría en dispositivos `isLowRamTier` (`1` permiso CPU) cuando `PdfUniversalConverter` invocaba OCR dentro de `runCpuTask` y evitando inanición de cámara/exportación.
   - `ensureSpanishModelReady()` serializado con `modelInitMutex` para eliminar condiciones de carrera sobre `spa.traineddata.tmp`.
3. **Reducción 4× de RAM por página y sesión multipágina sin relecturas (`OcrImagePreprocessor.kt`, `VaultOcrIndexer.kt`, `VaultLibraryOperations.kt`, `NextScanApplication.kt`):**
   - `OcrImagePreprocessor.bitmapToGrayscaleBytes` convierte fila por fila (`IntArray(width)` en vez de `IntArray(w * h)`) a luminancia Rec.601 de `1 byte/píxel` (`TessBaseAPI.setImage(bytes, w, h, 1, w)`), con resolución adaptativa (`1100 px` en `isLowRamTier` o presión de heap `≥ 78 %`, `1400 px` estándar) y reciclaje inmediato del `Bitmap` antes de ejecutar Tesseract.
   - `OfflineOcrEngine.extractDocumentPages` abre `PdfRenderer` y lee la capa digital una sola vez por documento, reutiliza un único `Bitmap` mutable entre páginas y libera `warmSession` inmediatamente al finalizar el lote en equipos de baja RAM.
   - `PdfUniversalConverter` pasa `skipEmbeddedTextCheck = true` para evitar relecturas duplicadas de hasta `25 MB` por página.

### Archivos afectados
- **Kotlin nuevos:** `data/ocr/OcrImagePreprocessor.kt`, `data/ocr/OcrNativeSession.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanOcrConcurrencyAndMemoryTest.kt`.
- **Kotlin modificados:** `data/ocr/OfflineOcrEngine.kt`, `data/ocr/PageLayoutAnalyzer.kt`, `data/ocr/VaultOcrIndexer.kt`, `data/export/PdfUniversalConverter.kt`, `ui/viewmodel/VaultLibraryOperations.kt`, `NextScanApplication.kt`.
- **Documentación:** `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` `0` incidencias, `0` warnings Kotlin main, `:app:testDebugUnitTest` **63/63 pruebas aprobadas** incluyendo las `4` pruebas de concurrencia/cancelación/Use-After-Free/8-bit/baja RAM y `ArchitectureStandardsTest` `≤ 400` líneas, `:app:lintDebug` `0` errores).
- `./gradlew :app:minifyReleaseWithR8 --console=plain`: ✅ `BUILD SUCCESSFUL` con preservación verificada en DEX Release de `nativeSetImageBytes`, `nativeStop`, `nativeInitOem`, `nativeSetPageSegMode`, `nativeSetVariable`, `onProgressValues` y `nativeClassInit`.
- `compile_applet`: ✅ Compilación Android Debug validada en el cierre.

---

## Registro de Cierre — Formas Vectoriales, Sellos Rápidos con Orden Z, Arrastre Táctil y Selección Múltiple en Editor PDF `v1.15.0` (`Compilación 20`)

### Qué cambió y por qué
1. **Compositor Visual Vectorial (`PageComposerModels.kt`, `ComposerVectorLayerRenderers.kt`, `ComposerLayerNode.kt`, `ComposerShapeStampSheets.kt`, `PageComposerToolbar.kt`, `PageComposerOverlaysHost.kt`, `DirectPageStudioDialog.kt`):**
   - Añadidas dos nuevas capas vectoriales inmutables (`PageComposerLayer.ShapeBox` con 7 variantes `ComposerShapeKind`: rectángulo, círculo/óvalo, línea, flecha, marca `✓`, cruz `✗` y casilla marcada `☑`; y `PageComposerLayer.StampBox` con 5 preajustes en español `QuickStampPreset`: *APROBADO*, *CONFIDENCIAL*, *PAGADO*, *REVISADO*, *BORRADOR* + sello personalizado con fecha `dd/MM/yyyy` e inclinación `-12°` opcionales).
   - Galería Material 3 de 2 pestañas (*Formas y casillas* / *Sellos rápidos*) usando `Surface(onClick = ...)` accesible y hoja contextual de estilo (paleta calibrada, grosor de trazo `1..8 pt`, relleno suave translúcido, texto/fecha/inclinación).
   - Controles de profundidad Z-order (**Traer al frente** / **Enviar atrás**) integrados en la barra del compositor con historial local Deshacer/Rehacer y duplicado de formas/sellos.
2. **Paridad Vectorial 100 % Kotlin + Rust (`LocalPdfShapeOps.kt`, `LocalPdfVectorWriter.kt`, `NativeScanEngine.kt`, `AndroidLocalFallbackEngine.kt`, `NextScanNativeBridge.kt`, `ResilientScanEngine.kt`, `rust/nextscan-core/src/pdf_shapes.rs`, `lib.rs`, `jni_direct_edit.rs`, `engine_real_tests.rs`):**
   - Estampado puramente vectorial en PDF 1.4 (`re`, curvas Bézier `c` con `κ = 0.55228475`, trazos `m`/`l`/`S`, estado gráfico translúcido `/GSFill` y rotaciones `cm` con texto `WinAnsiEncoding`) sin rasterizar la página original.
   - `ResilientScanEngine.runWithNativeFallback` captura tanto lanzamientos directos como `Result.failure` de `UnsatisfiedLinkError` / `UnsupportedOperationException`, garantizando respaldo transparente en Kotlin puro si un APK usa un binario `.so` previo a recompilar Rust.
3. **Editor de Páginas con Reordenamiento por Arrastre y Selección Múltiple (`EditorGridDragSupport.kt`, `EditorMultiSelectBars.kt`, `PdfEditorDialogsHost.kt`, `PdfEditorComponents.kt`, `PdfEditorScreen.kt`, `NextScanUiState.kt`, `PdfDocumentOperations.kt`, `PdfEditorMutationResolver.kt`, `NextScanViewModel.kt`, `NextScanRootScreen.kt`):**
   - Reordenamiento táctil directo (*drag-and-drop* tras pulsación prolongada) con elevación visual (`scale = 1.04`, sombra `12 dp`), vibración háptica (`LongPress` / `TextHandleMove`), auto-scroll en bordes y confirmación atómica como un solo paso en Deshacer/Rehacer (`PdfEditorToolAction.ReorderPage`).
   - Modo de selección múltiple con cabecera contextual, contador, insignias numeradas (`1, 2, 3…`), botón *Todas/Ninguna*, `BackHandler` dedicado y barra flotante accesible (`≥ 48 dp`) para **Rotar 90°**, **Duplicar**, **Extraer páginas seleccionadas (incluso no contiguas) a un nuevo PDF** y **Borrar lote** protegiendo siempre al menos una página.
   - Extraído `PdfEditorDialogsHost.kt` para mantener `PdfEditorScreen.kt` (`≤ 400` líneas) limpio y modular.

### Archivos afectados
- **Kotlin nuevos:** `data/pdf/LocalPdfShapeOps.kt`, `ui/components/ComposerVectorLayerRenderers.kt`, `ui/components/ComposerShapeStampSheets.kt`, `ui/components/EditorGridDragSupport.kt`, `ui/components/EditorMultiSelectBars.kt`, `ui/components/PdfEditorDialogsHost.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanComposerAndEditorV115Test.kt`.
- **Kotlin modificados:** `domain/model/PageComposerModels.kt`, `data/pdf/LocalPdfVectorWriter.kt`, `data/nativebridge/NativeScanEngine.kt`, `data/nativebridge/AndroidLocalFallbackEngine.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/nativebridge/ResilientScanEngine.kt`, `ui/components/ComposerLayerNode.kt`, `ui/components/PageComposerToolbar.kt`, `ui/components/PageComposerOverlaysHost.kt`, `ui/components/DirectPageStudioDialog.kt`, `ui/components/PdfEditorComponents.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/PdfDocumentOperations.kt`, `ui/viewmodel/PdfEditorMutationResolver.kt`, `ui/viewmodel/NextScanViewModel.kt`, `NextScanRootScreen.kt`.
- **Rust:** `rust/nextscan-core/Cargo.toml`, `rust/nextscan-core/src/pdf_shapes.rs` (nuevo), `rust/nextscan-core/src/lib.rs`, `rust/nextscan-core/src/jni_direct_edit.rs`, `rust/nextscan-core/tests/engine_real_tests.rs`.
- **Versionado y documentación:** `version.properties` (`1.15.0` / `versionCode = 20`), `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Reuso de `reorderAndTransformPdf` para extracción no contigua:** evita duplicar código JNI/Kotlin y conserva las rotaciones pendientes de cada página seleccionada al generar el nuevo PDF `*_sel_Np`.
- **Separación de diálogos y reductor puro de lotes:** mantener `PdfEditorDialogsHost.kt` y `PdfEditorMutationResolver.applyBatchPageAction` preservó `NextScanViewModel.kt`, `PdfEditorMutationResolver.kt` y `PdfEditorScreen.kt` estrictamente bajo el límite arquitectónico de `400` líneas.
- **Protección bidireccional ante símbolos JNI nuevos:** envolver `primary()` en `try/catch` en `ResilientScanEngine.runWithNativeFallback` protege contra binarios nativos aún no recompilados con `cargo ndk`.

### Estado actual del sistema
- **Versión:** `1.15.0` (`versionCode = 20`).
- `cargo clippy --all-targets -- -D warnings && cargo test` (en `rust/nextscan-core`, tras ajustar `BEZIER_KAPPA = 0.552_284_8` en `pdf_shapes.rs`): ✅ `12/12` pruebas reales aprobadas, `0` warnings.
- `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release`: ✅ binarios `libnextscan_core.so` recompilados con soporte completo para `v1.13.0`–`v1.15.0`.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 12m 57s` (`:app:detekt` `0` incidencias, `0` warnings Kotlin main, `:app:testDebugUnitTest` **68/68 pruebas aprobadas** incluyendo `v1.15.0` y `ArchitectureStandardsTest` `≤ 400` líneas + sincronía de versión, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.15.0-R8-instalable.apk`: `22,500,703` bytes (`21.46 MB`) | SHA-256 `973E5A1AEF0D44D3FF6A40A7ADD429A341F315147B598379980AFC3E14F8800F`.

---

## Registro de Cierre — Pulido UX Integral, Margen Magnético de Impresión, Transición Cero-Parpadeo y Tipografía Guiada `v1.16.0` (`Compilación 21`)

### Qué cambió y por qué
1. **Guías magnéticas de margen seguro de impresión estilo Canva (`ComposerMagneticGuides.kt`, `DirectStudioCanvas.kt`, `DirectPageStudioDialog.kt`):**
   - Añadido marco guía azul suave (`MARGIN_X_NORM = 0.065f`, `MARGIN_Y_NORM = 0.055f`, umbral `SNAP_THRESHOLD_NORM = 0.014f`) con imantado suave en los 4 bordes y ejes centrales H/V tanto al arrastrar como al redimensionar.
   - El seguimiento usa coordenadas crudas acumuladas (`rawMoveX/Y`, `rawResizeW/H`) para que el elemento nunca quede atrapado en el margen y conserve libertad total hasta los bordes de la hoja.
2. **Transición cero-parpadeo Visor PDF → Editor PDF (`NextScanViewModel.kt`, `PdfEditorMutationResolver.kt`, `PdfViewerDialog.kt`):**
   - Eliminado el cierre prematuro (`onDismiss()`) del Visor antes de abrir el Editor.
   - `NextScanViewModel.openInEditor` puebla `editorPages` y cambia a `NextScanTab.EDITOR_PDF` de forma síncrona manteniendo `viewerRequest` visible sobre el Editor mientras la sesión de borrador protegido (`EditorWorkingDraftManager`) se prepara en `Dispatchers.IO`; tras un `yield()`, cierra el Visor suavemente revelando la cuadrícula ya montada (eliminando el «destello de bombillo»).
3. **Claridad visual del Compositor en pantallas `360 dp` (`PageComposerToolbar.kt`, `DirectStudioControls.kt`, `DirectPageStudioDialog.kt`, `PageComposerOverlaysHost.kt`):**
   - Renombrado el filtro ambiguo «Guías» a **«Renglones (N)»** con icono `Icons.AutoMirrored.Rounded.Segment` (0 advertencias de deprecación).
   - Reemplazados los iconos ambiguos de orden Z por botones claros etiquetados **«Atrás»** y **«Al frente»** con indicador `Capa X/Y` y altura táctil garantizada `≥ 48 dp` (`heightIn(min = 48.dp)`).
   - Rediseñado `SmartFontDiagnosisBanner` a 2 líneas completas sin truncar palabras (*«Detectada: «Fuente» · N pt»* / *«Usando equivalente local: …»*), incorporando `CircularProgressIndicator`, `LinearProgressIndicator`, aviso de estado en línea y un `SnackbarHost` interno dentro del diálogo a pantalla completa del Compositor para que ningún aviso quede detrás del diálogo.
4. **Catálogo de 10 fuentes populares sugeridas y progreso visible (`DirectStudioDialogs.kt`, `PageComposerOverlaysHost.kt`, `NextScanRootHelpers.kt`):**
   - `AddFontChoiceDialog` incorpora 10 familias populares de Google Fonts (*Montserrat, Roboto, Open Sans, Lato, Poppins, Inter, Merriweather, Lora, Playfair Display, Roboto Mono*) en una cuadrícula estable de 2 columnas (`Surface` accesibles `≥ 48 dp`, eliminando bucles de medición `FlowRow`/`WRAP_CONTENT` en `AlertDialog` con `DialogProperties(usePlatformDefaultWidth = false)`), insignia `✓ Instalada` y estado/progreso en vivo sin cerrar el diálogo prematuramente.
5. **Impacto estimado de CPU/GPU en Apariencia (`GlassTier.kt`, `VisualEffectsDialog.kt`):**
   - Añadido `GlassPreference.estimateImpactForDevice` con etiquetas de carga CPU/GPU y recomendación adaptada al hardware real en cada opción, más nota explícita aclarando que los efectos visuales solo actúan mientras NextScan está abierto en pantalla.
6. **Historial de versiones 100 % en español con tarjetas por categoría (`ChangelogHistoryDialog.kt`):**
   - Eliminado el anglicismo «Changelog» del título visible (**«Historial de versiones»**).
   - Notas agrupadas en tarjetas Material 3 con etiquetas e iconos por categoría (*Novedades*, *Diseño y experiencia*, *Seguridad y privacidad*, *Rendimiento*, *Estabilidad y correcciones*) y limpieza automática de nombres internos de archivos técnicos (`.kt`, `.rs`, etc.).

### Archivos afectados
- **Kotlin nuevos:** `ui/components/ComposerMagneticGuides.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanUxPolishV116Test.kt`.
- **Kotlin modificados:** `core/GlassTier.kt`, `ui/viewmodel/PdfEditorMutationResolver.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/PageComposerToolbar.kt`, `ui/components/DirectStudioControls.kt`, `ui/components/DirectStudioDialogs.kt`, `ui/components/DirectPageStudioDialog.kt`, `ui/components/PageComposerOverlaysHost.kt`, `ui/components/VisualEffectsDialog.kt`, `ui/components/ChangelogHistoryDialog.kt`, `NextScanRootHelpers.kt`.
- **Versionado y documentación:** `version.properties` (`1.16.0` / `versionCode = 21`), `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Cuadrícula estable de 2 columnas + ancho controlado en `AddFontChoiceDialog`:** las pruebas reales en Robolectric `360 dp` detectaron una oscilación de medición entre `FlowRow`/`verticalScroll` y el ancho `WRAP_CONTENT` por defecto de `AlertDialog`; usar `chunked(2)` + `DialogProperties(usePlatformDefaultWidth = false)` con `widthIn(max = 480.dp)` eliminó la oscilación y mejoró la legibilidad en pantallas compactas.
- **Montaje síncrono + preparación IO del borrador en `openInEditor`:** garantiza compatibilidad inmediata con la sesión de edición y pruebas E2E mientras protege visualmente la transición desde `PdfViewerDialog` con cero parpadeos.
- **Preservación de disciplina modular:** todos los archivos Kotlin en `app/src/main/kotlin/` y Rust en `rust/nextscan-core/src/` continúan estrictamente `≤ 400` líneas.

### Estado actual del sistema
- **Versión:** `1.16.0` (`versionCode = 21`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `12/12` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 10m 42s` (`:app:detekt` `0` incidencias, `0` warnings Kotlin main, `:app:testDebugUnitTest` **74/74 pruebas aprobadas** incluyendo las `6` nuevas de `NextScanUxPolishV116Test` y `ArchitectureStandardsTest`, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.16.0-R8-instalable.apk`: `22,518,303` bytes (`21.48 MB`) | SHA-256 `216C2D7B786D7B6E44C8FD69B53717FA2A0A8B96DA3B8D1607CCE5A501C4694A`.







---

## Registro de Cierre — Evolución `v1.17.0` (`Compilación 22`) — Redactor Multipágina tipo Word → PDF, Justificado Real y Corrección Crítica Wi-Fi/Fuentes

### Qué cambió y por qué
1. **Corrección crítica de descarga de fuentes en Modo Avión + Wi-Fi y equivalentes propietarios:**
   - `SecureGoogleFontGateway.kt`: se eliminó el bloqueo preventivo por `ConnectivityManager` antes de abrir el socket HTTPS, porque en Android con **Modo Avión + Wi-Fi 5 / VoWiFi** el estado del sistema puede arrojar falsos negativos aun con internet activo. Ahora intenta siempre HTTPS directo y consulta el estado de red solo como diagnóstico tras un `IOException` real.
   - `DirectPageStudioDialog.kt`: se eliminó el Snackbar duplicado cuando falla la descarga de fuente, dejando únicamente el aviso rojo limpio dentro del banner de diagnóstico.
   - `PdfFontCatalogManager.kt`: agregado mapeo de tipografías propietarias comerciales hacia sus equivalentes abiertos descargables en Google Fonts (`Verdana` → `Open Sans`, `Tahoma` → `PT Sans`, `Trebuchet` → `Fira Sans`, `Segoe UI` → `Open Sans`, `Palatino / Book Antiqua` → `EB Garamond`, `Century Gothic` → `Poppins`).
2. **Alineación completa (Izquierda, Centro, Derecha, Justificado `Tw`) y estilo en «Editar hoja»:**
   - `PageComposerModels.kt`, `LocalPdfVectorWriter.kt` y `ComposerLayerNode.kt`: incorporado `ComposerTextAlignment.JUSTIFY` con renderizado `TextAlign.Justify` en el lienzo Compose y operador vectorial `Tw` de espaciado entre palabras (restableciendo `0 Tw`) en PDF 1.4.
   - `DirectStudioDialogs.kt` y `PageComposerOverlaysHost.kt`: incorporados los 4 botones de alineación + Negrita y Cursiva directamente dentro de la burbuja `FloatingInlineTextEditorDialog`.
3. **Blindaje de estabilidad en oficina:**
   - `DirectPageStudioDialog.kt` y `DirectStudioDialogs.kt`: añadida la guardia `UnsavedComposerPageSwitchDialog` que evita perder cambios pendientes al cambiar de hoja dentro de «Editar hoja» (*Aplicar y cambiar* / *Descartar*).
   - `NextScanViewModel.kt`: agregado `draftInitJob` en `openInEditor` y esperado en `launchBusyTask` para evitar condiciones de carrera al editar inmediatamente PDFs pesados (`20..40 MB`).
4. **Menús y lenguaje simplificados para oficina:**
   - `EditorFloatingBar.kt` y `EditorToolsBottomSheet.kt`: renombrado *«Componer»* → **«Editar hoja»** y reorganizada la primera sección en acciones claras (*Editar hoja*, *Firmar rápido*, *Extraer texto*, *atajos rápidos*).
5. **Redactor Profesional de Documentos Multipágina tipo Word → PDF (`100 % offline`):**
   - `RichDocumentModels.kt`, `RichDocumentPdfCompiler.kt`, `RichDocumentPdfPrimitives.kt`, `RichDocumentDraftStore.kt`: motor completo de paginación vectorial PDF 1.4 (`1..N` páginas) con títulos H1–H3 anti-huérfanos, párrafos con las 4 alineaciones (incluido justificado `Tw`), negrita/cursiva/subrayado vectorial, sangría e interlineado, listas con viñetas/numeradas, tablas vectoriales con cabeceras sombreadas repetidas entre hojas, recuadros destacados, saltos manuales, bloque de firma manuscrita (`/SMask`), márgenes profesionales (*Normal*, *Estrecho*, *Amplio*, *Jurídico*), encabezados/pies con `Página X de Y`, 4 plantillas (*En blanco*, *Carta / Oficio*, *Informe con tabla*, *Escrito jurídico*) y autoguardado atómico local.
   - `RichDocumentWriterDialog.kt`, `RichDocumentBlockEditors.kt`, `RichDocumentBlockEditorSheet.kt`, `RichDocPageSetupSheet.kt`, `CreateDocumentSheets.kt`, `VaultLibraryOperations.kt`, `NextScanUiState.kt`, `NextScanRootScreen.kt`, `NextScanRootHelpers.kt`: acceso destacado desde **«Crear → Redactar documento (tipo Word → PDF)»**, vista previa en vivo, reordenamiento/duplicación de bloques, 20 pasos de Deshacer/Rehacer y guardado atómico en bóveda abriendo el resultado en el Visor HD.

### Decisiones técnicas tomadas
- **Compilador vectorial modular `≤ 400` líneas:** se separaron las primitivas vectoriales (`RichDocumentPdfPrimitives.kt`, `239` líneas) del orquestador de paginación (`RichDocumentPdfCompiler.kt`, `276` líneas), y las hojas de edición (`RichDocumentBlockEditors.kt`, `RichDocumentBlockEditorSheet.kt`, `RichDocPageSetupSheet.kt`), cumpliendo al 100 % la regla arquitectónica `≤ 400` líneas en todo el repositorio.
- **Sin dependencias de terceros adicionales ni permisos nuevos:** todo el compilador multipágina reutiliza `LocalPdfStreamBuilder` y `DocumentSecurityValidator`, manteniendo el tamaño del APK y la privacidad 100 % local intactos.

### Estado actual del sistema
- **Versión:** `1.17.0` (`versionCode = 22`) sincronizada en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `README.md` y `ARCHITECTURE.md`.
- `./gradlew verifyAll --console=plain`: ✅ **BUILD SUCCESSFUL** (`80/80` pruebas aprobadas incluyendo `NextScanRichWriterAndOfficeV117Test` y `ArchitectureStandardsTest`, `0` incidencias Detekt, `0` advertencias Kotlin `main`, `0` errores Android Lint).

---

## Registro de Cierre — Auditoría Forense y Pulido Profundo de Herramientas `v1.17.1` (`Compilación 23`)

### Qué cambió y por qué
1. **Auditoría forense integral y remediación sobre el código `v1.17.0`:**
   - **Paridad real de alineación entre Kotlin y motor nativo (`DirectEditModels.kt`, `PageComposerModels.kt`, `LocalPdfFallbackOperations.kt`, `ResilientScanEngine.kt`):** al guardar texto con alineación `CENTER`, `RIGHT` o `JUSTIFY`, el puente nativo Rust anterior solo soportaba izquierda; ahora `PdfRichTextBoxSpec` transporta `alignment` y `ResilientScanEngine` enruta automáticamente hacia el compilador vectorial Android cuando existe alineación no-izquierda, evitando pérdida silenciosa de formato.
   - **Endurecimiento del almacén de borradores (`RichDocumentDraftStore.kt`):** tope de lectura `1.5 MB`, confinamiento canónico dentro de `filesDir/documents/`, límites defensivos (`120` bloques, `80` ítems por lista, `8` columnas y `200` filas por tabla), rechazo de `NaN`/infinitos, enmascarado RGB (`0xFFFFFF`), limpieza de caracteres de control y saneamiento de carpetas con `VaultMetadataStore.sanitizeFolderName`.
   - **Protección contra desbordamiento, bucles infinitos y pérdida de firma (`LocalPdfStreamBuilder.kt`, `RichDocumentPdfPrimitives.kt`, `RichDocumentPdfCompiler.kt`, `RichDocumentWriterDialog.kt`):** partición segura de tokens indivisibles largos (radicados/URLs/correos) dentro de celdas/márgenes, tabla WinAnsi española completada (`…`, `‰`, `‹`, `›`, `™`), guarda anti-bucle infinito en tablas (`topStartY` + `isAtTopOfPage` + tope de `24` líneas por celda), paginación limpia de recuadros destacados largos, tope de `120` páginas compiladas, rechazo claro de borradores sin contenido visible y restauración fiel de la firma manuscrita guardada al reabrir borradores.
2. **Pulido profundo de herramientas de oficina (Redactor y «Editar hoja»):**
   - **Redactor multipágina (`RichDocumentModels.kt`, `RichDocumentBlockEditors.kt`, `RichDocumentBlockEditorSheet.kt`, `RichDocumentWriterDialog.kt`):** paleta de 6 tintas corporativas accesible (`≥ 48 dp`) para títulos, párrafos, tablas y recuadros; estimación en vivo de páginas (`~N pág.`); franjas interactivas de encabezado y pie de página directamente en el lienzo; chip rápido `+ Fecha` en párrafos; selector de filas alternas (cebra) y etiquetas `Fila N` en tablas; acción *«Limpiar»* con diálogo de confirmación y soporte de botón físico atrás (`BackHandler`).
   - **«Editar hoja» y menú de herramientas (`DirectStudioControls.kt`, `EditorToolsBottomSheet.kt`):** banner de diagnóstico tipográfico aclarado cuando la fuente detectada es propietaria y su equivalente descargable difiere (p. ej. `Verdana` → `Open Sans`); agregados *Azul marino* y *Verde* en los estilos de texto rápido; reorganizado el panel inferior de herramientas PDF en tarjetas Material 3 agrupadas por flujo de trabajo (*Editar esta hoja*, *Estructura de páginas*, *Optimizar y convertir*, *Privacidad*).
3. **Pruebas forenses PoC y trazabilidad:**
   - Añadida la suite `NextScanForensicV1171Test.kt` con `5` pruebas reales que reproducen y validan todas las correcciones de seguridad, estabilidad, paridad de alineación y pulido UI en `360 dp`.
   - Generado el informe de auditoría y verificación `walkthrough.md`.

### Archivos afectados
- **Kotlin modificados:** `domain/model/DirectEditModels.kt`, `domain/model/PageComposerModels.kt`, `domain/model/RichDocumentModels.kt`, `data/pdf/LocalPdfFallbackOperations.kt`, `data/pdf/LocalPdfStreamBuilder.kt`, `data/pdf/RichDocumentPdfPrimitives.kt`, `data/pdf/RichDocumentPdfCompiler.kt`, `data/nativebridge/ResilientScanEngine.kt`, `data/storage/RichDocumentDraftStore.kt`, `ui/components/RichDocumentBlockEditors.kt`, `ui/components/RichDocumentBlockEditorSheet.kt`, `ui/components/DirectStudioControls.kt`, `ui/components/EditorToolsBottomSheet.kt`, `ui/screens/RichDocumentWriterDialog.kt`.
- **Pruebas nuevas:** `app/src/test/kotlin/com/nextscan/app/NextScanForensicV1171Test.kt`.
- **Versionado y documentación:** `version.properties` (`1.17.1` / `versionCode = 23`), `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Enrutamiento de alineación en `ResilientScanEngine`:** preserva compatibilidad binaria inmediata con las bibliotecas `.so` existentes sin degradar la alineación en dispositivos reales mientras el flujo vectorial Kotlin escribe `Tw` y alineaciones completas.
- **Tarjeta dedicada de *Privacidad* en `EditorToolsBottomSheet`:** mejora la claridad visual del panel inferior y asegura un margen inferior libre consistente por encima de la barra de navegación del sistema.
- **Disciplina modular mantenida:** todos los archivos fuente Kotlin y Rust permanecen estrictamente `≤ 400` líneas (`RichDocumentBlockEditors.kt` compactado a `387` líneas, `RichDocumentWriterDialog.kt` en `399` líneas).

### Estado actual del sistema
- **Versión:** `1.17.1` (`versionCode = 23`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `12/12` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 14m 27s` (`85/85` pruebas aprobadas incluyendo `NextScanForensicV1171Test` y `ArchitectureStandardsTest`, `0` incidencias Detekt, `0` advertencias Kotlin `main`, `0` errores Android Lint, R8 Full Mode limpio).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.17.1-R8-instalable.apk`: `22,585,935` bytes (`21.54 MB`) | SHA-256 `88034CDA56BD75FB36E0F7F0AE79E2FF5A3CEF31A257918E6B5E113273E7256D`.

---

## Registro de Cierre — Parche `v1.17.2` (`Compilación 24`) — Autoajuste de Textos Largos y Diagnóstico de Red por UID

### Qué cambió y por qué
1. **Diagnóstico real en dispositivo físico (`583dcc77` / `M2101K6R`):**
   - Al inspeccionar el equipo con `adb -s 583dcc77 shell dumpsys netpolicy`, se comprobó que Android mantiene `Restricted networking mode: true` con `UID=10403 policy=262144 (REJECT_ALL)` específicamente para `com.nextscan.app`, bloqueando la salida de red de NextScan pese a tener Wi-Fi conectado.
   - `SecureGoogleFontGateway.kt`: actualizado el mensaje de `checkSystemNetworkAvailable` para explicar explícitamente cuándo Android/MIUI restringe la red por aplicación.
2. **Autoajuste inteligente de cajas de texto largo en «Editar hoja»:**
   - `PageComposerOverlaysHost.kt`: añadido `autoFitTextBoxToContent`, invocado al aplicar texto (`onApplyText` / `onApplyFormatted`), cambiar tamaño (`onChangeFontSizePt`), negrita o interlineado, expandiendo automáticamente ancho y alto dentro de la hoja para evitar recortes.
   - `ComposerLayerNode.kt`: sustituido el alto fijo de `TextBox` por `width(boxW).heightIn(min = boxH)` para que el lienzo nunca corte líneas en vista previa.
   - `DirectStudioDialogs.kt`: ampliado el límite del campo de texto a `2400` caracteres (`maxLines = 9`) en sincronía con `LocalPdfVectorWriter.kt`.
   - `NextScanForensicV1171Test.kt`: añadida la prueba `poc6AutoFitCajaTextoLargoExpandeAlturaYAnchoSinRecortar`.

### Estado actual del sistema
- **Versión:** `1.17.2` (`versionCode = 24`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 10m 33s` (`86/86` pruebas aprobadas incluyendo `poc6` y `ArchitectureStandardsTest`, `0` incidencias Detekt, `0` errores Android Lint, R8 Full Mode limpio).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v1.17.2-R8-instalable.apk`: `22,602,691` bytes (`21.56 MB`) | SHA-256 `BD95C48FFBA15654A8F9F6B0B520DBBE155130E303E678FF2C47AEA9598129EC`.

---

## Registro de Cierre — Lanzamiento Mayor `v2.0.0` (`Compilación 25`) — Los 7 Pilares Completos

### Qué cambió y por qué
1. **Detección de bordes real con gradiente Sobel 3×3 y casco convexo de 4 esquinas (`edge_detector.rs`, `live_scan.rs`, `geometry.rs`, `SobelEdgeDetector.kt`):**
   - Sustituyó la caja rectangular simple por suavizado gaussiano 3×3, magnitud Sobel (`|Gx| + |Gy|`), umbral adaptativo por percentil 86, cadena monótona de Andrew (casco convexo) y selección de 4 esquinas en Rust y con paridad completa en Kotlin, sin añadir librerías pesadas ni aumentar el tamaño del APK.
2. **PDF buscable con capa OCR invisible `3 Tr` (`HocrWordParser.kt`, `SearchablePdfComposer.kt`, `LocalPdfV2Operations.kt`, `pdf_searchable_redact.rs`, `ScannerBatchSheet.kt`, `EditorToolsBottomSheet.kt`, `DocumentLibraryComponents.kt`):**
   - Implementó parseo hOCR de palabras normalizadas e incrustación de capa invisible (`3 Tr`) tanto opcionalmente al compilar un lote en el Escáner como bajo demanda en el Editor y el menú de Biblioteca, actualizando además el índice OCR de búsqueda de la bóveda.
3. **Cifrado/descifrado AES-128 (`/V 4 /R 4 /AESV2`) y Modo de Lectura Segura (`PdfCryptoCodec.kt`, `PdfRawObjectCodec.kt`, `PdfPasswordCryptoEngine.kt`, `PdfSecurityClassifier.kt`, `LocalPdfSanitizer.kt`, `PdfSecurityDialogs.kt`, `V2SecurityAndOcrOperations.kt`):**
   - Desbloqueo en memoria de PDFs protegidos por contraseña (limpiando `CharArray` al finalizar), exportación cifrada AES-128 vía SAF, y clasificación granular que ofrece Modo de Lectura Segura para formularios con `/JS`, `/AA` o `/XFA` (neutralizando disparadores activos e informando claramente el bloqueo del archivo original), manteniendo rechazo definitivo contra amenazas críticas (`/Launch`, `/SubmitForm`, `/RichMedia`).
4. **Censura destructiva irreversible (`LocalPdfV2Operations.kt`, `pdf_searchable_redact.rs`, `PdfSecurityDialogs.kt`):**
   - Elimina físicamente operadores de texto reales bajo el rectángulo seleccionado y quema un bloque negro opaco (`0 0 0 rg`), con diálogo de advertencia y selección de franja.
5. **Soporte bilingüe Español / Inglés y Gestor de diccionarios OCR offline (`AppLanguagePreferences.kt`, `NextScanI18n.kt`, `values-en/strings.xml`, `OcrLanguageManager.kt`, `LanguageAndOcrSheets.kt`, `VisualEffectsDialog.kt`, `OfflineOcrEngine.kt`):**
   - Selector en vivo ES / EN / Sistema en Ajustes (`localeFilters += listOf("es", "en")`) y gestor local de archivos `.traineddata` vía SAF con validación de cabecera binaria, límite 25 MB, protección de `spa` y soporte multi-idioma (`spa+eng`) en `OfflineOcrEngine`.
6. **Paridad nativa Rust de alineación vectorial y deduplicación TrueType (`pdf_truetype.rs`, `pdf_direct_edit.rs`, `jni_direct_edit.rs`, `jni_v2.rs`, `NativeScanEngine.kt`, `NextScanNativeBridge.kt`, `ResilientScanEngine.kt`):**
   - Añadió alineación `CENTER`/`RIGHT`/`JUSTIFY` (`Tw`) con ancho métrico real vía `ttf-parser` y deduplicación FNV-1a de streams `/FontFile2`, gobernado por la propiedad de capacidad `supportsNativeTextAlignment` para mantener retrocompatibilidad con pruebas v1.17.1.
7. **Convertidor Office profesional (`DocxTableAndImageWriter.kt`, `PptxThemeTemplateWriter.kt`, `OoxmlPackageWriters.kt`, `PdfUniversalConverter.kt`):**
   - Detecta tablas alineadas y genera `<w:tbl>` nativo en `.docx`, inserta `<w:drawing>` (`word/media/pageN.jpg`) de respaldo en hojas escaneadas sin texto OCR y añade notas del orador editables (`ppt/notesSlides/notesSlideN.xml`) en `.pptx`.

### Archivos afectados
- **Rust nuevos/modificados:** `rust/nextscan-core/Cargo.toml`, `src/lib.rs`, `src/edge_detector.rs`, `src/live_scan.rs`, `src/geometry.rs`, `src/pdf_truetype.rs`, `src/pdf_direct_edit.rs`, `src/pdf_searchable_redact.rs`, `src/jni_direct_edit.rs`, `src/jni_v2.rs`, `tests/engine_real_tests.rs`.
- **Kotlin nuevos:** `domain/model/PdfV2Models.kt`, `core/SobelEdgeDetector.kt`, `core/PdfSecurityClassifier.kt`, `core/AppLanguagePreferences.kt`, `data/ocr/HocrWordParser.kt`, `data/ocr/OcrLanguageManager.kt`, `data/pdf/PdfCryptoCodec.kt`, `data/pdf/PdfRawObjectCodec.kt`, `data/pdf/PdfPasswordCryptoEngine.kt`, `data/pdf/LocalPdfSanitizer.kt`, `data/pdf/LocalPdfV2Operations.kt`, `data/pdf/SearchablePdfComposer.kt`, `data/export/DocxTableAndImageWriter.kt`, `data/export/PptxThemeTemplateWriter.kt`, `ui/theme/NextScanI18n.kt`, `ui/components/PdfSecurityDialogs.kt`, `ui/components/LanguageAndOcrSheets.kt`, `ui/viewmodel/V2SecurityAndOcrOperations.kt`, `NextScanV2DialogsHost.kt`.
- **Kotlin y recursos modificados:** `app/build.gradle.kts`, `res/values/strings.xml`, `res/values-en/strings.xml`, `NextScanApplication.kt`, `MainActivity.kt`, `NextScanRootScreen.kt`, `NextScanRootHelpers.kt`, `data/nativebridge/*`, `data/ocr/OfflineOcrEngine.kt`, `data/export/OoxmlPackageWriters.kt`, `data/export/PdfUniversalConverter.kt`, `data/storage/DocumentVaultRepository.kt`, `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/components/ScannerBatchSheet.kt`, `ui/components/EditorToolsBottomSheet.kt`, `ui/components/PdfEditorComponents.kt`, `ui/components/VisualEffectsDialog.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/screens/ScannerScreen.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/screens/DocumentsLibraryScreen.kt`.
- **Pruebas nuevas:** `app/src/test/kotlin/com/nextscan/app/NextScanV200CoreAndCryptoTest.kt` (`8` pruebas) y `app/src/test/kotlin/com/nextscan/app/NextScanV200UiAndE2ETest.kt` (`6` pruebas E2E en `360 dp`).
- **Versionado y documentación:** `version.properties` (`2.0.0` / `25`), `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idéntico byte a byte), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Estabilidad de `AlertDialog` en `360 dp`:** se eliminó `.imePadding()` del contenedor externo de `AlertDialog` y se aplicó `DialogProperties(usePlatformDefaultWidth = false)` + `fillMaxWidth(0.94f).widthIn(max = 480.dp)` + `.size(48.dp)` en los botones de visibilidad de contraseña, evitando bucles de medición y garantizando objetivos táctiles `≥ 48 dp`.
- **Estado `isBusy` síncrono en `launchBusyTask`:** se conservó la marca síncrona antes de `viewModelScope.launch` para evitar condiciones de carrera con `draftInitJob` al guardar ediciones inmediatas.
- **Seguridad defensiva compatible con Modo Seguro:** cuando un PDF con `/JS` o `/XFA` es retenido para Modo de Lectura Segura, nunca entra en la bóveda y emite un aviso explícito de bloqueo por código activo antes de que el usuario decida abrir una copia saneada.
- **Disciplina modular:** todos los archivos fuente `.kt` y `.rs` respetan estrictamente el límite `≤ 400` líneas (validado por `ArchitectureStandardsTest`).

### Estado actual del sistema
- **Versión:** `2.0.0` (`versionCode = 25`).
- `./gradlew verifyAll --console=plain`: ✅ **BUILD SUCCESSFUL** (`:app:detekt` `0` incidencias, `0` advertencias Kotlin `main`, `:app:testDebugUnitTest` **100/100 pruebas aprobadas** incluyendo las `14` nuevas pruebas `v2.0.0` y `ArchitectureStandardsTest`, `:app:lintDebug` `0` errores).
- `compile_applet`: ✅ Compilación Android verificada con éxito.
- **Nota sobre toolchain nativo Rust:** el contenedor cloud actual no incluye `cargo`/`rustc`/`cargo-ndk`; todos los archivos `.rs` fueron auditados estáticamente por `ArchitectureStandardsTest` (`≤ 400` líneas, `0` `.unwrap()`/`.expect()`, versión `2.0.0`) y quedan listos para ejecutar `cargo test`, `cargo clippy -- -D warnings` y `cargo ndk` en un entorno con Rust NDK.

---

## Registro de Cierre — Remediación Forense Integral de Seguridad y QA `v2.0.1` (`Compilación 26`)

### Qué cambió y por qué
Se remediaron los **12 hallazgos (`H-01` a `H-12`)** detectados en la auditoría ética y forense de seguridad/QA sobre `v2.0.0`:
1. **`H-01` (Crítica — Fuga de datos censurados vía Undo binario e índice OCR):**
   - `EditorWorkingDraftManager.kt`: añadido `recordIrreversibleBinaryEdit(...)` que invoca `clearSnapshotsInternal()` eliminando físicamente todos los snapshots `undo_*.pdf` y `redo_*.pdf`.
   - `V2SecurityAndOcrOperations.kt`: `applyDestructiveRedaction` ahora utiliza `recordIrreversibleBinaryEdit` y purga `doc.id`, `sourceDoc.id` y `entry.id` en `repository.ocrIndexStore`.
2. **`H-02` y `H-07` (Crítica / Alta — Bypass léxico PDF por `% stream\n`/`(stream\n)`/`/ObjStm` y archivos `> 45 MB`):**
   - Creado `core/PdfDictionaryTokenScanner.kt` (tiempo lineal `O(n)`): respeta comentarios `%...`, cadenas literales `(...)` y cierres reales `>>` antes de `stream`; descomprime e inspecciona de forma acotada (`16 MB`, anti-zip-bomb, *fail-closed* y sin bucle infinito en `inflateBounded`) los flujos `/ObjStm` PDF 1.5+; añade `scanFileStreaming` para analizar archivos grandes (`> 45 MB` hasta `180 MB`) sin omitir validación ni disparar picos de RAM.
   - Actualizados `DocumentSecurityValidator.kt`, `PdfSecurityClassifier.kt` y `LocalPdfSanitizer.kt` (protección contra `>` dentro de literales en `skipBalancedDict`/`skipBalancedArray` y re-escaneo post-saneamiento *fail-closed*).
3. **`H-03` (Crítica — Censura digital en `/FlateDecode`, multilínea y matriz CTM):**
   - `LocalPdfV2Operations.kt`: descomprime streams `/FlateDecode`, falla cerrado ante filtros no verificables y rastrea `tx`/`ty`/`leading` con estado a través de `BT`/`TL`/`Td`/`TD`/`Tm`/`T*`.
   - `rust/nextscan-core/src/pdf_searchable_redact.rs`: añadida pila gráfica CTM (`q`/`Q`/`cm` + `multiply_ctm`, `379` líneas, `0` `.unwrap()`/`.expect()`).
4. **`H-04` (Crítica — Botón muerto «Abrir en modo seguro»):**
   - `PdfSecurityDialogs.kt`: eliminada la llamada prematura `onDismiss()` antes de `onConfirmSafeOpen()` en `PdfSafeReadConfirmSheet`, incorporando guarda `isBusy`/`submitted`.
5. **`H-05` (Alta — Gracia biométrica indefinida y árbol Compose montado bajo bloqueo):**
   - `MainActivity.kt`: reemplazada la bandera booleana indefinida por ventana efímera de `45 s` (`SYSTEM_PICKER_GRACE_MS` + `shouldSuppressRelock`), reiniciada en `onResume`/`onStop`, y **desmontaje total de `NextScanRootScreen` mientras `!isVaultUnlocked`**.
   - `BiometricLockGate.kt`: añadido `BackHandler(enabled = true) {}`, objetivos `≥ 48 dp` y cadenas bilingües `nextScanStrings()`.
6. **`H-06` (Alta — Contraseñas PDF en `String` inmutable y colisión Unicode):**
   - `PdfPasswordCryptoEngine.kt`: `encodePdfPasswordStrict` con `CharsetEncoder` (`ISO_8859_1`, `CodingErrorAction.REPORT`) directo sobre `CharBuffer.wrap(passwordChars)` sin crear `String` en heap, borrando `ByteBuffer`, `pwdBytes` y `passwordChars` en `finally`.
   - `PdfSecurityDialogs.kt`: añadido `DisposableEffect` para vaciar estado de contraseña al salir del diálogo.
7. **`H-08` (Alta — Estado transitorio SAF perdido al rotar y `CharArray` sin limpiar):**
   - Creado `ui/viewmodel/SafExportStagingHolder.kt`, expuesto desde `NextScanViewModel.kt` (`safStaging`, limpiado en `onCleared()`) y conectado en `NextScanV2DialogsHost.kt` y `NextScanRootHelpers.kt`.
8. **`H-09` (Alta — Falta `data_extraction_rules.xml` y `fullBackupContent="false"`):**
   - Creado `app/src/main/res/xml/data_extraction_rules.xml` excluyendo todos los dominios en `<cloud-backup>` y `<device-transfer>`, enlazado en `AndroidManifest.xml`.
9. **`H-10` (Alta — Logs debug en release y verificación de `.so` en release):**
   - `app/proguard-rules.pro`: añadido `-assumenosideeffects class android.util.Log` (`v/d/i/isLoggable`) y actualizado comentario JNI (31 métodos).
   - `app/build.gradle.kts`: registrada tarea Gradle `verifyNativeLibsPresentForRelease`.
10. **`H-11` (Media — Portapapeles OCR y `FileProvider` exponiendo `filesDir/documents/`):**
    - `OcrResultDialog.kt`: `copyOcrTextSecurely` marca `ClipDescription.EXTRA_IS_SENSITIVE = true` en API 33+.
    - Creado `data/storage/SharedPdfCacheHelper.kt` (`cacheDir/shared_docs/` con purga de temporales), integrado en `DocumentVaultRepository.kt` y eliminado `<files-path path="documents/" />` de `file_paths.xml`.
11. **`H-12` (Media — Doble clic en diálogos críticos e i18n parcial):**
    - Guardas `isBusy`/`submitted` en `PdfSecurityDialogs.kt` y expansión de `NextScanI18n.kt` integrada en Biblioteca, Editor, Biometría, OCR y diálogos de seguridad.

### Archivos afectados
- **Nuevos:** `core/PdfDictionaryTokenScanner.kt`, `data/storage/SharedPdfCacheHelper.kt`, `ui/viewmodel/SafExportStagingHolder.kt`, `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/test/kotlin/com/nextscan/app/NextScanAuditHardeningTest.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanAuditHardeningUiTest.kt`.
- **Modificados (código y recursos):** `MainActivity.kt`, `NextScanRootScreen.kt`, `NextScanRootHelpers.kt`, `NextScanV2DialogsHost.kt`, `core/DocumentSecurityValidator.kt`, `core/PdfSecurityClassifier.kt`, `data/pdf/LocalPdfSanitizer.kt`, `data/pdf/LocalPdfV2Operations.kt`, `data/pdf/PdfPasswordCryptoEngine.kt`, `data/storage/EditorWorkingDraftManager.kt`, `data/storage/DocumentVaultRepository.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/viewmodel/V2SecurityAndOcrOperations.kt`, `ui/theme/NextScanI18n.kt`, `ui/components/PdfSecurityDialogs.kt`, `ui/components/BiometricLockGate.kt`, `ui/components/OcrResultDialog.kt`, `ui/components/LibraryTopHeader.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/PdfEditorComponents.kt`, `rust/nextscan-core/src/pdf_searchable_redact.rs`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/file_paths.xml`, `app/proguard-rules.pro`, `app/build.gradle.kts`, `app/src/test/kotlin/com/nextscan/app/ArchitectureStandardsTest.kt`.
- **Versionado y documentación sincronizada:** `version.properties` (`2.0.1` / `VERSION_CODE=26`), `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idéntico), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- **Versión:** `2.0.1` (`versionCode = 26`).
- **Correcciones reales detectadas en auditoría previa al release (`v2.0.1`):**
  - **Rust (`clippy -D warnings`):** paréntesis en `Content { operations: filtered_ops }` en `pdf_searchable_redact.rs:251`, eliminación de import sin uso `NormalizedPoint` en `live_scan.rs:5` y migración de `chunks_exact(4)` a `as_chunks::<4>().0` en `jni_v2.rs:185`.
  - **Deadlock crítico en `EditorWorkingDraftManager.kt`:** los 8 métodos `suspend` tenían `mutex.withLock { withContext(Dispatchers.IO) { ... } }` en orden invertido, haciendo que el `mutex` se adquiriera/liberara en el hilo principal (`Main`). Invertidos los 8 métodos a `withContext(Dispatchers.IO) { mutex.withLock { ... } }` para garantizar que el lock viva siempre en `Dispatchers.IO`.
  - **Estabilidad de `NextScanAuditHardeningTest.kt`:** añadido `waitUntilDraftReady(vm)` tras `vm.openInEditor(saved)` antes de `draftManager.recordBinaryEdit(...)`.
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `13/13` pruebas reales aprobadas, `0` warnings.
- `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release`: ✅ binarios `libnextscan_core.so` compilados (`v2.0.1`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 10m` (`:app:detekt` `0` incidencias, **115/115 pruebas aprobadas (`0` fallos)** incluyendo `NextScanAuditHardeningTest`, `NextScanAuditHardeningUiTest`, `NextScanV200CoreAndCryptoTest`, `NextScanV200UiAndE2ETest` y `ArchitectureStandardsTest`, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.0.1-R8-instalable.apk`: `22,688,699` bytes (`21.64 MB`) | SHA-256 `7CEF8A8328FA9B386639F5D0926F9B4668A282146705B6147C691560CECB3617`.

---

## Registro de Cierre — Auditoría Crítica de Brechas para Release Público (`docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md`)

### Qué cambió y por qué
- Unificado en un único documento técnico [docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md](docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md) el diagnóstico crítico pre-release (`P0`–`P2`) **junto con las soluciones técnicas recomendadas** para cada brecha (pruebas en hardware real, `ES/EN`, `.github/` + `PRIVACY.md`/`SECURITY.md`/`CONTRIBUTING.md`, `scripts/build_rust_android.sh`, partición exacta de archivos en `394–400` líneas, `runSuspendCatching`, contador `N / 2400` y migración de `v2.createComposeRule`).
- Eliminada la carpeta innecesaria `public/` con el screenshot suelto `Screenshot_20261228-030813_NextScan_93657e7f.png` (`601 KB`).
- Añadida nota honesta de **«Fase de estabilización pre-release (`v2.0.1`)»** en [README.md](README.md) enlazando al documento único de auditoría y remediación para que cualquier colaborador tenga el contexto exacto al clonar el repo.

### Estado actual del sistema
- **Versión:** `2.0.1` (`versionCode = 26`) — sin cambios de código ni de versión (documentación).

---

## Registro de Cierre — Remediaciones de Estabilización Pre-Release (`P0-2`, `P0-3`, `P0-4`, `P1-1`–`P1-4`, `P2-2`, `P2-3` y smoke test `P0-1`)

### Qué cambió y por qué
1. **`P0-3` (CI/CD, plantillas de issue y documentos open-source):**
   - Creados `.github/workflows/ci.yml` (`cargo clippy --all-targets -- -D warnings && cargo test` + `./gradlew verifyAll`), `.github/ISSUE_TEMPLATE/bug_report.yml`, `PRIVACY.md`, `SECURITY.md` y `CONTRIBUTING.md`.
2. **`P0-4` (Script de compilación nativa reproducible):**
   - Creados `scripts/build_rust_android.sh` (Linux/macOS/CI) y `scripts/build_rust_android.ps1` (Windows PowerShell) con verificación de NDK r27 LTS (`27.2.12479018`) y soporte opcional `--include-x86_64` / `-IncludeX86_64`. Documentadas las ABIs publicadas en `README.md`.
3. **`P0-2` y `P1-4` (Honestidad i18n y transparencia de red):**
   - `NextScanI18n.kt`: marcado el idioma inglés como `English (en progreso)` / `English (in progress)` mientras se completa la migración de literales restantes.
   - `DirectStudioDialogs.kt` (`AddFontChoiceDialog`) y `README.md`: reforzado el aviso claro sobre que NextScan nunca sube documentos y la red solo se usa al descargar fuentes de Google Fonts (con alternativa `.TTF` / `.OTF` offline).
4. **`P1-1` (Descompresión del límite de `≤ 400` líneas en los 6 archivos críticos):**
   - `RichDocumentWriterDialog.kt` (`400 → 258`) + nuevo `RichDocumentWriterChrome.kt`.
   - `NextScanViewModel.kt` (`398 → 362`) + nuevo `DraftSessionCoordinator.kt`.
   - `DocumentVaultRepository.kt` (`398 → 305`) + nuevo `VaultPdfFileIo.kt`.
   - `PdfDocumentOperations.kt` (`398 → 318`) + nuevo `PdfPageMaterializer.kt`.
   - `DirectPageStudioDialog.kt` (`397 → 354`) + nuevo `DirectStudioFontActions.kt`.
   - `DirectStudioDialogs.kt` (`398 → 250`) + nuevo `DirectStudioFontDialog.kt`.
5. **`P1-2` (Cancelación cooperativa en corrutinas):**
   - Creado `core/SafeSuspend.kt` (`runSuspendCatching` y `runCancelSafeCatching` relanzando `CancellationException`) e integrado en las rutas críticas de `DocumentVaultRepository.kt`, `VaultPdfFileIo.kt` y `DirectStudioFontActions.kt`.
6. **`P1-3` (Prevención de truncado silencioso a `2400` caracteres):**
   - `FloatingInlineTextEditorDialog` (`DirectStudioDialogs.kt`): añadido contador en vivo `N / 2400` y aviso en `≥ 1800` caracteres con botón **«Continuar en Redactor multipágina»** que persiste el borrador en `RichDocumentDraftStore`.
7. **`P2-2` y `P2-3` (Deuda Gradle/pruebas y alcance transparente):**
   - `app/build.gradle.kts`: eliminado `envReleaseStorePath!!` sustituyéndolo por `requireNotNull(envReleaseStorePath)`.
   - Migradas las `16` importaciones deprecadas en `app/src/test/` a `androidx.compose.ui.test.junit4.v2.createComposeRule`.
   - Añadida la sección **«Alcance actual y limitaciones conocidas»** en `README.md`.
8. **`P0-1` (Pruebas instrumentadas en hardware real):**
   - Añadidas dependencias `androidx-test-runner` (`1.6.2`) y `androidx-test-ext-junit` (`1.2.1`) en `gradle/libs.versions.toml` y `app/build.gradle.kts`.
   - Creado `app/src/androidTest/kotlin/com/nextscan/app/NextScanHardwareSmokeTest.kt` (3 pruebas reales: carga JNI `libnextscan_core.so`, `PdfRenderer` nativo y `Tesseract4Android`).
   - Ejecutado en dispositivo físico **`SM-G610F` (Android 9)**: **`3/3` pruebas aprobadas (`0` fallos, `0` omitidas)**. En `M2101K6R` (Android 17) no se instaló el APK `debug` por incompatibilidad de firma frente al Release instalado (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`).

### Estado actual del sistema
- **Versión:** `2.0.2` (`versionCode = 27`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `13/13` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 15m 33s` (Detekt `0` incidencias, pruebas unitarias/Robolectric/Compose con `v2.createComposeRule`, `lintDebug`, `lintVitalRelease` y R8 Full Mode limpios).
- `.\gradlew.bat :app:connectedDebugAndroidTest --console=plain`: ✅ `3/3` en **`SM-G610F`** (Android 9). Pendiente ejecutar en `M2101K6R` tras desinstalar la versión release o probar la matriz manual sobre el APK release.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.0.2-R8-instalable.apk`: `22,706,011` bytes (`21.65 MB`) | SHA-256 `DA3C6D66C31D4966A794969DD4CE80679B9787100F8E3D8D0AAF13658830DAA8`.

---

## Registro de Cierre — Reescritura Profesional de `CHANGELOG.md` (Keep a Changelog 1.1.0)

### Qué cambió y por qué
- Reescrito por completo [CHANGELOG.md](CHANGELOG.md) y sincronizado byte a byte en `app/src/main/assets/CHANGELOG.md` bajo el estándar público **Keep a Changelog 1.1.0** (solo lenguaje claro orientado al usuario final, cero nombres de archivos `.kt`/`.rs`/`.xml`, cero códigos internos `P0`/`P1`/`P2`/`H-01`–`H-12` y cero jerga de implementación).
- **Reducción real medida:** de `59,754` bytes (`58.4 KB`, `476` líneas, `~7,026` palabras, `288` referencias técnicas) a **`11,979` bytes (`11.7 KB`, `256` líneas, `~1,592` palabras, `0` referencias técnicas)**.
- Los detalles técnicos internos continúan preservados exclusivamente en `MEMORY.md`, `ARCHITECTURE.md` y el historial de Git.

### Estado actual del sistema
- `ArchitectureStandardsTest`, `NextScanPrecisionAndChangelogV18Test` y `NextScanUxPolishV116Test`: ✅ `BUILD SUCCESSFUL in 53s`.
- Pendiente: el APK `v2.0.2` ya publicado conserva la copia previa hasta la próxima compilación de release (`v2.0.3` o siguiente).

---

## Registro de Cierre — Lanzamiento `v2.1.0` (`Compilación 28`) — Verificador Manual Seguro de Actualizaciones

### Qué cambió y por qué
1. **Verificador manual y seguro de actualizaciones (`data/updates/SecureAppUpdateChecker.kt`, `ui/components/AppUpdateDialog.kt`):**
   - Solo se ejecuta cuando el usuario pulsa **«Buscar actualizaciones»** en *Ajustes → Acerca de* (`VisualEffectsDialog.kt`, conectado en `DocumentsLibraryScreen.kt`). Cero procesos en segundo plano.
   - Host HTTPS fijo (`api.github.com/repos/sthanfv/NextScan/releases/latest`), `instanceFollowRedirects = false`, timeouts de `8 s`, lectura acotada (`128 KB`), rechazo de borradores/pre-lanzamientos, comparación SemVer estricta y validación de `html_url` confinado a `https://github.com/sthanfv/NextScan/releases/`.
   - Abre la descarga oficial en el navegador (sin pedir `REQUEST_INSTALL_PACKAGES`).
2. **Privacidad, red y pruebas (`PRIVACY.md`, `network_security_config.xml`, `ArchitectureStandardsTest.kt`, `NextScanUpdateCheckerTest.kt`):**
   - Documentado `api.github.com` bajo acción manual en `PRIVACY.md` y autorizado explícitamente en `network_security_config.xml` (`cleartextTrafficPermitted="false"`) y `ArchitectureStandardsTest.kt`.
   - Añadidas `6` pruebas reales en `NextScanUpdateCheckerTest.kt` (SemVer, sanitización, rechazo de URL maliciosa, borradores/pre-lanzamientos, JSON corrupto/sobredimensionado y UI Compose en `360 dp`).
3. **Changelog limpio incluido en este APK:** `v2.1.0` ya empaqueta el nuevo `CHANGELOG.md` (`11.7 KB`, Keep a Changelog 1.1.0, `0` jerga interna).

### Estado actual del sistema
- **Versión:** `2.1.0` (`versionCode = 28`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 11m 17s` (Detekt `0` incidencias, todas las pruebas incluyendo `NextScanUpdateCheckerTest` aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.1.0-R8-instalable.apk`: `22,688,723` bytes (`21.64 MB`) | SHA-256 `87E2BDFDF3214BD1C70D55BF2F1624977FFFF65F3C0880301660D7C1CA872102`.

---

## Registro de Cierre — Lanzamiento `v2.1.1` (`Compilación 29`) — Verificación de Flujo Completo de Actualización

### Qué cambió y por qué
- `ui/components/AppUpdateDialog.kt`: añadida la etiqueta **«Novedades de esta versión»** sobre el resumen de cambios en el estado `UpdateAvailable` para facilitar la lectura antes de abrir GitHub.
- Publicado para validar de extremo a extremo el flujo `v2.1.0` → detecta `v2.1.1` → abre Release en el navegador → instala.

### Estado actual del sistema
- **Versión:** `2.1.1` (`versionCode = 29`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 19m 4s`.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.1.1-R8-instalable.apk`: `22,688,795` bytes (`21.64 MB`) | SHA-256 `AB90CE967BB854C56B81B4CDAD1352EC6E32996151C78E4BAC21913F18706DAD`.

---

## Registro de Cierre — Lanzamiento `v2.2.0` (`Compilación 30`) — Panel Compacto en Vivo Opaco y Actualizaciones Endurecidas

### Qué cambió y por qué
1. **Panel compacto opaco con 4 pestañas viendo la hoja real en vivo (`ui/components/DirectStudioStylePanel.kt`, `DirectStudioStyleHost.kt`, `DirectPageStudioDialog.kt`, `PageComposerOverlaysHost.kt`):**
   - Sustituyó la hoja modal alta y translúcida por un panel inferior sólido (`Fuente | Tamaño | Párrafo | Corrector`) acoplado bajo el lienzo, dejando libre la hoja real para ver cada cambio en vivo con cuadrículas simétricas y selección en alto contraste (`primaryContainer`).
2. **Todos los `ModalBottomSheet` 100 % opacos (`ui/theme/NextScanGlass.kt`):**
   - `nextScanSheetContainerColor()` ahora devuelve `MaterialTheme.colorScheme.surfaceContainerLow` para eliminar texto fantasma detrás de paneles densos en toda la app.
3. **Verificador de actualizaciones blindado de ida y vuelta (`data/updates/SecureAppUpdateChecker.kt`, `ui/components/AppUpdateDialog.kt`, `NextScanUpdateCheckerTest.kt`):**
   - TLS 1.2/1.3 explícito, verificación de hostname, `Content-Type: application/json`, sin redirecciones ni caché, verificación de autor (`sthanfv`), `html_url` por regex exacta sin query/fragment, validación del activo APK oficial, extracción y muestra de la huella **SHA-256** publicada y sanitización anti-BiDi / anti-URLs.
   - `NextScanProStudioAndConverterV112Test.kt`: actualizado el clic de cierre al `testTag("btn_cerrar_panel_estilo")`.

### Estado actual del sistema
- **Versión:** `2.2.0` (`versionCode = 30`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`120/120` pruebas aprobadas**, Detekt `0` incidencias, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.2.0-R8-instalable.apk`: `22,705,463` bytes (`21.65 MB`) | SHA-256 `C7528A327AA72F4E9E842F704743D0A4F7C09A82CDD2FF9CE5106EBC425A7C54`.

---

## Registro de Cierre — Parche `v2.2.1` (`Compilación 31`) — Capas, Asa Adaptativa, Opacidad en Formas y Sellos con Tipografía

### Qué cambió y por qué
1. **Auto-selección de `activeTextLayer.id` al abrir «Estilo» (`DirectPageStudioDialog.kt`):** evita botones inactivos si no había un cuadro de texto seleccionado.
2. **Orden estricto de capas y controles siempre encima (`DirectStudioCanvas.kt`, `ComposerLayerNode.kt`, `ComposerSelectionOverlay.kt`):** hoja PDF siempre en `zIndex = -1f`, capas en `1..N` y controles flotantes (quitar `×`, estirar, asa de arrastre) siempre en `zIndex = 1000f`.
3. **Botón rápido `×` y asa azul adaptativa en 4 direcciones (`ComposerSelectionOverlay.kt`, `PrecisionPlacementHandle.kt`):** quitar cualquier elemento en un toque desde su esquina superior y reubicar el asa de arrastre (abajo/arriba/derecha/izquierda) según espacio real en pantalla.
4. **Formas y sellos mejorados (`PageComposerModels.kt`, `ComposerVectorLayerRenderers.kt`, `ComposerShapeStampSheets.kt`, `ComposerVectorStyleSheet.kt`, `PageComposerOverlaysHost.kt`):** sliders de **opacidad de forma** e **intensidad de relleno**, selector de **tipografía** para sellos con las fuentes ya instaladas y botón **«Subir sello de galería (máx. 4 MB)»**.

### Estado actual del sistema
- **Versión:** `2.2.1` (`versionCode = 31`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 10m 57s` (Detekt `0` incidencias, `120/120` pruebas aprobadas, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.2.1-R8-instalable.apk`: `22,705,803` bytes (`21.65 MB`) | SHA-256 `84B63077DE3F7356BF78891DB30AB404820AFA7551C0625C99BBEC6B10F2C536`.

---

## Registro de Cierre — Parche `v2.2.2` (`Compilación 32`) — Paginación Automática de Textos Largos

### Qué cambió y por qué
1. **Planificador de paginación automática (`domain/model/AutoPaginationModels.kt`, `data/pdf/AutoTextPaginator.kt`):**
   - Divide textos largos usando la misma medición exacta `LocalPdfStreamBuilder.wrapText` según tamaño (`6–200 pt`), interlineado, negrita y ancho real de caja.
   - Límites de seguridad: **`60 000` caracteres** y **`40` páginas nuevas** por operación con mensaje profesional claro.
2. **UI con scroll y confirmación previa (`ui/components/DirectStudioDialogs.kt`, `PageComposerOverlaysHost.kt`, `DirectPageStudioDialog.kt`, `DirectStudioFontActions.kt`):**
   - `FloatingInlineTextEditorDialog` ahora incluye `verticalScroll`, contador `N / 60000`, aviso exacto de páginas nuevas, checkbox **«Vincular estilo en las páginas creadas»** y botón **«Crear N pág. y aplicar»**.
3. **Creación atómica multipágina real (`PdfDocumentOperations.kt`, `PdfEditorMutationResolver.kt`, `NextScanUiState.kt`, `PdfEditorDialogsHost.kt`, `PdfEditorScreen.kt`, `NextScanRootScreen.kt`):**
   - `applyAutoPaginatedText` agrega las hojas en blanco adicionales y estampa cada trozo heredando todo el estilo en un solo paso.
4. **Suite de pruebas (`app/src/test/kotlin/com/nextscan/app/NextScanAutoPaginationV222Test.kt`):**
   - `4/4` pruebas aprobadas (división sin perder palabras, tamaño gigante `200 pt`, límites `60 000`/`40`, integración PDF multipágina y flujo E2E Compose en `360 dp`).

### Estado actual del sistema
- **Versión:** `2.2.2` (`versionCode = 32`).
- `.\gradlew.bat :app:testDebugUnitTest --tests "com.nextscan.app.NextScanAutoPaginationV222Test" :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 7m 22s` (`124/124` pruebas aprobadas, Detekt `0` incidencias, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.2.2-R8-instalable.apk`: `22,706,047` bytes (`21.65 MB`) | SHA-256 `D20D526104D8CECD33F55B9AAA6F43C759DC6D13EA480D0FD459E9677459ADB5`.

---

## Registro de Cierre — Parche `v2.2.3` (`Compilación 33`) — Corrección de Snap-Back en Arrastre y Panel Inline de Formas/Sellos

### Qué cambió y por qué
1. **Eliminación definitiva del snap-back al arrastrar (`PrecisionPlacementHandle.kt`, `ComposerSelectionOverlay.kt`, `ComposerLayerNode.kt`, `DirectStudioCanvas.kt`):**
   - Añadido `rememberUpdatedState` sobre los callbacks de arrastre y `selectedLayer` para impedir que los `pointerInput` conservaran coordenadas obsoletas (`stale closures`).
2. **Panel inline compacto y opaco para formas y sellos (`ComposerVectorStyleSheet.kt`, `DirectPageStudioDialog.kt`, `PageComposerOverlaysHost.kt`):**
   - Sustituida la hoja modal que tapaba el lienzo por un panel inferior opaco debajo de la hoja real (**en vivo**).
   - Eliminado el deslizador redundante de relleno: ahora existe un único control claro de **Opacidad** (`15 %..100 %`).
3. **Icono estándar de ajuste H+V (`ComposerSelectionOverlay.kt`):**
   - Cambiado `OpenInFull` por `OpenWith` en la manija de esquina.

### Estado actual del sistema
- **Versión:** `2.2.3` (`versionCode = 33`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 11m 28s` (`124/124` pruebas aprobadas, Detekt `0` incidencias, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.2.3-R8-instalable.apk`: `22,706,251` bytes (`21.65 MB`) | SHA-256 `CBC48040C8271ABD583B82A8AAD24F771BADE502F060C6B9E6499C50C2C00E60`.

---

## Registro de Cierre — Lanzamiento `v2.3.0` (`Compilación 34`) — Inteligencia Adaptativa Documental y Óptica Nativa Rust + Camera2

### Qué cambió y por qué
1. **Óptica adaptativa en Rust (`rust/nextscan-core/src/optics.rs`, `388` líneas, `0` `.unwrap()`/`.expect()`):**
   - Añadido `estimate_paper_noise` (estima ruido granuloso en zonas planas ignorando bordes de tinta) y `apply_edge_preserving_denoise` (filtro bilateral rápido 3×3 preservador de bordes antes de normalizar iluminación en condiciones de poca luz / ruido alto).
   - Dosificación adaptativa del `Unsharp Mask` según calidad real (`is_low_light` → `0.42/14`, `is_hazy_or_blurry` → `0.78/9`, captura óptima → `0.55/11`).
   - Recompilados binarios nativos `libnextscan_core.so` con `.\scripts\build_rust_android.ps1` (`arm64-v8a`: `2.02 MB`, `armeabi-v7a`: `1.29 MB`).
2. **Perfilado de sensor y `Camera2Interop` (`core/CameraHardwareProfile.kt`, `ScannerCameraComponents.kt`):**
   - Lee rango ISO real, apertura, nivel de hardware (`LEGACY`/`LIMITED`/`FULL`) y flash, clasificando en `CameraOpticsTier` (`PRO_SENSOR`, `STANDARD_SENSOR`, `LEGACY_LOW_LIGHT`).
   - `applyDocumentCaptureTuning` configura `EDGE_MODE_HIGH_QUALITY`, `NOISE_REDUCTION_MODE_HIGH_QUALITY` y `CONTROL_AF_MODE_CONTINUOUS_PICTURE` vía `Camera2Interop`.
3. **Herencia granular por bloque en PDFs existentes vs. documentos nuevos (`DocumentSmartDiagnosis.kt`, `DirectStudioControls.kt`, `DirectPageStudioDialog.kt`, `DirectStudioFontActions.kt`, `PageComposerOverlaysHost.kt`):**
   - Extrae interlineado mediano, tinta dominante, tracking y jerarquía **Título vs. Cuerpo**.
   - Separa **«Adaptado al PDF»** (herencia completa de estilo al abrir o añadir texto en PDFs existentes) de **«Documento nuevo · Estilo libre»**.
4. **Suite de pruebas (`NextScanAdaptiveIntelligenceV230Test.kt`):**
   - Valida extracción de interlineado, tinta dominante, jerarquía Título/Cuerpo y clasificación de sensores `PRO_SENSOR` / `STANDARD_SENSOR` / `LEGACY_LOW_LIGHT`.

### Estado actual del sistema
- **Versión:** `2.3.0` (`versionCode = 34`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `13/13` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `126/126` pruebas aprobadas, Detekt `0` incidencias, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.3.0-R8-instalable.apk`: `22,722,859` bytes (`21.67 MB`) | SHA-256 `2BC735A9CBA181CEA386AB08DD39AFC826F80C9FD2E8001A5613EC4C1873769D`.

---

## Registro de Cierre — Parche `v2.3.1` (`Compilación 35`) — Eliminación del Corrector Automático entre Páginas y «Seleccionar todo»

### Qué cambió y por qué
1. **Fin del parche corrector fantasma al abrir o cambiar de página (`DirectPageStudioDialog.kt`, `397` líneas):**
   - `layers` ahora inicia vacío (`emptyList()`) y `selectedLayerId = null` tanto al abrir «Editar hoja» como al cambiar de página, evitando que aparezca un parche corrector vacío automático sobre el documento.
   - Al tocar **Escribir** o **Estilo** sin bloque activo, `ensureActiveTextBox` crea un cuadro de texto adaptado al PDF solo bajo demanda.
   - Permitida la eliminación incluso del último bloque de texto de la hoja (`PageComposerToolbar.kt`: botón eliminar habilitado).
2. **Botón «Todo» (`Seleccionar todo`) para edición masiva de la página (`PageComposerToolbar.kt`, `DirectStudioFontActions.kt`, `DirectPageStudioDialog.kt`):**
   - Nuevo chip **«Todo»** (`btn_composer_select_all`) que unifica todos los renglones detectados de la página en un único bloque editable en orden de lectura, heredando fuente, tamaño, interlineado y tinta de la hoja para mover, redimensionar, reescribir o cambiar tipografía en bloque.
3. **Pruebas y sincronización de versión (`NextScanAdaptiveIntelligenceV230Test.kt`, `NextScanDirectStudioAndFontsV111Test.kt`, `version.properties`, `Cargo.toml`, `README.md`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md`):**
   - Añadida `seleccionarTodoUnificaRenglonesEnOrdenDeLecturaYHeredaEstilo` y actualizada `estudioDirectoPermiteCorrectorPuroSinTextoYTapToEditCopiaFuenteTamanoYMenuVisorJpg` para comprobar que la hoja arranca limpia y el corrector se añade bajo demanda.

### Estado actual del sistema
- **Versión:** `2.3.1` (`versionCode = 35`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain` + re-verificación de `NextScanDirectStudioAndFontsV111Test`, `ArchitectureStandardsTest`, `NextScanAdaptiveIntelligenceV230Test`, `:app:detekt`, `:app:lintDebug`, `:app:lintVitalRelease`, `:app:assembleRelease`: ✅ `127/127` pruebas aprobadas, Detekt `0` incidencias, Lint y R8 Full Mode limpios.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.3.1-R8-instalable.apk`: `22,723,059` bytes (`21.67 MB`) | SHA-256 `22FA66060F6A17A7A7F433F172EA14B816EE99B9734D1C8F82AFCA48BBD11BE8`.

---

## Registro de Cierre — Parche `v2.3.2` (`Compilación 36`) — Edición por Párrafos, Movimiento/Borrado Real sin Duplicados y Selector Intuitivo

### Qué cambió y por qué
1. **Fin de la duplicación al mover y borrado real de texto existente (`PageComposerModels.kt`, `DirectStudioFontActions.kt`, `DirectStudioCanvas.kt`, `PageComposerOverlaysHost.kt`, `ComposerLayerNode.kt`):**
   - Añadido `PdfOriginRect` (`originBounds`) e `isErasePatch` en `PageComposerLayer.TextBox`.
   - En el lienzo en vivo (`DirectStudioCanvas.kt`), cada bloque capturado del PDF limpia automáticamente su `originBounds` con el tono real del papel (`zIndex(0.2f)`), evitando ver el texto duplicado al arrastrarlo.
   - Al pulsar **Aplicar**, `DirectStudioFontActions.expandOriginEraseLayers` antepone automáticamente un parche limpiador sobre `originBounds` si el bloque fue movido o achicado, garantizando cero duplicados en el PDF resultante.
   - Al pulsar eliminar (`deleteLayerWithOriginCleanup`) sobre un párrafo/renglón/hoja capturado del PDF, se reemplaza por un parche limpiador silencioso en `originBounds` (borrado real del PDF, reversible con Deshacer).
2. **Agrupación lógica en párrafos (`data/ocr/PageParagraphGrouper.kt`, `105` líneas):**
   - Agrupa renglones contiguos y tipográficamente coherentes en `DetectedPdfParagraph` para poder tocar, mover, editar, cambiar fuente o borrar **un solo párrafo** sin tener que elegir entre una sola línea o toda la hoja.
3. **UX intuitiva para usuarios nuevos (`ui/components/PageSelectionModeChip.kt`, `PageComposerToolbar.kt`, `DirectPageStudioDialog.kt`):**
   - Eliminado el botón ambiguo `Todo` de la barra `+ Texto / + Formas / + Imagen`.
   - Sustituido el chip `Renglones (N)` por `PageSelectionModeMenuChip` con menú desplegable claro (título + subtítulo de 1 línea): **Editar párrafos** (por defecto), **Editar renglones**, **Seleccionar toda la hoja** y **Ocultar recuadros**.

### Estado actual del sistema
- **Versión:** `2.3.2` (`versionCode = 36`).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain` + verificación final (`ArchitectureStandardsTest`, `NextScanUxPolishV116Test`, `NextScanAdaptiveIntelligenceV230Test`, `:app:detekt`, `:app:lintDebug`, `:app:lintVitalRelease`, `:app:assembleRelease`): ✅ `128/128` pruebas aprobadas, Detekt `0` incidencias, Lint y R8 Full Mode limpios.
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.3.2-R8-instalable.apk`: `22,723,331` bytes (`21.67 MB`) | SHA-256 `A0ACC64FDD674A6FAA2C904AB48FA882EBB4DC45A34D0E592216EFB67A928DDF`.

---

## Registro de Cierre — Parche `v2.3.3` (`Compilación 37`) — Purga Estructural Real en Rust, Manijas Estándar y Cápsula Flotante Inteligente

### Qué cambió y por qué
1. **Purga física de operadores de texto PDF en Rust (`pdf_searchable_redact.rs`, `pdf_direct_edit.rs`, `engine_real_tests.rs`):**
   - Extraído `purge_text_ops_in_rects` e invocado automáticamente en `apply_rich_text_box_on_pdf` siempre que `cover_background == true` (margen exacto `3.0 pt`).
   - Elimina físicamente los comandos `Tj`/`TJ`/`'`/`"` del stream PDF original antes de pintar el fondo/texto nuevo, erradicando el «efecto cebolla» (texto viejo oculto que reaparecía al borrar o se mezclaba al re-editar).
   - Recompilados binarios nativos `.so` (`arm64-v8a`: `2.02 MB`, `armeabi-v7a`: `1.29 MB`) con `.\scripts\build_rust_android.ps1` y validado con prueba real `editar_o_borrar_texto_con_corrector_purga_texto_viejo_sin_efecto_cebolla` (`14/14` pruebas Rust).
2. **Zonas borradas bloqueadas e intocables (`ComposerLayerNode.kt`, `DirectStudioCanvas.kt`, `DirectStudioFontActions.kt`):**
   - Las capas `isErasePatch` ya no son seleccionables ni arrastrables (`zIndex(0.25f)`, sin `clickable`/`detectDragGestures`), se ocultan del contador visible de capas y `isGuideCoveredByLayers` oculta automáticamente las guías azules sobre párrafos ya borrados o capturados (siempre reversible con Deshacer).
3. **Manijas de selección estándar + Cápsula Flotante Contextual Inteligente (`ComposerSelectionOverlay.kt`, `ComposerFloatingActionPill.kt`, `PageComposerModels.kt`, `DirectPageStudioDialog.kt`):**
   - Eliminados los iconos duplicados de 4 puntas y la `×` roja de la esquina; ahora usa 4 nodos circulares limpios en las esquinas y 2 píldoras verticales laterales para ajustar el ancho de párrafo sin deformar la altura (y el asa de precisión solo aparece en bloques pequeños `< 120×52 dp`).
   - Nueva `ComposerFloatingActionPill`: se oculta automáticamente mientras arrastras/redimensionas y reaparece suavemente tras `180 ms` en el espacio libre con **Editar**, **Estilo**, **Alcance (`Párrafos / Renglones / Toda la hoja`)**, **Duplicar**, **Eliminar** y **Más (`Bloquear posición`, `Traer al frente`, `Enviar atrás`, `Guías`)**.
4. **Barra de formato fija en escritura larga (`DirectStudioDialogs.kt`):**
   - Los botones de alineación, negrita y cursiva permanecen fijos en la parte superior del diálogo al hacer scroll en textos largos.

### Estado actual del sistema
- **Versión:** `2.3.3` (`versionCode = 37`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ `14/14` pruebas reales aprobadas, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ `BUILD SUCCESSFUL in 8m 26s` (`128/128` pruebas aprobadas, Detekt `0` incidencias, `0` warnings Kotlin, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.3.3-R8-instalable.apk`: `22,740,263` bytes (`21.69 MB`) | SHA-256 `84F51E8EBA9CE3609AEE4E930CFC6764732F53B6137E7A309451BA09BA7BCD56`.

---

## Registro de Cierre — Auditoría Forense y Remediación Integral PDF ISO 32000-1/2 (Fases 1, 2 y 3 sobre `v2.3.3`)

### Qué cambió y por qué
Se realizó una auditoría forense completa del motor de creación, edición, seguridad, cifrado, visor, impresión y compositor PDF (Rust + Kotlin + Compose), remediando integralmente las 3 fases priorizadas:
1. **Fase 1 (P0) — Integridad ISO 32000-1/2, Seguridad Contextual y Estabilidad de Sesión:**
   - **Motor Rust (`pdf_page_geom.rs` [nuevo], `pdf_redact_ops.rs` [nuevo], `pdf_truetype.rs`, `pdf_builder.rs`, `pdf_compress.rs`, `pdf_stamp.rs`, `pdf_editor.rs`, `pdf_direct_edit.rs`, `pdf_annotate.rs`, `pdf_shapes.rs`, `pdf_searchable_redact.rs`, `pdf_font_meta.rs`, `pdf_layout.rs`, `jni_*.rs`, `lib.rs`):** resolución de geometría heredada (`/CropBox`, `/MediaBox`, `/Rotate`), envoltura `q..Q` de streams existentes antes de anexar contenido nuevo, compresión `FlateDecode` en streams creados, preservación de `/Resources` heredados al unir/reordenar, detección real de `ColorSpace` JPEG por SOF, protección de `/SMask` al comprimir, purga recursiva de texto en *Form XObjects* al redactar/borrar, y JNI estilizado para formas y sellos (`nativeStampShapeStyledOnPdf` / `nativeStampQuickStampStyledOnPdf`) manteniendo `0` `.unwrap()`/`.expect()` y `≤ 400` líneas por archivo.
   - **Motor Kotlin (`LocalPdfV2Operations.kt`, `LocalPdfFallbackOperations.kt`, `LocalPdfVectorWriter.kt`, `LocalPdfStreamBuilder.kt`, `LocalPdfShapeOps.kt`, `LocalMultiPagePdfCompiler.kt`, `SearchablePdfComposer.kt`, `RichDocumentPdfCompiler.kt`, `AutoTextPaginator.kt`):** tabla `xref` real (`(?m)^xref\r?\n` sin confundir `startxref`), orden lógico de páginas `/Root -> /Pages -> /Kids`, detección SOF de `ColorSpace` JPEG, compresión `FlateDecode` de flujos RGB/`SMask` y opcional en `RichDocumentPdfCompiler`, corrección de `emitCallout` multipágina sin solapamientos, `runCancelSafeCatching` y fail-closed real en Android cuando falla `PdfRenderer`.
   - **Validación contextual sin falsos positivos (`PdfDictionaryTokenScanner.kt`, `DocumentSecurityValidator.kt`, `PdfSecurityClassifier.kt`):** seguimiento de profundidad `<< >>` y análisis contextual de `/OpenAction`/`/AA` (inline e indirecto) para permitir enlaces `/URI` clicables normales mientras se bloquean `/URI` auto-disparados.
   - **Sesión atómica y Undo/Redo seguro (`PdfDocumentOperations.kt`, `PdfEditorMutationResolver.kt`, `DraftSessionCoordinator.kt`, `EditorWorkingDraftManager.kt`, `DirectStudioFontActions.kt`):** guardado de sobrescritura en dos fases (guarda y verifica en disco antes de mover el original a la papelera y renombrar sin sufijos `_2`), bloqueo `isBusy` durante Undo/Redo binario con limpieza determinista al restaurar, conteo ligero con `PdfRenderer`, propagación de `pendingPages` en `extractPageRange`, paginación automática contigua tras la página de inicio y emisión de todos los parches de borrado antes de las capas de contenido.
2. **Fase 2 (P1) — Paridad WYSIWYG, Memoria y Rendimiento UI:**
   - `DirectPageStudioDialog.kt`, `DirectStudioCanvas.kt`, `ComposerLayerNode.kt`, `ComposerSelectionOverlay.kt`, `PdfEditorDialogsHost.kt`, `PageComposerModels.kt`: escala tipográfica WYSIWYG calibrada a `pageHeightPt` real e independiente de `fontScale`, decodificación asíncrona de imágenes/firmas en `Dispatchers.IO` con `inSampleSize`, preservación de `coverRgb` por capa, guarda anti-doble-toque `isApplying`, permanencia en estudio al aplicar y cambiar de página (`onApplyComposedLayersKeepOpen`), soporte completo de `familyClass`/`customTtfBytes` en `StampBox`, opacidad/relleno real en formas y áreas táctiles `≥ 48 dp` en manijas de selección.
   - `RichDocumentWriterDialog.kt` y `OcrLanguageManager.kt`: carga asíncrona del borrador con *debounce* `350 ms`, eliminación de `!!` y lectura acotada de diccionarios `.traineddata` (`≤ 25 MB`).
3. **Fase 3 (P2) — Estándares PDF Modernos (AES-256, `/ObjStm`, `/XRef`, Impresión Asíncrona y Renderizado Proporcional):**
   - **Criptografía y Parser (`PdfAes256Crypto.kt` [nuevo], `PdfRawObjectCodec.kt`, `PdfPasswordCryptoEngine.kt`):** parser de objetos respetando `/Length` binario (inmune a literales `endobj`/`endstream` dentro de streams), extracción balanceada de `/Encrypt` anidado, lectura de `/XRef` streams, desempaquetado acotado de `/ObjStm`, respeto a `/EncryptMetadata false` y `/Identity`, y descifrado completo ISO 32000-2 **AES-256 (`/V 5 /R 5` y `/R 6` Algoritmo 2.B)** para contraseñas de usuario y propietario sin instanciar `String` en heap.
   - **Visor, Miniaturas, Conversor e Impresión (`PdfViewerSession.kt`, `PdfThumbnailLoader.kt`, `PdfExportAndPrintHelper.kt`, `PdfUniversalConverter.kt`):** renderizado proporcional fiel sin aplastar hojas panorámicas/estrechas, pool acotado de hasta 2 `PdfRenderer` abiertos y nitidez HD (`1440 px`) en `PdfThumbnailLoader`, e impresión en segundo plano (`Dispatchers.IO`) con conteo real de páginas, `CancellationSignal` y extracción real de subconjuntos `PageRange`.

### Decisiones técnicas tomadas
- Se mantuvo `compressStreams: Boolean = false` como valor por defecto en `RichDocumentPdfCompiler.compile` (y streams de texto en claro en `LocalPdfVectorWriter`) para preservar retrocompatibilidad con pruebas que inspeccionan operadores PDF de texto, habilitando compresión `/FlateDecode` bajo parámetro y siempre sobre streams RGB/`SMask` pesados.
- `LocalPdfPrintAdapter` utiliza `LocalPdfFallbackOperations(cacheDir).reorderAndTransformPdf` únicamente cuando el usuario solicita un subconjunto parcial de `PageRange`, haciendo copia directa cancelable en streaming para `ALL_PAGES`.
- En Rust, la purga de texto se desacopló en `pdf_redact_ops.rs` y la geometría/recursos en `pdf_page_geom.rs` para mantener cada archivo `≤ 400` líneas y `0` `.unwrap()`/`.expect()`.

### Estado actual del sistema
- **Versión:** `2.3.3` (`versionCode = 37`).
- **Validaciones ejecutadas en el entorno cloud Android:**
  - Verificación de invariantes: `100 %` de archivos `.kt` y `.rs` en producción `≤ 400` líneas; `0` ocurrencias de `.unwrap(` / `.expect(` en `rust/nextscan-core/src/`.
  - `compile_applet`: ✅ Compilación Android exitosa.
  - `./gradlew :app:testDebugUnitTest detekt --console=plain`: ✅ `129/129` pruebas unitarias/Robolectric/arquitectura aprobadas (`6/6` nuevas en `NextScanForensicRemediationTest`), `:app:detekt` `0` incidencias.
- **Pendiente en equipo local o GitHub Actions CI (sin `cargo` en el contenedor Android):**
  - Ejecutar `cd rust/nextscan-core && cargo clippy --all-targets -- -D warnings && cargo test` y recompilar `libnextscan_core.so` (`./scripts/build_rust_android.sh` o `.\scripts\build_rust_android.ps1`) antes de generar el APK Release final.

---

## Registro de Cierre — Tema Oscuro Dinámico Material 3 y Auditoría Integral (Visual, Técnica, Procesamiento y Lógica sobre `v2.3.3`)

### Qué cambió y por qué
1. **Tema oscuro dinámico Material 3 en todas las vistas de escaneo, galería/biblioteca y ajustes:**
   - **`ThemePreferences.kt` [nuevo], `NextScanTheme.kt`, `NextScanI18n.kt`, `MainActivity.kt`, `ThemeModeControls.kt` [nuevo]:** persistencia local de modo de tema (`Sistema`, `Claro`, `Oscuro`) e interruptor opcional de **Color dinámico Material You (Android 12+)** usando `dynamicDarkColorScheme`/`dynamicLightColorScheme` con respaldo de paleta Material 3 completa (incluyendo roles `tertiary` y `surfaceContainerLowest..Highest`), `LocalThemeController`, y sincronización en vivo del brillo de iconos de barra de estado y navegación (`WindowCompat.getInsetsController`).
   - **Acceso inmediato (`≥ 48 dp`) en todas las vistas clave:** `LibraryTopHeader.kt` (`btn_tema_biblioteca`), `ScannerOverlayControls.kt` (`btn_tema_escaner`), `ScannerBatchSheet.kt` (`btn_tema_lote`), `ScannedPagePreviewDialog.kt` (`btn_tema_preview_pagina`) y cabecera fija + selector completo (`chip_tema_*` y `switch_color_dinamico`) en `VisualEffectsDialog.kt`.
2. **Correcciones visuales y de accesibilidad:**
   - Eliminados colores hexadecimales fijos en `ScannerOverlayControls.kt`, `ScannerBatchFilmstripBar.kt`, `CropQuadOverlay.kt`, `ScannedPagePreviewDialog.kt`, `ScannerCameraComponents.kt` (estado sin permiso de cámara) y `PdfViewerOverlays.kt`, sustituidos por tokens `MaterialTheme.colorScheme`.
   - Envueltas las cápsulas interactivas de `PdfViewerOverlays.kt` (`visor_zoom_pill`, modos de lectura y `visor_btn_ocr`) en contenedores `heightIn(min = 48.dp)` para cumplir accesibilidad estricta.
   - `PdfViewerDialog.kt`: aislado el error de sesión (`sessionError`) del mapa de errores por página (`pageErrors`) priorizando páginas ya renderizadas para evitar que el fallo en otra hoja oculte la página actual.
3. **Correcciones de procesamiento óptico, filtros y OCR:**
   - **`LocalDocumentImageProcessor.kt` [nuevo] y `AndroidLocalFallbackEngine.kt`:** reemplazado el filtro B/N de contraste global rígido (que oscurecía por completo documentos en interiores) por **binarización adaptativa local en malla `16×16`** con pase de **dilatación morfológica `3×3` y piso de papel global (`0.55×`)** para conservar tanto papel en sombra como bloques sólidos de tinta oscura; reemplazado el diagnóstico `max - min` por histograma robusto de percentiles `p95 - p5` y normalización automática de niveles por filas.
   - **`SobelEdgeDetector.kt`:** migrado `detectQuadBitmap` de `getPixel()` anidado a lectura por filas `getPixels()` y añadida verificación `isStrictlyConvexQuad()` para rechazar cuadriláteros cruzados (mariposa) o colineales degenerados.
   - **`OcrImagePreprocessor.kt`:** corregido `coerceIn(64, safeMax)` en `renderPdfPageIntoBitmap` para conservar la relación de aspecto exacta de recibos estrechos o páginas panorámicas antes de Tesseract.
4. **Correcciones técnicas de ciclo de vida, cámara, memoria y lógica de lote:**
   - **`MainActivity.kt`:** persistido `isVaultUnlocked` en `onSaveInstanceState` para evitar rebloqueo biométrico espurio al rotar pantalla.
   - **`NextScanRootScreen.kt`:** añadido `LocalConfiguration.current` al `remember` de cadenas para reaccionar al cambio de idioma del sistema.
   - **`ScannerCameraComponents.kt`:** protegida la inicialización asíncrona de CameraX con `AtomicBoolean(isDisposed)` + `shutdownNow()` en `onDispose` y añadida re-vinculación limpia de `ImageCapture` al alternar entre Modo Lote y 1 página.
   - **`ScannerScreen.kt`:** protegida la eliminación de `tempFile` con `scope.isActive` + `NonCancellable` para eliminar fugas en `cacheDir` ante cancelación mid-captura, y añadido el botón **«Descartar»** (`btn_salir_descartar_lote`) al diálogo de salida del lote.
   - **`ScanBatchOperations.kt`:** `rotatePage90` ahora rota 90° el cuadrilátero personalizado del usuario (`QuadStabilityTracker.rotateNormalizedQuad`) en lugar de restablecerlo, y `rotateJpegFile90` decodifica con `inSampleSize` acotado (`MAX_ROTATE_SIDE_PX = 2800`) evitando picos OOM en sensores de alta resolución.
   - **`ScanBatchQueueCoordinator.kt` y `NextScanViewModel.kt`:** añadido contador generacional `AtomicLong(batchGeneration)` invalidado en `ClearBatch` y al exportar PDF para erradicar páginas zombi de capturas en vuelo, y protegido `publishPendingCount` para no sobrescribir tareas `isBusy` externas.
   - **`DocumentsLibraryScreen.kt`:** `searchQuery` migrado a `rememberSaveable` y añadido `LaunchedEffect` para limpiar automáticamente carpetas personalizadas vacías cuando se borra o mueve su último documento.

### Archivos afectados
- **Nuevos:** `core/ThemePreferences.kt`, `ui/components/ThemeModeControls.kt`, `data/nativebridge/LocalDocumentImageProcessor.kt`, `app/src/test/kotlin/com/nextscan/app/ThemeAndAuditRegressionTest.kt`.
- **Modificados:** `MainActivity.kt`, `NextScanRootScreen.kt`, `core/SobelEdgeDetector.kt`, `data/nativebridge/AndroidLocalFallbackEngine.kt`, `data/ocr/OcrImagePreprocessor.kt`, `ui/theme/NextScanTheme.kt`, `ui/theme/NextScanI18n.kt`, `ui/components/LibraryTopHeader.kt`, `ui/components/VisualEffectsDialog.kt`, `ui/components/ScannerOverlayControls.kt`, `ui/components/ScannerBatchFilmstripBar.kt`, `ui/components/ScannerBatchSheet.kt`, `ui/components/ScannedPagePreviewDialog.kt`, `ui/components/CropQuadOverlay.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/components/ScannerCameraComponents.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/ScannerScreen.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/viewmodel/ScanBatchOperations.kt`, `ui/viewmodel/ScanBatchQueueCoordinator.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- Se fijó la cabecera del título en `VisualEffectsBottomSheet` fuera del `verticalScroll` para mantener visibilidad permanente del encabezado y del botón cerrar al desplazar los ajustes.
- En la binarización adaptativa local (`LocalDocumentImageProcessor`), se añadió dilatación 3×3 + piso global `0.55×` tras descubrir en las pruebas unitarias que bloques sólidos de tinta mayores a una celda de la malla 16×16 bajaban su propio percentil 80 local.
- Se compactó `ScanBatchOperations.kt` por debajo del límite arquitectónico estricto (`≤ 400` líneas) verificado por `ArchitectureStandardsTest`.

### Estado actual del sistema
- **Versión:** `2.3.3` (`versionCode = 37`).
- **Validaciones ejecutadas:**
  - `compile_applet`: ✅ Compilación Android exitosa.
  - `./gradlew :app:testDebugUnitTest detekt --console=plain`: ✅ `138/138` pruebas unitarias/Robolectric/Compose/arquitectura aprobadas (`9/9` nuevas en `ThemeAndAuditRegressionTest`), `:app:detekt` `0` incidencias.

---

## Registro de Cierre — Estabilización Integral (Disco/Memoria, Compatibilidad Universal PDF ISO 32000-1, Bilingüe ES/EN Completo y Pruebas Rigurosas sobre `v2.3.3`)

### Qué cambió y por qué
1. **Bloque B — Huella de disco, limpieza automática sin drenaje en segundo plano y UX para equipos modestos:**
   - **`EditorWorkingDraftManager.kt`:** añadido presupuesto adaptativo de disco (`maxBudgetBytes` según espacio libre/RAM, tope acotado) para podar instantáneas antiguas de Undo/Redo en `.draft_session/` sin romper el historial reciente ni acumular archivos huérfanos, garantizando borrado físico total al descartar o confirmar el borrador vivo.
   - **`SharedPdfCacheHelper.kt` y `NextScanApplication.kt`:** añadida limpieza *one-shot* en segundo plano al arranque (`cleanupOrphanedTempFiles`) que elimina temporales obsoletos (`shared_docs/`, `capture_*.jpg`, `camera_*.jpg`, `*.tmp`) con antigüedad superior al umbral sin afectar documentos de la bóveda ni lanzar servicios/pollings periódicos.
   - **`PublicDownloadsExporter.kt`:** eliminada la llamada bloqueante `runBlocking` en favor de ejecución suspensiva limpia sobre el planificador de E/S.
   - **`DraftSessionCoordinator.kt`, `NextScanViewModel.kt`, `PdfViewerDialog.kt` y `DirectStudioCanvas.kt`:** retroalimentación explícita para dispositivos modestos — indicador de cola activa `(+N en cola)` / `(+N queued)` y mensaje claro de cola llena, estados visibles `"Renderizando página N…"` / `"Rendering page N…"` en el visor HD y `"Preparando hoja…"` / `"Preparing page…"` en el lienzo de edición directa.
2. **Bloque C — Compatibilidad universal ISO 32000-1 entre lectores externos (PC/iOS/Android/Navegadores):**
   - **`LocalPdfStreamBuilder.kt`, `RichDocumentPdfPrimitives.kt`, `RichDocumentPdfCompiler.kt` y `RichDocumentWriterDialog.kt`:** habilitado `/FlateDecode` en producción para contenido de página e imágenes PNG + `/SMask` de firma; añadidos `/CropBox`, diccionario `/Info` y `/ID [<32-hex> <32-hex>]` de 16 bytes en el `trailer`; normalización WinAnsi de símbolos comunes (`✓`, `✗`, `≤`, `≥`, `≠`, `→`, `←`, `↔`, ligaduras `ﬁ`/`ﬂ`, tabulaciones `\t` y caracteres invisibles `\u200B`/`\uFEFF`) para evitar glifos rotos en Adobe Acrobat, Preview, Chrome o lectores móviles; localización automática `Página X de Y` / `Page X of Y` según idioma activo.
   - **`rust/nextscan-core/src/pdf_compress.rs`:** añadido `stream.allows_compression = false;` tras re-codificar imágenes JPEG `/DCTDecode` para evitar que `lopdf` envuelva el flujo en `/FlateDecode` creando filtros encadenados rechazados por lectores estrictos.
3. **Bloque A — Interfaz bilingüe ES/EN completa y blindaje de contenedores (`360 dp` + `fontScale = 1.3f`):**
   - **`NextScanI18n.kt`, `NextScanStringsEs.kt` [nuevo], `NextScanStringsEn.kt` [nuevo]:** eliminada la etiqueta temporal `" (en progreso)"` / `" (in progress)"` y modularizado el diccionario bilingüe completo con soporte reactivo `nextScanStrings()` / `tr(es, en)`.
   - **Migración completa de pantallas, hojas y diálogos:** `LibraryTopHeader.kt`, `ThemeModeControls.kt`, `VisualEffectsDialog.kt`, `CreateDocumentSheets.kt`, `DocumentLibraryDialogs.kt`, `DocumentLibraryComponents.kt`, `VaultManagementSheets.kt`, `SaveAndConvertSheets.kt`, `ScannerOverlayControls.kt`, `ScannerBatchSheet.kt`, `PdfEditorComponents.kt`, `EditorFloatingBar.kt`, `EditorMultiSelectBars.kt`, `EditorToolsBottomSheet.kt`, `PdfViewerOverlays.kt`, `RichDocumentWriterChrome.kt`, `DocumentsLibraryScreen.kt`, `PdfEditorScreen.kt` y `RichDocumentWriterDialog.kt`.
   - **Blindaje de diseño y accesibilidad:** aplicados `maxLines`, `TextOverflow.Ellipsis`, `weight(1f)` y desplazamiento horizontal donde corresponde para evitar recortes en inglés a `360 dp` y `fontScale = 1.3f`; corregidos en `PdfEditorComponents.kt` (`EditorMinimalHeader`) los `IconButton` a `Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)` tras ser detectados con `40 dp` por la nueva prueba rigurosa.
4. **Pruebas rigurosas y evolutivas (Rust + Kotlin/Robolectric/Compose):**
   - **`rust/nextscan-core/tests/engine_real_tests.rs`:** actualizadas las 3 pruebas obsoletas tras cambios de firmas (`PdfShapeRequest` con `opacity`/`fill_alpha`, `PdfQuickStampRequest` con `family_class`/`custom_ttf_bytes`, y nombres de recursos con sufijo de objeto `GSNextScanFl*`/`GSNextScanStFill*`/`FNextScanStB*`/`FNextScanStR*`) y añadidas **3 pruebas rigurosas de regresión**: formas con opacidad + sello con TTF incrustado, edición sobre página con `/Rotate 90` y `/CropBox` desplazado, y compresión PDF preservando `/SMask` de firma sin envolver `/DCTDecode` en `/FlateDecode`.
   - **`app/src/test/kotlin/com/nextscan/app/NextScanStabilizationRigorousTest.kt` [nuevo]:** 5 pruebas exigentes cubriendo presupuesto adaptativo en disco + Undo/Redo exacto bit a bit + descarte sin residuos, limpieza *one-shot* de temporales huérfanos sin tocar la bóveda, auditoría estricta ISO 32000-1 (validación real de `startxref`, tabla `xref` por objeto, `/Info`, `/ID`, `/CropBox`, descompresión real con `java.util.zip.Inflater` y WinAnsi), cola FIFO con `(+N en cola)` y tope de cola, y UI en inglés a `360 dp` + `fontScale = 1.3f` con verificación real de objetivos táctiles `≥ 48 dp`.

### Archivos afectados
- **Nuevos:** `ui/theme/NextScanStringsEs.kt`, `ui/theme/NextScanStringsEn.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanStabilizationRigorousTest.kt`.
- **Modificados:** `NextScanApplication.kt`, `data/storage/EditorWorkingDraftManager.kt`, `data/storage/SharedPdfCacheHelper.kt`, `data/storage/PublicDownloadsExporter.kt`, `data/pdf/LocalPdfStreamBuilder.kt`, `data/pdf/RichDocumentPdfPrimitives.kt`, `data/pdf/RichDocumentPdfCompiler.kt`, `ui/theme/NextScanI18n.kt`, `ui/viewmodel/DraftSessionCoordinator.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/screens/PdfEditorScreen.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/screens/RichDocumentWriterDialog.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/LibraryTopHeader.kt`, `ui/components/ThemeModeControls.kt`, `ui/components/VisualEffectsDialog.kt`, `ui/components/CreateDocumentSheets.kt`, `ui/components/DocumentLibraryDialogs.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/VaultManagementSheets.kt`, `ui/components/SaveAndConvertSheets.kt`, `ui/components/ScannerOverlayControls.kt`, `ui/components/ScannerBatchSheet.kt`, `ui/components/PdfEditorComponents.kt`, `ui/components/EditorFloatingBar.kt`, `ui/components/EditorMultiSelectBars.kt`, `ui/components/EditorToolsBottomSheet.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/components/RichDocumentWriterChrome.kt`, `rust/nextscan-core/src/pdf_compress.rs`, `rust/nextscan-core/tests/engine_real_tests.rs`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- Se dividieron los diccionarios de cadenas en `NextScanStringsEs.kt` y `NextScanStringsEn.kt` para respetar estrictamente la regla arquitectónica de `≤ 400` líneas por archivo.
- Se eligió limpieza *one-shot* acotada al arranque (en lugar de `WorkManager` periódico) para mantener el principio de cero consumo en segundo plano y batería intacta.
- Las pruebas rigurosas no se relajaron ante un fallo real de accesibilidad en `EditorMinimalHeader` (`40 dp`), sino que se corrigió el código de producción (`sizeIn(minWidth = 48.dp, minHeight = 48.dp)`).

### Estado actual del sistema
- **Versión:** `2.3.3` (`versionCode = 37`).
- **Validaciones ejecutadas en el entorno cloud Android:**
  - `./gradlew :app:testDebugUnitTest detekt --console=plain`: ✅ **`143/143` pruebas aprobadas** (`5/5` nuevas en `NextScanStabilizationRigorousTest` + `ArchitectureStandardsTest` confirmando `≤ 400` líneas en todo `.kt`/`.rs` y `0` `.unwrap()`/`.expect()` en Rust) y `:app:detekt` **`0` incidencias**.
  - `compile_applet`: ✅ Compilación Android exitosa.
- **Pendiente en máquina local / CI (el contenedor cloud Android no incluye `cargo`/`rustc`):**
  - Ejecutar `cd rust/nextscan-core && cargo test && cargo clippy --all-targets -- -D warnings` y recompilar las librerías nativas `.so` (`./scripts/build_rust_android.sh` o `.\scripts\build_rust_android.ps1`) para empaquetar el ajuste de `pdf_compress.rs` en el binario nativo.

---

## Registro de Cierre — Parche DevSecOps y QA Integral `v2.3.4` (`Compilación 38`)

### Qué cambió y por qué
Se aplicaron como parche SemVer (`2.3.3` → `2.3.4`, `versionCode = 38`) las **9 remediaciones (`H-01` a `H-09`)** derivadas de la auditoría forense DevSecOps y QA, junto con una suite rigurosa de regresión que además cazó y corrigió un bucle de re-medición en `RenameDocumentDialog`:
1. **`H-01` (Sesión biométrica solo en RAM y caducidad estricta de gracia `45 s`):**
   - `MainActivity.kt` y `NextScanViewModel.kt`: eliminados `KEY_VAULT_UNLOCKED` y `onSaveInstanceState`; la sesión desbloqueada sobrevive rotaciones únicamente mediante `viewModel.isSessionUnlockedInProcess` (muere ante muerte de proceso). En `onResume()` se valida `shouldRelockAfterPicker(now, relockAfterPickerDeadlineMs)` para rebloquear de inmediato si el usuario superó los `45 s` fuera del selector del sistema.
2. **`H-02` (Validación de URIs y lectura acotada anti-OOM en OCR y fuentes):**
   - `DocumentSecurityValidator.kt`: añadido `readStreamBounded(input, maxBytes, overflowMessage)` para abortar lecturas de flujos sobredimensionados sin provocar OOM.
   - `OcrLanguageManager.kt`, `NextScanV2DialogsHost.kt` y `NextScanRootHelpers.kt`: `importDictionaryFromUri`, `importTrainedDataFromUri` y `fontPicker` ahora validan esquema/autoridad con `validateIncomingUris`, operan en `Dispatchers.IO` y leen mediante `readStreamBounded` (`MAX_FONT_BYTES = 2 MB` para fuentes; límite acotado para `.traineddata`).
3. **`H-03` (Limpieza inmediata de secretos en RAM y anti-doble envío de contraseña):**
   - `MainActivity.kt`: `lockVaultImmediately()` limpia `viewModel.isSessionUnlockedInProcess = false`, sobrescribe en ceros `viewModel.safStaging.clearAll()` y cancela `CancelPendingPdfPassword` / `CancelPendingSafeReadImport`.
   - `PdfSecurityDialogs.kt`: `PdfPasswordUnlockDialog` bloquea envíos y cierres duplicados mediante `submitted`.
4. **`H-04` (Endurecimiento OOXML y analizador hOCR lineal sin doble decodificación):**
   - `OoxmlPackageWriters.kt`: validado `hexColor` con `^[0-9A-Fa-f]{6}$` (respaldo seguro `111114`), acotado `halfPoints` y reescrito `escapeXml` por puntos de código Unicode para depurar caracteres ilegales en XML 1.0 (`0x00..0x1F`, `0x7F`, sustitutos huérfanos `0xD800..0xDFFF`, `0xFFFE`, `0xFFFF`).
   - `HocrWordParser.kt`: reemplazado el regex con backtracking por escaneo lineal `O(n)` acotado (`MAX_HOCR_CHARS = 2_000_000`, `MAX_PARSED_WORDS = 50_000`) y decodificación de entidades HTML/numéricas en una sola pasada (`ENTITY_REGEX`), erradicando la doble decodificación (`&amp;lt;`).
5. **`H-05` (Prevención de carreras de concurrencia en ViewModel, biometría y UI):**
   - `NextScanViewModel.kt`: serializados `deleteDocument`, `MoveToFolder` y `DiscardEditorSession` a través de `launchBusyTask(..., queueIfBusy = true)`.
   - `MainActivity.kt`: `handleToggleBiometricLock()` protegido con `if (promptInFlight) return`.
   - `NextScanRootHelpers.kt`: guardia `isDownloading` en `GlobalFontManagementDialogHost` y guardias `AtomicBoolean` en `exportToGallery` y `convertSaf`.
   - `RichDocumentWriterDialog.kt`: guardia síncrona `if (isCompiling) return@RichDocTopBar`, instantánea inmutable `draftSnapshot` y aviso visible al alcanzar `RichDocumentDraftStore.MAX_BLOCKS` (`120`) al insertar o duplicar bloques.
6. **`H-06` (Detección *fail-closed* de `/OpenAction` indirecto en escaneo *streaming*):**
   - `PdfDictionaryTokenScanner.kt`: `scanFileStreaming` acumula `pendingAutoRefs` entre bloques, omite cadenas literales `(...)` y activa `hasAutoUri = true` en modo *fail-closed* si coexiste `/URI`.
7. **`H-07` (Verificación *fail-closed* de actualizaciones y guardia de `.so` en Release):**
   - `SecureAppUpdateChecker.kt`: exige `author.login == "sthanfv"` sin excepciones (rechaza JSON sin `author` o con `login` vacío).
   - `app/build.gradle.kts`: enlazada `verifyNativeLibsPresentForRelease` como dependencia automática de `assembleRelease` y `bundleRelease`.
8. **`H-08` (Caché de compartición efímera `30 min`, escritura atómica y purga inmediata):**
   - `SharedPdfCacheHelper.kt` y `DocumentVaultRepository.kt`: reducida `STALE_AGE_MS` a `30 min`, escritura atómica `.tmp → rename` con sufijo aleatorio de 8 caracteres y llamada a `purgeAllSharedCopies(context)` en `moveDocumentToTrash`, `deleteTrashedPermanently`, `emptyTrash` y `deleteDocument`.
   - `OcrResultDialog.kt` y `NextScanRootScreen.kt`: propagado `onBeforeShare = onSystemPickerLaunching` al compartir texto OCR.
9. **`H-09` (Validación de entrada en renombrado y clasificación estricta de intents):**
   - `DocumentLibraryDialogs.kt`: `RenameDocumentDialog` limita a `72` caracteres con contador visible, bloquea doble clic, garantiza `heightIn(min = 48.dp)` y fija `DialogProperties(usePlatformDefaultWidth = false)` + `fillMaxWidth(0.92f).widthIn(max = 480.dp)` (solucionando un bucle real de re-medición en Material 3 `AlertDialog` detectado por la nueva prueba Compose UI).
   - `IncomingIntentParser.kt`: valida MIME antes de clasificar `ACTION_VIEW` como PDF y solo limpia `intent.action = null` cuando la carga es aceptada.

### Archivos afectados
- **Versión y compilación:** `version.properties` (`2.3.4` / `VERSION_CODE=38`), `rust/nextscan-core/Cargo.toml` (`2.3.4`), `app/build.gradle.kts`.
- **Producción Kotlin:** `MainActivity.kt`, `IncomingIntentParser.kt`, `NextScanRootScreen.kt`, `NextScanRootHelpers.kt`, `NextScanV2DialogsHost.kt`, `core/DocumentSecurityValidator.kt`, `core/PdfDictionaryTokenScanner.kt`, `data/export/OoxmlPackageWriters.kt`, `data/ocr/HocrWordParser.kt`, `data/ocr/OcrLanguageManager.kt`, `data/storage/SharedPdfCacheHelper.kt`, `data/storage/DocumentVaultRepository.kt`, `data/updates/SecureAppUpdateChecker.kt`, `ui/viewmodel/NextScanViewModel.kt`, `ui/components/PdfSecurityDialogs.kt`, `ui/components/DocumentLibraryDialogs.kt`, `ui/components/OcrResultDialog.kt`, `ui/screens/RichDocumentWriterDialog.kt`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/NextScanSecurityPatch234Test.kt` (nuevo, 9 pruebas adversarias de regresión).
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idéntico byte a byte), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- Se mantuvo la compatibilidad de pruebas locales privadas en `OcrLanguageManager` (`allowPrivateFileScheme = true` por defecto para caché interna y `false` obligatorio desde el selector SAF en `NextScanV2DialogsHost.kt`).
- Se enlazó `verifyNativeLibsPresentForRelease` únicamente a `assembleRelease`/`bundleRelease` para proteger publicaciones oficiales sin bloquear compilaciones Debug o entornos sin `cargo-ndk`.
- Al detectar el `AppNotIdleException` en `h09` sobre `RenameDocumentDialog`, se investigó la causa raíz y se corrigió en producción aplicando `DialogProperties(usePlatformDefaultWidth = false)` + ancho acotado y contenedor `Column`, igual que en los diálogos de `PdfSecurityDialogs.kt`.

### Estado actual del sistema
- **Versión:** `2.3.4` (`versionCode = 38`).
- **Validaciones ejecutadas:**
  - `./gradlew :app:verifyNativeLibsPresentForRelease --console=plain`: ✅ **Comportamiento *fail-closed* verificado** y corregido un fallo de *Configuration Cache* de Gradle 9 en `app/build.gradle.kts` (ahora captura `layout.projectDirectory.dir("src/main/jniLibs").asFile` fuera de `doLast` y valida `!soFile.isFile || soFile.length() == 0L`, sin errores de serialización y enlazado al grafo de `:app:assembleRelease` y `:app:bundleRelease`). En este contenedor cloud sin Rust/NDK reporta correctamente la ausencia de `libnextscan_core.so` para `[arm64-v8a, armeabi-v7a]`.
  - `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL`** (`:app:detekt` `0` incidencias, `:app:testDebugUnitTest` **`152/152` pruebas aprobadas** —incluyendo `9/9` nuevas en `NextScanSecurityPatch234Test` y `ArchitectureStandardsTest`— y `:app:lintDebug` **`0` errores**, con `Configuration cache entry stored`).
  - `compile_applet`: ✅ Compilación Android Debug exitosa.
- **Pendiente en equipo local / CI antes de publicar el APK Release `v2.3.4`:**
  - Recompilar los `.so` con `./scripts/build_rust_android.sh` (o `.\scripts\build_rust_android.ps1`) y ejecutar `./gradlew :app:verifyNativeLibsPresentForRelease :app:assembleRelease` (que ahora exige automáticamente la presencia no vacía de `libnextscan_core.so` en `arm64-v8a` y `armeabi-v7a` con caché de configuración limpia).

---

## Registro de Cierre — Lanzamiento `v2.4.1` (`Compilación 39`) — Remediación Post-Merge AI Studio, Binarios Nativos `.so` y Release Público Limpio

### Qué cambió y por qué
1. **Continuidad SemVer y `versionCode` creciente sobre `v2.4.0` (`version.properties`, `rust/nextscan-core/Cargo.toml`, `README.md`):**
   - Al resolver conflictos en AI Studio (`29799b2`), la versión había retrocedido a `2.3.4` (`versionCode = 38`), lo que bloqueaba la detección de actualización OTA (`SecureAppUpdateChecker`: `2.3.4 < 2.4.0`) y la actualización sobre `v2.4.0` (`versionCode = 38`). Se restauró la progresión monotónica subiendo a **`2.4.1` (`versionCode = 39`)**.
2. **Restauración y limpieza de `CHANGELOG.md` orientado al usuario (`CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md`):**
   - Restaurada la sección `[2.4.0]` sobrescrita en el merge y reescrita `[2.4.1]` en estricto formato *Keep a Changelog 1.1.0* para público general (cero nombres de clases, métodos, constantes o archivos internos), sincronizada byte a byte con `app/src/main/assets/CHANGELOG.md`.
3. **Limpieza del repositorio (`public/`):**
   - Eliminada la captura temporal `public/assets/aistudio/Screenshot_20261229-104304_Brave_f565cd13.png` filtrada durante la edición externa.
4. **Compilación nativa Rust y validación integral Android Release:**
   - Validada la suite ampliada de Rust (`17/17` pruebas reales incluyendo rotación/CropBox, formas estilizadas + sello TTF y compresión sin envolver `/DCTDecode` en `/FlateDecode`) con `0` warnings en Clippy.
   - Recompilados binarios nativos `libnextscan_core.so` en Release (`arm64-v8a`: `2,139,912` bytes / `2.04 MB`, `armeabi-v7a`: `1,368,460` bytes / `1.31 MB`) verificados automáticamente por `:app:verifyNativeLibsPresentForRelease`.

### Estado actual del sistema
- **Versión:** `2.4.1` (`versionCode = 39`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ **`17/17` pruebas reales aprobadas**, `0` warnings.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`BUILD SUCCESSFUL in 15m 9s`** (**`152/152` pruebas aprobadas**, `:app:verifyNativeLibsPresentForRelease` OK, Detekt `0` incidencias, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado (`CN=sthanfv`):**
  - `NextScan-v2.4.1-R8-instalable.apk`: `22,836,011` bytes (`21.78 MB`) | SHA-256 `D3A8403ACA47D1B15E2D5B2EA45FBAB5AF1B2A352DDB276E185B121AB44670B4`.






---

## Registro de Cierre — Parche Unificado `v2.4.2` (`Compilación 40`) — Estudio de Hoja Limpio, Marco Exacto de Imagen, Ruta Explícita en Descargas e Inglés 100 %

### Qué cambió y por qué
1. **Recuadro de selección ajustado al contorno real de las imágenes y ventana amplia de texto en vivo (`DirectStudioFontActions.kt`, `DirectStudioCanvas.kt`, `PageComposerOverlaysHost.kt`, `ComposerLayerNode.kt`, `AutoTextPaginator.kt`, `DirectStudioDialogs.kt`):**
   - `createPickedImageBox` inspecciona las dimensiones reales de la foto (`inJustDecodeBounds`) y calcula la relación de aspecto normalizada respecto a la hoja PDF para que las fotos verticales, cuadradas u horizontales nazcan sin aire vacío a los lados y puedan acercarse limpiamente hasta los bordes; `computeAspectLockedImageResize` + `resizeComposerLayerNorm` mantienen la proporción bloqueada al redimensionar.
   - `FloatingInlineTextEditorDialog` ampliado (`minLines = 6`, `maxLines = 11`) con vista previa en vivo de alineación (`Izquierda / Centro / Derecha / Justificado`), **Negrita** y **Cursiva** dentro del cuadro de escritura, contador inteligente de capacidad estimada en la hoja actual (`En esta hoja: N / ~M caracteres`) y **tope duro estricto en `60 000` caracteres** con aviso inmediato.
2. **Reorganización de «Editar hoja» en 1 barra superior + 1 barra inferior conservando la estética Material 3 / Mica (`PageComposerToolbar.kt`, `PageComposerUnifiedDock.kt`, `DirectPageStudioDialog.kt`):**
   - Unificados `Deshacer`, `Rehacer`, selector de páginas y el botón principal **`Guardar` / `Save`** en `PageComposerHeaderBar`.
   - Creado `PageComposerUnifiedBottomDock` con acceso directo en `360 dp` a **`Texto`, `Escribir`, `Estilo`, `Formas`, `Resaltar`, `Imagen`, `Firma` y `+ Hoja`**, ocultando `SmartFontDiagnosisBanner` en PDFs nuevos en blanco para maximizar el área visible de la hoja.
3. **Ubicación explícita de archivos guardados y copia en 1 toque a `Descargas/NextScan` (`DocumentActionsBottomSheet.kt`, `DocumentLibraryComponents.kt`, `SaveAndConvertSheets.kt`):**
   - Añadida la tarjeta `ficha_ubicacion_documento` en el menú `⋮` de cada PDF explicando que vive protegido en la **Bóveda privada de NextScan** junto al botón directo `accion_doc_guardar_descargas` que exporta una copia visible a **`Almacenamiento interno / Descargas / NextScan / <nombre>.pdf`** y muestra la ruta exacta en pantalla.
4. **Cobertura bilingüe `ES/EN` al 100 % con guardia arquitectónica automática (`NextScanI18n.kt`, `GlassTier.kt`, `PageComposerModels.kt` y `32+` componentes UI + `ArchitectureStandardsTest.kt`):**
   - Añadido helper composable `tr(es, en)` y traducidos todos los textos, etiquetas, subtítulos y `contentDescription` pendientes en `ui/components/` y `ui/screens/`.
   - Añadida la prueba automática `interfazUsuarioMantieneCoberturaBilingueSinLiteralesEspanolesSueltos` en `ArchitectureStandardsTest.kt` y la suite de regresión `NextScanPolishV242Test.kt` (`5` pruebas nuevas en total, subiendo de `152` a `157`).

### Archivos afectados
- **Versión y compilación:** `version.properties` (`2.4.2` / `VERSION_CODE=40`), `rust/nextscan-core/Cargo.toml` (`2.4.2`), `app/src/main/jniLibs/arm64-v8a/libnextscan_core.so`, `app/src/main/jniLibs/armeabi-v7a/libnextscan_core.so`.
- **Producción Kotlin:** `NextScanRootScreen.kt`, `core/GlassTier.kt`, `domain/model/PageComposerModels.kt`, `data/pdf/AutoTextPaginator.kt`, `ui/theme/NextScanI18n.kt`, `ui/components/PageComposerUnifiedDock.kt` (nuevo), `ui/components/DocumentActionsBottomSheet.kt` (nuevo), `ui/components/DirectPageStudioDialog.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/DirectStudioControls.kt`, `ui/components/DirectStudioDialogs.kt`, `ui/components/DirectStudioFontActions.kt`, `ui/components/DirectStudioFontDialog.kt`, `ui/components/DirectStudioStylePanel.kt`, `ui/components/PageComposerToolbar.kt`, `ui/components/PageComposerOverlaysHost.kt`, `ui/components/ComposerLayerNode.kt`, `ui/components/ComposerSelectionOverlay.kt`, `ui/components/ComposerFloatingActionPill.kt`, `ui/components/ComposerShapeStampSheets.kt`, `ui/components/ComposerVectorStyleSheet.kt`, `ui/components/PageSelectionModeChip.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/SaveAndConvertSheets.kt`, `ui/components/AppendPagesDialog.kt`, `ui/components/AppUpdateDialog.kt`, `ui/components/ChangelogHistoryDialog.kt`, `ui/components/CropQuadOverlay.kt`, `ui/components/LanguageAndOcrSheets.kt`, `ui/components/PdfAnnotateDialogs.kt`, `ui/components/PdfEditorDialogsHost.kt`, `ui/components/PdfHighlightDialog.kt`, `ui/components/PdfImageOverlayDialog.kt`, `ui/components/PdfRangeDialog.kt`, `ui/components/PdfSecurityDialogs.kt`, `ui/components/PrecisionPlacementHandle.kt`, `ui/components/RichDocPageSetupSheet.kt`, `ui/components/RichDocumentBlockEditorSheet.kt`, `ui/components/RichDocumentBlockEditors.kt`, `ui/components/ScannedPagePreviewDialog.kt`, `ui/components/ScannerBatchFilmstripBar.kt`, `ui/components/ScannerCameraComponents.kt`, `ui/components/SignaturePadDialog.kt`, `ui/components/SignaturePlacementStep.kt`, `ui/components/VisualEffectsDialog.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/screens/ScannerScreen.kt`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/ArchitectureStandardsTest.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanPolishV242Test.kt` (nuevo).
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idéntico byte a byte), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- En `PageComposerUnifiedBottomDock`, los controles **`Texto`, `Escribir`, `Estilo`, `Formas` y `Resaltar`** se colocaron en primer plano con espaciado compacto (`heightIn(min = 48.dp)`) para que quepan sin desplazamiento horizontal en pantallas estrechas de `360 dp` y estén disponibles incluso antes de seleccionar un párrafo.
- En `DirectPageStudioDialog`, `SmartFontDiagnosisBanner` se oculta en documentos nuevos en blanco (`smartProfile == null && missingExternalFont == null`) y se muestra únicamente cuando un PDF existente aporta diagnóstico tipográfico real o requiere descargar una fuente externa.

### Estado actual del sistema
- **Versión:** `2.4.2` (`versionCode = 40`).
- `cargo clippy --all-targets -- -D warnings && cargo test`: ✅ **`17/17` pruebas reales aprobadas**, `0` warnings.
- `.\scripts\build_rust_android.ps1`: ✅ `libnextscan_core.so` compilados en Release (`arm64-v8a`: `2,139,912` bytes, `armeabi-v7a`: `1,368,476` bytes).
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`BUILD SUCCESSFUL in 12m 10s`** (**`157/157` pruebas aprobadas**, `:app:verifyNativeLibsPresentForRelease` OK, Detekt `0` incidencias, `lintDebug` + `lintVitalRelease` + R8 Full Mode limpios).
- **APK oficial firmado listo localmente (`CN=sthanfv`, pendiente confirmación final del usuario para push/release en GitHub):**
  - `NextScan-v2.4.2-R8-instalable.apk`: `22,836,607` bytes (`21.78 MB`) | SHA-256 `3E15D65BE71AC4480BAF87E41451EA8675DAFD70D887DF38795BF3583210DB9B`.


---

## Registro de Avance — Bloque A «Cristal Vivo» (Plan Maestro A → E, sin publicar aún)

### Qué cambió y por qué
1. **Motor visual nativo «Cristal Vivo» (Windows 11 Mica + HyperOS 4 + iOS 26 Liquid Glass) respetando la preferencia del usuario (`Automático / Dinámico / Translúcido / Sólido`):**
   - `NextScanGlassTokens.kt`: calibrados tintes translúcidos (`0.74f`), radio de desenfoque nativo `24 dp`, arista especular superior (`borderBrush`) y velo luminoso superior (`topSheenBrush`) como instancias pre-alocadas (cero GC en scroll 120 Hz) verificadas por contraste matemático WCAG 2.1 AA (`≥ 4.5:1` sobre blanco y negro puros).
   - `NextScanGlass.kt`: añadido lienzo ambiental GPU en un solo pase `Modifier.micaAmbientCanvas(isDark)`, micro-animación física `Modifier.nextScanSpringPress(interactionSource)` y el contenedor estándar **`NextScanGlassSurface`**, que aísla la capa de vidrio en un `Box(Modifier.matchParentSize().nextScanGlass(...))` detrás de los controles interactivos para evitar que el recorte/blur interfiera con los toques táctiles o invalide el shader en cada onda *ripple*.
   - `NextScanTheme.kt`: `NextScanLiquidBackdrop` migrado a `micaAmbientCanvas(isDark)` en niveles `LITE` y `REAL`, manteniendo `FLAT` 100 % sólido y sin costo extra de GPU.
2. **Aplicación uniforme en toda la interfaz sin tocar las áreas de trabajo (hojas PDF, miniaturas, recorte, firma y lupa siguen 100 % planas y nítidas):**
   - `DocumentsLibraryScreen.kt`: cabecera flotante `cabecera_cristal_biblioteca` con capa de vidrio aislada sobre el scroll de portadas (`hazeSource` en `REAL`, degradado translúcido en `LITE`, sólido en `FLAT`).
   - `PageComposerToolbar.kt`, `PageComposerUnifiedDock.kt`, `ComposerFloatingActionPill.kt` y `RichDocumentWriterChrome.kt`: todas las barras superiores, inferiores y la cápsula flotante contextual usan `NextScanGlassSurface` con transición consistente entre `FLAT` y `LITE` (sin desenfoque costoso encima del lienzo de edición).
3. **Pruebas y verificación:**
   - `GlassSkinStandardsTest.kt`: ampliadas las pruebas con verificación de identidad referencial de `topSheenBrush`, visibilidad de `cabecera_cristal_biblioteca` y nueva prueba `superficieCristalVivoAislaToquesEnTodosLosTiersYRespetaPreferencia` validando clics dentro de `NextScanGlassSurface` en `REAL`, `LITE` y `FLAT`.
   - `.\gradlew.bat verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL`** (Detekt `0` incidencias, **`158/158` pruebas en verde** incluyendo `GlassSkinStandardsTest`, `NextScanVaultV110Test`, `NextScanPolishV242Test` y `ArchitectureStandardsTest`, `lintDebug` limpio).

### Archivos afectados
- **Producción Kotlin:** `ui/theme/NextScanGlassTokens.kt`, `ui/theme/NextScanGlass.kt`, `ui/theme/NextScanTheme.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `ui/components/PageComposerToolbar.kt`, `ui/components/PageComposerUnifiedDock.kt`, `ui/components/ComposerFloatingActionPill.kt`, `ui/components/RichDocumentWriterChrome.kt`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/GlassSkinStandardsTest.kt`.
- **Documentación:** `MEMORY.md`, `hoja_de_ruta_evolucion_nextscan.md`.

### Decisiones técnicas tomadas
- **Aislamiento de la capa de vidrio (`NextScanGlassSurface`):** al diagnosticar un fallo de `performClick()` en los botones de la cabecera flotante durante las pruebas reales de Compose/Robolectric, se comprobó que aplicar `.nextScanGlass(...)` directamente sobre un contenedor padre con `IconButton` hijos podía interferir con el *hit-testing*. Separar el vidrio en un nodo hermano `Modifier.matchParentSize().nextScanGlass(...)` detrás del contenido interactivo resolvió la causa raíz al 100 % y mejora el rendimiento GPU al evitar que las ondas táctiles invaliden el desenfoque.

### Estado actual del sistema
- **Bloque A:** ✅ Completado y validado localmente (`verifyAll` en verde, sin commit ni release aún a la espera de avanzar al **Bloque B** o agrupar según el plan maestro).

## Bloque B — Biblioteca inteligente y bilingüe total (2026-12-29)

### Qué cambió y por qué
1. **Favoritos / Fijados arriba con persistencia atómica y respaldo ZIP:**
   - `ScanModels.kt`: añadido `isPinned: Boolean = false` a `PdfDocumentEntry` y los filtros virtuales `LIBRARY_FILTER_RECENT` (últimos 7 días), `LIBRARY_FILTER_PINNED` y `LIBRARY_RECENT_WINDOW_MS`.
   - `VaultMetadataStore.kt`: ampliado `.vault_meta.json` con la clave `"pinned"` (array JSON) manteniendo retrocompatibilidad con archivos que solo tengan `"folders"`; lectura/escritura atómica `.tmp → rename`, migración en `renameDocId` y limpieza en `removeDocId`.
   - `VaultBackupManager.kt` y `DocumentVaultRepository.kt`: incluidos los fijados en el manifiesto ZIP (`nextscan_manifest.json`) y en la restauración; añadidos `setDocumentPinned`, `toggleDocumentPinned` y `createShareMultiplePdfsIntent` (`Intent.ACTION_SEND_MULTIPLE` con `ClipData` y `FLAG_GRANT_READ_URI_PERMISSION`).
   - `PublicDownloadsExporter.kt`: añadido `saveMultiplePdfsToDownloads` cooperativo (`ensureActive()` + `yield()`) para guardar varios PDFs en lote en `Descargas/NextScan/`.
2. **Selección múltiple en lote y filtros rápidos en la biblioteca:**
   - `NextScanUiState.kt`, `VaultLibraryOperations.kt` y `NextScanViewModel.kt`: añadidas `TogglePinDocument`, `ClearBatchSelection`, `SelectAllVisible`, `MoveSelectedToFolder` y `DeleteSelectedToTrash` (cerrando visor/editor si el documento abierto se mueve a la papelera).
   - `LibrarySelectionAndFilters.kt` (nuevo): `filterAndSortLibraryDocuments` (siempre fijados arriba), `LibraryFilterAndSortBar` con chips **Todos**, **Recientes** (`chip_filtro_recientes`), **Fijados** (`chip_filtro_favoritos`, visible cuando hay fijados o está activo) y carpetas, más la barra contextual «Cristal Vivo» `LibraryBatchSelectionBar` (Compartir, Carpeta, Descargas, Unir ≥ 2 y Papelera, objetivos `≥ 48 dp` con scroll horizontal para `360 dp`).
   - `DocumentLibraryDialogs.kt`, `DocumentLibraryComponents.kt`, `DocumentActionsBottomSheet.kt` y `DocumentsLibraryScreen.kt`: trasladada `LibraryFilterAndSortBar` para mantener `≤ 400` líneas, añadidos `BatchMoveToFolderDialog`, `BatchDeleteConfirmDialog`, insignia de fijado `doc_pinned_badge_<id>` y opción **Fijar arriba / Quitar de fijados** en el menú `⋮`.
3. **Traducción ES/EN al 100 % de avisos del `ViewModel`, errores y progreso:**
   - `NextScanNoticeTranslator.kt` (nuevo): traductor centralizado con mapa exacto, reglas `Regex` precompiladas y conservación de sufijos de cola `(+N en cola)` → `(+N queued)` para todos los avisos de `NextScanViewModel`, `VaultLibraryOperations`, `DraftSessionCoordinator`, `PdfEditorMutationResolver`, `V2SecurityAndOcrOperations`, `ScanBatchOperations`, `ScanBatchQueueCoordinator`, `PdfDocumentOperations`, `MainActivity`, `NextScanRootHelpers`, `DocumentSecurityValidator`, `OfflineOcrEngine`, `DocumentVaultRepository` y `PdfViewerSession`.
   - `NextScanRootScreen.kt` y `MainActivity.kt`: aplicados `NextScanNoticeTranslator.localize(...)` en snackbars, barra de progreso y `BiometricLockGate`, conectado `onShareMultiplePdfs` y los callbacks de selección múltiple / fijado / descargas en lote.

### Archivos afectados
- **Modelos y almacenamiento:** `domain/model/ScanModels.kt`, `data/storage/VaultMetadataStore.kt`, `data/storage/VaultBackupManager.kt`, `data/storage/DocumentVaultRepository.kt`, `data/storage/PublicDownloadsExporter.kt`.
- **Estado y ViewModel:** `ui/viewmodel/NextScanUiState.kt`, `ui/viewmodel/VaultLibraryOperations.kt`, `ui/viewmodel/NextScanViewModel.kt`.
- **Tema e interfaz:** `ui/theme/NextScanNoticeTranslator.kt` (nuevo), `ui/components/LibrarySelectionAndFilters.kt` (nuevo), `ui/components/DocumentLibraryDialogs.kt`, `ui/components/DocumentLibraryComponents.kt`, `ui/components/DocumentActionsBottomSheet.kt`, `ui/screens/DocumentsLibraryScreen.kt`, `NextScanRootScreen.kt`, `MainActivity.kt`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/NextScanSmartLibraryBlockBTest.kt` (nuevo).
- **Documentación:** `MEMORY.md`.

### Decisiones técnicas tomadas
- Para mantener `NextScanRootScreen.kt` (`395` líneas), `DocumentLibraryDialogs.kt` y `LibrarySelectionAndFilters.kt` estrictamente bajo `400` líneas, se reubicaron `LibraryFilterAndSortBar` en `LibrarySelectionAndFilters.kt` y los diálogos de lote en `DocumentLibraryDialogs.kt`.
- El chip **Fijados** solo aparece cuando existe al menos un documento fijado o el filtro está seleccionado, manteniendo limpia la barra superior cuando no se usa.

### Estado actual del sistema
- **Bloque B:** ✅ Completado y validado localmente con pruebas dirigidas (sin `verifyAll`, sin `assembleRelease`, sin `commit`/`push` según modo ahorro de cuota):
  - `ArchitectureStandardsTest`, `NextScanVaultV110Test`, `NextScanPolishV242Test`: ✅ aprobados (`13/13`).
  - `NextScanSmartLibraryBlockBTest`: ✅ aprobado (`5/5`) — total **`18/18` pruebas en verde**.
- **Siguiente paso:** Bloque C (Editor de hojas nivel profesional).

## Bloque C — Editor de hojas nivel profesional (2026-12-29)

### Qué cambió y por qué
1. **Rotación y escala real con 2 dedos en imágenes, sellos y firmas:**
   - `PageComposerModels.kt`: añadido `rotationDeg: Float = 0f` (incluido en `equals`/`hashCode`) a `ImageBox`, `SignatureBox` y `StampBox`, además de `onStartMultiSelect` en `ComposerFloatingActions`.
   - `LocalPdfVectorWriter.kt` y `LocalPdfShapeOps.kt`: emitida matriz PDF `cm` rotada alrededor del centro `(cx, cy)` cuando `|rotationDeg| > 0.1f`, preservando el ángulo clásico `tilted` de los sellos cuando `rotationDeg == 0f`.
   - `ResilientScanEngine.kt`: delega automáticamente al respaldo vectorial puro Kotlin cuando un lote contiene capas con rotación personalizada, asegurando paridad exacta sin recompilar los `.so` todavía.
2. **Herramientas profesionales (`ComposerProTools.kt`, nuevo):**
   - Gestos de 2 dedos (`supportsTwoFingerTransform`, `effectiveLayerRotationDeg`, `normalizeAngleDeg`, `applyTwoFingerTransformToLayer`) acotados dentro de la hoja y sin afectar texto fijo.
   - Selección múltiple de capas (`moveLayersGroupNorm`, `duplicateLayersGroup`, `deleteLayersGroup` preservando parches de borrado de texto PDF original) + barra «Cristal Vivo» `ComposerMultiLayerBar` (`≥ 48 dp`, 100 % bilingüe ES/EN).
   - Historial unificado **Deshacer / Rehacer entre páginas** (`MultiPageComposerHistory` + `MultiPageHistoryEntry` simétrico con `page`, `beforeLayers` y `afterLayers`, hasta `30` pasos): al deshacer o rehacer salta automáticamente a la hoja exacta donde ocurrió cada edición.
   - **Guía rápida opcional de 3 pasos** (`ComposerGuidePreferences`, `ComposerQuickGuideBanner` no bloqueante y `ComposerQuickGuideDialog` reabrible con el botón `?` de la cabecera).
3. **Integración en el Compositor Visual:**
   - `ComposerLayerNode.kt`, `ComposerVectorLayerRenderers.kt`, `DirectStudioCanvas.kt`, `PageComposerToolbar.kt`, `PageComposerUnifiedDock.kt`, `ComposerFloatingActionPill.kt`, `ComposerSelectionOverlay.kt` y `DirectPageStudioDialog.kt` (`392` líneas, `≤ 400`).

### Archivos afectados
- **Modelos y motor PDF:** `domain/model/PageComposerModels.kt`, `data/pdf/LocalPdfVectorWriter.kt`, `data/pdf/LocalPdfShapeOps.kt`, `data/nativebridge/ResilientScanEngine.kt`.
- **Interfaz del Compositor:** `ui/components/ComposerProTools.kt` (nuevo), `ui/components/ComposerLayerNode.kt`, `ui/components/ComposerVectorLayerRenderers.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/PageComposerToolbar.kt`, `ui/components/PageComposerUnifiedDock.kt`, `ui/components/ComposerFloatingActionPill.kt`, `ui/components/ComposerSelectionOverlay.kt`, `ui/components/DirectPageStudioDialog.kt`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/NextScanProEditorBlockCTest.kt` (nuevo).
- **Documentación:** `MEMORY.md`.

### Decisiones técnicas tomadas
- **Historial simétrico entre páginas:** al ejecutar `NextScanProEditorBlockCTest`, se detectó que guardar solo `(currentPage, layers)` al hacer `undo()` provocaba que `redo()` no regresara a la hoja original del cambio. Se corrigió usando `MultiPageHistoryEntry(page, beforeLayers, afterLayers)`.
- **Guía no bloqueante:** se presenta como banner discreto solo mientras la hoja está vacía y el usuario no la haya cerrado, evitando interrumpir flujos existentes o pruebas Compose.

### Estado actual del sistema
- **Bloque C:** ✅ Completado y validado localmente con pruebas dirigidas (sin `verifyAll`, sin `assembleRelease`, sin `commit`/`push`):
  - `ArchitectureStandardsTest`, `NextScanComposerAndEditorV115Test`, `NextScanPolishV242Test`: ✅ aprobados (`14/14`).
  - `NextScanProEditorBlockCTest`: ✅ aprobado (`4/4`) — total **`18/18` pruebas en verde**.
- **Siguiente paso:** Bloque D (Escáner más inteligente y descarga OCR en 1 toque).

## Bloque D — Escáner más inteligente y descarga OCR en 1 toque (2026-12-29)

### Qué cambió y por qué
1. **Mejor detección de bordes en mesas claras (paridad Kotlin + Rust):**
   - `SobelEdgeDetector.kt` y `rust/nextscan-core/src/edge_detector.rs`: añadido segundo pase suave `detectLightSurfaceQuad` / `detect_light_surface_quad` para superficies claras (`borderBg >= 135`) con estirado de contraste `p5..p95 → 0..255`, Sobel percentil `88` (mín. `30`) y filtro de continuidad de ≥ 2 vecinos 8-conectados para eliminar ruido de veta/sensor.
   - `contrastFallback` / `detect_contrast_quad_fallback`: umbral adaptativo en fondos claros (`borderBg >= 145`: `(mad * 2 + 10).coerceIn(14, 26)`), manteniendo `28` en fondos oscuros.
2. **Pasarela HTTPS *fail-closed* para descarga OCR en 1 toque (`SecureOcrLanguageGateway.kt`, nuevo):**
   - Catálogo oficial `OFFICIAL_CATALOG` (`eng`, `por`, `fra`, `deu`, `ita`, `cat`) apuntando exclusivamente a `https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/<code>.traineddata`.
   - TLS 1.2/1.3 explícito, `instanceFollowRedirects = false` (máx. 2 saltos solo a hosts oficiales de GitHub), rechazo de `text/html`/`application/json`, lectura acotada `100 KB .. 25 MB` con reporte de progreso, verificación de firma Tessdata y tabla de offsets antes de instalar de forma atómica con `OcrLanguageManager.importTrainedDataBytes`.
   - Añadido `"SecureOcrLanguageGateway.kt"` a `allowedNetworkFiles` en `ArchitectureStandardsTest.kt`.
3. **UI de descarga en 1 toque y traducciones ES/EN:**
   - `LanguageAndOcrSheets.kt`: sección **«Descargar idiomas oficiales (1 toque)»** en `OcrLanguagesManagerSheet` con progreso por paquete, botones `≥ 48 dp` y ocultamiento automático de paquetes ya instalados.
   - `NextScanV2DialogsHost.kt` y `NextScanNoticeTranslator.kt`: cableada la descarga en segundo plano y añadidas las traducciones ES/EN de todos los avisos del gestor OCR.

### Archivos afectados
- **Detección de bordes:** `core/SobelEdgeDetector.kt`, `rust/nextscan-core/src/edge_detector.rs`.
- **Descarga OCR:** `data/ocr/SecureOcrLanguageGateway.kt` (nuevo), `ui/components/LanguageAndOcrSheets.kt`, `NextScanV2DialogsHost.kt`, `ui/theme/NextScanNoticeTranslator.kt`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/ArchitectureStandardsTest.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanScannerAndOcrBlockDTest.kt` (nuevo).
- **Documentación:** `MEMORY.md`.

### Estado actual del sistema
- **Bloque D:** ✅ Completado y validado localmente en el primer intento (sin `verifyAll`, sin `assembleRelease`, sin `commit`/`push`):
  - Rust (`cargo test`): ✅ **`17/17` pruebas en verde**.
  - Android dirigido (`NextScanScannerAndOcrBlockDTest`, `ArchitectureStandardsTest`, `NextScanV200CoreAndCryptoTest`, `NextScanV200UiAndE2ETest`): ✅ **`BUILD SUCCESSFUL`**.
- **Siguiente paso:** Bloque E (Pruebas instrumentadas en teléfono físico vía ADB y perfilado 60 fps) o cierre final con recompilación `.so` + `verifyAll :app:assembleRelease`.

## Bloque E — Pruebas instrumentadas en teléfono físico y perfilado (2026-12-29)

### Hardware real validado
- **Dispositivo:** Samsung Galaxy J7 Prime **`SM-G610F`** (serial ADB `3300aebadc113449`).
- **Sistema:** Android `9` (API `28`), ABI **`armeabi-v7a`** (32-bit), RAM total `2,881,584 kB` (~`2.8 GB`).
- **Nota:** El Redmi Note 10 Pro (`583dcc77`) no estaba conectado vía ADB en esta sesión.

### Qué se creó y ejecutó
1. **`NextScanDevicePipelineInstrumentedTest.kt` (nuevo en `app/src/androidTest/`):**
   - `jniRustProcesaDeteccionBordesEnVivoYComponePdfValido`: verifica carga real de `libnextscan_core.so` en `armeabi-v7a`, detección Sobel en plano Y sobre Rust JNI y validación de seguridad del PDF generado.
   - `visorYMiniaturasRenderizanPdfMultipaginaConPdfRendererReal`: renderiza 2 páginas con texto/forma/sello rotado usando `PdfViewerSession` + `PdfThumbnailLoader` reales.
   - `tesseractRealExtraeTextoEspanolYLiberaMemoriaSinFallos`: ejecuta `OfflineOcrEngine` real sobre un PDF temporal en `filesDir/documents/` (con limpieza en `finally`) y libera recursos nativos.
   - `bovedaFijadosYLoteFuncionanEnAlmacenamientoRealDelTelefono`: verifica guardado atómico, fijado arriba y `ACTION_SEND_MULTIPLE` real en el teléfono con limpieza en `finally`.
2. **Resultado `:app:connectedDebugAndroidTest`:**
   - ✅ **`7/7` pruebas aprobadas (`0` fallos, `0` omitidas)** sumando `NextScanHardwareSmokeTest` (3) y `NextScanDevicePipelineInstrumentedTest` (4).
   - **Nota:** en la primera corrida `tesseractRealExtraeTextoEspanolYLiberaMemoriaSinFallos` confirmó el escudo de seguridad real de `OfflineOcrEngine` al rechazar `cacheDir` (`SecurityException`). Se reubicó el temporal de prueba a `filesDir/documents/` con borrado en `finally`.
3. **Perfilado real ADB (`dumpsys gfxinfo` sobre APK Debug sin R8):**
   - Arranque en frío (`am start -W`): `WaitTime = 10215 ms` (`Status: timeout`).
   - Cuadros iniciales: `Total frames rendered: 4`, `Janky frames: 4 (100.00%)`, `50th: 350 ms`, `90th/95th/99th: 3300 ms`, `Number Missed Vsync: 2`, `Number Slow UI thread: 3`, `Number Slow bitmap uploads: 0`.
   - **Diagnóstico:** métricas tomadas en **build Debug sin R8 ni compilación AOT** sobre Exynos 7870 (2016) recién instalado; conviene repetir `gfxinfo` tras compilar el APK **Release R8** (y opcionalmente en `583dcc77` cuando se conecte).

### Archivos afectados
- `app/src/androidTest/kotlin/com/nextscan/app/NextScanDevicePipelineInstrumentedTest.kt` (nuevo).
- `MEMORY.md`.

### Estado actual del sistema
- **Bloques A, B, C, D y E:** ✅ Completados y validados localmente (sin `commit`, `push` ni release final en GitHub todavía).
- **Pendiente para publicación final (cuando el usuario lo indique):** recompilar `libnextscan_core.so` (`.\scripts\build_rust_android.ps1` para incluir los cambios del Bloque D en `edge_detector.rs`), correr `verifyAll :app:assembleRelease`, repetir medición `gfxinfo` sobre Release R8, y hacer commit/push/release.

## Cierre Release local — NextScan `v2.5.0` (`versionCode = 41`, 2026-12-29)

### Qué se actualizó y compiló
- Versión subida a **`2.5.0` (`VERSION_CODE = 41`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idéntico) y `README.md`.
- Librerías nativas Rust recompiladas con `.\scripts\build_rust_android.ps1` (incluyendo detección mejorada en mesas claras del Bloque D):
  - `arm64-v8a/libnextscan_core.so`: `2,142,288` bytes.
  - `armeabi-v7a/libnextscan_core.so`: `1,370,092` bytes.
- Ajustes de estilo Detekt (`MaxLineLength <= 160`) y modularidad (`<= 400` líneas):
  - Extraídos `NextScanLibraryRoute.kt` (desde `NextScanRootScreen.kt`) y `DirectStudioBottomAreaHost.kt` (desde `DirectPageStudioDialog.kt`, quedando en `397` líneas).
  - Ajustados saltos de línea en `MainActivity.kt`, `LanguageAndOcrSheets.kt`, `DocumentLibraryDialogs.kt`, `LocalPdfVectorWriter.kt` y `NextScanProEditorBlockCTest.kt`.

### Validaciones ejecutadas
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`BUILD SUCCESSFUL in 28m 38s`** (`:app:detekt` `0` errores, `:app:testDebugUnitTest` completo en verde, `:app:lintDebug` + `:app:lintVitalRelease` limpios, `:app:verifyNativeLibsPresentForRelease` OK y R8 Full Mode).

### Artefacto APK Release listo localmente (sin commit, push ni GitHub Release todavía)
- **Ruta:** `C:\workspace\NextScan\app\build\outputs\apk\release\app-release.apk`
- **Tamaño:** `22,886,731` bytes (~`21.8 MB`)
- **SHA-256:** `FF329482323728DB8FB6C8CB9F073DEE25632D164405165FA7E449DFCDE25AE7`

## Endurecimiento de los 5 puntos de auditoría técnica (2026-12-30)

### Qué cambió y por qué
1. **Punto 1 — Sincronización de documentación y política de red (`v2.5.0`):**
   - Actualizados `PRIVACY.md`, `SECURITY.md`, `ARCHITECTURE.md`, `README.md`, `docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md`, `app/src/main/AndroidManifest.xml` y `app/src/main/res/xml/network_security_config.xml` para reflejar de forma consistente `v2.5.0`, las 3 pasarelas HTTPS manuales (`SecureGoogleFontGateway`, `SecureAppUpdateChecker`, `SecureOcrLanguageGateway`) y los 6 dominios autorizados con `cleartextTrafficPermitted="false"`.
2. **Punto 2 — Integridad inmutable de diccionarios OCR:**
   - `SecureOcrLanguageGateway.kt` fijado al commit inmutable `65727574dfcd264acbb0c3e07860e4e9e9b22185` (tag `4.1.0` de `tesseract-ocr/tessdata_fast`).
   - Verificación *fail-closed* de huella SHA-256 real para los 6 idiomas oficiales (`eng`, `por`, `fra`, `deu`, `ita`, `cat`), traducción EN en `NextScanNoticeTranslator.kt` y pruebas unitarias actualizadas en `NextScanScannerAndOcrBlockDTest.kt` (incluyendo rechazo de payload alterado y rechazo de rama móvil `main`).
3. **Punto 3 — Modularización `≤ 400` líneas sin sentencias empaquetadas con `;`:**
   - Extraídos `DirectStudioStateHolder.kt` (`200L`), `DirectStudioOverlaysBridge.kt` (`139L`), `DirectStudioActionBuilders.kt` (`97L`), `DirectStudioCanvasGestures.kt` (`78L`), `PdfRawObjectParserHelpers.kt` (`168L`) y `ScannerDialogsHost.kt` (`232L`, incluyendo `captureScannerPhotoToBytes`).
   - Reescritos/expandidos sin sentencias empaquetadas con `;`: `DirectPageStudioDialog.kt` (`388L`), `DirectStudioCanvas.kt` (`382L`), `PdfRawObjectCodec.kt` (`280L`), `ScannerScreen.kt` (`372L`), `EditorToolsBottomSheet.kt` (`372L`) y `DocumentActionsBottomSheet.kt` (`279L`).
   - Guardia automatizada añadida en `ArchitectureStandardsTest.kt` para verificar cero `;` en código de estos 12 archivos y el cumplimiento de `≤ 400` líneas.
4. **Punto 4 — Cancelación cooperativa segura en corrutinas:**
   - Migradas las llamadas `runCatching` dentro de funciones `suspend` en los 12 archivos afectados (`PdfUniversalConverter.kt`, `PdfFontCatalogManager.kt`, `OfflineOcrEngine.kt`, `PageLayoutAnalyzer.kt`, `PdfExportAndPrintHelper.kt`, `PdfThumbnailLoader.kt`, `PdfViewerSession.kt`, `DocumentVaultRepository.kt`, `EditorWorkingDraftManager.kt`, `PublicDownloadsExporter.kt`, `ScanBatchOperations.kt`, `V2SecurityAndOcrOperations.kt`) a `runCancelSafeCatching` / `runSuspendCatching`.
   - Guardia automatizada añadida en `ArchitectureStandardsTest.kt` (`funcionesSuspendNoUsanRunCatchingCrudoParaPreservarCancelacionCooperativa`).
5. **Punto 5 — Pipeline CI Release ARM + Baseline Profile:**
   - `.github/workflows/ci.yml`: añadido job `release-build` dependiente de `rust-core` y `android-verify` que instala Android NDK r27 LTS (`27.2.12479018`), `cargo-ndk 4.1.2`, compila `libnextscan_core.so` (`./scripts/build_rust_android.sh`), ejecuta `./gradlew :app:assembleRelease --console=plain` y publica el APK Release junto con `release-sha256.txt`.
   - `app/src/main/baseline-prof.txt`: creado perfil ART (sintaxis HRF `L...` / `HSPL...`) con rutas críticas de arranque en frío, tema Glass, Biblioteca, repositorio y miniaturas PDF.

### Decisiones técnicas tomadas
- Se conservó la regla estricta `≤ 400` líneas modularizando sin punto y coma en los archivos críticos priorizados por el plan.
- Las 6 huellas SHA-256 de `tessdata_fast` se calcularon directamente contra el commit `65727574dfcd264acbb0c3e07860e4e9e9b22185` (sin inventar hashes).
- Se evitó añadir `androidx.profileinstaller` como dependencia extra para preservar el APK mínimo y la reproducibilidad F-Droid; AGP procesa `app/src/main/baseline-prof.txt` de forma nativa.

### Validaciones ejecutadas y estado actual
- `./gradlew :app:detekt :app:testDebugUnitTest --console=plain`: ✅ **`BUILD SUCCESSFUL`** (Detekt limpio y toda la suite de pruebas en verde, incluyendo las 3 nuevas guardias en `ArchitectureStandardsTest.kt` y las pruebas SHA-256 de `NextScanScannerAndOcrBlockDTest.kt`).
- Escaneo Python de `runCatching` en funciones `suspend` dentro de `app/src/main/kotlin`: ✅ **`0` ocurrencias**.
- Escaneo Python de límite de líneas en `app/src/main/kotlin`: ✅ **`0` archivos > 400 líneas**.
- **Pendientes manuales fuera de este entorno cloud:** compilación cruzada Rust/NDK en runner con NDK o máquina local (`release-build` en CI) y medición física `dumpsys gfxinfo` sobre APK Release R8 en un segundo equipo ARM64.

## Animaciones de escaneo en vivo y auditoría forense de seguridad/QA (2026-12-30)

### Qué cambió y por qué
1. **Animaciones ópticas fluidas en el visor de cámara (`LiveQuadOverlay.kt`):**
   - Añadido barrido láser continuo recortado estrictamente dentro del cuadrilátero detectado (`clipPath` + `Brush.verticalGradient` + `rememberInfiniteTransition`).
   - Añadido halo respiratorio pulsante alrededor del contorno, interpolación de las 4 esquinas con resorte (`DampingRatioLowBouncy`), escuadras luminosas en cada vértice y línea discontinua en Modo Libro.
   - Añadida retícula guía animada con línea de búsqueda suave cuando no hay hoja detectada (`drawIdleSearchReticle`) y anillo de enfoque táctil con escala animada.
   - Reemplazados literales fijos en español del indicador de auto-captura por `tr(...)` bilingüe ES/EN y añadidos `testTag` (`overlay_escaneo_vivo`, `pill_estado_autocaptura`).
2. **Auditoría forense defensiva (estado, inyección/FFI, concurrencia/QA y exposición en producción) y remediaciones aplicadas:**
   - **Cancelación cooperativa en `suspend`:** corregidos `runCatching` crudos que habían evadido la guardia previa en `VaultBackupManager.kt` (`restoreVaultFromZipUri`, expression-body) y `VaultLibraryOperations.kt` (`TogglePinDocument`, `MoveSelectedToFolder`, `DeleteSelectedToTrash` dentro de `VaultTaskSpec`). Guardia endurecida en `ArchitectureStandardsTest.kt`.
   - **Higiene de claves en memoria JVM:** limpieza explícita con `fill(0)` de `userKey` (si falla), `recoveredUserPwd`, `ownerDerivedKey` (si falla) en `PdfPasswordCryptoEngine.kt`, y de `prevK`, `e` y `k` en `PdfAes256Crypto.kt`.
   - **Cola de tareas y limpieza de contraseñas:** añadido `onDropped` en `VaultTaskSpec` / `NextScanViewModel.kt` / `V2SecurityAndOcrOperations.kt` para sobrescribir `passwordChars` con ceros si una tarea `ExportProtectedPdf` se descarta con cola llena.
   - **Ciclo de vida biométrico:** `BiometricLockHelper.kt` retiene y cancela `CancellationSignal` (`cancelActivePrompt()`), implementa `onAuthenticationFailed()` y `MainActivity.kt` cancela el diálogo y reinicia `promptInFlight` en `onStop()`/`onDestroy()`.
   - **Saneamiento de `Intent`s consumidos:** `IncomingIntentParser.kt` limpia `action`, `data`, `clipData` y `Intent.EXTRA_STREAM` al consumir el `Intent`.
   - **Validación de manifiesto ZIP:** `VaultBackupManager.kt` (`parseManifest`) aplica `isSafeRootEntryName` y acota `folders` y `pinnedIds` a `MAX_ZIP_ENTRIES`.

### Archivos afectados
- `app/src/main/kotlin/com/nextscan/app/ui/components/LiveQuadOverlay.kt` (`355L`).
- `app/src/main/kotlin/com/nextscan/app/data/storage/VaultBackupManager.kt` (`320L`).
- `app/src/main/kotlin/com/nextscan/app/ui/viewmodel/VaultLibraryOperations.kt` (`317L`).
- `app/src/main/kotlin/com/nextscan/app/data/pdf/PdfPasswordCryptoEngine.kt` (`290L`).
- `app/src/main/kotlin/com/nextscan/app/data/pdf/PdfAes256Crypto.kt` (`180L`).
- `app/src/main/kotlin/com/nextscan/app/IncomingIntentParser.kt` (`86L`).
- `app/src/main/kotlin/com/nextscan/app/core/BiometricLockHelper.kt` (`188L`).
- `app/src/main/kotlin/com/nextscan/app/MainActivity.kt` (`400L`).
- `app/src/main/kotlin/com/nextscan/app/ui/viewmodel/NextScanViewModel.kt` (`388L`).
- `app/src/main/kotlin/com/nextscan/app/ui/viewmodel/V2SecurityAndOcrOperations.kt` (`390L`).
- `app/src/test/kotlin/com/nextscan/app/ArchitectureStandardsTest.kt`.
- `MEMORY.md`.

### Decisiones técnicas tomadas
- Se mantuvieron las funciones `PdfSecurityDialogs.kt` con `OutlinedTextField` para evitar regresiones visuales/API en Material 3, documentando la limitación de inmutabilidad de `String` en Compose y las recomendaciones de endurecimiento (`BasicSecureTextField` cuando aplique, `EncryptedSharedPreferences`/Keystore para `lock_enabled`, `FLAG_SECURE` opcional independiente del candado y revisión de la ventana de gracia SAF de 45 s).
- Se confirmó ausencia de secretos hardcodeados, URLs HTTP en texto plano, `TODO`/`FIXME`/`HACK`, `Log.*`, `println`, `WebView`, `ProcessBuilder` y `unsafe`/`.unwrap()`/`.expect()` en Rust.
- Todos los archivos modificados cumplen el límite `≤ 400` líneas (incluyendo `MainActivity.kt` exactamente en `400L`).

### Validaciones ejecutadas y estado actual
- `./gradlew :app:detekt :app:testDebugUnitTest --console=plain`: ✅ **`BUILD SUCCESSFUL`** (Detekt limpio y suite completa de pruebas en verde).
- Compilación de verificación final (`compile_applet`) pendiente de registro en la respuesta final de cierre.
- **Pendiente de mejora opcional futura:** migrar `lock_enabled` a preferencia respaldada por Keystore, evaluar `BasicSecureTextField` en diálogos de contraseña PDF, reducir/configurar `SYSTEM_PICKER_GRACE_MS` y verificar purga/retención de `cacheDir/shared_docs/` y lectura en *streaming* para restauraciones ZIP en equipos de `2.8 GB`.

## Módulos `:baselineprofile` y `:detekt-rules` (2026-12-30)

### Qué cambió y por qué
1. **Módulo `:baselineprofile` (`androidx.baselineprofile 1.5.0` + `profileinstaller 1.4.1`):**
   - Creado `baselineprofile/` (`com.android.test`, `targetProjectPath = ":app"`, `useConnectedDevices = true`) con `BaselineProfileGenerator.kt` (`includeInStartupProfile = true`, arranque en frío, filtros `chip_filtro_recientes`/`chip_carpeta_todos`, desplazamiento vertical en Compose y apertura de `sheet_menu_crear` desde `btn_crear_menu`) y `StartupBenchmarks.kt` (`MacrobenchmarkRule` con `CompilationMode.None()` vs `Partial(BaselineProfileMode.Require)` y `FrameTimingMetric()`).
   - Añadido `Modifier.semantics { testTagsAsResourceId = true }` en la raíz `BoxWithConstraints` de `NextScanRootScreen.kt` para exponer los `testTag` a UIAutomator.
   - Configurado `filter { include("com.nextscan.app.**") }`, `implementation(libs.androidx.profileinstaller)` y `baselineProfile(project(":baselineprofile"))` en `:app/build.gradle.kts`, preservando intactos `app/src/main/baseline-prof.txt`, `signingConfigs` y `verifyNativeLibsPresentForRelease`.
   - Corregido `setGestureMargin` en `BaselineProfileGenerator.kt` y `StartupBenchmarks.kt` para invocarlo sobre `UiObject2` (`listArea` / `scrollable`) en lugar de `UiDevice`.
2. **Módulo `:detekt-rules` (Detekt `2.0.0-alpha.8`):**
   - Creadas `MaxFileLines.kt` (`maxLines = 400`, `wc -l`), `NoSemicolons.kt` (análisis PSI que prohíbe `KtTokens.SEMICOLON` y `KtTokens.DOUBLE_SEMICOLON`, salvo el terminador obligatorio único tras entradas de `enum class` con miembros) y `NextScanRuleSetProvider.kt` (`ruleSetId = "nextscan"`).
   - Activadas las reglas en `config/detekt/detekt.yml`, conectado `detektPlugins(project(":detekt-rules"))` en `:app/build.gradle.kts` e incluido `:detekt-rules:test` en `verifyAll` (ejecutado también por `.github/workflows/ci.yml`).
   - Descubierto mediante volcado PSI real que Kotlin tokeniza `;;` como `KtTokens.DOUBLE_SEMICOLON` dentro de `PsiErrorElement`; actualizada `NoSemicolons.kt` para reportar siempre `DOUBLE_SEMICOLON` y excluirlo de `isEnumMemberDeclaration`.
3. **Remediación integral de estilo y modularidad (`0` incidencias en todo el repo):**
   - Eliminados todos los `;` en archivos de `app/src/main/kotlin` y `app/src/test/kotlin` y extraídos módulos cohesivos (`NextScanRootTabs.kt`, `CreateOptionCard.kt`, `PdfRedactionConfirmDialog.kt`, `NextScanStabilizationUiTest.kt`, `ScanPipelineAuditRegressionTest.kt`).
   - Refactorizados los 3 últimos archivos sobre `400L`: `EditorWorkingDraftManager.kt` (`writeTempAndCommit`), `PdfEditorMutationResolver.kt` (simplificación de `when`) y `NextScanViewModel.kt` (compactación de `launchBusyTask` y `performLibraryAction`).
   - Restauradas 4 importaciones faltantes en `ThemeAndAuditRegressionTest.kt` (`Context`, `DocumentQuadModel`, `ScannedPageItem`, `BatchScanAction`).

### Archivos afectados
- **Configuración:** `settings.gradle.kts`, `gradle/libs.versions.toml`, `build.gradle.kts`, `config/detekt/detekt.yml`, `app/build.gradle.kts`.
- **Nuevos módulos:** `baselineprofile/` (`build.gradle.kts`, `AndroidManifest.xml`, `BaselineProfileGenerator.kt`, `StartupBenchmarks.kt`), `detekt-rules/` (`build.gradle.kts`, `NextScanRuleSetProvider.kt`, `MaxFileLines.kt`, `NoSemicolons.kt`, `META-INF/services/dev.detekt.api.RuleSetProvider`, `NextScanRulesTest.kt`).
- **App y pruebas actualizadas:** `NextScanRootScreen.kt`, `NextScanRootTabs.kt`, `CreateOptionCard.kt`, `PdfRedactionConfirmDialog.kt`, `EditorWorkingDraftManager.kt`, `PdfEditorMutationResolver.kt`, `NextScanViewModel.kt`, `ThemeAndAuditRegressionTest.kt`, `NextScanStabilizationUiTest.kt`, `ScanPipelineAuditRegressionTest.kt` y los demás archivos `.kt` limpiados de `;`.
- **Documentación:** `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Compatibilidad de metadatos Detekt 2.0:** aplicado `-Xskip-metadata-version-check` exclusivamente en `:detekt-rules/build.gradle.kts` para consumir `detekt-api:2.0.0-alpha.8` (metadatos Kotlin 2.5.0) sin alterar la versión raíz de Kotlin (`2.3.20`).
- **Filtro de Baseline Profile en el consumidor:** declarado `filter { include("com.nextscan.app.**") }` en `:app/build.gradle.kts` siguiendo el contrato de `androidx.baselineprofile 1.5.0`.
- **Entorno sin emulador ni ADB:** este entorno cloud no dispone de dispositivo/emulador Android; por ello la recolección física del perfil ART (`./gradlew :app:generateBaselineProfile`) y la ejecución de benchmarks (`./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest`) quedan listas y documentadas para ejecutarse en hardware real o emulador API 33+.

### Validaciones ejecutadas y estado actual
- Conteo `wc -l` en `app/src/main/kotlin`, `app/src/test/kotlin`, `detekt-rules/src` y `baselineprofile/src`: ✅ **`0` archivos `.kt` > 400 líneas**.
- `./gradlew :detekt-rules:test :app:detekt :app:testDebugUnitTest :baselineprofile:compileBenchmarkReleaseKotlin :baselineprofile:compileNonMinifiedReleaseKotlin --console=plain`: ✅ **`BUILD SUCCESSFUL`** (`detekt-rules`: `9/9`, `app`: `173/173`, `:app:detekt`: `0` incidencias, ambos variants de `:baselineprofile` compilados sin errores).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- **Pendiente fuera de este entorno cloud:** ejecutar `./gradlew :app:generateBaselineProfile` y `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest` en un dispositivo físico o emulador API 33+ para generar y medir el perfil ART actualizado.

### Auditoría final pre-repositorio (2026-12-30)
- **Qué se endureció:**
  - `.gitignore`: añadidos `.kotlin/`, `baselineprofile/build/` y `detekt-rules/build/` para evitar subir cachés de compilación.
  - `build.gradle.kts` (`verifyAll`): añadidos `:baselineprofile:compileBenchmarkReleaseKotlin` y `:baselineprofile:compileNonMinifiedReleaseKotlin` para que `./gradlew verifyAll` y CI (`android-verify`) validen los 3 módulos en cada push/PR.
  - `NOTICE.md`: acreditada `androidx.profileinstaller:profileinstaller` bajo Apache License 2.0.
  - `ArchitectureStandardsTest.kt`: ampliada la guardia de `≤ 400` líneas para cubrir también `baselineprofile/src` y `detekt-rules/src`.
- **Verificación de CI Release (`--dry-run`):** `./gradlew :app:assembleRelease --dry-run` confirmó que `assembleRelease` procesa el perfil ART (`mergeReleaseArtProfile`/`compileReleaseArtProfile`) y ejecuta `verifyNativeLibsPresentForRelease` sin requerir emulador ni dispositivo conectado.
- **Sincronización verificada:** `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` idénticos (`0` diferencias).



## Cierre Release oficial — NextScan `v2.5.1` (`versionCode = 42`, 2026-12-30)

### Qué se publicó
- Incorporado el commit `8533a57` de `origin/main` (CI release, módulo `baselineprofile/`, `app/src/main/baseline-prof.txt`, reglas propias `detekt-rules/` y refactorizaciones de escáner/editor/PDF/auditoría).
- Versión subida a **`2.5.1` (`VERSION_CODE = 42`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md`.
- Validaciones en verde: `:detekt-rules:test`, `:app:detekt` (0 incidencias), `:baselineprofile:compileBenchmarkReleaseKotlin`, `:baselineprofile:compileNonMinifiedReleaseKotlin`, `:app:testDebugUnitTest` (173/173, con `limpiezaAutomaticaEliminaTemporalesVencidosYConservaRecientes` verificada tras bloqueo NTFS transitorio), `:app:lintDebug`, `:app:lintVitalRelease`, `:app:verifyNativeLibsPresentForRelease` y R8 Full Mode.
- **APK oficial:** `NextScan-v2.5.1-R8-instalable.apk` (22903663 bytes / 21.84 MB)
- **SHA-256:** `E4291210D7BF7B6397D66A98229A11258095A54B8BE18CC33353F20282FCF76B`

## Regla editorial permanente — `CHANGELOG.md` y notas de actualización (2026-12-30)
- **Mandato del usuario:** El `CHANGELOG.md` público y las notas de cada Release en GitHub deben escribirse en **lenguaje sencillo, claro y cotidiano**, pensado para cualquier persona que use la app y quiera saber qué mejoras trae.
- **Evitar jerga técnica en el changelog público:** NO poner nombres de clases, archivos, reglas de linter (`Detekt`, `MaxFileLines`, `NoSemicolons`), nombres de módulos (`baselineprofile/`, `detekt-rules/`), matrices PDF (`cm`), flags de compilación ni detalles internos de refactorización.
- **Dónde sí va el detalle técnico:** exclusivamente en `MEMORY.md`, `ARCHITECTURE.md` y reportes técnicos internos.

## Cierre Release oficial — NextScan `v2.6.0` (`versionCode = 43`, 2026-12-31)

### Qué se incorporó, limpió y publicó
- Incorporado el commit `867d007` de `origin/main` (edición de texto en línea sobre la hoja, barras rápidas de formato y posición, selector táctil de fecha y hora con rueda, mejoras en firma manuscrita, limpieza de caché/cierre de visor al bloquear la bóveda, eliminación total de logs en Release vía ProGuard y saneamiento de Markdown en exportación).
- Eliminadas 2 capturas sin referencias (`public/assets/aistudio/Screenshot_20261230-*.png`, ~900 KB) y el directorio vacío `public/`.
- Versión subida a **`2.6.0` (`VERSION_CODE = 43`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md`.
- `CHANGELOG.md` y notas del Release redactados en **lenguaje claro y cotidiano para usuarios** cumpliendo la regla editorial permanente del 2026-12-30.
- Validación `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`BUILD SUCCESSFUL in 14m 32s`** (Detekt `0`, `detekt-rules:test`, `baselineprofile`, `testDebugUnitTest` completo, `lintDebug`, `lintVitalRelease`, `verifyNativeLibsPresentForRelease` y R8 Full Mode).
- **APK oficial:** `NextScan-v2.6.0-R8-instalable.apk` (22936831 bytes / 21.87 MB)
- **SHA-256:** `CC53AED17AA0BA8BEDD1140A0C0404851A36A2C6447906CC87011A31CB3D188F`
- **Firma verificada (`apksigner`):** `CN=sthanfv` (`b5bac7d7b77286369eb4c7132bbb233f214269f1a9e9a2e6d6b85e7e9d9dbb55`)

## Cierre Release oficial — NextScan `v2.6.1` (`versionCode = 44`, 2026-12-31)

### Qué se incorporó, limpió y publicó
- Incorporado el commit `1c673da` de `origin/main` (`DirectStudioDraftStore`, `DirectStudioAutoSaveController`, `DirectStudioDraftBridge`, `AutoSaveStatusPill`, transiciones `NextScanMotion`, mejoras de cristal líquido en `NextScanGlass`/`NextScanGlassTokens`, `DocumentsLibraryViewport` y 3 nuevas suites de pruebas V264/Motion).
- Eliminadas 2 imágenes sin referencias en `public/assets/aistudio/` (`450_1000_7e973927.jpeg` y `ZY33BVKHBBGTJG6MVMTZAHHTK4_f06acb54.jpg`).
- Versión subida a **`2.6.1` (`VERSION_CODE = 44`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md`.
- `CHANGELOG.md` y notas del Release en **lenguaje sencillo y cotidiano para usuarios**, sin jerga técnica.
- Validación `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`BUILD SUCCESSFUL in 16m 39s`** (`0` warnings de Kotlin, Detekt `0`, `detekt-rules:test`, `baselineprofile`, `testDebugUnitTest` completo, `lintDebug`, `lintVitalRelease`, `verifyNativeLibsPresentForRelease` y R8 Full Mode).
- **APK oficial:** `NextScan-v2.6.1-R8-instalable.apk` (22969815 bytes / 21.91 MB)
- **SHA-256:** `5FFCFDDC8E18026D9E030861E44BB649C9D61A63FFEE957AC054DBB9901C1F43`
- **Firma verificada (`apksigner`):** `CN=sthanfv` (`b5bac7d7b77286369eb4c7132bbb233f214269f1a9e9a2e6d6b85e7e9d9dbb55`)

---

## Mejora continua — Háptica avanzada, realce visual en tiradores táctiles OCR y verificación `verifyAll` (2026-12-31)

### Qué cambió y por qué
1. **Módulo dedicado de tiradores táctiles con háptica progresiva y realce visual (`ComposerRangeDragHandle.kt`, `359L`):**
   - **Háptica semántica diferenciada (sin permiso `VIBRATE`, respetando ajustes del sistema):** mapea cada transición a la constante `HapticFeedbackConstants` nativa más expresiva según nivel de API (`GESTURE_START` al agarrar, `SEGMENT_FREQUENT_TICK` con *throttle* de `18 ms` al avanzar caracteres, `SEGMENT_TICK` al cruzar renglones OCR, `CONFIRM` al invertir/cruzar tiradores por encima del ancla fija y `GESTURE_END` al soltar en Android 14+ / API 34+, degradando limpiamente hasta `TEXT_HANDLE_MOVE` / `CLOCK_TICK` / `VIRTUAL_KEY` / `CONTEXT_CLICK` en API 26–33).
   - **Realce visual en vivo durante el arrastre:** animación elástica `spring` de escala `1.0× → 1.24×` (instantánea si `rememberReducedMotionEnabled()` está activo), halo radial luminoso y anillo especular vía `drawBehind`, guía vertical de corte que une el tirador con el borde exacto del renglón, elevación `4 dp → 10 dp`, núcleo blanco ampliado (`6 dp → 8 dp`) y `stateDescription` accesible (`Arrastrando tirador` / `Listo para arrastrar`) preservando `≥ 48 dp`.
   - **Insignia flotante en vivo (`RangeActiveDragBadge` / `indicador_rango_activo`):** durante el arrastre reemplaza temporalmente la barra contextual (`barra_rango_ocr`) para evitar solapamientos visuales y muestra el conteo vivo de renglones y caracteres seleccionados en cristal líquido; al soltar, restaura inmediatamente `barra_rango_ocr`.
2. **Integración y realce dinámico en `ComposerRangeSelectionOverlay.kt` (`359L`):**
   - Emite `SELECTION_INIT` al tocar un renglón OCR y anima la opacidad de relleno (`0.24 → 0.34`), opacidad de borde (`0.72 → 0.96`) y grosor (`1.1 dp → 1.6 dp`) de todos los fragmentos resaltados mientras se ajusta cualquiera de los tiradores.
3. **Suite dedicada de pruebas (`NextScanRangeHapticsAndHighlightTest.kt`, `215L`):**
   - Valida el mapeo de constantes hápticas para API 34+ y API 26, la detección de inversión de tiradores y la secuencia completa en Compose UI (`SELECTION_INIT`, `DRAG_START`, `LINE_CROSS`, `DRAG_END`, `CHAR_STEP`, `HANDLE_INVERT`), junto con `indicador_rango_activo`, ocultamiento/restauración de `barra_rango_ocr` y transiciones de `StateDescription`.

### Archivos afectados
- **Nuevos:** `ui/components/ComposerRangeDragHandle.kt` (`359L`), `app/src/test/kotlin/com/nextscan/app/NextScanRangeHapticsAndHighlightTest.kt` (`215L`).
- **Modificados:** `ui/components/ComposerRangeSelectionOverlay.kt` (`359L`), `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- Versión base del proyecto en `version.properties`: `2.6.1` (`versionCode = 44`).
- Todos los archivos `.kt` modificados y creados cumplen `≤ 400` líneas y `0` puntos y coma (`;`).
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL`** (`47` suites, **`245/245` pruebas en verde**, `0` fallos, `0` Detekt, `0` Lint, `:detekt-rules:test` y `:baselineprofile` compilados).
- `compile_applet`: ✅ Validado en cierre.


## Cierre Release oficial — NextScan `v2.6.2` (`versionCode = 45`, 2026-12-31)

### Qué se incorporó, corrigió y publicó
- Incorporados los commits `bdc15eb` y `67960e9` de `origin/main` (`OcrRangeSelectionEngine`, `ComposerRangeDragHandle`/`Overlay` con háptica y resaltado, `PageTextOverflowPlanner`, `ComposerOverflowAssistantSheet`, `ScannedPageShareHelper`, `ScannedPageQuickActionsMenu`, mejoras de `AutoSaveStatusPill` y 5 nuevas suites de pruebas).
- **Corrección de causa raíz en prueba inestable:** `NextScanStabilizationRigorousTest.limpiezaAutomaticaEliminaTemporalesVencidosYConservaRecientes` colisionaba con la limpieza asíncrona *one-shot* de `NextScanApplication.onCreate()` sobre el `cacheDir` compartido en Robolectric; ahora aísla su propio `cacheDir` vía `ContextWrapper` sin debilitar ninguna aserción.
- Versión subida a **`2.6.2` (`VERSION_CODE = 45`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md` (notas públicas en lenguaje claro y cotidiano).
- Validaciones en verde: `:detekt-rules:test`, `:app:detekt` (0 incidencias), `:baselineprofile`, `:app:testDebugUnitTest` (245/245), `:app:lintDebug`, `:app:lintVitalRelease`, `:app:verifyNativeLibsPresentForRelease` y R8 Full Mode.
- **APK oficial:** `NextScan-v2.6.2-R8-instalable.apk` (23019259 bytes / 21.95 MB)
- **SHA-256:** `B9DC23962CB764FD3ECFA2C17A32C722F85A5320AA8B36DA43836E781F63FD68`
- **Firma verificada (`apksigner`):** `CN=sthanfv` (`b5bac7d7b77286369eb4c7132bbb233f214269f1a9e9a2e6d6b85e7e9d9dbb55`)

---

## Remediación forense integral — Bloques A, B y C (`v2.6.2`, 2026-12-31)

### Qué cambió y por qué
1. **Bloque A — Integridad de datos, borradores, inserción de hojas y deshacer agrupado:**
   - Extraído `DirectStudioDraftCodec.kt` (`228L`) para aislar la codificación, sanitización BiDi/control, validación de imágenes y floats finitos del borrador.
   - `DirectStudioDraftStore.kt` (`226L`) incorpora `preserveAcrossOneCommit` (con re-vinculación única y limpieza segura de clave) y `remapDraftPagesAfterInsert(...)` atómico; corregido el encadenamiento de `root.remove(KEY_PRESERVE_ONCE)` (`Any?`).
   - `DirectStudioInsertPageAction.kt` (`207L`) coordina `handleInsertBlankPageInStudio` esperando un `CompletableDeferred<Result<PdfDocumentEntry>>` real (timeout `25 s`), solo remapea y notifica éxito ante `Result.isSuccess`, bloquea el cierre en `handleDismissStudioSafely` si `flushAndWait` devuelve `false` y encapsula `fitReplacedImageWithinBox` y `resolveDiagnosisSecondaryLine`.
   - Propagado `onResult: ((Result<PdfDocumentEntry>) -> Unit)?` en `NextScanUiState`, `PdfEditorMutationResolver`, `NextScanViewModel`, `NextScanRootScreen`, `PdfEditorScreen` y `PdfEditorDialogsHost`.
   - `DirectStudioStateHolder.kt` (`394L`) mantiene `lockedLayerIdsByPage` y `hiddenLayerIdsByPage` por hoja, remapeados al insertar páginas, además de `beginHistoryGesture()` / `commitHistoryGesture()` para agrupar gestos continuos (rotación y flechas) en una sola entrada de Deshacer y bloqueo al borrar capas protegidas.
   - `DirectStudioFontActions.kt` (`367L`) limpia automáticamente parches `erase_img_<sufijo>` vinculados al eliminar capas `lifted_img_` o `replaced_img_`.
   - `DirectStudioPageActions`, `DirectStudioOverlaysBridge`, `DirectStudioDraftBridge`, `DirectPageStudioDialog`, `DirectStudioCanvas`, `DirectStudioActionBuilders` y `ComposerSelectionOverlay` actualizados para respetar capas ocultas/bloqueadas, reemplazar `SignatureBox` vía `replacingLayerId` y reenviar eventos de inicio/fin de gesto.
2. **Bloque B — Analizador PDF, Form XObjects, `/Rotate`, `/SMask` y `/CropBox`:**
   - Nuevos utilitarios compartidos `PdfContentStreamTokenizer.kt` (`101L`, omite literales `(...)`, hex `<...>` preservando `<<`/`>>` y comentarios `%`) y `PdfPageTreeNavigator.kt` (`90L`, recorrido `/Catalog → /Pages → /Kids` con `MAX_TREE_DEPTH = 16`, protección anti-ciclos, herencia y normalización de `/Rotate`).
   - `PdfEmbeddedImageDetector.kt` (`354L`) añade recorrido recursivo de `/Subtype /Form` con `/Matrix` (`MAX_FORM_DEPTH = 4`), aplicación real de `/Rotate`, cálculo DPI con ancho visual efectivo, `inflateBounded` *fail-closed*, rechazo de JPEG opaco cuando existe `/SMask` y validación con `DocumentSecurityValidator.validateImageBytes(...)`.
   - `PdfEmbeddedImageModels.kt` (`84L`) completa `equals`/`hashCode` (incluyendo `hasAlphaMask`, `safeToRescale`, `maxSafeZoom` y `extractedBytes.contentEquals`).
   - `PdfBlankPageInserter.kt` (`68L`) reutiliza `PdfPageTreeNavigator`, prioriza `/CropBox` heredado sobre `/MediaBox` e intercambia ancho/alto en `/Rotate 90/270`.
3. **Bloque C — Gestos, internacionalización, accesibilidad y diseño compacto:**
   - `ComposerRotationHandle.kt` (`274L`) estandariza `Icons.AutoMirrored.Rounded.RotateRight`, evita reiniciar `pointerInput` por cambios de `handleX`/`handleY`, acota `badgeX` y añade doble toque en `indicador_rotacion_grados` para reiniciar a `0°`.
   - Extraído `ComposerQuickPositionWidgets.kt` (`181L`) con `RepeatNudgeIconButton` (un único `Surface` accesible `Role.Button` con gesto tap vs. pulsación continua y `onEndGesture()` en `finally`) y `HighlightStyleRow`; `ComposerQuickPositionBar.kt` (`278L`) evita desbordamiento en títulos estrechos (`weight(1f)` + elipsis).
   - `ComposerLayersDrawer.kt` (`357L`) traduce dinámicamente tipos y `layer.kind.labelEn` con `tr(...)`; `DirectStudioControls.kt` (`380L`) y `DirectStudioBottomAreaHost.kt` (`388L`) soportan hojas solo imagen (`detectedImageCount > 0`) e i18n `img/sello` ↔ `img/seal`.
   - `PageComposerHeaderBar.kt` (`325L`) añade `horizontalScroll` en la fila secundaria para anchos `< 360 dp`; `ComposerDetectedObjectsAndInsertDialog.kt` (`318L`) centra objetivos táctiles `48 dp` sobre el rectángulo exacto del sello y usa `toggleable(role = Role.Checkbox)` en `chk_ir_a_nueva_hoja`.
   - Limpiado `overrideTier` redundante en `ComposerQuickPositionBar`, `ComposerLayersDrawer`, `PageComposerHeaderBar` y `PageComposerUnifiedDock`.

### Archivos de prueba y decisiones técnicas
- **Nueva suite:** `app/src/test/kotlin/com/nextscan/app/NextScanForensicV265AuditTest.kt` (borradores y remap, `/CropBox` + `/Rotate 90`, tokenizador PDF ante cadenas trampa, `Form XObject` recursivo, DPI real, `/SMask` *fail-safe*, bloqueo/visibilidad por hoja, Undo agrupado, borrado de `erase_img_` vinculado y verificaciones Compose UI en ES/EN y `320 dp`).
- **Suites ajustadas a firma de 3 parámetros de `onNudge`:** `NextScanStudioProToolsV265Test.kt`, `NextScanDirectPageProV262Test.kt`, `NextScanLiquidGlassAndAutoSaveV264Test.kt`.
- **Inmutabilidad preservada:** `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` permanecen intactos en `v2.6.2` / `versionCode = 45`.
- **Reglas de calidad:** todos los archivos `.kt` modificados o creados cumplen `≤ 400` líneas y `0` puntos y coma (`;`).

### Estado actual del sistema y verificación
- `./gradlew verifyAll --console=plain` (corrida 3): `:app:detekt` ✅, `:app:compileDebugKotlin` ✅ (`0` advertencias), `:app:compileDebugUnitTestKotlin` ✅, `:app:lintDebug` ✅; `:app:testDebugUnitTest` ejecutó `263` pruebas (`262` en verde, `1` fallo en `NextScanForensicV265AuditTest` porque `switchPage(2)` limpia `selectedLayerId`).
- Corregido en `NextScanForensicV265AuditTest.kt` restableciendo `holder.selectedLayerId = "t1"` antes de `updateSelectedLayer`; corrida focalizada `./gradlew :app:testDebugUnitTest --tests "com.nextscan.app.NextScanForensicV265AuditTest" --console=plain`: ✅ **`BUILD SUCCESSFUL in 26s`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits).

## Cierre Release oficial — NextScan `v2.6.3` (`versionCode = 46`, 2026-12-31)

### Qué se incorporó, limpió y publicó
- Incorporados los commits `aa371ca` y `37c8333` de `origin/main` (`PdfEmbeddedImageDetector`, `PdfBlankPageInserter`, `PdfPageTreeNavigator`, `DirectStudioDraftCodec`, `ComposerLayersDrawer`, `ComposerRotationHandle`, `ComposerRangeActionBar`, `ComposerDetectedObjectsAndInsertDialog`, `DirectStudioInsertPageAction`, `DirectStudioPageActions`, `DirectStudioRangeActions` y 3 nuevas suites de pruebas V265/Range).
- Eliminada captura sin referencias `public/assets/aistudio/Screenshot_20261231-091242_NextScan_0dd58d66.png` (~149 KB).
- Versión subida a **`2.6.3` (`VERSION_CODE = 46`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md`.
- `CHANGELOG.md` y notas del Release en **lenguaje sencillo y cotidiano para usuarios**, sin jerga técnica.
- Validación `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`BUILD SUCCESSFUL in 15m 24s`** (Detekt `0`, `detekt-rules:test`, `baselineprofile`, `testDebugUnitTest` completo en verde tras el aislamiento de `cacheDir` de `v2.6.2`, `lintDebug`, `lintVitalRelease`, `verifyNativeLibsPresentForRelease` y R8 Full Mode).
- **APK oficial:** `NextScan-v2.6.3-R8-instalable.apk` (23068715 bytes / 22 MB)
- **SHA-256:** `B50371138FBA16EFE82CB14AA68FBC96D172358BFC4622B42DF3C138C4425F24`
- **Firma verificada (`apksigner`):** `CN=sthanfv` (`b5bac7d7b77286369eb4c7132bbb233f214269f1a9e9a2e6d6b85e7e9d9dbb55`)

---

## Auto-scroll continuo en selección OCR y adaptabilidad total multipantalla (`v2.6.3`, 2026-12-31)

### Qué cambió y por qué
1. **Auto-desplazamiento continuo al arrastrar la gota del selector OCR:**
   - **Problema raíz:** el antiguo bucle solo modificaba `panY` con `delay(16L)` sin re-proyectar el dedo en coordenadas normalizadas ni actualizar `activeRangeSelection`; el tirador acumulaba `dragAmount` relativo provocando deriva, `computeCanvasPanBounds` dejaba `maxPanY = 0` en zoom `1×` y la animación `spring` desfasaba el lienzo respecto al dedo.
   - **Solución integral:**
     - Creado `ComposerRangeAutoScroll.kt` con curva cuadrática FPS-independiente (`computeRangeAutoScrollStep` vertical y horizontal en zoom), proyección acotada `screenPointToClampedPageNorm` y resplandor direccional `RangeAutoScrollEdgeGlow` (`drawBehind`, `testTag = "resplandor_autoscroll_rango"`).
     - Actualizado `DirectStudioCanvasGestures.kt` (`rangeDragActive = true` concede holgura vertical segura incluso en zoom `1×` y habilita paneo 1 dedo en modo rango).
     - Actualizado `ComposerRangeDragHandle.kt` con seguimiento directo en coordenadas de viewport (`onGloballyPositioned { positionInParent() } + change.position`), `RangeSelectionHapticEvent.EDGE_LIMIT` y `AdaptiveSingleLineText` en `RangeActiveDragBadge`.
     - Actualizado `ComposerRangeScreenOverlay.kt` con bucle `withFrameNanos` que aplica `onEdgeAutoScrollDelta(dx, dy): Offset`, re-proyecta de inmediato el dedo estacionario, extiende la selección OCR y la lupa en vivo y dispara háptica `LINE_CROSS` / `EDGE_LIMIT`.
     - Actualizado `DirectStudioCanvas.kt` para suprimir el retardo `spring` mientras `isRangeHandleDragging` está activo (sincronía de 0 fotogramas).
2. **Sistema centralizado de adaptabilidad total multipantalla y tipografía autoescalable:**
   - **Problema raíz:** múltiples barras evaluaban solo `maxWidth < 360.dp` ignorando `fontScale`, los diálogos a pantalla completa no compartían perfil medido de ventana y `Text(..., maxLines = 1)` truncaba etiquetas o comprimía botones en `320 dp` / `fontScale 1.3×`.
   - **Solución integral:**
     - Creados `NextScanAdaptiveDisplay.kt` (`DisplaySizeTier`, `DeviceFormFactor`, `NextScanDisplayProfile`, `resolveNextScanDisplayProfile`, `LocalNextScanDisplay` y `ProvideNextScanDisplayProfile` basado en `BoxWithConstraints` + `fontScale` + `densityDpi` + `smallestScreenWidthDp` + `isInMultiWindowMode`) y `NextScanAdaptiveText.kt` (`computeAdaptiveFontBoundsSp` + `AdaptiveSingleLineText` sobre `BasicText` con `TextAutoSize.StepBased`).
     - Inyectado `ProvideNextScanDisplayProfile` en `MainActivity`, `DirectPageStudioDialog`, `PdfViewerDialog` y `RichDocumentWriterDialog`.
     - Migrados a `LocalNextScanDisplay` + `AdaptiveSingleLineText`: `PageComposerHeaderBar`, `PageSelectionModeChip`, `PageComposerUnifiedDock`, `ComposerRangeActionBar`, `ComposerQuickPositionBar`, `ComposerInlineFormatBar`, `LibraryTopHeader`, `LibrarySelectionAndFilters`, `PdfEditorComponents` (con reubicación limpia de Deshacer/Rehacer a la fila secundaria en `320 dp` / `fontScale` alto para proteger `Guardar`), `EditorFloatingBar`, `PdfViewerOverlays`, `RichDocumentWriterChrome` y `ScannerOverlayControls`.

### Archivos afectados
- **Nuevos:** `ui/theme/NextScanAdaptiveDisplay.kt`, `ui/theme/NextScanAdaptiveText.kt`, `ui/components/ComposerRangeAutoScroll.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanAdaptiveAndAutoScrollTest.kt`.
- **Modificados:** `MainActivity.kt`, `ui/screens/PdfViewerDialog.kt`, `ui/screens/RichDocumentWriterDialog.kt`, `ui/components/DirectPageStudioDialog.kt`, `ui/components/DirectStudioCanvas.kt`, `ui/components/DirectStudioCanvasGestures.kt`, `ui/components/ComposerRangeDragHandle.kt`, `ui/components/ComposerRangeScreenOverlay.kt`, `ui/components/PageComposerHeaderBar.kt`, `ui/components/PageSelectionModeChip.kt`, `ui/components/PageComposerUnifiedDock.kt`, `ui/components/ComposerRangeActionBar.kt`, `ui/components/ComposerQuickPositionBar.kt`, `ui/components/ComposerInlineFormatBar.kt`, `ui/components/LibraryTopHeader.kt`, `ui/components/LibrarySelectionAndFilters.kt`, `ui/components/PdfEditorComponents.kt`, `ui/components/EditorFloatingBar.kt`, `ui/components/PdfViewerOverlays.kt`, `ui/components/RichDocumentWriterChrome.kt`, `ui/components/ScannerOverlayControls.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Medición por ancho efectivo (`widthDp / fontScale`):** evita desbordes cuando el usuario amplía la fuente del sistema en teléfonos de `360 dp` (`effectiveWidthDp < 340` activa `ULTRA_COMPACT`).
- **Autoajuste tipográfico en un solo pase (`TextAutoSize.StepBased`):** mantiene los títulos, botones y chips legibles en una sola línea sin saltos a 2 líneas ni recortes prematuros (conservando por ejemplo `Crear PDF` / `Create PDF` íntegro en `360 dp` a `fontScale = 1.3f`).
- **Inmutabilidad preservada:** no se modificaron `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` ni `app/src/main/assets/CHANGELOG.md`. Todos los `.kt` cumplen `≤ 400` líneas, `≤ 160` caracteres por línea y `0` puntos y coma.

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL in 3m 14s`** (`:detekt-rules:test`, `:app:detekt` con `0` incidencias, `:baselineprofile`, `:app:testDebugUnitTest` con `270/270` pruebas aprobadas incluyendo `NextScanAdaptiveAndAutoScrollTest` y `:app:lintDebug` en verde).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits).

---

## Soporte nativo multi-densidad, reglas Detekt Compose y auditoría forense integral (`v2.6.3`, 2026-12-31)

### Qué cambió y por qué
1. **Soporte nativo multi-densidad y pantallas extremas en Gradle, Manifiesto y tema adaptativo:**
   - `app/build.gradle.kts`: habilitados `vectorDrawables { useSupportLibrary = true }`, `bundle` por densidad y ABI preservando idiomas (`density.enableSplit = true`, `abi.enableSplit = true`, `language.enableSplit = false`), campos `BuildConfig` (`ADAPTIVE_MULTI_DENSITY_ENABLED = true`, `MIN_ADAPTIVE_FONT_SCALE = 0.85f`, `MAX_ADAPTIVE_FONT_SCALE = 2.0f`) y `detekt { source.setFrom("src/main/kotlin", "src/test/kotlin") }` para cobertura explícita bajo AGP `9.1.1`.
   - `app/src/main/AndroidManifest.xml`: añadidos `<supports-screens ... anyDensity="true" resizeable="true" />` y `configChanges="screenSize|smallestScreenSize|screenLayout|orientation|density|fontScale|uiMode"` en `MainActivity` para reaccionar en vivo sin recreaciones destructivas ni escalado de compatibilidad.
   - `NextScanAdaptiveDisplay.kt` y `NextScanAdaptiveText.kt`: conectados a las cotas `BuildConfig`, reemplazado `style.merge(...)` por `style.copy(..., lineHeight = TextUnit.Unspecified)` y blindados con guardas `.isFinite()` frente a valores `NaN`/`Infinity`.
2. **Tres nuevas reglas personalizadas de auditoría Compose en `:detekt-rules` (Detekt 2.0):**
   - `ComposeTextOverflowGuard.kt`: exige `overflow` explícito en `Text`/`BasicText` con `maxLines` o `softWrap = false`.
   - `ComposeFixedHeightClipGuard.kt`: prohíbe `.height(...)` rígido en contenedores/botones Compose que alojan texto (exige `heightIn(min = ...)`).
   - `ComposeSelectorTouchAndOverlapGuard.kt`: audita objetivos táctiles `≥ 48 dp` en botones, chips, pestañas, `ToggleButton` y `Slider`/`RangeSlider`, y exige `maxLines = 1` o `AdaptiveSingleLineText` en etiquetas de chips.
   - Registradas en `NextScanRuleSetProvider.kt`, activadas en `config/detekt/detekt.yml` y verificadas con `NextScanComposeRulesTest.kt`.
3. **Remediación forense de 135 hallazgos Compose + 4 `Slider` + endurecimiento de red y geometría:**
   - El escaneo inicial con las nuevas reglas detectó **135 violaciones reales en 38 archivos UI** más **4 `Slider` con `.height(26–30.dp)`** (`DirectStudioControls`, `DirectStudioStylePanel`, `ComposerVectorStyleSheet`, `PdfViewerOverlays`) y varias filas de chips/controles sin `horizontalScroll`/`FlowRow`; todos fueron remediados a **0 hallazgos**.
   - **Endurecimiento TLS homogéneo (`SecureGoogleFontGateway.kt`):** añadidos `hostnameVerifier = getDefaultHostnameVerifier()`, `SSLContext` TLS 1.3/1.2 y `Cache-Control: no-store` igualando `SecureAppUpdateChecker` y `SecureOcrLanguageGateway`.
   - **Resiliencia geométrica (`ComposerRangeAutoScroll.kt` y `DirectStudioCanvasGestures.kt`):** corregido el rango vacío en `coerceIn(24f, viewport.height * 0.28f)` para ventanas divididas `< 86 px` y blindadas las funciones de auto-scroll, proyección y cámara contra `NaN`/`Infinity`/`Offset.Unspecified`.

### Archivos afectados
- **Configuración y reglas:** `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `config/detekt/detekt.yml`, `detekt-rules/src/main/kotlin/com/nextscan/detekt/{NextScanRuleSetProvider,ComposeTextOverflowGuard,ComposeFixedHeightClipGuard,ComposeSelectorTouchAndOverlapGuard}.kt`, `detekt-rules/src/test/kotlin/com/nextscan/detekt/NextScanComposeRulesTest.kt`.
- **Tema, red, gestos y 39 archivos UI remediados:** `NextScanAdaptiveDisplay.kt`, `NextScanAdaptiveText.kt`, `SecureGoogleFontGateway.kt`, `ComposerRangeAutoScroll.kt`, `DirectStudioCanvasGestures.kt`, `PdfViewerOverlays.kt`, y los 38 componentes UI auditados (incluyendo `DirectStudioControls`, `DirectStudioStylePanel`, `ComposerVectorStyleSheet`, `ComposerShapeStampSheets`, `RichDocumentBlockEditorSheet`, `ScannerCameraComponents`, `ChangelogHistoryDialog`, `DocumentLibraryDialogs`, etc.).
- **Pruebas y documentación:** `ArchitectureStandardsTest.kt`, `NextScanAdaptiveAndAutoScrollTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md` y artefacto `walkthrough.md`.

### Decisiones técnicas tomadas
- **Traversal PSI sin helpers inline:** bajo Kotlin `2.3.20` + Detekt 2.0, las reglas personalizadas evitan `org.jetbrains.kotlin.psi.psiUtil.*` y recorren `parent`/`firstChild`/`nextSibling` directamente.
- **Inmutabilidad preservada:** `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` se mantienen intactos en `v2.6.3` (`versionCode = 46`). Todo archivo `.kt` cumple `≤ 400` líneas, `≤ 160` caracteres por línea y `0` puntos y coma.

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL in 1m 28s`** (`:detekt-rules:test`, `:app:detekt` con `0` incidencias, `:baselineprofile`, `:app:testDebugUnitTest` con `273/273` pruebas aprobadas y `:app:lintDebug` en verde).
- `compile_applet`: ✅ verificado en el cierre del turno.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits).

---

## Fase 1 — Presencia de PDFs del Teléfono y Visor PDF Élite (`v2.6.3`, 2026-12-31)

### Qué cambió y por qué
1. **Hoja de ruta pura PDF documentada:**
   - Creado `docs/HOJA_DE_RUTA_PDF_PROFESIONAL.md` con las 3 fases orientadas exclusivamente a PDF (sin anuncios, sin nube, sin `MANAGE_EXTERNAL_STORAGE`).
2. **Explorador «PDFs en tu teléfono» y Modo Lectura Rápida:**
   - Creados `DevicePdfAndReaderModels.kt`, `DevicePdfDiscoveryRepository.kt`, `DevicePdfExplorerController.kt` y `DevicePdfExplorerSheet.kt`, integrados en `LibraryTopHeader.kt`, `DocumentsLibraryScreen.kt`, `NextScanLibraryRoute.kt`, `NextScanRootScreen.kt`, `NextScanRootHelpers.kt`, `IncomingIntentParser.kt`, `NextScanViewModel.kt`, `NextScanApplication.kt` y `MainActivity.kt`.
   - Descubre PDFs públicos vía `MediaStore` (consultas parametrizadas) y carpetas conectadas por el usuario una sola vez vía SAF (`ACTION_OPEN_DOCUMENT_TREE` con permiso persistente de solo lectura).
   - Abre archivos externos al instante en `cacheDir/quick_viewer/` sin duplicarlos en la bóveda (purga automática al bloquear la bóveda) con opción explícita para guardar copia permanente en la bóveda.
3. **Visor PDF Élite (nativo, offline y seguro):**
   - Creados `PdfReadingStateStore.kt`, `PdfSmartMarginCropper.kt`, `PdfReadAloudController.kt`, `PdfTextSearchExtractor.kt`, `PdfDocumentIntelligenceEngine.kt`, `PdfViewerBottomControls.kt`, `PdfViewerReadingSurface.kt`, `PdfViewerSearchAndIndexSheets.kt`, `PdfViewerReflowAndTtsSheet.kt` y `PdfViewerGesturesAndDialogs.kt`, y actualizados `PdfViewerSession.kt`, `PdfViewerOverlays.kt`, `PdfViewerDialog.kt`, `PdfExportAndPrintHelper.kt`, `DocumentVaultRepository.kt` y `ScanModels.kt`.
   - Incorpora vistas *Página / Continuo / 2 páginas*, recorte inteligente de márgenes, búsqueda de texto con salto y resaltado, índice `/Outlines` + marcadores personales, enlaces `/URI` filtrados estrictamente a `https://` con diálogo de confirmación explícito, Modo Reflow, Lectura en Voz Alta (`TextToSpeech` local) y persistencia atómica de estado de lectura.
4. **Correcciones reales descubiertas y resueltas por las pruebas automatizadas:**
   - `PdfDocumentIntelligenceEngine.resolveActionDict`: corregido `indexOf("/A")` que coincidía erróneamente con `/Annot`; ahora usa `Regex("""/A(?![A-Za-z0-9_])\s*<<""")`.
   - `LibraryTopHeader.kt`, `PdfViewerOverlays.kt` y `PdfViewerReflowAndTtsSheet.kt`: añadido `.sizeIn(minWidth = 48.dp, minHeight = 48.dp)` para garantizar áreas táctiles `≥ 48 dp` reales en todas las densidades.
   - `DevicePdfDiscoveryRepository.kt` y `DevicePdfExplorerController.kt`: reemplazado `runCatching` en `suspend fun` por `runCancelSafeCatching` para preservar la cancelación cooperativa.
   - `NextScanPhase1EliteViewerUiE2ETest.kt`: en Robolectric bajo `ModalBottomSheet` (ventana emergente separada), los controles dentro de la hoja se prueban con `assertHasClickAction()` + `performSemanticsAction(SemanticsActions.OnClick)` (siguiendo el estándar de `NextScanV200UiAndE2ETest.kt`), y la prueba reabre explícitamente la hoja tras guardar copia en la bóveda antes de abrir lectura rápida.

### Archivos afectados
- **Hoja de ruta y docs:** `docs/HOJA_DE_RUTA_PDF_PROFESIONAL.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.
- **Producción Kotlin (Fase 1):** `DevicePdfAndReaderModels.kt`, `ScanModels.kt`, `PdfReadingStateStore.kt`, `DevicePdfDiscoveryRepository.kt`, `DocumentVaultRepository.kt`, `PdfSmartMarginCropper.kt`, `PdfReadAloudController.kt`, `PdfTextSearchExtractor.kt`, `PdfDocumentIntelligenceEngine.kt`, `PdfViewerSession.kt`, `PdfExportAndPrintHelper.kt`, `PdfViewerBottomControls.kt`, `PdfViewerOverlays.kt`, `PdfViewerReadingSurface.kt`, `PdfViewerSearchAndIndexSheets.kt`, `PdfViewerReflowAndTtsSheet.kt`, `PdfViewerGesturesAndDialogs.kt`, `DevicePdfExplorerSheet.kt`, `LibraryTopHeader.kt`, `PdfViewerDialog.kt`, `DocumentsLibraryScreen.kt`, `DevicePdfExplorerController.kt`, `NextScanViewModel.kt`, `NextScanApplication.kt`, `IncomingIntentParser.kt`, `NextScanRootHelpers.kt`, `NextScanLibraryRoute.kt`, `NextScanRootScreen.kt`, `MainActivity.kt`.
- **Pruebas:** `NextScanPhase1EliteViewerEngineTest.kt` (7/7), `NextScanPhase1EliteViewerUiE2ETest.kt` (3/3).

### Decisiones técnicas tomadas
- **Modularización estricta `≤ 400` líneas:** `PdfViewerDialog.kt` y `PdfViewerOverlays.kt` se dividieron en componentes cohesivos (`PdfViewerGesturesAndDialogs.kt`, `PdfViewerBottomControls.kt`, `PdfViewerReadingSurface.kt`, `PdfViewerSearchAndIndexSheets.kt`, `PdfViewerReflowAndTtsSheet.kt`) manteniendo `0` hallazgos en las 5 reglas personalizadas de `:detekt-rules`.
- **Seguridad defensiva y compatibilidad:** sin `MANAGE_EXTERNAL_STORAGE`, consultas `MediaStore` parametrizadas, temporales de lectura rápida confinados en `cacheDir/quick_viewer/` con purga al bloquear la bóveda y enlaces PDF externos restringidos a `https://` con confirmación del usuario.
- **Inmutabilidad preservada:** `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` intactos en `v2.6.3` (`versionCode = 46`).

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL in 5m 2s`** (`:detekt-rules:test`, `:app:detekt` `0` incidencias, `:baselineprofile`, `:app:testDebugUnitTest` **`283/283`** aprobadas, `0` fallidas, `0` omitidas, y `:app:lintDebug` en verde).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits).

---

## Fase 2 — Arsenal Avanzado de Manipulación PDF 100 % Offline (`v2.6.3`, 2027-01-01)

### Qué cambió y por qué
1. **Modelos y motores puros de manipulación PDF (`≤ 400` líneas, 100 % offline y seguros):**
   - `PdfPhase2Models.kt`: modelos inmutables `PdfStandardPageSize`, `PdfPageDiffStatus`, `PdfPageComparisonResult`, `PdfComparisonReport`, `PdfSplitPart`, `PdfRepairReport`, `PdfSmartSplitMode` y `PdfImpositionMode`.
   - `PdfRepairEngine.kt`: reparador forense de PDFs dañados (elimina basura inicial previa a `%PDF-`, recupera objetos `N G obj ... endobj`, reconstruye `/Pages`, `/Catalog`, referencias `/Pages`, `xref` exacta y cierre `%%EOF`), además de `rebuildCleanXref` reutilizado por los demás motores.
   - `PdfCompareEngine.kt`: comparador página por página entre 2 PDFs con diferencias textuales exactas (`+` añadidas / `−` eliminadas) y superposición visual de píxeles acotada en coral translúcido mediante `PdfRenderer` en dispositivo (degradación limpia en JVM puro).
   - `PdfSmartSplitAndMergeEngine.kt`: división por peso máximo (`< 1/2/5/10 MB` con búsqueda binaria y bandera `exceedsTargetSize`), división cada `N` páginas, separación de impares/pares y unión de `2+` PDFs inyectando `/Outlines` ISO 32000-1 compatible de forma nativa con `PdfDocumentIntelligenceEngine` de la Fase 1.
   - `PdfLayoutAndPrintEngine.kt`: aplanado permanente (`flattenPdf`, elimina `/AcroForm`, `/Annots`, `/JS`, `/JavaScript`, `/AA`, `/OpenAction`, `/XFA`), conversión real a escala de grises (`convertToGrayscale`), normalización de `/MediaBox` a A4/Carta (`normalizePageSizes`), imposición **N-Up (2 y 4 por hoja)** y orden exacto de pliegos para **Folleto (`computeBookletSpreadOrder`)**.
2. **Controlador desacoplado e interfaz Material 3 (`≥ 48 dp`, ES/EN):**
   - `PdfPhase2ToolkitController.kt` + `PdfPhase2DialogsHost.kt`: mantiene `NextScanViewModel.kt` en `≤ 400` líneas (`395` líneas) y coordina todas las operaciones con `runCancelSafeCatching`, guardado atómico en bóveda y recarga reactiva del snapshot.
   - `PdfAdvancedToolsSheet.kt` + `PdfCompareDialog.kt`: hoja Material 3 agrupada en 3 tarjetas (*Revisión e integridad*, *División inteligente*, *Normalización e impresión pro*) y diálogo comparador a pantalla completa con selector, insignias de resumen, filtros `Solo cambios` / `Todas` y vista visual/`+`/`−`.
   - Cableado en `NextScanViewModel.kt`, `MainActivity.kt`, `NextScanRootScreen.kt`, `EditorToolsBottomSheet.kt`, `PdfEditorComponents.kt`, `PdfEditorScreen.kt`, `DocumentActionsBottomSheet.kt`, `DocumentLibraryComponents.kt`, `DocumentsLibraryViewport.kt`, `LibrarySelectionAndFilters.kt` (`btn_unir_con_indice`), `DocumentsLibraryScreen.kt` y `NextScanLibraryRoute.kt`.
3. **Remediaciones aplicadas durante verificación autónoma:**
   - `PdfEditorScreen.kt`: eliminado punto y coma en `onToggleMultiSelect` para cumplir `NoSemicolons` (`398` líneas).
   - `NextScanViewModel.kt`: compactadas funciones auxiliares para quedar bajo `MaxFileLines` (`≤ 400` líneas).
   - `PdfRepairEngine.kt`: extraídos `extractRecoverableObjects`, `ensureCatalogAndPages` y `serializeRepairedPdf` para reducir la complejidad ciclomática de `repairPdfBytes` de `34` a por debajo de `32` (`CyclomaticComplexMethod`).
   - `PdfAdvancedToolsSheet.kt` y `PdfCompareDialog.kt`: migrados iconos direccionales a `Icons.AutoMirrored.Rounded.CompareArrows` y `Icons.AutoMirrored.Rounded.CallSplit`.
   - `NextScanPhase2ToolkitEngineTest.kt`: corregido campo `page0Based` de `PdfOutlineItem` y firma `suspend` en `waitUntil`.

### Archivos afectados
- **Nuevos (producción):** `PdfPhase2Models.kt`, `PdfRepairEngine.kt`, `PdfCompareEngine.kt`, `PdfSmartSplitAndMergeEngine.kt`, `PdfLayoutAndPrintEngine.kt`, `PdfPhase2ToolkitController.kt`, `PdfAdvancedToolsSheet.kt`, `PdfCompareDialog.kt`, `PdfPhase2DialogsHost.kt`.
- **Modificados (producción):** `NextScanViewModel.kt`, `MainActivity.kt`, `NextScanRootScreen.kt`, `EditorToolsBottomSheet.kt`, `PdfEditorComponents.kt`, `PdfEditorScreen.kt`, `DocumentActionsBottomSheet.kt`, `DocumentLibraryComponents.kt`, `DocumentsLibraryViewport.kt`, `LibrarySelectionAndFilters.kt`, `DocumentsLibraryScreen.kt`, `NextScanLibraryRoute.kt`.
- **Nuevos (pruebas):** `NextScanPhase2ToolkitEngineTest.kt` (8 pruebas unitarias/seguridad/integración), `NextScanPhase2ToolkitUiE2ETest.kt` (4 pruebas E2E Compose `360×780 dp`).
- **Documentación:** `docs/HOJA_DE_RUTA_PDF_PROFESIONAL.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Degradación limpia sin Skia nativo:** en Robolectric JVM `PdfRenderer` no está disponible; `PdfCompareEngine` y `PdfLayoutAndPrintEngine` preservan procesamiento estructural/textual 100 % real en Kotlin puro y activan fidelidad visual completa con `PdfRenderer` en dispositivos Android reales.
- **Compatibilidad directa Fase 2 → Fase 1:** `PdfSmartSplitAndMergeEngine.injectOutlinesIntoPdf` genera árboles `/Outlines` ISO 32000-1 exactos que `PdfDocumentIntelligenceEngine` de la Fase 1 ya lee y navega sin cambios adicionales.
- **Inmutabilidad preservada:** `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` se mantienen intactos en `v2.6.3` (`versionCode = 46`).

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL in 1m 32s`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:baselineprofile`, `:app:testDebugUnitTest` **`55` suites / `295/295` pruebas aprobadas**, `0` fallidas, `0` omitidas, y `:app:lintDebug` en verde).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits).

---

## Fase 3 — Revisión, Formularios Interactivos `AcroForm` y Estudio de Sellos (`v2.6.3`, 2027-01-01)

### Qué cambió y por qué
1. **Modelos, almacenes seguros y motores puros (`≤ 400` líneas, 100 % offline):**
   - `PdfPhase3Models.kt`: modelos inmutables `PdfReviewMarkupType`, `PdfInkPoint`, `PdfReviewAnnotationSpec`, `PdfExtractedImageItem`, `PdfAcroFieldType`, `PdfAcroFormField`, `PdfAcroFieldUpdate`, `FrequentUserProfile` y `SavedStampAsset`.
   - `FrequentProfileStore.kt`: almacenamiento atómico `.tmp -> rename` para **«Mis datos frecuentes»**, saneamiento estricto contra caracteres de control/BiDi y bandera `requireBiometricForAutofill`.
   - `StampLibraryStore.kt`: biblioteca local confinada en `filesDir/stamps/` con `extractTransparentStampPng(rawBytes, threshold, tintArgb)` para eliminar el fondo blanco de sellos/firmas fotografiados y aplicar tintas opcionales (*Original / Azul / Negro / Rojo*).
   - `PdfReviewAndAnnotationsEngine.kt`: anotaciones estándar PDF `/Underline`, `/StrikeOut`, notas adhesivas `/Text` `/Comment`, dibujo vectorial a mano alzada `/Ink` y extracción masiva de imágenes incrustadas (`/Subtype /Image`, JPEG y FlateDecode RGB/Gray) empaquetadas mediante `buildImagesZipBytes`.
   - `PdfAcroFormEngine.kt`: inspección y rellenado de formularios `AcroForm` (`/FT /Tx`, `/FT /Btn`, `/FT /Ch`), activación de `/NeedAppearances true`, decodificación octal `\ddd` y `suggestProfileValue` (coincidencia inteligente ES/EN con datos frecuentes).
2. **Controlador desacoplado e interfaz Material 3 (`≥ 48 dp`, ES/EN):**
   - `PdfPhase3Controller.kt` + `PdfPhase3DialogsHost.kt`: expuestos a través de `PdfPhase2ToolkitController.phase3` y `PdfPhase2DialogsHost` sin modificar ni inflar `NextScanViewModel.kt` (`395` líneas) ni `NextScanRootScreen.kt` (`392` líneas).
   - `PdfReviewToolsDialog.kt`: diálogo a pantalla completa para elegir tipo de anotación, página, color, nota adhesiva y trazo `/Ink` en `Canvas` con Deshacer/Limpiar.
   - `PdfAcroFormDialog.kt`: diálogo a pantalla completa para editar campos `/Tx`/`/Btn`/`/Ch`, gestionar «Mis datos frecuentes» y autorrellenar con puerta biométrica opcional (`BiometricLockHelper`).
   - `StampStudioDialog.kt`: estudio a pantalla completa con **Android Photo Picker** (cero permisos de almacenamiento), deslizador de umbral (`60..245`) con vista previa transparente en vivo, tintas, guardado, estampado (`NativeScanEngine.stampSignatureOnPdf` con `PdfSignaturePlacement`) y borrado de **«Mis sellos»**.
   - `PdfAdvancedToolsSheet.kt`: añade el Grupo 4 *Revisión, formularios y sellos* (`btn_fase3_anotar`, `btn_fase3_acroform`, `btn_fase3_sellos`, `btn_fase3_extraer_imagenes`).
3. **Remediaciones aplicadas durante verificación autónoma:**
   - `PdfReviewAndAnnotationsEngine.kt` y `PdfAcroFormEngine.kt`: reemplazado `Regex.replaceFirst` con cadenas de reemplazo literales por `find` + `replaceRange` para impedir que escapes octales PDF (ej. `\351` para `é`) o `$` fueran interpretados y dañados.
   - `PdfAcroFormEngine.kt`: añadida decodificación octal `\([0-7]{1,3})` en `unescapePdfString` (caso `Básico` / `\341`).
   - `StampStudioDialog.kt`: envuelto `Slider` del umbral en `Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("slider_umbral_sello"))` porque `Slider` en Material 3 BOM `2026.12.00` reporta internamente `44.0.dp` de altura y limitaba el `heightIn` interno.
   - `NextScanPhase3UiE2ETest.kt`: actualizado desplazamiento en `LazyColumn` a `performScrollToNode(hasTestTag("btn_estampar_sello_Pagado"))`.

### Archivos afectados
- **Nuevos (producción):** `PdfPhase3Models.kt`, `FrequentProfileStore.kt`, `StampLibraryStore.kt`, `PdfReviewAndAnnotationsEngine.kt`, `PdfAcroFormEngine.kt`, `PdfPhase3Controller.kt`, `PdfReviewToolsDialog.kt`, `PdfAcroFormDialog.kt`, `StampStudioDialog.kt`, `PdfPhase3DialogsHost.kt`.
- **Modificados (producción):** `PdfPhase2ToolkitController.kt`, `PdfPhase2DialogsHost.kt`, `PdfAdvancedToolsSheet.kt`.
- **Nuevos (pruebas):** `NextScanPhase3EngineTest.kt` (5 pruebas unitarias/seguridad/bóveda), `NextScanPhase3UiE2ETest.kt` (4 pruebas E2E Compose `360×780 dp`).
- **Documentación:** `docs/HOJA_DE_RUTA_PDF_PROFESIONAL.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Integración modular sin inflar clases raíz:** acoplar `phase3` en `PdfPhase2ToolkitController` y `PdfPhase3DialogsHost` en `PdfPhase2DialogsHost` preservó intactos `NextScanViewModel.kt` y `NextScanRootScreen.kt` bajo el límite estricto `≤ 400` líneas.
- **Cero permisos de almacenamiento:** el Estudio de Sellos usa exclusivamente Android Photo Picker (`PickVisualMediaRequest(ImageOnly)`) y confina los PNG resultantes a `filesDir/stamps/`.
- **Inmutabilidad preservada:** `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` intactos en `v2.6.3` (`versionCode = 46`).

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL in 3m 38s`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:baselineprofile`, `:app:testDebugUnitTest` **`57` suites / `304/304` pruebas aprobadas**, `0` fallidas, `0` omitidas, y `:app:lintDebug` en verde).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits).

---

## Mejoras Técnicas del Editor Directo — Selección Nativa, Formato Parcial por Tramos, Arrastre de Capas y «Cristal Vivo» (`v2.6.3`, 2027-01-01)

### Qué cambió y por qué
1. **Selección libre de texto con las 2 gotas nativas de Android y `TextToolbar` dentro de párrafos editados:**
   - `DirectStudioCanvasGestures.kt`: añadido `computeActiveLayerScreenRect` (con márgenes generosos `40 px` laterales y `72 px` inferior para proteger las dos gotas nativas) y bloqueo selectivo del paneo con 1 dedo y `onTap` de deselección dentro del cuadro activo cuando `isInlineEditing()` está activo; el gesto de 2 dedos sigue permitiendo mover/hacer zoom sobre la hoja en cualquier punto.
   - `ComposerLayerNode.kt`, `DirectStudioStateHolder.kt` y `DirectStudioCanvas.kt`: expuesto `onInlineSelectionChange: (TextRange) -> Unit` hacia el estado del editor (`inlineTextSelection`), preservando el `TextRange` seleccionado al pulsar controles de estilo y evitando saltos automáticos de cámara mientras el usuario arrastra las gotas de selección (`!fieldValue.selection.collapsed`).
2. **Formato parcial por tramo seleccionado (Negrita, Cursiva y Color RGB) sin usar resaltadores de fondo:**
   - `RichTextSpanModels.kt` + `RichTextSpanLayoutEngine.kt`: definidos `TextSpanStyle`, `StyledTextRun` y `TextSpanStyleEngine` (`normalizeSpans`, `applyStyleToRange`, `isRangeBold`, `isRangeItalic`, `effectiveRangeRgb`, `adjustSpansForTextEdit`, `toAnnotatedString`, `resolveStyledRuns`, `wrapStyledLines` y `encodeSpansCompactJson`).
   - `PageComposerModels.kt`, `DirectEditModels.kt`, `DirectStudioDraftCodec.kt`, `DirectStudioAutoSaveController.kt` y `DirectStudioActionBuilders.kt`: integrado `richSpans` en `PageComposerLayer.TextBox` y `PdfRichTextBoxSpec` con persistencia JSON acotada (`≤ 512` tramos), sensibilidad SHA-256 en autoguardado, reajuste automático de índices al escribir/borrar caracteres y registro único de Undo/Redo al finalizar edición inline si cambiaron texto o tramos.
   - `ComposerInlineSpanActions.kt`, `ComposerInlineFormatBar.kt` y `DirectStudioBottomAreaHost.kt`: indicador vivo `badge_seleccion_parcial_inline` y aplicación de Negrita, Cursiva y Color únicamente al rango `[min, max)` cuando hay selección activa en `BasicTextField`.
   - `DirectStudioRangeActions.kt`, `ComposerRangeActionBar.kt`, `ComposerRangeScreenOverlay.kt` y `DirectPageStudioDialog.kt`: añadidas acciones rápidas `btn_rango_negrita` y `btn_rango_color` (`≥ 48 dp`) en modo `RANGE` que extraen el tramo OCR seleccionado, cubren el original con tono de papel y aplican el nuevo estilo en un solo toque (`applyOcrRangeQuickStyle`).
   - **Exportación PDF vectorial multi-estilo en Kotlin y Rust:** `LocalPdfStyledTextOps.kt` + `LocalPdfVectorWriter.kt` + `LocalPdfFallbackOperations.kt` (fuentes `/FReg`, `/FBold`, `/FItal`, `/FBI`, Serif/Mono, color `rg` y justificado `Tw` con medición real por segmento), más el módulo nativo Rust `rust/nextscan-core/src/pdf_rich_spans.rs` + `jni_v2.rs` (`nativeApplyRichTextBoxSpannedOnPdf`) + `NextScanNativeBridge.kt` + `ResilientScanEngine.kt` y prueba real añadida en `rust/nextscan-core/tests/engine_real_tests.rs`.
3. **Reordenamiento de capas por arrastre directo con el dedo en el panel de Capas:**
   - `ComposerLayersDrawer.kt` + `ComposerLayerRowCard.kt` (modularizado para mantener ambos archivos `< 280` líneas): visible tirador táctil `Icons.Rounded.DragHandle` (`tirador_arrastre_capa_*`, `≥ 48 dp`) aislado fuera de `.clickable { onSelect() }` para evitar competencia táctil y fusión en TalkBack, con `detectVerticalDragGestures` en vivo (elevación `zIndex(10f)` y desplazamiento fluido `graphicsLayer`) y botones accesibles `btn_capa_subir` / `btn_capa_bajar` (`≥ 48 dp`).
   - `DirectStudioPageActions.kt`: corregido `reorderLayerById` y añadido `moveVisibleLayerTopDown` para mantener siempre los parches correctores `isErasePatch` anclados en la base debajo de las capas visibles y agrupar todo el arrastre en **1 solo paso Undo/Redo** mediante `beginHistoryGesture()` / `commitHistoryGesture()`.
4. **Mayor translucidez en ventanas emergentes y paneles flotantes («Cristal Vivo») con contraste WCAG 2.1 AA (`≥ 4.5:1`):**
   - `NextScanGlassTokens.kt`: ajustados `DARK_WINDOWS_TINT` (`0.60f`), `LIGHT_WINDOWS_TINT` (`0.56f`), `DARK_TINT_REAL` (`0.60f`), `LIGHT_TINT_REAL` (`0.58f`), `DARK_FALLBACK_LITE` (`0.78f`), `LIGHT_FALLBACK_LITE` (`0.80f`) y pinceles LITE/Windows Liquid, calibrando `DARK_TEXT_PRIMARY/SECONDARY` y `LIGHT_TEXT_PRIMARY/SECONDARY` para garantizar contraste `≥ 4.58:1` incluso sobre blanco o negro puros.
   - `NextScanGlass.kt` y `ComposerLayersDrawer.kt`/`ComposerLayerRowCard.kt`: `nextScanSheetContainerColor()` ahora es translúcido (`alpha = 0.80f`) en niveles `REAL`/`LITE` y 100 % opaco en `FLAT`, y se aligeró la doble opacidad interna de tarjetas en el panel Capas (`0.42f`–`0.46f`).

### Archivos afectados
- **Nuevos (producción Kotlin):** `RichTextSpanModels.kt`, `RichTextSpanLayoutEngine.kt`, `ComposerInlineSpanActions.kt`, `LocalPdfStyledTextOps.kt`, `ComposerLayerRowCard.kt`.
- **Nuevos (producción Rust):** `rust/nextscan-core/src/pdf_rich_spans.rs`.
- **Modificados (producción):** `PageComposerModels.kt`, `DirectEditModels.kt`, `DirectStudioDraftCodec.kt`, `DirectStudioAutoSaveController.kt`, `DirectStudioStateHolder.kt`, `DirectStudioActionBuilders.kt`, `DirectStudioCanvasGestures.kt`, `ComposerLayerNode.kt`, `ComposerInlineFormatBar.kt`, `DirectStudioBottomAreaHost.kt`, `DirectStudioCanvas.kt`, `DirectPageStudioDialog.kt`, `DirectStudioRangeActions.kt`, `ComposerRangeActionBar.kt`, `ComposerRangeScreenOverlay.kt`, `DirectStudioPageActions.kt`, `ComposerLayersDrawer.kt`, `LocalPdfVectorWriter.kt`, `LocalPdfFallbackOperations.kt`, `NextScanNativeBridge.kt`, `ResilientScanEngine.kt`, `NextScanGlassTokens.kt`, `NextScanGlass.kt`, `rust/nextscan-core/src/pdf_direct_edit.rs`, `rust/nextscan-core/src/lib.rs`, `rust/nextscan-core/src/jni_v2.rs`.
- **Pruebas:** `app/src/test/kotlin/com/nextscan/app/NextScanDirectEditorRichAndGlassTest.kt` (nuevo, 6 pruebas integrales unitarias/PDF/Compose UI), `rust/nextscan-core/tests/engine_real_tests.rs` (nueva prueba real `pdf_rich_spans_exporta_negrita_y_color_parcial_en_mismo_parrafo`).
- **Documentación:** `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Modularidad `≤ 400` líneas y complejidad Detekt `0` incidencias:** se extrajeron `RichTextSpanLayoutEngine.kt`, `ComposerLayerRowCard.kt` y `applySingleFingerPanStep`, dejando todos los archivos `.kt` y `.rs` por debajo de `400` líneas y sin semicolons ni advertencias de compilación.
- **Aislamiento semántico y táctil del tirador `DragHandle`:** mover `.clickable { onSelect() }` al bloque central de información de cada fila impide que el clic compita con `detectVerticalDragGestures` y permite a TalkBack y a Compose UI Test localizar cada tirador (`≥ 48 dp`) de forma independiente.
- **Compatibilidad retroactiva Rust y compilación local pendiente de `.so`:** se mantuvo `RichTextBoxRequest` intacto y se incorporó `apply_rich_text_box_with_spans_on_pdf` + JNI `nativeApplyRichTextBoxSpannedOnPdf`. En este entorno contenedor no está instalado `cargo`, por lo que al compilar en local debe ejecutarse `cargo test && cargo clippy -- -D warnings` y `./scripts/build_rust_android.sh` (o `.ps1`) para empaquetar el nuevo símbolo JNI en `libnextscan_core.so` (mientras tanto `ResilientScanEngine` usa el escritor vectorial multi-estilo en Kotlin de forma transparente).
- **Inmutabilidad preservada:** `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` intactos en `v2.6.3` (`versionCode = 46`).

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL in 4m 11s`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:baselineprofile`, `:app:testDebugUnitTest` **`58` suites / `310/310` pruebas aprobadas**, `0` fallidas, `0` omitidas, y `:app:lintDebug` en verde).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits).

---

## Registro de Cierre — Transición de Resorte Material Motion en Capas y Auditoría Forense Integral (`v2.6.3`, 2027-01-01)

### Qué cambió y por qué
1. **Transición de apertura y cierre con resorte suave Material Motion en el panel lateral de Capas (`NextScanMotion.kt`, `ComposerLayersDrawer.kt`):**
   - Añadidas las constantes `SIDE_DRAWER_ENTER_DAMPING = 0.82f`, `SIDE_DRAWER_ENTER_STIFFNESS = Spring.StiffnessMediumLow`, `SIDE_DRAWER_EXIT_STIFFNESS = Spring.StiffnessMedium` y las transiciones `sideDrawerSpringEnter(performanceTier)` / `sideDrawerSpringExit(performanceTier)` en `NextScanMotion.kt`:
     - **`FULL`:** entrada espacial con resorte suave desde el borde derecho, ligera escala con pivote derecho (`0.96f -> 1f`) y fundido enfatizado; salida limpia amortiguada.
     - **`LOW_END`:** deslizamiento amortiguado ligero sin escalado para preservar fluidez en gama baja/batería baja.
     - **`INSTANT`:** aparición/desaparición instantánea respetando la preferencia del sistema de reducir animaciones.
   - Integrado `BackHandler(enabled = visible, onBack = onDismiss)` y `motionTier: MotionPerformanceTier = rememberMotionPerformanceTier()` en `ComposerLayersSideDrawer`.
2. **Auditoría forense integral del proyecto completo y remediación de los 8 hallazgos verificados:**
   - **H-01 (Alto — Escape de rutas y temporales persistentes en ZIP de imágenes):** `PdfPhase3Controller.extractAllImages` ahora sanea `doc.displayName` con `VaultPdfFileIo.sanitizeFileName`, añade sufijo único, verifica confinamiento canónico bajo `cacheDir/extracted_images/` y escribe de forma atómica (`.tmp` → destino). `SharedPdfCacheHelper.purgeExtractedImages` limpia esa carpeta al arrancar y en `MainActivity.lockVaultImmediately()`.
   - **H-02 (Alto — Confinamiento de bóveda y límites de memoria en Fase 2/3 y Comparador):** `PdfPhase2ToolkitController.readBytesSafe` y `PdfPhase3Controller.readBytesSafe` delegan primero en `repository.readDocumentBytes(doc, isLowRamTier)` con respaldo únicamente para rutas canónicas dentro de `cacheDir/quick_viewer/` acotadas por `MAX_SAFE_LOW_RAM_PDF_BYTES` / `MAX_URI_BYTES`. `PdfCompareEngine.compareFiles` valida tamaño `1L..32 MB` por archivo y recicla `scaledA`/`scaledB` en `finally`.
   - **H-03 (Alto — Validación estricta de enlaces HTTPS embebidos):** `PdfDocumentIntelligenceEngine.sanitizeSafeHttpsUrl` usa `java.net.URI` estricto rechazando `@` (userinfo), IPv6 en corchetes, rangos locales/privados/CGNAT (`0.*`, `10.*`, `127.*`, `169.254.*`, `172.16..31.*`, `192.168.*`, `100.64..127.*`), dominios `.localhost`/`.local`/`.internal` y `\`; `PdfExternalLinkConfirmDialog` revalida la URL antes de lanzar `ACTION_VIEW`.
   - **H-04 (Alto — Lectura SAF sin límite de memoria):** `DirectStudioFontActions.kt` reemplaza `readBytes()` sin límite por `DocumentSecurityValidator.readStreamBounded` (`16 MB` imágenes / `12 MB` fuentes).
   - **H-05 (Alto — Fuga nativa de `Inflater` y expansión de píxeles):** `PdfReviewAndAnnotationsEngine.kt` libera `Inflater` en `try/finally`, controla `needsInput() || needsDictionary()`, topa el búfer inflado a `24 MB`, la entrada PDF a `64 MB` y `MAX_RAW_PIXELS` a `6_000_000L`.
   - **H-06 (Alto — Fallo abierto en biometría de autorrelleno AcroForm):** `PdfAcroFormDialog.kt` desenrolla `ContextWrapper` para hallar `FragmentActivity` y aplica política estrictamente cerrada (*fail-closed*) cuando `requireBiometricForAutofill == true`, bloqueando el autorrelleno con aviso claro si no hay biometría/PIN disponible.
   - **H-07 (Medio — Integridad AcroForm, guardia `NaN` en Rust y conteo ProGuard):** `PdfAcroFormEngine.kt` soporta paréntesis escapados `((?:\\.|[^\\)])*)`, topa PDFs a `64 MB` y valida `/FT` + ausencia de bandera `ReadOnly` (`(ff and 1) != 0`) antes de mutar. `rust/nextscan-core/src/pdf_rich_spans.rs` añade tope `MAX_SPANS_JSON_BYTES = 65_536` y `finite_clamp` contra `f32::NAN`. `app/proguard-rules.pro` actualiza comentario a `32` métodos JNI.
   - **H-08 (Medio — Decodificación de sellos y selector en hilo principal):** `StampStudioDialog.kt` mueve la lectura del Photo Picker a `Dispatchers.IO` y decodifica miniaturas de sellos en `produceState` sobre `Dispatchers.IO` con `inSampleSize` acotado a `192 px`.

### Archivos afectados
- **Modificados (producción Kotlin):** `ui/theme/NextScanMotion.kt`, `ui/components/ComposerLayersDrawer.kt`, `ui/viewmodel/PdfPhase2ToolkitController.kt`, `ui/viewmodel/PdfPhase3Controller.kt`, `data/storage/SharedPdfCacheHelper.kt`, `MainActivity.kt`, `data/pdf/PdfCompareEngine.kt`, `data/pdf/PdfDocumentIntelligenceEngine.kt`, `ui/components/PdfViewerGesturesAndDialogs.kt`, `ui/components/DirectStudioFontActions.kt`, `data/pdf/PdfReviewAndAnnotationsEngine.kt`, `ui/components/PdfAcroFormDialog.kt`, `data/pdf/PdfAcroFormEngine.kt`, `ui/components/StampStudioDialog.kt`.
- **Modificados (Rust y R8):** `rust/nextscan-core/src/pdf_rich_spans.rs`, `app/proguard-rules.pro`.
- **Nuevo (pruebas y PoCs):** `app/src/test/kotlin/com/nextscan/app/NextScanForensicAuditAndSpringDrawerTest.kt` (6 pruebas unitarias, PoC de seguridad y Compose UI).
- **Documentación y artefacto:** `README.md`, `ARCHITECTURE.md`, `MEMORY.md` y reporte `walkthrough.md`.

### Decisiones técnicas tomadas
- **Resorte espacial amortiguado (`0.82f`) sin rebote excesivo en documentos:** ofrece sensación táctil fluida estilo Material 3 Expressive en equipos estándar mientras degrada limpiamente a `LOW_END` (sin escalado) e `INSTANT` (accesibilidad).
- **Cierre estricto (*fail-closed*) y purga en bloqueo de bóveda:** garantiza que ni datos personales de autorrelleno ni archivos ZIP temporales extraídos sobrevivan a un entorno sin biometría o a una sesión bloqueada.
- **Límite `≤ 400` líneas preservado en todo el proyecto:** todos los archivos modificados (`.kt` y `.rs`) permanecen estrictamente bajo `400` líneas y `0` incidencias Detekt.
- **Inmutabilidad preservada:** `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` sin modificar (`v2.6.3` / `versionCode = 46`).

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL in 4m 10s`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:baselineprofile`, `:app:testDebugUnitTest` **`59` suites / `316/316` pruebas aprobadas**, `0` fallidas, `0` omitidas, y `:app:lintDebug` en verde).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se crearon commits); al compilar en local con Rust/NDK, ejecutar `cargo test && cargo clippy -- -D warnings` y `./scripts/build_rust_android.sh` (o `.ps1`) para incluir el blindaje `finite_clamp` / `64 KB` de `pdf_rich_spans.rs` en los binarios `.so`.





---

## Cierre Release oficial — NextScan `v2.6.4` (`versionCode = 47`, 2026-12-31)

### Qué se incorporó, limpió y publicó
- Incorporados los commits `3aa68c5` y `2803847` de `origin/main` (`ComposerRangeAutoScroll`, `NextScanAdaptiveDisplay`, `NextScanAdaptiveText`, 3 nuevas reglas Detekt Compose en `:detekt-rules`, remediación de 135 hallazgos UI/táctiles `≥ 48 dp` y endurecimiento TLS de `SecureGoogleFontGateway`).
- Eliminada captura sin referencias `public/assets/aistudio/Screenshot_20261231-104159_NextScan_429a56a6.png` (~857 KB) y directorios vacíos.
- Versión subida a **`2.6.4` (`VERSION_CODE = 47`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md`.
- `CHANGELOG.md` y notas del Release redactados en **lenguaje sencillo y cotidiano para usuarios**, sin jerga técnica.
- Validación completa y compilación de APK Release ejecutadas con `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`.

---

## Cierre Release oficial — NextScan `v2.6.5` (`versionCode = 48`, 2027-01-01)

### Qué se incorporó, corrigió y publicó
- Incorporado el commit `041d243` de `origin/main` (Explorador local de PDFs, Visor Élite con búsqueda/índice/reflow/TTS, herramientas avanzadas Fase 2 y Fase 3, selección nativa con 2 gotas + formato parcial `RichTextSpan`, arrastre vertical en panel de capas con resorte Material Motion, mayor transparencia «Cristal Vivo» y remediación de 8 hallazgos forenses).
- **Corrección Rust en `pdf_rich_spans.rs`:** ajustado `FontVariantEntry.widths` de `[u16; 256]` a `[u16; 224]` para coincidir con `embed_font_with_metrics` y `measure_winansi_line_width`.
- Recompiladas librerías nativas Rust (`arm64-v8a` y `armeabi-v7a`) con el nuevo módulo `pdf_rich_spans` y símbolo JNI `nativeApplyRichTextBoxSpannedOnPdf`.
- Versión subida a **`2.6.5` (`VERSION_CODE = 48`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md` (notas en lenguaje sencillo y claro).

---

## Registro de Cierre — Estándares de Calidad Android (Google), Pruebas E2E Locales Gratuitas y Auditoría de Comportamiento (`v2.6.5`)

### Qué cambió y por qué
1. **Auditoría profunda de comportamiento real (6 fallos latentes corregidos en el resto de la app):**
   - **`StampStudioDialog.kt` (congelamiento al mover el deslizador de umbral):** el cálculo de eliminación de fondo blanco y decodificación PNG corría síncronamente en el hilo visual dentro de `remember(...)`. Se movió a `LaunchedEffect` sobre `Dispatchers.Default` con debounce de `60 ms` e indicador visual `sello_procesando_preview`.
   - **`PdfCompareEngine.kt` (fuga nativa y desbordamiento de memoria en PDFs largos):** al fallar la apertura del segundo archivo quedaban abiertos `PdfRenderer`/`ParcelFileDescriptor`, y se retenían en RAM todos los bitmaps de diferencia sin tope. Se aseguró cierre completo ante fallos parciales, cancelación cooperativa (`currentCoroutineContext().ensureActive()`) y límite `MAX_VISUAL_PREVIEW_PAGES = 16` reciclando el resto al instante.
   - **`PdfPhase2ToolkitController.kt` (resultados tardíos al cerrar o cambiar documento):** `runComparison` no cancelaba comparaciones anteriores ni verificaba si el diálogo seguía abierto. Se rastreó `compareJob` con cancelación en `openCompare`/`dismissCompare`/`runComparison`.
   - **`PdfPhase3Controller.kt` (lectura/escritura de disco en el hilo visual y carrera en AcroForm):** `attachContext`, `openStampStudio`, `saveFrequentProfile`, `saveStampAsset` y `deleteStampAsset` hacían E/S en el hilo principal, y `openAcroForm` no se cancelaba al cerrar. Se movió toda la E/S a `Dispatchers.IO` y se rastrearon/cancelaron `acroFormJob` y `storeRefreshJob`.
   - **`DevicePdfExplorerController.kt` (toques rápidos superpuestos y E/S en el hilo visual):** se cancelan trabajos previos en `refreshDevicePdfs` y `openExternalPdfQuickView` y toda la interacción con `DevicePdfDiscoveryRepository` corre en `Dispatchers.IO`.
   - **`DirectPageStudioDialog.kt` (imagen residual al cambiar de hoja):** `pageBmp` ahora limpia su valor (`value = null`) al cambiar de página antes de cargar la nueva miniatura.
2. **Guardia automática oficial de Google en modo prueba (`NextScanDebugStrictMode.kt` + `NextScanApplication.kt`):**
   - Activa `StrictMode` (`ThreadPolicy` + `VmPolicy`, modo registro `penaltyLog`) **solo en compilaciones `debug`** (cero impacto en el APK Release) para avisar en Logcat si alguna pantalla bloquea el hilo visual o deja un recurso nativo sin cerrar.
3. **Suite E2E local 100 % gratuita (sin usar minutos de pago en GitHub Actions):**
   - Flujos Maestro listos para ejecutar en teléfono real por USB: `.maestro/config.yaml`, `01_smoke_crear_y_editor.yaml`, `02_smoke_visor_elite.yaml` y `03_smoke_ajustes_y_salud.yaml`, con lanzadores en 1 comando `scripts/run_smoke_local.ps1` (Windows) y `scripts/run_smoke_local.sh` (Linux/macOS) que además revisan `StrictMode` al terminar.
   - Suite de contratos comportamentales JVM `NextScanGoogleStandardE2EContractTest.kt` (6 nuevas pruebas verificando `StrictMode`, límites/cierre de `PdfCompareEngine`, cancelación de tareas en los 3 controladores y comportamiento fluido de `StampStudioDialog`).

### Archivos afectados
- **Modificados (producción Kotlin):** `NextScanApplication.kt`, `ui/components/StampStudioDialog.kt`, `data/pdf/PdfCompareEngine.kt`, `ui/viewmodel/PdfPhase2ToolkitController.kt`, `ui/viewmodel/PdfPhase3Controller.kt`, `ui/viewmodel/DevicePdfExplorerController.kt`, `ui/components/DirectPageStudioDialog.kt`.
- **Nuevos (producción, pruebas y automatización local gratis):** `core/NextScanDebugStrictMode.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanGoogleStandardE2EContractTest.kt`, `.maestro/config.yaml`, `.maestro/01_smoke_crear_y_editor.yaml`, `.maestro/02_smoke_visor_elite.yaml`, `.maestro/03_smoke_ajustes_y_salud.yaml`, `scripts/run_smoke_local.ps1`, `scripts/run_smoke_local.sh`.
- **Documentación sincronizada:** `README.md`, `ARCHITECTURE.md`, `MEMORY.md` (sin alterar `version.properties`, `Cargo.toml`, `CHANGELOG.md` ni `.github/workflows/ci.yml`).

### Decisiones técnicas tomadas
- **Cero costo en GitHub Actions:** no se agregaron emuladores en la nube al workflow; las pruebas visuales reales corren 100 % gratis en el equipo del usuario con Maestro + su teléfono por USB.
- **StrictMode solo en `debug` con `penaltyLog()`:** alerta de inmediato sobre cualquier lectura de disco en pantalla o fuga de `PdfRenderer`/`Activity` sin provocar cierres artificiales por componentes internos de fabricantes Android.
- **Límites inmutables preservados:** todos los archivos `.kt` permanecen `≤ 400` líneas, `0` punto y coma, `≤ 160` caracteres por línea y `0` incidencias Detekt.

### Estado actual del sistema
- **Versión:** `2.6.5` (`versionCode = 48`).
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:baselineprofile`, `:app:testDebugUnitTest` **`328/328` pruebas aprobadas**, y `:app:lintDebug` en verde).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se ejecutaron commits).

---

## Registro de Cierre — Prueba UI E2E del Flujo Principal de Escaneo (`v2.6.5`)

### Qué cambió y por qué
1. **Nueva suite E2E de interfaz con Compose UI Test (`NextScanDocumentScanningE2EUiTest.kt`):**
   - Valida de extremo a extremo sobre `NextScanRootScreen`, `NextScanViewModel`, `AndroidLocalFallbackEngine` y `DocumentVaultRepository` en disco real:
     - **Flujo principal de escaneo multipágina:** Biblioteca → menú Crear → Escáner → cambio de filtro óptico → captura de 2 páginas reales en Modo Lote con tira viva (`tira_lote_vivo`, `filmstrip_page_1`, `filmstrip_page_2`) → apertura de revisión de lote (`btn_lote_listo_pdf`) → filtro masivo en todas las hojas → nombrado y compilación real del PDF en bóveda validado por `DocumentSecurityValidator` → apertura desde tarjeta en Biblioteca y navegación en el Visor PDF (`1/2 → 2/2`).
     - **Retoma en su lugar + Modo Cédula A4:** captura frente/reverso, pulsación de `btn_revisar_lote` y `btn_lote_retomar_<id>`, verificación de `banner_retomar_pagina`, reemplazo in-place preservando 2 páginas y exportación a **Cédula A4** (PDF de 1 hoja verificado en disco y en biblioteca).
     - **Guardia de salida segura:** al pulsar `btn_volver_documentos` con páginas pendientes muestra el diálogo de confirmación y permite descartar el lote sin errores.
2. **Corrección real de UX detectada por la prueba E2E (`NextScanRootScreen.kt`):**
   - Al capturar una página, el `SnackbarHost` en `NextScanTab.ESCANEAR` tenía `padding(bottom = 0.dp)` y quedaba encima del obturador, la galería y el botón `btn_revisar_lote`, bloqueando el toque táctil justo tras escanear. Se elevó a `104.dp` en la pestaña del Escáner (respetando `≤ 400` líneas).

### Archivos afectados
- **Nuevo:** `app/src/test/kotlin/com/nextscan/app/NextScanDocumentScanningE2EUiTest.kt`.
- **Modificados:** `app/src/main/kotlin/com/nextscan/app/NextScanRootScreen.kt`, `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:baselineprofile`, `:app:testDebugUnitTest` **`331/331` pruebas aprobadas**, `:app:lintDebug` en verde).
- `compile_applet`: ✅ Validado al cierre.
- Sin repositorio `.git` en el espacio de trabajo actual (no se ejecutaron commits).



---

## Cierre Release oficial — NextScan `v2.6.6` (`versionCode = 49`, 2027-01-01)

### Qué se incorporó, validó y publicó
- Incorporado el commit `9ef8703` de `origin/main` (correcciones completas del Visor PDF Élite en `PdfViewerRenderController`, `PdfViewerReadingSurface`, `PdfViewerDialog` y `PdfViewerReflowAndTtsSheet`, mejoras de fluidez y cancelación en controladores, elevación del `SnackbarHost` en el escáner, `NextScanDebugStrictMode` en debug, suites E2E/regresión `NextScanPdfViewerPatchRegressionTest`, `NextScanGoogleStandardE2EContractTest`, `NextScanDocumentScanningE2EUiTest` y flujos locales Maestro).
- Versión subida a **`2.6.6` (`VERSION_CODE = 49`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md` (notas en lenguaje sencillo y claro).
- Validación y compilación ejecutadas con `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`.

---

## Registro de Cierre — Corrección de las 2 Gotas Azules de Selección en Editor + Voz Modo Audiolibro Offline (`v2.6.6`)

### Qué cambió y por qué
1. **Corrección raíz de las 2 gotas azules nativas de Android en el Editor de Página (`DirectStudioCanvasGestures.kt` + `DirectStudioCanvas.kt`):**
   - **Causa raíz detectada:** `isEditingInline` no formaba parte de las claves de `.pointerInput(...)` ni estaba envuelto en `rememberUpdatedState`. Al abrir la página, ambos bloques de gestos quedaban congelados con `isEditingInline = false` para siempre; por eso, al mantener presionada una palabra o hacer doble toque dentro del cuadro de texto editado, el lienzo robaba la pulsación larga (`onLongPressPageNorm`), aplicaba zoom por doble toque, cerraba la edición o movía toda la hoja con 1 dedo al arrastrar una gota.
   - **Solución aplicada:** se añadió `isInlineEditingKey` como clave real en ambos `.pointerInput(...)` junto con `rememberUpdatedState` para todos los estados/callbacks dinámicos. Mientras el usuario edita un texto (`isInlineEditingKey == true`), el lienzo desactiva `onDoubleTap`, `onLongPress` y todo paneo de 1 dedo (conservando el pellizco/paneo con 2 dedos y el cierre limpio solo al tocar fuera del margen protector ampliado `56 px / 96 px`), cediendo 100 % el control táctil a `BasicTextField` para desplegar las 2 gotas azules y el menú flotante nativo de Android (*Copiar / Cortar / Pegar / Seleccionar todo*).
2. **Mejora de Lectura en Voz Alta a Modo Audiolibro 100 % Offline (`PdfReadAloudAudioFocus.kt` + `PdfReadAloudController.kt` + `PdfViewerTtsVoiceControls.kt` + `PdfViewerReflowAndTtsSheet.kt` + `PdfViewerGesturesAndDialogs.kt` + `PdfViewerDialog.kt`):**
   - **Auto-selección y selector de voces locales HD:** `rankOfflineTtsVoices` filtra voces que requieren internet, prioriza español/inglés según la app y las ordena por calidad (`QUALITY_VERY_HIGH` / `QUALITY_HIGH`), eligiendo automáticamente la mejor voz offline instalada y permitiendo cambiarla desde el panel desplegable.
   - **Control de tono, navegación por frase y seguimiento en vivo:** añadidos ajuste de tono (*Grave `0.85`* / *Natural `1.0`* / *Clara `1.15`*), botones de **frase anterior / frase siguiente**, y resaltado palabra por palabra en tiempo real mediante `UtteranceProgressListener.onRangeStart` (`buildHighlightedTtsSentence`).
   - **Foco de audio real y pausa al desconectar audífonos (`PdfReadAloudAudioGuard`):** integra `AudioManager` (`AudioFocusRequest` API 26+) y un `BroadcastReceiver` para `ACTION_AUDIO_BECOMING_NOISY` registrado con `RECEIVER_NOT_EXPORTED` y liberado determinísticamente al pausar, detener o cerrar el visor; pausa la voz automáticamente si entra una llamada, suena un audio de WhatsApp o se desconectan los audífonos/Bluetooth (sin pedir permisos nuevos en `AndroidManifest.xml`).
   - **Accesibilidad verificada:** reorganizada la barra en 2 filas equilibradas (`ViewerReadAloudBar` + `ViewerTtsSpeedAndTuneRow` + `ViewerTtsVoiceAndPitchPanel`) dando amplio espacio a la frase activa en pantallas de `360 dp` y garantizando objetivos táctiles reales `≥ 48 dp` en todos los botones y chips.
3. **Suite automática de regresión (`NextScanInlineSelectionAndVoiceProTest.kt`):**
   - 3 pruebas nuevas (Compose UI Test v2 + Robolectric) validando la transición real `editingLayerId: null -> textLayer.id` con pulsación larga, doble toque y arrastre sobre el texto sin robo de gestos, el ranking de voces offline + tono + navegación de frases + resaltado seguro, y los controles + objetivos táctiles `≥ 48 dp` de `ViewerReadAloudBar`.

### Archivos afectados
- **Nuevos:** `app/src/main/kotlin/com/nextscan/app/data/pdf/PdfReadAloudAudioFocus.kt`, `app/src/main/kotlin/com/nextscan/app/ui/components/PdfViewerTtsVoiceControls.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanInlineSelectionAndVoiceProTest.kt`.
- **Modificados:** `app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioCanvasGestures.kt`, `app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioCanvas.kt`, `app/src/main/kotlin/com/nextscan/app/data/pdf/PdfReadAloudController.kt`, `app/src/main/kotlin/com/nextscan/app/ui/components/PdfViewerReflowAndTtsSheet.kt`, `app/src/main/kotlin/com/nextscan/app/ui/components/PdfViewerGesturesAndDialogs.kt`, `app/src/main/kotlin/com/nextscan/app/ui/screens/PdfViewerDialog.kt`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Cero permisos nuevos:** `AudioFocusRequest`, `ACTION_AUDIO_BECOMING_NOISY` y `TextToSpeech.voices` funcionan 100 % offline con las APIs estándar de Android (API 26–37) sin tocar `AndroidManifest.xml`.
- **Retrocompatibilidad total y límite `≤ 400` líneas:** todos los nuevos parámetros (`isInlineEditingKey`, `proActions`, `ttsProActions`) tienen valores por defecto y los controles de voz/velocidad se modularizaron en `PdfViewerTtsVoiceControls.kt` y `PdfReadAloudAudioFocus.kt` para mantener cada archivo cómodamente por debajo de `400` líneas.

### Estado actual del sistema
- **Versión:** `2.6.6` (`versionCode = 49`).
- `./gradlew verifyAll --console=plain`: ✅ **`BUILD SUCCESSFUL`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:app:testDebugUnitTest` **`334/334` pruebas aprobadas**, `:app:lintDebug` **`0` errores**).
- `compile_applet`: ✅ **`Build succeeded - the applet is compiled`**.
- Sin repositorio `.git` en el espacio de trabajo actual (no se ejecutaron commits).


---

## Cierre Release oficial — NextScan `v2.6.7` (`versionCode = 50`, 2027-01-01)

### Qué se incorporó, limpió y publicó
- Incorporado el commit `595187d` de `origin/main` (corrección de las 2 gotas azules nativas en `DirectStudioCanvasGestures`/`DirectStudioCanvas`, lectura en voz alta modo audiolibro offline con `PdfReadAloudAudioFocus` y `PdfViewerTtsVoiceControls`, y suite `NextScanInlineSelectionAndVoiceProTest`).
- Eliminada captura sin uso `public/assets/aistudio/Screenshot_20270101-121525_Brave_93c9ec0d.png` (~182 KB) y directorios vacíos.
- Versión subida a **`2.6.7` (`VERSION_CODE = 50`)** en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` y `README.md` (notas en lenguaje sencillo y claro).
- Validación y compilación ejecutadas con `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`.

---

## Preparación y Validación Release — NextScan `v2.7.0` (`versionCode = 51`, 2027-01-02)

### Qué cambió y por qué
1. **Sincronización con `origin/main` y limpieza:**
   - Ejecutado `git pull --ff-only origin main` (`efd3b4f` → `a65c288`), incorporando `PdfDocumentCoreEngine.kt`, `ComposerCanvaTextEditorOverlay.kt`, `ComposerFragmentQuickBar.kt`, `ExtractedTextSplitResult.kt`, `ComposerMagneticGuidesOverlay.kt` y las 3 suites nuevas (`NextScanUnifiedPdfCoreTest`, `NextScanCanvaTextEditorTest`, `NextScanFragmentScaleAndMagneticProTest`).
   - Eliminada la captura sobrante `public/assets/aistudio/Screenshot_20270101-125115_NextScan_ff206738.png` y las carpetas vacías `public/assets/aistudio`, `public/assets` y `public`.
2. **Estudio de hojas (`DirectPageStudioDialog`) en superficie real de la `Activity`:**
   - Eliminada la ventana secundaria `androidx.compose.ui.window.Dialog` para no romper `imePadding()`, las 2 gotas azules nativas ni `TextToolbar`. Montado directamente como `Surface` a pantalla completa (`superficie_estudio_hoja`) con `BackHandler` en cascada (edición de texto → multiselección → barra de posición → cerrar estudio).
   - En `PdfEditorScreen.kt` se desactivan sus `BackHandler` y se desmonta la cuadrícula inferior mientras el estudio está abierto para evitar colisiones semánticas y ahorrar memoria.
   - Añadido `btn_cerrar_estudio_compositor` en `PageComposerHeaderBar.kt` y actualizado `NextScanDirectStudioAndFontsV111Test.kt` para cerrar la superficie real antes de probar el menú del visor subyacente.
3. **Tarjeta translúcida compacta y selector rápido de color por fragmento:**
   - `ComposerCanvaTextEditorOverlay.kt`: reemplazado `.fillMaxHeight()` opaco por `BoxWithConstraints` con velo sutil (`alpha = 0.18f`), tarjeta flotante translúcida (`surfaceContainerHigh`, `alpha = 0.88f`) acotada al `76 %` de la altura disponible (área de texto `heightIn(min = 84.dp, max = fieldMaxHeight)` sin `weight(1f)`) para mantener visible la hoja PDF detrás con teclado abierto.
   - `ComposerFragmentQuickBar.kt`: añadido botón `btn_quick_frag_color` y paleta desplegable `fila_colores_fragmento_canva` con 6 tintas estándar (más tinta base si difiere) y objetivos táctiles `≥ 48×48 dp` aplicando el color solo al fragmento seleccionado (`richSpans`).
4. **Experiencia visual despejada y dock contextual estilo Canva:**
   - `ComposerLayerNode.kt`: eliminados bordes permanentes en capas no seleccionadas con contenido (solo se conserva contorno suave en cuadros de texto vacíos).
   - `ComposerRangeSelectionOverlay.kt`, `ComposerDetectedObjectsAndInsertDialog.kt` y `DirectStudioCanvas.kt`: guías OCR y sellos/imágenes detectados atenuados en reposo y ocultados visualmente cuando hay una capa seleccionada.
   - `DirectStudioStateHolder.kt`: `showDiagnosisBanner = false` al cambiar de página y auto-ocultamiento reducido a `2 600 ms` en `DirectPageStudioDialog.kt`.
   - `PageComposerUnifiedDock.kt`, `DirectStudioBottomAreaHost.kt` y `DirectStudioPageActions.kt`: barra limpia sin resaltados espurios en reposo y grupo contextual `grupo_contextual_seleccion_dock` al seleccionar una capa (`Editar/Estilo/Posición/Ajustar/Cambiar/Duplicar/Borrar/Listo`, `≥ 48 dp`), con helper `replaceSelectedStudioLayer`.

### Archivos afectados
- **Modificados (producción Kotlin):** `DirectPageStudioDialog.kt` (`396` líneas), `PdfEditorScreen.kt` (`378`), `PageComposerHeaderBar.kt` (`351`), `ComposerCanvaTextEditorOverlay.kt` (`386`), `ComposerFragmentQuickBar.kt` (`317`), `ComposerLayerNode.kt` (`290`), `ComposerRangeSelectionOverlay.kt` (`298`), `ComposerDetectedObjectsAndInsertDialog.kt` (`328`), `DirectStudioCanvas.kt` (`397`), `DirectStudioStateHolder.kt` (`397`), `DirectStudioBottomAreaHost.kt` (`399`), `DirectStudioPageActions.kt` (`380`), `PageComposerUnifiedDock.kt` (`258`).
- **Pruebas:** `NextScanStudioSurfaceAndCanvaUxV270Test.kt` (nuevo, 3 pruebas), `NextScanDirectStudioAndFontsV111Test.kt` (actualizado).
- **Versionado y documentación:** `version.properties` (`2.7.0` / `VERSION_CODE = 51`), `rust/nextscan-core/Cargo.toml` (`2.7.0`), `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idénticos byte a byte en lenguaje cotidiano sin jerga técnica), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.
- **Eliminado:** `public/assets/aistudio/Screenshot_20270101-125115_NextScan_ff206738.png` y carpetas vacías.

### Decisiones técnicas tomadas
- Todos los archivos modificados cumplen estrictamente `≤ 400` líneas, `0` puntos y coma (`;`), objetivos táctiles `≥ 48 dp` y textos 100 % bilingües ES/EN.
- Publicación en GitHub Releases (`v2.7.0`) autorizada por el usuario y validada en vivo en `SM-G610F` (`3300aebadc113449`).

### Estado actual del sistema
- **Versión publicada:** `2.7.0` (`versionCode = 51`) — GitHub Release oficial: `https://github.com/sthanfv/NextScan/releases/tag/v2.7.0`.
- `.\gradlew.bat verifyAll :app:assembleRelease --console=plain`: ✅ **`BUILD SUCCESSFUL in 14m 53s`** (`:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:app:testDebugUnitTest` **`67` suites / `348/348` pruebas aprobadas**, `0` fallos, `0` omitidas, `:app:lintDebug` y `:app:lintVitalRelease` en verde).
- **APK Release firmado:** `app/build/outputs/apk/release/app-release.apk` (`23 348 899` bytes), firmante `CN=sthanfv, OU=Unknown, O=Android, C=ES`, `SHA-256: 89CEE7106DDF44EC2B5F08C7A4551FE6BD50E5EC67035B76655BAF51092EE448`.
- **Verificación ADB en vivo (`SM-G610F`, `3300aebadc113449`):** instalación `Success` (`versionCode=51`, `versionName=2.7.0`), app abierta (`PID 16764`), navegación real `Crear` → `Nuevo PDF en blanco` → `Crear y diseñar`, confirmados en jerarquía UI `superficie_estudio_hoja` (`[0,40][720,1280]`), `cabecera_cristal_compositor`, `btn_cerrar_estudio_compositor`, `dock_unificado_compositor` y `btn_composer_add_text`; tras pulsar `btn_composer_add_text` y enviar doble Atrás, `superficie_estudio_hoja` siguió activa sin `editor_texto_canva` y `PID 16764` permaneció vivo (`0` crashes/ANRs detectados; nota: `logcat` en esta ROM devolvió `logcat read failure`).

---

## Cierre Release oficial — NextScan `v2.7.1` (`versionCode = 52`, 2027-01-02)

### Qué cambió y por qué
1. **Barra flotante siempre visible y de alto contraste (`≥ 11:1`) — corrección de causa raíz de ciclo Haze:**
   - **Causa raíz:** `DirectPageInteractiveCanvas` aplicaba `.hazeSource(studioHazeState)` en el contenedor padre mientras `ComposerFloatingActionPill` se dibujaba dentro usando `.hazeEffect(studioHazeState)`. Haze 1.7.3 suprimía el fondo para evitar un ciclo de `RenderNode`, dejando iconos blancos casi invisibles sobre papel blanco (solo resaltaba la papelera roja).
   - **Solución:** `DirectStudioCanvas.kt` aísla `.hazeSource(pageHazeState)` solo sobre la hoja, parches de borrado, superposiciones detectadas, guías magnéticas y `ComposerLayerNode`; `ComposerSelectionOverlay` queda fuera de `.hazeSource`. `ComposerFloatingActionPill.kt` y `ComposerRangeActionBar.kt` adoptan superficie obsidiana firme (`0xEE0F172A` / `0xFFF8FAFC` / borde `0x4D94A3B8`) y botón primario `btn_pill_editar` («Editar»).
2. **Extracción exacta de párrafos en PDFs legales (`/Type0` CID + `Tr`/`3 Tr` + `TJ`):**
   - **Causa raíz:** en `pdf_layout.rs`, las fuentes `/Type0` CID escribían anchos CID en `byte_widths` ASCII, emitían `RichSpan` sueltos por cada ajuste `TJ` y mezclaban spans invisibles OCR (`3 Tr`) con texto visible antes de ordenar por `x`, produciendo palabras entrelazadas (ej. `"cumaledidqa ucaierutelar"`).
   - **Solución:** creado `rust/nextscan-core/src/pdf_cid_layout.rs` (aislado `≤ 400` líneas), actualizados `pdf_font_meta.rs` y `pdf_layout.rs` (separación de capas `Tr`/`3 Tr`, coalescencia `TJ`, deduplicación por solapamiento exacto y prueba `pdf_layout_type0_cid_tj_kerning_y_capa_3tr_no_entrelaza_palabras_juridicas`). Recompilados ambos `.so` con NDK `27.2.12479018`.
3. **Optimización de apertura en estudio y aviso óptico en vivo en el escáner:**
   - `PageLayoutAnalyzer.kt` + `DirectPageStudioDialog.kt`: lectura única de bytes mediante `inspectDigitalPageOnce` en paralelo al render de la hoja y respaldo HOCR perezoso.
   - `QuadStabilityTracker.kt` + `LiveQuadOverlay.kt` + `ScannerScreen.kt`: detección en vivo `LiveOpticalHint` (`CLEAR`, `LOW_LIGHT`, `GLARE_HOTSPOT`) con píldora superior `aviso_optico_vivo`.
4. **Identidad 100 % propia sin menciones a marcas externas:**
   - Renombrados `ComposerFocusedTextCard.kt`, `NextScanFocusedTextEditorTest.kt` y `NextScanStudioSurfaceAndContextualUxTest.kt` (más referencias en producción, pruebas, `README.md`, `CHANGELOG.md`, `ARCHITECTURE.md` y notas del release `v2.7.0` en GitHub).
   - Añadida la guardia automática `codigoYDocumentacionMantienenIdentidadPropiaSinMarcasExternas` en `ArchitectureStandardsTest.kt` con límite de palabra `(?i)\bcanva(?![s])` sobre `app/src/main`, `README.md`, `CHANGELOG.md` y `ARCHITECTURE.md`.
5. **Ajustes de cierre y pruebas:**
   - Corregida la aserción de `btn_pill_editar` en `NextScanStudioSurfaceAndContextualUxTest.kt:127` (`hasText("Editar")`, porque `Button` fusiona su descendiente con `MergeDescendants = true`).
   - Refinada la expresión regular de `ArchitectureStandardsTest.kt` con `\b` tras detectar falso positivo en `NextScanVaultV110Test` (`ARCHITECTURE.md:124`).

### Archivos afectados principales
- **Rust:** `rust/nextscan-core/Cargo.toml` (`2.7.1`), `Cargo.lock`, `src/lib.rs`, `src/pdf_cid_layout.rs` (nuevo), `src/pdf_font_meta.rs`, `src/pdf_layout.rs`, `tests/engine_real_tests.rs`, `app/src/main/jniLibs/arm64-v8a/libnextscan_core.so` (`2 177 760` B), `app/src/main/jniLibs/armeabi-v7a/libnextscan_core.so` (`1 392 740` B).
- **Android / Kotlin (producción):** `DirectPageStudioDialog.kt`, `DirectStudioCanvas.kt`, `DirectStudioActionBuilders.kt`, `ComposerFloatingActionPill.kt`, `ComposerSelectionOverlay.kt`, `ComposerRangeActionBar.kt`, `ComposerFocusedTextCard.kt` (renombrado), `ComposerFragmentQuickBar.kt`, `ComposerLayerNode.kt`, `ComposerMagneticGuides.kt`, `ComposerMagneticGuidesOverlay.kt`, `PageComposerUnifiedDock.kt`, `PageLayoutAnalyzer.kt`, `QuadStabilityTracker.kt`, `LiveQuadOverlay.kt`, `ScannerScreen.kt`, `OoxmlPackageWriters.kt`, `PdfUniversalConverter.kt`.
- **Pruebas:** `ArchitectureStandardsTest.kt`, `NextScanFocusedTextEditorTest.kt` (renombrado), `NextScanStudioSurfaceAndContextualUxTest.kt` (renombrado), `NextScanFragmentScaleAndMagneticProTest.kt`, `NextScanInlineEditorV260Test.kt`, `NextScanInlineSelectionAndVoiceProTest.kt`, `NextScanUxPolishV116Test.kt`.
- **Versionado y documentación:** `version.properties` (`2.7.1` / `VERSION_CODE = 52`), `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idénticos byte a byte, `SHA-256: D6B86A9DEA80B1D78DDEF32FC7D4E42C7AEF7DE2E2F78B954630639DA90BCF5D`), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Superficie obsidiana sobre Haze en barras flotantes:** priorizada legibilidad `≥ 11:1` sobre papel blanco y eliminación de ciclos `RenderNode` de `hazeSource`/`hazeEffect`.
- **Cero menciones a marcas externas en código/docs/notas:** garantizado por prueba automática en `ArchitectureStandardsTest.kt`.
- **Límites estrictos mantenidos:** todos los `.kt` y `.rs` en `≤ 400` líneas, `0` `;` en Kotlin, `0` `.unwrap()`/`.expect()` en Rust `src/`, objetivos táctiles `≥ 48 dp` y 100 % bilingüe ES/EN.

### Estado actual del sistema
- **Versión publicada:** `2.7.1` (`versionCode = 52`) — GitHub Release oficial: `https://github.com/sthanfv/NextScan/releases/tag/v2.7.1`.
- **Rust nativo:** `cargo test` **`19 / 19` aprobadas**, `cargo clippy --all-targets -- -D warnings` **`0` warnings / `0` errores**.
- **Android / Gradle:**
  - `.\gradlew.bat verifyAll :app:assembleRelease` (`task-413`) + `verifyAll` (`task-450`) + `:app:detekt :app:testDebugUnitTest --tests "com.nextscan.app.ArchitectureStandardsTest"` (`task-494`): ✅ `:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:app:lintDebug` y `:app:lintVitalRelease` limpios, **`350 / 350` pruebas unitarias/Compose aprobadas** (`NextScanStudioSurfaceAndContextualUxTest` `4/4`, `ArchitectureStandardsTest` `10/10`).
- **APK Release firmado (`CN=sthanfv`):** `app/build/outputs/apk/release/app-release.apk` (`23 365 627` bytes), `SHA-256: 932D778D496419C298E4B08C5113B8F1F6B77485DBE26B3B1B0FAD0D6F6D48B8`.
- **Verificación ADB en vivo:**
  - `SM_G610F` (`3300aebadc113449`, `armeabi-v7a`, `720×1280`): instalación `Success` (`versionCode=52`, `versionName=2.7.1`), flujo `Crear` → `Nuevo PDF en blanco (diseño libre)` → `Crear y diseñar` → `btn_composer_add_text` → doble Atrás; confirmados en jerarquía UI y captura visual real `superficie_estudio_hoja`, `capsula_flotante_capa` (barra obsidiana nítida), `btn_pill_editar` (`"Editar"`) y `PID 21767` vivo sin cierres.
  - `M2012K11AG` (`4e948b6b`, `arm64-v8a`, `1080×2400`): instalación `Success` (`versionCode=52`, `versionName=2.7.1`) y `MainActivity` viva (`PID 21150`; teléfono con pantalla de bloqueo activa `mDreamingLockscreen=true`).
- **Notas `v2.7.0` saneadas:** actualizada la descripción en GitHub Releases (`Diseño más limpio y despejado`) preservando su `SHA-256`.
- **Observación menor para `v2.7.2`:** en `SM_G610F` (`720×1280`), el botón `?` en el extremo derecho de la fila secundaria con scroll horizontal de `PageComposerHeaderBar` queda ligeramente pegado/recortado al borde derecho.

---

## Cierre Release oficial — NextScan `v2.7.2` (`versionCode = 53`, 2027-01-02)

### Qué cambió y por qué
1. **Negrita, cursiva y mayúsculas/minúsculas (`Aa`) reales por palabra o frase:**
   - **Causa raíz:** `PdfFontCatalogManager.loadComposeFontFamily` devolvía `FontFamily(Typeface)` (`LoadedFontFamily` de un solo peso), que en Jetpack Compose ignora `FontWeight.Bold` y `FontStyle.Italic` dentro de `AnnotatedString` (`SpanStyle`). Además, `ComposerFocusedTextCard` inicializaba `fieldValue` con selección colapsada al final del texto sobrescribiendo cualquier `inlineSelection` previa al montar.
   - **Solución:** `PdfFontCatalogManager.kt` construye ahora `FontFamily(List<Font>)` real (`FontListFontFamily`) con caché `composeFamilyLru(16)` registrando `Normal` + `Bold` distintos para `Arimo`, `Tinos` y `Carlito`, y únicamente `Normal` para `Cousine`/fuentes sin Bold separado para síntesis automática real. `ComposerFocusedTextCard.kt` respeta `inlineSelection` al inicializar y fija `FontSynthesis.All`. `ComposerInlineSpanActions.kt` añade `cycleCase` (`MAYÚSCULAS → minúsculas → Tipo Título → MAYÚSCULAS`) con `Locale("es-ES")`, expuesto como botón `btn_quick_frag_case` (`Aa`, `≥ 48 dp`) en `ComposerFragmentQuickBar.kt` y reutilizado en `ComposerInlineFormatBar.kt`. `DirectPageStudioDialog.kt` cambia `forceBold = true` a `forceBold = null` para alternar negrita en `RangeSelectionActionBar`, y `DirectStudioRangeActions.kt` ensancha `+14 %` una palabra parcial de un solo renglón en negrita para no partirla en 2 líneas.
2. **Arrastre translúcido y separación real de parche de origen:**
   - `DirectStudioFontActions.kt`: añadida `hasMovedFromOriginBounds(tb)` (`> 0.012f`); en `expandOriginEraseLayers`, el párrafo reubicado mantiene `erasePatch` opaco en `originBounds` pero exporta el cuadro movido con `coverBackground = false` para no tapar otros textos con blanco.
   - `ComposerLayerNode.kt` y `DirectStudioCanvas.kt`: añadido `isDraggingLayer = isSelected && isInteracting`; durante el arrastre aplica `alpha = 0.82f` y desactiva el fondo opaco (`showOpaqueCover = layer.coverBackground && !isDraggingLayer && !hasMovedFromOriginBounds(layer)`).
3. **Posicionamiento inteligente libre de colisiones (Barra flotante + Sujetador + Rotación + Orillas):**
   - Creado `ComposerSmartPlacement.kt` (`220` líneas, `0` `;`) con `OffsetHandlePlacement`, `computeRotationHandleBounds`, `computeOffsetHandlePlacement` y `computeSmartFloatingPillPlacement`.
   - Conectado en `PrecisionPlacementHandle.kt`, `ComposerSelectionOverlay.kt` (umbral ampliado `< 160 dp` / `< 68 dp`, calcula primero `rotationRect`, luego `offsetPlacement` evitándola y pasa ambos como `forbiddenRects`) y `ComposerFloatingActionPill.kt`. La papelera permanece integrada solo en la barra flotante.
4. **Cabecera `360 dp` pulida y prioridad «Abrir con» para PDFs externos:**
   - `PageComposerHeaderBar.kt`: `padding(start = 8.dp, end = 12.dp, bottom = 4.dp)` en la fila secundaria compacta y `.sizeIn(minWidth = 48.dp, minHeight = 48.dp)` explícito en `btn_composer_guia`.
   - `AndroidManifest.xml`: `intent-filter` con prioridad `999` (`content` + respaldo para `application/pdf` y `application/x-pdf`) y `950` (`application/octet-stream` con `pathPattern` `.*\.pdf` / `.*\.PDF`).
   - `IncomingIntentParser.kt`: admite `application/octet-stream` solo cuando la URI termina en `.pdf` (rechazando `text/html` y `.bin` sin mutar `intent.action`).

### Archivos afectados principales
- **Producción Kotlin:** `PdfFontCatalogManager.kt`, `ComposerInlineSpanActions.kt`, `ComposerFragmentQuickBar.kt`, `ComposerFocusedTextCard.kt`, `ComposerInlineFormatBar.kt`, `DirectPageStudioDialog.kt`, `DirectStudioRangeActions.kt`, `DirectStudioFontActions.kt`, `ComposerLayerNode.kt`, `DirectStudioCanvas.kt`, `ComposerSmartPlacement.kt` (nuevo), `PrecisionPlacementHandle.kt`, `ComposerSelectionOverlay.kt`, `ComposerFloatingActionPill.kt`, `PageComposerHeaderBar.kt`, `IncomingIntentParser.kt`.
- **Manifiesto y versionado:** `app/src/main/AndroidManifest.xml`, `version.properties` (`2.7.2` / `VERSION_CODE = 53`), `rust/nextscan-core/Cargo.toml` (`2.7.2`).
- **Pruebas:** `NextScanSmartControlsAndBoldV272Test.kt` (nuevo, 3 pruebas).
- **Documentación:** `CHANGELOG.md`, `app/src/main/assets/CHANGELOG.md` (idénticos byte a byte, `SHA-256: 66A0466E39714F3B31E7E121D7D4A2F38B57ACA89865D5C15B080F549F5CAA19`), `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Ahorro estricto de tokens:** sin loops de `uiautomator dump` ni capturas ADB en esta ronda; el usuario verificará visualmente actualizando directo desde el actualizador integrado de NextScan.
- **Cero regresiones arquitectónicas:** todos los archivos modificados/nuevos cumplen `≤ 400` líneas, `0` `;` en Kotlin, `≥ 48 dp` táctil, 100 % bilingüe ES/EN y cero menciones a marcas externas.

### Estado actual del sistema
- **Versión publicada:** `2.7.2` (`versionCode = 53`) — GitHub Release oficial: `https://github.com/sthanfv/NextScan/releases/tag/v2.7.2`.
- **Validación Gradle:** `verifyAll :app:assembleRelease` (`task-658`) + `:app:testDebugUnitTest --tests "com.nextscan.app.NextScanSmartControlsAndBoldV272Test" :app:lintDebug :app:assembleRelease` (`task-671`): ✅ `:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:app:lintDebug` y `:app:lintVitalRelease` limpios, **`353 / 353` pruebas aprobadas** (`NextScanSmartControlsAndBoldV272Test` `3/3`).
- **APK Release firmado (`CN=sthanfv`):** `app/build/outputs/apk/release/app-release.apk` (`23 382 651` bytes), `SHA-256: DE83AB3624D573EE1EAB44ABFC9EBAF895D0A673772CF624871DDB23B2E5472C`.

---

## Remediación Forense F-1 — Paridad Vectorial Pura en Rotación y Escala Parcial (`v2.7.2` en desarrollo, 2027-01-02)

### Qué cambió y por qué
- **Problema raíz (Hallazgo F-1):** Al aplicar escala parcial por palabra (`fontScale` / `A+`/`A-`) o rotar una imagen, firma o sello (`rotationDeg != 0°`), `ResilientScanEngine` abandonaba Rust y desviaba el guardado a `LocalPdfFallbackOperations.composePageLayers`, el cual renderizaba la página completa a mapa de bits JPEG con `PdfRenderer`, destruyendo silenciosamente el texto vectorial seleccionable, aumentando el peso del PDF y degradando nitidez.
- **Motor nativo Rust (`rust/nextscan-core/src/`):**
  - `pdf_rich_spans.rs` + nuevo `pdf_rich_spans_layout.rs`: soporte completo de `font_scale` (`"sc"`, acotado a `0.65..=2.20`) en `RichTextSpan`, medición real por tramo escalado, emisión `Tf` independiente por tramo e interlineado dinámico `current_top_y` por `line_max_scale`.
  - `pdf_page_geom.rs`: añadidas `normalize_overlay_rotation_deg` y `centered_rotation_cm_op`.
  - `pdf_direct_edit.rs`, `pdf_stamp.rs`, `pdf_shapes.rs`: añadido `rotation_deg: f32` con matriz centrada `cm` en imágenes, firmas (rotando firma + `date_label` solidariamente) y sellos rápidos (`rotation_deg` prevalece sobre `tilted` cuando `abs > 0.1`).
  - Nuevo `jni_vector_ext.rs` + `lib.rs`: exportados `nativeGetVectorCapabilities` (máscara `0x0F`), `nativeStampImageRotatedOnPdf`, `nativeStampSignatureRotatedOnPdf` y `nativeStampQuickStampRotatedOnPdf`, conservando los símbolos JNI previos intactos para retrocompatibilidad binaria.
  - `tests/engine_real_tests.rs`: añadida prueba de integración real `f1_vectorial_puro_font_scale_y_rotacion_libre_imagen_firma_sello_conserva_texto`.
- **Puente JNI, modelos, R8 y enrutado resiliente (`app/`):**
  - `DirectEditModels.kt`, `ScanModels.kt`, `PageComposerModels.kt`: propagado `rotationDeg: Float = 0f` en `PdfImageOverlaySpec`, `PdfSignaturePlacement` y sus conversores.
  - `NativeScanEngine.kt`, `NextScanNativeBridge.kt`, `NextScanNativeBridgeHelpers.kt`: sonda lazy `supportsNativeSpanScaleAndRotation` contra `nativeGetVectorCapabilities()` (capturando `UnsatisfiedLinkError → 0`), normalización segura `normalizeOverlayRotationDeg`/`hasEffectiveRotation` (descartando `±360°`, `NaN` y `±Infinity` con paridad exacta respecto a Rust) y despacho rotado automático.
  - `ResilientScanEngine.kt`: eliminada la derivación forzada al respaldo cuando el motor nativo reporta soporte F-1 y saneadas las condiciones de desvío mediante `hasEffectiveRotation` y `TextSpanStyleEngine.sanitizeFontScale`, evitando falsos desvíos a `fallbackAndroid` ante `fontScale` neutro/`NaN` o rotaciones equivalentes a `0°`.
  - `app/proguard-rules.pro`: protegidos explícitamente con `includedescriptorclasses` `native <methods>;` (38 métodos JNI en `NextScanNativeBridge`) y las 6 firmas explícitas de sonda, texto alineado/escalado y rotación (`nativeGetVectorCapabilities`, `nativeApplyRichTextBoxAlignedOnPdf`, `nativeApplyRichTextBoxSpannedOnPdf`, `nativeStampImageRotatedOnPdf`, `nativeStampSignatureRotatedOnPdf`, `nativeStampQuickStampRotatedOnPdf`).
  - `domain/model/RichTextSpanLayoutEngine.kt`: saneamiento y redondeo a 2 decimales de `fontScale` (`"sc"`) en `encodeCompactJson` mediante `TextSpanStyleEngine.sanitizeFontScale`, evitando ruido `Float -> Double` y excepciones `JSONException` ante `NaN`/`Infinity`.
- **Paridad vectorial pura en el respaldo Kotlin (`app/src/main/kotlin/com/nextscan/app/data/pdf/`):**
  - Nuevo `LocalPdfLayerOpsEmitter.kt` + refactor de `LocalPdfVectorWriter.kt` y `LocalPdfShapeOps.kt`: emisor vectorial único con rotación solidaria de firma + fecha alrededor de `(cx, cy)` y nombres de recursos parametrizables.
  - Nuevo `LocalPdfStructuralOverlayComposer.kt` + integración en `LocalPdfFallbackOperations.kt`: inyección estructural no destructiva de flujo de superposición `q <visual_cm> ... Q` sobre `/Contents` (aislando los flujos previos con `q`/`Q`) y `/Resources` clonado (sin mutar recursos compartidos de otras páginas), respetando `/CropBox`, `/MediaBox` y `/Rotate` (`0°/90°/180°/270°`) sin rasterizar jamás a JPEG. Propagado también `rotationDeg` en `stampImage` y `stampSignature`.

### Archivos afectados
- **Rust:** `lib.rs`, `pdf_page_geom.rs`, `pdf_rich_spans.rs`, `pdf_rich_spans_layout.rs` (nuevo), `pdf_direct_edit.rs`, `pdf_stamp.rs`, `pdf_shapes.rs`, `jni_bridge.rs`, `jni_direct_edit.rs`, `jni_vector_ext.rs` (nuevo), `tests/engine_real_tests.rs`.
- **Kotlin producción y R8:** `app/proguard-rules.pro`, `domain/model/DirectEditModels.kt`, `domain/model/ScanModels.kt`, `domain/model/PageComposerModels.kt`, `domain/model/RichTextSpanLayoutEngine.kt`, `data/nativebridge/NativeScanEngine.kt`, `data/nativebridge/NextScanNativeBridge.kt`, `data/nativebridge/NextScanNativeBridgeHelpers.kt`, `data/nativebridge/ResilientScanEngine.kt`, `data/pdf/LocalPdfShapeOps.kt`, `data/pdf/LocalPdfLayerOpsEmitter.kt` (nuevo), `data/pdf/LocalPdfVectorWriter.kt`, `data/pdf/LocalPdfStructuralOverlayComposer.kt` (nuevo), `data/pdf/LocalPdfFallbackOperations.kt`.
- **Pruebas y documentación:** `app/src/test/kotlin/com/nextscan/app/NextScanVectorF1ParityTest.kt` (nuevo, 5 pruebas), `app/src/test/kotlin/com/nextscan/app/NextScanNativeSerializationAndProguardF1Test.kt` (nuevo, 4 pruebas), `app/src/test/kotlin/com/nextscan/app/NextScanJniContractAndRotationF1Test.kt` (nuevo, 4 pruebas), `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Versionado congelado en `v2.7.2` (`versionCode = 53`):** mantenido sin incrementar durante desarrollo según instrucción expresa del usuario.
- **Preferencia futura F-4 registrada (fuera de alcance en esta entrega):** estrategia híbrida WinAnsi para texto estándar y `/Type0` + `Identity-H` + `/ToUnicode` solo cuando existan símbolos Unicode fuera de WinAnsi.
- **Compatibilidad binaria gradual y verificación por reflexión 1:1:** la sonda `nativeGetVectorCapabilities()` (`0x0F`) permite que la app funcione sin fallas incluso antes de recompilar `libnextscan_core.so`; `NextScanNativeSerializationAndProguardF1Test` y `NextScanJniContractAndRotationF1Test` auditan por reflexión los 38 métodos `native` contra `rust/nextscan-core/src/jni_*.rs` y validan las 6 firmas explícitas con `includedescriptorclasses` en `app/proguard-rules.pro`.

### Estado actual del sistema
- **Versión:** `2.7.2` (`versionCode = 53`, sin cambios en `version.properties`, `Cargo.toml` ni `CHANGELOG.md`).
- **Validación ejecutada en contenedor cloud:**
  - `./gradlew :app:detekt :app:testDebugUnitTest`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` **`0` incidencias**, **`366 / 366` pruebas JVM/Robolectric aprobadas**, incluidas `NextScanVectorF1ParityTest` `5/5`, `NextScanNativeSerializationAndProguardF1Test` `4/4`, `NextScanJniContractAndRotationF1Test` `4/4` y `ArchitectureStandardsTest`).
  - `compile_applet`: ✅ Compilación Android exitosa.
- **Pendiente en equipo local con Rust/NDK:** ejecutar `.\scripts\build_rust_android.ps1` para recompilar `libnextscan_core.so` (`arm64-v8a` y `armeabi-v7a`) junto con `cargo clippy --all-targets -- -D warnings`, `cargo test` y `.\gradlew.bat verifyAll :app:assembleRelease`.

---

## Remediación Forense F-2 — Tipografía TrueType Dual Real (Regular + Bold + Cursiva) en Tramos Enriquecidos (`v2.7.2` en desarrollo, 2027-01-02)

### Qué cambió y por qué
- **Problema raíz (Hallazgo F-2):** Cuando un cuadro de texto con tramos parciales (`richSpans`) utilizaba una fuente TrueType propia o descargada (por ejemplo Arimo, Tinos, Carlito, Poppins o Montserrat) y el usuario aplicaba negrita o cursiva a una palabra suelta, `DirectStudioFontActions` solo cargaba un único `ByteArray` (`customTtfBytes`) y `pdf_rich_spans.rs` degradaba los tramos con peso/estilo distinto a fuentes Base-14 (`Helvetica-Bold` / `Helvetica-Oblique`).
- **Catálogo, modelos y preparación de fuentes (Kotlin):**
  - `PdfFontCatalogManager.kt`: añadido `hasDistinctBoldFont(descriptor)` que distingue familias con archivo Bold real separado (Arimo, Tinos, Carlito o TTF externos con `boldFilePath != regularFilePath` existente) frente a fuentes de peso único (Cousine o fuentes sin Bold aparte).
  - `DirectEditModels.kt` y `PageComposerModels.kt`: añadido `customBoldTtfBytes: ByteArray? = null` en `PdfRichTextBoxSpec` y `PageComposerLayer.TextBox`, propagado en `toRichTextBoxSpec` con igualdad por contenido (`contentEqualsNullable`) y `hashCode`.
  - `DirectStudioFontActions.kt`: añadido helper `loadDualFontBytes(...)` cableado en `enrichAndApplyLayers` y `buildAutoPaginatedBatch` para cargar Regular + Bold únicamente cuando hay `richSpans` y `hasDistinctBoldFont(descriptor)` es verdadero (enviando `customBoldTtfBytes = null` en fuentes de peso único para preservar contraste visual con Base-14 Bold).
- **Motor nativo Rust (`rust/nextscan-core/`):**
  - `pdf_rich_spans.rs`: añadida `apply_rich_text_box_with_spans_dual_font_on_pdf(..., custom_bold_ttf_bytes: Option<&[u8]>)` (con `apply_rich_text_box_with_spans_on_pdf` delegando con `None`), incrustando dos recursos TrueType separados cuando ambos archivos existen y aplicando sesgo vectorial oblicuo `0.2126` (`tan(12°)`) sobre los tramos en cursiva con fuente TrueType propia (`Regular`, `Bold`, `Italic` y `BoldItalic`), conservando la caída a Base-14 Bold en fuentes de un solo peso.
  - `jni_vector_ext.rs` y `lib.rs`: añadido Bit 4 `VECTOR_CAP_DUAL_FONT_SPANS = 1 << 4` (`0x10`, máscara completa `0x1F`), helper `read_optional_font_bytes` y nuevo símbolo JNI retrocompatible `Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeApplyRichTextBoxSpannedDualFontOnPdf`, dejando intacto `nativeApplyRichTextBoxSpannedOnPdf`.
  - `tests/engine_real_tests.rs`: actualizada aserción de máscara `0x0F -> 0x1F` y añadidas 2 pruebas reales (`f2_tramos_doble_fuente_ttf_incrusta_regular_y_bold_y_cursiva_con_sesgo` y `f2_fuente_unica_sin_bold_conserva_contraste_negrita`).
- **Puente JNI, ProGuard y pruebas Robolectric:**
  - `NativeScanEngine.kt`, `NextScanNativeBridgeHelpers.kt` y `NextScanNativeBridge.kt`: añadido `supportsNativeDualFontSpans` (bit `0x10`), `shouldUseDualFontJni`, `resolveLegacySingleFontBytes` (evita regresión en `.so` antiguos cuando el párrafo base es Bold) y el 39.º método `nativeApplyRichTextBoxSpannedDualFontOnPdf` con respaldo controlado ante `UnsatisfiedLinkError`.
  - `app/proguard-rules.pro`: protegida explícitamente la firma completa de `nativeApplyRichTextBoxSpannedDualFontOnPdf` bajo `-keep,includedescriptorclasses` (39 métodos JNI cubiertos).
  - `NextScanJniContractAndRotationF1Test.kt` y `NextScanDualFontSpansF2Test.kt` (5 pruebas Robolectric, `@Config(sdk = [35])`): auditoría del bloque exacto `-keep,includedescriptorclasses` de `NextScanNativeBridge` en `app/proguard-rules.pro` (verificando `native <methods>;` y las 7 firmas explícitas de rotación, sonda y doble fuente frente a los 39 métodos JNI declarados y `jni_*.rs`), más verificación end-to-end de carga simultánea SFNT Regular + Bold y serialización JSON de tramos (`b`, `i`, `c`, `sc`) hacia `primaryRust` vía `ResilientScanEngine` sin detonar `fallbackAndroid`.

### Archivos afectados
- **Rust:** `rust/nextscan-core/src/pdf_rich_spans.rs`, `rust/nextscan-core/src/jni_vector_ext.rs`, `rust/nextscan-core/src/lib.rs`, `rust/nextscan-core/tests/engine_real_tests.rs`.
- **Kotlin producción y R8:** `app/proguard-rules.pro`, `app/src/main/kotlin/com/nextscan/app/data/fonts/PdfFontCatalogManager.kt`, `app/src/main/kotlin/com/nextscan/app/domain/model/DirectEditModels.kt`, `app/src/main/kotlin/com/nextscan/app/domain/model/PageComposerModels.kt`, `app/src/main/kotlin/com/nextscan/app/ui/components/DirectStudioFontActions.kt`, `app/src/main/kotlin/com/nextscan/app/data/nativebridge/NativeScanEngine.kt`, `app/src/main/kotlin/com/nextscan/app/data/nativebridge/NextScanNativeBridgeHelpers.kt`, `app/src/main/kotlin/com/nextscan/app/data/nativebridge/NextScanNativeBridge.kt`.
- **Pruebas y documentación:** `app/src/test/kotlin/com/nextscan/app/NextScanJniContractAndRotationF1Test.kt`, `app/src/test/kotlin/com/nextscan/app/NextScanDualFontSpansF2Test.kt` (nuevo), `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Retrocompatibilidad binaria JNI garantizada:** `nativeApplyRichTextBoxSpannedOnPdf` permanece inalterado; si el `.so` aún no expone el bit `0x10` o falta el símbolo nuevo, el puente usa `resolveLegacySingleFontBytes` para caer sin excepciones al método anterior preservando el peso global del párrafo.
- **Protección de fuentes de peso único:** enviar `customBoldTtfBytes = null` cuando no existe archivo Bold distinto evita incrustar dos veces el Regular sin grosor y mantiene contraste en negrita mediante Base-14 Bold.
- **Versionado congelado en nube (`v2.7.2` / `versionCode = 53`):** no se incrementaron `version.properties`, `Cargo.toml` ni `CHANGELOG.md` en este contenedor sin NDK para evitar empaquetar `v2.7.3` con binarios `.so` desactualizados.

### Estado actual del sistema
- **Versión:** `2.7.2` (`versionCode = 53`, lista para subir a `v2.7.3` / `versionCode = 54` al recompilar `.so` localmente).
- **Validación en contenedor cloud:**
  - `./gradlew :app:detekt :app:testDebugUnitTest --console=plain`: ✅ `BUILD SUCCESSFUL` (`:app:detekt` **`0` incidencias**, **`371 / 371` pruebas JVM/Robolectric aprobadas**, incluidas `NextScanDualFontSpansF2Test` `5/5`, `NextScanJniContractAndRotationF1Test` `4/4`, `NextScanNativeSerializationAndProguardF1Test` `4/4`, `NextScanVectorF1ParityTest` `5/5` y `ArchitectureStandardsTest`).
  - `compile_applet`: ✅ Compilación Android exitosa.
- **Pendiente en equipo local con Rust/NDK para cierre `v2.7.3` (`versionCode = 54`):**
  1. Ejecutar `cargo clippy --all-targets -- -D warnings && cargo test` en `rust/nextscan-core/` (validando las 2 nuevas pruebas reales F-2 + la prueba F-1).
  2. Recompilar `libnextscan_core.so` (`arm64-v8a` y `armeabi-v7a`) con `.\scripts\build_rust_android.ps1`.
  3. Subir versión a `2.7.3` (`versionCode = 54`) en `version.properties`, `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md`, y ejecutar `.\gradlew.bat verifyAll :app:assembleRelease`.

---

## Cierre Release oficial — NextScan `v2.7.3` (`versionCode = 54`, 2027-01-02)

### Qué cambió y por qué
- **Integración verificada de F-1 (`806e997`) + F-2 (`0179d3f`) desde `origin/main`:**
  - **F-1 — Paridad 100 % vectorial en rotación y escala parcial:** `font_scale` (`"sc"`) en `pdf_rich_spans.rs`/`pdf_rich_spans_layout.rs`, matrices `cm` centradas en `pdf_direct_edit.rs`, `pdf_stamp.rs` (firma + fecha solidarias) y `pdf_shapes.rs`, sonda `nativeGetVectorCapabilities()` y compositor estructural no destructivo en Kotlin (`LocalPdfStructuralOverlayComposer.kt`) sin rasterizar jamás páginas a JPEG.
  - **F-2 — Tipografía TrueType dual real (`Regular` + `Bold` + cursiva `0.2126`):** `PdfFontCatalogManager.hasDistinctBoldFont`, `customBoldTtfBytes` en `DirectEditModels.kt` / `PageComposerModels.kt`, `loadDualFontBytes` en `DirectStudioFontActions.kt`, `apply_rich_text_box_with_spans_dual_font_on_pdf` en `pdf_rich_spans.rs`, bit `0x10` (`0x1F` total) + `nativeApplyRichTextBoxSpannedDualFontOnPdf` en `jni_vector_ext.rs` y protección explícita con `includedescriptorclasses` en `app/proguard-rules.pro` (39 métodos JNI cubiertos).
- **Compilación nativa real y pruebas:**
  - Recompilados ambos binarios `libnextscan_core.so` con Android NDK `27.2.12479018` (`.\scripts\build_rust_android.ps1`), integrando F-1 + F-2 en `arm64-v8a` y `armeabi-v7a`.
  - Corregida espera asíncrona no determinista en `NextScanStudioSurfaceAndContextualUxTest.kt:131` (`waitUntil(5_000L) { dismissed == 1 }` en lugar de `waitForIdle()` tras el `flushAndWait` en `Dispatchers.IO` de `handleDismissStudioSafely`).
- **Versionado y documentación sincronizados:**
  - `version.properties` (`2.7.3` / `VERSION_CODE = 54`), `rust/nextscan-core/Cargo.toml` (`2.7.3`), `CHANGELOG.md` y `app/src/main/assets/CHANGELOG.md` (idénticos byte a byte, `SHA-256: C78AF45B37CBC5ACAEB4162AFC0B8F434A0CA012912A6C07BB110381CD9F8989`, lenguaje cotidiano sin jerga ni marcas externas), `README.md`, `ARCHITECTURE.md` y `MEMORY.md`.

### Decisiones técnicas tomadas
- **Sin loops ADB ni capturas:** verificación manual delegada al usuario actualizando directo desde el actualizador integrado de NextScan.
- **Límites inmutables preservados:** `≤ 400` líneas por `.kt`/`.rs` (`src/`), `0` `;` en Kotlin, `0` `.unwrap()`/`.expect()` en Rust `src/`, objetivos táctiles `≥ 48 dp` y cero referencias a marcas externas.

### Estado actual del sistema
- **Versión publicada:** `2.7.3` (`versionCode = 54`) — GitHub Release oficial: `https://github.com/sthanfv/NextScan/releases/tag/v2.7.3`.
- **Rust nativo:**
  - `cargo clippy --all-targets -- -D warnings`: ✅ **`0` advertencias / `0` errores**.
  - `cargo test`: ✅ **`22 / 22` pruebas reales aprobadas** (incluidas `f1_vectorial_puro_font_scale_y_rotacion_libre_imagen_firma_sello_conserva_texto`, `f2_tramos_doble_fuente_ttf_incrusta_regular_y_bold_y_cursiva_con_sesgo` y `f2_fuente_unica_sin_bold_conserva_contraste_negrita`).
  - Binarios compilados: `app/src/main/jniLibs/arm64-v8a/libnextscan_core.so` (`2 189 888` B), `app/src/main/jniLibs/armeabi-v7a/libnextscan_core.so` (`1 402 340` B).
- **Android / Gradle:** `verifyAll :app:assembleRelease` (`task-778`) + `:app:testDebugUnitTest --tests "com.nextscan.app.NextScanStudioSurfaceAndContextualUxTest" :app:lintDebug :app:assembleRelease` (`task-791`): ✅ `:detekt-rules:test`, `:app:detekt` **`0` incidencias**, `:app:lintDebug` y `:app:lintVitalRelease` limpios, **`371 / 371` pruebas aprobadas**.
- **APK Release firmado (`CN=sthanfv`):** `app/build/outputs/apk/release/app-release.apk` (`23 399 263` bytes), `SHA-256: 2ADD88FBF1F3E9EE7BF46C4776C6883768798AFA407BCB1AC6CD2C6573B6FA0B`.


