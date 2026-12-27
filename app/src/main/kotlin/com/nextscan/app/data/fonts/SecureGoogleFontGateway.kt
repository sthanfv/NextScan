package com.nextscan.app.data.fonts

import com.nextscan.app.domain.model.EditorFontDescriptor
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Transporte HTTPS inyectable para pruebas unitarias deterministas de seguridad de red (bloqueo
 * de redirecciones, dominios no autorizados, exceso de tamaño y binarios adulterados).
 */
fun interface SecureHttpsTransport {
  fun fetchHttpsBytes(url: String, maxBytes: Int, userAgent: String): ByteArray
}

/**
 * ÚNICA pasarela de red autorizada en todo NextScan (auditada automáticamente por `ArchitectureStandardsTest`).
 *
 * Garantías de seguridad de ida y de vuelta:
 * 1. **Solo bajo acción explícita del usuario:** jamás se invoca en segundo plano ni al abrir PDFs.
 * 2. **Ida blindada:** valida nombre de familia (`^[A-Za-z0-9 ]{2,48}$`), permite únicamente HTTPS
 *    hacia `fonts.googleapis.com` y `fonts.gstatic.com`, desactiva redirecciones (`instanceFollowRedirects = false`),
 *    no envía cookies ni ningún dato del documento o del dispositivo.
 * 3. **Vuelta blindada:** limita CSS a `32 KB` y binarios `.ttf` a `2 MB`, exige URLs estáticas
 *    `https://fonts.gstatic.com/.../<fuente>.ttf` y valida todas las tablas binarias SFNT en Kotlin y Rust
 *    antes de guardar atómicamente en `filesDir/fonts_cache/`.
 */
