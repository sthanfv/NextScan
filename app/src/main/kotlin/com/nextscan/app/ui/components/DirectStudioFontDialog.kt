@file:Suppress("MatchingDeclarationName")

package com.nextscan.app.ui.components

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import com.nextscan.app.ui.theme.tr

/** Sugerencia curada de tipografía popular verificable en Google Fonts. */
internal data class SuggestedGoogleFont(
  val familyName: String,
  val styleTagEs: String,
  val styleTagEn: String,
)

/** 10 familias populares de Google Fonts listas para descarga segura en un toque. */
internal val POPULAR_GOOGLE_FONTS: List<SuggestedGoogleFont> =
  listOf(
    SuggestedGoogleFont("Montserrat", "Moderna", "Modern"),
    SuggestedGoogleFont("Roboto", "Estándar", "Standard"),
    SuggestedGoogleFont("Open Sans", "Legible", "Readable"),
    SuggestedGoogleFont("Lato", "Corporativa", "Corporate"),
    SuggestedGoogleFont("Poppins", "Geométrica", "Geometric"),
    SuggestedGoogleFont("Inter", "Digital", "Digital"),
    SuggestedGoogleFont("Merriweather", "Editorial", "Editorial"),
    SuggestedGoogleFont("Lora", "Clásica", "Classic"),
    SuggestedGoogleFont("Playfair Display", "Elegante", "Elegant"),
    SuggestedGoogleFont("Roboto Mono", "Código", "Monospace"),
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
    title = { Text(tr("Añadir fuente tipográfica", "Add font family"), fontWeight = FontWeight.Bold) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text =
            tr(
              "NextScan nunca sube tus documentos. La red solo se usa si pulsas Descargar fuente " +
                "(Google Fonts por HTTPS + auditoría SFNT); también puedes importar un archivo .TTF sin conexión.",
              "NextScan never uploads your documents. Network is only used if you tap Download font " +
                "(Google Fonts over HTTPS + SFNT audit); you can also import a local .TTF file offline.",
            ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(
          text = tr("Sugerencias populares (1 toque)", "Popular suggestions (1 tap)"),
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
                        text = if (alreadyInstalled) tr("Instalada", "Installed") else tr(font.styleTagEs, font.styleTagEn),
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
                text = tr(
                  "Descargando y verificando «${downloadingFamily ?: familyQuery.trim()}»…",
                  "Downloading and verifying \"${downloadingFamily ?: familyQuery.trim()}\"…",
                ),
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
          label = { Text(tr("Buscar otra fuente en Google Fonts", "Search another font on Google Fonts")) },
          placeholder = { Text(tr("Ej. Nunito, Raleway, Oswald, Ubuntu", "e.g. Nunito, Raleway, Oswald, Ubuntu")) },
          modifier = Modifier.fillMaxWidth().testTag("input_buscar_google_font"),
        )
        OutlinedButton(
          enabled = !isDownloading,
          onClick = onImportLocalFile,
          modifier = Modifier.fillMaxWidth().testTag("btn_importar_fuente_archivo"),
        ) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(tr("Importar archivo .TTF / .OTF del teléfono", "Import .TTF / .OTF file from device"))
        }
      }
    },
    confirmButton = {
      TextButton(
        enabled = !isDownloading && familyQuery.trim().length >= 2,
        onClick = { onDownloadFromGoogleFonts(familyQuery.trim()) },
        modifier = Modifier.testTag("btn_confirmar_descarga_fuente"),
      ) { Text(if (isDownloading) tr("Verificando…", "Verifying…") else tr("Descargar y verificar", "Download & verify")) }
    },
    dismissButton = {
      TextButton(enabled = !isDownloading, onClick = onDismiss) { Text(tr("Cerrar", "Close")) }
    },
  )
}
