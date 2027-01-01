package com.nextscan.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.export.PdfUniversalConverter
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.ocr.OcrLanguageManager
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.pdf.SearchablePdfComposer
import com.nextscan.app.data.storage.DevicePdfDiscoveryRepository
import com.nextscan.app.data.storage.DocumentVaultRepository
import com.nextscan.app.data.storage.EditorWorkingDraftManager
import com.nextscan.app.data.storage.PdfReadingStateStore
import com.nextscan.app.data.storage.SharedPdfCacheHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Contenedor único de dependencias locales de NextScan (cero instanciación manual en vistas). */
class NextScanAppContainer(application: Application) {
  val performanceProfile: DevicePerformanceProfile = MemoryGuard.evaluateProfile(application)
  val processingScheduler: ProcessingScheduler = ProcessingScheduler(performanceProfile)
  val nativeEngine: NativeScanEngine =
    ResilientScanEngine(
      primaryRust = NextScanNativeBridge,
      fallbackAndroid = AndroidLocalFallbackEngine(application.cacheDir),
      isNativeAvailable = { NextScanNativeBridge.isNativeLoaded },
    )
  val documentRepository: DocumentVaultRepository =
    DocumentVaultRepository(application, nativeEngine, processingScheduler)
  val readingStateStore: PdfReadingStateStore = PdfReadingStateStore(application)
  val devicePdfRepository: DevicePdfDiscoveryRepository =
    DevicePdfDiscoveryRepository(application, nativeEngine, readingStateStore, processingScheduler)
  val thumbnailLoader: PdfThumbnailLoader = PdfThumbnailLoader(processingScheduler)
  val ocrLanguageManager: OcrLanguageManager = OcrLanguageManager(application)
  val offlineOcrEngine: OfflineOcrEngine =
    OfflineOcrEngine(application, processingScheduler, nativeEngine, performanceProfile.isLowRamTier)
  val searchablePdfComposer: SearchablePdfComposer =
    SearchablePdfComposer(application, nativeEngine, offlineOcrEngine, processingScheduler, performanceProfile.isLowRamTier)
  val fontCatalogManager: PdfFontCatalogManager = PdfFontCatalogManager(application, nativeEngine)
  val fontGateway: SecureGoogleFontGateway = SecureGoogleFontGateway(fontCatalogManager, application)
  val pageLayoutAnalyzer: PageLayoutAnalyzer =
    PageLayoutAnalyzer(application, nativeEngine, offlineOcrEngine, processingScheduler)
  val draftManager: EditorWorkingDraftManager =
    EditorWorkingDraftManager(application, isLowRamTier = performanceProfile.isLowRamTier) { bytes ->
      nativeEngine.inspectPdfPageCount(bytes).getOrDefault(1)
    }
  val universalConverter: PdfUniversalConverter =
    PdfUniversalConverter(
      context = application,
      nativeEngine = nativeEngine,
      ocrEngine = offlineOcrEngine,
      scheduler = processingScheduler,
      isLowRamTier = performanceProfile.isLowRamTier,
    )
}

class NextScanApplication : Application() {
  lateinit var container: NextScanAppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    com.nextscan.app.core.NextScanDebugStrictMode.installIfDebug(BuildConfig.DEBUG)
    container = NextScanAppContainer(this)
    // Limpieza única en segundo plano al arranque (sin servicios persistentes ni drenaje de batería)
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      runCatching { SharedPdfCacheHelper.cleanupOrphanedTempFiles(applicationContext) }
      runCatching { container.devicePdfRepository.purgeQuickViewerCache() }
    }
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && ::container.isInitialized) {
      container.offlineOcrEngine.releaseWarmResources()
      container.fontCatalogManager.clearTypefaceCache()
    }
    if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && ::container.isInitialized) {
      container.thumbnailLoader.clearCache()
    }
  }
}
