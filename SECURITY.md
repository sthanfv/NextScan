# Política de Seguridad — NextScan

Gracias por contribuir a la seguridad de **NextScan** (`com.nextscan.app`).

---

## 1. Versiones con soporte

| Versión | Estado de soporte |
| --- | --- |
| `2.5.x` | Soporte activo (correcciones de seguridad y estabilidad) |
| `< 2.5.0` | Sin soporte — se recomienda actualizar a la última versión publicada |

---

## 2. Cómo reportar una vulnerabilidad

**No publiques vulnerabilidades de seguridad en issues públicos** (especialmente bypasses del escáner de PDF, fugas de datos censurados, fallos de cifrado AES-128, *Zip Slip*, SSRF en la pasarela de fuentes o evasión del candado biométrico).

Reporta el hallazgo de forma privada utilizando cualquiera de estas vías:
1. **GitHub Security Advisories:** en la pestaña *Security → Advisories → Report a vulnerability* del repositorio oficial (`https://github.com/sthanfv/NextScan/security/advisories`).
2. Si el aviso no puede enviarse por esa vía, abre un issue breve **sin detalles explotables ni PoC pública** solicitando un canal privado de contacto.

Incluye en tu reporte:
- Versión exacta de NextScan (`versionName` y `versionCode`).
- Componente afectado (por ejemplo: `PdfDictionaryTokenScanner`, `SecureGoogleFontGateway`, `pdf_searchable_redact.rs`, `BiometricLockGate`).
- Pasos mínimos para reproducir el problema y el impacto estimado.
- (Opcional) Sugerencia de mitigación o prueba de regresión.

---

## 3. Compromiso de respuesta

- Acuse de recibo estimado: **72 horas**.
- Validación técnica y plan de remediación: **7 días**.
- Cada corrección de seguridad se publica acompañada de pruebas de regresión en `app/src/test/` o `rust/nextscan-core/tests/` y entrada correspondiente en [`CHANGELOG.md`](CHANGELOG.md).

---

## 4. Alcance y garantías arquitectónicas

El proyecto aplica controles verificados automáticamente por `ArchitectureStandardsTest`, `Detekt`, `Android Lint` y `cargo clippy`:
- Cero `.unwrap()` / `.expect()` en código de producción Rust (`rust/nextscan-core/src/`).
- Escáner lineal de diccionarios PDF (`PdfDictionaryTokenScanner`) con protección contra *smuggling* e inspección acotada de `/ObjStm`.
- Conexiones de red confinadas exclusivamente a `SecureGoogleFontGateway.kt`, `SecureAppUpdateChecker.kt` y `SecureOcrLanguageGateway.kt` sobre HTTPS sin tráfico en texto plano, con verificación SHA-256 *fail-closed* sobre paquetes OCR anclados a un commit inmutable (`tessdata_fast` `4.1.0`).
- Exclusión total de copias en la nube (`data_extraction_rules.xml` y `fullBackupContent="false"`).
- Eliminación de `Log.v/d/i` en compilaciones Release mediante R8 Full Mode.
- Prohibición automatizada de `runCatching` dentro de funciones `suspend` para preservar la cancelación cooperativa.
