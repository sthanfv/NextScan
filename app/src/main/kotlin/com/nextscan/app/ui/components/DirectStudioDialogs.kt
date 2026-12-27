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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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

/** Burbuja/diálogo flotante para escribir o corregir texto sin quitarle espacio fijo a la hoja. */
@Composable
internal fun FloatingInlineTextEditorDialog(
  initialText: String,
  coverBackground: Boolean,
  onDismiss: () -> Unit,
  onApplyText: (String) -> Unit,
) {
  var draft by remember { mutableStateOf(initialText) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Contenido del recuadro", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it.take(1800) },
          minLines = 2,
          maxLines = 6,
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
        onClick = { onApplyText(draft) },
        modifier = Modifier.testTag("btn_listo_burbuja_texto"),
      ) { Text("Listo") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

/** Diálogo explícito y seguro para importar `.ttf`/`.otf` local o consultar Google Fonts bajo permiso. */
@Composable
internal fun AddFontChoiceDialog(
  initialQuery: String = "",
  onDismiss: () -> Unit,
  onImportLocalFile: () -> Unit,
  onDownloadFromGoogleFonts: (String) -> Unit,
) {
  var familyQuery by remember { mutableStateOf(initialQuery) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Añadir fuente tipográfica", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Descarga verificada desde Google Fonts (HTTPS + auditoría binaria SFNT sin enviar datos de tus documentos):",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = familyQuery,
          onValueChange = { familyQuery = it.take(44) },
          singleLine = true,
          label = { Text("Nombre de la fuente") },
          placeholder = { Text("Ej. Montserrat, Lora, Merriweather, Oswald") },
          modifier = Modifier.fillMaxWidth().testTag("input_buscar_google_font"),
        )
        OutlinedButton(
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
        enabled = familyQuery.trim().length >= 2,
        onClick = { onDownloadFromGoogleFonts(familyQuery.trim()) },
        modifier = Modifier.testTag("btn_confirmar_descarga_fuente"),
      ) { Text("Descargar y verificar") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
