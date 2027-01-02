package com.nextscan.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.TextSpanStyleEngine
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.tr
import kotlin.math.abs

/**
 * Tarjeta de edición de texto sin escala (`1:1`, cero `graphicsLayer`) propia de NextScan.
 *
 * Al operar fuera del lienzo con zoom, las dos gotas nativas de Android, el menú del sistema
 * (Copiar/Cortar/Pegar) y el ajuste de renglón funcionan con precisión exacta y sin recorte lateral.
 */
@Composable
internal fun ComposerFocusedTextCard(
  layer: PageComposerLayer.TextBox,
  resolveTextFont: (PageComposerLayer.TextBox) -> FontFamily,
  inlineSelection: TextRange,
  onTextChange: (String) -> Unit,
  onSelectionChange: (TextRange) -> Unit,
  onExtractSelectionToBox: () -> Unit,
  onDoneEditing: () -> Unit,
  onUpdateLayerStyle: ((PageComposerLayer.TextBox) -> PageComposerLayer.TextBox) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val primary = MaterialTheme.colorScheme.primary
  val fontFamily = remember(layer.fontId) { resolveTextFont(layer) }
  val textColor = Color(0xFF000000L or (layer.textRgb and 0xFFFFFF).toLong())
  val paperColor = remember(layer.coverBackground, layer.coverRgb, layer.textRgb) { resolveFocusedEditorPaperColor(layer) }
  val fontWeight = if (layer.isBold) FontWeight.Bold else FontWeight.Normal
  val fontStyle = if (layer.isItalic) FontStyle.Italic else FontStyle.Normal
  val textAlign =
    when (layer.alignment) {
      ComposerTextAlignment.LEFT -> TextAlign.Start
      ComposerTextAlignment.CENTER -> TextAlign.Center
      ComposerTextAlignment.RIGHT -> TextAlign.End
      ComposerTextAlignment.JUSTIFY -> TextAlign.Justify
    }
  val editFontSp = layer.fontSizePt.coerceIn(15f, 26f).sp
  val annotatedText =
    remember(layer.text, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb, editFontSp) {
      TextSpanStyleEngine.toAnnotatedString(
        text = layer.text,
        spans = layer.richSpans,
        baseBold = layer.isBold,
        baseItalic = layer.isItalic,
        baseRgb = layer.textRgb,
        baseFontSp = editFontSp.value,
      )
    }

  val focusRequester = remember(layer.id) { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current
  val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)
  var fieldValue by remember(layer.id) {
    val initSel =
      if (!inlineSelection.collapsed) {
        TextRange(inlineSelection.start.coerceIn(0, layer.text.length), inlineSelection.end.coerceIn(0, layer.text.length))
      } else {
        TextRange(layer.text.length)
      }
    mutableStateOf(TextFieldValue(annotatedString = annotatedText, selection = initSel))
  }

  LaunchedEffect(annotatedText) {
    if (fieldValue.annotatedString != annotatedText) {
      val maxLen = annotatedText.length
      val sel = TextRange(fieldValue.selection.start.coerceIn(0, maxLen), fieldValue.selection.end.coerceIn(0, maxLen))
      fieldValue = fieldValue.copy(annotatedString = annotatedText, selection = sel)
    }
  }
  LaunchedEffect(layer.id) {
    focusRequester.requestFocus()
    keyboardController?.show()
  }
  LaunchedEffect(fieldValue.selection) {
    currentOnSelectionChange(fieldValue.selection)
  }

  val activeSelection = if (!fieldValue.selection.collapsed) fieldValue.selection else inlineSelection
  val hasSelection = ComposerInlineSpanActions.hasActiveRange(layer, activeSelection)
  val canExtract = canExtractSelectionToTextBox(layer, activeSelection)
  val selectedPreview =
    if (hasSelection) {
      val s = activeSelection.min.coerceIn(0, layer.text.length)
      val e = activeSelection.max.coerceIn(0, layer.text.length)
      layer.text.substring(s, e).replace('\n', ' ').trim().take(18)
    } else {
      ""
    }

  BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val cardMaxHeight = (maxHeight * 0.76f).coerceAtLeast(168.dp)
    val fieldMaxHeight = (cardMaxHeight - 116.dp).coerceAtLeast(84.dp)
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.18f))
          .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDoneEditing)
          .testTag("scrim_editor_texto_directo"),
    )
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
      border = BorderStroke(1.dp, primary.copy(alpha = 0.28f)),
      shadowElevation = 8.dp,
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp)
          .heightIn(max = cardMaxHeight)
          .padding(horizontal = 10.dp, vertical = 8.dp)
          .pointerInput(Unit) { detectTapGestures { /* absorbe toques dentro de la tarjeta */ } }
          .testTag("editor_texto_directo"),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FocusedTextEditorHeaderRow(
          hasSelection = hasSelection,
          selectedPreview = selectedPreview,
          canExtract = canExtract,
          onExtractSelectionToBox = onExtractSelectionToBox,
          onDoneEditing = onDoneEditing,
        )

        ComposerFragmentQuickBar(
          visible = hasSelection, layer = layer, selection = activeSelection,
          onToggleBold = { onUpdateLayerStyle { ComposerInlineSpanActions.toggleBold(it, activeSelection) } },
          onToggleItalic = { onUpdateLayerStyle { ComposerInlineSpanActions.toggleItalic(it, activeSelection) } },
          onDecreaseScale = {
            onUpdateLayerStyle { ComposerInlineSpanActions.stepFontScale(it, activeSelection, -ComposerInlineSpanActions.QUICK_SCALE_STEP) }
          },
          onResetScale = { onUpdateLayerStyle { ComposerInlineSpanActions.resetFontScale(it, activeSelection) } },
          onIncreaseScale = {
            onUpdateLayerStyle { ComposerInlineSpanActions.stepFontScale(it, activeSelection, ComposerInlineSpanActions.QUICK_SCALE_STEP) }
          },
          onSelectColor = { rgb -> onUpdateLayerStyle { ComposerInlineSpanActions.applyTextRgb(it, activeSelection, rgb) } },
          onCycleCase = {
            val (updated, nextSel) = ComposerInlineSpanActions.cycleCase(layer, activeSelection)
            onUpdateLayerStyle { updated }
            val nextAnn =
              TextSpanStyleEngine.toAnnotatedString(updated.text, updated.richSpans, updated.isBold, updated.isItalic, updated.textRgb, editFontSp.value)
            fieldValue = TextFieldValue(annotatedString = nextAnn, selection = nextSel)
          },
        )

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = paperColor.copy(alpha = 0.92f),
          border = BorderStroke(1.5.dp, primary.copy(alpha = 0.50f)),
          modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp, max = fieldMaxHeight),
        ) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
          ) {
            BasicTextField(
              value = fieldValue,
              onValueChange = { next ->
                val bounded =
                  if (next.text.length <= AutoPaginationLimits.MAX_TOTAL_CHARS) {
                    next
                  } else {
                    val clipped = next.text.take(AutoPaginationLimits.MAX_TOTAL_CHARS)
                    TextFieldValue(clipped, TextRange(next.selection.end.coerceAtMost(clipped.length)))
                  }
                val textChanged = bounded.text != fieldValue.text
                val styledAnnotated =
                  if (textChanged) {
                    val adj =
                      TextSpanStyleEngine.adjustSpansForTextEdit(
                        oldText = fieldValue.text,
                        newText = bounded.text,
                        spans = layer.richSpans,
                        baseBold = layer.isBold,
                        baseItalic = layer.isItalic,
                        baseRgb = layer.textRgb,
                      )
                    TextSpanStyleEngine.toAnnotatedString(
                      text = bounded.text,
                      spans = adj,
                      baseBold = layer.isBold,
                      baseItalic = layer.isItalic,
                      baseRgb = layer.textRgb,
                      baseFontSp = editFontSp.value,
                    )
                  } else {
                    annotatedText
                  }
                fieldValue = bounded.copy(annotatedString = styledAnnotated)
                if (textChanged) onTextChange(bounded.text)
              },
              textStyle =
                TextStyle(
                  color = textColor, fontFamily = fontFamily, fontSize = editFontSp,
                  lineHeight = editFontSp * layer.lineSpacingMult.coerceIn(1.12f, 2.0f),
                  fontWeight = fontWeight, fontStyle = fontStyle, fontSynthesis = FontSynthesis.All, textAlign = textAlign,
                ),
              cursorBrush = SolidColor(primary),
              decorationBox = { innerTextField ->
                Box(modifier = Modifier.fillMaxWidth()) {
                  if (fieldValue.text.isEmpty()) {
                    Text(
                      text = tr("Escribe aquí…", "Type here…"),
                      color = textColor.copy(alpha = 0.45f),
                      fontFamily = fontFamily,
                      fontSize = editFontSp,
                      lineHeight = editFontSp * layer.lineSpacingMult.coerceIn(1.12f, 2.0f),
                      fontStyle = FontStyle.Italic,
                      textAlign = textAlign,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                  innerTextField()
                }
              },
              modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).testTag("input_inline_lienzo"),
            )
          }
        }

        if (!hasSelection) {
          Text(
            text =
              tr(
                "Mantén presionada una palabra para usar las 2 gotas: ponla en negrita, cursiva, cámbiale la escala o sepárala en su propia caja.",
                "Long-press a word to use both handles: bold, italicize, scale it, or split it into its own movable box.",
              ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun FocusedTextEditorHeaderRow(
  hasSelection: Boolean,
  selectedPreview: String,
  canExtract: Boolean,
  onExtractSelectionToBox: () -> Unit,
  onDoneEditing: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (hasSelection && selectedPreview.isNotEmpty()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.weight(1f).testTag("badge_seleccion_editor_directo"),
      ) {
        Text(
          text = tr("Selección: «$selectedPreview»", "Selection: \"$selectedPreview\""),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    } else {
      AdaptiveSingleLineText(
        text = tr("Editor de texto", "Text editor"),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
      )
    }

    if (canExtract) {
      FilledTonalButton(
        onClick = onExtractSelectionToBox,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_separar_seleccion_texto"),
      ) {
        Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(modifier = Modifier.width(6.dp))
        AdaptiveSingleLineText(text = tr("Separar", "Split"), fontWeight = FontWeight.SemiBold)
      }
    }

    FilledTonalIconButton(
      onClick = onDoneEditing,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_listo_editor_texto"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Check,
        contentDescription = tr("Terminar edición de texto", "Finish editing text"),
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

private fun resolveFocusedEditorPaperColor(layer: PageComposerLayer.TextBox): Color {
  val textLum = relativeLuminance(layer.textRgb)
  if (layer.coverBackground) {
    val bgLum = relativeLuminance(layer.coverRgb)
    if (abs(textLum - bgLum) >= 0.28f) {
      return Color(0xFF000000L or (layer.coverRgb and 0xFFFFFF).toLong())
    }
  }
  return if (textLum > 0.62f) Color(0xFF1C2128) else Color(0xFFFCFCFD)
}

private fun relativeLuminance(rgb: Int): Float {
  val r = ((rgb ushr 16) and 0xFF) / 255f
  val g = ((rgb ushr 8) and 0xFF) / 255f
  val b = (rgb and 0xFF) / 255f
  return 0.299f * r + 0.587f * g + 0.114f * b
}
