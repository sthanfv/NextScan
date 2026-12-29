@file:Suppress("DEPRECATION")

package com.nextscan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.domain.model.PdfRedactionRect
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt

/**
 * Diálogo seguro para desbloquear un PDF protegido con contraseña en memoria sin persistir la clave.
 */
@Composable
fun PdfPasswordUnlockDialog(
  documentName: String,
  errorMessage: String?,
  isBusy: Boolean = false,
  onConfirmPassword: (CharArray) -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = nextScanStrings()
  var password by remember { mutableStateOf("") }
  var visible by remember { mutableStateOf(false) }
  var submitted by remember(documentName, errorMessage) { mutableStateOf(false) }
  DisposableEffect(Unit) { onDispose { password = "" } }

  AlertDialog(
    onDismissRequest = { if (!isBusy && !submitted) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 480.dp).testTag("dialog_desbloquear_pdf"),
    icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
    title = { Text(strings.unlockDialogTitle, fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "$documentName\n${strings.unlockDialogSubtitle}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          singleLine = true,
          enabled = !isBusy,
          label = { Text(strings.unlockPasswordLabel) },
          visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(
              onClick = { visible = !visible },
              modifier = Modifier.size(48.dp).testTag("btn_toggle_password_visibility"),
            ) {
              Icon(
                imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (visible) tr("Ocultar contraseña", "Hide password") else tr("Mostrar contraseña", "Show password"),
              )
            }
          },
          isError = !errorMessage.isNullOrBlank(),
          modifier = Modifier.fillMaxWidth().testTag("input_password_pdf"),
        )
        if (!errorMessage.isNullOrBlank()) {
          Text(
            text = errorMessage,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("error_password_pdf"),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (!submitted && !isBusy && password.isNotEmpty()) {
            submitted = true
            val chars = password.toCharArray()
            password = ""
            onConfirmPassword(chars)
          }
        },
        enabled = !isBusy && !submitted && password.isNotEmpty(),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_confirmar_desbloqueo"),
      ) {
        Text(strings.unlockConfirmButton)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isBusy && !submitted,
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_cancelar_desbloqueo"),
      ) {
        Text(strings.cancelButton)
      }
    },
  )
}

/**
 * Hoja de confirmación del Modo de Lectura Segura: detalla qué elementos activos serán neutralizados
 * antes de abrir el documento oficial o formulario.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfSafeReadConfirmSheet(
  documentName: String,
  detectedFeatures: List<String>,
  onConfirmSafeOpen: () -> Unit,
  onDismiss: () -> Unit,
  isBusy: Boolean = false,
) {
  val strings = nextScanStrings()
  var submitted by remember(documentName) { mutableStateOf(false) }
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = { if (!isBusy && !submitted) onDismiss() },
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    modifier = Modifier.testTag("sheet_modo_lectura_segura"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(strings.safeReadTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(documentName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
      }
      Text(strings.safeReadSubtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          detectedFeatures.forEach { feature ->
            Text("• $feature", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
          }
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(
          onClick = onDismiss,
          enabled = !isBusy && !submitted,
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_cancelar_modo_seguro"),
        ) {
          Text(strings.cancelButton)
        }
        Button(
          onClick = {
            if (!submitted && !isBusy) {
              submitted = true
              onConfirmSafeOpen()
            }
          },
          enabled = !isBusy && !submitted,
          modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("btn_abrir_modo_seguro"),
        ) {
          Text(strings.safeReadConfirmButton, maxLines = 1)
        }
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

/**
 * Diálogo para cifrar y exportar un PDF con contraseña AES-128 sin subir información a la nube.
 */
