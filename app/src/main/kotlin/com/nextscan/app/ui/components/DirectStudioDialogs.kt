package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.storage.RichDocumentDraftStore
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import java.util.Locale

private const val MAX_INLINE_TEXT_CHARS = 2400
private const val LONG_TEXT_WARNING_THRESHOLD = 1800

/** Barra inferior Material 3 del Estudio Directo de Página (3 controles completos sin recortes). */
@Composable
internal fun DirectStudioBottomBar(
  hasText: Boolean,
  coverBackground: Boolean,
  fontSizePt: Float,
  isDownloadingFont: Boolean,
  onOpenTextBubble: () -> Unit,
  onOpenStyleSheet: () -> Unit,
  onConfirmApply: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedButton(
      onClick = onOpenTextBubble,
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
      modifier = Modifier.testTag("btn_abrir_burbuja_texto"),
    ) {
      Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(5.dp))
      Text(if (!hasText) "Escribir" else "Editar texto", maxLines = 1)
    }

    FilledTonalButton(
      onClick = onOpenStyleSheet,
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
      modifier = Modifier.testTag("btn_abrir_panel_estilo"),
    ) {
      Icon(Icons.Rounded.FormatSize, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(4.dp))
      val ptShort = String.format(Locale.US, "%.1f", fontSizePt).removeSuffix(".0")
      Text("Estilo (${ptShort}pt)", maxLines = 1)
    }

    Button(
      enabled = (coverBackground || hasText) && !isDownloadingFont,
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
      onClick = onConfirmApply,
      modifier = Modifier.weight(1f).testTag("btn_aplicar_texto_pdf"),
    ) {
      Text(
        text = if (!hasText && coverBackground) "Aplicar corrector" else "Aplicar",
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
      )
    }
  }
}

/** Burbuja/diálogo flotante para escribir texto con alineación, estilo rápido y contador `N / 2400`. */
@Composable
internal fun FloatingInlineTextEditorDialog(
  initialText: String,
  coverBackground: Boolean,
  initialAlignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
  initialBold: Boolean = false,
  initialItalic: Boolean = false,
  onDismiss: () -> Unit,
  onApplyText: (String) -> Unit,
  onApplyFormatted: ((text: String, alignment: ComposerTextAlignment, isBold: Boolean, isItalic: Boolean) -> Unit)? = null,
  onContinueInRichWriter: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  var draft by remember { mutableStateOf(initialText) }
  var alignment by remember { mutableStateOf(initialAlignment) }
  var isBold by remember { mutableStateOf(initialBold) }
  var isItalic by remember { mutableStateOf(initialItalic) }

  AlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 460.dp),
    title = { Text("Contenido y alineación", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val alignIcons =
              listOf(
                ComposerTextAlignment.LEFT to Icons.AutoMirrored.Rounded.FormatAlignLeft,
                ComposerTextAlignment.CENTER to Icons.Rounded.FormatAlignCenter,
                ComposerTextAlignment.RIGHT to Icons.AutoMirrored.Rounded.FormatAlignRight,
                ComposerTextAlignment.JUSTIFY to Icons.Rounded.FormatAlignJustify,
              )
            alignIcons.forEach { (alignOpt, vec) ->
              FilledTonalIconToggleButton(
                checked = alignment == alignOpt,
                onCheckedChange = { alignment = alignOpt },
                modifier = Modifier.testTag("btn_burbuja_align_${alignOpt.name.lowercase()}"),
              ) {
                Icon(vec, contentDescription = "Alinear ${alignOpt.labelEs}", modifier = Modifier.size(19.dp))
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            FilledTonalIconToggleButton(
              checked = isBold,
              onCheckedChange = { isBold = it },
              modifier = Modifier.testTag("btn_burbuja_negrita"),
            ) {
              Icon(Icons.Rounded.FormatBold, contentDescription = "Negrita", modifier = Modifier.size(19.dp))
            }
            FilledTonalIconToggleButton(
              checked = isItalic,
              onCheckedChange = { isItalic = it },
              modifier = Modifier.testTag("btn_burbuja_cursiva"),
            ) {
              Icon(Icons.Rounded.FormatItalic, contentDescription = "Cursiva", modifier = Modifier.size(19.dp))
            }
          }
        }
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it.take(MAX_INLINE_TEXT_CHARS) },
          minLines = 3,
          maxLines = 9,
          label = {
            Text(
              if (coverBackground) "Escribe el texto (o vacíalo para usar solo corrector)"
              else "Texto a estampar en la página",
            )
          },
          supportingText = {
            Text(
              text = "${draft.length} / $MAX_INLINE_TEXT_CHARS",
              modifier = Modifier.testTag("contador_texto_pdf"),
            )
          },
          modifier = Modifier.fillMaxWidth().testTag("input_texto_pdf"),
        )
        if (draft.length >= LONG_TEXT_WARNING_THRESHOLD) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth().testTag("aviso_texto_largo_redactor"),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = "Texto extenso (${draft.length} / $MAX_INLINE_TEXT_CHARS caracteres). Una sola hoja tiene espacio limitado.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              TextButton(
                onClick = {
                  val paragraphs =
                    draft.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(draft.trim()) }
                  val newDraft =
                    RichDocumentDraft(
                      title = "Texto_Extenso",
                      blocks = paragraphs.map { RichDocBlock.Paragraph(text = it, alignment = alignment, isBold = isBold, isItalic = isItalic) },
                    )
                  RichDocumentDraftStore.saveDraft(context, newDraft)
                  onDismiss()
                  onContinueInRichWriter?.invoke()
                },
                modifier = Modifier.testTag("btn_continuar_en_redactor"),
              ) {
                Text("Continuar en Redactor multipágina")
              }
            }
          }
        }
        if (draft.isNotEmpty() && coverBackground) {
          TextButton(onClick = { draft = "" }) {
            Text("Vaciar texto (dejar solo parche corrector)")
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          if (onApplyFormatted != null) onApplyFormatted(draft, alignment, isBold, isItalic)
          else onApplyText(draft)
        },
        modifier = Modifier.testTag("btn_listo_burbuja_texto"),
      ) { Text("Listo") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
