# Auditoría Crítica de Brechas para Lanzamiento Público — NextScan (`v2.0.1`)

> **Propósito de este documento:** Este informe **no celebra lo que ya funciona**; señala de forma directa, cruda y con evidencia verificada del repositorio (`C:\workspace\NextScan`, commit `c7471df`) cada deficiencia, incoherencia, deuda oculta y riesgo real que expondrá al proyecto a reportes evitables si se libera hoy al público general en **GitHub, F-Droid o IzzyOnDroid**.

---

## Veredicto Ejecutivo

NextScan `v2.0.1` tiene un núcleo técnico notable (`115/115` pruebas JVM/Robolectric + `13/13` pruebas Rust + R8 Full Mode + seguridad avanzada `H-01`–`H-12`), **pero todavía NO está listo para una liberación pública masiva sin fricción**.

El problema actual no es falta de funcionalidades: es **falta de disciplina de cierre, verificación en hardware real, internacionalización honesta e infraestructura mínima de proyecto open-source**. Si se publica hoy en estado `v2.0.1`, los usuarios reales reportarán errores que **pudieron evitarse antes de abrir el repositorio al público**.

---

## 1. Brechas Críticas — Bloqueantes de Release Público (`P0`)

### P0-1. Cero pruebas instrumentadas en Android real (`app/src/androidTest/` NO existe)
- **Evidencia:** `Test-Path app\src\androidTest` = `False`. El `100 %` de las `115` pruebas corren en **Robolectric JVM**.
- **Por qué es grave:** Robolectric **no ejecuta** ninguno de los subsistemas más críticos y propensos a fallar de NextScan:
  - CameraX real, enfoque táctil, rotación de planos YUV y autocaptura en múltiples fabricantes (Samsung, Xiaomi/MIUI/HyperOS, Motorola, Pixel).
  - `PdfRenderer` nativo de Android con PDFs reales de bancos, juzgados, facturas electrónicas y archivos pesados.
  - `Tesseract4Android` (`libtesseract.so` / `libleptonica.so`) real sobre `arm64-v8a` y `armeabi-v7a` bajo presión de RAM.
  - `libnextscan_core.so` real cruzando la frontera JNI en Android (solo se prueba en `cargo test` sobre Windows/desktop y mediante respaldo Kotlin en Robolectric).
  - `BiometricPrompt` real, `MediaStore` real, `PrintManager` real y selectores SAF reales.
- **Criterio de cierre:** Ejecutar y documentar una matriz manual/instrumentada en **mínimo 2 dispositivos físicos distintos** (gama media/baja + Android reciente) cubriendo captura en lote, Sobel, PDF buscable `3 Tr`, cifrado/desbloqueo AES-128, censura destructiva, edición de textos largos y rotación de pantalla.

### P0-2. Internacionalización bilingüe `ES/EN` incompleta (publicidad engañosa en UI)
- **Evidencia:** Existen **`217` literales `Text("...")` escritos directamente en español** dentro de `app/src/main/kotlin/com/nextscan/app/ui/`.
- **Por qué es grave:** NextScan ya ofrece un selector de idioma **Español / Inglés** en Ajustes (`v2.0.0`). Cuando un usuario en inglés active `EN`, se encontrará con una interfaz **híbrida roto-bilingüe** (mitad inglés, mitad español), y los errores nativos de Rust siguen escritos en español fijo. En GitHub/F-Droid esto se reporta de inmediato como bug de funcionalidad rota.
- **Criterio de cierre:** O se extraen todos los textos visibles a `NextScanI18n.kt` / `strings.xml` (`values/` + `values-en/`) con una prueba automática que impida literales visibles fuera de i18n, **o se desactiva temporalmente el selector `EN`** hasta completarlo al 100 %.

### P0-3. Inexistencia de CI/CD, plantillas de reporte y documentos legales de proyecto público
- **Evidencia:** No existen:
  - `.github/workflows/` (compilación y validación automática por commit/PR).
  - `.github/ISSUE_TEMPLATE/` ni `.github/PULL_REQUEST_TEMPLATE.md`.
  - `SECURITY.md` (canal responsable para reportar vulnerabilidades en una app que maneja cédulas y cifrado).
  - `PRIVACY.md` (política clara que explique qué hace `android.permission.INTERNET` en el manifiesto).
  - `CONTRIBUTING.md`.
  - `fastlane/metadata/android/` (metadatos, descripciones y capturas obligatorias para F-Droid / IzzyOnDroid).
