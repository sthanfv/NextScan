package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PageTextOverflowPlanner
import com.nextscan.app.domain.model.AutoPaginationPlan
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.EditorFontDescriptor
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.tr
import java.util.Locale

private enum class InlineExpandTray { NONE, SIZE, COLOR, FONT, SPACING, UTILS, DATETIME }

/**
 * Barra adaptativa de formato acoplada justo encima del teclado virtual durante la edición en línea
 * sobre la hoja: reúne alineación, `B`/`I`, tamaño con slider numérico, color, fuente, espaciado,
 * utilidades de escritura (listas, mayúsculas, fecha, copiar estilo) y división opcional en hojas.
 */
@Composable
internal fun ComposerInlineFormatBar(
  layer: PageComposerLayer.TextBox,
  availableFonts: List<EditorFontDescriptor>,
  selectedFont: EditorFontDescriptor,
  detectedInkRgb: Int,
  useSampledPaper: Boolean,
  canSplitIntoPages: Boolean,
  onSelectFont: (EditorFontDescriptor) -> Unit,
  onOpenAddFontDialog: () -> Unit,
  onUpdateTextBox: (recordHistory: Boolean, (PageComposerLayer.TextBox) -> PageComposerLayer.TextBox) -> Unit,
  onToggleUseSampledPaper: (Boolean) -> Unit,
  onSplitIntoPages: (AutoPaginationPlan) -> Unit,
  onDoneEditing: () -> Unit,
  hasCopiedStyle: Boolean = false,
  onAlignBoxOnPage: (LayerPageAlignMode) -> Unit = {},
  onCopyStyle: () -> Unit = {},
  onPasteStyle: () -> Unit = {},
  detectedLines: List<DetectedPdfTextLine> = emptyList(),
  allPageLayers: List<PageComposerLayer> = emptyList(),
  pageHeightPt: Float = 842f,
  onSplitWithReflow: ((List<String>, List<PageComposerLayer.TextBox>) -> Unit)? = null,
  onNotice: (String, Boolean) -> Unit = { _, _ -> },
  inlineSelection: TextRange = TextRange.Zero,
) {
  val context = LocalContext.current
  val s = nextScanStrings()
  var expandedTray by remember(layer.id) { mutableStateOf(InlineExpandTray.NONE) }
  var showOverflowAssistant by remember(layer.id) { mutableStateOf(false) }
  val activeFont = availableFonts.firstOrNull { it.id == layer.fontId } ?: selectedFont
  val hasPartialRange = ComposerInlineSpanActions.hasActiveRange(layer, inlineSelection)
  val partialCount = ComposerInlineSpanActions.selectedCharCount(layer, inlineSelection)
  val effectiveBold = ComposerInlineSpanActions.isEffectiveBold(layer, inlineSelection)
  val effectiveItalic = ComposerInlineSpanActions.isEffectiveItalic(layer, inlineSelection)
  val effectiveRgb = ComposerInlineSpanActions.effectiveRgb(layer, inlineSelection)
  val overflowAnalysis =
    remember(layer, detectedLines, allPageLayers, pageHeightPt) {
      PageTextOverflowPlanner.analyze(layer, detectedLines, allPageLayers, pageHeightPt = pageHeightPt)
    }
  val paginationPlan = overflowAnalysis.directPlan

  BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    val isTabletWidth = maxWidth >= 600.dp
    val barShape = if (isTabletWidth) RoundedCornerShape(20.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    val glassTier = LocalGlassTier.current
    val backdropHaze = LocalBackdropHazeState.current
    NextScanGlassSurface(
      shape = barShape,
      hazeState = backdropHaze,
      overrideTier = if (glassTier == GlassTier.FLAT) GlassTier.FLAT else glassTier,
      visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 860.dp)
          .padding(horizontal = if (isTabletWidth) 12.dp else 0.dp, vertical = if (isTabletWidth) 4.dp else 0.dp)
          .testTag("barra_formato_inline"),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        val display = LocalNextScanDisplay.current
        AnimatedVisibility(
          visible = expandedTray != InlineExpandTray.NONE,
          enter = fadeIn() + expandVertically(),
          exit = fadeOut() + shrinkVertically(),
        ) {
          val trayModifier =
            if (expandedTray == InlineExpandTray.DATETIME) {
              Modifier.fillMaxWidth().heightIn(max = if (display.isShortHeight) 196.dp else 268.dp)
            } else {
              Modifier.fillMaxWidth().heightIn(max = display.maxInlineTrayHeightDp).verticalScroll(rememberScrollState())
            }
          Column(modifier = trayModifier) {
            when (expandedTray) {
              InlineExpandTray.SIZE -> InlineSizeTray(
                fontSizePt = layer.fontSizePt,
                onChangeFontSizePt = { pt -> onUpdateTextBox(false) { autoFitTextBoxToContent(it.copy(fontSizePt = pt)) } },
                onFontSizeChangeFinished = { onUpdateTextBox(true) { autoFitTextBoxToContent(it) } },
                onClose = { expandedTray = InlineExpandTray.NONE },
              )
            InlineExpandTray.COLOR -> InlineColorTray(
              textRgb = effectiveRgb,
              detectedInkRgb = detectedInkRgb,
              coverBackground = layer.coverBackground,
              useSampledPaper = useSampledPaper,
              onSelectTextRgb = { rgb -> onUpdateTextBox(true) { ComposerInlineSpanActions.applyTextRgb(it, inlineSelection, rgb) } },
              onToggleCoverBackground = { on -> onUpdateTextBox(true) { it.copy(coverBackground = on) } },
              onToggleUseSampledPaper = onToggleUseSampledPaper,
              onClose = { expandedTray = InlineExpandTray.NONE },
            )
            InlineExpandTray.FONT -> InlineFontTray(
              availableFonts = availableFonts,
              activeFont = activeFont,
              onSelectFont = { desc ->
                onSelectFont(desc)
                onUpdateTextBox(true) { it.copy(fontId = desc.id, familyClass = desc.familyClass) }
              },
              onOpenAddFontDialog = {
                expandedTray = InlineExpandTray.NONE
                onOpenAddFontDialog()
              },
              onClose = { expandedTray = InlineExpandTray.NONE },
            )
            InlineExpandTray.SPACING -> InlineSpacingTray(
              lineSpacingMult = layer.lineSpacingMult,
              charSpacingPt = layer.charSpacingPt,
              onChangeLineSpacing = { mult -> onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(lineSpacingMult = mult)) } },
              onChangeCharSpacingPt = { pt -> onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(charSpacingPt = pt)) } },
              onAlignBoxOnPage = onAlignBoxOnPage,
              onAutoFitBox = { onUpdateTextBox(true) { autoFitTextBoxToContent(it) } },
              onClose = { expandedTray = InlineExpandTray.NONE },
            )
            InlineExpandTray.UTILS -> InlineTextUtilsTray(
              hasCopiedStyle = hasCopiedStyle,
              onToggleBullets = { onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(text = toggleBulletLines(it.text))) } },
              onToggleNumbered = { onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(text = toggleNumberedLines(it.text))) } },
              onCycleCase = { onUpdateTextBox(true) { ComposerInlineSpanActions.cycleCase(it, inlineSelection).first } },
              onInsertDate = { expandedTray = InlineExpandTray.DATETIME },
              onCopyStyle = onCopyStyle,
              onPasteStyle = onPasteStyle,
              onClose = { expandedTray = InlineExpandTray.NONE },
              onPasteReplaceText = {
                val (clip, wasTrimmed) = readSanitizedClipboardText(context)
                if (clip.isEmpty()) {
                  onNotice(s.tr("El portapapeles está vacío.", "Clipboard is empty."), false)
                } else {
                  onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(text = clip)) }
                  if (wasTrimmed) {
                    onNotice(s.tr("Texto ajustado al límite seguro de 60 000 caracteres.", "Text trimmed to safe 60,000-character limit."), true)
                  }
                }
              },
              onCopyText = {
                writePlainTextToClipboard(context, layer.text)
                onNotice(s.tr("Texto copiado al portapapeles.", "Text copied to clipboard."), false)
              },
              onClearText = { onUpdateTextBox(true) { it.copy(text = "") } },
            )
            InlineExpandTray.DATETIME -> TactileDateTimeInlineTray(
              onApplyText = { formatted ->
                onUpdateTextBox(true) { box ->
                  val sep = if (box.text.isEmpty() || box.text.endsWith(" ") || box.text.endsWith("\n")) "" else " "
                  autoFitTextBoxToContent(box.copy(text = box.text + sep + formatted))
                }
                expandedTray = InlineExpandTray.NONE
              },
              onClose = { expandedTray = InlineExpandTray.NONE },
            )
            InlineExpandTray.NONE -> Unit
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          val alignIcons =
            listOf(
              ComposerTextAlignment.LEFT to Icons.AutoMirrored.Rounded.FormatAlignLeft,
              ComposerTextAlignment.CENTER to Icons.Rounded.FormatAlignCenter,
              ComposerTextAlignment.RIGHT to Icons.AutoMirrored.Rounded.FormatAlignRight,
              ComposerTextAlignment.JUSTIFY to Icons.Rounded.FormatAlignJustify,
            )
          if (hasPartialRange) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.primaryContainer,
              modifier = Modifier.testTag("badge_seleccion_parcial_inline"),
            ) {
              Text(
                text = tr("Sel. $partialCount", "Sel. $partialCount"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
          alignIcons.forEach { (alignOpt, vec) ->
            FilledTonalIconToggleButton(
              checked = layer.alignment == alignOpt,
              onCheckedChange = { onUpdateTextBox(true) { it.copy(alignment = alignOpt) } },
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_burbuja_align_${alignOpt.name.lowercase()}"),
            ) {
              Icon(vec, contentDescription = tr("Alinear ${alignOpt.labelEs}", "Align ${alignOpt.name.lowercase()}"), modifier = Modifier.size(19.dp))
            }
          }
          FilledTonalIconToggleButton(
            checked = effectiveBold,
            onCheckedChange = { onUpdateTextBox(true) { ComposerInlineSpanActions.toggleBold(it, inlineSelection) } },
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_burbuja_negrita"),
          ) { Icon(Icons.Rounded.FormatBold, contentDescription = tr("Negrita", "Bold"), modifier = Modifier.size(19.dp)) }
          FilledTonalIconToggleButton(
            checked = effectiveItalic,
            onCheckedChange = { onUpdateTextBox(true) { ComposerInlineSpanActions.toggleItalic(it, inlineSelection) } },
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_burbuja_cursiva"),
          ) { Icon(Icons.Rounded.FormatItalic, contentDescription = tr("Cursiva", "Italic"), modifier = Modifier.size(19.dp)) }
          val sizeLabel = String.format(Locale.US, "%.0f pt", layer.fontSizePt)
          FilterChip(
            selected = expandedTray == InlineExpandTray.SIZE,
            onClick = { expandedTray = toggleTray(expandedTray, InlineExpandTray.SIZE) },
            leadingIcon = { Icon(Icons.Rounded.FormatSize, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(sizeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_tamano"),
          )
          FilterChip(
            selected = expandedTray == InlineExpandTray.COLOR,
            onClick = { expandedTray = toggleTray(expandedTray, InlineExpandTray.COLOR) },
            leadingIcon = {
              Box(
                modifier = Modifier.size(14.dp).clip(CircleShape).background(Color(0xFF000000L or effectiveRgb.toLong()))
                  .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
              )
            },
            label = { Text(tr("Color", "Color"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_color"),
          )
          FilterChip(
            selected = expandedTray == InlineExpandTray.FONT,
            onClick = { expandedTray = toggleTray(expandedTray, InlineExpandTray.FONT) },
            leadingIcon = { Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(activeFont.displayName.substringBefore(" "), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_fuente"),
          )
          FilterChip(
            selected = expandedTray == InlineExpandTray.SPACING,
            onClick = { expandedTray = toggleTray(expandedTray, InlineExpandTray.SPACING) },
            leadingIcon = { Icon(Icons.Rounded.FormatLineSpacing, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(tr("Espaciado", "Spacing"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_espaciado"),
          )
          FilterChip(
            selected = expandedTray == InlineExpandTray.DATETIME,
            onClick = { expandedTray = toggleTray(expandedTray, InlineExpandTray.DATETIME) },
            leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(tr("Fecha/Hora", "Date/Time"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_fecha_hora"),
          )
          FilterChip(
            selected = expandedTray == InlineExpandTray.UTILS,
            onClick = { expandedTray = toggleTray(expandedTray, InlineExpandTray.UTILS) },
            leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(tr("Texto+", "Text+"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_utilidades"),
          )
          ComposerInlineCapacityChip(analysis = overflowAnalysis, onClick = { showOverflowAssistant = true })
          if (canSplitIntoPages && paginationPlan.requiresExtraPages && paginationPlan.isWithinLimits) {
            val totalSheets = paginationPlan.chunks.size
            FilterChip(
              selected = true,
              onClick = { onSplitIntoPages(paginationPlan) },
              leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text(tr("$totalSheets hojas · Dividir", "$totalSheets pages · Split"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
              ),
              modifier = Modifier.heightIn(min = 48.dp).testTag("btn_inline_dividir_hojas"),
            )
          }
        }
        val doneBtnDisplay = LocalNextScanDisplay.current
        Button(
          onClick = onDoneEditing, shape = RoundedCornerShape(14.dp),
          contentPadding = PaddingValues(horizontal = doneBtnDisplay.buttonHorizontalPadding, vertical = 8.dp),
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_listo_inline_texto"),
        ) {
          Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(doneBtnDisplay.compactIconSize))
          Spacer(modifier = Modifier.width(4.dp))
          AdaptiveSingleLineText(text = tr("Listo", "Done"), fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
  }
  if (showOverflowAssistant) {
    ComposerOverflowAssistantDialog(
      analysis = overflowAnalysis, fontSizePt = layer.fontSizePt, canSplitIntoPages = canSplitIntoPages,
      onContinueWithReflow = {
        showOverflowAssistant = false
        val plan = overflowAnalysis.reflowPlan ?: return@ComposerOverflowAssistantDialog
        val patches = PageTextOverflowPlanner.buildLowerTextErasePatches(overflowAnalysis.lowerLines, layer.coverRgb)
        if (onSplitWithReflow != null) onSplitWithReflow(plan.chunks, patches) else onSplitIntoPages(plan)
      },
      onContinueNewPagesDirect = {
        showOverflowAssistant = false
        onSplitIntoPages(paginationPlan)
      },
      onTrimToAvailableSpace = {
        showOverflowAssistant = false
        val trimmed = PageTextOverflowPlanner.trimTextToFitLines(layer, overflowAnalysis.slotCapacityLines)
        onUpdateTextBox(true) { autoFitTextBoxToContent(it.copy(text = trimmed)) }
      },
      onDismiss = { showOverflowAssistant = false },
    )
  }
}

private fun toggleTray(current: InlineExpandTray, target: InlineExpandTray): InlineExpandTray =
  if (current == target) InlineExpandTray.NONE else target
