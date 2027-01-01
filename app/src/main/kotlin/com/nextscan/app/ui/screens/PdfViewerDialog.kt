package com.nextscan.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceEngine
import com.nextscan.app.data.pdf.PdfDocumentIntelligenceSnapshot
import com.nextscan.app.data.pdf.PdfReadAloudController
import com.nextscan.app.data.pdf.PdfViewerPageSource
import com.nextscan.app.data.pdf.PdfViewerSession
import com.nextscan.app.data.storage.PdfReadingStateStore
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfReaderTheme
import com.nextscan.app.domain.model.PdfReadingLayoutMode
import com.nextscan.app.domain.model.PdfReadingProgress
import com.nextscan.app.domain.model.PdfViewerOrigin
import com.nextscan.app.domain.model.PdfViewerRequest
import com.nextscan.app.ui.components.PdfViewerReadingSurface
import com.nextscan.app.ui.components.PdfViewerSecondaryOverlays
import com.nextscan.app.ui.components.ViewerBottomGlassCapsule
import com.nextscan.app.ui.components.ViewerTopOverlaysStack
import com.nextscan.app.ui.components.ViewerTtsProActions
import com.nextscan.app.ui.components.buildReaderColorFilter
import com.nextscan.app.ui.components.pdfViewerTouchGestures
import com.nextscan.app.ui.components.rememberPdfViewerRenderController
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.io.File
import kotlinx.coroutines.launch

/**
 * Visor PDF Élite a pantalla completa: 3 modos de lectura (*Página*, *Continuo vertical*, *2 págs*),
 * recorte inteligente de márgenes sin condiciones de carrera, búsqueda, índice `/Outlines`,
 * marcadores personales, Modo Reflow con estado de análisis y Lectura en Voz Alta offline (`TTS`).
 */
