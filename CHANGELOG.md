# Registro de Cambios (Changelog) — NextScan

Todos los cambios relevantes de **NextScan** (`com.nextscan.app`) se documentan en este archivo.

El formato sigue el estándar oficial **[Keep a Changelog 1.1.0](https://keepachangelog.com/es-ES/1.1.0/)** y este proyecto cumple estrictamente **[Versionado Semántico 2.0.0](https://semver.org/lang/es/)**, gestionado desde [`version.properties`](version.properties) y auditado automáticamente por `ArchitectureStandardsTest`.

## Índice Navegable de Versiones

| Versión | Compilación | Fecha | Tipo | Enlaces en GitHub |
| :--- | :---: | :---: | :--- | :--- |
| **[2.0.2](#202---2026-12-28)** | `27` | `2026-12-28` | Parche (Actual) | [Release v2.0.2](https://github.com/sthanfv/NextScan/releases/tag/v2.0.2) · [Cambios vs v2.0.1][2.0.2] |
| **[2.0.1](#201---2026-12-28)** | `26` | `2026-12-28` | Parche | [Release v2.0.1](https://github.com/sthanfv/NextScan/releases/tag/v2.0.1) · [Cambios vs v2.0.0][2.0.1] |
| **[2.0.0](#200---2026-12-28)** | `25` | `2026-12-28` | Mayor | [Release v2.0.0](https://github.com/sthanfv/NextScan/releases/tag/v2.0.0) · [Cambios vs v1.17.2][2.0.0] |
| **[1.17.2](#1172---2026-12-28)** | `24` | `2026-12-28` | Parche | [Release v1.17.2](https://github.com/sthanfv/NextScan/releases/tag/v1.17.2) · [Cambios vs v1.17.1][1.17.2] |
| **[1.17.1](#1171---2026-12-28)** | `23` | `2026-12-28` | Parche | [Release v1.17.1](https://github.com/sthanfv/NextScan/releases/tag/v1.17.1) · [Cambios vs v1.17.0][1.17.1] |
| **[1.17.0](#1170---2026-12-28)** | `22` | `2026-12-28` | Menor | [Release v1.17.0](https://github.com/sthanfv/NextScan/releases/tag/v1.17.0) · [Cambios vs v1.16.0][1.17.0] |
| **[1.16.0](#1160---2026-12-27)** | `21` | `2026-12-27` | Menor | [Release v1.16.0](https://github.com/sthanfv/NextScan/releases/tag/v1.16.0) · [Cambios vs v1.15.0][1.16.0] |
| **[1.15.0](#1150---2026-12-27)** | `20` | `2026-12-27` | Menor | [Release v1.15.0](https://github.com/sthanfv/NextScan/releases/tag/v1.15.0) · [Cambios vs v1.14.0][1.15.0] |
| **[1.14.0](#1140---2026-12-27)** | `19` | `2026-12-27` | Menor | [Release v1.14.0](https://github.com/sthanfv/NextScan/releases/tag/v1.14.0) · [Cambios vs v1.13.0][1.14.0] |
| **[1.13.0](#1130---2026-12-27)** | `18` | `2026-12-27` | Menor | [Release v1.13.0](https://github.com/sthanfv/NextScan/releases/tag/v1.13.0) · [Cambios vs v1.12.0][1.13.0] |
| **[1.12.0](#1120---2026-12-27)** | `17` | `2026-12-27` | Menor | [Release v1.12.0](https://github.com/sthanfv/NextScan/releases/tag/v1.12.0) · [Cambios vs v1.11.0][1.12.0] |
| **[1.11.0](#1110---2026-12-26)** | `16` | `2026-12-26` | Menor | [Release v1.11.0](https://github.com/sthanfv/NextScan/releases/tag/v1.11.0) · [Cambios vs v1.10.0][1.11.0] |
| **[1.10.0](#1100---2026-12-26)** | `15` | `2026-12-26` | Menor | [Release v1.10.0](https://github.com/sthanfv/NextScan/releases/tag/v1.10.0) · [Cambios vs v1.8.0][1.10.0] |
| **[1.9.0](#190---2026-12-26)** | `14` | `2026-12-26` | Menor (Integrada en v1.10.0) | [Árbol v1.10.0][1.9.0] |
| **[1.8.0](#180---2026-12-26)** | `13` | `2026-12-26` | Menor | [Release v1.8.0](https://github.com/sthanfv/NextScan/releases/tag/v1.8.0) · [Cambios vs v1.7.0][1.8.0] |
| **[1.7.0](#170---2026-12-26)** | `12` | `2026-12-26` | Menor | [Release v1.7.0](https://github.com/sthanfv/NextScan/releases/tag/v1.7.0) · [Cambios vs v1.6.4][1.7.0] |
| **[1.6.4](#164---2026-12-26)** | `11` | `2026-12-26` | Parche | [Release v1.6.4](https://github.com/sthanfv/NextScan/releases/tag/v1.6.4) · [Cambios vs v1.6.3][1.6.4] |
| **[1.6.3](#163---2026-12-26)** | `10` | `2026-12-26` | Parche | [Release v1.6.3](https://github.com/sthanfv/NextScan/releases/tag/v1.6.3) · [Cambios vs v1.6.2][1.6.3] |
| **[1.6.2](#162---2026-12-26)** | `9` | `2026-12-26` | Parche | [Release v1.6.2](https://github.com/sthanfv/NextScan/releases/tag/v1.6.2) · [Cambios vs v1.6.1][1.6.2] |
| **[1.6.1](#161---2026-12-26)** | `8` | `2026-12-26` | Parche | [Release v1.6.1](https://github.com/sthanfv/NextScan/releases/tag/v1.6.1) · [Cambios vs v1.4.0][1.6.1] |
| **[1.6.0](#160---2026-12-26)** | `7` | `2026-12-26` | Menor (Integrada en v1.6.1) | [Árbol v1.6.1][1.6.0] |
| **[1.5.0](#150---2026-12-26)** | `6` | `2026-12-26` | Menor (Integrada en v1.6.1) | [Árbol v1.6.1][1.5.0] |
| **[1.4.0](#140---2026-12-26)** | `5` | `2026-12-26` | Menor | [Release v1.4.0](https://github.com/sthanfv/NextScan/releases/tag/v1.4.0) · [Cambios vs v1.3.0][1.4.0] |
| **[1.3.0](#130---2026-12-26)** | `4` | `2026-12-26` | Menor | [Release v1.3.0](https://github.com/sthanfv/NextScan/releases/tag/v1.3.0) · [Cambios vs v1.2.0][1.3.0] |
| **[1.2.0](#120---2026-12-26)** | `3` | `2026-12-26` | Menor | [Release v1.2.0](https://github.com/sthanfv/NextScan/releases/tag/v1.2.0) · [Cambios vs v1.1.0][1.2.0] |
| **[1.1.0](#110---2026-12-26)** | `2` | `2026-12-26` | Menor | [Release v1.1.0](https://github.com/sthanfv/NextScan/releases/tag/v1.1.0) · [Cambios vs v1.0.0][1.1.0] |
| **[1.0.0](#100---2026-12-26)** | `1` | `2026-12-26` | Inicial | [Release v1.0.0][1.0.0] |

---

## [2.0.2] - 2026-12-28

Compilación `27` — Remediación de Estabilización Pre-Release (`P0`–`P2`), Modularización, `SafeSuspend` y Smoke Test en Hardware Real.

### Añadido
- **Infraestructura open-source y CI/CD (`P0-3`, `P0-4`):** `.github/workflows/ci.yml` (`cargo clippy --all-targets -- -D warnings && cargo test` + `./gradlew verifyAll`), `.github/ISSUE_TEMPLATE/bug_report.yml`, `PRIVACY.md`, `SECURITY.md`, `CONTRIBUTING.md`, `scripts/build_rust_android.sh` y `scripts/build_rust_android.ps1`.
- **Contador `N / 2400` y salto al Redactor multipágina (`P1-3`):** `FloatingInlineTextEditorDialog` muestra el conteo en vivo, alerta desde `1800` caracteres y ofrece **«Continuar en Redactor multipágina»** guardando el borrador en `RichDocumentDraftStore`.
- **Cancelación cooperativa (`P1-2`):** creado `core/SafeSuspend.kt` (`runSuspendCatching` y `runCancelSafeCatching` relanzando `CancellationException`) y aplicado en rutas críticas de repositorio y E/S.
- **Pruebas instrumentadas en hardware real (`P0-1`):** creado `app/src/androidTest/kotlin/com/nextscan/app/NextScanHardwareSmokeTest.kt` (carga JNI `libnextscan_core.so`, `PdfRenderer` nativo y `Tesseract4Android`). Verificado `3/3` en `SM-G610F` (Android 9).

### Cambiado
- **Modularización `P1-1`:** refactorizados los 6 archivos en `394–400` líneas (`RichDocumentWriterDialog.kt`, `NextScanViewModel.kt`, `DocumentVaultRepository.kt`, `PdfDocumentOperations.kt`, `DirectPageStudioDialog.kt`, `DirectStudioDialogs.kt`) extrayendo 6 helpers dedicados.
- **Transparencia i18n, red y alcance (`P0-2`, `P1-4`, `P2-3`):** idioma inglés etiquetado honestamente como *«English (en progreso)»* en `NextScanI18n.kt`; aviso reforzado sobre `INTERNET` / Google Fonts vs `.TTF` offline en `AddFontChoiceDialog` y `README.md`; añadida sección **«Alcance actual y limitaciones conocidas»** y ABIs publicadas en `README.md`.
- **Higiene Gradle y pruebas (`P2-2`):** eliminado `envReleaseStorePath!!` en `app/build.gradle.kts` (`requireNotNull`) y migradas las `16` importaciones deprecadas en `app/src/test/` a `androidx.compose.ui.test.junit4.v2.createComposeRule`.

---

## [2.0.1] - 2026-12-28

Compilación `26` — Endurecimiento Forense de Seguridad, Privacidad de Bóveda y QA (`H-01` a `H-12`).

### Seguridad
- **Purga física de Undo binario e índice OCR tras censura irreversible (`EditorWorkingDraftManager.kt`, `V2SecurityAndOcrOperations.kt`):** `recordIrreversibleBinaryEdit` elimina físicamente todos los snapshots `undo_*.pdf`/`redo_*.pdf` previos y purga el texto previo del documento en `VaultOcrIndexStore` para impedir recuperar datos censurados.
- **Escáner léxico PDF endurecido anti-smuggling, inspección `/ObjStm` y escaneo en *streaming* (`PdfDictionaryTokenScanner.kt`, `DocumentSecurityValidator.kt`, `PdfSecurityClassifier.kt`, `LocalPdfSanitizer.kt`):** respeta comentarios `%...`, cadenas literales `(...)` y cierres reales `>>` antes de `stream` (bloqueando evasión por `% stream\n` o `(stream\n)`), descomprime e inspecciona de forma acotada (máx. `16 MB`, *fail-closed*) flujos `/ObjStm` PDF 1.5+, evita cortes prematuros por `>` dentro de literales en el sanitizador y analiza en *streaming* archivos `> 45 MB` hasta `180 MB` sin omitir validación.
- **Censura digital en streams `/FlateDecode`, multilínea y matriz CTM (`LocalPdfV2Operations.kt`, `pdf_searchable_redact.rs`):** descomprime streams `/FlateDecode`, falla cerrado ante filtros no verificables, sigue estado real de coordenadas (`BT`/`TL`/`Td`/`TD`/`Tm`/`T*`) y añade pila CTM (`q`/`Q`/`cm`) en el motor Rust.
- **Aislamiento biométrico y ventana de gracia acotada (`MainActivity.kt`, `BiometricLockGate.kt`):** desmonta por completo `NextScanRootScreen` mientras la bóveda está bloqueada, bloquea botón atrás físico en el candado y reemplaza el flag indefinido por una ventana efímera de `45 s` (`SYSTEM_PICKER_GRACE_MS`) reiniciada en `onResume`/`onStop`.
- **Cifrado de contraseñas sin `String` inmutable ni colisión Unicode (`PdfPasswordCryptoEngine.kt`, `PdfSecurityDialogs.kt`):** codificación estricta `ISO_8859_1` (`CodingErrorAction.REPORT`) directa desde `CharBuffer` sin pasar por `String`, borrado garantizado de `CharArray` y limpieza en `DisposableEffect`.
- **Reglas de extracción Android 12+, confinamiento de `FileProvider`, portapapeles sensible y endurecimiento Release (`data_extraction_rules.xml`, `AndroidManifest.xml`, `file_paths.xml`, `SharedPdfCacheHelper.kt`, `DocumentVaultRepository.kt`, `OcrResultDialog.kt`, `proguard-rules.pro`, `app/build.gradle.kts`):** excluye todos los dominios de `cloud-backup` y `device-transfer`, aísla PDFs compartidos en `cacheDir/shared_docs/` eliminando la exposición de `filesDir/documents/`, marca el portapapeles OCR con `EXTRA_IS_SENSITIVE = true` en API 33+, elimina `Log.v/d/i` en R8 Release y añade verificación Gradle de presencia de `libnextscan_core.so` en Release.

### Corregido
- **Botón «Abrir en modo seguro» ahora ejecuta la importación saneada (`PdfSecurityDialogs.kt`):** eliminada la invocación prematura de `onDismiss()` que limpiaba `pendingSafeReadImport` antes de ejecutar `onConfirmSafeOpen()`, incorporando guardas anti-doble clic en los diálogos críticos.
- **Estado transitorio SAF resiliente a rotación de pantalla (`SafExportStagingHolder.kt`, `NextScanViewModel.kt`, `NextScanV2DialogsHost.kt`, `NextScanRootHelpers.kt`):** trasladado desde `remember` local al `ViewModel` con borrado de `CharArray` en `onCleared()`.
- **Cobertura bilingüe ES/EN real (`NextScanI18n.kt` y pantallas principales):** ampliados los textos dinámicos ES/EN en Biblioteca, Editor, Biometría, OCR y diálogos de seguridad.
- **Suite forense de regresión (`NextScanAuditHardeningTest.kt`, `ArchitectureStandardsTest.kt`):** pruebas automatizadas cubriendo `H-01` a `H-12`, manifiesto, `data_extraction_rules.xml`, `file_paths.xml` y `proguard-rules.pro`.

---

## [2.0.0] - 2026-12-28

Compilación `25` — Visión Sobel + Convex Hull, PDF Buscable (`3 Tr`), Cifrado AES-128 y Lectura Segura, Censura Irreversible, Interfaz Bilingüe ES/EN con Gestor OCR Multi-Idioma, Paridad Vectorial Nativa Rust y Convertidor Office Profesional.

### Añadido
- **Detección de bordes real con gradiente Sobel 3×3 y casco convexo de 4 esquinas (`edge_detector.rs`, `SobelEdgeDetector.kt`):** sustituye la caja rectangular por detección real de polígonos de documentos con ángulos y fondos difíciles en Rust y paridad Kotlin, sin dependencias pesadas ni aumento de APK.
- **PDF buscable con capa OCR invisible (`3 Tr`) (`HocrWordParser.kt`, `SearchablePdfComposer.kt`, `pdf_searchable_redact.rs`):** opcional al compilar lotes del escáner («PDF buscable con texto OCR») y disponible bajo demanda en el Editor y en el menú de Biblioteca para convertir escaneos en PDFs con texto seleccionable y buscable 100 % offline.
- **Cifrado y desbloqueo AES-128 (`/V 4 /R 4 /AESV2`) y Modo Lectura Segura (`PdfPasswordCryptoEngine.kt`, `PdfSecurityClassifier.kt`, `LocalPdfSanitizer.kt`, `PdfSecurityDialogs.kt`):** desbloqueo en memoria de PDFs protegidos por contraseña (sin guardar claves en disco), exportación cifrada con contraseña de usuario/propietario y apertura segura de formularios oficiales neutralizando `/JS`, `/AA` y `/XFA` mientras mantiene bloqueo estricto contra amenazas críticas (`/Launch`, `/SubmitForm`, `/RichMedia`).
- **Censura destructiva irreversible (`LocalPdfV2Operations.kt`, `pdf_searchable_redact.rs`, `PdfSecurityDialogs.kt`):** elimina operadores de texto reales dentro del área censurada y quema un rectángulo negro opaco permanente con advertencia explícita antes de sobrescribir.
- **Soporte bilingüe Español / Inglés y Gestor de diccionarios OCR offline (`AppLanguagePreferences.kt`, `NextScanI18n.kt`, `values-en/strings.xml`, `OcrLanguageManager.kt`, `LanguageAndOcrSheets.kt`):** cambio de idioma en vivo desde Ajustes y gestión/importación de archivos `.traineddata` locales vía SAF con soporte multi-idioma (`spa+eng`) en `OfflineOcrEngine`.
- **Paridad nativa Rust de alineación vectorial (`CENTER`/`RIGHT`/`JUSTIFY` con `Tw`) y deduplicación de fuentes TrueType (`pdf_truetype.rs`, `pdf_direct_edit.rs`, `jni_v2.rs`, `ResilientScanEngine.kt`):** cálculo métrico exacto con `ttf-parser` y deduplicación por huella FNV-1a de `/FontFile2`, habilitado automáticamente por capacidad `supportsNativeTextAlignment`.
- **Convertidor Office profesional (`DocxTableAndImageWriter.kt`, `PptxThemeTemplateWriter.kt`, `OoxmlPackageWriters.kt`, `PdfUniversalConverter.kt`):** genera tablas nativas `<w:tbl>` en `.docx`, inserta página rasterizada de respaldo `<w:drawing>` cuando una hoja escaneada no tiene texto OCR y añade notas del orador editables (`notesSlideN.xml`) en `.pptx`.
- **Suites de pruebas unitarias, seguridad y E2E `v2.0.0` (`NextScanV200CoreAndCryptoTest.kt`, `NextScanV200UiAndE2ETest.kt`):** 14 pruebas nuevas que verifican Sobel, hOCR + `3 Tr`, AES-128 ida/vuelta, Modo Lectura Segura vs `/Launch`, censura destructiva, `.docx`/`.pptx` enriquecidos, i18n/OCR y todos los diálogos v2.0.0 en `360 dp` con objetivos táctiles `≥ 48 dp`.

---

## [1.17.2] - 2026-12-28

Compilación `24` — Autoajuste Inteligente de Cajas de Texto Largo y Diagnóstico Preciso de Restricción de Red por Aplicación.

### Corregido
- **Recorte de textos largos en «Editar hoja» (`PageComposerOverlaysHost.kt`, `ComposerLayerNode.kt`, `DirectStudioDialogs.kt`):** al pegar o editar textos extensos (o cambiar el tamaño de fuente/interlineado), la caja de texto calcula automáticamente el ancho y alto necesarios (`autoFitTextBoxToContent`) y el lienzo usa altura mínima elástica (`heightIn(min = boxH)`) para mostrar todo el contenido sin recortarlo, ampliando además el límite del campo de texto a `2400` caracteres en sincronía con el escritor PDF.
- **Mensaje preciso ante bloqueo de red por aplicación (`SecureGoogleFontGateway.kt`):** aclara explícitamente cuando Android/MIUI restringe el acceso a la red para NextScan (`REJECT_ALL` / restricción de uso de datos Wi-Fi por aplicación) en lugar de pedir encender el Wi-Fi cuando ya está activo.

---

## [1.17.1] - 2026-12-28

Compilación `23` — Auditoría Forense de Seguridad, Integridad y Estabilidad + Pulido Profesional del Redactor de Documentos y Editor Visual.

### Añadido
- **Paleta corporativa de colores y herramientas rápidas en el Redactor (`RichDocumentBlockEditors.kt`, `RichDocumentBlockEditorSheet.kt`, `RichDocumentModels.kt`):** selector táctil accesible (`≥ 48 dp`) con 6 tonos de oficina para títulos, párrafos, recuadros destacados y encabezados de tabla, botón **«+ Fecha»** en párrafos, interruptor de filas alternas sombreadas y etiquetas claras de fila en tablas.
- **Vista de hoja con encabezado, pie interactivo, estimación de páginas y reinicio seguro (`RichDocumentWriterDialog.kt`):** franjas clicables de encabezado y pie sobre el lienzo del redactor, contador estimado de páginas (`~N pág.`), botón **«Limpiar»** con diálogo de confirmación y soporte `BackHandler`.
- **Suite de pruebas forenses `v1.17.1` (`NextScanForensicV1171Test.kt`):** verifica saneamiento de borradores corruptos/gigantes, restauración de firma manuscrita, división de códigos/enlaces largos dentro de celdas, puntuación WinAnsi (`…`, `™`, `‰`), paridad de alineación en modo nativo, rechazo de borradores vacíos y pulido UI en pantalla móvil `360 dp`.

### Cambiado
- **Cajón de Herramientas del PDF agrupado en tarjetas Material 3 (`EditorToolsBottomSheet.kt`):** las 3 secciones de herramientas ahora se presentan en contenedores elevados con divisores sutiles para lectura instantánea.
- **Diagnóstico de fuentes transparente y paleta ampliada en «Editar hoja» (`DirectStudioControls.kt`):** muestra simultáneamente la tipografía detectada en el PDF y el equivalente abierto descargable cuando difieren, y añade tintas *Azul marino* y *Verde*.

### Corregido
- **Paridad real de alineación (`Centro`, `Derecha`, `Justificado`) en modo nativo (`DirectEditModels.kt`, `PageComposerModels.kt`, `LocalPdfFallbackOperations.kt`, `ResilientScanEngine.kt`):** el texto alineado o justificado ya no se degrada silenciosamente a izquierda cuando el motor nativo está activo ni en la ruta de caja individual.
- **Endurecimiento del almacén de borradores y recuperación de firma (`RichDocumentDraftStore.kt`, `RichDocumentWriterDialog.kt`):** límite de lectura de `1.5 MB`, verificación de ruta canónica dentro de `filesDir/documents/`, topes de bloques (`120`) y tablas (`8 × 200`), validación finita de métricas, saneamiento de carpetas y restauración automática de la firma manuscrita guardada al reabrir el redactor.
- **Desbordamiento de radicados/URLs largas, paginación infinita y puntuación española (`LocalPdfStreamBuilder.kt`, `RichDocumentPdfPrimitives.kt`, `RichDocumentPdfCompiler.kt`):** fragmentación automática de palabras indivisibles dentro de celdas, soporte WinAnsi para `…`, `™`, `‰`, `‹`, `›`, tope seguro de `120` páginas, protección anti-bucle en tablas altas, paginación segmentada de recuadros largos y rechazo de borradores vacíos.

---

## [1.17.0] - 2026-12-28

Compilación `22` — Redactor Profesional Multipágina tipo Word → PDF, Alineación Completa con Justificado Real (`Tw`), Corrección Crítica de Descarga Wi-Fi/Fuentes y Menú de Oficina Simplificado.

### Añadido
- **Redactor Profesional de Documentos Multipágina tipo Word → PDF (`RichDocumentWriterDialog.kt`, `RichDocumentPdfCompiler.kt`, `RichDocumentPdfPrimitives.kt`, `RichDocumentDraftStore.kt`):** permite crear desde cero informes, cartas y escritos jurídicos de `1..N` páginas con títulos H1–H3 anti-huérfanos, párrafos con **Izquierda / Centro / Derecha / Justificado real (`Tw`)**, negrita/cursiva/subrayado vectorial, sangría e interlineado, listas con viñetas o numeradas, **tablas vectoriales con cabeceras sombreadas repetidas entre hojas**, recuadros destacados, saltos de página manuales, bloques de firma manuscrita, márgenes profesionales (*Normal*, *Estrecho*, *Amplio*, *Jurídico*), encabezados/pies repetidos con `Página X de Y`, 4 plantillas listas en un toque y autoguardado atómico en disco local.
- **Alineación completa y estilo en la burbuja de texto del Compositor Visual (`DirectStudioDialogs.kt`, `LocalPdfVectorWriter.kt`, `ComposerLayerNode.kt`):** añade controles directos de **Izquierda, Centro, Derecha y Justificado (`Tw`)** junto con Negrita y Cursiva al escribir o editar texto sobre una hoja PDF existente.
- **Guardia anti-pérdida al cambiar de página en «Editar hoja» (`DirectPageStudioDialog.kt`, `DirectStudioDialogs.kt`):** si hay cambios pendientes sin aplicar al pasar a otra hoja, solicita confirmar **Aplicar y cambiar** o **Descartar**.
- **Suite de verificación `v1.17.0` (`NextScanRichWriterAndOfficeV117Test.kt`):** cubre la descarga HTTPS sin falso bloqueo en Modo Avión + Wi-Fi, equivalencia de fuentes propietarias (*Verdana* → *Open Sans*), compilación multipágina con tablas largas y justificado `Tw`, autoguardado de borrador y flujos táctiles en pantalla móvil `360 dp`.

### Cambiado
- **Menús y acciones clarificados para trabajo diario de oficina (`EditorFloatingBar.kt`, `EditorToolsBottomSheet.kt`, `CreateDocumentSheets.kt`):** el botón *«Componer»* pasa a llamarse **«Editar hoja»**, el cajón agrupa las acciones en lenguaje directo (*Editar hoja*, *Firmar rápido*, *Extraer texto*, *atajos rápidos*) y el menú **«Crear»** destaca en primer lugar **«Redactar documento (tipo Word → PDF)»**.

### Corregido
- **Fallo crítico de «Sin conexión a internet activa» con Wi-Fi encendido en Modo Avión (`SecureGoogleFontGateway.kt`, `DirectPageStudioDialog.kt`):** se eliminó el bloqueo previo por `ConnectivityManager` que producía falsos negativos en Android con Modo Avión + Wi-Fi 5/VoWiFi; ahora intenta primero el transporte HTTPS directo y elimina el Snackbar duplicado del banner de error.
- **Descarga inteligente de fuentes propietarias (`PdfFontCatalogManager.kt`):** las tipografías comerciales no presentes en Google Fonts (como *Verdana*, *Tahoma*, *Segoe UI* o *Palatino*) resuelven automáticamente su equivalente abierto descargable (*Open Sans*, *PT Sans*, *EB Garamond*).
- **Sincronización segura al abrir PDFs pesados en el Editor (`NextScanViewModel.kt`):** las mutaciones inmediatas esperan a que concluya la preparación asíncrona del borrador (`draftInitJob`) para evitar carreras en archivos de `20..40 MB`.

---

## [1.16.0] - 2026-12-27

Compilación `21` — Pulido Profesional de Experiencia de Usuario: Marco Magnético de Márgenes de Impresión, Transición Fluida Visor → Editor, Descarga Visible de Fuentes con 10 Sugerencias, Métricas CPU/GPU e Historial de Versiones Material 3 en Español.

### Añadido
- **Marco guía magnético de márgenes de impresión estilo Canva (`ComposerMagneticGuides.kt`, `DirectStudioCanvas.kt`, `DirectPageStudioDialog.kt`):** al arrastrar o redimensionar cualquier elemento en el Compositor Visual aparece un marco azul suave alrededor del área segura de impresión con imán suave en los 4 bordes y en el centro horizontal/vertical, manteniendo libertad total para salir del margen si el diseño lo requiere.
- **Catálogo de 10 fuentes populares sugeridas en un toque (`DirectStudioDialogs.kt`, `NextScanRootHelpers.kt`):** el diálogo «Añadir fuente tipográfica» incluye ahora 10 familias populares de Google Fonts (*Montserrat*, *Roboto*, *Open Sans*, *Lato*, *Poppins*, *Inter*, *Merriweather*, *Lora*, *Playfair Display* y *Roboto Mono*) con marca `✓` en las ya instaladas, barra/indicador de progreso real y aviso del destino en la biblioteca privada de NextScan.
- **Indicadores promedio de CPU y GPU en «Ajustes → Apariencia de la interfaz» (`GlassTier.kt`, `VisualEffectsDialog.kt`):** cada modo visual (*Automático*, *Transparencia dinámica*, *Translúcido ligero* y *Alto contraste sólido*) muestra su carga estimada de CPU/GPU, recomendación adaptada al hardware real del teléfono y una nota clara indicando que el efecto solo actúa mientras la app está abierta.
- **Suite de pruebas reales `v1.16.0` (`NextScanUxPolishV116Test.kt`):** valida anclaje magnético y libertad fuera del margen, transición atómica sin pérdida de sesión, etiquetas accesibles `≥ 48 dp` en `360 dp`, las 10 sugerencias tipográficas, métricas CPU/GPU y el Historial de versiones 100 % en español.

### Cambiado
- **Claridad inmediata de controles en el Compositor Visual (`PageComposerToolbar.kt`, `DirectStudioControls.kt`):** el selector de texto detectado pasa a **«Renglones (N)»** con icono descriptivo, los botones de orden de capa muestran etiquetas explícitas **«Atrás»** y **«Al frente»** con posición `Capa X/Y`, y el banner superior de fuente se organiza en dos líneas limpias que eliminan cortes de palabras en pantallas compactas.
- **Historial de versiones profesional 100 % en español (`ChangelogHistoryDialog.kt`):** eliminada la palabra inglesa *Changelog* de la interfaz y rediseñado en tarjetas Material 3 con insignias e iconos por categoría (*Novedades*, *Diseño y experiencia*, *Seguridad y privacidad*, *Rendimiento* y *Estabilidad y correcciones*), filtrando referencias internas de archivos de código para ofrecer una lectura clara orientada al usuario.

### Corregido
- **Parpadeo al pasar del Visor PDF al Editor PDF (`NextScanViewModel.kt`, `PdfEditorMutationResolver.kt`, `PdfViewerDialog.kt`):** la preparación del borrador ahora corre fuera del hilo principal manteniendo estable el visor hasta montar el Editor PDF en una transición atómica, evitando el destello intermedio de la biblioteca y reutilizando instantáneamente la sesión si ya se editaba ese documento.
- **Progreso y avisos ocultos al descargar fuentes en el Compositor (`DirectPageStudioDialog.kt`, `PageComposerOverlaysHost.kt`):** incorporado un `SnackbarHost` propio en primer plano dentro del Compositor junto con indicador circular y barra de progreso en el banner, para informar siempre en pantalla si la fuente se verificó y guardó o si no existe en Google Fonts.

---

## [1.15.0] - 2026-12-27

Compilación `20` — Formas Vectoriales, Casillas, Sellos Rápidos con Orden Z y Editor de Páginas con Arrastre y Selección Múltiple.

### Añadido
- **Formas vectoriales, flechas, casillas y sellos rápidos en el Compositor Visual (`PageComposerModels.kt`, `ComposerVectorLayerRenderers.kt`, `ComposerShapeStampSheets.kt`, `DirectPageStudioDialog.kt`):** nuevo botón **«+ Formas»** con galería Material 3 en dos pestañas (*Formas y casillas*: rectángulo, círculo/óvalo, línea, flecha, marca `✓`, cruz `✗` y casilla marcada `☑`; *Sellos rápidos*: *APROBADO*, *CONFIDENCIAL*, *PAGADO*, *REVISADO*, *BORRADOR* y sello personalizado con fecha `dd/MM/yyyy` e inclinación `-12°` opcionales), además de hoja contextual de estilo (color, grosor y relleno translúcido).
- **Control de profundidad Z-order (`PageComposerToolbar.kt`, `PageComposerOverlaysHost.kt`):** botones accesibles **Traer al frente** y **Enviar atrás** para apilar texto, formas, sellos, firmas, imágenes y resaltados con precisión.
- **Paridad vectorial 100 % en Kotlin y Rust (`LocalPdfShapeOps.kt`, `LocalPdfVectorWriter.kt`, `rust/nextscan-core/src/pdf_shapes.rs`, `jni_direct_edit.rs`, `ResilientScanEngine.kt`):** escribe operadores nativos PDF 1.4 (`re`, curvas Bézier `c`, trazos `m`/`l`/`S`, transparencia `/GSFill` y rotaciones `cm`) sin rasterizar la página, con respaldo automático transparente ante binarios `.so` previos (`UnsatisfiedLinkError`).
- **Reordenamiento táctil por arrastre en el Editor PDF (`EditorGridDragSupport.kt`, `PdfEditorScreen.kt`, `PdfEditorComponents.kt`):** pulsación larga y arrastre directo de tarjetas sobre la cuadrícula con elevación visual, vibración háptica, auto-scroll en los bordes y confirmación atómica como un solo paso en Deshacer/Rehacer.
- **Modo de selección múltiple por lote (`EditorMultiSelectBars.kt`, `PdfEditorDialogsHost.kt`, `PdfEditorMutationResolver.kt`, `PdfDocumentOperations.kt`):** cabecera contextual con contador e insignias numeradas (`1, 2, 3…`), alternador *Todas/Ninguna*, botón `BackHandler` dedicado y barra flotante con **Rotar 90°**, **Duplicar**, **Extraer páginas seleccionadas (incluso no contiguas) a nuevo PDF** y **Borrar lote** con guarda de última página.
- **Suite de pruebas reales `v1.15.0` (`NextScanComposerAndEditorV115Test.kt` y `engine_real_tests.rs`):** verifica estampado vectorial de todas las formas/sellos, resiliencia JNI, orden Z, arrastre atómico, lotes, extracción no contigua y objetivos táctiles `≥ 48 dp` en `360 dp`.

---

## [1.14.0] - 2026-12-27

Compilación `19` — Auditoría Forense del Escáner y Modo Lote Fluido Multipágina.

### Añadido
- **Modo Lote Fluido sin bloqueo de obturador (`ScanBatchQueueCoordinator.kt`, `ScannerBatchFilmstripBar.kt`, `ScannerScreen.kt`):** nueva cola secuencial no bloqueante (`Channel` FIFO) que permite capturar página tras página en ráfaga mientras el motor óptico procesa en segundo plano, con píldora `Lote / 1 pág.`, destello visual + háptica de confirmación, tira viva de miniaturas con indicadores de cola y acceso directo **«PDF (N)»**.
- **Enfoque táctil y modo baja latencia (`CameraHardwareProfile.kt`, `ScannerCameraComponents.kt`, `LiveQuadOverlay.kt`):** toque sobre el visor para enfocar/medir exposición (`FocusMeteringAction`) con anillo visual, captura `CAPTURE_MODE_MINIMIZE_LATENCY` en Modo Lote y aviso en vivo de estabilidad/cambio de hoja en auto-captura.
- **Gestión avanzada del lote (`ScannerBatchSheet.kt`, `ScannedPagePreviewDialog.kt`, `ScanBatchOperations.kt`):** rotación rápida `90°`, **retoma en su posición exacta** (`StartRetake`), aplicación masiva de filtro a todas las páginas en un toque, botón **«+ Añadir hojas»**, selector de carpeta de destino y guardia `BackHandler` para no perder páginas escaneadas al salir.
- **Suite forense `v1.14.0` (`NextScanBatchScannerV114Test.kt`):** valida ráfagas simultáneas sin pérdida, anti-duplicado por cambio de escena en `QuadStabilityTracker`, retoma, rotación, filtro masivo, carpeta destino, límites de seguridad y objetivos táctiles `≥ 48 dp` en `360 dp`.

### Corregido (Auditoría Forense)
- **Pérdida silenciosa de disparos rápidos (`NextScanViewModel.kt`):** `addImageBytesToScanBatch` usaba `launchBusyTask(queueIfBusy = false)` y descartaba capturas mientras otra página se procesaba; ahora todas se encolan en orden FIFO sin descartes (hasta el tope seguro de `50` páginas por lote).
- **Bucle de capturas duplicadas en auto-captura (`QuadStabilityTracker.kt`):** tras disparar en Modo Lote ahora exige cambio real de escena o retirada de la hoja antes de volver a disparar.
- **Accesibilidad `< 48 dp` y recorte en `360 dp` (`ScannerOverlayControls.kt`, `ScannerBatchSheet.kt`, `ScannerScreen.kt`):** elevados todos los chips de filtro a altura mínima `48 dp`, añadido `verticalScroll + imePadding` en la revisión del lote y restaurado el regreso automático a la revisión al salir de la vista previa de una hoja.
- **Seguridad, limpieza y rendimiento (`ScanBatchOperations.kt`, `NextScanViewModel.kt`):** añadida validación explícita de 2 páginas en `buildPdfBytesFromBatch` para Modo Cédula, limpieza automática de borradores huérfanos en `scan_drafts` al iniciar sin lote activo y compresión rápida sin recalcular doble homografía al bajar de perfil.

---

## [1.13.0] - 2026-12-27

Compilación `18` — Creación de PDFs desde Cero, Compositor Visual Multi-Capa, Motor Local Kotlin Completo Sincronizado con Rust y Auditoría Integral Material 3.

### Añadido
- **Creación real de PDFs desde cero (`CreateDocumentSheets.kt`, `PageComposerModels.kt`, `pdf_text.rs`):** nuevo punto de entrada unificado **«Crear»** (`btn_crear_menu`) en la biblioteca con menú Material 3 (*Nuevo PDF en blanco*, *Escanear con cámara*, *Importar archivo PDF* e *Importar fotos de galería*) y diálogo **Nuevo PDF en blanco** para configurar título, carpeta, tamaño de hoja (*A4*, *Carta*, *Oficio*), orientación (*Vertical* / *Horizontal*) y cantidad inicial de páginas (`1..20`).
- **Compositor Visual Multi-Capa sobre lienzo (`DirectPageStudioDialog.kt`, `DirectStudioCanvas.kt`, `ComposerLayerNode.kt`, `PageComposerToolbar.kt`, `PageComposerOverlaysHost.kt`):** permite componer una hoja combinando múltiples cuadros de texto (con alineación izquierda/centro/derecha, familias métricas, negrita/cursiva e interlineado), imágenes de galería sin permisos amplios (`PickVisualMedia`), firmas manuscritas y resaltados sobre el mismo lienzo, con guías magnéticas de centrado, zoom calibrado (`1×..3.5×`), botón **«+ Hoja»** e historial local Deshacer/Rehacer de capas.
- **Motor de respaldo 100 % funcional en Kotlin puro sincronizado con Rust (`LocalPdfVectorWriter.kt`, `LocalPdfStreamBuilder.kt`, `LocalPdfFallbackOperations.kt`, `AndroidLocalFallbackEngine.kt`):** garantiza paridad total incluso cuando no se empaqueta `libnextscan_core.so`, ejecutando creación de PDFs en blanco con tamaño exacto, composición multi-capa (texto WinAnsi español, `/DCTDecode`, `/SMask` transparente, `/ExtGState`), unión, reordenamiento, rotación, extracción de rangos, marca de agua, numeración y limpieza de metadatos.
- **Suite de pruebas v1.13.0 (`NextScanCreatorAndAuditV113Test.kt`):** verifica creación multipágina A4/Carta/Horizontal, paridad completa del respaldo puro Kotlin sin `.so`, preservación de giros/reordenamientos pendientes al editar contenido y accesibilidad táctil `≥ 48 dp` en `360 dp`.

### Cambiado
- **Reorganización limpia de herramientas y barra flotante accesible (`EditorFloatingBar.kt`, `EditorToolsBottomSheet.kt`, `LibraryTopHeader.kt`, `SaveAndConvertSheets.kt`):** eliminada la redundancia del botón `+` superior en la biblioteca; la barra inferior del Editor PDF se depura a 5 botones accesibles `≥ 48 dp` (*Componer*, *Ver*, *Rotar*, *Página* con hoja de orden/duplicado/OCR y *Borrar*); la hoja **«Herramientas»** se agrupa en 3 bloques claros (*Diseñar y Anotar*, *Estructura de páginas* y *Optimizar, Convertir y Privacidad*); y el guardado adapta su lenguaje para documentos nuevos frente a documentos existentes.

### Corregido
- **Preservación de giros y reordenamientos pendientes antes de editar contenido (`PdfDocumentOperations.kt`, `PdfEditorMutationResolver.kt`):** `readPdfMaterialized` materializa automáticamente rotaciones, eliminaciones y cambios de orden pendientes antes de aplicar cualquier capa o anotación binaria, evitando sobrescribir cambios estructurales.
- **Guardia de salida ante cambios sin guardar y borrador nuevo (`PdfEditorScreen.kt`, `EditorWorkingDraftManager.kt`):** `BackHandler` intercepta la salida cuando hay cambios pendientes ofreciendo *Guardar*, *Seguir editando* o *Descartar borrador*, y al guardar un PDF nuevo por primera vez se omite el movimiento innecesario a Papelera.
- **Accesibilidad táctil `≥ 48 dp`, calibración con zoom y limpieza de código (`DirectStudioControls.kt`, `PdfImageOverlayDialog.kt`, `PdfViewerOverlays.kt`, `detekt.yml`):** corregidos botones e iconos menores a `48 dp`, tiradores de redimensión con área táctil `48×48 dp`, división de desplazamiento por `canvasZoom`, eliminación de operadores `!!` y borrado de código muerto y reglas huérfanas.

---

## [1.12.0] - 2026-12-27

Compilación `17` — Estudio Material 3 con Diagnóstico Automático de Fuentes, Sesión de Borrador Vivo con Autoguardado y Deshacer Binario, Convertidor Universal Local (`.DOCX` / `.PPTX` / `.PNG 300 DPI` / `.MD`), Anchos Reales de Glifos y Red/Memoria Resilientes.

### Añadido
- **Diagnóstico inteligente automático al abrir cualquier página (`DocumentSmartDiagnosis.kt`, `SmartFontDiagnosisBanner`):** sin esperar a que el usuario toque un renglón, identifica la familia tipográfica dominante del documento, su tamaño mediano en `pt`, si es texto digital o escaneado, preconfigura automáticamente el estilo activo y avisa en una cápsula limpia si la fuente original puede descargarse.
- **Sesión de Borrador Vivo con autoguardado, recuperación ante fallos y Deshacer/Rehacer binario real (`EditorWorkingDraftManager.kt`, `SaveAndConvertSheets.kt`):** elimina la proliferación de copias repetidas (`_editado`, `_resaltado`, `_firmado`) en `Documentos`; todas las herramientas trabajan sobre un único borrador atómico con pila binaria de `8` instantáneas completas del PDF, recuperación automática si el teléfono se apaga a mitad de edición y hoja oficial **«Guardar o exportar cambios»** (*Guardar sobre el original [protegiendo el previo 30 días en Papelera]*, *Guardar como copia nueva…*, *Compartir PDF ahora* y *Convertir…*).
- **Convertidor Universal 100 % Local sin nube (`PdfUniversalConverter.kt`, `OoxmlPackageWriters.kt`, `UniversalConverterBottomSheet`):** convierte cualquier PDF de la biblioteca, del Visor HD o del Editor hacia **Word editable (`.docx` ISO/IEC 29500)** conservando párrafos, fuentes, tamaños, negritas, cursivas y respaldo OCR en español; **Presentación panorámica HD (`.pptx` 16:9)** con maestro, diseño y tema completos compatibles con PowerPoint, Google Slides y Canva; **Imágenes PNG `300 DPI` (`2480 px`) sin pérdida** (en Galería `Pictures/NextScan` o paquete `.zip`); **JPG ligeras** y **Markdown estructurado (`.md`)**.
- **Suite integral de pruebas reales v1.12.0 (`NextScanProStudioAndConverterV112Test.kt`):** valida reintentos exponenciales y mensajes 100 % en español en red, ciclo completo de borrador vivo + recuperación + Deshacer binario, paquetes OOXML `.docx`/`.pptx`/`.zip`/`.md` reales y ergonomía Material 3 en `360 dp`.

### Cambiado
- **Rediseño oficial Material 3 Document Editor del Estudio Directo (`DirectPageStudioDialog.kt`, `DirectStudioControls.kt`, `DirectStudioDialogs.kt`, `DirectStudioCanvas.kt`):** la hoja ocupa ahora ~`85 %` de la pantalla con pellizco de zoom (`1×..3.5×`) y doble toque; se eliminan las dos filas horizontales recortadas y el formulario superior gigante, reemplazados por una barra inferior limpia de 3 acciones (*Escribir / Editar texto* en burbuja bajo demanda, *Estilo (`pt`)* en `ModalBottomSheet` de `28 dp` con `FlowRow` sin recortes, y *Aplicar*).
- **Gestión determinista de memoria y motores calientes (`OfflineOcrEngine.kt`, `PdfFontCatalogManager.kt`, `MainActivity.kt`, `NextScanApplication.kt`):** `TessBaseAPI` reutiliza una sesión caliente protegida por `Mutex` con desalojo automático tras `30 s` de inactividad, `Typeface` emplea `LruCache(12)` y ambos liberan RAM de inmediato en `MainActivity.onStop()` y `onTrimMemory()`.

### Corregido
- **Cajas de renglón exactas hasta la última letra en PDFs digitales (`pdf_font_meta.rs`, `pdf_layout.rs`):** lectura real de `/FirstChar` y `/Widths` en los diccionarios `/Font` del PDF en lugar de anchos promedio fijos, evitando que el recuadro de selección corte las últimas letras de renglones anchos.
- **Resiliencia de red y cero inglés en descargas de Google Fonts (`SecureGoogleFontGateway.kt`, `AndroidManifest.xml`):** comprobación previa de `ConnectivityManager` (`ACCESS_NETWORK_STATE`), `2` reintentos con *backoff* exponencial (`350 ms → 800 ms`) ante microcortes y traducción 100 % al español cuando el modo avión o el cortafuegos Wi-Fi del sistema bloquean la salida DNS (eliminando cadenas técnicas en inglés como `Unable to resolve host`).

---

## [1.11.0] - 2026-12-26

Compilación `16` — Estudio de Edición Directa sobre la Página (*Tap-to-Edit*), Motor Tipográfico Nativo con Fuentes Métricas de Fábrica + Descarga Segura Google Fonts, Corrector e Imágenes Elásticas y Limpieza Material 3.

### Añadido
- **Estudio de Edición Directa sobre la Página (`DirectPageStudioDialog.kt`, `DirectStudioCanvas.kt`, `DirectStudioControls.kt`):** detecta los renglones de la hoja (en PDFs digitales vía Rust y en escaneados vía HOCR local); al tocar cualquier renglón del PDF, copia automáticamente su texto, posición, familia tipográfica, tamaño exacto en `pt`, negrita/cursiva, interlineado, color de tinta y muestrea el **tono real del papel** de fondo.
- **Motor tipográfico TrueType nativo en Rust (`pdf_truetype.rs`, `pdf_layout.rs`, `pdf_font_meta.rs`, `pdf_direct_edit.rs`):** incrusta fuentes `.ttf` reales (`/Subtype /TrueType` + `/FontFile2` + `/Widths` reales con `ttf-parser 0.25`), codifica español completo en `WinAnsiEncoding` (`áéíóúñ¿¡€«»“”`) y ajusta párrafos multilínea con interlineado (`TL`) y espaciado (`Tc`/`Tw`).
- **4 familias tipográficas métricas incluidas de fábrica (`assets/fonts/`, `PdfFontCatalogManager.kt`):** *Arimo* (métrica exacta Arial/Helvetica), *Tinos* (métrica exacta Times New Roman), *Carlito* (métrica exacta Calibri) y *Cousine* (métrica exacta Courier New), más importación de archivos `.ttf`/`.otf` locales.
- **Pasarela segura bidireccional Google Fonts bajo acción del usuario (`SecureGoogleFontGateway.kt`, `SfntFontValidator.kt`, `network_security_config.xml`):** cuando un PDF usa una fuente externa no instalada (ej. *Montserrat*, *Lora*), ofrece descargarla solo si el usuario lo solicita; impone HTTPS sin texto plano (`cleartextTrafficPermitted="false"`), lista blanca estricta (`fonts.googleapis.com` / `fonts.gstatic.com`), bloqueo de redirecciones y auditoría binaria de tablas SFNT antes de activarla.
- **Corrector elástico puro y estampado libre de imágenes sobre página (`PdfImageOverlayDialog.kt`, `stamp_image_on_pdf`):** el cuadro corrector ahora tiene tirador de esquina `⤡` para estirarse libremente en ancho y alto y permite aplicar **solo corrector** (sin obligar a escribir texto), además de una nueva herramienta para colocar y redimensionar cualquier foto, sello o logo sobre páginas existentes sin perder calidad.
- **Suite de pruebas v1.11.0 (`NextScanDirectStudioAndFontsV111Test.kt`):** valida tablas SFNT de las 4 familias de fábrica, defensa de ida y vuelta ante CSS/binarios adulterados en `SecureGoogleFontGateway`, muestreo real de papel crema, flujo *Tap-to-Edit* y guardia arquitectónica contra conexiones de red fuera de la pasarela autorizada.

### Cambiado
- **Cabecera limpia Material 3 y hoja oficial «Ajustes y acerca de» (`DocumentsLibraryScreen.kt`, `VisualEffectsDialog.kt`, `GlassTier.kt`):** debajo de «Documentos» ahora aparece únicamente el conteo limpio de archivos; la versión (`v1.11.0`), el historial de cambios, la gestión de tipografías y la apariencia adaptativa (con vocabulario limpio sin jerga técnica «Cristal/Mica») se centralizan en el icono de **Ajustes (`⚙️`)**.
- **Barra inferior del Visor HD sin iconos mudos (`PdfViewerOverlays.kt`):** eliminado el icono ambiguo de imagen junto a las flechas; la barra inferior conserva temas de lectura, botón etiquetado **«OCR»** y flechas `← →`, moviendo **«Guardar esta página como JPG»** con texto explícito al menú superior `⋮` del visor.

### Corregido
- **Codificación de tildes y eñes en anotaciones PDF (`pdf_annotate.rs`, `pdf_stamp.rs`, `pdf_truetype.rs`):** sustituida la escritura cruda de bytes UTF-8 sobre fuentes `WinAnsiEncoding` por conversión real a Windows-1252 de 1 byte para que `áéíóúÁÉÍÓÚñÑ¿¡` nunca se deformen en visores externos.

---

## [1.10.0] - 2026-12-26

Compilación `15` — Bóveda Inteligente y Resiliente: Índice OCR Local Buscable, Papelera Temporal de 30 Días y Respaldo ZIP Bidireccional Seguro.

### Añadido
- **Índice local de texto OCR y búsqueda dentro de PDFs (`VaultOcrIndexStore.kt`, `VaultOcrIndexer.kt`):** almacena texto normalizado por página en `.vault_ocr_index.json` (escritura atómica `.tmp → rename`, huella inmune a lecturas en el visor y migración automática al renombrar), permitiendo buscar en la biblioteca por título o contenido interno sin tildes ni mayúsculas.
- **Coincidencias contextuales con salto directo de página (`OcrMatchSnippetBadge`):** cuando una búsqueda coincide con texto OCR dentro de un PDF, la tarjeta muestra el fragmento hallado y el número de página, abriendo el Visor HD directamente en esa página al tocarla.
- **Papelera temporal de 30 días (`VaultTrashManager.kt`, `TrashBottomSheet`):** mover a papelera reemplaza el borrado irreversible, conservando el PDF, su carpeta y su índice OCR durante 30 días con restauración íntegra, purga automática de entradas vencidas, borrado definitivo individual y vaciado total confirmado.
- **Respaldo ZIP bidireccional seguro (`VaultBackupManager.kt`, `VaultToolsBottomSheet`):** el respaldo ZIP incluye ahora `nextscan_manifest.json` (carpetas e índice OCR, 100 % retrocompatible con ZIPs estándar) y se suma restauración vía SAF con blindaje *Zip Slip* / *Zip Bomb*, validación binaria por PDF y deduplicación por huella SHA-256 sin sobrescribir archivos existentes.
- **Suite de pruebas v1.10.0 (`NextScanVaultV110Test.kt`):** cubre índice OCR sin tildes y migración al renombrar, papelera con reloj simulado de purga a 31 días, ciclo completo exportar → restaurar ZIP con bloqueo de *Zip Slip* y flujo UI Compose en `360 dp`.

### Cambiado
- **Hoja unificada «Bóveda y respaldo local» (`VaultToolsBottomSheet`):** concentra exportación ZIP, restauración ZIP, indexación OCR de pendientes y acceso a la papelera bajo un solo icono de cabecera para mantener limpia la ergonomía en `360 dp`, además de mostrar una píldora rápida `Papelera (N)` cuando existen elementos recuperables.
- **Modularización del coordinador de biblioteca (`VaultLibraryOperations.kt`):** extrae las tareas asíncronas de bóveda fuera de `NextScanViewModel.kt` para mantener todos los archivos fuente holgadamente debajo del límite arquitectónico de `400` líneas.

---

## [1.9.0] - 2026-12-26

Compilación `14` — Skin Adaptativo «Mica / Cristal» con Haze `1.7.3`, Detección Inteligente por Hardware/Batería y Selector de Apariencia.

### Añadido
- **Motor determinista de capacidades visuales (`GlassTier.kt`, `GlassCapabilityDetector.kt`, `VisualEffectsPreferences.kt`):** evalúa en arranque y `onResume` la versión de Android, RAM, batería/cargador, ahorro de energía y escala de animaciones del sistema sin procesos en segundo plano ni temporizadores, explicando el motivo en español claro.
- **Tokens Mica / Cristal calibrados a WCAG 2.1 AA (`NextScanGlassTokens.kt`, `NextScanGlass.kt`):** paleta ambiental estilo Windows 11 Mica en modo oscuro y claro con contraste `≥ 4.5:1` verificado incluso cuando una hoja PDF blanca pasa detrás de un panel translúcido.
- **Selector «Apariencia / Efectos visuales» (`VisualEffectsDialog.kt`):** accesible desde la píldora compacta junto a `v1.9.0 • Cambios` en Documentos con las opciones *Automático*, *Cristal (Mica GPU)*, *Ligero (sin desenfoque)* y *Plano clásico*.
- **Suite de pruebas exigentes (`GlassSkinStandardsTest.kt`):** verifica la tabla completa de decisiones de hardware/batería, contraste matemático WCAG 2.1 AA en el peor escenario, persistencia con recuperación ante datos corruptos y objetivos táctiles `≥ 48 dp`.

### Cambiado
- **Desenfoque GPU real (`dev.chrisbanes.haze:haze:1.7.3`, Apache-2.0):** aplicado en las cápsulas flotantes del Visor HD (polaridad oscura fija para legibilidad en tema claro), cabecera y barra flotante del Editor PDF y tarjetas/buscador de Documentos sobre el fondo ambiental Mica.
- **Regla estricta de zonas:** los `ModalBottomSheet` y controles del Escáner (`SurfaceView`) usan acabado Mica ligero sin desenfoque costoso, mientras las hojas PDF, miniaturas, recorte de 4 esquinas, área de firma y lupa permanecen 100 % planos y nítidos.

---

## [1.8.0] - 2026-12-26

Compilación `13` — Ergonomía Táctil con Manija Desplazada, Resaltador Elástico Multi-trazo, Firma Bézier HD + Foto, Inserción de Imagen sin Pérdida, Edge-to-Edge M3 e Historial Navegable.

### Añadido
- **Manija desplazada de precisión + Lupa circular HD (`PrecisionPlacementHandle.kt`):** botón de agarre separado `46 dp` debajo del objeto y lupa `2.4×` sobre miniatura de `1080 px` en *Escribir / Corrector*, *Resaltar texto* y *Ubicar firma*, evitando que el dedo tape el renglón donde se coloca el elemento.
- **Resaltador elástico y multi-trazo (`PdfHighlightDialog.kt` + `add_highlights_batch_on_pdf` en Rust):** tirador de esquina `⤡` para estirar libremente ancho y alto, atajos rápidos (*Palabra*, *1 línea*, *3 líneas*, *Párrafo*) y botón *«+ Fijar y otro»* para aplicar múltiples resaltados en una sola operación atómica.
- **Importación de foto de firma en papel (`SignatureInkProcessor.kt`):** plan B ante pantallas táctiles dañadas; convierte cualquier foto de una firma sobre papel blanco en un PNG transparente HD recortado automáticamente.
- **Inserción directa de imagen en el Editor con resolución original (`AppendPagesDialog.kt`, `LocalMultiPagePdfCompiler.kt`):** permite anexar imágenes desde Galería eligiendo el tamaño en la hoja A4 (*100 % Completa*, *Con margen*, *Mediana 68 %*, *Compacta 45 %*) e incrustando el JPEG original hasta `4096 px` sin recodificar ni perder nitidez.
- **Visor local de Historial de Versiones (`ChangelogHistoryDialog.kt`):** accesible desde la píldora `v1.8.0` en la cabecera de Documentos para consultar cualquier versión o parche anterior sin conexión.

### Cambiado
- **Firma manuscrita caligráfica HD (`SignatureInkProcessor.kt`, `SignaturePadDialog.kt`):** sustituidos los trazos rectos (`lineTo` a `640 px`) por curvas suaves de Bézier cuadráticas (`quadraticTo`) con línea guía base, botón *Deshacer trazo*, recorte automático al contorno de la tinta a `1400 px` y texto claro *«Siguiente: ubicar firma en la hoja →»*.
- **Altura calibrada del resaltador:** reducida la altura inicial de `4.5 %` (`38 pt`, que cubría más de dos renglones) a `1.9 %` (`~16 pt`, equivalente exacto a 1 renglón estándar).
- **Reestructuración oficial de `CHANGELOG.md`:** adoptado el formato *Keep a Changelog 1.1.0* con índice navegable y enlaces GitHub `compare` entre todas las etiquetas.

### Corregido
- **Elementos tapados por la barra de navegación de 3 botones (`EditorToolsBottomSheet.kt`, `DocumentLibraryComponents.kt`):** activado `skipPartiallyExpanded = true` y espaciador interno `WindowInsets.navigationBars` al final del scroll para que *Limpiar metadatos* y *Eliminar* queden siempre visibles y clicables.
- **Protección `systemBarsPadding` + `imePadding` en diálogos a pantalla completa:** aplicada en *Firma*, *Escribir/Corrector*, *Resaltar*, *Vista previa* y *Recorte de 4 esquinas*.
- **Flechas `←` y `→` recortadas en la barra inferior del Visor HD (`PdfViewerOverlays.kt`):** rediseñados los controles en orbes compactos de `36 dp` para que *Normal/Noche/Sepia*, *OCR*, *JPG* y las flechas quepan completos en pantallas desde `320 dp`.
- **Palabras partidas y dobles espacios al extraer texto digital (`pdf_text.rs`):** nuevo motor posicional con matrices afines `(X, Y)` que une sílabas del mismo renglón separadas por bloques `BT..ET` y limpia espacios repetidos de textos justificados.

---

## [1.7.0] - 2026-12-26

Compilación `12` — OCR Español Integrado, Menús BottomSheet, Fecha/Hora Exacta y Cámara Adaptativa.

### Añadido
- **Diccionario OCR español offline de fábrica (`spa.traineddata`):** incluido modelo oficial *tessdata_fast* (Apache-2.0) en `assets/tessdata/` junto con extracción directa en Rust (`pdf_text.rs`) para PDFs digitales.
- **Hoja en blanco A4 en el Editor (`build_blank_a4_pdf`):** opción para anexar páginas limpias donde escribir o firmar.
- **Perfil adaptativo de cámara (`CameraHardwareProfile.kt`):** inspección oficial de `CameraCharacteristics` para activar `CAPTURE_MODE_MAXIMIZE_QUALITY` en sensores de alta resolución con enfoque continuo.
- **Fecha y hora de actividad (`DocumentTimeFormatter.kt`):** muestra `Hoy HH:mm`, `Ayer HH:mm` o `d MMM HH:mm` en cada documento y lo sube al tope al abrirlo o editarlo.

### Cambiado
- **Menús modernos `ModalBottomSheet`:** reemplazados los `DropdownMenu` grises cuadrados (`⋮`) del Editor PDF y la Biblioteca por paneles inferiores redondeados con categorías e iconos claros, y simplificado el icono de editar del visor a un lápiz (`Icons.Rounded.Edit`).
- **Cabecera limpia en Documentos:** retirado el texto redundante `• 100 % local`.

---

## [1.6.4] - 2026-12-26

Compilación `11` — Parche Raíz de Compatibilidad AndroidX Fragment.

### Corregido
- **Cierre inesperado (`IllegalArgumentException: Can only use lower 16 bits for requestCode`) en todos los selectores y permisos:** fijada explícitamente `androidx.fragment:fragment-ktx:1.8.6` para sustituir `fragment:1.1.0` arrastrada transitivamente por `androidx.biometric:1.1.0` frente a `activity-compose:1.13.1`.

---

## [1.6.3] - 2026-12-26

Compilación `10` — Contraste en Modo Oscuro, Respaldo Directo a Descargas y Selector Universal.

### Añadido
- **Exportación directa a `Descargas/NextScan/` (`PublicDownloadsExporter.kt`):** respaldo automático vía `MediaStore.Downloads` cuando el teléfono no dispone del selector `CreateDocument` (`DocumentsUI`).
- **Selector universal `*/*` de respaldo:** permite importar PDFs desde gestores de archivos de terceros que no anuncian `application/pdf`, validando siempre la firma real del archivo.

### Corregido
- **Título «Documentos» oscuro sobre fondo grafito:** provisto `LocalContentColor = MaterialTheme.colorScheme.onBackground` en `NextScanLiquidBackdrop`.

---

## [1.6.2] - 2026-12-26

Compilación `9` — Estabilidad de Selectores SAF y Biometría Automática.

### Cambiado
- **Salto automático del lector de huella al abrir (`BiometricLockHelper.kt`, `MainActivity.kt`):** en Android 11+ invoca `android.hardware.biometrics.BiometricPrompt` nativo automáticamente en `onResume`, dejando el botón en pantalla como plan B para rostro o PIN.

### Corregido
- **Respaldo en cascada para lanzadores SAF/Galería (`NextScanRootScreen.kt`):** protección `runCatching` y supresión de rebloqueo biométrico temporal mientras el usuario elige un archivo del sistema.

---

## [1.6.1] - 2026-12-26

Compilación `8` — Escudo Estricto de E/S, Colas Serializadas y Versionado Aislado.

### Añadido
- **Fuente única de versión (`version.properties`):** sincronizada automáticamente con `app/build.gradle.kts`, `Cargo.toml` y `CHANGELOG.md`.
- **Colas FIFO sin pérdidas (`MAX_QUEUED_TASKS = 8`):** importación multiarchivo (`OpenMultipleDocuments`, `PickMultipleVisualMedia`) y cola de intents recibidos mientras la bóveda está bloqueada.

### Seguridad
- **Escudo lineal `O(n)` de entradas y salidas (`DocumentSecurityValidator.kt`):** validación post-escritura `%PDF-`/`%%EOF`, bloqueo de PDFs con `/JavaScript`, `/JS`, `#XX`, `/Launch`, `/RichMedia`, `/XFA`, `/Encrypt` y validación de dimensiones de imágenes (`≤ 12 000 px`, `≤ 64 MP`).

---

## [1.6.0] - 2026-12-26

Compilación `7` — Suite Pro Offline: Alineación 16 KB, Carpetas, Biometría, Visión en Vivo y Modo Libro.

### Añadido
- **Carpetas locales, ordenación, renombrado atómico y respaldo ZIP en *streaming*** (`VaultMetadataStore.kt`).
- **Compresión de PDFs existentes (`pdf_compress.rs`)** e **historial Deshacer / Rehacer de 20 pasos** en el Editor PDF.
- **Detección de bordes en vivo a 4 fps + Autocaptura (`live_scan.rs`)**, **Modo Libro (2 páginas por foto)**, normalización **EXIF** y **bloqueo biométrico local** con `FLAG_SECURE`.
- **Alineación ELF de 16 KB (`0x4000`)** para Android 15+.

---

## [1.5.0] - 2026-12-26

Compilación `6` — Concurrencia Controlada y Compilación PDF en *Streaming*.

### Añadido
- **Planificador anti-saturación (`ProcessingScheduler.kt`, `MemoryGuard.kt`):** control de paralelismo por semáforos y respiros térmicos en equipos con poca RAM.
- **Compilador PDF multipágina en *streaming* (`LocalMultiPagePdfCompiler.kt`)** y proyección exacta `1:1` (`PageBoundsMath.kt`).

---

## [1.4.0] - 2026-12-26

Compilación `5` — Anotaciones Vectoriales PDF, Cámara Inmersiva e Integración Android.

### Añadido
- **Anotaciones vectoriales en Rust (`pdf_annotate.rs`):** texto con corrector blanco, resaltador translúcido, marca de agua diagonal y numeración `1 / N`.
- **Cámara a pantalla completa (`100 %`)**, exportación de hojas a JPG, impresión nativa `PrintManager`, apertura directa `ACTION_VIEW`/`ACTION_SEND_MULTIPLE` y nuevo Adaptive Icon vectorial.

---

## [1.3.0] - 2026-12-26

Compilación `4` — Estándar Visual *Content-First*.

### Cambiado
- **Paleta neutra grafito OLED (`#0B0B0D`) / blanco humo (`#F4F4F6`) + Azul Zafiro (`#0A84FF`)**, apertura directa en Documentos con FAB único *Escanear* y barra contextual flotante única en el Editor PDF.

---

## [1.2.0] - 2026-12-26

Compilación `3` — Miniaturas Reales `ARGB_8888` y Visor HD con `HorizontalPager`.

### Añadido
- **Visor PDF HD con desplazamiento lateral (`HorizontalPager`)**, pellizco `1×–5×`, doble toque `1× ↔ 2.5×` y modos *Normal / Noche / Sepia*.

### Corregido
- **Miniaturas PDF en blanco en dispositivos reales:** migrado `PdfThumbnailLoader` de `RGB_565` a `ARGB_8888`.

---

## [1.1.0] - 2026-12-26

Compilación `2` — Recorte de 4 Esquinas, Firma Vectorial y Diseño Responsivo.

### Añadido
- **Recorte interactivo de 4 esquinas con lupa (`CropQuadOverlay.kt`)**, **firma manuscrita PNG transparente (`pdf_stamp.rs`)**, **extracción de rangos**, perfiles `< 2 MB` y soporte `NavigationRail` para tablets.

### Corregido
- **Fuga `BufferQueue` en CameraX:** desvinculación determinista `unbindAll()` en `onDispose`.

---

## [1.0.0] - 2026-12-26

Compilación `1` — Lanzamiento Inicial Open-Source (`GPL-3.0`).

### Añadido
- **Motor óptico y estructural PDF 100 % local en Rust (`nextscan-core`, `lopdf`)**: homografía de 4 puntos, filtro *Realce Pro*, binarización *Sauvola*, Modo Cédula A4, unión, rotación, reordenamiento y limpieza de metadatos.
- **Aplicación Android nativa en Kotlin + Jetpack Compose Material 3** sin permisos de red ni rastreadores.

[2.0.2]: https://github.com/sthanfv/NextScan/compare/v2.0.1...v2.0.2
[2.0.1]: https://github.com/sthanfv/NextScan/compare/v2.0.0...v2.0.1
[2.0.0]: https://github.com/sthanfv/NextScan/compare/v1.17.2...v2.0.0
[1.17.2]: https://github.com/sthanfv/NextScan/compare/v1.17.1...v1.17.2
[1.17.1]: https://github.com/sthanfv/NextScan/compare/v1.17.0...v1.17.1
[1.17.0]: https://github.com/sthanfv/NextScan/compare/v1.16.0...v1.17.0
[1.16.0]: https://github.com/sthanfv/NextScan/compare/v1.15.0...v1.16.0
[1.15.0]: https://github.com/sthanfv/NextScan/compare/v1.14.0...v1.15.0
[1.14.0]: https://github.com/sthanfv/NextScan/compare/v1.13.0...v1.14.0
[1.13.0]: https://github.com/sthanfv/NextScan/compare/v1.12.0...v1.13.0
[1.12.0]: https://github.com/sthanfv/NextScan/compare/v1.11.0...v1.12.0
[1.11.0]: https://github.com/sthanfv/NextScan/compare/v1.10.0...v1.11.0
[1.10.0]: https://github.com/sthanfv/NextScan/compare/v1.8.0...v1.10.0
[1.9.0]: https://github.com/sthanfv/NextScan/commit/c9640c3
[1.8.0]: https://github.com/sthanfv/NextScan/compare/v1.7.0...v1.8.0
[1.7.0]: https://github.com/sthanfv/NextScan/compare/v1.6.4...v1.7.0
[1.6.4]: https://github.com/sthanfv/NextScan/compare/v1.6.3...v1.6.4
[1.6.3]: https://github.com/sthanfv/NextScan/compare/v1.6.2...v1.6.3
[1.6.2]: https://github.com/sthanfv/NextScan/compare/v1.6.1...v1.6.2
[1.6.1]: https://github.com/sthanfv/NextScan/compare/v1.4.0...v1.6.1
[1.6.0]: https://github.com/sthanfv/NextScan/commit/1ea242e
[1.5.0]: https://github.com/sthanfv/NextScan/commit/1ea242e
[1.4.0]: https://github.com/sthanfv/NextScan/compare/v1.3.0...v1.4.0
[1.3.0]: https://github.com/sthanfv/NextScan/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/sthanfv/NextScan/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/sthanfv/NextScan/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/sthanfv/NextScan/releases/tag/v1.0.0
