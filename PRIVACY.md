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

NextScan declara el permiso `INTERNET` en `AndroidManifest.xml` **únicamente** para una función opcional y explícita del usuario: descargar tipografías desde **Google Fonts** (`fonts.googleapis.com` y `fonts.gstatic.com`) a través de una única pasarela aislada (`SecureGoogleFontGateway.kt`).

- Si nunca pulsas **«Descargar fuente»**, la aplicación realiza **cero conexiones de red**.
- Todas las conexiones se realizan exclusivamente por **HTTPS cifrado** (`network_security_config.xml` bloquea tráfico HTTP en texto plano).
- El binario descargado se valida localmente mediante verificación SFNT antes de guardarse en el almacenamiento privado de la app.
- Alternativamente, puedes importar archivos `.TTF` / `.OTF` locales sin conexión a internet.

La ausencia de conexiones de red fuera de `SecureGoogleFontGateway.kt` se verifica automáticamente en la suite `ArchitectureStandardsTest`.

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
