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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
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

/** Burbuja/diálogo flotante para escribir texto con alineación (Izquierda/Centro/Derecha/Justificado) y estilo rápido. */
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
) {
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
          onValueChange = { draft = it.take(1800) },
          minLines = 3,
          maxLines = 7,
          label = {
            Text(
              if (coverBackground) "Escribe el texto (o vacíalo para usar solo corrector)"
              else "Texto a estampar en la página",
            )
          },
          modifier = Modifier.fillMaxWidth().testTag("input_texto_pdf"),
        )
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

/** Sugerencia curada de tipografía popular verificable en Google Fonts. */
internal data class SuggestedGoogleFont(
  val familyName: String,
  val styleTagEs: String,
)

/** 10 familias populares de Google Fonts listas para descarga segura en un toque. */
internal val POPULAR_GOOGLE_FONTS: List<SuggestedGoogleFont> =
  listOf(
    SuggestedGoogleFont("Montserrat", "Moderna"),
    SuggestedGoogleFont("Roboto", "Estándar"),
    SuggestedGoogleFont("Open Sans", "Legible"),
    SuggestedGoogleFont("Lato", "Corporativa"),
    SuggestedGoogleFont("Poppins", "Geométrica"),
    SuggestedGoogleFont("Inter", "Digital"),
    SuggestedGoogleFont("Merriweather", "Editorial"),
    SuggestedGoogleFont("Lora", "Clásica"),
    SuggestedGoogleFont("Playfair Display", "Elegante"),
    SuggestedGoogleFont("Roboto Mono", "Código"),
  )

/** Diálogo explícito y seguro para elegir fuentes sugeridas, buscar en Google Fonts o importar `.ttf`/`.otf` local. */
@Composable
internal fun AddFontChoiceDialog(
  initialQuery: String = "",
  installedFontNames: Set<String> = emptySet(),
  isDownloading: Boolean = false,
  downloadingFamily: String? = null,
  statusNotice: Pair<String, Boolean>? = null,
  onDismiss: () -> Unit,
  onImportLocalFile: () -> Unit,
  onDownloadFromGoogleFonts: (String) -> Unit,
) {
  var familyQuery by remember { mutableStateOf(initialQuery) }
  val installedLower = remember(installedFontNames) { installedFontNames.map { it.trim().lowercase() }.toSet() }
  val suggestionRows = remember { POPULAR_GOOGLE_FONTS.chunked(2) }

  AlertDialog(
    onDismissRequest = { if (!isDownloading) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 480.dp),
    title = { Text("Añadir fuente tipográfica", fontWeight = FontWeight.Bold) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text =
            "Toca una fuente popular o escribe otra familia de Google Fonts " +
              "(HTTPS + auditoría binaria SFNT; se guarda en tu biblioteca privada):",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(
          text = "Sugerencias populares (1 toque)",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
        Column(
          modifier = Modifier.fillMaxWidth().testTag("lista_fuentes_sugeridas"),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          suggestionRows.forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              pair.forEach { font ->
                val alreadyInstalled = font.familyName.lowercase() in installedLower
                val tagKey = font.familyName.lowercase().replace(' ', '_')
                Surface(
                  onClick = {
                    familyQuery = font.familyName
                    onDownloadFromGoogleFonts(font.familyName)
                  },
                  enabled = !isDownloading && !alreadyInstalled,
                  shape = RoundedCornerShape(12.dp),
                  color =
                    if (alreadyInstalled) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("chip_sugerencia_fuente_$tagKey"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      imageVector = if (alreadyInstalled) Icons.Rounded.Check else Icons.Rounded.CloudDownload,
                      contentDescription = null,
                      tint =
                        if (alreadyInstalled) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(16.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = font.familyName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = if (alreadyInstalled) "Instalada" else font.styleTagEs,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
              }
            }
          }
        }

        if (isDownloading) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth().testTag("progreso_dialogo_fuente"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.2.dp)
              Text(
                text = "Descargando y verificando «${downloadingFamily ?: familyQuery.trim()}»…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
          }
        } else if (statusNotice != null) {
          val (msg, isError) = statusNotice
          Surface(
            shape = RoundedCornerShape(12.dp),
            color =
              if (isError) MaterialTheme.colorScheme.errorContainer
              else MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.fillMaxWidth().testTag("estado_dialogo_fuente"),
          ) {
            Text(
              text = msg,
              style = MaterialTheme.typography.bodySmall,
              color =
                if (isError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }

        OutlinedTextField(
          value = familyQuery,
          onValueChange = { familyQuery = it.take(44) },
          enabled = !isDownloading,
          singleLine = true,
          label = { Text("Buscar otra fuente en Google Fonts") },
          placeholder = { Text("Ej. Nunito, Raleway, Oswald, Ubuntu") },
          modifier = Modifier.fillMaxWidth().testTag("input_buscar_google_font"),
        )
        OutlinedButton(
          enabled = !isDownloading,
          onClick = onImportLocalFile,
          modifier = Modifier.fillMaxWidth().testTag("btn_importar_fuente_archivo"),
        ) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Importar archivo .TTF / .OTF del teléfono")
        }
      }
    },
    confirmButton = {
      TextButton(
        enabled = !isDownloading && familyQuery.trim().length >= 2,
        onClick = { onDownloadFromGoogleFonts(familyQuery.trim()) },
        modifier = Modifier.testTag("btn_confirmar_descarga_fuente"),
      ) { Text(if (isDownloading) "Verificando…" else "Descargar y verificar") }
    },
    dismissButton = {
      TextButton(enabled = !isDownloading, onClick = onDismiss) { Text("Cerrar") }
    },
  )
}
