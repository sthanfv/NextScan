# NextScan

![Estado](https://img.shields.io/badge/versión-v1.0.0-2563EB?style=flat-square)
![Licencia](https://img.shields.io/badge/licencia-GPL--3.0-16A34A?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--37)-3DDC84?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?style=flat-square)
![Rust](https://img.shields.io/badge/Rust-Nativo%20JNI-F97316?style=flat-square)
![Privacidad](https://img.shields.io/badge/privacidad-100%25%20local-0EA5E9?style=flat-square)

**NextScan** (`com.nextscan.app`) es un **escáner de documentos, visor y editor PDF 100 % local y en español** diseñado para funcionar con fiabilidad incluso en **teléfonos antiguos, con poca RAM o con lentes sucias, rayadas o poca luz**.

Combina una interfaz nativa en **Kotlin + Jetpack Compose (Material 3 con acentos sutiles de cristal adaptables al hardware)** con un **núcleo de procesamiento de imagen y PDF escrito en Rust nativo (`nextscan-core`)**.

---

## Principios de Ingeniería y Privacidad

- **100 % local y sin nube:** tus cédulas, facturas, contratos y firmas nunca salen del teléfono. Sin anuncios, sin rastreadores, sin Google Play Services (compatible con F-Droid y GitHub Releases).
- **Cero consumo en segundo plano:** cada módulo arranca solo cuando lo usas, verifica su resultado y se detiene al terminar (`ON_STOP` libera cámara y memoria al instante).
- **Cero fallas silenciosas:** el motor Rust prohíbe `.unwrap()`/`.expect()` en producción; todo error se reporta de forma explícita y recuperable en español.
- **Calidad estricta:** límite inmutable **`≤ 400` líneas** por archivo `.kt` y `.rs`, análisis estático (`Detekt` + `Android Lint` + `cargo clippy`) y pruebas reales de comportamiento (`cargo test` + JUnit/Robolectric/Compose UI).

---

## Capacidades Principales (`v1.0.0`)

1. **Escáner «Modo Difícil» (Motor Rust `nextscan-core`):**
   - **Recorte de perspectiva (4 esquinas)** mediante homografía matemática exacta.
   - **Recuperación óptica para lentes sucias/rayadas/poca luz:** eliminación de velo gris (*de-haze*), normalización de iluminación desigual (sombras duras), nitidez adaptativa sin amplificar ruido y binarización local (`Sauvola` / `Bradley`) para texto negro nítido sobre blanco puro.
   - **Modo Cédula / Documento de Identidad:** frente y reverso alineados automáticamente en una sola hoja A4.
   - **Resiliencia de cámara:** detección de poca luz, linterna táctil, respaldo a cámara frontal o galería y presupuesto anti-OOM en equipos con RAM ajustada.
2. **Visor y Editor PDF Real (100 % Offline):**
   - **Visor HD** (`PdfRenderer`) con zoom `1×–5×`, modos *Normal / Nocturno / Sepia* y navegación por miniaturas.
   - **Editor estructural real (`lopdf` en Rust, sin rasterizar páginas vectoriales):** unir múltiples PDFs, reordenar páginas, rotar `90°`, duplicar, eliminar páginas, dividir/extraer rangos y limpiar metadatos ocultos (`/Info` y XMP).
   - **Firma manuscrita local y compresión inteligente:** firma guardada en el dispositivo y exportación optimizada para trámites.

---

## Versionado Oficial (`SemVer 2.0.0`)

NextScan sigue **Versionado Semántico (`MAYOR.MENOR.PARCHE`)** más `versionCode` entero estrictamente creciente en [`app/build.gradle.kts`](app/build.gradle.kts):
- **`MAYOR` (`X.0.0`):** cambios arquitectónicos mayores o incompatibles.
- **`MENOR` (`1.X.0`):** nuevas funciones retrocompatibles.
- **`PARCHE` (`1.0.X`):** correcciones de fallos, mejoras de seguridad o ajustes internos (progresión continua: `1.0.1` … `1.0.10`, `1.0.11`, etc.).

---

## Compilación y Pruebas Locales

```bash
# 1. Pruebas reales y linter del motor nativo Rust:
cd rust/nextscan-core
cargo test
cargo clippy -- -D warnings

# 2. Compilar librerías nativas Android (.so ARM64 y ARMv7):
cargo ndk -t arm64-v8a -t armeabi-v7a -o ../../app/src/main/jniLibs build --release

# 3. Validación Android (Detekt + pruebas unitarias + Lint + Release R8):
cd ../..
./gradlew :app:detekt :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleRelease
```

---

## Licencia y Terceros

Licenciado bajo **GNU General Public License v3.0 ([`LICENSE`](LICENSE))**. Todas las librerías de terceros (Apache-2.0 / MIT / BSD) se acreditan en [`NOTICE.md`](NOTICE.md).