@Composable
fun PdfViewerDialog(
  document: PdfDocumentEntry,
  onDismiss: () -> Unit,
  onOpenEditor: () -> Unit = {},
  onShare: () -> Unit = {},
  onPrint: () -> Unit = {},
  onExportPageJpg: (Int) -> Unit = {},
  onExtractPageOcr: (Int) -> Unit = {},
  initialPageIndex: Int = 0,
  previewExtraRotationDeg: Int = 0,
  origin: PdfViewerOrigin = PdfViewerOrigin.VAULT,
  sourceUriString: String? = null,
  explicitPageRequested: Boolean = false,
  onSaveExternalToVault: () -> Unit = {},
  sessionOpener: suspend (File) -> Result<PdfViewerPageSource> = { PdfViewerSession.open(it) },
  intelligenceAnalyzer: suspend (File) -> Result<PdfDocumentIntelligenceSnapshot> = {
    PdfDocumentIntelligenceEngine.analyzeFile(it)
  },
  onBitmapCacheKeysChanged: ((Set<Int>) -> Unit)? = null,
) {
  val context = LocalContext.current
  val strings = nextScanStrings()
  val scope = rememberCoroutineScope()
  val stateStore = remember(context) { PdfReadingStateStore(context) }
  val docStateKey = remember(document.filePath, sourceUriString) {
    PdfReadingStateStore.documentStateKey(sourceUriString?.takeIf { it.isNotBlank() } ?: document.filePath)
  }
  val savedProgress = remember(docStateKey) { stateStore.getProgress(docStateKey) }

  val renderCtrl =
    rememberPdfViewerRenderController(
      context = context,
      filePath = document.filePath,
      initialPageCount = document.pageCount,
      sessionOpener = sessionOpener,
      intelligenceAnalyzer = intelligenceAnalyzer,
      onBitmapCacheKeysChanged = onBitmapCacheKeysChanged,
    )
  val totalPages = renderCtrl.totalPages
  val intelligence = renderCtrl.intelligence
  var pendingAutoStartTts by remember(document.filePath) { mutableStateOf(false) }
  var bookmarks by remember(docStateKey) { mutableStateOf(stateStore.getBookmarks(docStateKey)) }

  var readerTheme by remember(docStateKey) { mutableStateOf(savedProgress?.readerTheme ?: PdfReaderTheme.NORMAL) }
  var layoutMode by remember(docStateKey) { mutableStateOf(savedProgress?.layoutMode ?: PdfReadingLayoutMode.SINGLE_PAGE) }
  var autoCropMargins by remember(docStateKey) { mutableStateOf(savedProgress?.autoCropMargins ?: false) }
  var controlsVisible by remember { mutableStateOf(true) }
  var searchVisible by remember { mutableStateOf(false) }
  var searchQuery by remember(document.filePath) { mutableStateOf("") }
  var activeSearchHitIdx by remember(document.filePath) { mutableIntStateOf(0) }
  var showOutlineSheet by remember { mutableStateOf(false) }
  var showReflowOverlay by remember { mutableStateOf(false) }
  var showReadAloudBar by remember { mutableStateOf(false) }
  var pendingExternalUrl by remember { mutableStateOf<String?>(null) }

  var zoom by remember { mutableFloatStateOf(1f) }
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }
  var viewportSize by remember { mutableStateOf(IntSize.Zero) }

  val restoredPage =
    if (explicitPageRequested || initialPageIndex > 0) initialPageIndex
    else savedProgress?.lastPage0Based ?: initialPageIndex
  val safeInitialPage = restoredPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
  val pagerState = rememberPagerState(initialPage = safeInitialPage, pageCount = { totalPages.coerceAtLeast(1) })
  val continuousListState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitialPage)
  var currentPage0 by remember(document.filePath) { mutableIntStateOf(safeInitialPage) }

  val searchHits = remember(intelligence, searchQuery) { intelligence.search(searchQuery) }
  val jumpToPage: (Int) -> Unit = { target ->
    val safe = target.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
    currentPage0 = safe
    scope.launch {
      pagerState.scrollToPage(safe)
      if (layoutMode == PdfReadingLayoutMode.CONTINUOUS_VERTICAL) continuousListState.scrollToItem(safe)
    }
  }

  var ttsControllerRef by remember(document.filePath) { mutableStateOf<PdfReadAloudController?>(null) }
  val ttsController =
    remember(document.filePath, strings.isEnglish) {
      PdfReadAloudController(
        context = context,
        preferEnglish = strings.isEnglish,
        onPageCompleted = {
          if (currentPage0 + 1 < renderCtrl.totalPages) {
            val nextPage = currentPage0 + 1
            jumpToPage(nextPage)
            val nextText = renderCtrl.intelligence.textForPage(nextPage)
            if (nextText.isNotBlank()) ttsControllerRef?.startReadingText(nextText)
          }
        },
      ).also { ttsControllerRef = it }
    }
  val ttsState by ttsController.state.collectAsState()
  DisposableEffect(ttsController) { onDispose { ttsController.close() } }

  val startTtsForCurrentPage: () -> Unit = {
    ttsController.ensureInitialized()
    if (renderCtrl.isAnalyzingIntelligence) {
      pendingAutoStartTts = true
    } else {
      pendingAutoStartTts = false
      ttsController.startReadingText(renderCtrl.intelligence.textForPage(currentPage0))
    }
  }
  val toggleReadAloud: () -> Unit = {
    showReadAloudBar = !showReadAloudBar
    if (showReadAloudBar) {
      startTtsForCurrentPage()
    } else {
      pendingAutoStartTts = false
      ttsController.stop()
    }
  }

  LaunchedEffect(renderCtrl.isAnalyzingIntelligence, intelligence, pendingAutoStartTts, showReadAloudBar, currentPage0) {
    if (!renderCtrl.isAnalyzingIntelligence && pendingAutoStartTts && showReadAloudBar) {
      pendingAutoStartTts = false
      ttsController.startReadingText(intelligence.textForPage(currentPage0))
    }
  }

  LaunchedEffect(pagerState.currentPage, layoutMode) {
    if (layoutMode == PdfReadingLayoutMode.SINGLE_PAGE) currentPage0 = pagerState.currentPage
    zoom = 1f
    offsetX = 0f
    offsetY = 0f
  }

  // Purga bitmaps lejanos en TODOS los modos (incluyendo CONTINUOUS_VERTICAL y TWO_PAGE_SPREAD)
  LaunchedEffect(currentPage0, layoutMode) {
    renderCtrl.pruneDistantPages(currentPage0, keepRadius = 3)
  }

  LaunchedEffect(currentPage0, layoutMode, autoCropMargins, readerTheme) {
    stateStore.saveProgress(
      PdfReadingProgress(docStateKey, currentPage0, zoom, layoutMode, autoCropMargins, readerTheme),
    )
  }

  val colorFilter = remember(readerTheme) { buildReaderColorFilter(readerTheme) }
  val glassTier = LocalGlassTier.current
  val viewerHazeState = rememberHazeState(blurEnabled = glassTier == GlassTier.REAL)
  LaunchedEffect(glassTier) { viewerHazeState.blurEnabled = (glassTier == GlassTier.REAL) }

  val renderErrMsg = strings.tr("Error al dibujar la página.", "Error rendering page.")
  val toggleAutoCropSynchronously: () -> Unit = {
    renderCtrl.invalidateForAutoCropChange()
    autoCropMargins = !autoCropMargins
  }

  val isPageBookmarked = remember(bookmarks, currentPage0) { bookmarks.any { it.page0Based == currentPage0 } }
  val activeHaze = if (glassTier == GlassTier.REAL) viewerHazeState else null

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    ProvideNextScanDisplayProfile {
      Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0B0B0D)).testTag("visor_pdf_dialog")) {
        PdfViewerReadingSurface(
          layoutMode = layoutMode, totalPages = totalPages, currentPage0 = currentPage0,
          isSessionReady = renderCtrl.isSessionReady, renderGeneration = renderCtrl.renderGeneration,
          pagerState = pagerState, continuousListState = continuousListState,
          pageBitmaps = renderCtrl.pageBitmaps, pageErrors = renderCtrl.pageErrors,
          sessionError = renderCtrl.sessionError, zoom = zoom, offsetX = offsetX, offsetY = offsetY,
          safeInitialPage = safeInitialPage, previewExtraRotationDeg = previewExtraRotationDeg,
          colorFilter = colorFilter, linksByPage = intelligence.linksByPage, autoCropMargins = autoCropMargins,
          onRequestRenderPage = { pageIdx -> renderCtrl.requestRender(pageIdx, autoCropMargins, renderErrMsg) },
          onContinuousPageChanged = { idx -> currentPage0 = idx.coerceIn(0, (totalPages - 1).coerceAtLeast(0)) },
          onSpreadPageChanged = { leftPage ->
            val safe = leftPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
            if (currentPage0 != safe) {
              currentPage0 = safe
              scope.launch { pagerState.scrollToPage(safe) }
            }
          },
          onJumpToInternalPage = jumpToPage, onRequestOpenExternalUrl = { url -> pendingExternalUrl = url },
          modifier =
            Modifier
              .fillMaxSize()
              .then(if (activeHaze != null) Modifier.hazeSource(state = activeHaze) else Modifier)
              .clipToBounds()
              .onSizeChanged { viewportSize = it }
              .pdfViewerTouchGestures(
                currentPage0 = currentPage0, layoutMode = layoutMode, getZoom = { zoom },
                getOffsetX = { offsetX }, getOffsetY = { offsetY }, getViewportSize = { viewportSize },
                onToggleControls = { controlsVisible = !controlsVisible },
                onTransformChange = { z, x, y ->
                  zoom = z
                  offsetX = x
                  offsetY = y
                },
              ),
        )

        ViewerTopOverlaysStack(
          controlsVisible = controlsVisible, searchVisible = searchVisible, showReadAloudBar = showReadAloudBar,
          title = document.displayName, currentPage1Based = currentPage0 + 1, totalPages = totalPages, zoom = zoom,
          isExternalQuickView = origin == PdfViewerOrigin.EXTERNAL_QUICK_VIEW, isCurrentPageBookmarked = isPageBookmarked,
          searchQuery = searchQuery, searchHits = searchHits, activeSearchHitIdx = activeSearchHitIdx, ttsState = ttsState,
          isAnalyzingText = renderCtrl.isAnalyzingIntelligence, onTtsRunOcr = { onExtractPageOcr(currentPage0) },
          hazeState = activeHaze, onOpenEditor = onOpenEditor, onShare = onShare, onPrint = onPrint, onDismiss = onDismiss,
          onExportCurrentPageJpg = { onExportPageJpg(currentPage0) }, onToggleSearch = { searchVisible = !searchVisible },
          onOpenOutlineSheet = { showOutlineSheet = true }, onToggleReadAloud = toggleReadAloud,
          onSaveExternalToVault = onSaveExternalToVault,
          onResetZoom = {
            zoom = 1f
            offsetX = 0f
            offsetY = 0f
          },
          onToggleBookmark = {
            bookmarks =
              if (isPageBookmarked) stateStore.removeBookmarkAtPage(docStateKey, currentPage0)
              else stateStore.upsertBookmark(docStateKey, currentPage0, strings.tr("Página ${currentPage0 + 1}", "Page ${currentPage0 + 1}"))
          },
          onSearchQueryChange = { q ->
            searchQuery = q
            activeSearchHitIdx = 0
            intelligence.search(q).firstOrNull()?.let { jumpToPage(it.page0Based) }
          },
          onPrevSearchHit = {
            if (searchHits.isNotEmpty()) {
              activeSearchHitIdx = if (activeSearchHitIdx <= 0) searchHits.lastIndex else activeSearchHitIdx - 1
              jumpToPage(searchHits[activeSearchHitIdx].page0Based)
            }
          },
          onNextSearchHit = {
            if (searchHits.isNotEmpty()) {
              activeSearchHitIdx = (activeSearchHitIdx + 1) % searchHits.size
              jumpToPage(searchHits[activeSearchHitIdx].page0Based)
            }
          },
          onCloseSearch = {
            searchVisible = false
            searchQuery = ""
          },
          onTtsPlayOrResume = { if (ttsState.isPaused) ttsController.resume() else startTtsForCurrentPage() },
          onTtsPause = { ttsController.pause() },
          onTtsStop = {
            pendingAutoStartTts = false
            ttsController.stop()
            showReadAloudBar = false
          },
          onTtsSelectRate = { ttsController.setSpeechRate(it) },
          ttsProActions =
            ViewerTtsProActions(
              onPrevSentence = { ttsController.previousSentence() },
              onNextSentence = { ttsController.nextSentence() },
              onSelectPitch = { ttsController.setSpeechPitch(it) },
              onSelectVoice = { ttsController.selectVoice(it) },
            ),
          modifier = Modifier.align(Alignment.TopCenter),
        )

        AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
          val pageStep = if (layoutMode == PdfReadingLayoutMode.TWO_PAGE_SPREAD) 2 else 1
          ViewerBottomGlassCapsule(
            readerTheme = readerTheme, currentPage0Based = currentPage0, totalPages = totalPages,
            onSelectTheme = { readerTheme = it }, onJumpToPage = jumpToPage, onExportCurrentPageJpg = { onExportPageJpg(currentPage0) },
            onPrevPage = { if (currentPage0 > 0) jumpToPage((currentPage0 - pageStep).coerceAtLeast(0)) },
            onNextPage = { if (currentPage0 < totalPages - 1) jumpToPage((currentPage0 + pageStep).coerceAtMost(totalPages - 1)) },
            onExtractPageOcr = { onExtractPageOcr(currentPage0) }, layoutMode = layoutMode,
            onCycleLayoutMode = {
              val modes = PdfReadingLayoutMode.entries
              layoutMode = modes[(modes.indexOf(layoutMode) + 1) % modes.size]
              if (layoutMode == PdfReadingLayoutMode.CONTINUOUS_VERTICAL) scope.launch { continuousListState.scrollToItem(currentPage0) }
            },
            autoCropMargins = autoCropMargins, onToggleAutoCrop = toggleAutoCropSynchronously,
            onOpenReflowMode = { showReflowOverlay = true }, isReadAloudActive = showReadAloudBar || ttsState.isSpeaking,
            onToggleReadAloud = toggleReadAloud, hazeState = activeHaze,
          )
        }

        PdfViewerSecondaryOverlays(
          context = context, documentTitle = document.displayName, currentPage0 = currentPage0, totalPages = totalPages,
          pageText = intelligence.textForPage(currentPage0), readerTheme = readerTheme, ttsSpeaking = ttsState.isSpeaking,
          isAnalyzingText = renderCtrl.isAnalyzingIntelligence, showReflowOverlay = showReflowOverlay,
          showOutlineSheet = showOutlineSheet, pendingExternalUrl = pendingExternalUrl, outlines = intelligence.outlines,
          bookmarks = bookmarks, onJumpToPage = jumpToPage,
          onReadAloudFromReflow = {
            showReadAloudBar = true
            startTtsForCurrentPage()
          },
          onRunOcr = { onExtractPageOcr(currentPage0) }, onCloseReflow = { showReflowOverlay = false },
          onSaveBookmark = { note -> bookmarks = stateStore.upsertBookmark(docStateKey, currentPage0, note) },
          onRemoveBookmark = { page -> bookmarks = stateStore.removeBookmarkAtPage(docStateKey, page) },
          onCloseOutline = { showOutlineSheet = false }, onDismissExternalUrl = { pendingExternalUrl = null },
        )
      }
    }
  }
}

/** Sobrecarga práctica que recibe directamente un [PdfViewerRequest]. */
@Composable
fun PdfViewerDialog(
  request: PdfViewerRequest, onDismiss: () -> Unit, onOpenEditor: () -> Unit = {}, onShare: () -> Unit = {},
  onPrint: () -> Unit = {}, onExportPageJpg: (Int) -> Unit = {}, onExtractPageOcr: (Int) -> Unit = {},
  onSaveExternalToVault: () -> Unit = {},
) = PdfViewerDialog(
  document = request.document, onDismiss = onDismiss, onOpenEditor = onOpenEditor, onShare = onShare, onPrint = onPrint,
  onExportPageJpg = onExportPageJpg, onExtractPageOcr = onExtractPageOcr, initialPageIndex = request.initialPageIndex,
  previewExtraRotationDeg = request.previewExtraRotationDeg, origin = request.origin, sourceUriString = request.sourceUriString,
  explicitPageRequested = request.explicitPageRequested, onSaveExternalToVault = onSaveExternalToVault,
)