@Composable
fun ProtectPdfPasswordDialog(
  documentName: String,
  onConfirmProtect: (CharArray) -> Unit,
  onDismiss: () -> Unit,
  isBusy: Boolean = false,
) {
  val strings = nextScanStrings()
  var password by remember { mutableStateOf("") }
  var confirm by remember { mutableStateOf("") }
  var visible by remember { mutableStateOf(false) }
  var submitted by remember { mutableStateOf(false) }
  DisposableEffect(Unit) { onDispose { password = ""; confirm = "" } }

  val validationError =
    when {
      password.isNotEmpty() && password.length < 4 -> strings.protectTooShortError
      confirm.isNotEmpty() && password != confirm -> strings.protectMismatchError
      else -> null
    }
  val canSubmit = !isBusy && !submitted && password.length >= 4 && password == confirm

  AlertDialog(
    onDismissRequest = { if (!isBusy && !submitted) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 480.dp).testTag("dialog_proteger_pdf"),
    icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
    title = { Text(strings.protectDialogTitle, fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(documentName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(strings.protectDialogWarning, style = MaterialTheme.typography.bodySmall)
          }
        }
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          singleLine = true,
          label = { Text(strings.protectPasswordLabel) },
          visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { visible = !visible }, modifier = Modifier.size(48.dp)) {
              Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("input_nueva_clave_pdf"),
        )
        OutlinedTextField(
          value = confirm,
          onValueChange = { confirm = it },
          singleLine = true,
          label = { Text(strings.protectConfirmLabel) },
          visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
          isError = validationError != null,
          modifier = Modifier.fillMaxWidth().testTag("input_confirmar_clave_pdf"),
        )
        if (validationError != null) {
          Text(validationError, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (!submitted && !isBusy) {
            submitted = true
            val chars = password.toCharArray()
            password = ""
            confirm = ""
            onConfirmProtect(chars)
          }
        },
        enabled = canSubmit,
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_confirmar_proteger_pdf"),
      ) {
        Text(strings.protectConfirmButton)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isBusy && !submitted, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(strings.cancelButton)
      }
    },
  )
}

/**
 * Diálogo de confirmación para censura irreversible con selección rápida de zona o ajuste preciso
 * sobre la página actual.
 */
@Composable
fun DestructiveRedactionConfirmDialog(
  page1Based: Int,
  onConfirmRedact: (List<PdfRedactionRect>) -> Unit,
  onDismiss: () -> Unit,
  isBusy: Boolean = false,
) {
  val strings = nextScanStrings()
  var xNorm by remember { mutableFloatStateOf(0.08f) }
  var yNorm by remember { mutableFloatStateOf(0.18f) }
  var wNorm by remember { mutableFloatStateOf(0.84f) }
  var hNorm by remember { mutableFloatStateOf(0.12f) }
  var submitted by remember(page1Based) { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = { if (!isBusy && !submitted) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 480.dp).testTag("dialog_confirmar_censura"),
    icon = { Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
    title = { Text("${strings.redactDialogTitle} (${strings.ocrPagePrefix.lowercase()} $page1Based)", fontWeight = FontWeight.Bold) },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(strings.redactDialogWarning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          FilterChip(
            selected = yNorm < 0.25f, label = { Text(strings.zoneTop) }, modifier = Modifier.heightIn(min = 48.dp),
            onClick = { xNorm = 0.08f; yNorm = 0.10f; wNorm = 0.84f; hNorm = 0.14f },
          )
          FilterChip(
            selected = yNorm in 0.25f..0.65f, label = { Text(strings.zoneCenter) }, modifier = Modifier.heightIn(min = 48.dp),
            onClick = { xNorm = 0.08f; yNorm = 0.42f; wNorm = 0.84f; hNorm = 0.16f },
          )
          FilterChip(
            selected = yNorm > 0.65f, label = { Text(strings.zoneBottom) }, modifier = Modifier.heightIn(min = 48.dp),
            onClick = { xNorm = 0.08f; yNorm = 0.76f; wNorm = 0.84f; hNorm = 0.14f },
          )
        }
        Text("${strings.verticalPositionLabel}: ${(yNorm * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        Slider(value = yNorm, onValueChange = { yNorm = it.coerceIn(0.02f, 0.90f) }, valueRange = 0.02f..0.88f, enabled = !isBusy && !submitted)
        Text("${strings.stripHeightLabel}: ${(hNorm * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        Slider(value = hNorm, onValueChange = { hNorm = it.coerceIn(0.04f, 0.45f) }, valueRange = 0.04f..0.45f, enabled = !isBusy && !submitted)
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (!submitted && !isBusy) {
            submitted = true
            onConfirmRedact(listOf(PdfRedactionRect(xNorm, yNorm, wNorm.coerceAtMost(1f - xNorm), hNorm.coerceAtMost(1f - yNorm))))
          }
        },
        enabled = !isBusy && !submitted,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_aplicar_censura_irreversible"),
      ) {
        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(strings.redactConfirmButton)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isBusy && !submitted, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.cancelButton) }
    },
  )
}
