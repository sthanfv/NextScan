package com.nextscan.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.CompositionLocalProvider
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.export.PdfUniversalConverter
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.OcrLanguageManager
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.DocumentQuadModel
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfExportProfile
import com.nextscan.app.domain.model.PdfViewerOrigin
import com.nextscan.app.ui.components.OcrResultDialog
import com.nextscan.app.ui.components.UniversalConverterBottomSheet
import com.nextscan.app.ui.screens.PdfEditorScreen
import com.nextscan.app.ui.screens.PdfViewerDialog
import com.nextscan.app.ui.screens.RichDocumentWriterDialog
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanLiquidBackdrop
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.NextScanNoticeTranslator
import com.nextscan.app.ui.theme.provideNextScanStrings
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction

/** Raíz de interfaz adaptable de NextScan: biblioteca, visor HD, editor directo, escáner y seguridad v2.0.0. */
@Composable
fun NextScanRootScreen(
  viewModel: NextScanViewModel, onSharePdf: (PdfDocumentEntry) -> Unit,
  thumbnailLoader: PdfThumbnailLoader = remember { PdfThumbnailLoader() }, processingScheduler: ProcessingScheduler? = null,
  liveQuadAnalyzer: ((ByteArray, Int, Int) -> DocumentQuadModel?)? = null, glassPreference: GlassPreference = GlassPreference.AUTO,
  glassDecision: GlassDecision = GlassDecision(GlassTier.FLAT, "Alto contraste sólido activo."), onSelectGlassPreference: (GlassPreference) -> Unit = {},
  onToggleBiometricLock: () -> Unit = {}, onSystemPickerLaunching: () -> Unit = {}, fontCatalog: PdfFontCatalogManager? = null,
  fontGateway: SecureGoogleFontGateway? = null, layoutAnalyzer: PageLayoutAnalyzer? = null, universalConverter: PdfUniversalConverter? = null,
  ocrLanguageManager: OcrLanguageManager? = null, appLanguage: AppLanguageOption = AppLanguageOption.SPANISH,
  onSelectAppLanguage: (AppLanguageOption) -> Unit = {},
  onShareMultiplePdfs: (List<PdfDocumentEntry>) -> Unit = { list -> list.firstOrNull()?.let(onSharePdf) },
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val activeFontCatalog = remember(fontCatalog, context) { fontCatalog ?: PdfFontCatalogManager(context) }
  val activeFontGateway = remember(fontGateway, activeFontCatalog) { fontGateway ?: SecureGoogleFontGateway(activeFontCatalog) }
  val activeOcrLangMgr = remember(ocrLanguageManager, context) { ocrLanguageManager ?: OcrLanguageManager(context) }
  var fontCountVersion by remember { mutableIntStateOf(0) }
  var showGlobalFontDialog by remember { mutableStateOf(false) }
  var showCreateMenuSheet by remember { mutableStateOf(false) }
  var showRichWriterDialog by remember { mutableStateOf(false) }
  var converterTargetDoc by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  val strings = remember(appLanguage, LocalConfiguration.current) { provideNextScanStrings(appLanguage) }
  val distinctFolders = remember(state.documents) { state.documents.map { it.folder }.filter { it.isNotBlank() }.distinct() }
  val fontsSummary = remember(fontCountVersion, activeFontCatalog, strings.isEnglish) {
    val n = activeFontCatalog.listAvailableFonts().count { !it.isBundled }
    when {
      n == 0 -> strings.tr("4 familias métricas de oficina incluidas de fábrica", "4 built-in office font families")
      strings.isEnglish -> "4 built-in families + $n installed ${if (n == 1) "font" else "fonts"}"
      else -> "4 familias de fábrica + $n ${if (n == 1) "fuente instalada" else "fuentes instaladas"}"
    }
  }

  BackHandler(
    enabled =
      state.selectedTab != NextScanTab.DOCUMENTOS &&
        !(state.selectedTab == NextScanTab.EDITOR_PDF && state.hasPendingEditorChanges) &&
        !(state.selectedTab == NextScanTab.ESCANEAR && state.scannedPages.isNotEmpty()),
  ) {
    viewModel.selectTab(NextScanTab.DOCUMENTOS)
  }

  val exporter = remember(context, scope, viewModel, processingScheduler) { RootExportCoordinator(context, scope, viewModel, processingScheduler) }
  val launchers =
    rememberRootSystemLaunchers(context, scope, viewModel, exporter, activeFontCatalog, universalConverter, onSystemPickerLaunching) {
      fontCountVersion++
    }

  LaunchedEffect(state.statusMessage, state.errorMessage, strings.isEnglish) {
    val msg = state.errorMessage ?: state.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(NextScanNoticeTranslator.localize(msg, strings.isEnglish), duration = SnackbarDuration.Short)
      viewModel.clearNotifications()
    }
  }

  CompositionLocalProvider(LocalNextScanStrings provides strings) {
  val v2Host = rememberAndHostV2Dialogs(context, scope, state, viewModel, activeOcrLangMgr, appLanguage, onSelectAppLanguage, onSystemPickerLaunching)
  NextScanLiquidBackdrop {
    BoxWithConstraints(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
      val isWideLayout = maxWidth >= 600.dp
      val isFullScreenCamera = state.selectedTab == NextScanTab.ESCANEAR && !isWideLayout
      val motionTier = rememberMotionPerformanceTier()

      Scaffold(
        containerColor = Color.Transparent,
        // Insets estables en la raíz: cada pestaña gestiona sus propios márgenes para evitar saltos en frame 0
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
          AnimatedVisibility(
            visible = state.selectedTab == NextScanTab.DOCUMENTOS,
            enter = NextScanMotion.sharedAxisZEnter(performanceTier = motionTier),
            exit = NextScanMotion.sharedAxisZExit(performanceTier = motionTier),
            modifier = Modifier.navigationBarsPadding(),
          ) {
            ExtendedFloatingActionButton(
              onClick = { showCreateMenuSheet = true },
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
              shape = RoundedCornerShape(50),
              icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
              text = { Text(strings.actionCreate, fontWeight = FontWeight.SemiBold) },
              modifier = Modifier.testTag("btn_crear_menu"),
            )
          }
        },
        snackbarHost = {
          val snackbarBottom =
            when (state.selectedTab) {
              NextScanTab.EDITOR_PDF -> 78.dp
              NextScanTab.ESCANEAR -> 104.dp
              else -> 0.dp
            }
          SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.navigationBarsPadding().imePadding().padding(bottom = snackbarBottom),
          )
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (isWideLayout) {
            NextScanWideNavigationRail(
              selectedTab = state.selectedTab,
              hasEditorDocument = state.editorDocument != null,
              onSelectTab = viewModel::selectTab,
            )
          }

          Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Column(
              modifier = Modifier.fillMaxSize().then(if (isWideLayout) Modifier.widthIn(max = 1120.dp) else Modifier),
            ) {
              var lastBusyMessage by remember { mutableStateOf(state.busyMessage) }
              if (state.isBusy && state.busyMessage.isNotBlank()) lastBusyMessage = state.busyMessage
              AnimatedVisibility(
                visible = state.isBusy,
                enter = NextScanMotion.sharedAxisYEnter(fromBottom = false, performanceTier = motionTier),
                exit = NextScanMotion.sharedAxisYExit(toTop = true, performanceTier = motionTier),
              ) {
                Column(modifier = Modifier.fillMaxWidth().then(if (!isFullScreenCamera) Modifier.statusBarsPadding() else Modifier)) {
                  LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                  if (lastBusyMessage.isNotBlank()) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                      val localizedBusy = NextScanNoticeTranslator.localize(lastBusyMessage, strings.isEnglish)
                      Text(localizedBusy, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    }
                  }
                }
              }

              AnimatedContent(
                targetState = state.selectedTab,
                transitionSpec = {
                  NextScanMotion.sharedAxisXTransform(
                    forward = targetState.ordinal > initialState.ordinal,
                    performanceTier = motionTier,
                    clipContent = true,
                    useSizeTransform = false,
                  )
                },
                label = "transicion_pantallas",
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
              ) { tab ->
                val isTabTransitionRunning = transition.isRunning
                val tabSafeInsets =
                  if (tab == NextScanTab.ESCANEAR && !isWideLayout) Modifier.fillMaxSize()
                  else Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                Box(modifier = tabSafeInsets) {
                  when (tab) {
                    NextScanTab.DOCUMENTOS ->
                      NextScanLibraryRoute(
                        context = context, scope = scope, state = state, viewModel = viewModel,
                        thumbnailLoader = thumbnailLoader, isWideLayout = isWideLayout, launchers = launchers,
                        v2Host = v2Host, glassPreference = glassPreference, glassDecision = glassDecision,
                        fontsSummary = fontsSummary, appLanguage = appLanguage, isEnglish = strings.isEnglish,
                        pauseBlurDuringTransition = isTabTransitionRunning, onSelectGlassPreference = onSelectGlassPreference,
                        onToggleBiometricLock = onToggleBiometricLock, onOpenAddFont = { showGlobalFontDialog = true },
                        onOpenConverter = { doc -> converterTargetDoc = doc }, onSharePdf = onSharePdf,
                        onShareMultiplePdfs = onShareMultiplePdfs,
                      )
                    NextScanTab.ESCANEAR ->
                      RootScannerTabContent(
                        state = state, viewModel = viewModel, thumbnailLoader = thumbnailLoader,
                        isWideLayout = isWideLayout, existingFolders = distinctFolders,
                        onImportFromGallery = launchers.launchImageImport, liveQuadAnalyzer = liveQuadAnalyzer,
                        isActiveTab = tab == state.selectedTab, isTransitionSettled = !isTabTransitionRunning && tab == state.selectedTab,
                      )
                    NextScanTab.EDITOR_PDF ->
                    PdfEditorScreen(
                      document = state.editorDocument,
                      pages = state.editorPages,
                      isBusy = state.isBusy,
                      hasScannedBatch = state.scannedPages.isNotEmpty(),
                      savedSignaturePng = state.savedSignature?.bytes,
                      thumbnailLoader = thumbnailLoader,
                      isWideLayout = isWideLayout,
                      canUndo = state.canUndoEditor,
                      canRedo = state.canRedoEditor,
                      onGoToLibrary = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
                      onOpenPageInViewer = { pageIdx, extraRot ->
                        state.editorDocument?.let { doc ->
                          viewModel.openViewer(doc, initialPageIndex = pageIdx, previewExtraRotationDeg = extraRot)
                        }
                      },
                      onMovePage = viewModel::moveEditorPage,
                      onRotatePage = viewModel::rotateEditorPage,
                      onDuplicatePage = { uid -> viewModel.performEditorTool(PdfEditorToolAction.DuplicatePage(uid)) },
                      onRemovePage = viewModel::removeEditorPage,
                      onSaveEdited = viewModel::saveEditedPdf,
                      onExtractRange = { from, to -> viewModel.performEditorTool(PdfEditorToolAction.ExtractRange(from, to)) },
                      onAppendExternalPdf = launchers.launchAppendExternalPdf,
                      onAppendScanBatch = { viewModel.performEditorTool(PdfEditorToolAction.AppendScanBatch) },
                      onAppendBlankPage = { viewModel.performEditorTool(PdfEditorToolAction.AppendBlankPage) },
                      onInsertBlankPageAt = { pos, ref, onRes -> viewModel.performEditorTool(PdfEditorToolAction.InsertBlankPageAt(pos, ref, onRes)) },
                      onAppendImageWithConfig = launchers.launchAppendImageWithSpec,
                      onStampSignature = { pngBytes, placement ->
                        viewModel.performEditorTool(PdfEditorToolAction.StampSignature(pngBytes, placement))
                      },
                      onAddTextAnnotation = { ann -> viewModel.performEditorTool(PdfEditorToolAction.AddTextAnnotation(ann)) },
                      onApplyRichTextBox = { spec -> viewModel.performEditorTool(PdfEditorToolAction.ApplyRichTextBox(spec)) },
                      onStampImageOverlay = { uri, spec -> viewModel.performEditorTool(PdfEditorToolAction.StampImageOverlay(uri, spec)) },
                      onAddHighlightsBatch = { list -> viewModel.performEditorTool(PdfEditorToolAction.AddHighlightsBatch(list)) },
                      onAddWatermark = { label -> viewModel.performEditorTool(PdfEditorToolAction.AddWatermark(label)) },
                      onAddPageNumbers = { viewModel.performEditorTool(PdfEditorToolAction.AddPageNumbers) },
                      onExportImages = { doc -> exporter.exportToGallery(doc, null) },
                      onPrintPdf = exporter::printDocument,
                      onStripMetadata = { viewModel.performEditorTool(PdfEditorToolAction.StripMetadata) },
                      onUndo = { viewModel.performEditorTool(PdfEditorToolAction.Undo) },
                      onRedo = { viewModel.performEditorTool(PdfEditorToolAction.Redo) },
                      onCompressPdf = { viewModel.performEditorTool(PdfEditorToolAction.CompressPdf(PdfExportProfile.LIGERA)) },
                      onExtractOcr = { page0 -> viewModel.performEditorTool(PdfEditorToolAction.ExtractOcrText(page0)) },
                      onSystemPickerLaunching = onSystemPickerLaunching,
                      fontCatalog = activeFontCatalog,
                      fontGateway = activeFontGateway,
                      layoutAnalyzer = layoutAnalyzer,
                      onReportNotice = { msg, err -> viewModel.reportNotice(msg, isError = err) },
                      useWorkingDraftSheet = state.editorSourceDocument != null,
                      isNewDocument = state.isNewEditorDocument,
                      hasPendingChanges = state.hasPendingEditorChanges,
                      autoOpenPageComposer = state.autoOpenPageComposer,
                      onConsumeAutoOpenComposer = { viewModel.performEditorTool(PdfEditorToolAction.ConsumeAutoOpenComposer) },
                      onApplyPageComposition = { batch -> viewModel.performEditorTool(PdfEditorToolAction.ApplyPageComposition(batch)) },
                      onApplyAutoPaginatedText = { batch -> viewModel.performEditorTool(PdfEditorToolAction.ApplyAutoPaginatedText(batch)) },
                      onCommitDraftOverwrite = { viewModel.performEditorTool(PdfEditorToolAction.CommitDraftOverwrite) },
                      onCommitDraftAsCopy = { name -> viewModel.performEditorTool(PdfEditorToolAction.CommitDraftAsCopy(name)) },
                      onDiscardSession = { viewModel.performEditorTool(PdfEditorToolAction.DiscardEditorSession) },
                      onShareCurrentPdf = onSharePdf,
                      onOpenUniversalConverter = { doc -> converterTargetDoc = doc },
                      onReorderPage = { from, to -> viewModel.performEditorTool(PdfEditorToolAction.ReorderPage(from, to)) },
                      onRotatePagesBatch = { uids -> viewModel.performEditorTool(PdfEditorToolAction.RotatePagesBatch(uids)) },
                      onDuplicatePagesBatch = { uids -> viewModel.performEditorTool(PdfEditorToolAction.DuplicatePagesBatch(uids)) },
                      onRemovePagesBatch = { uids -> viewModel.performEditorTool(PdfEditorToolAction.RemovePagesBatch(uids)) },
                      onExtractSelectedPages = { uids -> viewModel.performEditorTool(PdfEditorToolAction.ExtractSelectedPages(uids)) },
                      onMakeSearchableOcr = { viewModel.performEditorTool(PdfEditorToolAction.MakeEditorPdfSearchableOcr) },
                      onRequestDestructiveRedaction = v2Host.openDestructiveRedaction,
                      onProtectPdfWithPassword = v2Host.openProtectPdf,
                      onOpenAdvancedTools = { state.editorDocument?.let { viewModel.phase2Toolkit?.openToolkit(it) } },
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  state.viewerRequest?.let { req ->
    val isQuickView = req.origin == PdfViewerOrigin.EXTERNAL_QUICK_VIEW
    PdfViewerDialog(
      request = req, onDismiss = viewModel::closeViewer,
      onOpenEditor = {
        if (isQuickView) viewModel.deviceExplorer?.promoteQuickViewToVault(req.document, openEditorAfter = true, onOpenEditor = viewModel::openInEditor)
        else viewModel.openInEditor(req.document)
      },
      onShare = { onSharePdf(req.document) }, onPrint = { exporter.printDocument(req.document) },
      onExportPageJpg = { page0 -> exporter.exportToGallery(req.document, page0) },
      onExtractPageOcr = { page0 -> viewModel.performLibraryAction(LibraryAction.ExtractOcrFromDocument(req.document, page0)) },
      onSaveExternalToVault = { viewModel.deviceExplorer?.promoteQuickViewToVault(req.document) },
    )
  }

  GlobalFontManagementDialogHost(
    visible = showGlobalFontDialog, fontCatalog = activeFontCatalog, fontGateway = activeFontGateway, scope = scope,
    onLaunchLocalFontPicker = launchers.launchFontFilePicker, onFontsUpdated = { fontCountVersion++ },
    onNotice = { msg, err -> viewModel.reportNotice(msg, isError = err) }, onDismiss = { showGlobalFontDialog = false },
  )

  converterTargetDoc?.let { target ->
    UniversalConverterBottomSheet(
      documentDisplayName = target.displayName, onDismiss = { converterTargetDoc = null },
      onSelectSafFormat = { fmt -> launchers.launchUniversalConversionSaf(target, fmt) },
      onExportGalleryPng300Dpi = { exporter.exportToGallery(target, null, losslessPng300Dpi = true) },
      onExportGalleryJpg = { exporter.exportToGallery(target, null, losslessPng300Dpi = false) },
    )
  }

  RootCreateDocumentDialogsHost(
    showCreateMenu = showCreateMenuSheet, selectedFolder = state.selectedFolder, existingFolders = distinctFolders,
    onDismissCreateMenu = { showCreateMenuSheet = false }, onStartRichWriter = { showRichWriterDialog = true },
    onStartCameraScan = { viewModel.selectTab(NextScanTab.ESCANEAR) }, onImportPdf = launchers.launchPdfImport,
    onImportPhotos = {
      viewModel.selectTab(NextScanTab.ESCANEAR)
      launchers.launchImageImport()
    },
    onConfirmBlankPdf = { spec -> viewModel.performLibraryAction(LibraryAction.CreateBlankPdf(spec)) },
  )
  if (showRichWriterDialog) {
    RichDocumentWriterDialog(
      initialFolder = state.selectedFolder, existingFolders = distinctFolders, savedSignaturePng = state.savedSignature?.bytes,
      onDismiss = { showRichWriterDialog = false },
      onPdfCompiled = { t, f, b, p ->
        showRichWriterDialog = false
        viewModel.performLibraryAction(LibraryAction.SaveCompiledRichPdf(t, f, b, p))
      },
      onError = { msg -> viewModel.reportNotice(msg, isError = true) },
    )
  }
  state.ocrResultDialog?.let { ocr ->
    OcrResultDialog(
      result = ocr, onCopied = { msg -> viewModel.reportNotice(msg, isError = false) },
      onDismiss = { viewModel.performLibraryAction(LibraryAction.DismissOcrDialog) },
      onBeforeShare = onSystemPickerLaunching,
    )
  }
  PdfPhase2DialogsHost(controller = viewModel.phase2Toolkit, allDocuments = state.documents)
  }
}