class SecureGoogleFontGateway(
  private val catalogManager: PdfFontCatalogManager,
  private val transport: SecureHttpsTransport = DefaultHttpsTransport,
) {

  /**
   * Consulta y descarga de forma segura una familia tipográfica desde Google Fonts (pesos 400 y 700),
   * valida su integridad binaria SFNT y la registra en el catálogo local.
   */
  suspend fun downloadAndVerifyFontFamily(
    requestedFamilyName: String,
    familyClassHint: String = "sans",
  ): Result<EditorFontDescriptor> =
    withContext(Dispatchers.IO) {
      val cleanFamily =
        sanitizeQueryableFamilyName(requestedFamilyName).getOrElse { return@withContext Result.failure(it) }
      val encodedFamily = URLEncoder.encode(cleanFamily, "UTF-8")
      val cssUrl = "https://$HOST_GOOGLE_APIS/css2?family=$encodedFamily:wght@400;700"

      enforcePinnedHttpsUrl(cssUrl).onFailure { return@withContext Result.failure(it) }

      val cssText =
        runCatching {
          val bytes = transport.fetchHttpsBytes(cssUrl, MAX_CSS_RESPONSE_BYTES, TTF_CSS_USER_AGENT)
          String(bytes, Charsets.UTF_8)
        }.getOrElse { err ->
          return@withContext Result.failure(
            IOException("No se encontró la fuente «$cleanFamily» en Google Fonts o no hay conexión segura (${err.message}).", err),
          )
        }

      val parsedUrls = extractPinnedTtfUrlsFromCss(cssText).getOrElse { return@withContext Result.failure(it) }
      val regularUrl = parsedUrls[400] ?: parsedUrls.values.first()
      val boldUrl = parsedUrls[700]?.takeIf { it != regularUrl }

      val regularBytes =
        runCatching {
          enforcePinnedHttpsUrl(regularUrl, expectedHost = HOST_GSTATIC).getOrThrow()
          transport.fetchHttpsBytes(regularUrl, SfntFontValidator.MAX_FONT_BYTES, TTF_CSS_USER_AGENT)
        }.getOrElse { err ->
          return@withContext Result.failure(
            IOException("No se pudo descargar el archivo tipográfico verificado de «$cleanFamily».", err),
          )
        }

      val boldBytes =
        boldUrl?.let { bUrl ->
          runCatching {
            enforcePinnedHttpsUrl(bUrl, expectedHost = HOST_GSTATIC).getOrThrow()
            transport.fetchHttpsBytes(bUrl, SfntFontValidator.MAX_FONT_BYTES, TTF_CSS_USER_AGENT)
          }.getOrNull()
        }

      catalogManager.registerVerifiedFont(
        regularBytes = regularBytes,
        boldBytes = boldBytes,
        preferredFamilyName = cleanFamily,
        familyClassHint = familyClassHint,
      )
    }

  object DefaultHttpsTransport : SecureHttpsTransport {
    override fun fetchHttpsBytes(url: String, maxBytes: Int, userAgent: String): ByteArray {
      enforcePinnedHttpsUrl(url).getOrThrow()
      val conn = (URI(url).toURL().openConnection() as? HttpsURLConnection)
        ?: throw SecurityException("Se bloqueó una conexión que no utiliza cifrado HTTPS.")
      return try {
        conn.requestMethod = "GET"
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 8_000
        conn.readTimeout = 10_000
        conn.useCaches = false
        conn.setRequestProperty("User-Agent", userAgent)
        conn.setRequestProperty("Accept", "*/*")

        val status = conn.responseCode
        if (status in 300..399) {
          throw SecurityException("Se bloqueó una redirección externa no autorizada (HTTP $status).")
        }
        if (status != HttpsURLConnection.HTTP_OK) {
          throw IOException("Respuesta HTTP $status del servidor de fuentes.")
        }
        val declaredLen = conn.contentLengthLong
        if (declaredLen > maxBytes) {
          throw SecurityException("La respuesta supera el tamaño máximo seguro permitido.")
        }

        conn.inputStream.use { input ->
          val out = ByteArrayOutputStream(minOf(maxBytes, 65_536))
          val buf = ByteArray(8_192)
          var total = 0
          while (true) {
            val read = input.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
              throw SecurityException("Descarga abortada: el archivo excede el límite seguro de tamaño.")
            }
            out.write(buf, 0, read)
          }
          out.toByteArray()
        }
      } finally {
        conn.disconnect()
      }
    }
  }

  companion object {
    const val HOST_GOOGLE_APIS = "fonts.googleapis.com"
    const val HOST_GSTATIC = "fonts.gstatic.com"
    private const val MAX_CSS_RESPONSE_BYTES = 32 * 1024
    // User-Agent clásico mínimo sin huella del teléfono para que Google Fonts CSS2 entregue enlaces .ttf
    private const val TTF_CSS_USER_AGENT = "Mozilla/4.0"

    private val SAFE_FAMILY_REGEX = Regex("^[A-Za-z0-9 ]{2,48}$")
    private val PINNED_GSTATIC_TTF_REGEX = Regex("^https://fonts\\.gstatic\\.com/[A-Za-z0-9/_.-]+\\.ttf$")
    private val CSS_BLOCK_REGEX =
      Regex("@font-face\\s*\\{([^}]*)\\}", RegexOption.MULTILINE)
    private val WEIGHT_REGEX = Regex("font-weight:\\s*(\\d{3})")
    private val SRC_URL_REGEX = Regex("url\\(([^)\\s'\"]+)\\)")

    /** Valida que el nombre de familia sea estrictamente alfanumérico ASCII sin inyección de parámetros. */
    fun sanitizeQueryableFamilyName(raw: String): Result<String> {
      val collapsed = raw.trim().replace(Regex("\\s+"), " ")
      if (!SAFE_FAMILY_REGEX.matches(collapsed)) {
        return Result.failure(
          IllegalArgumentException(
            "Nombre de fuente no válido para consulta segura (usa solo letras y números, ej. «Montserrat» o «Lora»).",
          ),
        )
      }
      return Result.success(collapsed)
    }

    /** Verifica esquema `https`, ausencia de credenciales en URI y pertenencia estricta a la lista blanca. */
    fun enforcePinnedHttpsUrl(url: String, expectedHost: String? = null): Result<URI> =
      runCatching {
        val uri = URI(url)
        if (!uri.scheme.equals("https", ignoreCase = true)) {
          throw SecurityException("Solo se permiten conexiones HTTPS cifradas.")
        }
        if (uri.userInfo != null || (uri.port != -1 && uri.port != 443)) {
          throw SecurityException("Puerto o credenciales no permitidos en la URL.")
        }
        val host = uri.host?.lowercase() ?: throw SecurityException("Host ausente en la URL.")
        val allowed = if (expectedHost != null) host == expectedHost else host in setOf(HOST_GOOGLE_APIS, HOST_GSTATIC)
        if (!allowed) {
          throw SecurityException("Dominio bloqueado por política de seguridad: $host")
        }
        uri
      }

    /** Extrae y verifica que todas las URLs del CSS apunten exclusivamente a `.ttf` en `fonts.gstatic.com`. */
    fun extractPinnedTtfUrlsFromCss(css: String): Result<Map<Int, String>> {
      val result = LinkedHashMap<Int, String>()
      for (blockMatch in CSS_BLOCK_REGEX.findAll(css)) {
        val body = blockMatch.groupValues[1]
        val weight = WEIGHT_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 400
        val url = SRC_URL_REGEX.find(body)?.groupValues?.get(1)?.trim() ?: continue
        if (!PINNED_GSTATIC_TTF_REGEX.matches(url)) {
          return Result.failure(
            SecurityException("Se rechazó un enlace tipográfico externo que no proviene de fonts.gstatic.com (.ttf)."),
          )
        }
        enforcePinnedHttpsUrl(url, expectedHost = HOST_GSTATIC).onFailure { return Result.failure(it) }
        result.putIfAbsent(weight, url)
      }
      if (result.isEmpty()) {
        return Result.failure(IllegalArgumentException("El catálogo no devolvió archivos TrueType (.ttf) para esa fuente."))
      }
      return Result.success(result)
    }
  }
}
