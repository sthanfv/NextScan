package com.nextscan.app.data.pdf

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Immutable
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Estado observable del motor nativo de Lectura en Voz Alta (`TextToSpeech`) 100 % offline. */
@Immutable
data class PdfReadAloudState(
  val isReady: Boolean = false,
  val isSpeaking: Boolean = false,
  val isPaused: Boolean = false,
  val speechRate: Float = 1.0f,
  val speechPitch: Float = 1.0f,
  val availableVoices: List<PdfTtsVoiceOption> = emptyList(),
  val selectedVoiceName: String? = null,
  val currentSentenceIndex: Int = 0,
  val totalSentences: Int = 0,
  val activeSentencePreview: String = "",
  val activeWordStart: Int = -1,
  val activeWordEnd: Int = -1,
  val pausedByAudioInterruption: Boolean = false,
  val errorMessage: String? = null,
)

/**
 * Controlador nativo de Lectura en Voz Alta modo audiolibro basado en `TextToSpeech` 100 % offline:
 * auto-selecciona la mejor voz local, ofrece selector de voces y tono, navegación frase anterior /
 * siguiente, seguimiento de palabra activa (`onRangeStart`), foco de audio real ante llamadas y
 * pausa automática al desconectar audífonos o Bluetooth.
 */
class PdfReadAloudController(
  private val context: Context,
  private val preferEnglish: Boolean = false,
  private val onPageCompleted: () -> Unit = {},
) {

  private val _state = MutableStateFlow(PdfReadAloudState())
  val state: StateFlow<PdfReadAloudState> = _state.asStateFlow()

  private val audioGuard = PdfReadAloudAudioGuard(context) { handleAudioInterruption() }
  private var tts: TextToSpeech? = null
  private var sentences: List<String> = emptyList()
  private var cursorIndex: Int = 0
  private var pendingTextToSpeak: String? = null
  @Volatile private var closed = false

  /** Inicializa el motor TTS del sistema de forma perezosa solo cuando el usuario pulsa Escuchar. */
  fun ensureInitialized() {
    if (closed || tts != null) return
    runCatching {
      val engine =
        TextToSpeech(context.applicationContext) { status ->
          if (closed) return@TextToSpeech
          if (status == TextToSpeech.SUCCESS) {
            configureEngine()
            _state.update { it.copy(isReady = true, errorMessage = null) }
            val queued = pendingTextToSpeak
            pendingTextToSpeak = null
            if (!queued.isNullOrBlank()) startReadingText(queued)
          } else {
            _state.update {
              it.copy(
                isReady = false,
                isSpeaking = false,
                errorMessage = "El motor de lectura en voz alta de Android no está disponible en este dispositivo.",
              )
            }
          }
        }
      tts = engine
    }.onFailure {
      _state.update {
        it.copy(
          isReady = false,
          isSpeaking = false,
          errorMessage = "No se pudo iniciar la lectura en voz alta en este dispositivo.",
        )
      }
    }
  }

  /** Inicia la lectura en voz alta del texto de la página actual dividido por oraciones. */
  fun startReadingText(rawText: String) {
    if (closed) return
    val chunks = splitIntoNaturalSentences(rawText)
    if (chunks.isEmpty()) {
      _state.update {
        it.copy(
          isSpeaking = false,
          isPaused = false,
          totalSentences = 0,
          activeSentencePreview = "",
          activeWordStart = -1,
          activeWordEnd = -1,
          pausedByAudioInterruption = false,
          errorMessage = "Esta página no contiene texto legible para leer en voz alta. Usa OCR primero.",
        )
      }
      return
    }
    sentences = chunks
    cursorIndex = 0
    _state.update {
      it.copy(
        currentSentenceIndex = 0,
        totalSentences = chunks.size,
        activeSentencePreview = chunks.first(),
        activeWordStart = -1,
        activeWordEnd = -1,
        pausedByAudioInterruption = false,
        errorMessage = null,
      )
    }
    if (!_state.value.isReady || tts == null) {
      pendingTextToSpeak = rawText
      ensureInitialized()
      return
    }
    speakFromCursor()
  }

  /** Pausa la lectura conservando la oración exacta para reanudar sin reiniciar la página. */
  fun pause() {
    if (closed || !_state.value.isSpeaking) return
    runCatching { tts?.stop() }
    audioGuard.release()
    _state.update {
      it.copy(isSpeaking = false, isPaused = true, activeWordStart = -1, activeWordEnd = -1)
    }
  }

  /** Pausa limpia provocada por una llamada entrante, nota de voz o desconexión de audífonos. */
  fun handleAudioInterruption() {
    if (closed) return
    if (_state.value.isSpeaking) {
      runCatching { tts?.stop() }
      audioGuard.release()
      _state.update {
        it.copy(
          isSpeaking = false,
          isPaused = true,
          activeWordStart = -1,
          activeWordEnd = -1,
          pausedByAudioInterruption = true,
        )
      }
    }
  }

  /** Reanuda la lectura desde la última oración pausada. */
  fun resume() {
    if (closed || sentences.isEmpty()) return
    if (cursorIndex !in sentences.indices) cursorIndex = 0
    speakFromCursor()
  }

  /** Retrocede una oración dentro de la página actual sin perder la configuración de voz. */
  fun previousSentence() {
    if (closed || sentences.isEmpty()) return
    val nextIdx = (cursorIndex - 1).coerceAtLeast(0)
    jumpToSentence(nextIdx)
  }

  /** Avanza a la siguiente oración dentro de la página actual. */
  fun nextSentence() {
    if (closed || sentences.isEmpty()) return
    val nextIdx = (cursorIndex + 1).coerceAtMost(sentences.lastIndex)
    jumpToSentence(nextIdx)
  }

  /** Detiene por completo la lectura, libera foco de audio y reinicia el cursor. */
  fun stop() {
    runCatching { tts?.stop() }
    audioGuard.release()
    sentences = emptyList()
    cursorIndex = 0
    pendingTextToSpeak = null
    _state.update {
      it.copy(
        isSpeaking = false,
        isPaused = false,
        currentSentenceIndex = 0,
        totalSentences = 0,
        activeSentencePreview = "",
        activeWordStart = -1,
        activeWordEnd = -1,
        pausedByAudioInterruption = false,
        errorMessage = null,
      )
    }
  }

  /** Ajusta la velocidad de lectura entre `0.75×` y `2.0×` aplicándola al instante si está hablando. */
  fun setSpeechRate(rate: Float) {
    val safeRate = if (rate.isFinite()) rate.coerceIn(MIN_RATE, MAX_RATE) else 1.0f
    _state.update { it.copy(speechRate = safeRate) }
    runCatching { tts?.setSpeechRate(safeRate) }
    if (_state.value.isSpeaking && cursorIndex in sentences.indices) speakFromCursor()
  }

  /** Ajusta el tono de la voz entre `0.80` (grave) y `1.30` (clara) aplicándolo al instante. */
  fun setSpeechPitch(pitch: Float) {
    val safePitch = if (pitch.isFinite()) pitch.coerceIn(MIN_PITCH, MAX_PITCH) else 1.0f
    _state.update { it.copy(speechPitch = safePitch) }
    runCatching { tts?.setPitch(safePitch) }
    if (_state.value.isSpeaking && cursorIndex in sentences.indices) speakFromCursor()
  }

  /** Selecciona una voz offline instalada en el dispositivo y continúa la lectura al instante. */
  fun selectVoice(voiceName: String) {
    if (closed || voiceName.isBlank()) return
    val engine = tts
    val matched = runCatching { engine?.voices?.firstOrNull { it.name == voiceName } }.getOrNull()
    if (matched != null) runCatching { engine?.voice = matched }
    _state.update { it.copy(selectedVoiceName = voiceName) }
    if (_state.value.isSpeaking && cursorIndex in sentences.indices) speakFromCursor()
  }

  /** Libera de forma determinista el motor nativo TTS y el foco de audio al cerrar el visor PDF. */
  fun close() {
    if (closed) return
    closed = true
    pendingTextToSpeak = null
    audioGuard.release()
    runCatching { tts?.stop() }
    runCatching { tts?.shutdown() }
    tts = null
  }

  private fun jumpToSentence(targetIdx: Int) {
    cursorIndex = targetIdx.coerceIn(0, sentences.lastIndex)
    val preview = sentences[cursorIndex]
    if (_state.value.isSpeaking && _state.value.isReady && tts != null) {
      speakFromCursor()
    } else {
      _state.update {
        it.copy(
          currentSentenceIndex = cursorIndex,
          activeSentencePreview = preview,
          activeWordStart = -1,
          activeWordEnd = -1,
        )
      }
    }
  }

  private fun configureEngine() {
    val engine = tts ?: return
    val preferredLocale = if (preferEnglish) Locale.US else Locale.forLanguageTag("es-ES")
    val langRes = runCatching { engine.setLanguage(preferredLocale) }.getOrDefault(TextToSpeech.LANG_MISSING_DATA)
    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
      runCatching { engine.setLanguage(Locale.getDefault()) }
    }
    val rawVoices = runCatching { extractRawVoiceDescriptors(engine.voices.orEmpty()) }.getOrDefault(emptyList())
    val ranked = rankOfflineTtsVoices(rawVoices, preferEnglish)
    val chosenName = _state.value.selectedVoiceName?.takeIf { sel -> ranked.any { it.name == sel } } ?: ranked.firstOrNull()?.name
    if (chosenName != null) {
      runCatching { engine.voices?.firstOrNull { it.name == chosenName }?.let { engine.voice = it } }
    }
    _state.update { it.copy(availableVoices = ranked, selectedVoiceName = chosenName) }
    runCatching {
      engine.setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build(),
      )
      engine.setSpeechRate(_state.value.speechRate)
      engine.setPitch(_state.value.speechPitch)
    }
    engine.setOnUtteranceProgressListener(buildProgressListener())
  }

  private fun buildProgressListener(): UtteranceProgressListener =
    object : UtteranceProgressListener() {
      override fun onStart(utteranceId: String?) {
        val idx = utteranceId?.removePrefix(UTTERANCE_PREFIX)?.toIntOrNull() ?: return
        cursorIndex = idx
        val preview = sentences.getOrNull(idx).orEmpty()
        _state.update {
          it.copy(
            isSpeaking = true,
            isPaused = false,
            currentSentenceIndex = idx,
            totalSentences = sentences.size,
            activeSentencePreview = preview,
            activeWordStart = -1,
            activeWordEnd = -1,
            pausedByAudioInterruption = false,
            errorMessage = null,
          )
        }
      }

      override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
        val idx = utteranceId?.removePrefix(UTTERANCE_PREFIX)?.toIntOrNull() ?: return
        if (idx == cursorIndex && end > start) {
          _state.update { it.copy(activeWordStart = start, activeWordEnd = end) }
        }
      }

      override fun onDone(utteranceId: String?) {
        val idx = utteranceId?.removePrefix(UTTERANCE_PREFIX)?.toIntOrNull() ?: return
        if (!closed && idx == sentences.lastIndex) {
          audioGuard.release()
          _state.update {
            it.copy(isSpeaking = false, isPaused = false, activeWordStart = -1, activeWordEnd = -1)
          }
          onPageCompleted()
        }
      }

      @Deprecated("Obligatorio por compatibilidad con API 26")
      override fun onError(utteranceId: String?) {
        audioGuard.release()
        _state.update { it.copy(isSpeaking = false, isPaused = false, activeWordStart = -1, activeWordEnd = -1) }
      }
    }

  private fun speakFromCursor() {
    val engine = tts ?: return
    if (sentences.isEmpty() || cursorIndex !in sentences.indices) return
    audioGuard.acquireForSpeech()
    runCatching {
      engine.stop()
      engine.setSpeechRate(_state.value.speechRate)
      engine.setPitch(_state.value.speechPitch)
      for (idx in cursorIndex until sentences.size) {
        val queueMode = if (idx == cursorIndex) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        engine.speak(sentences[idx], queueMode, null, "$UTTERANCE_PREFIX$idx")
      }
      _state.update {
        it.copy(
          isSpeaking = true,
          isPaused = false,
          currentSentenceIndex = cursorIndex,
          totalSentences = sentences.size,
          activeSentencePreview = sentences[cursorIndex],
          activeWordStart = -1,
          activeWordEnd = -1,
          pausedByAudioInterruption = false,
          errorMessage = null,
        )
      }
    }.onFailure {
      audioGuard.release()
      _state.update {
        it.copy(isSpeaking = false, errorMessage = "No se pudo reproducir el texto en voz alta.")
      }
    }
  }

  companion object {
    const val MIN_RATE = 0.75f
    const val MAX_RATE = 2.0f
    const val MIN_PITCH = 0.80f
    const val MAX_PITCH = 1.30f
    private const val MAX_SENTENCE_CHARS = 360
    private const val UTTERANCE_PREFIX = "nextscan_tts_"

    /** Divide texto arbitrario en frases limpias y acotadas (`≤ 360` caracteres) para TTS fluido. */
    fun splitIntoNaturalSentences(rawText: String): List<String> {
      val normalized = rawText.replace(Regex("""[\r\n\t]+"""), " ").replace(Regex("""\s{2,}"""), " ").trim()
      if (normalized.isEmpty()) return emptyList()
      val rawParts = normalized.split(Regex("""(?<=[.!?¿¡;:])\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
      val result = ArrayList<String>(rawParts.size)
      for (part in rawParts) {
        if (part.length <= MAX_SENTENCE_CHARS) {
          result.add(part)
        } else {
          var start = 0
          while (start < part.length) {
            val hardEnd = (start + MAX_SENTENCE_CHARS).coerceAtMost(part.length)
            val cut =
              if (hardEnd < part.length) {
                val space = part.lastIndexOf(' ', hardEnd)
                if (space > start + 40) space else hardEnd
              } else {
                hardEnd
              }
            val slice = part.substring(start, cut).trim()
            if (slice.isNotEmpty()) result.add(slice)
            start = cut
            while (start < part.length && part[start] == ' ') start++
          }
        }
      }
      return result
    }
  }
}
