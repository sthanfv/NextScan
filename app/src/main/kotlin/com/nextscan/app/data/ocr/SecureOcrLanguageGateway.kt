package com.nextscan.app.data.ocr

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.Immutable
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.domain.model.OcrLanguagePack
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Opción oficial descargable de idioma OCR (`tessdata_fast`). */
@Immutable
data class OfficialOcrPackOption(
  val code: String,
  val nameEs: String,
  val nameEn: String,
  val approxSizeLabel: String,
  val expectedSha256: String,
)

/**
 * Pasarela HTTPS endurecida *fail-closed* para descargar en 1 toque diccionarios oficiales
 * `.traineddata` (`tesseract-ocr/tessdata_fast` tag `4.1.0`), únicamente cuando el usuario lo solicita:
 * - Commit inmutable (`65727574dfcd264acbb0c3e07860e4e9e9b22185`), host estricto (`raw.githubusercontent.com`),
 *   redirecciones acotadas (`<= 2`) a hosts oficiales de GitHub, TLS 1.2/1.3, sin caché ni cookies.
 * - Validación rigurosa del payload: tamaño (`100 KB .. 25 MB`), sin prefijos HTML/JSON, cabecera
 *   binaria Tessdata, tabla de offsets coherente y **huella SHA-256 exacta** antes de instalar.
 */
object SecureOcrLanguageGateway {

  const val MIN_OFFICIAL_PACK_BYTES = 100 * 1024
  const val MAX_OFFICIAL_PACK_BYTES = 25 * 1024 * 1024
  const val PINNED_TESSDATA_COMMIT = "65727574dfcd264acbb0c3e07860e4e9e9b22185"
  private const val CONNECT_TIMEOUT_MS = 10_000
  private const val READ_TIMEOUT_MS = 20_000
  private const val MAX_REDIRECTS = 2
  private const val BASE_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$PINNED_TESSDATA_COMMIT/"
  private const val PRIMARY_HOST = "raw.githubusercontent.com"
  private val ALLOWED_REDIRECT_HOSTS = setOf("raw.githubusercontent.com", "github.com", "objects.githubusercontent.com")
  private val PRIMARY_PATH_REGEX = Regex("""^/tesseract-ocr/tessdata_fast/$PINNED_TESSDATA_COMMIT/[a-z]{3}\.traineddata$""")

  /** Catálogo curado de paquetes oficiales ligeros (`tessdata_fast` `4.1.0` con SHA-256 verificado). */
  val OFFICIAL_CATALOG: List<OfficialOcrPackOption> =
    listOf(
      OfficialOcrPackOption(
        code = "eng",
        nameEs = "Inglés (English)",
        nameEn = "English",
        approxSizeLabel = "~4.1 MB",
        expectedSha256 = "7D4322BD2A7749724879683FC3912CB542F19906C83BCC1A52132556427170B2",
      ),
      OfficialOcrPackOption(
        code = "por",
        nameEs = "Portugués (Português)",
        nameEn = "Portuguese",
        approxSizeLabel = "~2.0 MB",
        expectedSha256 = "C4932B937207A9514B7514D518B931A99938C02A28A5A5A553F8599ED58B7DEB",
      ),
      OfficialOcrPackOption(
        code = "fra",
        nameEs = "Francés (Français)",
        nameEn = "French",
        approxSizeLabel = "~1.1 MB",
        expectedSha256 = "CED037562E8C80C13122DECE28DD477D399AF80911A28791A66A63AC1E3445CA",
      ),
      OfficialOcrPackOption(
        code = "deu",
        nameEs = "Alemán (Deutsch)",
        nameEn = "German",
        approxSizeLabel = "~1.5 MB",
        expectedSha256 = "19D219BBB6672C869D20A9636C6816A81EB9A71796CB93EBE0CB1530E2CDB22D",
      ),
      OfficialOcrPackOption(
        code = "ita",
        nameEs = "Italiano",
        nameEn = "Italian",
        approxSizeLabel = "~2.7 MB",
        expectedSha256 = "B8F89E1E785118DAC4D51AE042C029A64EDB5C3EE42EF73027A6D412748D8827",
      ),
      OfficialOcrPackOption(
        code = "cat",
        nameEs = "Catalán",
        nameEn = "Catalan",
        approxSizeLabel = "~1.1 MB",
        expectedSha256 = "250DB73CD5B380D2798581295DC12F20D0828CDB335A65D833D12DFDBF57117D",
      ),
    )

