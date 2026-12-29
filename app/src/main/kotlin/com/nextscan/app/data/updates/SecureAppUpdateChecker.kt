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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Resultado tipado de la verificación manual de actualizaciones contra GitHub Releases. */
sealed interface AppUpdateCheckResult {
  data class UpdateAvailable(
    val currentVersion: String,
    val latestVersion: String,
    val releaseUrl: String,
    val releaseTitle: String,
    val releaseNotesSummary: String,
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
 * Verificador manual y seguro de actualizaciones de NextScan contra la API pública oficial
 * de GitHub Releases (`api.github.com`).
 *
 * Principios de seguridad y privacidad:
 * - Nunca se ejecuta en segundo plano: solo responde a una pulsación explícita del usuario.
 * - Host HTTPS fijo (`api.github.com`), sin seguir redirecciones (`instanceFollowRedirects = false`).
 * - Lectura acotada (`128 KB`), tiempos de espera estrictos (`8 s`) y validación de URLs de salida.
 * - No descarga ni instala APKs automáticamente ni requiere `REQUEST_INSTALL_PACKAGES`.
 */
object SecureAppUpdateChecker {
  const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/sthanfv/NextScan/releases/latest"
  private const val ALLOWED_API_HOST = "api.github.com"
  const val ALLOWED_RELEASE_URL_PREFIX = "https://github.com/sthanfv/NextScan/releases/"
  private const val CANONICAL_TAG_URL_BASE = "https://github.com/sthanfv/NextScan/releases/tag/"
  private const val CONNECT_TIMEOUT_MS = 8_000
  private const val READ_TIMEOUT_MS = 8_000
  private const val MAX_RESPONSE_BYTES = 128 * 1024
  private const val MAX_NOTES_LENGTH = 480
  private val SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")

  /** Consulta GitHub Releases en `Dispatchers.IO` y compara contra `currentVersion`. */
  suspend fun checkForUpdates(
    context: Context,
    currentVersion: String,
  ): AppUpdateCheckResult =
    withContext(Dispatchers.IO) {
      val fetchResult =
        runCancelSafeCatching {
          val url = URL(LATEST_RELEASE_API_URL)
          require(url.protocol.equals("https", ignoreCase = true) && url.host.equals(ALLOWED_API_HOST, ignoreCase = true)) {
            "Destino de actualización no autorizado."
          }
          val conn = (url.openConnection() as? HttpsURLConnection)
            ?: throw IOException("No se pudo abrir una conexión cifrada HTTPS.")
          try {
            conn.requestMethod = "GET"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            conn.setRequestProperty("User-Agent", "NextScan/$currentVersion")

            val code = conn.responseCode
            when (code) {
              HttpURLConnection.HTTP_OK -> {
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
   * Analiza el JSON de GitHub Releases validando versión SemVer, ausencia de borradores/pre-lanzamientos
   * y confinamiento estricto de `html_url` al repositorio oficial.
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
      return AppUpdateCheckResult.UpToDate(currentVersion = normalizeVersion(currentVersion), latestVersion = normalizeVersion(currentVersion))
    }

    val rawTag = json.optString("tag_name", "").trim()
    val latestNormalized = parseSemVer(rawTag)
      ?: return AppUpdateCheckResult.Error("La última versión publicada no usa un formato válido.")
    val currentNormalized = parseSemVer(currentVersion)
      ?: return AppUpdateCheckResult.Error("No se pudo leer la versión instalada de la aplicación.")

    val latestText = "${latestNormalized.first}.${latestNormalized.second}.${latestNormalized.third}"
    val currentText = "${currentNormalized.first}.${currentNormalized.second}.${currentNormalized.third}"

    return if (compareSemVer(currentNormalized, latestNormalized) < 0) {
      val candidateUrl = json.optString("html_url", "").trim()
      val safeUrl =
        if (isAllowedReleaseUrl(candidateUrl)) candidateUrl
        else "$CANONICAL_TAG_URL_BASE$latestText".replace("/tag/", "/tag/v")
      val rawTitle = json.optString("name", "").trim().ifBlank { "NextScan v$latestText" }.take(80)
      val rawBody = sanitizeReleaseNotes(json.optString("body", ""))
      AppUpdateCheckResult.UpdateAvailable(
        currentVersion = currentText,
        latestVersion = latestText,
        releaseUrl = safeUrl,
        releaseTitle = rawTitle,
        releaseNotesSummary = rawBody,
      )
    } else {
      AppUpdateCheckResult.UpToDate(currentVersion = currentText, latestVersion = latestText)
    }
  }

  /** Valida que el enlace pertenezca estrictamente a los Releases HTTPS oficiales de NextScan. */
  fun isAllowedReleaseUrl(url: String): Boolean =
    url.startsWith(ALLOWED_RELEASE_URL_PREFIX, ignoreCase = false) &&
      !url.contains(' ') &&
      !url.contains('\n') &&
      !url.contains('\r')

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

  private fun normalizeVersion(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

  private fun sanitizeReleaseNotes(raw: String): String {
    if (raw.isBlank()) return "Nueva versión disponible con mejoras y correcciones."
    val cleaned =
      raw
        .replace(Regex("```[\\s\\S]*?```"), "")
        .replace(Regex("[`*_#>]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    return if (cleaned.length <= MAX_NOTES_LENGTH) cleaned
    else cleaned.take(MAX_NOTES_LENGTH).trimEnd() + "…"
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
