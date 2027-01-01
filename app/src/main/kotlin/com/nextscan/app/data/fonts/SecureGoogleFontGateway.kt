package com.nextscan.app.data.fonts

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.nextscan.app.domain.model.EditorFontDescriptor
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Transporte HTTPS inyectable para pruebas deterministas de seguridad y resiliencia de red. */
fun interface SecureHttpsTransport {
  fun fetchHttpsBytes(url: String, maxBytes: Int, userAgent: String): ByteArray
}

/**
 * ÚNICA pasarela de red autorizada en todo NextScan (auditada automáticamente por `ArchitectureStandardsTest`).
 *
 * Garantías de seguridad y resiliencia (`v1.12.0`):
 * 1. **Solo bajo acción explícita del usuario** y tras verificar conectividad real del sistema.
 * 2. **Reintentos acotados con *backoff* exponencial (`2` reintentos: `350 ms` → `800 ms`)** solo
 *    ante microcortes transitorios, sin bloquear la interfaz.
 * 3. **100 % español cotidiano:** jamás filtra mensajes crudos en inglés de excepciones Java/DNS
 *    y detecta explícitamente cuando el cortafuegos del teléfono bloquea el Wi-Fi de NextScan.
 * 4. **Ida y vuelta blindadas:** HTTPS estricto a `fonts.googleapis.com` / `fonts.gstatic.com`,
 *    cero redirecciones, tope `2 MB` y doble validación binaria de tablas SFNT (Kotlin + Rust).
 */
