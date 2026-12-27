package com.nextscan.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.nextscan.app.core.DevicePerformanceProfile
import com.nextscan.app.core.MemoryGuard
import com.nextscan.app.core.ProcessingScheduler
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.nativebridge.AndroidLocalFallbackEngine
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.data.nativebridge.NextScanNativeBridge
import com.nextscan.app.data.nativebridge.ResilientScanEngine
import com.nextscan.app.data.ocr.OfflineOcrEngine
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.data.storage.DocumentVaultRepository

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
  val thumbnailLoader: PdfThumbnailLoader = PdfThumbnailLoader(processingScheduler)
  val offlineOcrEngine: OfflineOcrEngine = OfflineOcrEngine(application, processingScheduler, nativeEngine)
  val fontCatalogManager: PdfFontCatalogManager = PdfFontCatalogManager(application, nativeEngine)
  val fontGateway: SecureGoogleFontGateway = SecureGoogleFontGateway(fontCatalogManager)
  val pageLayoutAnalyzer: PageLayoutAnalyzer =
    PageLayoutAnalyzer(application, nativeEngine, offlineOcrEngine, processingScheduler)
}

class NextScanApplication : Application() {
  lateinit var container: NextScanAppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = NextScanAppContainer(this)
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && ::container.isInitialized) {
      container.thumbnailLoader.clearCache()
    }
  }
}
