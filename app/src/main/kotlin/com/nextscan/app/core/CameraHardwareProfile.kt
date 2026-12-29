package com.nextscan.app.core

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.ImageCapture

/** Clasificación real del sensor fotográfico del equipo para adaptar captura y postprocesado. */
enum class CameraOpticsTier(val labelEs: String) {
  PRO_SENSOR("Sensor Pro"),
  STANDARD_SENSOR("Sensor Estándar"),
  LEGACY_LOW_LIGHT("Sensor Básico"),
}

/**
 * Perfil adaptativo de hardware de cámara obtenido vía `CameraCharacteristics` (API oficial de
 * Android, 100 % local y sin permisos adicionales) para optimizar nitidez, estabilización,
 * rango ISO, apertura y parámetros `Camera2Interop` según el sensor real del dispositivo.
 */
data class CameraHardwareProfile(
  val maxMegapixels: Float,
  val supportsContinuousAutoFocus: Boolean,
  val supportsStabilization: Boolean,
  val captureMode: Int,
  val minIso: Int = 100,
  val maxIso: Int = 1600,
  val minAperture: Float = 2.2f,
  val hasFlashUnit: Boolean = true,
  val hardwareLevel: Int = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED,
) {
  val isHighResSensor: Boolean
    get() = maxMegapixels >= 11.5f

  val opticsTier: CameraOpticsTier
    get() =
      when {
        isHighResSensor && supportsContinuousAutoFocus && (supportsStabilization || maxIso >= 3200) ->
          CameraOpticsTier.PRO_SENSOR
        hardwareLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY || maxMegapixels < 7.5f ->
          CameraOpticsTier.LEGACY_LOW_LIGHT
        else -> CameraOpticsTier.STANDARD_SENSOR
      }

  /** En Modo Lote prioriza baja latencia para ráfagas fluidas; en página única prioriza máxima calidad. */
  fun captureModeFor(batchModeEnabled: Boolean): Int =
    if (batchModeEnabled) ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY else captureMode

  /**
   * Ajusta parámetros de bajo nivel de Camera2 sobre `ImageCapture.Builder` para fotografía de
   * documentos: prioriza bordes de texto nítidos y reducción de ruido de alta calidad en sensores compatibles.
   */
  @OptIn(ExperimentalCamera2Interop::class)
  @Suppress("DEPRECATION")
  fun applyDocumentCaptureTuning(builder: ImageCapture.Builder) {
    runCatching {
      val ext = Camera2Interop.Extender(builder)
      if (hardwareLevel != CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY) {
        ext.setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_HIGH_QUALITY)
        ext.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)
      }
      if (supportsContinuousAutoFocus) {
        ext.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
      }
    }
  }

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
        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: true
        val hwLevel =
          chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
            ?: CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED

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
          minIso = isoRange?.lower ?: 100,
          maxIso = isoRange?.upper ?: 1600,
          minAperture = apertures?.minOrNull() ?: 2.2f,
          hasFlashUnit = hasFlash,
          hardwareLevel = hwLevel,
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
