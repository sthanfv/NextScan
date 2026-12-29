package com.nextscan.app

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.export.ExportConversionFormat
import com.nextscan.app.data.export.PdfUniversalConverter
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.fonts.SfntFontValidator
import com.nextscan.app.data.pdf.PdfExportAndPrintHelper
import com.nextscan.app.data.storage.PublicDownloadsExporter
import com.nextscan.app.domain.model.BlankPdfCreationSpec
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.AddFontChoiceDialog
import com.nextscan.app.ui.components.CreateActionBottomSheet
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Barra lateral adaptable para pantallas anchas (`≥ 600 dp`, tablets y modo horizontal). */
@Composable
internal fun NextScanWideNavigationRail(
  selectedTab: NextScanTab,
  hasEditorDocument: Boolean,
  onSelectTab: (NextScanTab) -> Unit,
) {
  val strings = nextScanStrings()
  NavigationRail(containerColor = Color.Transparent, modifier = Modifier.fillMaxHeight().padding(top = 8.dp)) {
    NavigationRailItem(
      selected = selectedTab == NextScanTab.DOCUMENTOS,
      onClick = { onSelectTab(NextScanTab.DOCUMENTOS) },
      icon = { Icon(Icons.Rounded.FolderCopy, contentDescription = null) },
      label = { Text(strings.tabDocuments) },
    )
    NavigationRailItem(
      selected = selectedTab == NextScanTab.ESCANEAR,
      onClick = { onSelectTab(NextScanTab.ESCANEAR) },
      icon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) },
      label = { Text(strings.tabScan) },
    )
    if (hasEditorDocument) {
      NavigationRailItem(
        selected = selectedTab == NextScanTab.EDITOR_PDF,
        onClick = { onSelectTab(NextScanTab.EDITOR_PDF) },
        icon = { Icon(Icons.Rounded.EditNote, contentDescription = null) },
        label = { Text(strings.tabEditor) },
      )
    }
  }
}

/** Coordinador de exportación local a Galería, Descargas e Impresión sin bloquear la interfaz. */
internal class RootExportCoordinator(
  private val context: Context,
  private val scope: CoroutineScope,
  private val viewModel: NextScanViewModel,
  private val processingScheduler: ProcessingScheduler?,
) {
  private val galleryExportInFlight = AtomicBoolean(false)

  fun exportToGallery(doc: PdfDocumentEntry, page0: Int?, losslessPng300Dpi: Boolean = false) {
    if (!galleryExportInFlight.compareAndSet(false, true)) return
    scope.launch {
      try {
        PdfExportAndPrintHelper.exportPdfPagesToGallery(context, doc, page0, processingScheduler, losslessPng300Dpi).fold(
          onSuccess = { n ->
            val fmt = if (losslessPng300Dpi) "PNG 300 DPI" else "JPG"
            val msg = if (n == 1) "Imagen $fmt guardada en Galería (NextScan)." else "$n imágenes $fmt guardadas en Galería."
            viewModel.reportNotice(msg, isError = false)
          },
          onFailure = { e -> viewModel.reportNotice(e.message ?: "No se pudieron guardar las imágenes.", isError = true) },
        )
      } finally { galleryExportInFlight.set(false) }
    }
  }

  fun printDocument(doc: PdfDocumentEntry) {
    PdfExportAndPrintHelper.printPdfDocument(context, doc).onFailure { e ->
      viewModel.reportNotice(e.message ?: "No se pudo iniciar la impresión.", isError = true)
    }
  }

  fun savePdfToDownloadsFallback(entry: PdfDocumentEntry) {
    scope.launch {
      PublicDownloadsExporter.savePdfToDownloads(context, entry).fold(
        onSuccess = { p -> viewModel.reportNotice("PDF guardado en $p.", isError = false) },
        onFailure = { e -> viewModel.reportNotice(e.message ?: "No se pudo guardar el PDF.", isError = true) },
      )
    }
  }

  fun saveZipToDownloadsFallback(zipName: String) {
    scope.launch {
      PublicDownloadsExporter.exportVaultZipToDownloads(context, zipName).fold(
        onSuccess = { (c, p) -> viewModel.reportNotice("Respaldo ZIP guardado en $p ($c PDFs).", isError = false) },
        onFailure = { e -> viewModel.reportNotice(e.message ?: "No se pudo crear el respaldo ZIP.", isError = true) },
      )
    }
  }
}

