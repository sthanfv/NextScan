package com.nextscan.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.TextOverflowAnalysis
import com.nextscan.app.data.pdf.TextOverflowSeverity
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr
import java.util.Locale

/**
 * Panel Liquid Glass de gestión de desbordamiento y saltos de página sin distorsión estética.
 *
 * Nunca altera el tamaño de fuente ni comprime el interlineado para forzar texto en un hueco
 * menor: explica las líneas exactas disponibles y ofrece continuar en páginas nuevas (con
 * desplazamiento automático del texto inferior si existe colisión) o recortar al espacio actual.
 */
@Composable
internal fun ComposerOverflowAssistantDialog(
  analysis: TextOverflowAnalysis,
  fontSizePt: Float,
  canSplitIntoPages: Boolean,
  onContinueWithReflow: () -> Unit,
  onContinueNewPagesDirect: () -> Unit,
  onTrimToAvailableSpace: () -> Unit,
  onDismiss: () -> Unit,
) {
  val tier = if (LocalGlassTier.current == GlassTier.FLAT) GlassTier.FLAT else GlassTier.LITE
  val sizeLabel = String.format(Locale.US, "%.1f pt", fontSizePt)
  val isWarning = analysis.hasOverflowOrCollision
  var actionDispatched by remember(analysis) { mutableStateOf(false) }
  fun dispatchOnce(action: () -> Unit) {
    if (actionDispatched) return
    actionDispatched = true
    action()
  }
  val titleText =
    when (analysis.severity) {
      TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT -> tr("Límite de seguridad alcanzado", "Safety limit reached")
      TextOverflowSeverity.COLLIDES_LOWER_TEXT -> tr("El texto supera el hueco disponible", "Text exceeds available slot")
      TextOverflowSeverity.EXCEEDS_PAGE -> tr("El texto supera el margen de la hoja", "Text exceeds page height")
      TextOverflowSeverity.AT_LIMIT -> tr("Espacio de la sección completo", "Section space is full")
      TextOverflowSeverity.FITS -> tr("Capacidad de la sección", "Section capacity")
    }
  val subtitleText =
    when {
      analysis.limitMessage != null -> analysis.limitMessage
      analysis.collidesWithLowerText ->
        tr(
          "Tienes ${analysis.usedLines} líneas en un espacio de ${analysis.slotCapacityLines} " +
            "(+${analysis.excessSlotLines} extra) con ${analysis.lowerLines.size} renglones originales debajo.",
          "You have ${analysis.usedLines} lines in a ${analysis.slotCapacityLines}-line slot " +
            "(+${analysis.excessSlotLines} extra) with ${analysis.lowerLines.size} original lines below.",
        )
      analysis.severity == TextOverflowSeverity.EXCEEDS_PAGE ->
        tr(
          "El texto ocupa ${analysis.usedLines} líneas y la hoja actual aloja ${analysis.pageRemainingLines} " +
            "desde este punto (+${analysis.excessPageLines} extra).",
          "Text takes ${analysis.usedLines} lines and the current page holds ${analysis.pageRemainingLines} " +
            "from here (+${analysis.excessPageLines} extra).",
        )
      else ->
        tr(
          "Llevas ${analysis.usedLines} de ${analysis.slotCapacityLines} líneas disponibles sin afectar el resto de la hoja.",
          "Using ${analysis.usedLines} of ${analysis.slotCapacityLines} available lines without affecting the rest of the page.",
        )
    }

  Dialog(
    onDismissRequest = { dispatchOnce(onDismiss) },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    NextScanGlassSurface(
      shape = RoundedCornerShape(22.dp),
      overrideTier = tier,
      visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
      modifier =
        Modifier
          .fillMaxWidth(0.92f)
          .widthIn(max = 460.dp)
          .testTag("sheet_asistente_desbordamiento"),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (isWarning) Icons.Rounded.WarningAmber else Icons.Rounded.Info,
            contentDescription = null,
            tint = if (isWarning) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
          )
          Text(
            text = titleText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
        }

        Text(
          text = subtitleText,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )

        Text(
          text =
            tr(
              "Estética protegida: NextScan conserva la fuente ($sizeLabel), el interlineado y las demás páginas intactas sin encoger el texto.",
              "Aesthetics preserved: NextScan keeps font ($sizeLabel), line spacing, and all other pages untouched without shrinking text.",
            ),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        val reflowPlan = analysis.reflowPlan
        if (canSplitIntoPages && analysis.collidesWithLowerText && reflowPlan != null && reflowPlan.isWithinLimits) {
          val addedPages = reflowPlan.extraPagesNeeded
          Button(
            onClick = { dispatchOnce(onContinueWithReflow) },
            enabled = !actionDispatched,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_overflow_reflow_paginas"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                when (addedPages) {
                  0 -> tr("Reacomodar texto inferior en esta hoja", "Shift lower text on this page")
                  1 -> tr("Continuar y mover texto inferior (+1 hoja)", "Continue & flow lower text (+1 page)")
                  else -> tr("Continuar y mover texto inferior (+$addedPages hojas)", "Continue & flow lower text (+$addedPages pages)")
                },
              fontWeight = FontWeight.SemiBold,
            )
          }
        }

        if (canSplitIntoPages && analysis.directPlan.requiresExtraPages && analysis.directPlan.isWithinLimits) {
          val addedDirect = analysis.directPlan.extraPagesNeeded
          if (analysis.collidesWithLowerText) {
            FilledTonalButton(
              onClick = { dispatchOnce(onContinueNewPagesDirect) },
              enabled = !actionDispatched,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_overflow_continuar_paginas"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(tr("Continuar en hojas nuevas (+$addedDirect)", "Continue on new pages (+$addedDirect)"))
            }
          } else {
            Button(
              onClick = { dispatchOnce(onContinueNewPagesDirect) },
              enabled = !actionDispatched,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_overflow_continuar_paginas"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text =
                  if (addedDirect == 1) {
                    tr("Continuar en 1 hoja nueva (mismo PDF)", "Continue on 1 new page (same PDF)")
                  } else {
                    tr("Continuar en $addedDirect hojas nuevas (mismo PDF)", "Continue on $addedDirect new pages (same PDF)")
                  },
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }

        if (analysis.usedLines > analysis.slotCapacityLines) {
          FilledTonalButton(
            onClick = { dispatchOnce(onTrimToAvailableSpace) },
            enabled = !actionDispatched,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_overflow_recortar_espacio"),
          ) {
            Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              tr(
                "Recortar al espacio disponible (${analysis.slotCapacityLines} lín.)",
                "Trim to available space (${analysis.slotCapacityLines} lines)",
              ),
            )
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          TextButton(
            onClick = { dispatchOnce(onDismiss) },
            enabled = !actionDispatched,
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_overflow_seguir_editando"),
          ) {
            Text(tr("Seguir editando", "Keep editing"))
          }
        }
      }
    }
  }
}

