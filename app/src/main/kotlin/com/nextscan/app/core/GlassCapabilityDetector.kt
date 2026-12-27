package com.nextscan.app.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** Instantánea inmutable de capacidades del equipo (permite probar todas las reglas en JVM). */
data class GlassHardwareSnapshot(
  val sdkInt: Int,
  val isLowRamDevice: Boolean,
  val isLowRamProfile: Boolean,
  val isPowerSaveMode: Boolean,
  val batteryPercent: Int,
  val isCharging: Boolean,
  val isReduceAnimations: Boolean = false,
  val userPreference: GlassPreference = GlassPreference.AUTO,
)

/**
 * Detector determinista del skin visual: se ejecuta solo al iniciar o reanudar (`onResume`),
 * nunca en segundo plano ni con temporizadores. Siempre explica el motivo en español claro.
 */
object GlassCapabilityDetector {

  const val MIN_SDK_FOR_REAL_BLUR = Build.VERSION_CODES.S // API 31 (Android 12)
  const val LOW_BATTERY_THRESHOLD = 15

  /** Evalúa la regla pura de nivel visual (100 % determinista y verificable sin Android). */
  fun decide(input: GlassHardwareSnapshot): GlassDecision {
    val supportsRealBlur = input.sdkInt >= MIN_SDK_FOR_REAL_BLUR

    // 1. Preferencia manual del usuario (nunca se fuerza desenfoque GPU en API < 31).
    when (input.userPreference) {
      GlassPreference.FLAT ->
        return GlassDecision(GlassTier.FLAT, "Alto contraste sólido elegido manualmente.")
      GlassPreference.LITE ->
        return GlassDecision(GlassTier.LITE, "Modo translúcido ligero elegido manualmente.")
      GlassPreference.REAL ->
        return if (supportsRealBlur) {
          GlassDecision(GlassTier.REAL, "Transparencia dinámica activa por elección manual.")
        } else {
          GlassDecision(
            GlassTier.LITE,
            "Tu versión de Android no soporta desenfoque dinámico; usando modo translúcido ligero.",
          )
        }
      GlassPreference.AUTO -> Unit
    }

    // 2. Selección automática transparente según hardware y estado energético actual.
    return when {
      input.isPowerSaveMode ->
        GlassDecision(GlassTier.FLAT, "Ahorro de batería activo: se usa modo plano.")
      input.isReduceAnimations ->
        GlassDecision(GlassTier.FLAT, "Animaciones desactivadas en el sistema: se usa modo plano.")
      input.isLowRamDevice || input.isLowRamProfile ->
        GlassDecision(GlassTier.LITE, "Memoria RAM ajustada: se usa modo ligero para mantener fluidez.")
      input.batteryPercent in 0 until LOW_BATTERY_THRESHOLD && !input.isCharging ->
        GlassDecision(GlassTier.LITE, "Batería baja (${input.batteryPercent}%): se usa modo ligero.")
      !supportsRealBlur ->
        GlassDecision(GlassTier.LITE, "Android 8–11 detectado: se usa modo ligero compatible.")
      else ->
        GlassDecision(GlassTier.REAL, "Equipo compatible: transparencia dinámica activa.")
    }
  }

  /** Recolecta la instantánea real del dispositivo en un solo paso (cero polling ni procesos extra). */
  fun captureSnapshot(
    context: Context,
    perfProfile: DevicePerformanceProfile,
    userPreference: GlassPreference,
  ): GlassHardwareSnapshot {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryIntent = runCatching {
      context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 100
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging =
      status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL

    val reduceAnim = runCatching {
      Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
      ) == 0f
    }.getOrDefault(false)

    return GlassHardwareSnapshot(
      sdkInt = Build.VERSION.SDK_INT,
      isLowRamDevice = am?.isLowRamDevice == true,
      isLowRamProfile = perfProfile.isLowRamTier,
      isPowerSaveMode = pm?.isPowerSaveMode == true,
      batteryPercent = pct,
      isCharging = charging,
      isReduceAnimations = reduceAnim,
      userPreference = userPreference,
    )
  }
}
