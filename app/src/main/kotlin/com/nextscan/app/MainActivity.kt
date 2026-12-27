package com.nextscan.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.nextscan.app.core.BiometricLockHelper
import com.nextscan.app.core.GlassCapabilityDetector
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.VisualEffectsPreferences
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.ui.components.BiometricLockGate
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel

/**
 * Actividad principal de NextScan (`FragmentActivity` para soportar `BiometricPrompt` nativo),
 * encargada del ciclo de vida, intents compartidos, disparo automático de huella/rostro/PIN en
 * `onResume` y preservación de lanzadores del sistema sin desmontar la raíz Compose.
 */
class MainActivity : FragmentActivity() {

  private lateinit var viewModel: NextScanViewModel
  private var isVaultUnlocked by mutableStateOf(true)
  private var biometricError by mutableStateOf<String?>(null)
  private var suppressNextRelock = false
  private var promptInFlight = false
  private var autoPromptDispatchedForLock = false
  private var glassPreference by mutableStateOf(GlassPreference.AUTO)
  private var glassDecision by mutableStateOf(GlassDecision(GlassTier.FLAT, "Evaluando dispositivo…"))
  private val pendingShareQueue = ArrayDeque<IncomingSharePayload>()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = (application as NextScanApplication).container
    glassPreference = VisualEffectsPreferences.getPreference(this)
    refreshGlassDecision()
    val lockEnabled = BiometricLockHelper.isLockEnabled(this)
    BiometricLockHelper.applyWindowSecurityFlag(this, lockEnabled)
    isVaultUnlocked = !lockEnabled
    autoPromptDispatchedForLock = false

    viewModel =
      ViewModelProvider(
        this,
        object : ViewModelProvider.Factory {
          @Suppress("UNCHECKED_CAST")
          override fun <T : ViewModel> create(modelClass: Class<T>): T =
            NextScanViewModel(
              engine = container.nativeEngine,
              repository = container.documentRepository,
              perfProfile = container.performanceProfile,
              scheduler = container.processingScheduler,
              ocrEngine = container.offlineOcrEngine,
              initialBiometricLock = lockEnabled,
              draftManager = container.draftManager,
            ) as T
        },
      )[NextScanViewModel::class.java]

    handleIncomingIntent(intent)

