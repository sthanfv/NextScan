package com.nextscan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.nextscan.app.core.DocumentSecurityValidator

/** Resultado tipado de un `Intent` entrante hacia NextScan (PDFs o imágenes compartidas). */
sealed interface IncomingSharePayload {
  data class PdfUris(val uris: List<Uri>, val isQuickView: Boolean = false) : IncomingSharePayload
  data class ImageUris(val uris: List<Uri>) : IncomingSharePayload
}

/**
 * Extrae, clasifica y valida de forma segura las URIs de `ACTION_VIEW`, `ACTION_SEND` y
 * `ACTION_SEND_MULTIPLE` respetando las APIs modernas desde Android 13 (API 33+).
 */
object IncomingIntentParser {

  /** Extrae y clasifica URIs sin validar contexto (útil para inspección ligera). */
  fun parse(intent: Intent?): IncomingSharePayload? {
    val action = intent?.action ?: return null
    val mime = intent.type.orEmpty().trim()
    val uris =
      when (action) {
        Intent.ACTION_VIEW -> listOfNotNull(intent.data)
        Intent.ACTION_SEND -> listOfNotNull(extractParcelableUri(intent, Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> extractParcelableUriList(intent, Intent.EXTRA_STREAM)
        else -> emptyList()
      }.distinct()
    if (uris.isEmpty()) return null
    val hasPdfExtension =
      uris.all { uri ->
        val cleanLast = uri.lastPathSegment.orEmpty().substringBefore('?').substringBefore('#').lowercase()
        val cleanFull = uri.toString().substringBefore('?').substringBefore('#').lowercase()
        cleanLast.endsWith(".pdf") || cleanFull.endsWith(".pdf")
      }
    val isGenericViewPdf =
      action == Intent.ACTION_VIEW &&
        (
          ((mime.isBlank() || mime == "*/*") && (uris.all { it.scheme.equals("content", ignoreCase = true) } || hasPdfExtension)) ||
            (mime.equals("application/octet-stream", ignoreCase = true) && hasPdfExtension)
          )
    val payload =
      when {
        mime.contains("pdf", ignoreCase = true) || isGenericViewPdf ->
          IncomingSharePayload.PdfUris(uris, isQuickView = action == Intent.ACTION_VIEW && uris.size == 1)
        mime.startsWith("image/", ignoreCase = true) -> IncomingSharePayload.ImageUris(uris)
        else -> null
      }
    if (payload != null) {
      intent.action = null
      intent.data = null
      intent.clipData = null
      intent.removeExtra(Intent.EXTRA_STREAM)
    }
    return payload
  }

  /** Extrae y valida esquema, autoridad y límite de lote de cualquier `Intent` entrante. */
  fun parseValidated(context: Context, intent: Intent?): Result<IncomingSharePayload?> {
    val parsed = parse(intent) ?: return Result.success(null)
    return when (parsed) {
      is IncomingSharePayload.PdfUris ->
        DocumentSecurityValidator.validateIncomingUris(
          context = context,
          uris = parsed.uris,
          maxCount = DocumentSecurityValidator.MAX_IMPORT_PDF_BATCH,
        ).map { IncomingSharePayload.PdfUris(it, isQuickView = parsed.isQuickView) }
      is IncomingSharePayload.ImageUris ->
        DocumentSecurityValidator.validateIncomingUris(
          context = context,
          uris = parsed.uris,
          maxCount = DocumentSecurityValidator.MAX_IMPORT_IMAGE_BATCH,
        ).map { IncomingSharePayload.ImageUris(it) }
    }
  }

  private fun extractParcelableUri(intent: Intent, key: String): Uri? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(key, Uri::class.java)
    } else {
      @Suppress("DEPRECATION")
      intent.getParcelableExtra(key)
    }

  private fun extractParcelableUriList(intent: Intent, key: String): List<Uri> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
    } else {
      @Suppress("DEPRECATION")
      intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
    }
}
