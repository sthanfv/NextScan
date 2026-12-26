# Arquitectura Técnica — NextScan (`com.nextscan.app`)

Documento vivo de arquitectura para **NextScan**, escáner de documentos, visor y editor PDF 100 % local en Android (**Kotlin + Jetpack Compose + Rust nativo**).

> **Regla Inmutable de Modularidad:** Todo archivo fuente `.kt` en `app/src/main/kotlin/` y todo archivo `.rs` en `rust/nextscan-core/src/` debe mantenerse estrictamente en **`≤ 400` líneas** (verificado automáticamente por prueba de arquitectura).

---

## 1. Arquitectura Híbrida por Capas (Estándar Oficial Android + Rust)

```text
C:\workspace\NextScan\
├── rust/nextscan-core/                  # Núcleo nativo en Rust (compila a libnextscan_core.so)
│   ├── Cargo.toml                       # Dependencias auditadas (image, lopdf, jni) — MIT/Apache-2.0
│   └── src/
│       ├── lib.rs                       # Entrada del crate y re-exportaciones
│       ├── error.rs                     # Errores tipados ScanError (cero unwrap/expect)
│       ├── geometry.rs                  # Homografía 4 puntos y recorte de perspectiva
│       ├── optics.rs                    # Filtros «Modo Difícil»: de-haze, sombras, nitidez y Sauvola
│       ├── pdf_builder.rs               # Creación de PDF multipágina y Modo Cédula A4
│       ├── pdf_editor.rs                # Edición estructural real (unir, reordenar, rotar, dividir, limpiar)
│       └── jni_bridge.rs                # Frontera JNI segura con conversión explícita de errores
├── app/
│   ├── build.gradle.kts                 # AGP 9.1.1, Kotlin 2.3.20, Compose BOM 2026.12.00, minSdk 26, targetSdk 37
│   ├── proguard-rules.pro               # Reglas R8 estrictas protegiendo firma JNI de NextScanNativeBridge
│   └── src/main/kotlin/com/nextscan/app/
│       ├── NextScanApplication.kt       # AppContainer único y limpieza en onTrimMemory
│       ├── MainActivity.kt              # Edge-to-Edge, ciclo de vida estricto (ON_STOP libera recursos)
│       ├── core/                        # Errores tipados, presupuesto RAM, utilidades SAF seguras
│       ├── domain/                      # Modelos @Immutable y contratos puros
│       ├── data/                        # Puente Rust (NextScanNativeBridge), almacenamiento atómico, visor PDF
│       └── ui/                          # Compose Material 3 + acentos Glass adaptables, Escáner, Editor y Visor
├── config/detekt/detekt.yml             # Análisis estático Detekt 2.0
├── README.md / ARCHITECTURE.md / MEMORY.md / CHANGELOG.md / NOTICE.md / LICENSE
```

---

## 2. Principios de Seguridad, Resiliencia y Cero Procesos Zombis

1. **Cero fallas silenciosas:** Toda operación en Rust devuelve `Result<T, ScanError>` y el puente JNI devuelve un objeto estructurado o lanza `NextScanNativeException` con mensaje comprensible en español. La UI siempre notifica errores y ofrece acción de recuperación.
2. **Gestión determinista de ciclo de vida:** La cámara (`CameraX`), el renderizador PDF (`PdfRenderer`) y los búferes de imagen se cierran de inmediato al salir de pantalla (`ON_STOP` / `onDispose`). No existen servicios persistentes en segundo plano.
3. **Límites defensivos anti-OOM y anti-corrupción:**
   - Tope de dimensiones y peso al cargar imágenes/PDFs según RAM disponible (`ActivityManager.MemoryInfo`).
   - Verificación de magic bytes (`%PDF-`, JPEG/PNG/WebP) antes de procesar.
   - Escrituras atómicas (`.tmp` → `rename`) para impedir corrupción de documentos si la app se cierra.
4. **Adaptación visual por tier de dispositivo:** Acentos sutiles de cristal (`RenderEffect` en Android 12+ con RAM saludable) que degradan automáticamente a superficies tonales limpias en equipos antiguos o en modo ahorro.

---

## 3. Estrategia de Pruebas Reales

- **Rust (`cargo test`):** pruebas con imágenes reales/sintéticas (poca luz, sombras, perspectiva inclinada, archivos corruptos) y validación real de PDFs generados/editados (conteo de páginas, orden, rotación, metadatos eliminados).
- **Android (`testDebugUnitTest` con JUnit + Robolectric + Compose UI Test):** pruebas funcionales de estado, flujos reales de UI y manejo explícito de errores.
- **Prohibición de pruebas cosméticas:** ninguna prueba funcional valida código buscando texto en archivos `.kt`; la única inspección estática permitida es la guardia automática del límite `≤ 400` líneas.
