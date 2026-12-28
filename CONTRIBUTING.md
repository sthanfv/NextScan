# Guía de Contribución — NextScan

¡Gracias por tu interés en mejorar **NextScan**! Esta guía resume las reglas técnicas y de estilo obligatorias para mantener la calidad del repositorio.

---

## 1. Requisitos del entorno

- **Android:** JDK 21, Android SDK (`compileSdk = 37`, `minSdk = 26`).
- **Rust nativo:** toolchain estable de Rust, `clippy`, `cargo-ndk` (`v4.1.2+`) y Android NDK r27 LTS (`27.2.12479018`).
- **Targets Rust para Android:** `aarch64-linux-android`, `armv7-linux-androideabi` (y opcionalmente `x86_64-linux-android`).

---

## 2. Reglas inmutables del proyecto

1. **Idioma 100 % en español:** UI, mensajes de error, comentarios de código, JSDoc, documentación y mensajes de commit deben estar en español. Los identificadores de código (clases, funciones, variables, tipos) pueden usar inglés siguiendo las convenciones de Kotlin/Rust.
2. **Prefijos de commit obligatorios:**
   - `característica:`
   - `corrección:`
   - `optimización:`
   - `documentación:`
   - `seguridad:`
   - `refactorización:`
   - *(Prohibido usar `feat:`, `fix:`, `chore:`, `docs:`, `refactor:`)*
3. **Límite de tamaño por archivo:** todo archivo `.kt` en `app/src/main/kotlin/` y todo archivo `.rs` en `rust/nextscan-core/src/` debe tener **`≤ 400` líneas** (verificado automáticamente por `ArchitectureStandardsTest`).
4. **Seguridad y privacidad:**
   - Cero `.unwrap()` / `.expect()` en código de producción Rust.
   - Cero conexiones de red fuera de `SecureGoogleFontGateway.kt`.
   - Cero credenciales, claves o documentos reales en el repositorio.
5. **Versionado aislado:** la única fuente de verdad es [`version.properties`](version.properties). Al cerrar un release, sincroniza `rust/nextscan-core/Cargo.toml`, `CHANGELOG.md` y su copia byte a byte en `app/src/main/assets/CHANGELOG.md`.

---

## 3. Compilar el núcleo nativo Rust

- **Linux / macOS / CI:**
  ```bash
  ./scripts/build_rust_android.sh
  ```
- **Windows (PowerShell):**
  ```powershell
  .\scripts\build_rust_android.ps1
  ```

---

## 4. Validaciones obligatorias antes de abrir un PR

```bash
# 1. Núcleo nativo Rust
cd rust/nextscan-core
cargo clippy --all-targets -- -D warnings
cargo test

# 2. Android (Detekt + pruebas unitarias/Robolectric/Compose + lintDebug)
cd ../..
./gradlew verifyAll --console=plain
```

Si modificas código relacionado con JNI, ProGuard/R8, `PdfRenderer` o empaquetado `.so`, ejecuta además:
```bash
./gradlew :app:assembleRelease --console=plain
```

---

## 5. Flujo de Pull Request

1. Revisa [`docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md`](docs/AUDITORIA_BRECHAS_RELEASE_PUBLICO.md) para ver prioridades abiertas.
2. Mantén cada PR enfocado en un único problema o mejora.
3. Incluye pruebas reales en `app/src/test/` o `rust/nextscan-core/tests/` cuando corrijas un fallo o añadas lógica.
4. Actualiza `MEMORY.md`, `README.md` o `ARCHITECTURE.md` si tu cambio altera la arquitectura o el comportamiento documentado.
