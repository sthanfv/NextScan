package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.tr
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cápsula flotante de formato rápido para fragmentos de texto seleccionados individualmente.
 *
 * Aparece suavemente solo cuando existe un rango de selección activo (`!collapsed`) y permite
 * aplicar negrita, cursiva y escala relativa (`70 % .. 200 %`) únicamente a la palabra o frase
 * seleccionada, preservando objetivos táctiles `≥ 48 dp` sin solapamientos.
 */
@Composable
internal fun ComposerFragmentQuickBar(
  visible: Boolean,
  layer: PageComposerLayer.TextBox,
  selection: TextRange,
  onToggleBold: () -> Unit,
  onToggleItalic: () -> Unit,
  onDecreaseScale: () -> Unit,
  onResetScale: () -> Unit,
  onIncreaseScale: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + expandVertically(),
    exit = fadeOut() + shrinkVertically(),
    modifier = modifier.fillMaxWidth(),
  ) {
    val isBold = ComposerInlineSpanActions.isEffectiveBold(layer, selection)
    val isItalic = ComposerInlineSpanActions.isEffectiveItalic(layer, selection)
    val scale = ComposerInlineSpanActions.effectiveFontScale(layer, selection)
    val scalePct = (scale * 100f).roundToInt()
    val isCustomScale = abs(scale - 1.0f) >= 0.02f
    val canDecrease = scale > ComposerInlineSpanActions.MIN_QUICK_SCALE + 0.01f
    val canIncrease = scale < ComposerInlineSpanActions.MAX_QUICK_SCALE - 0.01f
    val scheme = MaterialTheme.colorScheme

    Surface(
      shape = RoundedCornerShape(16.dp),
      color = scheme.surfaceContainerHighest,
      tonalElevation = 4.dp,
      shadowElevation = 4.dp,
      border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.28f)),
      modifier = Modifier.fillMaxWidth().testTag("barra_rapida_fragmento_canva"),
    ) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        val boldDesc = tr("Negrita solo al texto seleccionado", "Bold selected text only")
        FilledTonalIconButton(
          onClick = onToggleBold,
          colors =
            IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = if (isBold) scheme.primary else scheme.surfaceContainerHigh,
              contentColor = if (isBold) scheme.onPrimary else scheme.onSurface,
            ),
          modifier =
            Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .semantics {
                selected = isBold
                role = Role.Checkbox
                contentDescription = boldDesc
              }
              .testTag("btn_quick_frag_bold"),
        ) {
          Icon(Icons.Rounded.FormatBold, contentDescription = null, modifier = Modifier.size(20.dp))
        }

        val italicDesc = tr("Cursiva solo al texto seleccionado", "Italicize selected text only")
        FilledTonalIconButton(
          onClick = onToggleItalic,
          colors =
            IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = if (isItalic) scheme.primary else scheme.surfaceContainerHigh,
              contentColor = if (isItalic) scheme.onPrimary else scheme.onSurface,
            ),
          modifier =
            Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .semantics {
                selected = isItalic
                role = Role.Checkbox
                contentDescription = italicDesc
              }
              .testTag("btn_quick_frag_italic"),
        ) {
          Icon(Icons.Rounded.FormatItalic, contentDescription = null, modifier = Modifier.size(20.dp))
        }

        Box(
          modifier =
            Modifier
              .padding(horizontal = 2.dp)
              .width(1.dp)
              .height(24.dp)
              .background(scheme.outlineVariant.copy(alpha = 0.7f)),
        )

        val downDesc = tr("Reducir escala del texto seleccionado", "Decrease selected text scale")
        FilledTonalIconButton(
          onClick = onDecreaseScale,
          enabled = canDecrease,
          colors =
            IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = scheme.surfaceContainerHigh,
              contentColor = scheme.onSurface,
            ),
          modifier =
            Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .semantics { contentDescription = downDesc }
              .testTag("btn_quick_frag_scale_down"),
        ) {
          Text(
            text = "A−",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Clip,
          )
        }

        val resetDesc = tr("Escala actual $scalePct %. Toca para restablecer a 100 %", "Current scale $scalePct%. Tap to reset to 100%")
        Surface(
          onClick = onResetScale,
          enabled = isCustomScale,
          shape = RoundedCornerShape(12.dp),
          color = if (isCustomScale) scheme.primaryContainer else scheme.surfaceContainerHigh,
          contentColor = if (isCustomScale) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
          border = BorderStroke(1.dp, if (isCustomScale) scheme.primary.copy(alpha = 0.45f) else scheme.outlineVariant.copy(alpha = 0.4f)),
          modifier =
            Modifier
              .sizeIn(minWidth = 64.dp, minHeight = 48.dp)
              .semantics { contentDescription = resetDesc }
              .testTag("btn_quick_frag_scale_reset"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
            Text(
              text = "$scalePct%",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        val upDesc = tr("Aumentar escala del texto seleccionado", "Increase selected text scale")
        FilledTonalIconButton(
          onClick = onIncreaseScale,
          enabled = canIncrease,
          colors =
            IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = scheme.surfaceContainerHigh,
              contentColor = scheme.onSurface,
            ),
          modifier =
            Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .semantics { contentDescription = upDesc }
              .testTag("btn_quick_frag_scale_up"),
        ) {
          Text(
            text = "A+",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Clip,
          )
        }
      }
    }
  }
}