- **Por qué es grave:** Los usuarios que encuentren fallas abrirán issues sin modelo de teléfono, versión de Android ni pasos de reproducción, y los mantenedores de F-Droid rechazarán la entrada o marcarán *Anti-Features* por falta de `PRIVACY.md` y metadatos reproducibles.
- **Criterio de cierre:** Crear `.github/workflows/ci.yml`, plantillas de issue/bug/feature, `SECURITY.md`, `PRIVACY.md` y `CONTRIBUTING.md`.

### P0-4. Inconsistencia en la compilación nativa reproducible (F-Droid)
- **Evidencia:** `MEMORY.md` llegó a referenciar `./scripts/build_rust_android.sh`, pero **`scripts/` no existe** (`Test-Path scripts` = `False`). Además, `ndk.abiFilters` solo compila `arm64-v8a` y `armeabi-v7a` (sin `x86_64`).
- **Por qué es grave:** Un tercero que clone el repositorio esperando reproducir el APK no tiene un script oficial único que fije targets, NDK y `cargo-ndk`. Y quienes usen Chromebooks o emuladores `x86_64` no podrán cargar `libnextscan_core.so`.
- **Criterio de cierre:** Crear `scripts/build_rust_android.sh` (y su equivalente `.ps1` para Windows), verificar en un clon limpio y documentar explícitamente las ABIs soportadas en `README.md`.

---

## 2. Brechas de Alta Prioridad — Riesgo Real de Bugs en Usuarios (`P1`)

### P1-1. Asfixia del límite arquitectónico de `≤ 400` líneas
- **Evidencia:** **`11` archivos de producción** están en `388–400` líneas exactas:
  - `400` líneas: `RichDocumentWriterDialog.kt` (**cero margen** — 1 sola línea nueva rompe `ArchitectureStandardsTest`).
  - `398` líneas: `DirectStudioDialogs.kt`, `PdfDocumentOperations.kt`, `NextScanViewModel.kt`, `DocumentVaultRepository.kt`.
  - `397` líneas: `DirectPageStudioDialog.kt`.
  - `396` líneas: `ScanBatchOperations.kt`.
  - `394` líneas: `NextScanRootHelpers.kt`, `PdfEditorScreen.kt`.
  - `389` líneas: `PdfEditorMutationResolver.kt`.
  - `388` líneas: `PdfSecurityDialogs.kt`.
- **Por qué es grave:** Cada parche futuro se convierte en una pelea artificial para ahorrar líneas en lugar de resolver el problema con claridad, incentivando código comprimido en una sola línea (menos legible y más propenso a regresiones).
- **Criterio de cierre:** Refactorizar al menos los 6 archivos en `394–400` líneas extrayendo subcomponentes/casos de uso cohesivos hasta dejarlos en `≤ 320` líneas.

### P1-2. Abuso de `runCatching` (`230` ocurrencias en `app/src/main/kotlin/`)
- **Evidencia:** `230` llamadas a `runCatching` en código de producción.
- **Por qué es grave:** Aunque algunas envuelven E/S o limpieza defensiva, `runCatching` captura **incluso `CancellationException`** en corrutinas si no se relanza explícitamente, y facilita ocultar errores reales en `.getOrNull()` / `.getOrDefault(...)` violando silenciosamente el principio de *cero fallas silenciosas*.
- **Criterio de cierre:** Auditar los `runCatching` dentro de funciones `suspend` y operaciones críticas de guardado/criptografía/PDF, garantizando que `CancellationException` siempre se relance y que ningún error de usuario se trague sin registro ni aviso claro.

### P1-3. Brecha funcional frente a expectativas de «Editar hoja» con textos largos
- **Evidencia:** `FloatingInlineTextEditorDialog` (`DirectStudioDialogs.kt`) y `LocalPdfVectorWriter.kt` cortan el texto en **`2400` caracteres**. Además, si el texto pegado excede el alto de una página A4, `autoFitTextBoxToContent` (`v1.17.2`) solo expande hasta `yNorm + heightNorm <= 0.96f` sin paginar el excedente ni advertir al usuario que se truncó.
- **Por qué es grave:** Quien pegue una carta o perfil extenso en «Editar hoja» (en lugar de usar el Redactor Multipágina) perderá texto silenciosamente después del carácter `2400` o verá el texto amontonado en el borde inferior.
- **Criterio de cierre:** Mostrar contador de caracteres (`N / 2400`) y advertencia clara en `FloatingInlineTextEditorDialog` con botón directo **«Abrir en Redactor multipágina»** cuando el texto sea muy extenso.

