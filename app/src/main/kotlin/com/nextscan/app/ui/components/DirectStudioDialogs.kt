package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.AutoTextPaginator
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.AutoPaginationPlan
import com.nextscan.app.domain.model.ComposerTextAlignment
import java.util.Locale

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

/**
 * Burbuja/diálogo flotante para escribir texto largo con **cálculo de paginación automática**
 * según fuente, tamaño en `pt` e interlineado, límites de seguridad (`60 000` caracteres / `40` hojas)
 * y opción para vincular el estilo en las páginas nuevas.
 */
@Composable
internal fun FloatingInlineTextEditorDialog(
  initialText: String,
  coverBackground: Boolean,
  initialAlignment: ComposerTextAlignment = ComposerTextAlignment.LEFT,
  initialBold: Boolean = false,
  initialItalic: Boolean = false,
  fontSizePt: Float = 11.5f,
  lineSpacingMult: Float = 1.25f,
  widthNorm: Float = 0.86f,
  startYNorm: Float = 0.08f,
  onDismiss: () -> Unit,
  onApplyText: (String) -> Unit,
  onApplyFormatted: ((text: String, alignment: ComposerTextAlignment, isBold: Boolean, isItalic: Boolean) -> Unit)? = null,
  onApplyAutoPaginated: ((plan: AutoPaginationPlan, alignment: ComposerTextAlignment, isBold: Boolean, isItalic: Boolean, linkStyle: Boolean) -> Unit)? = null,
) {
  var draft by remember { mutableStateOf(initialText) }
  var alignment by remember { mutableStateOf(initialAlignment) }
  var isBold by remember { mutableStateOf(initialBold) }
  var isItalic by remember { mutableStateOf(initialItalic) }
  var linkStyle by remember { mutableStateOf(true) }

  val paginationPlan =
    remember(draft, fontSizePt, lineSpacingMult, isBold, widthNorm, startYNorm) {
      AutoTextPaginator.plan(
        rawText = draft,
        fontSizePt = fontSizePt,
        lineSpacingMult = lineSpacingMult,
        isBold = isBold,
        widthNorm = widthNorm,
        firstPageStartYNorm = startYNorm,
      )
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 460.dp),
    title = { Text("Contenido y alineación", fontWeight = FontWeight.Bold) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 430.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Barra fija de alineación y estilo (siempre visible incluso al hacer scroll en textos largos)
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
        Column(
          modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it },
          minLines = 3,
          maxLines = 8,
          label = {
            Text(
              if (coverBackground) "Escribe el texto (o vacíalo para usar solo corrector)"
              else "Texto a estampar en la página",
            )
          },
          supportingText = {
            Text(
              text = "${draft.length} / ${AutoPaginationLimits.MAX_TOTAL_CHARS}",
              modifier = Modifier.testTag("contador_texto_pdf"),
            )
          },
          isError = !paginationPlan.isWithinLimits,
          modifier = Modifier.fillMaxWidth().testTag("input_texto_pdf"),
        )

        if (paginationPlan.limitExceededMessage != null) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth().testTag("aviso_limite_autopaginacion"),
          ) {
            Text(
              text = paginationPlan.limitExceededMessage,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        } else if (paginationPlan.requiresExtraPages) {
          val extra = paginationPlan.extraPagesNeeded
          val ptStr = String.format(Locale.US, "%.1f", paginationPlan.fontSizePt).removeSuffix(".0")
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            modifier = Modifier.fillMaxWidth().testTag("aviso_autopaginacion_activa"),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = "Se crearán $extra ${if (extra == 1) "página nueva" else "páginas nuevas"} para el texto ($ptStr pt).",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Text(
                text = "Cada hoja heredará el mismo estilo tipográfico, alineación y fondo.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                  checked = linkStyle,
                  onCheckedChange = { linkStyle = it },
                  modifier = Modifier.testTag("chk_vincular_estilo_paginas"),
                )
                Text(
                  text = "Vincular estilo en las páginas creadas",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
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
      }
    },
    confirmButton = {
      val extra = paginationPlan.extraPagesNeeded
      val isAutoMulti = paginationPlan.requiresExtraPages && paginationPlan.isWithinLimits && onApplyAutoPaginated != null
      TextButton(
        enabled = paginationPlan.isWithinLimits,
        onClick = {
          if (isAutoMulti) {
            onApplyAutoPaginated.invoke(paginationPlan, alignment, isBold, isItalic, linkStyle)
          } else if (onApplyFormatted != null) {
            onApplyFormatted(draft, alignment, isBold, isItalic)
          } else {
            onApplyText(draft)
          }
        },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_listo_burbuja_texto"),
      ) {
        Text(
          text = if (isAutoMulti) "Crear $extra pág. y aplicar" else "Listo",
          fontWeight = FontWeight.SemiBold,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") }
    },
  )
}
