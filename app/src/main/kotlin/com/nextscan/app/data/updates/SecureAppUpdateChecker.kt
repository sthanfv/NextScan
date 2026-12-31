package com.nextscan.app.data.updates

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.nextscan.app.core.runCancelSafeCatching
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Resultado tipado de la verificación manual de actualizaciones contra GitHub Releases. */
sealed interface AppUpdateCheckResult {
  data class UpdateAvailable(
    val currentVersion: String,
    val latestVersion: String,
    val releaseUrl: String,
    val releaseTitle: String,
    val releaseNotesSummary: String,
    val expectedApkSha256: String? = null,
    val verifiedAssetName: String? = null,
    val fullReleaseNotes: String = releaseNotesSummary,
  ) : AppUpdateCheckResult

  data class UpToDate(
    val currentVersion: String,
    val latestVersion: String,
  ) : AppUpdateCheckResult

  data class Error(
    val messageEs: String,
  ) : AppUpdateCheckResult
}

/**
 * Verificador manual endurecido de actualizaciones de NextScan contra GitHub Releases.
 *
 * Controles de seguridad de ida (solicitud) y vuelta (respuesta):
 * - Ida: TLS 1.2/1.3 explícito, host fijo (`api.github.com`), verificación de hostname,
 *   sin redirecciones (`instanceFollowRedirects = false`), sin caché ni cookies y `Content-Type` JSON estricto.
 * - Vuelta: lectura acotada (`128 KB`), rechazo de borradores/pre-lanzamientos, verificación de propietario
 *   (`author.login == "sthanfv"`), `html_url` con regex exacta sin query/fragment, validación del activo APK
 *   oficial, extracción de huella SHA-256 publicada y sanitización anti-BiDi / anti-inyección.
 */
object SecureAppUpdateChecker {
  const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/sthanfv/NextScan/releases/latest"
  private const val ALLOWED_API_HOST = "api.github.com"
  private const val ALLOWED_REPO_OWNER = "sthanfv"
  private const val CANONICAL_TAG_URL_BASE = "https://github.com/sthanfv/NextScan/releases/tag/"
  private const val CONNECT_TIMEOUT_MS = 8_000
  private const val READ_TIMEOUT_MS = 8_000
  private const val MAX_RESPONSE_BYTES = 128 * 1024
  private const val MAX_NOTES_LENGTH = 420
  private const val MAX_FULL_NOTES_LENGTH = 12_000

  private val SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")
  private val ALLOWED_RELEASE_TAG_URL_REGEX = Regex("""^https://github\.com/sthanfv/NextScan/releases/tag/v\d+\.\d+\.\d+$""")
  private val ALLOWED_APK_ASSET_NAME_REGEX = Regex("""^NextScan-v\d+\.\d+\.\d+-[A-Za-z0-9._-]+\.apk$""")
  private val ALLOWED_APK_DOWNLOAD_URL_REGEX =
    Regex("""^https://github\.com/sthanfv/NextScan/releases/download/v\d+\.\d+\.\d+/NextScan-v\d+\.\d+\.\d+-[A-Za-z0-9._-]+\.apk$""")
  private val SHA256_REGEX = Regex("""SHA-256[:\s`\*]+([0-9A-Fa-f]{64})""")
  private val BIDI_AND_CONTROL_REGEX = Regex("""[\u0000-\u001F\u007F\u202A-\u202E\u2066-\u2069]""")
  private val INLINE_URL_REGEX = Regex("""https?://\S+""")

  /** Consulta GitHub Releases en `Dispatchers.IO` aplicando verificación estricta de ida y vuelta. */
  suspend fun checkForUpdates(
    context: Context,
    currentVersion: String,
  ): AppUpdateCheckResult =
    withContext(Dispatchers.IO) {
      val fetchResult =
        runCancelSafeCatching {
          val url = URL(LATEST_RELEASE_API_URL)
          require(
            url.protocol.equals("https", ignoreCase = true) &&
              url.host.equals(ALLOWED_API_HOST, ignoreCase = true) &&
              url.port == -1 &&
              url.query == null,
          ) { "Destino de actualización no autorizado." }

          val conn = (url.openConnection() as? HttpsURLConnection)
            ?: throw IOException("No se pudo abrir una conexión cifrada HTTPS.")
          try {
            // Exige verificación estándar de hostname y TLS moderno
            conn.hostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
            runCancelSafeCatching { SSLContext.getInstance("TLSv1.3") }
              .recoverCatching { SSLContext.getInstance("TLSv1.2") }
              .onSuccess { ctx ->
                ctx.init(null, null, null)
                conn.sslSocketFactory = ctx.socketFactory
              }

            conn.requestMethod = "GET"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            conn.setRequestProperty("User-Agent", "NextScan/${normalizeVersion(currentVersion)}")
            conn.setRequestProperty("Cache-Control", "no-store")

            val code = conn.responseCode
            when (code) {
              HttpURLConnection.HTTP_OK -> {
                val contentType = conn.contentType.orEmpty().lowercase()
                if (!contentType.contains("application/json")) {
                  return@runCancelSafeCatching AppUpdateCheckResult.Error(
                    "Respuesta inesperada del servidor: se bloqueó por seguridad.",
                  )
                }
                val body = readBoundedUtf8(conn)
                parseLatestReleaseResponse(currentVersion, body)
              }
              HttpURLConnection.HTTP_FORBIDDEN ->
                AppUpdateCheckResult.Error("GitHub limitó temporalmente las consultas. Inténtalo de nuevo en unos minutos.")
              HttpURLConnection.HTTP_NOT_FOUND ->
                AppUpdateCheckResult.Error("No se encontró ninguna versión publicada en el repositorio oficial.")
              in 300..399 ->
                AppUpdateCheckResult.Error("Se bloqueó una redirección inesperada al consultar actualizaciones.")
              else ->
                AppUpdateCheckResult.Error("El servidor respondió con un error inesperado (HTTP $code).")
            }
          } finally {
            conn.disconnect()
          }
        }
      fetchResult.getOrElse { err ->
        AppUpdateCheckResult.Error(toFriendlyErrorMessage(context, err))
      }
    }

