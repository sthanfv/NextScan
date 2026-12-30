package com.nextscan.app.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Perfil de hardware evaluado localmente para proteger teléfonos antiguos o con poca RAM. */
data class DevicePerformanceProfile(
  val isLowRamTier: Boolean,
  val recommendedMaxScanSidePx: Int,
  val recommendedJpegQuality: Int,
  val enableGpuGlassEffect: Boolean,
  val maxConcurrentCpuTasks: Int = if (isLowRamTier) 1 else 2,
  val maxConcurrentIoTasks: Int = if (isLowRamTier) 1 else 2,
  val batchBreatherMs: Long = if (isLowRamTier) 18L else 6L,
)

/**
 * Gobernador ligero de memoria y efectos visuales: evita errores `OutOfMemoryError`, picos de CPU
 * y caídas de fotogramas en dispositivos con RAM ajustada o versiones anteriores de Android.
 */
object MemoryGuard {

  private const val LOW_AVAIL_RAM_MB = 450L
  private const val LOW_TOTAL_RAM_MB = 3_200L
  private const val HIGH_HEAP_RATIO = 0.78f

  fun evaluateProfile(context: Context): DevicePerformanceProfile {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    val hasMemInfo =
      runCatching {
        am?.getMemoryInfo(memInfo)
        am != null
      }.getOrDefault(false)
    val availMb = if (hasMemInfo) memInfo.availMem / (1024L * 1024L) else 1024L
    val totalMb = if (hasMemInfo) memInfo.totalMem / (1024L * 1024L) else 4096L
    val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val isLowRam = (am?.isLowRamDevice == true) || availMb < LOW_AVAIL_RAM_MB || totalMb < LOW_TOTAL_RAM_MB
    val supportsGpuGlass = !isLowRam && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val cpuBudget = if (isLowRam || cpuCores <= 4) 1 else (cpuCores / 3).coerceIn(1, 2)
    val ioBudget = if (isLowRam) 1 else 2

    return DevicePerformanceProfile(
      isLowRamTier = isLowRam,
      recommendedMaxScanSidePx = if (isLowRam) 1600 else 2200,
      recommendedJpegQuality = if (isLowRam) 78 else 85,
      enableGpuGlassEffect = supportsGpuGlass,
      maxConcurrentCpuTasks = cpuBudget,
      maxConcurrentIoTasks = ioBudget,
      batchBreatherMs = if (isLowRam) 18L else 6L,
    )
  }

  /** Detecta si la JVM está cerca del techo de heap para reducir resolución o pausar un respiro. */
  fun isHeapPressureHigh(): Boolean {
    val runtime = Runtime.getRuntime()
    val maxMem = runtime.maxMemory().coerceAtLeast(1L)
    val usedMem = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
    return (usedMem.toFloat() / maxMem.toFloat()) >= HIGH_HEAP_RATIO
  }

  /** Formatea tamaños de archivo en español cotidiano (`KB` / `MB`). */
  fun formatSizeHuman(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.forLanguageTag("es"), "%.0f KB", kb)
    return String.format(java.util.Locale.forLanguageTag("es"), "%.2f MB", kb / 1024.0)
  }
}
