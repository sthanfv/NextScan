package com.nextscan.app.core

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Gestor de bloqueo biométrico local (huella, rostro o PIN/patrón del sistema), inspirado en el
 * flujo nativo de NextTools: en Android 11+ usa `android.hardware.biometrics.BiometricPrompt`
 * directo del framework (sin dependencia AppCompat) aceptando huella, rostro y PIN/patrón.
 */
object BiometricLockHelper {

  private const val PREFS_NAME = "nextscan_security"
  private const val KEY_LOCK_ENABLED = "lock_enabled"
  @Volatile
  private var activeCancellationSignal: CancellationSignal? = null

  /** Cancela cualquier diálogo biométrico en curso al pasar a segundo plano o destruir la actividad. */
  fun cancelActivePrompt() {
    val signal = activeCancellationSignal
    activeCancellationSignal = null
    runCatching { signal?.cancel() }
  }

  /** Devuelve la máscara de autenticadores compatible (incluye huella fuerte, rostro y PIN/patrón). */
  internal fun allowedAuthenticators(sdkInt: Int = Build.VERSION.SDK_INT): Int =
    if (sdkInt >= Build.VERSION_CODES.R) {
      BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL
    } else {
      BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }

  /** Protege la ventana ante capturas y miniaturas de aplicaciones recientes cuando el candado está activo. */
  fun applyWindowSecurityFlag(activity: FragmentActivity, enabled: Boolean) {
    if (enabled) {
      activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
      activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
  }

  /** Indica si el usuario activó el candado biométrico para proteger su biblioteca local. */
  fun isLockEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getBoolean(KEY_LOCK_ENABLED, false)

  /** Activa o desactiva el bloqueo biométrico en preferencias privadas locales. */
  fun setLockEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_LOCK_ENABLED, enabled)
      .apply()
  }

  /** Verifica si el dispositivo tiene huella, rostro o bloqueo de pantalla (PIN/patrón) configurado. */
  fun canAuthenticate(context: Context): Boolean {
    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    if (runCatching { km?.isDeviceSecure == true }.getOrDefault(false)) return true
    val manager = BiometricManager.from(context)
    return manager.canAuthenticate(allowedAuthenticators()) == BiometricManager.BIOMETRIC_SUCCESS
  }

  /**
   * Permite desactivar el candado sin verificación biométrica **únicamente** si el usuario eliminó
   * por completo el bloqueo de pantalla del teléfono (fail-closed ante bloqueos temporales del sensor).
   */
  fun canDisableLockWithoutPrompt(context: Context): Boolean {
    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
    val deviceSecure = runCatching { km.isDeviceSecure }.getOrNull() ?: return false
    val bioStatus = runCatching { BiometricManager.from(context).canAuthenticate(allowedAuthenticators()) }.getOrNull()
    return evaluateDisableWithoutPromptPolicy(deviceSecure = deviceSecure, biometricStatus = bioStatus)
  }

  /** Política pura fail-closed verificable en pruebas: solo permite desactivar sin prompt sin credencial alguna. */
  internal fun evaluateDisableWithoutPromptPolicy(deviceSecure: Boolean, biometricStatus: Int?): Boolean =
    !deviceSecure &&
      (biometricStatus == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ||
        biometricStatus == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)

  /**
   * Lanza la verificación nativa del sistema Android: salta huella/rostro automáticamente y ofrece
   * el botón del sistema para usar PIN, patrón o contraseña como plan B.
   */
  fun authenticate(
    activity: FragmentActivity,
    title: String = "Desbloquear NextScan",
    subtitle: String = "Usa tu huella, rostro o PIN del dispositivo para abrir tus documentos.",
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
  ) {
    if (!canAuthenticate(activity)) {
      onError("Este dispositivo no tiene huella, rostro ni PIN configurado en Ajustes de Android.")
      return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      authenticateFrameworkApi30(activity, title, subtitle, onSuccess, onError)
      return
    }
    authenticateCompatLegacy(activity, title, subtitle, onSuccess, onError)
  }

  @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
  private fun authenticateFrameworkApi30(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
  ) {
    cancelActivePrompt()
    val cancellation = CancellationSignal()
    activeCancellationSignal = cancellation
    runCatching {
      val prompt =
        android.hardware.biometrics.BiometricPrompt.Builder(activity)
          .setTitle(title)
          .setSubtitle(subtitle)
          .setAllowedAuthenticators(
            android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
              android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
              android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL,
          )
          .build()
      prompt.authenticate(
        cancellation,
        ContextCompat.getMainExecutor(activity),
        object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) {
            if (activeCancellationSignal === cancellation) activeCancellationSignal = null
            onSuccess()
          }

          override fun onAuthenticationFailed() {
            // Reintento silencioso gestionado por el diálogo del sistema; no desbloquea ni libera promptInFlight.
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
            if (activeCancellationSignal === cancellation) activeCancellationSignal = null
            val isCancel =
              errorCode == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                errorCode == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_CANCELED
            val msg =
              if (isCancel) {
                "Verificación cancelada. Pulsa el botón de abajo para intentar de nuevo con huella, rostro o PIN."
              } else {
                errString?.toString()?.takeIf { it.isNotBlank() } ?: "No se pudo verificar tu identidad."
              }
            onError(msg)
          }
        },
      )
    }.onFailure { err ->
      if (activeCancellationSignal === cancellation) activeCancellationSignal = null
      onError(err.message ?: "No se pudo iniciar la verificación del sistema.")
    }
  }

  private fun authenticateCompatLegacy(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
  ) {
    val executor = ContextCompat.getMainExecutor(activity)
    val callback =
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
          val isCancel =
            errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
              errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
          val msg =
            if (isCancel) {
              "Verificación cancelada. Pulsa el botón para usar huella, rostro o PIN."
            } else {
              errString.toString().ifBlank { "No se pudo verificar tu identidad." }
            }
          onError(msg)
        }
      }
    runCatching {
      val prompt = BiometricPrompt(activity, executor, callback)
      val promptInfo =
        BiometricPrompt.PromptInfo.Builder()
          .setTitle(title)
          .setSubtitle(subtitle)
          .setAllowedAuthenticators(allowedAuthenticators())
          .build()
      prompt.authenticate(promptInfo)
    }.onFailure { err ->
      onError(err.message ?: "No se pudo iniciar la verificación biométrica.")
    }
  }
}
