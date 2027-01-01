package com.nextscan.app.data.pdf

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.Voice
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import java.util.Locale

/** Opción seleccionable de voz offline detectada en el motor TTS del teléfono. */
@Immutable
data class PdfTtsVoiceOption(
  val name: String,
  val displayLabel: String,
  val localeTag: String,
  val isHighQuality: Boolean,
)

/** Descriptor liviano e independiente de Android para ordenar voces en pruebas y producción. */
internal data class RawTtsVoiceInfo(
  val name: String,
  val locale: Locale,
  val quality: Int,
  val requiresNetwork: Boolean,
)

/**
 * Ordena las voces instaladas en el teléfono priorizando voces 100 % offline, del idioma preferido
 * y de mayor naturalidad (`QUALITY_VERY_HIGH` / `QUALITY_HIGH`), devolviendo hasta `6` opciones.
 */
internal fun rankOfflineTtsVoices(
  rawVoices: List<RawTtsVoiceInfo>,
  preferEnglish: Boolean,
): List<PdfTtsVoiceOption> {
  val targetLang = if (preferEnglish) "en" else "es"
  val offline = rawVoices.filter { !it.requiresNetwork && it.name.isNotBlank() }
  if (offline.isEmpty()) return emptyList()
  val langMatched = offline.filter { it.locale.language.equals(targetLang, ignoreCase = true) }
  val pool = if (langMatched.isNotEmpty()) langMatched else offline
  val sorted =
    pool.sortedWith(
      compareByDescending<RawTtsVoiceInfo> { it.quality }
        .thenBy { regionPriority(it.locale, preferEnglish) }
        .thenBy { it.name },
    )
  val unique = sorted.distinctBy { it.name }.take(6)
  return unique.mapIndexed { idx, voice ->
    val isHd = voice.quality >= Voice.QUALITY_HIGH
    val country = voice.locale.country.uppercase(Locale.US).ifBlank { voice.locale.language.uppercase(Locale.US) }
    val tier = if (isHd) "HD" else "Std"
    val prefix = if (preferEnglish) "Voice" else "Voz"
    PdfTtsVoiceOption(
      name = voice.name,
      displayLabel = "$prefix ${idx + 1} ($country · $tier)",
      localeTag = voice.locale.toLanguageTag(),
      isHighQuality = isHd,
    )
  }
}

/** Convierte voces nativas de Android `TextToSpeech` al formato liviano de clasificación. */
internal fun extractRawVoiceDescriptors(voices: Collection<Voice>): List<RawTtsVoiceInfo> =
  voices.mapNotNull { voice ->
    val locale = voice.locale ?: return@mapNotNull null
    RawTtsVoiceInfo(
      name = voice.name.orEmpty(),
      locale = locale,
      quality = voice.quality,
      requiresNetwork = voice.isNetworkConnectionRequired,
    )
  }

private fun regionPriority(locale: Locale, preferEnglish: Boolean): Int {
  val country = locale.country.uppercase(Locale.US)
  return if (preferEnglish) {
    when (country) {
      "US" -> 0
      "GB" -> 1
      else -> 2
    }
  } else {
    when (country) {
      "ES" -> 0
      "MX" -> 1
      "US" -> 2
      "CO" -> 3
      "AR" -> 4
      else -> 5
    }
  }
}

/**
 * Guardia real de foco de audio (`AudioManager`) y desconexión de audífonos/Bluetooth
 * (`ACTION_AUDIO_BECOMING_NOISY`) para pausar la lectura en voz alta sin hablar encima de llamadas,
 * notas de voz o altavoz tras desconectar auriculares.
 */
internal class PdfReadAloudAudioGuard(
  context: Context,
  private val onAudioInterruption: () -> Unit,
) {
  private val appContext = context.applicationContext
  private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  private val focusListener =
    AudioManager.OnAudioFocusChangeListener { change ->
      if (
        change == AudioManager.AUDIOFOCUS_LOSS ||
        change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
        change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
      ) {
        onAudioInterruption()
      }
    }
  private val focusRequest: AudioFocusRequest =
    AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build(),
      )
      .setAcceptsDelayedFocusGain(false)
      .setOnAudioFocusChangeListener(focusListener)
      .build()
  private val noisyReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
          onAudioInterruption()
        }
      }
    }

  @Volatile private var hasFocus = false
  @Volatile private var receiverRegistered = false

  /** Solicita foco de audio del sistema y registra escucha de desconexión de audífonos. */
  fun acquireForSpeech(): Boolean {
    val result =
      runCatching {
        val granted = audioManager?.requestAudioFocus(focusRequest) ?: AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasFocus = (granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        if (hasFocus && !receiverRegistered) {
          ContextCompat.registerReceiver(
            appContext,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
          )
          receiverRegistered = true
        }
        hasFocus
      }.getOrDefault(true)
    return result
  }

  /** Libera el foco de audio y cancela la escucha de desconexión al pausar o detener. */
  fun release() {
    if (receiverRegistered) {
      runCatching { appContext.unregisterReceiver(noisyReceiver) }
      receiverRegistered = false
    }
    if (hasFocus) {
      runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
      hasFocus = false
    }
  }
}
