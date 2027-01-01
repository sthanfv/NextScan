package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.data.pdf.PdfReadAloudState
import com.nextscan.app.data.pdf.PdfTtsVoiceOption
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.nextScanStrings
import java.util.Locale
import kotlin.math.abs

/** Acciones avanzadas del modo audiolibro TTS agrupadas para mantener limpias las firmas Compose. */
@Immutable
data class ViewerTtsProActions(
  val onPrevSentence: () -> Unit = {},
  val onNextSentence: () -> Unit = {},
  val onSelectPitch: (Float) -> Unit = {},
  val onSelectVoice: (String) -> Unit = {},
)

/** Ajuste predefinido de tono de voz (grave, natural o clara). */
@Immutable
internal data class TtsPitchPreset(
  val pitch: Float,
  val labelEs: String,
  val labelEn: String,
)

/**
 * Construye una cadena enriquecida resaltando en vivo el tramo `[wordStart, wordEnd)` que el motor
 * de voz está pronunciando en ese instante, tolerando índices inválidos o fuera de rango.
 */
internal fun buildHighlightedTtsSentence(
  sentence: String,
  wordStart: Int,
  wordEnd: Int,
  highlightBg: Color,
  highlightFg: Color,
): AnnotatedString {
  if (sentence.isEmpty() || wordStart < 0 || wordEnd <= wordStart || wordStart >= sentence.length) {
    return AnnotatedString(sentence)
  }
  val safeStart = wordStart.coerceIn(0, sentence.length)
  val safeEnd = wordEnd.coerceIn(safeStart, sentence.length)
  if (safeEnd <= safeStart) return AnnotatedString(sentence)
  return buildAnnotatedString {
    append(sentence)
    addStyle(
      style = SpanStyle(background = highlightBg, color = highlightFg, fontWeight = FontWeight.Bold),
      start = safeStart,
      end = safeEnd,
    )
  }
}

/**
 * Panel desplegable de **Voces Offline y Tono de Voz** para el reproductor audiolibro del visor PDF.
 * Todos los chips respetan un área táctil mínima accesible de `48 dp`.
 */
@Composable
internal fun ViewerTtsVoiceAndPitchPanel(
  speechPitch: Float,
  availableVoices: List<PdfTtsVoiceOption>,
  selectedVoiceName: String?,
  onSelectPitch: (Float) -> Unit,
  onSelectVoice: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val pitches =
    listOf(
      TtsPitchPreset(0.85f, "Grave", "Deep"),
      TtsPitchPreset(1.0f, "Natural", "Natural"),
      TtsPitchPreset(1.15f, "Clara", "Bright"),
    )

  Column(
    modifier = modifier.fillMaxWidth().padding(top = 2.dp).testTag("visor_tts_panel_voces"),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = s.tr("Tono:", "Pitch:"),
        color = Color.White.copy(alpha = 0.72f),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
      )
      pitches.forEach { preset ->
        val active = abs(speechPitch - preset.pitch) < 0.05f
        TtsSelectablePillChip(
          label = s.tr(preset.labelEs, preset.labelEn),
          selected = active,
          testTag = "visor_tts_tono_${preset.pitch}",
          onClick = { onSelectPitch(preset.pitch) },
        )
      }
    }

    if (availableVoices.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = s.tr("Voz:", "Voice:"),
          color = Color.White.copy(alpha = 0.72f),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
        )
        availableVoices.forEachIndexed { idx, voice ->
          val active = selectedVoiceName == voice.name
          TtsSelectablePillChip(
            label = voice.displayLabel,
            selected = active,
            testTag = "visor_tts_voz_$idx",
            onClick = { onSelectVoice(voice.name) },
          )
        }
      }
    } else {
      Text(
        text = s.tr(
          "Usando la voz local predeterminada de tu teléfono.",
          "Using your phone's default offline voice.",
        ),
        color = Color.White.copy(alpha = 0.68f),
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.padding(vertical = 2.dp),
      )
    }
  }
}

@Composable
internal fun ViewerTtsSpeedAndTuneRow(
  ttsState: PdfReadAloudState,
  showVoicePanel: Boolean,
  onToggleVoicePanel: () -> Unit,
  onSelectRate: (Float) -> Unit,
  proActions: ViewerTtsProActions,
) {
  val s = nextScanStrings()
  val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(
      onClick = proActions.onPrevSentence,
      enabled = ttsState.totalSentences > 1 && ttsState.currentSentenceIndex > 0,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_tts_prev"),
    ) {
      Icon(Icons.Rounded.SkipPrevious, contentDescription = s.tr("Frase anterior", "Previous sentence"), tint = Color.White)
    }
    IconButton(
      onClick = proActions.onNextSentence,
      enabled = ttsState.totalSentences > 1 && ttsState.currentSentenceIndex < ttsState.totalSentences - 1,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_tts_next"),
    ) {
      Icon(Icons.Rounded.SkipNext, contentDescription = s.tr("Frase siguiente", "Next sentence"), tint = Color.White)
    }
    IconButton(
      onClick = onToggleVoicePanel,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_tts_btn_voces"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Tune,
        contentDescription = s.tr("Voz y tono", "Voice and pitch"),
        tint = if (showVoicePanel) MaterialTheme.colorScheme.primary else Color.White,
      )
    }
    speeds.forEach { spd ->
      val active = abs(ttsState.speechRate - spd) < 0.05f
      val label = "${String.format(Locale.US, "%.2f", spd).trimEnd('0').trimEnd('.')}×"
      TtsSelectablePillChip(
        label = label,
        selected = active,
        testTag = "visor_tts_vel_$label",
        onClick = { onSelectRate(spd) },
      )
    }
  }
}

@Composable
private fun TtsSelectablePillChip(
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(50))
        .clickable(role = Role.RadioButton, onClick = onClick)
        .testTag(testTag),
  ) {
    Surface(
      shape = RoundedCornerShape(50),
      color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f),
    ) {
      AdaptiveSingleLineText(
        text = label,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
        fontSize = 11.sp,
        minFontSize = 9.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      )
    }
  }
}
