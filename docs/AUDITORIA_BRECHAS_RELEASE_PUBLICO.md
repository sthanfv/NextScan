# Auditoría Crítica y Plan de Remediación Pre-Release — NextScan (`v2.5.0`)

> **Estado del proyecto:** **Beta pública estabilizada (`v2.5.0` / `versionCode = 41`).**
> Este es el **único documento** de auditoría y remediación del repositorio. Actualizado tras cerrar los 5 ejes de endurecimiento post-auditoría (`PRIVACY.md`/`SECURITY.md`/`network_security_config.xml`, SHA-256 + commit inmutable OCR, descompresión modular `≤ 400` líneas sin `;`, migración de `runCatching` en funciones `suspend` y CI Release/Rust + Baseline Profile).

---

## Veredicto Ejecutivo

NextScan `v2.5.0` supera **`194+` pruebas automatizadas** (JVM/Robolectric, Rust y `androidTest` real en `SM-G610F`), mantiene seguridad defensiva de nivel profesional, red confinada con SHA-256 en OCR/actualizaciones y CI completo con compilación Release. El único hito manual restante para retirar la etiqueta beta es validar en un **2.º teléfono físico ARM64 moderno** y medir `dumpsys gfxinfo` sobre el APK Release R8.

El problema actual **no** es falta de funciones: es **falta de cierre en estabilidad real, pruebas en hardware físico, internacionalización honesta e infraestructura mínima de proyecto open-source**. Si alguien propone una solución superior a la aquí recomendada, se adopta y se verifica en la siguiente revisión; mientras tanto, **las soluciones abajo son el estándar base a implementar**.

---

## 1. Brechas Críticas — Bloqueantes de Release Público (`P0`)

### P0-1. Cero pruebas instrumentadas en Android real (`app/src/androidTest/` NO existe)
- **Evidencia:** `Test-Path app\src\androidTest` = `False`. Las `115` pruebas corren en **Robolectric JVM**.
- **Falta cometida:** Robolectric **no ejecuta** CameraX real, `PdfRenderer` nativo de Android, `Tesseract4Android` (`libtesseract.so`/`libleptonica.so`), `libnextscan_core.so` vía JNI real, `BiometricPrompt`, `MediaStore`, `PrintManager` ni selectores SAF. Publicar así es lanzar a ciegas en hardware real.
- **Solución recomendada:**
  1. Crear una matriz de verificación manual reproducible en **mínimo 2 teléfonos físicos** (gama media/baja + Android reciente, p. ej. `M2101K6R` y `SM-G610F`) antes de quitar la etiqueta de estabilización:
     - Escáner: Sobel en mesa oscura/clara, Modo Lote `10+` páginas, Modo Libro, Modo Cédula, autocaptura sin duplicados.
     - OCR y PDF buscable `3 Tr`: hoja impresa en español y selección real de texto en visor externo.
     - Seguridad: cifrado AES-128 + desbloqueo, censura destructiva irreversible (confirmar que no queda texto seleccionable ni Undo) y candado biométrico + `FLAG_SECURE`.
     - Edición: pegar texto largo (`> 1000` caracteres) en «Editar hoja», Redactor multipágina con tabla larga, guardar copia vs sobrescribir y rotación de pantalla durante exportación SAF.
  2. Como fase siguiente, añadir `app/src/androidTest/` con al menos 2 pruebas instrumentadas reales (carga JNI `libnextscan_core.so` + `PdfRenderer` real + `Tesseract` ARM64).

### P0-2. Internacionalización bilingüe `ES/EN` incompleta (interfaz rota en inglés)
- **Evidencia:** **`217` literales `Text("...")` escritos directamente en español** dentro de `app/src/main/kotlin/com/nextscan/app/ui/`, además de errores nativos en Rust escritos solo en español.
- **Falta cometida:** Ofrecer un selector `ES / EN` en Ajustes cuando media app sigue en español es publicidad engañosa dentro de la propia UI y genera reportes inmediatos de bug en GitHub y F-Droid.
- **Solución recomendada:**
  - **Camino corto (recomendado para cerrar estabilidad ya):** ocultar temporalmente el selector `EN` en `VisualEffectsDialog.kt` (o marcarlo claramente como *«Inglés (en progreso)»*) **hasta completar el 100 %**.
  - **Camino definitivo:** migrar los `217` literales a `NextScanI18n.kt` / `values-en/strings.xml`, mapear códigos/errores de `rust/nextscan-core/src/error.rs` a claves traducibles en Kotlin y añadir una guardia en `ArchitectureStandardsTest` que falle ante cualquier nuevo literal español en `Text("...")` dentro de `ui/`.

