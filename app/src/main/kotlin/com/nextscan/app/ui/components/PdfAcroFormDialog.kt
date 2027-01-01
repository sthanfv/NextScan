package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import com.nextscan.app.core.BiometricLockHelper
import com.nextscan.app.data.pdf.PdfAcroFormEngine
import com.nextscan.app.domain.model.FrequentUserProfile
import com.nextscan.app.domain.model.PdfAcroFieldType
import com.nextscan.app.domain.model.PdfAcroFieldUpdate
import com.nextscan.app.domain.model.PdfAcroFormField
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Diálogo a pantalla completa **Formularios `AcroForm` + Mis datos frecuentes**:
 * detecta campos `/Tx`, `/Btn` (casillas) y `/Ch` (listas) y permite autorrellenar en 1 toque
 * con protección biométrica opcional.
 */
@Composable
fun PdfAcroFormDialog(
  document: PdfDocumentEntry,
  isLoading: Boolean,
  fields: List<PdfAcroFormField>,
  frequentProfile: FrequentUserProfile,
  onSaveProfile: (FrequentUserProfile) -> Unit,
  onSaveForm: (List<PdfAcroFieldUpdate>) -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  val context = LocalContext.current
  var showProfileEditor by remember { mutableStateOf(false) }
  var bioMessage by remember { mutableStateOf<String?>(null) }
  val textValues = remember(fields) { mutableStateMapOf<Int, String>() }
  val checkValues = remember(fields) { mutableStateMapOf<Int, Boolean>() }

  LaunchedEffect(fields) {
    fields.forEach { f ->
      textValues[f.objNum] = f.textValue
      checkValues[f.objNum] = f.isChecked
    }
  }

  fun applyAutofill() {
    fields.forEach { f ->
      if (!f.isReadOnly) {
        PdfAcroFormEngine.suggestProfileValue(f, frequentProfile)?.let { suggested ->
          textValues[f.objNum] = suggested
        }
      }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    ProvideNextScanDisplayProfile {
      Surface(
        modifier = Modifier.fillMaxSize().testTag("dialogo_acroform_fase3"),
        color = MaterialTheme.colorScheme.background,
      ) {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
              AdaptiveSingleLineText(
                text = s.tr("Formulario PDF (AcroForm)", "PDF Form (AcroForm)"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              AdaptiveSingleLineText(
                text = document.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_cerrar_acroform"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = s.tr("Cerrar formulario", "Close form"))
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { showProfileEditor = !showProfileEditor },
              modifier = Modifier.heightIn(min = 48.dp).testTag("btn_editar_datos_frecuentes"),
            ) {
              Icon(Icons.Rounded.PersonOutline, contentDescription = null)
              Text(
                s.tr("Mis datos frecuentes", "Frequent data"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
              )
            }
            if (fields.isNotEmpty() && frequentProfile.hasAnyData) {
              OutlinedButton(
                onClick = {
                  bioMessage = null
                  if (!frequentProfile.requireBiometricForAutofill) {
                    applyAutofill()
                  } else {
                    val activity = findFragmentActivity(context)
                    if (activity == null || !BiometricLockHelper.canAuthenticate(activity)) {
                      bioMessage =
                        s.tr(
                          "Configura huella, rostro o PIN en Android para autorrellenar, o desactiva la biometría en «Mis datos frecuentes».",
                          "Set up biometrics or device PIN in Android to autofill, or disable biometric protection in Frequent data.",
                        )
                    } else {
                      BiometricLockHelper.authenticate(
                        activity = activity,
                        title = s.tr("Autorrellenar datos", "Autofill data"),
                        subtitle = s.tr("Confirma tu identidad para usar tus datos frecuentes.", "Confirm identity to use your frequent data."),
                        onSuccess = { applyAutofill() },
                        onError = { msg -> bioMessage = msg },
                      )
                    }
                  }
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_autorrellenar_acroform"),
              ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                Text(
                  s.tr("Autorrellenar", "Autofill"),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(start = 6.dp),
                )
              }
            }
          }

          bioMessage?.let { msg ->
            Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }

          if (showProfileEditor) {
            FrequentProfileEditorCard(
              initial = frequentProfile,
              onSave = {
                onSaveProfile(it)
                showProfileEditor = false
              },
            )
          }

          when {
            isLoading -> {
              Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
              }
            }
            fields.isEmpty() -> {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = s.tr(
                    "Este PDF no contiene campos interactivos AcroForm. Puedes anotarlo o estampar sellos desde las otras herramientas.",
                    "This PDF has no interactive AcroForm fields. You can annotate or stamp it using the other tools.",
                  ),
                  style = MaterialTheme.typography.bodyMedium,
                  modifier = Modifier.padding(16.dp),
                )
              }
            }
            else -> {
              LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("lista_campos_acroform"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                items(fields, key = { it.objNum }) { field ->
                  AcroFormFieldCard(
                    field = field,
                    textValue = textValues[field.objNum].orEmpty(),
                    checked = checkValues[field.objNum] ?: false,
                    onTextChange = { textValues[field.objNum] = it },
                    onCheckedChange = { checkValues[field.objNum] = it },
                  )
                }
              }
              Button(
                onClick = {
                  val updates =
                    fields.filterNot { it.isReadOnly }.map { f ->
                      PdfAcroFieldUpdate(f.objNum, f.type, textValues[f.objNum].orEmpty(), checkValues[f.objNum] ?: false)
                    }
                  onSaveForm(updates)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_guardar_acroform"),
              ) {
                Text(s.tr("Guardar formulario en el PDF", "Save form to PDF"), maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AcroFormFieldCard(
  field: PdfAcroFormField,
  textValue: String,
  checked: Boolean,
  onTextChange: (String) -> Unit,
  onCheckedChange: (Boolean) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      when (field.type) {
        PdfAcroFieldType.CHECKBOX -> {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Checkbox(
              checked = checked,
              onCheckedChange = if (field.isReadOnly) null else onCheckedChange,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("chk_acro_${field.objNum}"),
            )
            Text(field.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
          }
        }
        PdfAcroFieldType.CHOICE -> {
          Text(field.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            field.options.forEach { opt ->
              FilterChip(
                selected = textValue == opt,
                onClick = { if (!field.isReadOnly) onTextChange(opt) },
                label = { Text(opt, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.heightIn(min = 48.dp),
              )
            }
          }
        }
        PdfAcroFieldType.TEXT -> {
          OutlinedTextField(
            value = textValue,
            onValueChange = { if (!field.isReadOnly) onTextChange(it.take(500)) },
            enabled = !field.isReadOnly,
            label = { Text(field.label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_acro_${field.objNum}"),
          )
        }
      }
    }
  }
}

@Composable
private fun FrequentProfileEditorCard(initial: FrequentUserProfile, onSave: (FrequentUserProfile) -> Unit) {
  val s = nextScanStrings()
  var fullName by remember(initial) { mutableStateOf(initial.fullName) }
  var idDoc by remember(initial) { mutableStateOf(initial.idDocument) }
  var email by remember(initial) { mutableStateOf(initial.email) }
  var phone by remember(initial) { mutableStateOf(initial.phone) }
  var requireBio by remember(initial) { mutableStateOf(initial.requireBiometricForAutofill) }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().testTag("card_datos_frecuentes"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedTextField(
        value = fullName,
        onValueChange = { fullName = it },
        label = { Text(s.tr("Nombre completo", "Full name")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("input_perfil_nombre"),
      )
      OutlinedTextField(
        value = idDoc,
        onValueChange = { idDoc = it },
        label = { Text(s.tr("Cédula / DNI / ID", "ID document")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("input_perfil_id"),
      )
      OutlinedTextField(
        value = email,
        onValueChange = { email = it },
        label = { Text(s.tr("Correo", "Email")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("input_perfil_email"),
      )
      OutlinedTextField(
        value = phone,
        onValueChange = { phone = it },
        label = { Text(s.tr("Teléfono", "Phone")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(
          s.tr("Pedir biometría al autorrellenar", "Require biometrics for autofill"),
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.weight(1f),
        )
        Switch(checked = requireBio, onCheckedChange = { requireBio = it })
      }
      Button(
        onClick = {
          onSave(initial.copy(fullName = fullName, idDocument = idDoc, email = email, phone = phone, requireBiometricForAutofill = requireBio))
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_guardar_datos_frecuentes"),
      ) {
        Text(s.tr("Guardar datos frecuentes", "Save frequent data"), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

private tailrec fun findFragmentActivity(ctx: android.content.Context?): FragmentActivity? =
  when (ctx) {
    is FragmentActivity -> ctx
    is android.content.ContextWrapper -> findFragmentActivity(ctx.baseContext)
    else -> null
  }
