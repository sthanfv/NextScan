package com.nextscan.app.core

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable

/** Modo de polaridad cromática elegido por el usuario para Material 3. */
enum class ThemeModePreference(
  val storageKey: String,
  val labelEs: String,
  val labelEn: String,
) {
  SYSTEM("system", "Sistema", "System"),
  LIGHT("light", "Claro", "Light"),
  DARK("dark", "Oscuro", "Dark");

  /** Resuelve si debe mostrarse tema oscuro dada la configuración actual del sistema Android. */
  fun resolveDarkTheme(systemInDarkTheme: Boolean): Boolean =
    when (this) {
      SYSTEM -> systemInDarkTheme
      LIGHT -> false
      DARK -> true
    }

  companion object {
    /** Recupera la preferencia desde almacenamiento devolviendo [SYSTEM] ante valores desconocidos. */
    fun fromStorageKey(raw: String?): ThemeModePreference =
      entries.firstOrNull { it.storageKey == raw } ?: SYSTEM

    /** Alterna de forma inmediata entre oscuro y claro a partir del estado visual efectivo actual. */
    fun toggledFrom(currentlyDark: Boolean): ThemeModePreference =
      if (currentlyDark) LIGHT else DARK
  }
}

/** Estado inmutable del controlador de tema dinámico expuesto por `CompositionLocal`. */
@Immutable
data class NextScanThemeController(
  val themeMode: ThemeModePreference = ThemeModePreference.SYSTEM,
  val dynamicColorEnabled: Boolean = false,
  val isDarkTheme: Boolean = false,
  val supportsDynamicColor: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
  val onToggleDarkTheme: () -> Unit = {},
  val onSelectThemeMode: (ThemeModePreference) -> Unit = {},
  val onToggleDynamicColor: (Boolean) -> Unit = {},
)

/**
 * Persistencia local de la preferencia de tema claro/oscuro/sistema y color dinámico Material You
 * (Android 12+), almacenada estrictamente en `SharedPreferences` privadas del dispositivo.
 */
object ThemePreferences {
  private const val PREFS_NAME = "nextscan_appearance"
  private const val KEY_THEME_MODE = "theme_mode"
  private const val KEY_DYNAMIC_COLOR = "dynamic_color_enabled"

  /** Devuelve el modo de tema guardado o [ThemeModePreference.SYSTEM] por defecto. */
  fun getThemeMode(context: Context): ThemeModePreference {
    val raw =
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_THEME_MODE, ThemeModePreference.SYSTEM.storageKey)
    return ThemeModePreference.fromStorageKey(raw)
  }

  /** Persiste el modo de tema elegido (`SYSTEM`, `LIGHT` o `DARK`). */
  fun setThemeMode(context: Context, mode: ThemeModePreference) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_THEME_MODE, mode.storageKey)
      .apply()
  }

  /** Devuelve si el color dinámico Material 3 (Android 12+) está habilitado (`true` por defecto). */
  fun isDynamicColorEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getBoolean(KEY_DYNAMIC_COLOR, true)

  /** Guarda la preferencia de color dinámico Material 3. */
  fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_DYNAMIC_COLOR, enabled)
      .apply()
  }
}
