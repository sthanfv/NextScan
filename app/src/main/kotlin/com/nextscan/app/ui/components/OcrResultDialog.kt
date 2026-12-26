package com.nextscan.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.viewmodel.OcrResultState

/**
 * Diálogo limpio para revisar, seleccionar, copiar o compartir el texto extraído localmente por OCR.
 */
@Composable
fun OcrResultDialog(
  result: OcrResultState,
  onCopied: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("ocr_result_dialog"),
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Texto extraído (OCR)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
          text = "${result.documentTitle} • Página ${result.page1Based}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      SelectionContainer {
        Text(
          text = result.extractedText,
          style = MaterialTheme.typography.bodyMedium,
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(max = 320.dp)
              .verticalScroll(rememberScrollState()),
        )
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
          onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Texto OCR NextScan", result.extractedText))
            onCopied("Texto copiado al portapapeles.")
          },
          modifier = Modifier.testTag("btn_ocr_copiar"),
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null)
          Text(" Copiar")
        }
        TextButton(
          onClick = {
            val send =
              Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "${result.documentTitle} (Pág. ${result.page1Based})")
                putExtra(Intent.EXTRA_TEXT, result.extractedText)
              }
            runCatching {
              context.startActivity(
                Intent.createChooser(send, "Compartir texto OCR").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
              )
            }
          },
          modifier = Modifier.testTag("btn_ocr_compartir"),
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null)
          Text(" Compartir")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cerrar") }
    },
  )
}
