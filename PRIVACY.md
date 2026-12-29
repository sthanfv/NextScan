# Política de Privacidad — NextScan

**Última actualización:** 28 de diciembre de 2026  
**Aplicación:** NextScan (`com.nextscan.app`)  
**Licencia:** GPL-3.0

---

## 1. Principio fundamental: procesamiento 100 % local

NextScan está diseñado bajo el principio de **privacidad por diseño**. Todos tus documentos, escaneos, imágenes, firmas manuscritas, resultados de OCR, carpetas, contraseñas de PDF y respaldos ZIP se procesan y almacenan **exclusivamente dentro de tu dispositivo**.

NextScan **no**:
- Sube ni sincroniza documentos con ningún servidor externo.
- Incluye publicidad, analíticas, telemetría ni rastreadores de terceros.
- Requiere cuentas de usuario ni Google Play Services.
- Envía reportes automáticos de fallos por internet.

---

## 2. Uso exacto del permiso `INTERNET`

NextScan declara el permiso `INTERNET` en `AndroidManifest.xml` **únicamente** para dos acciones manuales y explícitas del usuario:
1. Descargar tipografías desde **Google Fonts** (`fonts.googleapis.com` y `fonts.gstatic.com`) a través de `SecureGoogleFontGateway.kt`.
2. Verificar si existe una nueva versión oficial en **GitHub Releases** (`api.github.com`) cuando el usuario pulsa **«Buscar actualizaciones»** en *Ajustes → Acerca de*, a través de `SecureAppUpdateChecker.kt`.

- Si nunca pulsas esas opciones, la aplicación realiza **cero conexiones de red** (no hay comprobaciones en segundo plano).
- Todas las conexiones se realizan exclusivamente por **HTTPS cifrado** (`network_security_config.xml` bloquea tráfico HTTP en texto plano) y sin seguir redirecciones inesperadas.
- Al detectar una actualización, la descarga se abre en tu navegador desde la página oficial de GitHub; la app nunca descarga ni instala ejecutables por sí sola.
- Los binarios de fuentes se validan localmente mediante verificación SFNT antes de guardarse en el almacenamiento privado, o puedes importar archivos `.TTF` / `.OTF` locales sin conexión.

La ausencia de conexiones de red fuera de `SecureGoogleFontGateway.kt` y `SecureAppUpdateChecker.kt` se verifica automáticamente en la suite `ArchitectureStandardsTest`.

---

## 3. Permisos de Android y finalidad

| Permiso | Finalidad |
| --- | --- |
| `CAMERA` | Captura de documentos, Modo Lote, Modo Libro y Modo Cédula en local. |
| `INTERNET` | Solo descarga manual de fuentes desde Google Fonts (`SecureGoogleFontGateway`). |
| `ACCESS_NETWORK_STATE` | Diagnóstico de conectividad solo después de un fallo de descarga de fuente. |
| `USE_BIOMETRIC` | Candado biométrico opcional para proteger la bóveda local. |

Para importar PDFs, fotos, fuentes o diccionarios OCR (`.traineddata`), NextScan utiliza los selectores nativos del sistema (**Storage Access Framework** / `PickMultipleVisualMedia`) sin pedir acceso amplio a todo el almacenamiento del teléfono.

---

## 4. Almacenamiento, copias de seguridad y datos temporales

- **Bóveda privada:** los documentos guardados viven en el almacenamiento interno privado de la app (`filesDir/documents/`).
- **Sin copias en la nube:** `android:fullBackupContent="false"` y `res/xml/data_extraction_rules.xml` excluyen todos los dominios de copias automáticas en la nube y transferencias entre dispositivos.
- **Compartir archivos:** los archivos compartidos mediante `FileProvider` se confinan al directorio temporal `cacheDir/shared_docs/`.
- **Contraseñas PDF:** se procesan en memoria mediante `CharArray` / `ByteBuffer` y se limpian tras su uso; nunca se almacenan en disco.
- **Portapapeles OCR:** al copiar texto reconocido en Android 13+, se marca con `EXTRA_IS_SENSITIVE = true`.
- **Bloqueo biométrico:** activa `FLAG_SECURE` para impedir capturas de pantalla y vistas previas en la lista de apps recientes.

---

## 5. Contacto

Si tienes dudas sobre privacidad o seguridad, abre un aviso siguiendo las indicaciones de [`SECURITY.md`](SECURITY.md).
