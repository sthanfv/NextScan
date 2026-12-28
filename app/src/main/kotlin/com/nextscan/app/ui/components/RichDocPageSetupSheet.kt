package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.nextscan.app.domain.model.DocumentMarginPreset
import com.nextscan.app.domain.model.PdfPageFormat
import com.nextscan.app.domain.model.RichDocFontFamily
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.ui.theme.nextScanSheetContainerColor

/** Hoja modal para configurar formato de papel, orientación, márgenes, tipografía, encabezado y pie. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RichDocPageSetupSheet(
  draft: RichDocumentDraft,
  existingFolders: List<String>,
  onDismiss: () -> Unit,
  onApply: (RichDocumentDraft) -> Unit,
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var current by remember(draft) { mutableStateOf(draft) }
  val folders = remember(existingFolders) { (listOf("", "Trabajo", "Personal", "Trámites") + existingFolders).distinct().take(6) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text("Diseño de página y encabezados", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      Text("Tamaño de hoja", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        PdfPageFormat.entries.forEach { fmt ->
          FilterChip(selected = current.pageFormat == fmt, onClick = { current = current.copy(pageFormat = fmt) }, label = { Text(fmt.label) })
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !current.landscape, onClick = { current = current.copy(landscape = false) }, label = { Text("Vertical") })
        FilterChip(selected = current.landscape, onClick = { current = current.copy(landscape = true) }, label = { Text("Horizontal") })
      }
      Text("Márgenes profesionales", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        DocumentMarginPreset.entries.forEach { m ->
          FilterChip(
            selected = current.marginPreset == m,
            onClick = { current = current.copy(marginPreset = m) },
            label = { Text("${m.labelEs} (${m.detailEs})") },
          )
        }
      }
      Text("Tipografía del documento", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        RichDocFontFamily.entries.forEach { ff ->
          FilterChip(selected = current.fontFamily == ff, onClick = { current = current.copy(fontFamily = ff) }, label = { Text(ff.labelEs) })
        }
      }
      OutlinedTextField(
        value = current.headerText,
        onValueChange = { current = current.copy(headerText = it.take(80)) },
        singleLine = true,
        label = { Text("Encabezado repetido en todas las hojas (opcional)") },
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = current.footerText,
        onValueChange = { current = current.copy(footerText = it.take(70)) },
        singleLine = true,
        label = { Text("Pie de página (opcional)") },
        modifier = Modifier.fillMaxWidth(),
      )
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Numerar páginas automáticamente («Página X de Y»)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = current.showPageNumbers, onCheckedChange = { current = current.copy(showPageNumbers = it) })
      }
      if (folders.size > 1) {
        Text("Guardar en carpeta", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
          folders.forEach { f ->
            FilterChip(selected = current.folder == f, onClick = { current = current.copy(folder = f) }, label = { Text(f.ifBlank { "Sin carpeta" }) })
          }
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onDismiss) { Text("Cancelar") }
        Button(onClick = { onApply(current); onDismiss() }, modifier = Modifier.testTag("btn_aplicar_diseno_pagina")) { Text("Aplicar") }
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}
