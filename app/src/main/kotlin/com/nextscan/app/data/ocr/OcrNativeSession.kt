package com.nextscan.app.data.ocr

import com.googlecode.tesseract.android.TessBaseAPI

/**
 * Contrato mínimo de una sesión nativa de Tesseract4Android.
 * Permite encapsular la configuración LSTM/OpenMP, exponer `stop()` para cancelación cooperativa
 * y validar concurrencia/ciclo de vida en pruebas JVM sin depender de binarios `.so`.
 */
internal interface OcrNativeSession {
  /** Carga una imagen de luminancia de 1 byte por píxel (`bpp = 1`, `bpl = width`). */
  fun setGrayscaleImage(bytes: ByteArray, width: Int, height: Int)

  /** Ejecuta el reconocimiento de texto UTF-8 sobre la imagen cargada. */
  fun extractUtf8Text(): String

  /** Ejecuta el reconocimiento estructurado HOCR con cajas por renglón. */
  fun extractHocrText(): String

  /** Limpia los resultados internos y el `Pix` nativo tras cada página sin reciclar el motor. */
  fun clear()

  /**
   * Solicita la detención cooperativa del bucle nativo de reconocimiento desde otro hilo.
   * Nunca debe invocar `recycle()` para evitar condiciones de carrera *Use-After-Free*.
   */
  fun stop()

  /** Libera definitivamente la memoria nativa (`mNativeData`). Solo debe llamarse bajo mutex. */
  fun recycle()
}

/** Implementación real sobre `TessBaseAPI` (Tesseract4Android 4.9) optimizada para Android móvil. */
internal class RealTesseractNativeSession(
  private val api: TessBaseAPI,
) : OcrNativeSession {

  override fun setGrayscaleImage(bytes: ByteArray, width: Int, height: Int) {
    api.setImage(bytes, width, height, BYTES_PER_PIXEL_GRAY, width)
  }

  override fun extractUtf8Text(): String = api.utF8Text?.trim().orEmpty()

  override fun extractHocrText(): String = api.getHOCRText(0).orEmpty()

  override fun clear() {
    runCatching { api.clear() }
  }

  override fun stop() {
    runCatching { api.stop() }
  }

  override fun recycle() {
    runCatching { api.recycle() }
  }

  companion object {
    private const val BYTES_PER_PIXEL_GRAY = 1
    private const val DEFAULT_DPI_STR = "200"

    /**
     * Inicializa `TessBaseAPI` en modo `OEM_LSTM_ONLY` (con respaldo a `init` estándar),
     * fijando DPI esperado y acotando hilos OpenMP internos para evitar sobre-suscripción de CPU.
     */
    fun open(dataPath: String, language: String, isLowRamTier: Boolean): OcrNativeSession {
      val fresh = TessBaseAPI()
      val initialized =
        runCatching { fresh.init(dataPath, language, TessBaseAPI.OEM_LSTM_ONLY) }.getOrDefault(false) ||
          runCatching { fresh.init(dataPath, language) }.getOrDefault(false)
      if (!initialized) {
        runCatching { fresh.recycle() }
        throw IllegalStateException("No se pudo iniciar el reconocimiento de texto en español.")
      }
      runCatching {
        fresh.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        fresh.setVariable("user_defined_dpi", DEFAULT_DPI_STR)
        // Limita hilos OpenMP internos para evitar picos térmicos y contención con las corrutinas
        fresh.setVariable("omp_thread_limit", if (isLowRamTier) "1" else "2")
      }
      return RealTesseractNativeSession(fresh)
    }
  }
}