/** Diálogo global invocable desde «Ajustes» para elegir fuentes sugeridas, buscar o importar `.ttf`/`.otf`. */
@Composable
internal fun GlobalFontManagementDialogHost(
  visible: Boolean,
  fontCatalog: PdfFontCatalogManager,
  fontGateway: SecureGoogleFontGateway,
  scope: CoroutineScope,
  onLaunchLocalFontPicker: () -> Unit,
  onFontsUpdated: () -> Unit,
  onNotice: (String, Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  if (!visible) return
  var installedNames by remember { mutableStateOf(fontCatalog.listAvailableFonts().map { it.displayName }.toSet()) }
  var isDownloading by remember { mutableStateOf(false) }
  var activeFamily by remember { mutableStateOf<String?>(null) }
  var statusNotice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

  AddFontChoiceDialog(
    installedFontNames = installedNames,
    isDownloading = isDownloading,
    downloadingFamily = activeFamily,
    statusNotice = statusNotice,
    onDismiss = onDismiss,
    onImportLocalFile = {
      onDismiss()
      onLaunchLocalFontPicker()
    },
    onDownloadFromGoogleFonts = { query ->
      if (isDownloading) return@AddFontChoiceDialog
      isDownloading = true; activeFamily = query; statusNotice = null
      scope.launch {
        fontGateway.downloadAndVerifyFontFamily(query).fold(
          onSuccess = { desc ->
            installedNames = fontCatalog.listAvailableFonts().map { it.displayName }.toSet()
            onFontsUpdated()
            val ok = "Fuente «${desc.displayName}» verificada y guardada en tu biblioteca privada de NextScan."
            statusNotice = ok to false
            onNotice(ok, false)
          },
          onFailure = { err ->
            val msg = err.message ?: "No se pudo descargar la fuente."
            statusNotice = msg to true
            onNotice(msg, true)
          },
        )
        isDownloading = false
        activeFamily = null
      }
    },
  )
}

/** Agrupador de selectores SAF y PhotoPicker del sistema para mantener `NextScanRootScreen` limpio. */
internal class RootSystemLaunchers(
  val launchPdfImport: () -> Unit,
  val launchImageImport: () -> Unit,
  val launchAppendExternalPdf: () -> Unit,
  val launchAppendImageWithSpec: (Float, Boolean) -> Unit,
  val launchExportPdfSaf: (PdfDocumentEntry) -> Unit,
  val launchExportZipSaf: (String) -> Unit,
  val launchRestoreZipSaf: () -> Unit,
  val launchFontFilePicker: () -> Unit,
  val launchUniversalConversionSaf: (PdfDocumentEntry, ExportConversionFormat) -> Unit,
)

@Composable
internal fun rememberRootSystemLaunchers(
  context: Context,
  scope: CoroutineScope,
  viewModel: NextScanViewModel,
  exporter: RootExportCoordinator,
  fontCatalog: PdfFontCatalogManager,
  universalConverter: PdfUniversalConverter?,
  onSystemPickerLaunching: () -> Unit,
  onFontInstalled: () -> Unit,
): RootSystemLaunchers {
  val importPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
    if (uris.isNotEmpty()) viewModel.importExternalPdfUris(uris, openInViewer = false)
  }
  val importPdfSingle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.importExternalPdfUris(listOf(uri), openInViewer = false)
  }
  val importPdfContent = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) viewModel.importExternalPdfUris(listOf(uri), openInViewer = false)
  }
  val appendPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.performEditorTool(PdfEditorToolAction.AppendExternalPdf(uri))
  }
  val appendImg = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      val (scale, keep) = viewModel.safStaging.currentEditorImageSpec()
      viewModel.performEditorTool(PdfEditorToolAction.AppendImagePage(uri, scale, keep))
    }
  }
  val appendImgFallback = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val (scale, keep) = viewModel.safStaging.currentEditorImageSpec()
      viewModel.performEditorTool(PdfEditorToolAction.AppendImagePage(uri, scale, keep))
    }
  }
  val maxImgBatch = DocumentSecurityValidator.MAX_IMPORT_IMAGE_BATCH
  val importImgs = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxImgBatch)) { uris ->
    if (uris.isNotEmpty()) viewModel.importImageUris(uris)
  }
  val importImgFallback = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) viewModel.importImageUris(listOf(uri))
  }
  val exportPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
    val doc = viewModel.safStaging.consumeExportDocument()
    if (destUri != null && doc != null) viewModel.exportDocumentToSaf(doc, destUri)
  }
  val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { destUri ->
    if (destUri != null) viewModel.performLibraryAction(LibraryAction.ExportZipBackup(destUri))
  }
  val restoreZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { zipUri ->
    if (zipUri != null) viewModel.performLibraryAction(LibraryAction.RestoreZipBackup(zipUri))
  }
  val conversionInFlight = remember { AtomicBoolean(false) }
  val convertSaf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { destUri ->
    val spec = viewModel.safStaging.consumeConversion(); val conv = universalConverter
    if (destUri != null && spec != null && conv != null && conversionInFlight.compareAndSet(false, true)) {
      viewModel.reportNotice("Convirtiendo a ${spec.second.titleEs}…", isError = false)
      scope.launch {
        try {
          conv.convertToSafUri(spec.first, spec.second, destUri).fold(
            onSuccess = { viewModel.reportNotice("Exportado correctamente: ${spec.second.titleEs}.", isError = false) },
            onFailure = { e -> viewModel.reportNotice(e.message ?: "No se pudo convertir el documento.", isError = true) },
          )
        } finally { conversionInFlight.set(false) }
      }
    }
  }
  val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { fontUri ->
    if (fontUri == null) return@rememberLauncherForActivityResult
    scope.launch {
      val readRes = withContext(Dispatchers.IO) {
        DocumentSecurityValidator.validateIncomingUris(context, listOf(fontUri), maxCount = 1).mapCatching { valid ->
          val stream = context.contentResolver.openInputStream(valid.first())
            ?: throw IOException("No se pudo abrir el archivo de fuente seleccionado.")
          stream.use { DocumentSecurityValidator.readStreamBounded(it, SfntFontValidator.MAX_FONT_BYTES, "La fuente supera el límite de 2 MB.") }
        }
      }
      val bytes = readRes.getOrElse { e -> viewModel.reportNotice(e.message ?: "No se pudo leer el archivo de fuente.", true); return@launch }
      fontCatalog.registerVerifiedFont(bytes).fold(
        onSuccess = { d -> onFontInstalled(); viewModel.reportNotice("Fuente «${d.displayName}» instalada.", false) },
        onFailure = { e -> viewModel.reportNotice(e.message ?: "Fuente no válida.", true) },
      )
    }
  }

  return RootSystemLaunchers(
    launchPdfImport = {
      onSystemPickerLaunching()
      runCatching { importPdf.launch(arrayOf("application/pdf")) }
        .recoverCatching { importPdfSingle.launch(arrayOf("application/pdf")) }
        .recoverCatching { importPdfContent.launch("application/pdf") }
        .recoverCatching { importPdfContent.launch("*/*") }
        .onFailure { viewModel.reportNotice("Sin selector de archivos activo. Abre el PDF desde tu gestor y elige «NextScan».", true) }
    },
    launchImageImport = {
      onSystemPickerLaunching()
      runCatching { importImgs.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        .recoverCatching { importImgFallback.launch("image/*") }
        .recoverCatching { importImgFallback.launch("*/*") }
        .onFailure { viewModel.reportNotice("No se pudo abrir la galería en tu teléfono.", true) }
    },
    launchAppendExternalPdf = {
      onSystemPickerLaunching()
      runCatching { appendPdf.launch(arrayOf("application/pdf")) }
        .recoverCatching { appendPdf.launch(arrayOf("*/*")) }
        .onFailure { viewModel.reportNotice("Sin selector de archivos activo en tu teléfono.", true) }
    },
    launchAppendImageWithSpec = { scale, keepOrig ->
      viewModel.safStaging.stageEditorImageSpec(scale, keepOrig)
      onSystemPickerLaunching()
      runCatching { appendImg.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        .recoverCatching { appendImgFallback.launch("image/*") }
        .onFailure { viewModel.reportNotice("No se pudo abrir la galería en tu teléfono.", true) }
    },
    launchExportPdfSaf = { entry ->
      viewModel.safStaging.stageExportDocument(entry)
      onSystemPickerLaunching()
      runCatching { exportPdf.launch("${entry.displayName}.pdf") }
        .onFailure { viewModel.safStaging.clearExportDocument(); exporter.savePdfToDownloadsFallback(entry) }
    },
    launchExportZipSaf = { zipName ->
      onSystemPickerLaunching()
      runCatching { exportZip.launch(zipName) }.onFailure { exporter.saveZipToDownloadsFallback(zipName) }
    },
    launchRestoreZipSaf = {
      onSystemPickerLaunching()
      runCatching { restoreZip.launch(arrayOf("application/zip", "application/x-zip-compressed")) }
        .recoverCatching { restoreZip.launch(arrayOf("*/*")) }
        .onFailure { viewModel.reportNotice("No se pudo abrir el selector para restaurar el respaldo ZIP.", true) }
    },
    launchFontFilePicker = {
      onSystemPickerLaunching()
      runCatching { fontPicker.launch(arrayOf("font/*", "application/x-font-ttf", "*/*")) }
        .onFailure { viewModel.reportNotice("Sin selector de archivos disponible.", true) }
    },
    launchUniversalConversionSaf = { doc, format ->
      viewModel.safStaging.stageConversion(doc, format)
      onSystemPickerLaunching()
      val suggestedName = "${doc.displayName}.${format.extension}"
      runCatching { convertSaf.launch(suggestedName) }
        .onFailure { viewModel.safStaging.clearConversion(); viewModel.reportNotice("Sin selector de archivos para guardar la conversión.", true) }
    },
  )
}

/** Anfitrión de la hoja del punto de entrada unificado «Crear» (Nuevo PDF en blanco, Escáner, Importar). */
@Composable
internal fun RootCreateDocumentDialogsHost(
  showCreateMenu: Boolean,
  selectedFolder: String,
  existingFolders: List<String>,
  onDismissCreateMenu: () -> Unit,
  onStartRichWriter: () -> Unit,
  onStartCameraScan: () -> Unit,
  onImportPdf: () -> Unit,
  onImportPhotos: () -> Unit,
  onConfirmBlankPdf: (BlankPdfCreationSpec) -> Unit,
) {
  if (!showCreateMenu) return
  CreateActionBottomSheet(
    initialFolder = selectedFolder, existingFolders = existingFolders, onDismiss = onDismissCreateMenu,
    onConfirmBlankPdf = onConfirmBlankPdf, onStartCameraScan = onStartCameraScan,
    onImportPdf = onImportPdf, onImportPhotos = onImportPhotos, onStartRichWriter = onStartRichWriter,
  )
}

/** Contenido de la pestaña Escáner conectado al Modo Lote continuo del ViewModel. */
@Composable
internal fun RootScannerTabContent(
  state: com.nextscan.app.ui.viewmodel.NextScanUiState,
  viewModel: NextScanViewModel,
  thumbnailLoader: com.nextscan.app.data.pdf.PdfThumbnailLoader,
  isWideLayout: Boolean,
  onImportFromGallery: () -> Unit,
  liveQuadAnalyzer: ((ByteArray, Int, Int) -> com.nextscan.app.domain.model.DocumentQuadModel?)?,
) {
  com.nextscan.app.ui.screens.ScannerScreen(
    scannedPages = state.scannedPages, activeFilter = state.activeFilter, exportProfile = state.exportProfile,
    opticalAdvice = state.opticalAdvice, isBusy = state.isBusy, thumbnailLoader = thumbnailLoader,
    isWideLayout = isWideLayout, batchModeEnabled = state.batchModeEnabled, pendingBatchCaptures = state.pendingBatchCaptures,
    retakingPageId = state.retakingPageId, batchDocName = state.batchDocumentName, batchTargetFolder = state.batchTargetFolder,
    existingFolders = state.documents.map { it.folder }.filter { it.isNotBlank() }.distinct(),
    bookModeEnabled = state.bookModeEnabled, autoCaptureEnabled = state.autoCaptureEnabled,
    onBack = { viewModel.selectTab(NextScanTab.DOCUMENTOS) },
    onSelectFilter = { mode -> viewModel.updateScanConfig(filter = mode) },
    onSelectExportProfile = { prof -> viewModel.updateScanConfig(exportProfile = prof) },
    onBatchDocNameChange = { name -> viewModel.updateScanConfig(batchDocName = name) },
    onSelectBatchFolder = { folder -> viewModel.updateScanConfig(batchFolder = folder) },
    onToggleBatchMode = { viewModel.updateScanConfig(batchMode = !state.batchModeEnabled) },
    onToggleBookMode = { viewModel.updateScanConfig(bookMode = !state.bookModeEnabled) },
    onToggleAutoCapture = { viewModel.updateScanConfig(autoCapture = !state.autoCaptureEnabled) },
    onBatchAction = viewModel::performBatchAction, onCapturedImageBytes = { bytes -> viewModel.addImageBytesToScanBatch(bytes) },
    onImportFromGallery = onImportFromGallery, onReprocessPage = viewModel::reprocessScannedPage,
    onMovePage = viewModel::moveScannedPage, onRemovePage = viewModel::removeScannedPage,
    onExportPdf = { name, idCard -> viewModel.exportScanBatchToPdf(name, idCard) },
    onCameraError = { err -> viewModel.reportNotice(err, isError = true) },
    embedSearchableOcr = state.embedSearchableOcrOnBatch,
    onToggleEmbedSearchableOcr = { enabled -> viewModel.updateScanConfig(embedSearchableOcr = enabled) },
    liveQuadAnalyzer = liveQuadAnalyzer,
  )
}
