@file:Suppress("MatchingDeclarationName")

package com.nextscan.app

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nextscan.app.data.ocr.OcrLanguageManager
import com.nextscan.app.data.ocr.SecureOcrLanguageGateway
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.AppLanguagePickerSheet
import com.nextscan.app.ui.components.DestructiveRedactionConfirmDialog
import com.nextscan.app.ui.components.OcrLanguagesManagerSheet
import com.nextscan.app.ui.components.PdfPasswordUnlockDialog
import com.nextscan.app.ui.components.PdfSafeReadConfirmSheet
import com.nextscan.app.ui.components.ProtectPdfPasswordDialog
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanUiState
import com.nextscan.app.ui.viewmodel.NextScanViewModel
import com.nextscan.app.ui.viewmodel.PdfEditorToolAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado ligero de apertura de los paneles v2.0.0 alojado fuera de [NextScanRootScreen]. */
internal class V2DialogsController(
  val openLanguagePicker: () -> Unit,
  val openOcrLanguagesManager: () -> Unit,
  val openProtectPdf: (PdfDocumentEntry) -> Unit,
  val openDestructiveRedaction: (Int) -> Unit,
  val ocrLanguagesSummary: String,
)

/**
 * Anfitrión unificado de diálogos y lanzadores SAF de NextScan v2.0.0:
 * desbloqueo por contraseña, Modo Seguro, cifrado AES-128, censura irreversible,
 * selector bilingüe ES/EN y gestor de diccionarios `.traineddata` sin conexión.
 */
