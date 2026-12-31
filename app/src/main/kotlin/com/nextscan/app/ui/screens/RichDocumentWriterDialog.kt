package com.nextscan.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextscan.app.data.pdf.RichDocumentPdfCompiler
import com.nextscan.app.data.storage.RichDocumentDraftStore
import com.nextscan.app.data.storage.VaultMetadataStore
import com.nextscan.app.domain.model.RichDocBlock
import com.nextscan.app.domain.model.RichDocumentDraft
import com.nextscan.app.domain.model.RichDocumentTemplate
import com.nextscan.app.domain.model.duplicate
import com.nextscan.app.ui.components.AUTOSAVE_DEBOUNCE_MS
import com.nextscan.app.ui.components.AutoSaveSavedToastHost
import com.nextscan.app.ui.components.AutoSaveUiState
import com.nextscan.app.ui.components.RichDocBlockEditorSheet
import com.nextscan.app.ui.components.RichDocBlockPreviewCard
import com.nextscan.app.ui.components.RichDocInsertBlockBar
import com.nextscan.app.ui.components.RichDocPageSetupSheet
import com.nextscan.app.ui.components.RichDocResetConfirmDialog
import com.nextscan.app.ui.components.RichDocSheetChromeStrip
import com.nextscan.app.ui.components.RichDocTitleAndTemplates
import com.nextscan.app.ui.components.RichDocTopBar
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val richWriterDisposalIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
  val strings = nextScanStrings()
  val scope = rememberCoroutineScope()
  var draft by remember {
    mutableStateOf(RichDocumentTemplate.EN_BLANCO.createDraft(initialFolder, savedSignaturePng))
  }
  var isDraftLoaded by remember { mutableStateOf(false) }
  var undoStack by remember { mutableStateOf<List<RichDocumentDraft>>(emptyList()) }
  var redoStack by remember { mutableStateOf<List<RichDocumentDraft>>(emptyList()) }
  var editingBlockId by remember { mutableStateOf<String?>(null) }
  var showPageSetup by remember { mutableStateOf(false) }
  var showResetConfirm by remember { mutableStateOf(false) }
  var isCompiling by remember { mutableStateOf(false) }
  var activeTemplate by remember { mutableStateOf<RichDocumentTemplate?>(null) }
  var autoSaveState by remember { mutableStateOf<AutoSaveUiState>(AutoSaveUiState.Idle) }
  var retrySaveTick by remember { mutableIntStateOf(0) }
  var hasPendingWrite by remember { mutableStateOf(false) }
  val latestDraft by rememberUpdatedState(draft)
  val latestIsLoaded by rememberUpdatedState(isDraftLoaded)
  val appContext = remember(context) { context.applicationContext ?: context }

  LaunchedEffect(Unit) {
    val restored = withContext(Dispatchers.IO) { RichDocumentDraftStore.loadDraft(appContext, savedSignaturePng) }
    if (restored != null) {
      draft = restored
      autoSaveState = AutoSaveUiState.Saved(System.currentTimeMillis(), 1)
    }
    isDraftLoaded = true
  }

  LaunchedEffect(draft, isDraftLoaded, retrySaveTick) {
    if (!isDraftLoaded) return@LaunchedEffect
    val isImmediateRetry = retrySaveTick > 0 && autoSaveState is AutoSaveUiState.Error
    hasPendingWrite = true
    autoSaveState = AutoSaveUiState.Pending(1)
    if (!isImmediateRetry) delay(AUTOSAVE_DEBOUNCE_MS)
    autoSaveState = AutoSaveUiState.Saving(1)
    val savedOk = withContext(Dispatchers.IO) { RichDocumentDraftStore.saveDraft(appContext, draft) }
    if (savedOk) {
      hasPendingWrite = false
      autoSaveState = AutoSaveUiState.Saved(System.currentTimeMillis(), 1)
    } else {
      autoSaveState =
        AutoSaveUiState.Error(
          if (strings.isEnglish) "Could not save draft." else "No se pudo guardar el borrador.",
          1,
        )
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP && latestIsLoaded && hasPendingWrite) {
          val snapshot = latestDraft
          richWriterDisposalIoScope.launch { RichDocumentDraftStore.saveDraft(appContext, snapshot) }
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      if (latestIsLoaded && hasPendingWrite) {
        val snapshot = latestDraft
        richWriterDisposalIoScope.launch { RichDocumentDraftStore.saveDraft(appContext, snapshot) }
      }
    }
  }

  fun commitDraft(next: RichDocumentDraft) {
    undoStack = (undoStack + draft).takeLast(20)
    redoStack = emptyList()
    draft = next
  }

  fun appendBlock(block: RichDocBlock, openEditor: Boolean = true) {
    if (draft.blocks.size >= RichDocumentDraftStore.MAX_BLOCKS) {
      onError(
        if (strings.isEnglish) "Maximum of ${RichDocumentDraftStore.MAX_BLOCKS} blocks reached."
        else "Alcanzaste el límite de ${RichDocumentDraftStore.MAX_BLOCKS} bloques por documento.",
      )
      return
    }
    commitDraft(draft.copy(blocks = draft.blocks + block))
    if (openEditor) editingBlockId = block.id
  }

  val estPages = remember(draft) { draft.estimatePageCount() }
  val estWords = remember(draft) { draft.estimateWordCount() }

  Dialog(
    onDismissRequest = { if (!isCompiling) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
  ) {
    ProvideNextScanDisplayProfile {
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
      Box(modifier = Modifier.fillMaxSize()) {
      Column(modifier = Modifier.fillMaxSize()) {
        RichDocTopBar(
          draft = draft,
          estWords = estWords,
          estPages = estPages,
          canUndo = undoStack.isNotEmpty(),
          canRedo = redoStack.isNotEmpty(),
          isCompiling = isCompiling,
          onClose = onDismiss,
          onUndo = {
            val prev = undoStack.lastOrNull() ?: return@RichDocTopBar
            redoStack = (redoStack + draft).takeLast(20)
            undoStack = undoStack.dropLast(1)
            draft = prev
          },
          onRedo = {
            val next = redoStack.lastOrNull() ?: return@RichDocTopBar
            undoStack = (undoStack + draft).takeLast(20)
            redoStack = redoStack.dropLast(1)
            draft = next
          },
          onOpenPageSetup = { showPageSetup = true },
          autoSaveState = autoSaveState,
          onRetryAutoSave = { retrySaveTick += 1 },
          onCompilePdf = {
            if (isCompiling) return@RichDocTopBar
            isCompiling = true
            val draftSnapshot = draft
            scope.launch {
              try {
                val res =
                  withContext(Dispatchers.Default) {
                    RichDocumentPdfCompiler.compile(draftSnapshot, compressStreams = true, isEnglish = strings.isEnglish)
                  }
                res.fold(
                  onSuccess = { compiled ->
                    hasPendingWrite = false
                    withContext(Dispatchers.IO) { RichDocumentDraftStore.clearDraft(appContext) }
                    val defaultTitle = if (strings.isEnglish) "Drafted_Document" else "Documento_Redactado"
                    val safeTitle = draftSnapshot.title.trim().ifBlank { defaultTitle }
                    val safeFolder = VaultMetadataStore.sanitizeFolderName(draftSnapshot.folder)
                    onPdfCompiled(safeTitle, safeFolder, compiled.pdfBytes, compiled.pageCount)
                  },
                  onFailure = { e ->
                    onError(e.message ?: if (strings.isEnglish) "Could not compile PDF document." else "No se pudo compilar el documento PDF.")
                  },
                )
              } finally {
                isCompiling = false
              }
            }
          },
        )

        RichDocTitleAndTemplates(
          title = draft.title,
          activeTemplate = activeTemplate,
          onTitleChange = { draft = draft.copy(title = it) },
          onSelectTemplate = { tpl ->
            activeTemplate = tpl
            commitDraft(tpl.createDraft(draft.folder, savedSignaturePng))
          },
          onRequestReset = { showResetConfirm = true },
        )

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
                label = if (strings.isEnglish) "Page header" else "Encabezado de hoja",
                value = draft.headerText,
                placeholder = if (strings.isEnglish) "Tap to add header or adjust margins" else "Toca para añadir encabezado o cambiar márgenes",
                trailingBadge = draft.fontFamily.labelEs.substringBefore(" /"),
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
                    val item = list.removeAt(idx)
                    list.add(idx - 1, item)
                    commitDraft(draft.copy(blocks = list))
                  }
                },
                onMoveDown = {
                  if (idx < draft.blocks.lastIndex) {
                    val list = draft.blocks.toMutableList()
                    val item = list.removeAt(idx)
                    list.add(idx + 1, item)
                    commitDraft(draft.copy(blocks = list))
                  }
                },
                onDuplicate = {
                  if (draft.blocks.size >= RichDocumentDraftStore.MAX_BLOCKS) {
                    onError(
                      if (strings.isEnglish) "Maximum of ${RichDocumentDraftStore.MAX_BLOCKS} blocks reached."
                      else "Alcanzaste el límite de ${RichDocumentDraftStore.MAX_BLOCKS} bloques por documento.",
                    )
                  } else {
                    val list = draft.blocks.toMutableList().apply { add(idx + 1, block.duplicate()) }
                    commitDraft(draft.copy(blocks = list))
                  }
                },
                onDelete = {
                  if (draft.blocks.size > 1) commitDraft(draft.copy(blocks = draft.blocks.filterIndexed { i, _ -> i != idx }))
                },
              )
            }
            item(key = "chrome_footer") {
              RichDocSheetChromeStrip(
                label = if (strings.isEnglish) "Page footer" else "Pie de página",
                value = draft.footerText,
                placeholder = if (strings.isEnglish) "Tap to configure page footer" else "Toca para configurar pie de página",
                trailingBadge =
                  when {
                    draft.showPageNumbers && strings.isEnglish -> "Page 1 of ~$estPages"
                    draft.showPageNumbers -> "Pág. 1 de ~$estPages"
                    strings.isEnglish -> "Unnumbered"
                    else -> "Sin numerar"
                  },
                tag = "franja_pie_hoja",
                onClick = { showPageSetup = true },
              )
            }
          }
        }

        RichDocInsertBlockBar(
          savedSignaturePng = savedSignaturePng,
          onAppendBlock = ::appendBlock,
        )
      }
      AutoSaveSavedToastHost(autoSaveState, Modifier.align(Alignment.TopCenter).padding(top = 60.dp))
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
