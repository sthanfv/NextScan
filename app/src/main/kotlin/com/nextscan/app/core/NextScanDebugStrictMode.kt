package com.nextscan.app.core

import android.os.Build
import android.os.StrictMode

/**
 * Guardia automática de salud en tiempo de ejecución recomendada por Google Android (`StrictMode`).
 *
 * Se activa **exclusivamente en compilaciones `debug`** (cero impacto en el APK Release final)
 * para alertar de inmediato en Logcat si alguna pantalla bloquea el hilo visual con lecturas/escrituras
 * de disco o si queda sin cerrar algún recurso nativo (`PdfRenderer`, `ParcelFileDescriptor`, `Activity`).
 */
object NextScanDebugStrictMode {

  /** Activa políticas estrictas de hilo principal y máquina virtual solo cuando [isDebugBuild] es verdadero. */
  fun installIfDebug(isDebugBuild: Boolean): Boolean {
    if (!isDebugBuild) return false
    val threadPolicy =
      StrictMode.ThreadPolicy.Builder()
        .detectDiskReads()
        .detectDiskWrites()
        .detectCustomSlowCalls()
        .penaltyLog()
        .build()

    val vmBuilder =
      StrictMode.VmPolicy.Builder()
        .detectLeakedClosableObjects()
        .detectActivityLeaks()
        .detectLeakedSqlLiteObjects()
        .detectFileUriExposure()
        .penaltyLog()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      vmBuilder.detectNonSdkApiUsage()
    }

    StrictMode.setThreadPolicy(threadPolicy)
    StrictMode.setVmPolicy(vmBuilder.build())
    return true
  }
}