@Composable
internal fun rememberAndHostV2Dialogs(
  context: Context,
  scope: CoroutineScope,
  state: NextScanUiState,
  viewModel: NextScanViewModel,
  ocrLanguageManager: OcrLanguageManager,
  appLanguage: AppLanguageOption,
  onSelectAppLanguage: (AppLanguageOption) -> Unit,
  onSystemPickerLaunching: () -> Unit,
): V2DialogsController {
  var showLanguageSheet by remember { mutableStateOf(false) }
  var showOcrLanguagesSheet by remember { mutableStateOf(false) }
  var ocrPacksVersion by remember { mutableIntStateOf(0) }
  var downloadingOcrCode by remember { mutableStateOf<String?>(null) }
  var ocrDownloadProgress by remember { mutableIntStateOf(0) }
  var protectTargetDoc by remember { mutableStateOf<PdfDocumentEntry?>(null) }
  var redactTargetPage1Based by remember { mutableStateOf<Int?>(null) }

  val ocrPacks = remember(ocrPacksVersion, ocrLanguageManager) { ocrLanguageManager.listAvailablePacks() }
  val ocrSummary = remember(ocrPacks) {
    ocrPacks.filter { it.isActive }.joinToString(" + ") { it.displayName }.ifBlank { "Español (spa)" }
  }

  val importOcrDictLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      scope.launch {
        val res = withContext(Dispatchers.IO) {
          ocrLanguageManager.importDictionaryFromUri(uri, allowPrivateFileScheme = false)
        }
        res.fold(
          onSuccess = { pack ->
            ocrPacksVersion++
            viewModel.reportNotice("Diccionario OCR «${pack.displayName}» instalado y activado.", isError = false)
          },
          onFailure = { err ->
            viewModel.reportNotice(err.message ?: "No se pudo importar el diccionario OCR.", isError = true)
          },
        )
      }
    }
  }

  val exportProtectedPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
    val payload = viewModel.safStaging.consumeProtectPayload()
    if (destUri != null && payload != null) {
      viewModel.performLibraryAction(LibraryAction.ExportProtectedPdf(payload.first, payload.second, destUri))
    } else {
      payload?.second?.fill('\u0000')
    }
  }

  state.pendingPasswordImport?.let { pending ->
    PdfPasswordUnlockDialog(
      documentName = pending.displayName,
      errorMessage = pending.errorMessage,
      isBusy = state.isBusy,
      onConfirmPassword = { chars -> viewModel.performLibraryAction(LibraryAction.SubmitPendingPdfPassword(chars)) },
      onDismiss = { viewModel.performLibraryAction(LibraryAction.CancelPendingPdfPassword) },
    )
  }

  state.pendingSafeReadImport?.let { pending ->
    PdfSafeReadConfirmSheet(
      documentName = pending.displayName,
      detectedFeatures = pending.detectedFeatures,
      isBusy = state.isBusy,
      onConfirmSafeOpen = { viewModel.performLibraryAction(LibraryAction.ConfirmPendingSafeReadImport) },
      onDismiss = { viewModel.performLibraryAction(LibraryAction.CancelPendingSafeReadImport) },
    )
  }

  protectTargetDoc?.let { target ->
    ProtectPdfPasswordDialog(
      documentName = target.displayName,
      isBusy = state.isBusy,
      onConfirmProtect = { passwordChars ->
        protectTargetDoc = null
        viewModel.safStaging.stageProtectPayload(target, passwordChars)
        onSystemPickerLaunching()
        runCatching { exportProtectedPdfLauncher.launch("${target.displayName}_protegido.pdf") }
          .onFailure {
            viewModel.safStaging.clearProtectPayload()
            viewModel.reportNotice("No se pudo abrir el selector de destino para el PDF protegido.", isError = true)
          }
      },
      onDismiss = { protectTargetDoc = null },
    )
  }

  redactTargetPage1Based?.let { page1 ->
    DestructiveRedactionConfirmDialog(
      page1Based = page1,
      isBusy = state.isBusy,
      onConfirmRedact = { rects ->
        redactTargetPage1Based = null
        viewModel.performEditorTool(PdfEditorToolAction.ApplyDestructiveRedaction(page1, rects))
      },
      onDismiss = { redactTargetPage1Based = null },
    )
  }

  if (showLanguageSheet) {
    AppLanguagePickerSheet(
      selectedOption = appLanguage,
      onSelectLanguage = onSelectAppLanguage,
      onDismiss = { showLanguageSheet = false },
    )
  }

  if (showOcrLanguagesSheet) {
    OcrLanguagesManagerSheet(
      packs = ocrPacks,
      onTogglePack = { code ->
        val currentActive = ocrPacks.filter { it.isActive }.map { it.code }.toMutableSet()
        if (code in currentActive) {
          if (currentActive.size > 1) currentActive.remove(code)
          else viewModel.reportNotice("Debe permanecer al menos un idioma OCR activo.", isError = true)
        } else {
          currentActive.add(code)
        }
        ocrLanguageManager.setActiveLanguages(currentActive.toList())
        ocrPacksVersion++
      },
      onImportDictionary = {
        onSystemPickerLaunching()
        runCatching { importOcrDictLauncher.launch(arrayOf("*/*")) }
          .onFailure { viewModel.reportNotice("No se pudo abrir el selector de archivos.", isError = true) }
      },
      onDeletePack = { code ->
        ocrLanguageManager.deleteImportedPack(code).fold(
          onSuccess = {
            ocrPacksVersion++
            viewModel.reportNotice("Diccionario OCR eliminado.", isError = false)
          },
          onFailure = { err -> viewModel.reportNotice(err.message ?: "No se pudo eliminar el diccionario.", isError = true) },
        )
      },
      onDismiss = { showOcrLanguagesSheet = false },
      downloadingCode = downloadingOcrCode,
      downloadProgressPct = ocrDownloadProgress,
      onDownloadOfficialPack = { code ->
        if (downloadingOcrCode == null) {
          downloadingOcrCode = code
          ocrDownloadProgress = 0
          scope.launch {
            SecureOcrLanguageGateway.downloadAndInstallPack(context, code, ocrLanguageManager) { pct ->
              ocrDownloadProgress = pct
            }.fold(
              onSuccess = { pack ->
                ocrPacksVersion++
                viewModel.reportNotice("Diccionario OCR «${pack.displayName}» instalado y activado.", isError = false)
              },
              onFailure = { err ->
                viewModel.reportNotice(err.message ?: "No se pudo descargar el diccionario OCR.", isError = true)
              },
            )
            downloadingOcrCode = null
            ocrDownloadProgress = 0
          }
        }
      },
    )
  }

  return V2DialogsController(
    openLanguagePicker = { showLanguageSheet = true },
    openOcrLanguagesManager = { showOcrLanguagesSheet = true },
    openProtectPdf = { doc -> protectTargetDoc = doc },
    openDestructiveRedaction = { page1 -> redactTargetPage1Based = page1 },
    ocrLanguagesSummary = ocrSummary,
  )
}
