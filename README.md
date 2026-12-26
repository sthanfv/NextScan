# NextScan

![Estado](https://img.shields.io/badge/versión-v1.2.0-2563EB?style=flat-square)
![Licencia](https://img.shields.io/badge/licencia-GPL--3.0-16A34A?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--37)-3DDC84?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?style=flat-square)
![Rust](https://img.shields.io/badge/Rust-Nativo%20JNI-F97316?style=flat-square)
![Privacidad](https://img.shields.io/badge/privacidad-100%25%20local-0EA5E9?style=flat-square)

**NextScan** (`com.nextscan.app`) es un **escáner de documentos, visor y editor PDF 100 % local y en español** diseñado para funcionar con fiabilidad incluso en **teléfonos antiguos, con poca RAM, tablets o cámaras con lentes sucias, rayadas o poca luz**.

Combina una interfaz nativa **Liquid Glass** en **Kotlin + Jetpack Compose (Material 3 con identidad propia azul zafiro + turquesa y bordes refractivos adaptables al hardware)** con un **núcleo de procesamiento de imagen y PDF escrito en Rust nativo (`nextscan-core`)**.

---

## Principios de Ingeniería y Privacidad

- **100 % local y sin nube:** tus cédulas, facturas, contratos y firmas nunca salen del teléfono. Sin anuncios, sin rastreadores, sin Google Play Services (compatible con F-Droid y GitHub Releases).
- **Cero consumo en segundo plano:** cada módulo arranca solo cuando lo usas, verifica su resultado y se detiene al terminar (`ON_STOP` y `DisposableEffect` desvinculan CameraX y liberan memoria al instante).
- **Cero fallas silenciosas:** el motor Rust prohíbe `.unwrap()`/`.expect()` en producción; todo error se reporta de forma explícita y recuperable en español.
- **Calidad estricta:** límite inmutable **`≤ 400` líneas** por archivo `.kt` y `.rs`, análisis estático (`Detekt` + `Android Lint` + `cargo clippy`) y pruebas reales de comportamiento (`cargo test` + JUnit/Robolectric/Compose UI).

---

## Capacidades Principales (`v1.2.0`)

1. **Escáner «Realce Pro» (Motor Rust `nextscan-core`):**
   - **Recorte interactivo de perspectiva (4 esquinas con lupa circular)** mediante homografía matemática exacta.
   - **Filtros profesionales:** *Realce Pro* (elimina sombras, velo gris y mejora nitidez sin amplificar ruido), *Blanco y negro* (`Sauvola`/`Bradley`), *Color*, *Grises* y *Original*.
   - **Perfiles de compresión para trámites web:** *Alta*, *Equilibrada* y *Ligera (< 2 MB)*.
   - **Modo Cédula / Documento de Identidad:** frente y reverso alineados automáticamente en una sola hoja A4.
   - **Resiliencia de cámara y galería:** detección de poca luz, linterna táctil, respaldo a cámara frontal o Photo Picker sin permisos de almacenamiento, vista previa ampliada por miniatura y liberación determinista de CameraX.
2. **Visor HD con Swipe e Inmersión y Editor PDF Compacto (100 % Offline):**
   - **Miniaturas reales nítidas (`ARGB_8888` a 260 px sobre fondo blanco con caché LRU)** en Documentos y Editor PDF, con giro instantáneo al rotar y animaciones físicas (`animateItem`).
   - **Visor PDF HD con `HorizontalPager`:** desplazamiento lateral fluido con precarga de página vecina sin parpadeos, doble toque `1× ↔ 2.5×`, pellizco/arrastre hasta `5×`, toque simple inmersivo y cápsulas flotantes Liquid Glass (*Normal / Noche / Sepia*).
   - **Editor estructural compacto en 2 columnas (`lopdf` en Rust, sin rasterizar páginas vectoriales):** cabecera condensada (*Rango*, *Añadir*, *Firmar*, *Limpiar* y *Guardar*), tarjetas con miniatura protagonista y micro-barra directa de 5 acciones (`↑`, `↓`, `↻`, `❐`, `🗑`).
   - **Firma manuscrita local y sello de fecha:** lienzo táctil con transparencia real (`PNG` + `SMask` en Rust) posicionable sobre cualquier página sin rasterizar el documento.
3. **Diseño Liquid Glass Responsivo:**
   - **Teléfono (`< 600 dp`):** 3 orbes de cristal independientes sin píldora sobre degradado inferior (botón central `DocumentScanner` destacado) y telón radial de un solo pase sin blur costoso.
   - **Tablet / Horizontal (`≥ 600 dp`):** `NavigationRail` transparente con íconos temáticos (`FolderCopy`, `DocumentScanner`, `EditNote`), cuadrículas adaptativas y escáner dividido cámara + controles.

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
