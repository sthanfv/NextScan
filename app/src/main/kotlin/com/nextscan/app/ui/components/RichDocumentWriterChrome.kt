package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CallToAction
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.InsertPageBreak
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.domain.model.RichDocumentTemplate

/**
 * Barra superior del Redactor Multipágina con estado de páginas, Deshacer/Rehacer,
 * acceso a configuración de márgenes y acción de compilación PDF.
 */
@Composable
internal fun RichDocTopBar(
  draft: RichDocumentDraft,
  estWords: Int,
  estPages: Int,
  canUndo: Boolean,
  canRedo: Boolean,
  isCompiling: Boolean,
  onClose: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  onOpenPageSetup: () -> Unit,
  onCompilePdf: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    IconButton(onClick = onClose, enabled = !isCompiling, modifier = Modifier.testTag("btn_cerrar_redactor")) {
      Icon(Icons.Rounded.Close, contentDescription = "Cerrar redactor")
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = draft.title.ifBlank { "Documento profesional" },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "${draft.pageFormat.label} · ${draft.marginPreset.labelEs} · $estWords pal. · ~$estPages pág.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    IconButton(
      enabled = canUndo && !isCompiling,
      onClick = onUndo,
      modifier = Modifier.testTag("btn_redactor_undo"),
    ) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer") }
    IconButton(
      enabled = canRedo && !isCompiling,
      onClick = onRedo,
      modifier = Modifier.testTag("btn_redactor_redo"),
    ) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer") }
    IconButton(
      onClick = onOpenPageSetup,
      enabled = !isCompiling,
      modifier = Modifier.testTag("btn_redactor_diseno_pagina"),
    ) { Icon(Icons.Rounded.Tune, contentDescription = "Diseño de página y márgenes") }
    Button(
      enabled = !isCompiling && draft.blocks.isNotEmpty(),
      onClick = onCompilePdf,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      modifier = Modifier.testTag("btn_compilar_documento_pdf"),
    ) {
      if (isCompiling) {
        CircularProgressIndicator(
          modifier = Modifier.size(16.dp),
          strokeWidth = 2.dp,
          color = MaterialTheme.colorScheme.onPrimary,
        )
      } else {
        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Crear PDF", fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

/**
 * Campo de título del archivo y selector horizontal de plantillas más acción «Limpiar».
 */
@Composable
internal fun RichDocTitleAndTemplates(
  title: String,
  activeTemplate: RichDocumentTemplate?,
  onTitleChange: (String) -> Unit,
  onSelectTemplate: (RichDocumentTemplate) -> Unit,
  onRequestReset: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedTextField(
      value = title,
      onValueChange = { onTitleChange(it.take(72)) },
      singleLine = true,
      label = { Text("Nombre del archivo PDF") },
      modifier = Modifier.fillMaxWidth().testTag("input_titulo_redactor"),
    )
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      RichDocumentTemplate.entries.forEach { tpl ->
        FilterChip(
          selected = activeTemplate == tpl,
          onClick = { onSelectTemplate(tpl) },
          label = { Text(tpl.labelEs) },
          modifier = Modifier.testTag("chip_plantilla_${tpl.name.lowercase()}"),
        )
      }
      AssistChip(
        onClick = onRequestReset,
        leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("Limpiar") },
        modifier = Modifier.testTag("btn_redactor_limpiar"),
      )
    }
  }
}

/**
 * Barra inferior de inserción rápida de bloques en el Redactor Multipágina.
 */
@Composable
internal fun RichDocInsertBlockBar(
  savedSignaturePng: ByteArray?,
  onAppendBlock: (block: RichDocBlock, openEditor: Boolean) -> Unit,
) {
  Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      InsertBlockChip("+ Párrafo", Icons.AutoMirrored.Rounded.Notes, "btn_doc_add_paragraph") {
        onAppendBlock(RichDocBlock.Paragraph(text = "", alignment = ComposerTextAlignment.JUSTIFY), true)
      }
      InsertBlockChip("+ Título", Icons.Rounded.Title, "btn_doc_add_heading") {
        onAppendBlock(RichDocBlock.Heading(text = "Nueva sección", level = 2), true)
      }
      InsertBlockChip("+ Lista", Icons.AutoMirrored.Rounded.FormatListBulleted, "btn_doc_add_list") {
        onAppendBlock(RichDocBlock.BulletList(items = listOf("Primer punto", "Segundo punto")), true)
      }
      InsertBlockChip("+ Tabla", Icons.Rounded.TableChart, "btn_doc_add_table") {
        onAppendBlock(
          RichDocBlock.Table(
            headers = listOf("Columna 1", "Columna 2", "Columna 3"),
            rows = listOf(listOf("Dato 1", "Dato 2", "Dato 3"), listOf("Dato 4", "Dato 5", "Dato 6")),
          ),
          true,
        )
      }
      InsertBlockChip("+ Destacado", Icons.Rounded.CallToAction, "btn_doc_add_callout") {
        onAppendBlock(RichDocBlock.Callout(title = "Nota importante", body = "Resumen o aclaración destacada."), true)
      }
      InsertBlockChip("+ Firma", Icons.Rounded.Draw, "btn_doc_add_signature") {
        onAppendBlock(
          RichDocBlock.SignatureBlock(signerName = "Nombre completo", signerRole = "Cargo / Documento", signaturePng = savedSignaturePng),
          true,
        )
      }
      InsertBlockChip("+ Salto pág.", Icons.Rounded.InsertPageBreak, "btn_doc_add_pagebreak") {
        onAppendBlock(RichDocBlock.PageBreak(), false)
      }
      InsertBlockChip("+ Línea", Icons.Rounded.HorizontalRule, "btn_doc_add_divider") {
        onAppendBlock(RichDocBlock.Divider(), false)
      }
    }
  }
}

@Composable
private fun InsertBlockChip(label: String, icon: ImageVector, tag: String, onClick: () -> Unit) {
  AssistChip(
    onClick = onClick,
    label = { Text(label) },
    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.testTag(tag),
  )
}