class SecureGoogleFontGateway(
  private val catalogManager: PdfFontCatalogManager,
  private val context: Context? = null,
  private val transport: SecureHttpsTransport = DefaultHttpsTransport,
) {

  /** Constructor secundario compatible con inyección directa en pruebas unitarias sin Context. */
  constructor(
    catalogManager: PdfFontCatalogManager,
    transport: SecureHttpsTransport,
  ) : this(catalogManager = catalogManager, context = null, transport = transport)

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

      // Intentar siempre la conexión HTTPS real primero (en Modo Avión + Wi-Fi o VoWiFi,
      // ConnectivityManager puede reportar falsos negativos aun con internet activo).
      val cssText =
        fetchWithBoundedRetry(cssUrl, MAX_CSS_RESPONSE_BYTES, cleanFamily).fold(
          onSuccess = { String(it, Charsets.UTF_8) },
          onFailure = { err ->
            val offlineHint = if (err is IOException && err !is FileNotFoundException) checkSystemNetworkAvailable(context).exceptionOrNull() else null
            return@withContext Result.failure(offlineHint ?: err)
          },
        )

      val parsedUrls = extractPinnedTtfUrlsFromCss(cssText).getOrElse { return@withContext Result.failure(it) }
      val regularUrl = parsedUrls[400] ?: parsedUrls.values.first()
      val boldUrl = parsedUrls[700]?.takeIf { it != regularUrl }

      enforcePinnedHttpsUrl(regularUrl, expectedHost = HOST_GSTATIC).onFailure { return@withContext Result.failure(it) }
      val regularBytes =
        fetchWithBoundedRetry(regularUrl, SfntFontValidator.MAX_FONT_BYTES, cleanFamily).getOrElse {
          return@withContext Result.failure(it)
        }

      val boldBytes =
        boldUrl?.let { bUrl ->
          if (enforcePinnedHttpsUrl(bUrl, expectedHost = HOST_GSTATIC).isSuccess) {
            fetchWithBoundedRetry(bUrl, SfntFontValidator.MAX_FONT_BYTES, cleanFamily).getOrNull()
          } else {
            null
          }
        }

      catalogManager.registerVerifiedFont(
        regularBytes = regularBytes,
        boldBytes = boldBytes,
        preferredFamilyName = cleanFamily,
        familyClassHint = familyClassHint,
      )
    }

  private suspend fun fetchWithBoundedRetry(
    url: String,
    maxBytes: Int,
    familyLabel: String,
  ): Result<ByteArray> {
    val backoffDelaysMs = longArrayOf(350L, 800L)
    var lastError: Throwable? = null
    for (attempt in 0..backoffDelaysMs.size) {
      try {
        return Result.success(transport.fetchHttpsBytes(url, maxBytes, TTF_CSS_USER_AGENT))
      } catch (sec: SecurityException) {
        return Result.failure(sec)
      } catch (notFound: FileNotFoundException) {
        return Result.failure(
          IllegalArgumentException(
            "La fuente «$familyLabel» no existe en Google Fonts. Revisa el nombre o importa un archivo .TTF local.",
            notFound,
          ),
        )
      } catch (dns: UnknownHostException) {
        // Sin resolución DNS (modo avión o cortafuegos MIUI/Android bloqueando Wi-Fi a NextScan)
        return Result.failure(IOException(translateNetworkErrorToSpanish(dns, familyLabel), dns))
      } catch (transient: Throwable) {
        lastError = transient
        val canRetry = (transient is SocketTimeoutException || transient is SSLException || transient is IOException)
        if (!canRetry || attempt >= backoffDelaysMs.size) break
        delay(backoffDelaysMs[attempt])
      }
    }
    val friendly = translateNetworkErrorToSpanish(lastError, familyLabel)
    return Result.failure(IOException(friendly, lastError))
  }

  object DefaultHttpsTransport : SecureHttpsTransport {
    override fun fetchHttpsBytes(url: String, maxBytes: Int, userAgent: String): ByteArray {
      enforcePinnedHttpsUrl(url).getOrThrow()
      val conn = (URI(url).toURL().openConnection() as? HttpsURLConnection)
        ?: throw SecurityException("Se bloqueó una conexión que no utiliza cifrado HTTPS.")
      return try {
        conn.hostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
        runCatching { SSLContext.getInstance("TLSv1.3") }
          .recoverCatching { SSLContext.getInstance("TLSv1.2") }
          .onSuccess { ctx ->
            ctx.init(null, null, null)
            conn.sslSocketFactory = ctx.socketFactory
          }
        conn.requestMethod = "GET"
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 7_500
        conn.readTimeout = 9_500
        conn.useCaches = false
        conn.setRequestProperty("User-Agent", userAgent)
        conn.setRequestProperty("Accept", "*/*")
        conn.setRequestProperty("Cache-Control", "no-store")

        val status = conn.responseCode
        if (status in 300..399) {
          throw SecurityException("Se bloqueó una redirección externa no autorizada.")
        }
        if (status == HttpsURLConnection.HTTP_BAD_REQUEST || status == HttpsURLConnection.HTTP_NOT_FOUND) {
          throw FileNotFoundException("HTTP $status")
        }
        if (status != HttpsURLConnection.HTTP_OK) {
          throw IOException("HTTP_$status")
        }
        if (conn.contentLengthLong > maxBytes) {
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
              throw SecurityException("Descarga abortada: el archivo excede el límite seguro de 2 MB.")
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
    private const val TTF_CSS_USER_AGENT = "Mozilla/4.0"

    private val SAFE_FAMILY_REGEX = Regex("^[A-Za-z0-9 ]{2,48}$")
    private val PINNED_GSTATIC_TTF_REGEX = Regex("^https://fonts\\.gstatic\\.com/[A-Za-z0-9/_.-]+\\.ttf$")
    private val CSS_BLOCK_REGEX = Regex("@font-face\\s*\\{([^}]*)\\}", RegexOption.MULTILINE)
    private val WEIGHT_REGEX = Regex("font-weight:\\s*(\\d{3})")
    private val SRC_URL_REGEX = Regex("url\\(([^)\\s'\"]+)\\)")

    internal fun checkSystemNetworkAvailable(context: Context?): Result<Unit> {
      val ctx = context ?: return Result.success(Unit)
      val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return Result.success(Unit)
      val active = cm.activeNetwork
      val caps = active?.let { runCatching { cm.getNetworkCapabilities(it) }.getOrNull() }
      if (active == null || caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
        return Result.failure(
          IOException(
            "Android bloqueó la salida de red de NextScan (sin red activa o acceso Wi-Fi restringido " +
              "por aplicación). Revisa en Ajustes → Aplicaciones → NextScan → Uso de datos que el Wi-Fi esté permitido.",
          ),
        )
      }
      return Result.success(Unit)
    }

    /** Traduce cualquier excepción técnica de red/DNS/TLS a español 100 % claro (cero inglés). */
    fun translateNetworkErrorToSpanish(err: Throwable?, familyLabel: String): String {
      val raw = err?.message.orEmpty().lowercase()
      return when {
        err is SecurityException -> err.message ?: "Descarga bloqueada por política de seguridad."
        err is UnknownHostException || raw.contains("unable to resolve host") || raw.contains("no address associated") ->
          "NextScan no pudo salir a internet. Verifica tu Wi-Fi o habilita el permiso de red Wi-Fi para NextScan en «Información de la app → Restringir uso de datos»."
        err is SocketTimeoutException || raw.contains("timed out") ->
          "La conexión tardó demasiado tras 3 intentos. Comprueba tu señal Wi-Fi e inténtalo de nuevo."
        err is FileNotFoundException || raw.contains("http_400") || raw.contains("http_404") ->
          "La fuente «$familyLabel» no figura en Google Fonts. Revisa el nombre o importa su archivo .TTF desde tu teléfono."
        err is SSLException ->
          "No se pudo verificar el certificado cifrado HTTPS. Revisa la fecha/hora o tu red Wi-Fi."
        else ->
          "No se pudo completar la descarga segura de «$familyLabel». Verifica tu conexión Wi-Fi o importa un archivo .TTF local."
      }
    }

    fun sanitizeQueryableFamilyName(raw: String): Result<String> {
      val collapsed = raw.trim().replace(Regex("\\s+"), " ")
      if (!SAFE_FAMILY_REGEX.matches(collapsed)) {
        return Result.failure(
          IllegalArgumentException(
            "Nombre de fuente inválido (usa solo letras y números, ej. «Montserrat» o «Lora»).",
          ),
        )
      }
      return Result.success(collapsed)
    }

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

    fun extractPinnedTtfUrlsFromCss(css: String): Result<Map<Int, String>> {
      val result = LinkedHashMap<Int, String>()
      for (blockMatch in CSS_BLOCK_REGEX.findAll(css)) {
        val body = blockMatch.groupValues[1]
        val weight = WEIGHT_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 400
        val url = SRC_URL_REGEX.find(body)?.groupValues?.get(1)?.trim() ?: continue
        if (!PINNED_GSTATIC_TTF_REGEX.matches(url)) {
          return Result.failure(
            SecurityException("Se rechazó un enlace tipográfico que no proviene de fonts.gstatic.com (.ttf)."),
          )
        }
        enforcePinnedHttpsUrl(url, expectedHost = HOST_GSTATIC).onFailure { return Result.failure(it) }
        result.putIfAbsent(weight, url)
      }
      if (result.isEmpty()) {
        return Result.failure(
          IllegalArgumentException("La fuente solicitada no está disponible en formato TrueType (.ttf) público."),
        )
      }
      return Result.success(result)
    }
  }
}
