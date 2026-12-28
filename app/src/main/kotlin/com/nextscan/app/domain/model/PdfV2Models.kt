package com.nextscan.app.domain.model

/**
 * Palabra reconocida por OCR con su caja normalizada `[0..1]` respecto a la esquina superior izquierda
 * de la página, usada para incrustar la capa invisible `3 Tr` en PDFs buscables.
 */
data class OcrWordBoxSpec(
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
  val text: String,
)

/**
 * Rectángulo normalizado `[0..1]` para aplicar censura irreversible (redacción destructiva)
 * eliminando los operadores de texto subyacentes y cubriendo con negro opaco.
 */
data class PdfRedactionRect(
  val xNorm: Float,
  val yNorm: Float,
  val widthNorm: Float,
  val heightNorm: Float,
)

/**
 * Resultado clasificado de la inspección de seguridad de un documento PDF entrante:
 * permite distinguir entre PDFs listos, cifrados con contraseña, saneables en Modo Lectura Segura
 * (formularios oficiales o scripts inofensivos neutralizables) y amenazas críticas rechazadas.
 */
sealed interface PdfSecurityVerdict {
  data object Valid : PdfSecurityVerdict

  data object EncryptedRequiresPassword : PdfSecurityVerdict {
    const val detailEs: String = "Este PDF está protegido con contraseña."
  }

  data class SanitizableActiveContent(
    val detectedFeatures: List<String>,
  ) : PdfSecurityVerdict

  data class RejectedUnsafe(
    val reason: String,
  ) : PdfSecurityVerdict {
    val reasonEs: String get() = reason
  }
}

/**
 * Diccionario de idioma OCR sin conexión disponible en el almacenamiento privado de NextScan.
 */
data class OcrLanguagePack(
  val code: String,
  val displayName: String,
  val isBundled: Boolean,
  val isActive: Boolean = false,
  val sizeBytes: Long = 0L,
  val displayNameEn: String = displayName,
)

/**
 * Preferencia de idioma de la interfaz de usuario de NextScan.
 */
enum class AppLanguageOption(
  val code: String,
  val labelEs: String,
  val labelEn: String,
) {
  SYSTEM("system", "Automático (Sistema)", "Automatic (System)"),
  SPANISH("es", "Español", "Spanish (Español)"),
  ENGLISH("en", "Inglés (English)", "English"),
  ;

  companion object {
    fun fromCode(raw: String?): AppLanguageOption =
      entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: SYSTEM
  }
}