### P1-4. El permiso `INTERNET` genera desconfianza y falsos reportes en ROMs con cortafuegos
- **Evidencia:** Ya se demostró en dispositivo físico real (`M2101K6R` / `UID=10403` con `REJECT_ALL` en `dumpsys netpolicy`).
- **Por qué es grave:** Usuarios de privacidad estricta (o en MIUI/HyperOS/LineageOS con acceso a red bloqueado) desconfiarán de por qué un escáner «100 % offline» declara `INTERNET`, o reportarán como «bug de NextScan» que Google Fonts no descarga cuando es su cortafuegos.
- **Criterio de cierre:** Documentar de forma prominente en `PRIVACY.md` y en el propio diálogo de fuentes que `INTERNET` solo existe para descargas explícitas desde `fonts.googleapis.com` / `fonts.gstatic.com`, y que el usuario puede importar archivos `.TTF`/`.OTF` 100 % sin conexión.

---

## 3. Brechas de Prioridad Media — Calidad, Mantenimiento y Expectativas (`P2`)

### P2-1. Archivo temporal/captura personal subido al repositorio
- **Evidencia:** `public/assets/aistudio/Screenshot_20261228-030813_NextScan_93657e7f.png` (`615,999` bytes / `601 KB`) quedó versionado en `main`.
- **Por qué es grave:** Ensucia el historial de Git y añade peso innecesario al clonar el repo.
- **Criterio de cierre:** Eliminarlo del árbol de `main` (o mover las capturas oficiales curadas a `fastlane/metadata/android/es-ES/images/phoneScreenshots/`).

### P2-2. Deuda en configuración de compilación y tests
- **Evidencia:**
  - `16` llamadas deprecadas a `createComposeRule(...)` en `app/src/test/` (deben migrar a `androidx.compose.ui.test.junit4.v2.createComposeRule`).
  - `app/build.gradle.kts:63` conserva un operador `!!` (`file(envReleaseStorePath!!)`).
  - `app/build.gradle.kts:107` tiene `warningsAsErrors = false` en `lint`.
  - No existe validación automática de que el `CHANGELOG.md` interno no filtre términos de desarrollo interno.
- **Criterio de cierre:** Migrar las `16` reglas de test, eliminar el `!!` de Gradle y evaluar subir `lint` a `warningsAsErrors = true` de forma progresiva.

### P2-3. Transparencia en limitaciones reales de edición PDF
- **Evidencia:** NextScan **no** implementa todavía:
  - Edición en línea de PDFs de terceros con fuentes subconjuntadas complejas o tablas/columnas anidadas.
  - Rellenado interactivo de formularios `AcroForm` / `XFA` campo por campo.
  - OCR de escritura manuscrita o reconocimiento estructural de tablas complejas en fotos torcidas.
  - Sincronización en nube (por decisión de privacidad).
- **Por qué es grave:** Si el `README.md` suena como un sustituto total de Adobe Acrobat Pro o Canva, los usuarios abrirán issues pidiendo funciones que no pertenecen al alcance actual.
- **Criterio de cierre:** Añadir una sección honesta **«Alcance actual y limitaciones conocidas»** en `README.md`.

---

## 4. Lista de Verificación Obligatoria Antes de «Anunciar en Público»

- [ ] Completar **pruebas reales en mínimo 2 teléfonos físicos** (cámara, OCR, PDF buscable, AES-128, censura, rotación y textos largos).
- [ ] Resolver **`ES/EN` al 100 %** (o limitar el selector visible a Español hasta traducir los `217` literales restantes).
- [ ] Crear **`.github/workflows/ci.yml`**, **plantillas de Issue/PR**, **`PRIVACY.md`**, **`SECURITY.md`** y **`CONTRIBUTING.md`**.
- [ ] Crear **`scripts/build_rust_android.sh`** (+ `.ps1`) reproducible y eliminar el archivo suelto `public/assets/aistudio/...`.
- [ ] Refactorizar los **6 archivos más apretados (`394–400` líneas)** para devolver margen saludable de mantenimiento.
- [ ] Auditar los **`runCatching`** en funciones `suspend` y rutas críticas de guardado/criptografía.
- [ ] Añadir **contador `N / 2400` + aviso de Redactor multipágina** en `FloatingInlineTextEditorDialog`.
- [ ] Añadir **«Alcance actual y limitaciones conocidas»** en `README.md` y metadatos `fastlane/` si se apunta a F-Droid / IzzyOnDroid.
- [ ] Migrar las **`16` llamadas deprecadas** a `v2.createComposeRule` y quitar `!!` de `app/build.gradle.kts`.
