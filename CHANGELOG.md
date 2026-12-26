# Registro de Cambios y Política de Versionado — NextScan

Este proyecto sigue estrictamente **Versionado Semántico (`SemVer 2.0.0`)** y el estándar oficial de Android (`versionCode` entero estrictamente creciente + `versionName` en formato `MAYOR.MENOR.PARCHE` en `app/build.gradle.kts`).

### Reglas de Versionado
- **`MAYOR` (`X.0.0`):** cambios arquitectónicos mayores o incompatibles (por ejemplo, cambio estructural de formato o salto mayor de plataforma).
- **`MENOR` (`1.X.0`):** nuevas funciones retrocompatibles (por ejemplo, OCR offline, nuevas herramientas de edición).
- **`PARCHE` (`1.0.X`):** correcciones de fallos, mejoras de seguridad o pulido interno sin funciones nuevas. Sube de forma continua (`1.0.1`, `1.0.2`, ..., `1.0.10`, `1.0.11`, ...).
- **`versionCode`:** entero único que siempre aumenta en `+1` en cada lanzamiento publicado.

---

## [1.1.0] — Compilación `2` (Actual)

### Nuevas Funciones y Mejoras
- **Estabilidad de CameraX:** desvinculación determinista (`boundProvider.unbindAll()`) en `DisposableEffect.onDispose` y lectura de capturas fuera del hilo principal para eliminar `BufferQueue has been abandoned` al cambiar de pestaña.
- **Miniaturas reales y animaciones físicas:** nuevo `PdfThumbnailLoader` (`PdfRenderer` 220 px `RGB_565` con `LruCache(24)`), miniaturas muestreadas en el lote de escaneo, giro instantáneo en tiempo real (`rotationZ`), reordenamiento animado con `Modifier.animateItem()`, transiciones `AnimatedContent` entre pestañas y elevación animada en tarjetas seleccionadas.
- **Toque directo en todo el flujo:** toque en cualquier tarjeta de Documentos para abrir el visor HD (con arrastre cuando hay zoom y cierre determinista de descriptores), toque en cada página del Editor PDF para abrir el visor en esa página exacta con su rotación, y vista previa ampliada al tocar miniaturas del escáner.
- **Vocabulario profesional:** etiqueta visible actualizada a **«Realce Pro»** (*Elimina sombras, mejora contraste y nitidez*), junto con *Blanco y negro*, *Color*, *Grises* y *Original* (sincronizado con avisos ópticos de Rust).
- **Diseño responsivo real:** barra inferior flotante redondeada con acento sutil de cristal en móviles (`< 600 dp`) y `NavigationRail` lateral + cuadrículas adaptativas (`300 dp`) + escáner dividido cámara/controles en tablets y horizontal (`≥ 600 dp`).
- **Editor PDF y Escáner avanzados:**
  - Extracción de rangos de páginas (`splitPdfRange`).
  - Recorte táctil interactivo de 4 esquinas con lupa circular (`CropQuadOverlay`).
  - Inserción de páginas en un PDF existente desde otro PDF (SAF) o desde el lote actual del escáner.
  - Firma manuscrita local transparente + sello de fecha estampados vectorialmente en Rust (`pdf_stamp.rs`, `XObject` + `SMask`, sin rasterizar el PDF).
  - Perfiles de compresión PDF para trámites (*Alta*, *Equilibrada* y *Ligera < 2 MB*).
- **Endurecimiento de seguridad y memoria:** validación estricta de rutas en la bóveda (`DocumentVaultRepository`), conteo ligero de páginas con `PdfRenderer` para evitar picos OOM, `PickVisualMedia` sin permisos amplios, limpieza en `onTrimMemory`, escape JSON completo en JNI, `panic = "unwind"` en Rust y topes de carga al unir/transformar PDFs.

---

## [1.0.0] — Compilación `1`

### Lanzamiento Inicial
- Motor óptico nativo en Rust (`nextscan-core`) preparado para lentes sucias, rayadas o poca luz (homografía 4 esquinas, eliminación de velo/sombras, nitidez sin ruido y binarización `Sauvola`).
- Motor estructural PDF en Rust (`lopdf`): creación multipágina, Modo Cédula A4, unión de PDFs, reordenamiento, rotación, eliminación, división/extracción y limpieza de metadatos.
- Interfaz Android nativa en Jetpack Compose (Material 3 + acentos sutiles de cristal adaptables al hardware), escáner CameraX resiliente, visor PDF HD (`1×–5×`) y base de biblioteca local.
