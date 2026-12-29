package com.nextscan.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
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
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.viewmodel.OcrResultState

/**
 * Copia texto OCR al portapapeles marcándolo como sensible (`EXTRA_IS_SENSITIVE`) en Android 13+
 * para ocultar previsualizaciones flotantes en pantalla y proteger datos personales/bancarios.
 */
internal fun copyOcrTextSecurely(context: Context, text: String) {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  val clip = ClipData.newPlainText("Texto OCR NextScan", text)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    clip.description.extras =
      PersistableBundle().apply {
        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
      }
  }
  clipboard.setPrimaryClip(clip)
}

/**
 * Diálogo limpio para revisar, seleccionar, copiar (con bandera sensible API 33+) o compartir el
 * texto extraído localmente por OCR.
 */
@Composable
fun OcrResultDialog(
  result: OcrResultState,
  onCopied: (String) -> Unit,
  onDismiss: () -> Unit,
  onBeforeShare: () -> Unit = {},
) {
  val context = LocalContext.current
  val strings = nextScanStrings()

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("ocr_result_dialog"),
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(strings.ocrDialogTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
          text = "${result.documentTitle} • ${strings.ocrPagePrefix} ${result.page1Based}",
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
            copyOcrTextSecurely(context, result.extractedText)
            onCopied(strings.ocrCopiedNotice)
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_ocr_copiar"),
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null)
          Text(" ${strings.ocrCopyButton}")
        }
        TextButton(
          onClick = {
            onBeforeShare()
            val send =
              Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "${result.documentTitle} (${strings.ocrPagePrefix} ${result.page1Based})")
                putExtra(Intent.EXTRA_TEXT, result.extractedText)
              }
            runCatching {
              context.startActivity(
                Intent.createChooser(send, strings.ocrShareButton).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
              )
            }
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_ocr_compartir"),
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null)
          Text(" ${strings.ocrShareButton}")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.closeLabel) }
    },
  )
}