    setContent {
      NextScanTheme(glassTier = glassDecision.effectiveTier) {
        Box(modifier = Modifier.fillMaxSize()) {
          // Mantener NextScanRootScreen montado evita destruir los ActivityResultLauncher al abrir pickers
          NextScanRootScreen(
            viewModel = viewModel,
            thumbnailLoader = container.thumbnailLoader,
            processingScheduler = container.processingScheduler,
            liveQuadAnalyzer = { luma, w, h -> container.nativeEngine.detectLiveQuadLuma(luma, w, h) },
            glassPreference = glassPreference,
            glassDecision = glassDecision,
            onSelectGlassPreference = ::handleSelectGlassPreference,
            onToggleBiometricLock = ::handleToggleBiometricLock,
            onSystemPickerLaunching = { suppressNextRelock = true },
            fontCatalog = container.fontCatalogManager,
            fontGateway = container.fontGateway,
            layoutAnalyzer = container.pageLayoutAnalyzer,
            universalConverter = container.universalConverter,
            onSharePdf = { entry ->
              container.documentRepository.createSharePdfIntent(entry).fold(
                onSuccess = { shareIntent ->
                  suppressNextRelock = true
                  runCatching { startActivity(shareIntent) }
                    .onFailure {
                      suppressNextRelock = false
                      viewModel.reportNotice("No hay aplicaciones disponibles en tu teléfono para compartir este PDF.", isError = true)
                    }
                },
                onFailure = { err ->
                  viewModel.reportNotice(err.message ?: "No se pudo preparar el documento para compartir.", isError = true)
                },
              )
            },
          )
          if (!isVaultUnlocked) {
            BiometricLockGate(
              errorMessage = biometricError,
              onUnlockClick = ::triggerUnlockPrompt,
            )
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    suppressNextRelock = false
    refreshGlassDecision()
    if (!isVaultUnlocked && !promptInFlight && !autoPromptDispatchedForLock) {
      autoPromptDispatchedForLock = true
      window.decorView.post {
        if (!isFinishing && !isDestroyed && !isVaultUnlocked && !promptInFlight) {
          triggerUnlockPrompt()
        }
      }
    }
  }

  override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) {
      // Libera memoria nativa caliente de OCR al pasar la app a segundo plano (cero consumo en reposo)
      (application as? NextScanApplication)?.container?.offlineOcrEngine?.releaseWarmResources()
    }
    if (!isChangingConfigurations && !suppressNextRelock && BiometricLockHelper.isLockEnabled(this)) {
      isVaultUnlocked = false
      autoPromptDispatchedForLock = false
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun refreshGlassDecision() {
    val container = (application as NextScanApplication).container
    val snap = GlassCapabilityDetector.captureSnapshot(this, container.performanceProfile, glassPreference)
    glassDecision = GlassCapabilityDetector.decide(snap)
  }

  private fun handleSelectGlassPreference(pref: GlassPreference) {
    glassPreference = pref
    VisualEffectsPreferences.setPreference(this, pref)
    refreshGlassDecision()
  }

  private fun triggerUnlockPrompt() {
    if (promptInFlight) return
    promptInFlight = true
    biometricError = null
    BiometricLockHelper.authenticate(
      activity = this,
      onSuccess = {
        promptInFlight = false
        biometricError = null
        isVaultUnlocked = true
        while (pendingShareQueue.isNotEmpty()) {
          dispatchIncomingPayload(pendingShareQueue.removeFirst())
        }
      },
      onError = { msg ->
        promptInFlight = false
        biometricError = msg
      },
    )
  }

  private fun handleToggleBiometricLock() {
    val currentlyEnabled = BiometricLockHelper.isLockEnabled(this)
    if (currentlyEnabled) {
      if (!BiometricLockHelper.canAuthenticate(this)) {
        disableBiometricLock()
        return
      }
      BiometricLockHelper.authenticate(
        activity = this,
        title = "Desactivar bloqueo biométrico",
        subtitle = "Confirma tu identidad para quitar la protección de tus documentos.",
        onSuccess = ::disableBiometricLock,
        onError = { msg -> viewModel.reportNotice(msg, isError = true) },
      )
      return
    }
    if (!BiometricLockHelper.canAuthenticate(this)) {
      viewModel.reportNotice(
        "Configura huella, rostro o PIN en Ajustes de Android para activar el bloqueo.",
        isError = true,
      )
      return
    }
    BiometricLockHelper.authenticate(
      activity = this,
      title = "Activar bloqueo biométrico",
      subtitle = "Confirma tu identidad para proteger tus documentos locales.",
      onSuccess = {
        BiometricLockHelper.setLockEnabled(this, true)
        BiometricLockHelper.applyWindowSecurityFlag(this, true)
        viewModel.performLibraryAction(LibraryAction.SetBiometricLockEnabled(true))
        viewModel.reportNotice("Bloqueo biométrico activado.", isError = false)
      },
      onError = { msg -> viewModel.reportNotice(msg, isError = true) },
    )
  }

  private fun disableBiometricLock() {
    BiometricLockHelper.setLockEnabled(this, false)
    BiometricLockHelper.applyWindowSecurityFlag(this, false)
    viewModel.performLibraryAction(LibraryAction.SetBiometricLockEnabled(false))
    viewModel.reportNotice("Bloqueo biométrico desactivado.", isError = false)
  }

  private fun handleIncomingIntent(intent: Intent?) {
    IncomingIntentParser.parseValidated(this, intent).fold(
      onSuccess = { payload ->
        if (payload == null) return
        if (!isVaultUnlocked) {
          if (pendingShareQueue.size < MAX_LOCKED_INTENT_QUEUE) {
            pendingShareQueue.addLast(payload)
          }
          return
        }
        dispatchIncomingPayload(payload)
      },
      onFailure = { err ->
        viewModel.reportNotice(err.message ?: "El archivo compartido no pudo validarse.", isError = true)
      },
    )
  }

  private fun dispatchIncomingPayload(payload: IncomingSharePayload) {
    when (payload) {
      is IncomingSharePayload.PdfUris -> viewModel.importExternalPdfUris(payload.uris, openInViewer = true)
      is IncomingSharePayload.ImageUris -> {
        viewModel.selectTab(NextScanTab.ESCANEAR)
        viewModel.importImageUris(payload.uris)
      }
    }
  }

  companion object {
    private const val MAX_LOCKED_INTENT_QUEUE = 8
  }
}