/** Chip vivo que muestra líneas usadas vs. capacidad de la sección y abre el asistente al tocarlo. */
@Composable
internal fun ComposerInlineCapacityChip(
  analysis: TextOverflowAnalysis,
  onClick: () -> Unit,
) {
  if (analysis.usedLines <= 0 && !analysis.hasOverflowOrCollision) return
  val isWarn = analysis.hasOverflowOrCollision
  val capLabel =
    when (analysis.severity) {
      TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT -> tr("Límite máx.", "Max limit")
      TextOverflowSeverity.COLLIDES_LOWER_TEXT ->
        tr("+${analysis.excessSlotLines} lín. · Solapa", "+${analysis.excessSlotLines} ln · Overlap")
      TextOverflowSeverity.EXCEEDS_PAGE ->
        tr("+${analysis.excessPageLines} lín. · Excede", "+${analysis.excessPageLines} ln · Overflow")
      TextOverflowSeverity.AT_LIMIT ->
        tr("${analysis.usedLines}/${analysis.slotCapacityLines} · Lleno", "${analysis.usedLines}/${analysis.slotCapacityLines} · Full")
      TextOverflowSeverity.FITS ->
        tr("${analysis.usedLines}/${analysis.slotCapacityLines} lín.", "${analysis.usedLines}/${analysis.slotCapacityLines} ln")
    }
  androidx.compose.material3.FilterChip(
    selected = isWarn || analysis.severity == TextOverflowSeverity.AT_LIMIT,
    onClick = onClick,
    leadingIcon =
      if (isWarn) {
        { Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp)) }
      } else {
        null
      },
    label = { Text(capLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    colors =
      if (analysis.severity == TextOverflowSeverity.EXCEEDS_SYSTEM_LIMIT) {
        androidx.compose.material3.FilterChipDefaults.filterChipColors(
          selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
          selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
        )
      } else {
        androidx.compose.material3.FilterChipDefaults.filterChipColors(
          selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
          selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
        )
      },
    modifier = Modifier.heightIn(min = 48.dp).testTag("chip_capacidad_lineas"),
  )
}

/**
 * Sanea texto plano pegado: elimina caracteres de control ISO (salvo salto de línea), controles
 * bidireccionales Unicode (BiDi spoofing) y caracteres invisibles de ancho cero, aplicando el tope seguro.
 */
internal fun sanitizeClipboardPlainText(raw: String): Pair<String, Boolean> {
  val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
  val clean =
    buildString(normalized.length) {
      for (ch in normalized) {
        val blockedBidiOrInvisible =
          ch in '\u202A'..'\u202E' ||
            ch in '\u2066'..'\u2069' ||
            ch in '\u200B'..'\u200F' ||
            ch == '\u061C' ||
            ch == '\uFEFF'
        if (!blockedBidiOrInvisible && (ch == '\n' || !ch.isISOControl())) {
          append(ch)
        }
      }
    }
  val maxChars = AutoPaginationLimits.MAX_TOTAL_CHARS
  return clean.take(maxChars) to (clean.length > maxChars)
}

/** Lee y sanea el texto del portapapeles respetando controles BiDi y el tope seguro de memoria. */
internal fun readSanitizedClipboardText(context: Context): Pair<String, Boolean> {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  val raw = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
  return sanitizeClipboardPlainText(raw)
}

/**
 * Copia texto plano al portapapeles local marcándolo como sensible (`EXTRA_IS_SENSITIVE`) en
 * Android 13+ para ocultar fragmentos de documentos escaneados en vistas previas del sistema.
 */
internal fun writePlainTextToClipboard(context: Context, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  val clip = ClipData.newPlainText("NextScan", text)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    clip.description.extras =
      PersistableBundle().apply {
        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
      }
  }
  cm.setPrimaryClip(clip)
}