  /**
   * Analiza y valida estrictamente el JSON de GitHub Releases antes de mostrar nada al usuario.
   */
  fun parseLatestReleaseResponse(currentVersion: String, rawJson: String): AppUpdateCheckResult {
    if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_RESPONSE_BYTES) {
      return AppUpdateCheckResult.Error("La respuesta del servidor supera el límite seguro permitido.")
    }
    val json =
      runCancelSafeCatching { JSONObject(rawJson) }.getOrElse {
        return AppUpdateCheckResult.Error("La información recibida de GitHub no tiene un formato válido.")
      }

    if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) {
      val ver = normalizeVersion(currentVersion)
      return AppUpdateCheckResult.UpToDate(currentVersion = ver, latestVersion = ver)
    }

    // Verificación estricta fail-closed: toda publicación oficial debe declarar author.login válido
    val authorLogin = json.optJSONObject("author")?.optString("login", "")?.trim().orEmpty()
    if (!authorLogin.equals(ALLOWED_REPO_OWNER, ignoreCase = true)) {
      return AppUpdateCheckResult.Error("La versión publicada no proviene del autor oficial del proyecto.")
    }

    val latestNormalized = parseSemVer(json.optString("tag_name", "").trim())
      ?: return AppUpdateCheckResult.Error("La última versión publicada no usa un formato válido.")
    val currentNormalized = parseSemVer(currentVersion)
      ?: return AppUpdateCheckResult.Error("No se pudo leer la versión instalada de la aplicación.")

    val latestText = "${latestNormalized.first}.${latestNormalized.second}.${latestNormalized.third}"
    val currentText = "${currentNormalized.first}.${currentNormalized.second}.${currentNormalized.third}"

    return if (compareSemVer(currentNormalized, latestNormalized) < 0) {
      val candidateUrl = json.optString("html_url", "").trim()
      val safeUrl =
        if (isAllowedReleaseUrl(candidateUrl)) candidateUrl
        else "${CANONICAL_TAG_URL_BASE}v$latestText"

      val rawBody = json.optString("body", "")
      val expectedSha256 = extractSha256(rawBody)
      val verifiedAssetName = extractVerifiedApkAssetName(json.optJSONArray("assets"), latestText)
      val rawTitle = sanitizePlainText(json.optString("name", ""), maxLen = 72).ifBlank { "NextScan v$latestText" }
      val summary = sanitizeReleaseNotes(rawBody)
      val fullNotes = sanitizeFullReleaseNotes(rawBody)

      AppUpdateCheckResult.UpdateAvailable(
        currentVersion = currentText,
        latestVersion = latestText,
        releaseUrl = safeUrl,
        releaseTitle = rawTitle,
        releaseNotesSummary = summary,
        expectedApkSha256 = expectedSha256,
        verifiedAssetName = verifiedAssetName,
        fullReleaseNotes = fullNotes,
      )
    } else {
      AppUpdateCheckResult.UpToDate(currentVersion = currentText, latestVersion = latestText)
    }
  }

  /** Verifica de forma estricta que el enlace sea exactamente una página oficial `/releases/tag/vX.Y.Z`. */
  fun isAllowedReleaseUrl(url: String): Boolean = ALLOWED_RELEASE_TAG_URL_REGEX.matches(url.trim())

  /** Verifica que la URL de descarga del APK pertenezca al Release oficial exacto sin parámetros extra. */
  fun isAllowedApkDownloadUrl(url: String): Boolean = ALLOWED_APK_DOWNLOAD_URL_REGEX.matches(url.trim())

  /** Extrae una huella SHA-256 válida (64 caracteres hexadecimales) si está publicada en las notas. */
  fun extractSha256(rawBody: String): String? =
    SHA256_REGEX.find(rawBody)?.groupValues?.get(1)?.uppercase()

  /** Compara dos ternas SemVer `(major, minor, patch)`. Devuelve `< 0` si `a < b`. */
  fun compareSemVer(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int =
    compareValuesBy(a, b, { it.first }, { it.second }, { it.third })

  /** Extrae `(major, minor, patch)` si la cadena cumple SemVer estricto (`x.y.z` o `vx.y.z`). */
  fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
    val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patch = match.groupValues[3].toIntOrNull() ?: return null
    return Triple(major, minor, patch)
  }

  private fun extractVerifiedApkAssetName(assets: JSONArray?, expectedVersion: String): String? {
    if (assets == null) return null
    for (i in 0 until assets.length()) {
      val obj = assets.optJSONObject(i) ?: continue
      val name = obj.optString("name", "").trim()
      val dlUrl = obj.optString("browser_download_url", "").trim()
      if (
        name.startsWith("NextScan-v$expectedVersion-") &&
        ALLOWED_APK_ASSET_NAME_REGEX.matches(name) &&
        isAllowedApkDownloadUrl(dlUrl)
      ) {
        return name
      }
    }
    return null
  }

  private fun normalizeVersion(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

  private fun sanitizePlainText(raw: String, maxLen: Int): String =
    raw.replace(BIDI_AND_CONTROL_REGEX, "").replace(Regex("\\s+"), " ").trim().take(maxLen)

  private fun sanitizeReleaseNotes(raw: String): String {
    if (raw.isBlank()) return "Nueva versión disponible con mejoras y correcciones."
    val cleaned =
      raw
        .replace(Regex("```[\\s\\S]*?```"), "")
        .replace(INLINE_URL_REGEX, "")
        .replace(BIDI_AND_CONTROL_REGEX, "")
        .replace(Regex("[`*_#>]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    return if (cleaned.length <= MAX_NOTES_LENGTH) cleaned
    else cleaned.take(MAX_NOTES_LENGTH).trimEnd() + "…"
  }

  /**
   * Conserva el texto íntegro de las notas de esa versión (con saltos de línea y viñetas limpias)
   * aplicando la misma sanitización estricta contra bloques de código, URLs y caracteres BiDi.
   */
  private fun sanitizeFullReleaseNotes(raw: String): String {
    if (raw.isBlank()) return "Nueva versión disponible con mejoras y correcciones."
    val normalized =
      raw
        .replace("\r\n", "\n")
        .replace("\r", "\n")
        .replace(Regex("```[\\s\\S]*?```"), "")
        .replace(INLINE_URL_REGEX, "")
        .lines()
        .map { line ->
          line
            .replace(BIDI_AND_CONTROL_REGEX, "")
            .replace(Regex("[`*_#>]"), "")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
        }
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
    if (normalized.isBlank()) return "Nueva versión disponible con mejoras y correcciones."
    return if (normalized.length <= MAX_FULL_NOTES_LENGTH) normalized
    else normalized.take(MAX_FULL_NOTES_LENGTH).trimEnd()
  }

  private fun readBoundedUtf8(conn: HttpsURLConnection): String {
    val input = conn.inputStream ?: throw IOException("Respuesta vacía del servidor.")
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var total = 0
    input.use { stream ->
      while (true) {
        val read = stream.read(buffer)
        if (read <= 0) break
        total += read
        if (total > MAX_RESPONSE_BYTES) {
          throw IOException("La respuesta de actualización supera el tamaño máximo permitido.")
        }
        out.write(buffer, 0, read)
      }
    }
    return out.toString(Charsets.UTF_8.name())
  }

  private fun toFriendlyErrorMessage(context: Context, err: Throwable): String =
    when (err) {
      is SSLException ->
        "La conexión cifrada con GitHub no es segura o fue alterada. Se bloqueó por protección."
      is SocketTimeoutException ->
        "La consulta tardó demasiado. Verifica tu conexión e inténtalo de nuevo."
      is UnknownHostException ->
        if (!hasActiveNetwork(context)) {
          "Sin conexión a internet. Conéctate a Wi-Fi o datos móviles para buscar actualizaciones."
        } else {
          "No se pudo conectar con GitHub. Revisa si tu teléfono o cortafuegos bloquea la red para NextScan."
        }
      is IOException ->
        err.message?.takeIf { it.contains("tamaño máximo") || it.contains("cifrada") }
          ?: "No se pudo completar la consulta de actualizaciones. Revisa tu conexión o permisos de red."
      else -> "No se pudo verificar si hay actualizaciones disponibles."
    }

  private fun hasActiveNetwork(context: Context): Boolean =
    runCancelSafeCatching {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@runCancelSafeCatching false
      val net = cm.activeNetwork ?: return@runCancelSafeCatching false
      val caps = cm.getNetworkCapabilities(net) ?: return@runCancelSafeCatching false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)
}
