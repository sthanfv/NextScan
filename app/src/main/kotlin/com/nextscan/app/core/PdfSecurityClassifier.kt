package com.nextscan.app.core

import com.nextscan.app.domain.model.PdfSecurityVerdict

/**
 * Clasificador granular de seguridad PDF v2.0.0:
 * permite distinguir documentos limpios, protegidos con contraseña (para mostrar el diálogo de
 * desbloqueo), formularios/scripts neutralizables en Modo Lectura Segura (`/JS`, `/AA`, `/XFA`)
 * y amenazas críticas irrecuperables (`/Launch`, `/SubmitForm`, `/OpenAction` + `/URI`).
 */
object PdfSecurityClassifier {

  private const val MIN_PDF_BYTES = 14
  private val CRITICAL_THREAT_TOKENS = setOf("Launch", "SubmitForm", "ImportData", "GoToR", "GoToE")
  private val SANITIZABLE_TOKENS =
    mapOf(
      "JavaScript" to "JavaScript embebido",
      "JS" to "Script de validación (/JS)",
      "AA" to "Acciones automáticas (/AA)",
      "OpenAction" to "Acción al abrir (/OpenAction)",
      "XFA" to "Formulario dinámico (/XFA)",
      "RichMedia" to "Contenido multimedia activo (/RichMedia)",
    )

  /** Clasifica los bytes de un PDF sin bloquear innecesariamente PDFs cifrados o formularios saneables. */
  fun classifyPdfBytes(bytes: ByteArray, maxBytes: Int = DocumentSecurityValidator.MAX_PDF_BYTES): PdfSecurityVerdict {
    if (bytes.isEmpty()) {
      return PdfSecurityVerdict.RejectedUnsafe("El archivo está vacío. Verifica que se haya descargado completo.")
    }
    if (bytes.size > maxBytes) {
      val mb = maxBytes / (1024 * 1024)
      return PdfSecurityVerdict.RejectedUnsafe(
        "El archivo supera el límite seguro de $mb MB. Divide el documento en partes más pequeñas.",
      )
    }
    if (bytes.size < MIN_PDF_BYTES) {
      return PdfSecurityVerdict.RejectedUnsafe("El archivo elegido no es un documento PDF válido.")
    }
    val head = String(bytes.copyOfRange(0, minOf(1024, bytes.size)), Charsets.ISO_8859_1)
    if (!head.contains("%PDF-")) {
      return PdfSecurityVerdict.RejectedUnsafe("El archivo elegido no es un documento PDF válido.")
    }
    val tailStart = (bytes.size - 4096).coerceAtLeast(0)
    val tail = String(bytes.copyOfRange(tailStart, bytes.size), Charsets.ISO_8859_1)
    if (!tail.contains("%%EOF")) {
      return PdfSecurityVerdict.RejectedUnsafe("El archivo PDF está incompleto o dañado.")
    }

    val scan = PdfDictionaryTokenScanner.scanBytes(bytes)
    val tokens = scan.tokens
    if ("Encrypt" in tokens) {
      return PdfSecurityVerdict.EncryptedRequiresPassword
    }
    if (tokens.any { it in CRITICAL_THREAT_TOKENS }) {
      return PdfSecurityVerdict.RejectedUnsafe(
        "Por tu seguridad, este archivo fue bloqueado porque contiene acciones externas o comandos peligrosos.",
      )
    }
    if (("OpenAction" in tokens || "AA" in tokens) && "URI" in tokens) {
      return PdfSecurityVerdict.RejectedUnsafe(
        "Por tu seguridad, este archivo fue bloqueado porque intenta abrir enlaces externos automáticamente.",
      )
    }
    val detected = SANITIZABLE_TOKENS.entries.filter { it.key in tokens }.map { it.value }.distinct()
    if (detected.isNotEmpty()) {
      return PdfSecurityVerdict.SanitizableActiveContent(detected)
    }
    if (scan.hasUninspectableObjStm) {
      return PdfSecurityVerdict.RejectedUnsafe(
        "Por tu seguridad, este archivo fue bloqueado porque contiene bloques internos comprimidos no verificables.",
      )
    }
    return PdfSecurityVerdict.Valid
  }
}
