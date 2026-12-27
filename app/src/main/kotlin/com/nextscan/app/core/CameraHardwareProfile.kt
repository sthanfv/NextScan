package com.nextscan.app.core

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import androidx.camera.core.ImageCapture

/**
 * Perfil adaptativo de hardware de cámara obtenido vía `CameraCharacteristics` (API oficial de
 * Android, 100 % local y sin permisos adicionales) para optimizar nitidez y estabilización según
 * los sensores reales del dispositivo (p. ej. sensores de alta resolución con PDAF y OIS/EIS).
 */
data class CameraHardwareProfile(
  val maxMegapixels: Float,
  val supportsContinuousAutoFocus: Boolean,
  val supportsStabilization: Boolean,
  val captureMode: Int,
) {
  val isHighResSensor: Boolean
    get() = maxMegapixels >= 11.5f

  /** En Modo Lote prioriza baja latencia para ráfagas fluidas; en página única prioriza máxima calidad. */
  fun captureModeFor(batchModeEnabled: Boolean): Int =
    if (batchModeEnabled) ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY else captureMode

  companion object {
    /** Inspecciona de forma segura el sensor trasero principal y selecciona el perfil óptimo. */
    fun inspectBackCamera(context: Context): CameraHardwareProfile =
      runCatching {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
          ?: return@runCatching fallbackProfile()
        val backId =
          manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
              CameraCharacteristics.LENS_FACING_BACK
          } ?: return@runCatching fallbackProfile()

        val chars = manager.getCameraCharacteristics(backId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxMp =
          map?.getOutputSizes(ImageFormat.JPEG)
            ?.maxOfOrNull { (it.width.toLong() * it.height.toLong()) / 1_000_000f }
            ?: 8f
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
        val hasContinuousAf = afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
        val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: IntArray(0)
        val hasStab =
          oisModes.any { it != CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF } ||
            eisModes.any { it != CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF }

        val captureMode =
          if (maxMp >= 11.5f && hasContinuousAf) {
            ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
          } else {
            ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
          }
        CameraHardwareProfile(
          maxMegapixels = maxMp,
          supportsContinuousAutoFocus = hasContinuousAf,
          supportsStabilization = hasStab,
          captureMode = captureMode,
        )
      }.getOrElse { fallbackProfile() }

    private fun fallbackProfile() =
      CameraHardwareProfile(
        maxMegapixels = 8f,
        supportsContinuousAutoFocus = true,
        supportsStabilization = false,
        captureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY,
      )
  }
}