  /** Construye la URL canónica oficial únicamente para códigos presentes en [OFFICIAL_CATALOG]. */
  fun canonicalUrlForCode(code: String): String? {
    val clean = code.trim().lowercase()
    return if (OFFICIAL_CATALOG.any { it.code == clean }) "$BASE_URL$clean.traineddata" else null
  }

  /** Valida estrictamente que una URL inicial o redirección pertenezca a los hosts oficiales sin parámetros. */
  fun isAllowedDownloadUrl(rawUrl: String, isRedirect: Boolean = false): Boolean {
    val url = runCatching { URL(rawUrl.trim()) }.getOrNull() ?: return false
    if (!url.protocol.equals("https", ignoreCase = true) || url.port != -1 || url.query != null || url.ref != null) {
      return false
    }
    val host = url.host.lowercase()
    return if (isRedirect) {
      host in ALLOWED_REDIRECT_HOSTS
    } else {
      host == PRIMARY_HOST && PRIMARY_PATH_REGEX.matches(url.path)
    }
  }

  /** Calcula la huella SHA-256 en hexadecimal en mayúsculas de un arreglo de bytes. */
  fun computeSha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val hex = CharArray(digest.size * 2)
    val alphabet = "0123456789ABCDEF"
    for (i in digest.indices) {
      val v = digest[i].toInt() and 0xFF
      hex[i * 2] = alphabet[v ushr 4]
      hex[i * 2 + 1] = alphabet[v and 0x0F]
    }
    return String(hex)
  }

  /** Verifica tamaño, ausencia de HTML/JSON, firma Tessdata, tabla de offsets y huella SHA-256 opcional. */
  fun validateDownloadedPayload(
    bytes: ByteArray,
    manager: OcrLanguageManager,
    minBytes: Int = MIN_OFFICIAL_PACK_BYTES,
    expectedSha256: String? = null,
  ): Result<Unit> =
    runCatching {
      require(bytes.size >= minBytes) { "El diccionario descargado es demasiado pequeño o está incompleto." }
      require(bytes.size <= MAX_OFFICIAL_PACK_BYTES) { "El diccionario supera el límite seguro de 25 MB." }
      val head = bytes.copyOfRange(0, bytes.size.coerceAtMost(16)).toString(Charsets.ISO_8859_1).trimStart().lowercase()
      require(!head.startsWith("<html") && !head.startsWith("<!doc") && !head.startsWith("{")) {
        "El servidor devolvió contenido inesperado en lugar de un diccionario OCR."
      }
      require(manager.hasValidTrainedDataHeader(bytes)) {
        "La firma binaria del diccionario OCR no es válida."
      }
      val entryCount =
        (bytes[0].toInt() and 0xFF) or
          ((bytes[1].toInt() and 0xFF) shl 8) or
          ((bytes[2].toInt() and 0xFF) shl 16) or
          ((bytes[3].toInt() and 0xFF) shl 24)
      require(entryCount in 1..32 && 4L + entryCount.toLong() * 8L <= bytes.size.toLong()) {
        "La tabla interna del diccionario OCR está corrupta."
      }
      if (!expectedSha256.isNullOrBlank()) {
        val actual = computeSha256Hex(bytes)
        require(actual.equals(expectedSha256.trim(), ignoreCase = true)) {
          "La huella SHA-256 del diccionario OCR no coincide. Se descartó por seguridad."
        }
      }
    }

  /** Descarga, verifica (incluyendo SHA-256 *fail-closed*) e instala atómicamente un diccionario oficial. */
  suspend fun downloadAndInstallPack(
    context: Context,
    code: String,
    manager: OcrLanguageManager,
    onProgress: (Int) -> Unit = {},
  ): Result<OcrLanguagePack> =
    withContext(Dispatchers.IO) {
      val cleanCode = code.trim().lowercase()
      val option =
        OFFICIAL_CATALOG.firstOrNull { it.code == cleanCode }
          ?: return@withContext Result.failure(IllegalArgumentException("Idioma OCR no autorizado para descarga automática."))
      val initialUrl =
        canonicalUrlForCode(cleanCode)
          ?: return@withContext Result.failure(IllegalArgumentException("Idioma OCR no autorizado para descarga automática."))
      val res =
        runCancelSafeCatching {
          val bytes = fetchBytesBounded(initialUrl, onProgress)
          validateDownloadedPayload(
            bytes = bytes,
            manager = manager,
            expectedSha256 = option.expectedSha256,
          ).getOrThrow()
          manager.importTrainedDataBytes(cleanCode, bytes).getOrThrow()
        }
      res.recoverCatching { err ->
        throw IOException(toFriendlyError(context, err), err)
      }
    }

  private suspend fun fetchBytesBounded(initialUrl: String, onProgress: (Int) -> Unit): ByteArray {
    var currentUrl = initialUrl
    var redirectCount = 0
    while (true) {
      require(isAllowedDownloadUrl(currentUrl, isRedirect = redirectCount > 0)) {
        "Se bloqueó una dirección de descarga no autorizada."
      }
      val conn = (URL(currentUrl).openConnection() as? HttpsURLConnection)
        ?: throw IOException("No se pudo abrir una conexión cifrada HTTPS.")
      try {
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
        conn.setRequestProperty("User-Agent", "NextScan-OCR")
        conn.setRequestProperty("Cache-Control", "no-store")

        val code = conn.responseCode
        if (code in 300..399) {
          val location = conn.getHeaderField("Location").orEmpty()
          if (location.isBlank() || redirectCount >= MAX_REDIRECTS || !isAllowedDownloadUrl(location, isRedirect = true)) {
            throw IOException("Se bloqueó una redirección no segura al descargar el diccionario.")
          }
          currentUrl = location
          redirectCount++
          continue
        }
        if (code != HttpURLConnection.HTTP_OK) {
          throw IOException("El servidor no pudo entregar el diccionario (HTTP $code).")
        }
        val contentType = conn.contentType.orEmpty().lowercase()
        if (contentType.contains("text/html") || contentType.contains("application/json")) {
          throw IOException("El servidor devolvió un formato inesperado en lugar del diccionario.")
        }
        val contentLen = conn.contentLengthLong
        if (contentLen > MAX_OFFICIAL_PACK_BYTES) {
          throw IOException("El diccionario supera el límite seguro de 25 MB.")
        }
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        var lastPct = -1
        conn.inputStream.use { input ->
          while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n <= 0) break
            total += n
            if (total > MAX_OFFICIAL_PACK_BYTES) throw IOException("El diccionario supera el límite seguro de 25 MB.")
            out.write(buffer, 0, n)
            if (contentLen > 0L) {
              val pct = ((total * 100L) / contentLen).toInt().coerceIn(0, 99)
              if (pct != lastPct) {
                lastPct = pct
                onProgress(pct)
              }
            }
          }
        }
        onProgress(100)
        return out.toByteArray()
      } finally {
        conn.disconnect()
      }
    }
  }

  private fun toFriendlyError(context: Context, err: Throwable): String =
    when (err) {
      is SSLException -> "La conexión cifrada para descargar el diccionario no es segura. Se bloqueó."
      is SocketTimeoutException -> "La descarga tardó demasiado. Verifica tu conexión e inténtalo de nuevo."
      is UnknownHostException ->
        if (!hasNetwork(context)) "Sin conexión a internet. Conéctate para descargar el diccionario OCR."
        else "No se pudo conectar con GitHub para descargar el diccionario OCR."
      is IllegalArgumentException -> err.message ?: "No se pudo validar el diccionario OCR."
      else -> err.message ?: "No se pudo descargar el diccionario OCR."
    }

  private fun hasNetwork(context: Context): Boolean =
    runCancelSafeCatching {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@runCancelSafeCatching false
      val net = cm.activeNetwork ?: return@runCancelSafeCatching false
      val caps = cm.getNetworkCapabilities(net) ?: return@runCancelSafeCatching false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)
}