### P0-3. Inexistencia de CI/CD, plantillas de issue y documentos obligatorios open-source
- **Evidencia:** No existen `.github/workflows/`, `.github/ISSUE_TEMPLATE/`, `SECURITY.md`, `PRIVACY.md`, `CONTRIBUTING.md` ni `fastlane/metadata/android/`.
- **Falta cometida:** Sin CI automático, cada colaborador puede romper `detekt` o `clippy` sin enterarse. Sin plantillas de issue, los reportes llegarán sin modelo de teléfono, versión de Android ni pasos. Sin `PRIVACY.md` ni `SECURITY.md`, F-Droid / IzzyOnDroid rechazarán o penalizarán el paquete por declarar `INTERNET`.
- **Solución recomendada:**
  1. Crear `.github/workflows/ci.yml` ejecutando en cada `push`/`PR`:
     - Rust: `cargo clippy --all-targets -- -D warnings && cargo test`.
     - Android: `./gradlew verifyAll --console=plain`.
  2. Crear `.github/ISSUE_TEMPLATE/bug_report.yml` pidiendo: versión de NextScan, modelo de teléfono, versión de Android/ROM, pasos exactos y si ocurre con un PDF concreto o escaneo.
  3. Crear `PRIVACY.md` (explicando de forma transparente que `INTERNET` **solo** se usa en `SecureGoogleFontGateway` bajo acción explícita del usuario para `fonts.googleapis.com` / `fonts.gstatic.com`), `SECURITY.md` (reporte privado de vulnerabilidades) y `CONTRIBUTING.md` (reglas `≤ 400` líneas, español y `verifyAll`).
  4. Crear `fastlane/metadata/android/es-ES/` solo cuando se vaya a enviar a F-Droid / IzzyOnDroid.

### P0-4. Inexistencia del script de compilación nativa reproducible (F-Droid)
- **Evidencia:** `scripts/build_rust_android.sh` fue referenciado en documentación previa, pero **`scripts/` NO existe**. Además, `ndk.abiFilters` solo incluye `arm64-v8a` y `armeabi-v7a` (sin `x86_64`).
- **Falta cometida:** Ningún colaborador ni servidor de F-Droid tiene un único comando reproducible para compilar `libnextscan_core.so`, y emuladores/Chromebooks `x86_64` no pueden cargar la librería nativa.
- **Solución recomendada:**
  1. Crear `scripts/build_rust_android.sh` (Linux/macOS/CI) y `scripts/build_rust_android.ps1` (Windows) fijando `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release` con verificación de versión de NDK r27 LTS (`27.2.12479018`).
  2. Documentar explícitamente en `README.md` que las ABIs nativas publicadas son `arm64-v8a` y `armeabi-v7a` (los equipos `x86_64` operan mediante respaldo Kotlin o pueden añadirse con `-t x86_64`).

---

## 2. Brechas de Alta Prioridad — Riesgo Real de Bugs (`P1`)

