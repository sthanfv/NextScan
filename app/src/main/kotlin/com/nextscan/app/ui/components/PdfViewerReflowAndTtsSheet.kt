package com.nextscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.data.pdf.PdfReadAloudState
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.HazeState
import java.util.Locale

/**
 * Barra compacta de **Lectura en Voz Alta (TTS 100 % offline)** para el Visor PDF Élite.
 * Muestra la oración activa, controles Reproducir / Pausar / Detener y selector de velocidad
 * (`0.75×` a `2.0×`) con objetivos táctiles `≥ 48 dp`.
 */
@Composable
fun ViewerReadAloudBar(
  ttsState: PdfReadAloudState,
  onPlayOrResume: () -> Unit,
  onPause: () -> Unit,
  onStop: () -> Unit,
  onSelectRate: (Float) -> Unit,
  isAnalyzingText: Boolean = false,
  onRunOcr: (() -> Unit)? = null,
  hazeState: HazeState? = null,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val shape = RoundedCornerShape(20.dp)
  val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 4.dp)
        .nextScanGlass(
          shape = shape,
          hazeState = hazeState,
          forceDark = true,
          visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
        )
        .testTag("visor_barra_tts"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (isAnalyzingText) {
          CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 2.dp,
            modifier = Modifier.size(18.dp).testTag("visor_tts_analizando"),
          )
        } else {
          Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
          val statusTitle =
            when {
              isAnalyzingText -> s.tr("Analizando texto del documento…", "Analyzing document text…")
              !ttsState.errorMessage.isNullOrBlank() -> ttsState.errorMessage
              ttsState.isSpeaking -> {
                val progress = "${ttsState.currentSentenceIndex + 1}/${ttsState.totalSentences.coerceAtLeast(1)}"
                s.tr("Leyendo ($progress)", "Reading ($progress)")
              }
              ttsState.isPaused -> s.tr("En pausa", "Paused")
              else -> s.tr("Lectura en voz alta lista", "Read aloud ready")
            }
          Text(
            text = statusTitle,
            color = if (!isAnalyzingText && !ttsState.errorMessage.isNullOrBlank()) Color(0xFFFDE68A) else Color.White,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("visor_tts_estado"),
          )
          if (!isAnalyzingText && ttsState.activeSentencePreview.isNotBlank()) {
            Text(
              text = ttsState.activeSentencePreview,
              color = Color.White.copy(alpha = 0.72f),
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (!isAnalyzingText && !ttsState.errorMessage.isNullOrBlank() && onRunOcr != null) {
          FilledTonalButton(
            onClick = onRunOcr,
            modifier = Modifier.heightIn(min = 48.dp).testTag("visor_tts_btn_ocr"),
          ) {
            AdaptiveSingleLineText(text = "OCR", style = MaterialTheme.typography.labelMedium)
          }
        }
        IconButton(
          onClick = { if (ttsState.isSpeaking) onPause() else onPlayOrResume() },
          modifier = Modifier.testTag("visor_tts_play_pause"),
        ) {
          Icon(
            imageVector = if (ttsState.isSpeaking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (ttsState.isSpeaking) s.tr("Pausar lectura", "Pause reading") else s.tr("Reproducir lectura", "Start reading"),
            tint = Color.White,
          )
        }
        IconButton(onClick = onStop, modifier = Modifier.testTag("visor_tts_detener")) {
          Icon(Icons.Rounded.Stop, contentDescription = s.tr("Detener lectura", "Stop reading"), tint = Color.White)
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        speeds.forEach { spd ->
          val active = kotlin.math.abs(ttsState.speechRate - spd) < 0.05f
          val label = "${String.format(Locale.US, "%.2f", spd).trimEnd('0').trimEnd('.')}×"
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.RadioButton) { onSelectRate(spd) }
                .testTag("visor_tts_vel_$label"),
          ) {
            Surface(
              shape = RoundedCornerShape(50),
              color = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f),
            ) {
              AdaptiveSingleLineText(
                text = label,
                color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
                fontSize = 11.sp,
                minFontSize = 9.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }
      }
    }
  }
}

/**
 * **Modo Lectura Cómoda (Texto / Reflow)** a pantalla completa: muestra el texto de la página
 * sin necesidad de pellizcar zoom, con ajuste de tamaño de fuente (`14..28 sp`), temas de lectura,
 * selección nativa de texto, botón de OCR si la hoja es escaneada y acceso directo a voz alta.
 */
@Composable
fun ViewerReflowReadingOverlay(
  title: String,
  page1Based: Int,
  totalPages: Int,
  pageText: String,
  readerTheme: PdfReaderTheme,
  ttsSpeaking: Boolean,
  isAnalyzingText: Boolean = false,
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
  onReadAloud: () -> Unit,
  onRunOcr: () -> Unit,
  onClose: () -> Unit,
) {
  val s = nextScanStrings()
  var fontSizeSp by remember { mutableFloatStateOf(18f) }
  val (bgColor, fgColor) =
    when (readerTheme) {
      PdfReaderTheme.NORMAL -> Color(0xFFFAFAFA) to Color(0xFF141518)
      PdfReaderTheme.NOCTURNO -> Color(0xFF111318) to Color(0xFFE5E7EB)
      PdfReaderTheme.SEPIA -> Color(0xFFF6EEDB) to Color(0xFF2E2418)
    }

  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .background(bgColor)
        .statusBarsPadding()
        .navigationBarsPadding()
        .testTag("visor_modo_reflow"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      IconButton(onClick = onClose, modifier = Modifier.testTag("visor_reflow_cerrar")) {
        Icon(Icons.Rounded.Close, contentDescription = s.tr("Volver a vista PDF", "Back to PDF view"), tint = fgColor)
      }
      Column(modifier = Modifier.weight(1f)) {
        AdaptiveSingleLineText(text = title, color = fgColor, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        AdaptiveSingleLineText(
          text = s.tr("Lectura cómoda • Pág. $page1Based/$totalPages", "Reflow reading • Page $page1Based/$totalPages"),
          color = fgColor.copy(alpha = 0.7f),
          style = MaterialTheme.typography.labelSmall,
        )
      }
      IconButton(
        onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(14f) },
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_reflow_menos_fuente"),
      ) {
        Icon(Icons.Rounded.TextDecrease, contentDescription = s.tr("Reducir letra", "Decrease font size"), tint = fgColor)
      }
      IconButton(
        onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(28f) },
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("visor_reflow_mas_fuente"),
      ) {
        Icon(Icons.Rounded.TextIncrease, contentDescription = s.tr("Aumentar letra", "Increase font size"), tint = fgColor)
      }
      IconButton(onClick = onReadAloud, modifier = Modifier.testTag("visor_reflow_tts")) {
        Icon(
          Icons.AutoMirrored.Rounded.VolumeUp,
          contentDescription = s.tr("Escuchar página", "Read page aloud"),
          tint = if (ttsSpeaking) MaterialTheme.colorScheme.primary else fgColor,
        )
      }
    }

    Box(
      modifier =
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
      if (isAnalyzingText && pageText.isBlank()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp).testTag("visor_reflow_cargando"),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
          Text(
            text = s.tr("Analizando texto del documento…", "Analyzing document text…"),
            color = fgColor.copy(alpha = 0.85f),
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      } else if (pageText.isBlank()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = s.tr(
              "Esta página parece una imagen escaneada sin capa de texto digital. Ejecuta OCR primero.",
              "This page appears to be a scanned image without digital text. Run OCR first.",
            ),
            color = fgColor.copy(alpha = 0.85f),
            style = MaterialTheme.typography.bodyMedium,
          )
          FilledTonalButton(onClick = onRunOcr, modifier = Modifier.heightIn(min = 48.dp).testTag("visor_reflow_btn_ocr")) {
            AdaptiveSingleLineText(text = s.tr("Reconocer texto con OCR", "Recognize text with OCR"), style = MaterialTheme.typography.labelLarge)
          }
        }
      } else {
        SelectionContainer {
          Text(
            text = pageText,
            color = fgColor,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.52f).sp,
            modifier = Modifier.fillMaxWidth().testTag("visor_reflow_texto"),
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      FilledTonalButton(
        onClick = onPrevPage,
        enabled = page1Based > 1,
        modifier = Modifier.heightIn(min = 48.dp).testTag("visor_reflow_prev"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        AdaptiveSingleLineText(text = s.tr("Anterior", "Previous"), style = MaterialTheme.typography.labelLarge)
      }
      AdaptiveSingleLineText(
        text = "${fontSizeSp.toInt()} pt",
        color = fgColor.copy(alpha = 0.7f),
        style = MaterialTheme.typography.labelMedium,
      )
      FilledTonalButton(
        onClick = onNextPage,
        enabled = page1Based < totalPages,
        modifier = Modifier.heightIn(min = 48.dp).testTag("visor_reflow_next"),
      ) {
        AdaptiveSingleLineText(text = s.tr("Siguiente", "Next"), style = MaterialTheme.typography.labelLarge)
        Spacer(modifier = Modifier.width(6.dp))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
      }
    }
  }
}
