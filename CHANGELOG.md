# Registro de Cambios y Política de Versionado — NextScan

Este proyecto sigue estrictamente **Versionado Semántico (`SemVer 2.0.0`)** y el estándar oficial de Android (`versionCode` entero estrictamente creciente + `versionName` en formato `MAYOR.MENOR.PARCHE` en `app/build.gradle.kts`).

### Reglas de Versionado
- **`MAYOR` (`X.0.0`):** cambios arquitectónicos mayores o incompatibles (por ejemplo, cambio estructural de formato o salto mayor de plataforma).
- **`MENOR` (`1.X.0`):** nuevas funciones retrocompatibles (por ejemplo, OCR offline, nuevas herramientas de edición).
- **`PARCHE` (`1.0.X`):** correcciones de fallos, mejoras de seguridad o pulido interno sin funciones nuevas. Sube de forma continua (`1.0.1`, `1.0.2`, ..., `1.0.10`, `1.0.11`, ...).
- **`versionCode`:** entero único que siempre aumenta en `+1` en cada lanzamiento publicado.

---

## [1.0.0] — Compilación `1` (Actual)

### Lanzamiento Inicial
- Motor óptico nativo en Rust (`nextscan-core`) preparado para lentes sucias, rayadas o poca luz (homografía 4 esquinas, eliminación de velo/sombras, nitidez sin ruido y binarización `Sauvola`).
- Motor estructural PDF en Rust (`lopdf`): creación multipágina, Modo Cédula A4, unión de PDFs, reordenamiento, rotación, eliminación, división/extracción y limpieza de metadatos.
- Interfaz Android nativa en Jetpack Compose (Material 3 + acentos sutiles de cristal adaptables al hardware), escáner CameraX resiliente, visor PDF HD (`1×–5×`) y firma manuscrita local.
