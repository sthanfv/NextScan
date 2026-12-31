package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.domain.model.RichDocumentTemplate
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.GlassVisualVariant
import com.nextscan.app.ui.theme.LocalBackdropHazeState
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.nextScanStrings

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
  autoSaveState: AutoSaveUiState = AutoSaveUiState.Idle,
  onRetryAutoSave: (() -> Unit)? = null,
) {
  val s = nextScanStrings()
  val marginLabel =
    if (!s.isEnglish) draft.marginPreset.labelEs
    else when (draft.marginPreset.name) {
      "ESTRECHO" -> "Narrow"
      "AMPLIO" -> "Wide"
      else -> "Normal"
    }
  val barGlassTier = LocalGlassTier.current
  val backdropHaze = LocalBackdropHazeState.current
  val display = LocalNextScanDisplay.current
  NextScanGlassSurface(
    shape = RoundedCornerShape(20.dp),
    hazeState = backdropHaze,
    overrideTier = if (barGlassTier == GlassTier.FLAT) GlassTier.FLAT else barGlassTier,
    visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).testTag("cabecera_cristal_redactor"),
  ) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val effectiveW = maxWidth / display.fontScale.coerceAtLeast(1f)
      val isCompactWidth = effectiveW < 520.dp
      val isUltraNarrow = maxWidth < 320.dp
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = if (isUltraNarrow) 2.dp else 4.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(if (isUltraNarrow) 0.dp else 2.dp),
        ) {
          IconButton(onClick = onClose, enabled = !isCompiling, modifier = Modifier.testTag("btn_cerrar_redactor")) {
            Icon(Icons.Rounded.Close, contentDescription = s.tr("Cerrar redactor", "Close writer"))
          }
          if (!isCompactWidth) {
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
              AdaptiveSingleLineText(
                text = draft.title.ifBlank { s.tr("Documento profesional", "Professional document") },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                minFontSize = 11.sp,
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                AdaptiveSingleLineText(
                  text = s.tr(
                    "${draft.pageFormat.label} · $marginLabel · $estWords pal. · ~$estPages pág.",
                    "${draft.pageFormat.label} · $marginLabel · $estWords w · ~$estPages p.",
                  ),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  minFontSize = 9.5.sp,
                  modifier = Modifier.weight(1f, fill = false),
                )
                AutoSaveStatusPill(state = autoSaveState, onRetry = onRetryAutoSave)
              }
            }
          } else {
            Spacer(modifier = Modifier.weight(1f))
          }
          IconButton(
            enabled = canUndo && !isCompiling,
            onClick = onUndo,
            modifier = Modifier.testTag("btn_redactor_undo"),
          ) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = s.tr("Deshacer", "Undo")) }
          IconButton(
            enabled = canRedo && !isCompiling,
            onClick = onRedo,
            modifier = Modifier.testTag("btn_redactor_redo"),
          ) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = s.tr("Rehacer", "Redo")) }
          IconButton(
            onClick = onOpenPageSetup,
            enabled = !isCompiling,
            modifier = Modifier.testTag("btn_redactor_diseno_pagina"),
          ) { Icon(Icons.Rounded.Tune, contentDescription = s.tr("Diseño de página y márgenes", "Page layout & margins")) }
          Button(
            enabled = !isCompiling && draft.blocks.isNotEmpty(),
            onClick = onCompilePdf,
            contentPadding = PaddingValues(horizontal = if (isUltraNarrow) 8.dp else 12.dp, vertical = 8.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_compilar_documento_pdf"),
          ) {
            if (isCompiling) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
            } else {
              Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              AdaptiveSingleLineText(
                text = if (isUltraNarrow) s.tr("PDF", "PDF") else s.tr("Crear PDF", "Create PDF"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.SemiBold,
                minFontSize = 10.sp,
              )
            }
          }
        }
        if (isCompactWidth) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AdaptiveSingleLineText(
              text = s.tr(
                "${draft.pageFormat.label} · $marginLabel · $estWords pal. · ~$estPages pág.",
                "${draft.pageFormat.label} · $marginLabel · $estWords w · ~$estPages p.",
              ),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              minFontSize = 9.5.sp,
              modifier = Modifier.weight(1f),
            )
            AutoSaveStatusPill(state = autoSaveState, onRetry = onRetryAutoSave)
          }
        }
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
  val s = nextScanStrings()
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedTextField(
      value = title,
      onValueChange = { onTitleChange(it.take(72)) },
      singleLine = true,
      label = { Text(s.tr("Nombre del archivo PDF", "PDF file name")) },
      modifier = Modifier.fillMaxWidth().testTag("input_titulo_redactor"),
    )
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      RichDocumentTemplate.entries.forEach { tpl ->
        val tplLabel =
          if (!s.isEnglish) tpl.labelEs
          else when (tpl) {
            RichDocumentTemplate.EN_BLANCO -> "Blank"
            RichDocumentTemplate.CARTA_FORMAL -> "Formal letter"
            RichDocumentTemplate.INFORME_TABLA -> "Report + Table"
            RichDocumentTemplate.ESCRITO_JURIDICO -> "Legal brief"
          }
        FilterChip(
          selected = activeTemplate == tpl,
          onClick = { onSelectTemplate(tpl) },
          label = { Text(tplLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.testTag("chip_plantilla_${tpl.name.lowercase()}"),
        )
      }
      AssistChip(
        onClick = onRequestReset,
        leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(s.tr("Limpiar", "Clear"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
  val s = nextScanStrings()
  val dockGlassTier = LocalGlassTier.current
  val backdropHaze = LocalBackdropHazeState.current
  NextScanGlassSurface(
    shape = RoundedCornerShape(20.dp),
    hazeState = backdropHaze,
    overrideTier = if (dockGlassTier == GlassTier.FLAT) GlassTier.FLAT else dockGlassTier,
    visualVariant = GlassVisualVariant.WINDOWS_LIQUID,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).testTag("barra_bloques_cristal_redactor"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      InsertBlockChip(s.tr("+ Párrafo", "+ Paragraph"), Icons.AutoMirrored.Rounded.Notes, "btn_doc_add_paragraph") {
        onAppendBlock(RichDocBlock.Paragraph(text = "", alignment = ComposerTextAlignment.JUSTIFY), true)
      }
      InsertBlockChip(s.tr("+ Título", "+ Heading"), Icons.Rounded.Title, "btn_doc_add_heading") {
        onAppendBlock(RichDocBlock.Heading(text = s.tr("Nueva sección", "New section"), level = 2), true)
      }
      InsertBlockChip(s.tr("+ Lista", "+ List"), Icons.AutoMirrored.Rounded.FormatListBulleted, "btn_doc_add_list") {
        onAppendBlock(RichDocBlock.BulletList(items = listOf(s.tr("Primer punto", "First item"), s.tr("Segundo punto", "Second item"))), true)
      }
      InsertBlockChip(s.tr("+ Tabla", "+ Table"), Icons.Rounded.TableChart, "btn_doc_add_table") {
        onAppendBlock(
          RichDocBlock.Table(
            headers = listOf(s.tr("Columna 1", "Column 1"), s.tr("Columna 2", "Column 2"), s.tr("Columna 3", "Column 3")),
            rows = listOf(
              listOf(s.tr("Dato 1", "Value 1"), s.tr("Dato 2", "Value 2"), s.tr("Dato 3", "Value 3")),
              listOf(s.tr("Dato 4", "Value 4"), s.tr("Dato 5", "Value 5"), s.tr("Dato 6", "Value 6")),
            ),
          ),
          true,
        )
      }
      InsertBlockChip(s.tr("+ Destacado", "+ Callout"), Icons.Rounded.CallToAction, "btn_doc_add_callout") {
        onAppendBlock(
          RichDocBlock.Callout(
            title = s.tr("Nota importante", "Important note"),
            body = s.tr("Resumen o aclaración destacada.", "Highlighted summary or key note."),
          ),
          true,
        )
      }
      InsertBlockChip(s.tr("+ Firma", "+ Signature"), Icons.Rounded.Draw, "btn_doc_add_signature") {
        onAppendBlock(
          RichDocBlock.SignatureBlock(
            signerName = s.tr("Nombre completo", "Full name"),
            signerRole = s.tr("Cargo / Documento", "Role / ID"),
            signaturePng = savedSignaturePng,
          ),
          true,
        )
      }
      InsertBlockChip(s.tr("+ Salto pág.", "+ Page break"), Icons.Rounded.InsertPageBreak, "btn_doc_add_pagebreak") {
        onAppendBlock(RichDocBlock.PageBreak(), false)
      }
      InsertBlockChip(s.tr("+ Línea", "+ Divider"), Icons.Rounded.HorizontalRule, "btn_doc_add_divider") {
        onAppendBlock(RichDocBlock.Divider(), false)
      }
    }
  }
}

@Composable
private fun InsertBlockChip(label: String, icon: ImageVector, tag: String, onClick: () -> Unit) {
  AssistChip(
    onClick = onClick,
    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.testTag(tag),
  )
}
