package com.nextscan.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.pdf.RichDocumentPdfCompiler
import com.nextscan.app.data.storage.RichDocumentDraftStore
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.domain.model.RichDocumentTemplate
import com.nextscan.app.domain.model.duplicate
import com.nextscan.app.ui.components.RichDocBlockEditorSheet
import com.nextscan.app.ui.components.RichDocBlockPreviewCard
import com.nextscan.app.ui.components.RichDocPageSetupSheet
import com.nextscan.app.ui.components.RichDocResetConfirmDialog
import com.nextscan.app.ui.components.RichDocSheetChromeStrip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * **Redactor Profesional de Documentos Multipágina (tipo Word → PDF)** 100 % offline:
 * redacta informes, cartas y escritos jurídicos desde cero con alineación real, paleta corporativa,
 * tablas multipágina, vista de encabezado/pie, estimación de páginas y autoguardado atómico.
 */
@Composable
fun RichDocumentWriterDialog(
  initialFolder: String,
  existingFolders: List<String>,
  savedSignaturePng: ByteArray?,
  onDismiss: () -> Unit,
  onPdfCompiled: (title: String, folder: String, pdfBytes: ByteArray, pageCount: Int) -> Unit,
  onError: (String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var draft by remember {
    mutableStateOf(
      RichDocumentDraftStore.loadDraft(context, savedSignaturePng)
        ?: RichDocumentTemplate.EN_BLANCO.createDraft(initialFolder, savedSignaturePng),
    )
  }
  var undoStack by remember { mutableStateOf<List<RichDocumentDraft>>(emptyList()) }
  var redoStack by remember { mutableStateOf<List<RichDocumentDraft>>(emptyList()) }
  var editingBlockId by remember { mutableStateOf<String?>(null) }
  var showPageSetup by remember { mutableStateOf(false) }
  var showResetConfirm by remember { mutableStateOf(false) }
  var isCompiling by remember { mutableStateOf(false) }
  var activeTemplate by remember { mutableStateOf<RichDocumentTemplate?>(null) }

  LaunchedEffect(draft) {
    withContext(Dispatchers.IO) { RichDocumentDraftStore.saveDraft(context, draft) }
  }

  fun commitDraft(next: RichDocumentDraft) {
    undoStack = (undoStack + draft).takeLast(20)
    redoStack = emptyList()
    draft = next
  }

  fun appendBlock(block: RichDocBlock, openEditor: Boolean = true) {
    commitDraft(draft.copy(blocks = draft.blocks + block))
    if (openEditor) editingBlockId = block.id
  }

  val estPages = remember(draft) { draft.estimatePageCount() }
  val estWords = remember(draft) { draft.estimateWordCount() }

  Dialog(
    onDismissRequest = { if (!isCompiling) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
  ) {
    BackHandler(enabled = !isCompiling) {
      when {
        editingBlockId != null -> editingBlockId = null
        showPageSetup -> showPageSetup = false
        showResetConfirm -> showResetConfirm = false
        else -> onDismiss()
      }
    }
    Surface(
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding().testTag("dialog_redactor_documentos"),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          IconButton(onClick = onDismiss, enabled = !isCompiling, modifier = Modifier.testTag("btn_cerrar_redactor")) {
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
            enabled = undoStack.isNotEmpty() && !isCompiling,
            onClick = {
              val prev = undoStack.lastOrNull() ?: return@IconButton
              redoStack = (redoStack + draft).takeLast(20); undoStack = undoStack.dropLast(1); draft = prev
            },
            modifier = Modifier.testTag("btn_redactor_undo"),
          ) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer") }
          IconButton(
            enabled = redoStack.isNotEmpty() && !isCompiling,
            onClick = {
              val next = redoStack.lastOrNull() ?: return@IconButton
              undoStack = (undoStack + draft).takeLast(20); redoStack = redoStack.dropLast(1); draft = next
            },
            modifier = Modifier.testTag("btn_redactor_redo"),
          ) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer") }
          IconButton(
            onClick = { showPageSetup = true },
            enabled = !isCompiling,
            modifier = Modifier.testTag("btn_redactor_diseno_pagina"),
          ) { Icon(Icons.Rounded.Tune, contentDescription = "Diseño de página y márgenes") }
          Button(
            enabled = !isCompiling && draft.blocks.isNotEmpty(),
            onClick = {
              isCompiling = true
              scope.launch {
                val res = withContext(Dispatchers.Default) { RichDocumentPdfCompiler.compile(draft) }
                isCompiling = false
                res.fold(
                  onSuccess = { compiled ->
                    withContext(Dispatchers.IO) { RichDocumentDraftStore.clearDraft(context) }
                    val safeTitle = draft.title.trim().ifBlank { "Documento_Redactado" }
                    val safeFolder = VaultMetadataStore.sanitizeFolderName(draft.folder)
                    onPdfCompiled(safeTitle, safeFolder, compiled.pdfBytes, compiled.pageCount)
                  },
                  onFailure = { e -> onError(e.message ?: "No se pudo compilar el documento PDF.") },
                )
              }
            },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier.testTag("btn_compilar_documento_pdf"),
          ) {
            if (isCompiling) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
              Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Crear PDF", fontWeight = FontWeight.SemiBold)
            }
          }
        }

        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = draft.title,
            onValueChange = { draft = draft.copy(title = it.take(72)) },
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
                onClick = {
                  activeTemplate = tpl
                  commitDraft(tpl.createDraft(draft.folder, savedSignaturePng))
                },
                label = { Text(tpl.labelEs) },
                modifier = Modifier.testTag("chip_plantilla_${tpl.name.lowercase()}"),
              )
            }
            AssistChip(
              onClick = { showResetConfirm = true },
              leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text("Limpiar") },
              modifier = Modifier.testTag("btn_redactor_limpiar"),
            )
          }
        }

        Box(
          modifier = Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            item(key = "chrome_header") {
              RichDocSheetChromeStrip(
                label = "Encabezado de hoja",
                value = draft.headerText,
                placeholder = "Toca para añadir encabezado o cambiar márgenes",
                trailingBadge = "${draft.fontFamily.labelEs.substringBefore(" /")}",
                tag = "franja_encabezado_hoja",
                onClick = { showPageSetup = true },
              )
            }
            itemsIndexed(draft.blocks, key = { _, b -> b.id }) { idx, block ->
              RichDocBlockPreviewCard(
                block = block,
                fontFamily = draft.fontFamily,
                index = idx,
                total = draft.blocks.size,
                onEdit = { editingBlockId = block.id },
                onMoveUp = {
                  if (idx > 0) {
                    val list = draft.blocks.toMutableList()
                    val item = list.removeAt(idx); list.add(idx - 1, item)
                    commitDraft(draft.copy(blocks = list))
                  }
                },
                onMoveDown = {
                  if (idx < draft.blocks.lastIndex) {
                    val list = draft.blocks.toMutableList()
                    val item = list.removeAt(idx); list.add(idx + 1, item)
                    commitDraft(draft.copy(blocks = list))
                  }
                },
                onDuplicate = {
                  val list = draft.blocks.toMutableList().apply { add(idx + 1, block.duplicate()) }
                  commitDraft(draft.copy(blocks = list))
                },
                onDelete = {
                  if (draft.blocks.size > 1) commitDraft(draft.copy(blocks = draft.blocks.filterIndexed { i, _ -> i != idx }))
                },
              )
            }
            item(key = "chrome_footer") {
              RichDocSheetChromeStrip(
                label = "Pie de página",
                value = draft.footerText,
                placeholder = "Toca para configurar pie de página",
                trailingBadge = if (draft.showPageNumbers) "Pág. 1 de ~$estPages" else "Sin numerar",
                tag = "franja_pie_hoja",
                onClick = { showPageSetup = true },
              )
            }
          }
        }

        Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            InsertBlockChip("+ Párrafo", Icons.AutoMirrored.Rounded.Notes, "btn_doc_add_paragraph") {
              appendBlock(RichDocBlock.Paragraph(text = "", alignment = ComposerTextAlignment.JUSTIFY))
            }
            InsertBlockChip("+ Título", Icons.Rounded.Title, "btn_doc_add_heading") {
              appendBlock(RichDocBlock.Heading(text = "Nueva sección", level = 2))
            }
            InsertBlockChip("+ Lista", Icons.AutoMirrored.Rounded.FormatListBulleted, "btn_doc_add_list") {
              appendBlock(RichDocBlock.BulletList(items = listOf("Primer punto", "Segundo punto")))
            }
            InsertBlockChip("+ Tabla", Icons.Rounded.TableChart, "btn_doc_add_table") {
              appendBlock(
                RichDocBlock.Table(
                  headers = listOf("Columna 1", "Columna 2", "Columna 3"),
                  rows = listOf(listOf("Dato 1", "Dato 2", "Dato 3"), listOf("Dato 4", "Dato 5", "Dato 6")),
                ),
              )
            }
            InsertBlockChip("+ Destacado", Icons.Rounded.CallToAction, "btn_doc_add_callout") {
              appendBlock(RichDocBlock.Callout(title = "Nota importante", body = "Resumen o aclaración destacada."))
            }
            InsertBlockChip("+ Firma", Icons.Rounded.Draw, "btn_doc_add_signature") {
              appendBlock(RichDocBlock.SignatureBlock(signerName = "Nombre completo", signerRole = "Cargo / Documento", signaturePng = savedSignaturePng))
            }
            InsertBlockChip("+ Salto pág.", Icons.Rounded.InsertPageBreak, "btn_doc_add_pagebreak") {
              appendBlock(RichDocBlock.PageBreak(), openEditor = false)
            }
            InsertBlockChip("+ Línea", Icons.Rounded.HorizontalRule, "btn_doc_add_divider") {
              appendBlock(RichDocBlock.Divider(), openEditor = false)
            }
          }
        }
      }
    }
  }

  val activeEditBlock = editingBlockId?.let { id -> draft.blocks.firstOrNull { it.id == id } }
  if (activeEditBlock != null) {
    RichDocBlockEditorSheet(
      block = activeEditBlock,
      savedSignaturePng = savedSignaturePng,
      onDismiss = { editingBlockId = null },
      onSave = { updated -> commitDraft(draft.copy(blocks = draft.blocks.map { if (it.id == updated.id) updated else it })) },
    )
  }

  if (showPageSetup) {
    RichDocPageSetupSheet(
      draft = draft,
      existingFolders = existingFolders,
      onDismiss = { showPageSetup = false },
      onApply = { updated -> commitDraft(updated) },
    )
  }

  if (showResetConfirm) {
    RichDocResetConfirmDialog(
      onDismiss = { showResetConfirm = false },
      onConfirm = {
        showResetConfirm = false
        activeTemplate = RichDocumentTemplate.EN_BLANCO
        commitDraft(RichDocumentTemplate.EN_BLANCO.createDraft(draft.folder, savedSignaturePng))
      },
    )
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
