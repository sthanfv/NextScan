# Política de Privacidad — NextScan

**Última actualización:** 30 de diciembre de 2026  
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

NextScan declara el permiso `INTERNET` en `AndroidManifest.xml` **únicamente** para tres acciones manuales y explícitas del usuario:
1. Descargar tipografías desde **Google Fonts** (`fonts.googleapis.com` y `fonts.gstatic.com`) a través de `SecureGoogleFontGateway.kt`.
2. Verificar si existe una nueva versión oficial en **GitHub Releases** (`api.github.com`) cuando el usuario pulsa **«Buscar actualizaciones»** en *Ajustes → Acerca de*, a través de `SecureAppUpdateChecker.kt`.
3. Descargar en 1 toque diccionarios oficiales de reconocimiento de texto (`tessdata_fast` versión `4.1.0`, commit inmutable `65727574dfcd264acbb0c3e07860e4e9e9b22185`) desde `raw.githubusercontent.com` / `github.com` / `objects.githubusercontent.com` a través de `SecureOcrLanguageGateway.kt`, validando **huella SHA-256 fija** y cabecera binaria antes de instalar.

- Si nunca pulsas esas opciones, la aplicación realiza **cero conexiones de red** (no hay comprobaciones en segundo plano).
- Todas las conexiones se realizan exclusivamente por **HTTPS cifrado** (`network_security_config.xml` bloquea tráfico HTTP en texto plano) y sin seguir redirecciones inesperadas fuera de hosts autorizados.
- Al detectar una actualización, la descarga se abre en tu navegador desde la página oficial de GitHub; la app nunca descarga ni instala ejecutables por sí sola.
- Los binarios de fuentes se validan localmente mediante verificación SFNT y los diccionarios OCR mediante SHA-256 + cabecera Tessdata antes de guardarse en almacenamiento privado; también puedes importar archivos `.TTF` / `.OTF` y `.traineddata` locales sin conexión.

La ausencia de conexiones de red fuera de `SecureGoogleFontGateway.kt`, `SecureAppUpdateChecker.kt` y `SecureOcrLanguageGateway.kt` se verifica automáticamente en la suite `ArchitectureStandardsTest`.

---

## 3. Permisos de Android y finalidad

| Permiso | Finalidad |
| --- | --- |
| `CAMERA` | Captura de documentos, Modo Lote, Modo Libro y Modo Cédula en local. |
| `INTERNET` | Solo descargas/consultas manuales HTTPS: fuentes (`SecureGoogleFontGateway`), actualizaciones (`SecureAppUpdateChecker`) y diccionarios OCR verificados por SHA-256 (`SecureOcrLanguageGateway`). |
| `ACCESS_NETWORK_STATE` | Diagnóstico de conectividad solo después de un fallo de descarga o consulta manual. |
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