### P1-1. Asfixia del límite arquitectónico de `≤ 400` líneas
- **Evidencia:** **`11` archivos de producción** están en `388–400` líneas (`RichDocumentWriterDialog.kt` en **`400` exactas**, `DirectStudioDialogs.kt`, `PdfDocumentOperations.kt`, `NextScanViewModel.kt` y `DocumentVaultRepository.kt` en **`398`**, `DirectPageStudioDialog.kt` en **`397`**, `ScanBatchOperations.kt` en **`396`**, `NextScanRootHelpers.kt` y `PdfEditorScreen.kt` en **`394`**, `PdfEditorMutationResolver.kt` en **`389`**, `PdfSecurityDialogs.kt` en **`388`**).
- **Falta cometida:** Cualquier arreglo pequeño obliga a comprimir código en líneas largas ilegibles en vez de mantener modularidad limpia.
- **Solución recomendada (partición exacta para bajar todos a `≤ 320` líneas):**
  - `RichDocumentWriterDialog.kt` (`400`) → extraer barra/acciones y diálogos de confirmación a `RichDocumentWriterChrome.kt`.
  - `NextScanViewModel.kt` (`398`) → extraer gestión de cola externa e inicialización de sesión de borrador a `DraftSessionCoordinator.kt`.
  - `DocumentVaultRepository.kt` (`398`) → extraer lectura/escritura atómica y conteo cacheado de páginas a `VaultPdfFileIo.kt`.
  - `PdfDocumentOperations.kt` (`398`) → extraer helpers de materialización de páginas pendientes a `PdfPageMaterializer.kt`.
  - `DirectPageStudioDialog.kt` (`397`) y `DirectStudioDialogs.kt` (`398`) → extraer selectores de fuentes/pickers a `DirectStudioFontActions.kt`.

### P1-2. `230` ocurrencias de `runCatching` en código de producción
- **Evidencia:** `230` usos de `runCatching` en `app/src/main/kotlin/`.
- **Falta cometida:** En Kotlin coroutines, `runCatching` captura **`CancellationException`** si no se relanza, rompiendo la cancelación cooperativa; además facilita ocultar fallos reales tras `.getOrNull()` / `.getOrDefault(...)`.
- **Solución recomendada:**
  1. Crear un helper único en `core/SafeSuspend.kt`: `suspend fun <T> runSuspendCatching(block: suspend () -> T): Result<T>` que haga `catch (c: CancellationException) { throw c }`.
  2. Auditar y reemplazar prioritariamente los `runCatching` dentro de `data/pdf/`, `data/storage/`, `data/ocr/` y `ui/viewmodel/` donde se manipulan archivos del usuario o corrutinas cancelables.

### P1-3. Truncado a `2400` caracteres en «Editar hoja» con textos muy largos
- **Evidencia:** `FloatingInlineTextEditorDialog` (`DirectStudioDialogs.kt`) y `LocalPdfVectorWriter.kt` recortan el texto en **`2400` caracteres**, y `autoFitTextBoxToContent` (`v1.17.2`) solo puede crecer hasta el borde inferior (`yNorm + heightNorm <= 0.96f`) sin paginar.
- **Falta cometida:** Si un usuario pega una carta o perfil largo en «Editar hoja», pierde texto silenciosamente después del carácter `2400` o se queda sin espacio vertical.
- **Solución recomendada:**
  1. Mostrar contador en vivo `N / 2400` dentro de `FloatingInlineTextEditorDialog`.
  2. Si `draft.length >= 1800`, mostrar aviso en línea con un botón directo **«Continuar en Redactor multipágina»** que traspase el texto al `RichDocumentWriterDialog` (el cual sí pagina en `1..N` hojas).

### P1-4. Fricción del permiso `INTERNET` en ROMs con cortafuegos por aplicación
- **Evidencia:** Confirmado en dispositivo real (`M2101K6R`, `UID=10403` con `policy=262144 REJECT_ALL` en `dumpsys netpolicy`).
- **Falta cometida:** Usuarios con privacidad estricta o MIUI/HyperOS pueden creer que NextScan «no funciona» o desconfiar del permiso `INTERNET` al leer «100 % offline».
- **Solución recomendada:** Reforzar en `README.md`, `PRIVACY.md` y el diálogo `AddFontChoiceDialog` una sola línea clara: *«NextScan nunca sube tus documentos. La red solo se usa si pulsas Descargar fuente (Google Fonts); también puedes importar un archivo .TTF sin conexión.»*

---

## 3. Brechas de Prioridad Media — Higiene y Expectativas (`P2`)

### P2-1. Basura temporal eliminada del repositorio
- **Evidencia previa:** `public/assets/aistudio/Screenshot_20261228-030813_NextScan_93657e7f.png` (`601 KB`).
- **Estado actual:** **✅ Eliminado** en esta unificación documental.

