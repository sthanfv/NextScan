package com.nextscan.app.core

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Gestor de bloqueo biométrico opcional (huella, rostro o PIN/patrón del sistema) 100 % local.
 * En Android 11+ exige `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`; en Android 8–10 usa
 * `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` por restricción de AndroidX Biometric.
 */
object BiometricLockHelper {

  private const val PREFS_NAME = "nextscan_security"
  private const val KEY_LOCK_ENABLED = "lock_enabled"

  /** Devuelve la máscara de autenticadores compatible y más robusta para la versión de Android. */
  internal fun allowedAuthenticators(sdkInt: Int = Build.VERSION.SDK_INT): Int =
    if (sdkInt >= Build.VERSION_CODES.R) {
      BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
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

  /** Verifica si el dispositivo cuenta con biometría o PIN/patrón configurado. */
  fun canAuthenticate(context: Context): Boolean {
    val manager = BiometricManager.from(context)
    return manager.canAuthenticate(allowedAuthenticators()) == BiometricManager.BIOMETRIC_SUCCESS
  }

  /** Solicita autenticación nativa del sistema Android mediante `BiometricPrompt`. */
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
    val executor = ContextCompat.getMainExecutor(activity)
    val callback =
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
          onSuccess()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
          val msg =
            when (errorCode) {
              BiometricPrompt.ERROR_USER_CANCELED,
              BiometricPrompt.ERROR_NEGATIVE_BUTTON,
              -> "Desbloqueo cancelado por el usuario."
              else -> errString.toString().ifBlank { "No se pudo verificar tu identidad." }
            }
          onError(msg)
        }
      }

    val prompt = BiometricPrompt(activity, executor, callback)
    val promptInfo =
      BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(allowedAuthenticators())
        .build()

    runCatching {
      prompt.authenticate(promptInfo)
    }.onFailure { err ->
      onError(err.message ?: "No se pudo iniciar la verificación biométrica.")
    }
  }
}
