package com.nextscan.app.core

import android.content.Context

/** Persistencia local del skin visual elegido por el usuario (sin red ni servicios en segundo plano). */
object VisualEffectsPreferences {
  private const val PREFS_NAME = "nextscan_appearance"
  private const val KEY_GLASS_PREF = "glass_preference"

  /** Obtiene la preferencia persistida o [GlassPreference.AUTO] si aún no se configuró. */
  fun getPreference(context: Context): GlassPreference {
    val raw =
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_GLASS_PREF, GlassPreference.AUTO.storageKey)
    return GlassPreference.fromStorageKey(raw)
  }

  /** Guarda la preferencia del skin visual de forma local y privada. */
  fun setPreference(context: Context, preference: GlassPreference) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_GLASS_PREF, preference.storageKey)
      .apply()
  }
}
