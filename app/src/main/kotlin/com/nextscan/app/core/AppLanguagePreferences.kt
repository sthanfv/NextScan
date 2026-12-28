package com.nextscan.app.core

import android.content.Context
import com.nextscan.app.domain.model.AppLanguageOption
import java.util.Locale

/**
 * Almacén local de preferencia de idioma de la interfaz (`system`, `es`, `en`) en SharedPreferences.
 */
object AppLanguagePreferences {
  private const val PREFS_NAME = "nextscan_language_prefs"
  private const val KEY_APP_LANGUAGE = "app_language_option"

  /** Recupera la preferencia guardada de idioma o `SYSTEM` por defecto. */
  fun getLanguage(context: Context): AppLanguageOption {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_APP_LANGUAGE, null)
    return AppLanguageOption.fromCode(raw)
  }

  /** Persiste la selección del usuario de manera síncrona y liviana. */
  fun setLanguage(context: Context, option: AppLanguageOption) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_APP_LANGUAGE, option.code).apply()
  }

  /** Determina si la interfaz debe renderizarse en inglés según la opción o el idioma del sistema. */
  fun resolveIsEnglish(option: AppLanguageOption): Boolean =
    when (option) {
      AppLanguageOption.SPANISH -> false
      AppLanguageOption.ENGLISH -> true
      AppLanguageOption.SYSTEM -> Locale.getDefault().language.lowercase(Locale.ROOT).startsWith("en")
    }
}
