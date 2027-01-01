package com.nextscan.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.nextscan.app.core.AppLanguagePreferences
import com.nextscan.app.core.BiometricLockHelper
import com.nextscan.app.core.GlassCapabilityDetector
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.NextScanThemeController
import com.nextscan.app.core.ThemeModePreference
import com.nextscan.app.core.ThemePreferences
import com.nextscan.app.core.VisualEffectsPreferences
import com.nextscan.app.domain.model.AppLanguageOption
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.ui.components.BiometricLockGate
import com.nextscan.app.ui.theme.LocalNextScanStrings
import com.nextscan.app.ui.theme.NextScanNoticeTranslator
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.provideNextScanStrings
import com.nextscan.app.ui.viewmodel.LibraryAction
import com.nextscan.app.ui.viewmodel.NextScanViewModel

/**
 * Actividad principal de NextScan (`FragmentActivity` para soportar `BiometricPrompt` nativo),
 * encargada del ciclo de vida, intents compartidos, disparo automático de huella/rostro/PIN en
 * `onResume`, aislamiento estricto de la bóveda mientras permanece bloqueada y ventana efímera
 * de gracia (45 s) para selectores SAF/compartir sin debilitar el rebloqueo en `onStop`.
 */
class MainActivity : FragmentActivity() {

  private lateinit var viewModel: NextScanViewModel
  private var isVaultUnlocked by mutableStateOf(true)
  private var biometricError by mutableStateOf<String?>(null)
  private var suppressRelockUntilElapsedMs = 0L
  private var relockAfterPickerDeadlineMs = 0L
  private var promptInFlight = false
  private var autoPromptDispatchedForLock = false
  private var glassPreference by mutableStateOf(GlassPreference.AUTO)
  private var glassDecision by mutableStateOf(GlassDecision(GlassTier.FLAT, "Evaluando dispositivo…"))
  private var themeModePreference by mutableStateOf(ThemeModePreference.SYSTEM)
  private var dynamicColorEnabled by mutableStateOf(true)
  private var appLanguage by mutableStateOf(AppLanguageOption.SYSTEM)
  private val pendingShareQueue = ArrayDeque<IncomingSharePayload>()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = (application as NextScanApplication).container
    glassPreference = VisualEffectsPreferences.getPreference(this)
    themeModePreference = ThemePreferences.getThemeMode(this)
    dynamicColorEnabled = ThemePreferences.isDynamicColorEnabled(this)
    appLanguage = AppLanguagePreferences.getLanguage(this)
    refreshGlassDecision()
    val lockEnabled = BiometricLockHelper.isLockEnabled(this)
    BiometricLockHelper.applyWindowSecurityFlag(this, lockEnabled)
    autoPromptDispatchedForLock = false

    viewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T =
        NextScanViewModel(
          engine = container.nativeEngine, repository = container.documentRepository, perfProfile = container.performanceProfile,
          scheduler = container.processingScheduler, ocrEngine = container.offlineOcrEngine, initialBiometricLock = lockEnabled,
          draftManager = container.draftManager, searchableComposer = container.searchablePdfComposer,
          devicePdfRepository = container.devicePdfRepository, phase2CacheDir = applicationContext.cacheDir,
        ) as T
    })[NextScanViewModel::class.java]

    // Sobrevive rotaciones solo en memoria del proceso vivo (ViewModel); jamás se restaura desde Bundle tras muerte de proceso
    isVaultUnlocked = if (!lockEnabled) true else viewModel.isSessionUnlockedInProcess

    handleIncomingIntent(intent)

    setContent {
      val strings = provideNextScanStrings(appLanguage)
      val systemDark = isSystemInDarkTheme()
      val effectiveDark = themeModePreference.resolveDarkTheme(systemDark)
      val view = LocalView.current
      SideEffect {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !effectiveDark
        controller.isAppearanceLightNavigationBars = !effectiveDark
      }
      val themeController =
        NextScanThemeController(
          themeMode = themeModePreference,
          dynamicColorEnabled = dynamicColorEnabled,
          isDarkTheme = effectiveDark,
          onToggleDarkTheme = {
            val next = ThemeModePreference.toggledFrom(effectiveDark)
            themeModePreference = next
            ThemePreferences.setThemeMode(this@MainActivity, next)
          },
          onSelectThemeMode = { mode ->
            themeModePreference = mode
            ThemePreferences.setThemeMode(this@MainActivity, mode)
          },
          onToggleDynamicColor = { enabled ->
            dynamicColorEnabled = enabled
            ThemePreferences.setDynamicColorEnabled(this@MainActivity, enabled)
          },
        )
      NextScanTheme(
        darkTheme = effectiveDark,
        dynamicColor = dynamicColorEnabled,
        glassTier = glassDecision.effectiveTier,
        themeController = themeController,
      ) {
        CompositionLocalProvider(LocalNextScanStrings provides strings) {
          ProvideNextScanDisplayProfile(modifier = Modifier.fillMaxSize()) {
            // Aislamiento estricto: la bóveda y su árbol semántico no se montan mientras el candado esté activo
            if (!isVaultUnlocked) {
              BiometricLockGate(
                errorMessage = biometricError?.let { NextScanNoticeTranslator.localize(it, strings.isEnglish) },
                onUnlockClick = ::triggerUnlockPrompt,
              )
            } else {
              NextScanRootScreen(
                viewModel = viewModel,
                thumbnailLoader = container.thumbnailLoader,
                processingScheduler = container.processingScheduler,
                liveQuadAnalyzer = { luma, w, h -> container.nativeEngine.detectLiveQuadLuma(luma, w, h) },
                glassPreference = glassPreference,
                glassDecision = glassDecision,
                onSelectGlassPreference = ::handleSelectGlassPreference,
                onToggleBiometricLock = ::handleToggleBiometricLock,
                onSystemPickerLaunching = ::grantSystemPickerRelockGrace,
                fontCatalog = container.fontCatalogManager,
                fontGateway = container.fontGateway,
                layoutAnalyzer = container.pageLayoutAnalyzer,
                universalConverter = container.universalConverter,
                ocrLanguageManager = container.ocrLanguageManager,
                appLanguage = appLanguage,
                onSelectAppLanguage = { opt ->
                  appLanguage = opt
                  AppLanguagePreferences.setLanguage(this@MainActivity, opt)
                },
                onSharePdf = { entry ->
                  container.documentRepository.createSharePdfIntent(entry).fold(
                    onSuccess = { shareIntent ->
                      grantSystemPickerRelockGrace()
                      runCatching { startActivity(shareIntent) }.onFailure {
                        suppressRelockUntilElapsedMs = 0L
                        viewModel.reportNotice("No hay aplicaciones disponibles en tu teléfono para compartir este PDF.", isError = true)
                      }
                    },
                    onFailure = { err -> viewModel.reportNotice(err.message ?: "No se pudo preparar el documento para compartir.", isError = true) },
                  )
                },
                onShareMultiplePdfs = { entries ->
                  container.documentRepository.createShareMultiplePdfsIntent(entries).fold(
                    onSuccess = { shareIntent ->
                      grantSystemPickerRelockGrace()
                      runCatching { startActivity(shareIntent) }.onFailure {
                        suppressRelockUntilElapsedMs = 0L
                        viewModel.reportNotice("No hay aplicaciones disponibles en tu teléfono para compartir este PDF.", isError = true)
                      }
                    },
                    onFailure = { err -> viewModel.reportNotice(err.message ?: "No se pudieron compartir los documentos.", isError = true) },
                  )
                },
              )
            }
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    val now = SystemClock.elapsedRealtime()
    if (shouldRelockAfterPicker(now, relockAfterPickerDeadlineMs) && BiometricLockHelper.isLockEnabled(this)) {
      lockVaultImmediately()
    }
    suppressRelockUntilElapsedMs = 0L
    relockAfterPickerDeadlineMs = 0L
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
    val now = SystemClock.elapsedRealtime()
    val pickerGraceActive = shouldSuppressRelock(now, suppressRelockUntilElapsedMs)
    if (pickerGraceActive && !isChangingConfigurations) {
      relockAfterPickerDeadlineMs = suppressRelockUntilElapsedMs
    }
    suppressRelockUntilElapsedMs = 0L
    if (!isChangingConfigurations && !pickerGraceActive && BiometricLockHelper.isLockEnabled(this)) {
      BiometricLockHelper.cancelActivePrompt()
      promptInFlight = false
      lockVaultImmediately()
    }
  }

  override fun onDestroy() {
    if (!isChangingConfigurations) {
      BiometricLockHelper.cancelActivePrompt()
      promptInFlight = false
    }
    super.onDestroy()
  }

  private fun lockVaultImmediately() {
    isVaultUnlocked = false
    (application as? NextScanApplication)?.container?.let { c ->
      c.thumbnailLoader.clearCache()
      c.devicePdfRepository.purgeQuickViewerCache()
    }
    com.nextscan.app.data.storage.SharedPdfCacheHelper.purgeExtractedImages(cacheDir)
    if (::viewModel.isInitialized) {
      viewModel.isSessionUnlockedInProcess = false
      viewModel.safStaging.clearAll()
      viewModel.closeViewer()
      viewModel.performLibraryAction(LibraryAction.DismissOcrDialog)
      viewModel.performLibraryAction(LibraryAction.CancelPendingPdfPassword)
      viewModel.performLibraryAction(LibraryAction.CancelPendingSafeReadImport)
    }
    autoPromptDispatchedForLock = false
  }

  internal fun isVaultUnlockedForTest(): Boolean = isVaultUnlocked

  private fun grantSystemPickerRelockGrace() { suppressRelockUntilElapsedMs = SystemClock.elapsedRealtime() + SYSTEM_PICKER_GRACE_MS }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun refreshGlassDecision() {
    val container = (application as NextScanApplication).container
    glassDecision = GlassCapabilityDetector.decide(GlassCapabilityDetector.captureSnapshot(this, container.performanceProfile, glassPreference))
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
        viewModel.isSessionUnlockedInProcess = true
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
    if (promptInFlight) return
    val currentlyEnabled = BiometricLockHelper.isLockEnabled(this)
    val en = AppLanguagePreferences.resolveIsEnglish(appLanguage)
    if (currentlyEnabled) {
      if (BiometricLockHelper.canDisableLockWithoutPrompt(this)) {
        disableBiometricLock()
        return
      }
      if (!BiometricLockHelper.canAuthenticate(this)) {
        viewModel.reportNotice("No se pudo verificar el bloqueo del dispositivo; la protección permanece activa.", isError = true)
        return
      }
      promptInFlight = true
      val disableSub = if (en) "Confirm your identity to remove protection." else "Confirma tu identidad para quitar la protección."
      BiometricLockHelper.authenticate(
        activity = this,
        title = if (en) "Disable biometric lock" else "Desactivar bloqueo biométrico",
        subtitle = disableSub,
        onSuccess = {
          promptInFlight = false
          disableBiometricLock()
        },
        onError = { msg ->
          promptInFlight = false
          viewModel.reportNotice(msg, isError = true)
        },
      )
      return
    }
    if (!BiometricLockHelper.canAuthenticate(this)) {
      viewModel.reportNotice("Configura huella, rostro o PIN en Ajustes de Android para activar el bloqueo.", isError = true)
      return
    }
    promptInFlight = true
    BiometricLockHelper.authenticate(
      activity = this,
      title = if (en) "Enable biometric lock" else "Activar bloqueo biométrico",
      subtitle = if (en) "Confirm your identity to protect your local documents." else "Confirma tu identidad para proteger tus documentos locales.",
      onSuccess = {
        promptInFlight = false
        BiometricLockHelper.setLockEnabled(this, true)
        BiometricLockHelper.applyWindowSecurityFlag(this, true)
        viewModel.isSessionUnlockedInProcess = true
        viewModel.performLibraryAction(LibraryAction.SetBiometricLockEnabled(true))
        viewModel.reportNotice("Bloqueo biométrico activado.", isError = false)
      },
      onError = { msg ->
        promptInFlight = false
        viewModel.reportNotice(msg, isError = true)
      },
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
          if (pendingShareQueue.size < MAX_LOCKED_INTENT_QUEUE) pendingShareQueue.addLast(payload)
          return
        }
        dispatchIncomingPayload(payload)
      },
      onFailure = { err -> viewModel.reportNotice(err.message ?: "El archivo compartido no pudo validarse.", isError = true) },
    )
  }

  private fun dispatchIncomingPayload(payload: IncomingSharePayload) {
    when (payload) {
      is IncomingSharePayload.PdfUris -> {
        val explorer = viewModel.deviceExplorer
        if (payload.isQuickView && payload.uris.size == 1 && explorer != null) {
          explorer.openExternalPdfQuickView(payload.uris.first())
        } else {
          viewModel.importExternalPdfUris(payload.uris, openInViewer = true)
        }
      }
      is IncomingSharePayload.ImageUris -> {
        viewModel.selectTab(NextScanTab.ESCANEAR)
        viewModel.importImageUris(payload.uris)
      }
    }
  }

  companion object {
    private const val MAX_LOCKED_INTENT_QUEUE = 8
    internal const val SYSTEM_PICKER_GRACE_MS = 45_000L

    /** Determina si la ventana efímera de gracia para un selector del sistema sigue vigente. */
    internal fun shouldSuppressRelock(nowElapsedMs: Long, deadlineElapsedMs: Long): Boolean =
      deadlineElapsedMs > 0L && nowElapsedMs <= deadlineElapsedMs

    /** Indica si la ventana de gracia del selector expiró antes de volver a primer plano. */
    internal fun shouldRelockAfterPicker(nowElapsedMs: Long, deadlineElapsedMs: Long): Boolean =
      deadlineElapsedMs > 0L && nowElapsedMs > deadlineElapsedMs
  }
}
