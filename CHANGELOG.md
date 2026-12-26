# Registro de Cambios y Política de Versionado — NextScan

Este proyecto sigue estrictamente **Versionado Semántico (`SemVer 2.0.0`)** y el estándar oficial de Android (`versionCode` entero estrictamente creciente + `versionName` en formato `MAYOR.MENOR.PARCHE` en `app/build.gradle.kts`).

### Reglas de Versionado
- **`MAYOR` (`X.0.0`):** cambios arquitectónicos mayores o incompatibles (por ejemplo, cambio estructural de formato o salto mayor de plataforma).
- **`MENOR` (`1.X.0`):** nuevas funciones retrocompatibles (por ejemplo, OCR offline, nuevas herramientas de edición).
- **`PARCHE` (`1.0.X`):** correcciones de fallos, mejoras de seguridad o pulido interno sin funciones nuevas. Sube de forma continua (`1.0.1`, `1.0.2`, ..., `1.0.10`, `1.0.11`, ...).
- **`versionCode`:** entero único que siempre aumenta en `+1` en cada lanzamiento publicado.

---

## [1.4.0] — Compilación `5` (Actual)

### Suite PDF Completa, Cámara a Pantalla Completa e Integración Total con Android
- **Anotaciones vectoriales en Rust (`pdf_annotate.rs`, sin rasterizar el PDF):** escribir texto libre con **corrector blanco opcional** (tapa texto anterior y escribe encima), **resaltador translúcido** (`/ExtGState` `/ca 0.35`), **marca de agua diagonal** en todas las páginas y **numeración automática** (`1 / N`) al pie.
- **Cámara profesional a pantalla completa (`ScannerScreen` + `ScannerBatchReviewDialog`):** visor `100 %` inmersivo sin zonas negras muertas, obturador circular blanco con doble anillo, tira flotante de filtros, acceso rápido a Galería y hoja dedicada de revisión/recorte de lote.
- **Visor PDF HD mejorado:** cápsulas más finas, deslizador rápido de página (*scrubber*) para documentos largos y botones directos a **Editar, Compartir, Imprimir y Exportar página a JPG**.
- **Exportación e integración de sistema (`PdfExportAndPrintHelper` + `AndroidManifest`):** exportar hojas PDF a imágenes JPG en la Galería (`Pictures/NextScan/`), impresión nativa con `PrintManager`, apertura directa de cualquier PDF externo (`ACTION_VIEW` directo al Visor HD) y soporte `ACTION_SEND_MULTIPLE` para unir varios PDFs o importar lotes de fotos desde WhatsApp/Gmail.
- **Nuevo icono profesional vectorial:** Adaptive Icon geométrico (esquinas de escáner + hoja doblada + haz azul zafiro) con capa monocroma oficial para Android 13–16.

---

## [1.3.0] — Compilación `4`

### Estándar Visual *Content-First* (Minimalismo Documental + Cristal Sutil)
- **Paleta neutra profesional:** grafito OLED (`#0B0B0D`) en oscuro y blanco humo (`#F4F4F6`) en claro con un único acento Azul Zafiro (`#0A84FF` / `#0066CC`), dejando el papel blanco como protagonista absoluto y reservando el cristal translúcido solo para capas flotantes.
- **Arquitectura de flujo real sin pestañas vacías:** la app abre directamente en **Documentos** (con buscador local instantáneo, tarjetas limpias de 1 fila con miniatura real + menú `⋮` y un único FAB principal **«Escanear»**); el **Escáner** y el **Editor PDF** abren a pantalla completa con botón de retorno `←`.
- **Editor PDF sin ruido visual:** cuadrícula limpia de hojas (`CleanEditablePageTile`) sin 5 botones repetidos debajo de cada página; al seleccionar una hoja se opera desde **una única barra contextual flotante en cristal sutil** (`EditorFloatingActionBar`: Ver, Subir, Bajar, Rotar, Copiar, Borrar), con cabecera minimalista (`←`, título, menú `⋮` de herramientas y botón único «Guardar»).
- **Visor PDF HD neutro:** fondo `#0B0B0D` y cápsulas flotantes en cristal grafito (`#1C1C21`), conservando swipe lateral (`HorizontalPager`), doble toque `1× ↔ 2.5×`, pellizco/pan y modo inmersivo.

---

## [1.2.0] — Compilación `3`

### Rediseño Liquid Glass, Miniaturas Reales y Visor con Swipe
- **Tema Liquid Glass con identidad fija:** nueva paleta azul zafiro (`#60A5FA`/`#2563EB`) + turquesa (`#2DD4BF`/`#0D9488`) independiente del fondo de pantalla, telón `NextScanLiquidBackdrop` con dos auras radiales en un solo pase `drawBehind` y tarjetas `NextScanGlassCard` con borde refractivo degradado.
- **Navegación inferior nativa sin píldora (`LiquidNavigationDock`):** 3 orbes de cristal independientes flotando sobre degradado inferior con botón central destacado de Escáner (`58 dp`) e íconos temáticos Rounded (`FolderCopy`, `DocumentScanner`, `EditNote`), conservando `NavigationRail` transparente en tablets (`≥ 600 dp`).
- **Corrección crítica de miniaturas PDF reales (`PdfThumbnailLoader`):** cambio de `Bitmap.Config.RGB_565` a `Bitmap.Config.ARGB_8888` (requisito obligatorio de `PdfRenderer.Page.render()` en dispositivos Android reales) a `260 px` sobre fondo blanco.
- **Editor PDF compacto en cuadrícula de 2 columnas:** cabecera condensada con botón cápsula *Guardar* y 4 chips cortos en cristal (*Rango*, *Añadir*, *Firmar*, *Limpiar*), cuadrícula de 2 columnas en móvil (`176 dp` adaptativa en tablet) y tarjetas `CompactEditablePageCard` con miniatura protagonista, badges flotantes y micro-barra directa de 5 acciones (`↑`, `↓`, `↻`, `❐`, `🗑`).
- **Visor PDF HD con swipe fluido e inmersión:** `HorizontalPager` con precarga vecina (`beyondViewportPageCount = 1`) y caché por página para evitar parpadeos, arbitraje táctil que separa swipe en `1×` de pellizco/pan hasta `5×`, doble toque `1× ↔ 2.5×`, toque simple inmersivo para ocultar/mostrar las cápsulas flotantes Liquid Glass y controles rápidos *Normal / Noche / Sepia*.

---

## [1.1.0] — Compilación `2`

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