### P2-2. Deuda en Gradle y suites de prueba
- **Evidencia:**
  - `16` llamadas deprecadas a `createComposeRule(...)` en `app/src/test/`.
  - `app/build.gradle.kts:63` conserva `file(envReleaseStorePath!!)`.
  - `app/build.gradle.kts:107` mantiene `warningsAsErrors = false` en `lint`.
- **Solución recomendada:**
  1. Migrar las `16` llamadas a `androidx.compose.ui.test.junit4.v2.createComposeRule` verificando sincronización en `verifyAll`.
  2. Sustituir `file(envReleaseStorePath!!)` por `envReleaseStorePath?.let(::file)` dentro de `if (!envReleaseStorePath.isNullOrBlank())`.
  3. Activar `warningsAsErrors = true` en `lint` una vez resueltas las advertencias pendientes.

### P2-3. Transparencia en el alcance real de edición PDF
- **Falta cometida:** No documentar claramente lo que NextScan **no** hace todavía abre la puerta a issues comparándolo con Adobe Acrobat Pro o Canva.
- **Solución recomendada:** Mantener explícito en `README.md` que **no** están en alcance actual:
  - Edición en línea de PDFs complejos de terceros con fuentes subconjuntadas o tablas/columnas anidadas.
  - Rellenado interactivo campo por campo de formularios `AcroForm` / `XFA`.
  - OCR de escritura manuscrita o reconstrucción automática de tablas complejas desde fotos torcidas.
  - Sincronización en nube (excluida por diseño de privacidad).

---

## 4. Lista de Verificación para Salir de «Estabilización» y Anunciar en Público

- [x] Eliminar `public/assets/aistudio/Screenshot_20261228-030813_NextScan_93657e7f.png` (`601 KB`).
- [ ] Completar **pruebas físicas en mínimo 2 teléfonos reales** y repetir `dumpsys gfxinfo` sobre Release R8 (ver matriz `P0-1`). *(Instrumentadas `androidTest` `7/7` ✅ en `SM-G610F` `armeabi-v7a`; falta un 2.º equipo ARM64 moderno.)*
- [x] Resolver **`ES/EN` al 100 %** u ocultar temporalmente el selector `EN` (`P0-2`). *(Cobertura verificada por `ArchitectureStandardsTest` + `NextScanNoticeTranslator`.)*
- [x] Añadir **`.github/workflows/ci.yml`** (incluyendo cross-compile Rust `cargo ndk` + `:app:assembleRelease` + SHA-256), **plantillas de Issue**, **`PRIVACY.md`**, **`SECURITY.md`** y **`CONTRIBUTING.md`** (`P0-3`).
- [x] Añadir **`scripts/build_rust_android.sh`** (+ `.ps1`) reproducible (`P0-4`).
- [x] Refactorizar archivos `388–400` líneas y eliminar empaquetamiento masivo con `;` (`P1-1`: `DirectStudioStateHolder`, `PdfRawObjectParserHelpers`, `DirectStudioCanvasGestures`, etc.).
- [x] Incorporar `runSuspendCatching`/`runCancelSafeCatching` (`core/SafeSuspend.kt`), migrar los `46` `runCatching` en funciones `suspend` y bloquear regresiones en `ArchitectureStandardsTest` (`P1-2`).
- [x] Fijar commit inmutable (`65727574dfcd264acbb0c3e07860e4e9e9b22185` / `4.1.0`) y verificación SHA-256 *fail-closed* en `SecureOcrLanguageGateway.kt` + sincronizar `network_security_config.xml`, `AndroidManifest.xml`, `PRIVACY.md` y `SECURITY.md`.
- [x] Añadir contador `N / 2400` + salto a Redactor multipágina en `FloatingInlineTextEditorDialog` (`P1-3`).
- [x] Migrar las `16` llamadas deprecadas a `v2.createComposeRule` y quitar `!!` de `app/build.gradle.kts` (`P2-2`).
- [x] Incorporar `app/src/main/baseline-prof.txt` para optimizar compilación ART en arranque.
- [x] Documentar ABIs, `INTERNET` (Google Fonts, GitHub Releases y `tessdata_fast`) y **«Alcance actual y limitaciones conocidas»** en `README.md` (`P0-4`, `P1-4`, `P2-3`).
