package com.nextscan.app.core

/** Nivel efectivo de acabado visual adaptativo en las barras y superficies de la aplicación. */
enum class GlassTier(val shortLabel: String) {
  /** Desenfoque GPU dinámico en barras flotantes sobre documentos (Android 12+, RAM suficiente). */
  REAL("Dinámico"),

  /** Superficie translúcida suave sin costo de shader de desenfoque. */
  LITE("Translúcido"),

  /** Superficies opacas Material 3 de alto contraste y máximo ahorro energético. */
  FLAT("Sólido"),
}

/** Preferencia elegida por el usuario en «Ajustes → Apariencia de la interfaz». */
enum class GlassPreference(
  val storageKey: String,
  val label: String,
  val description: String,
) {
  AUTO(
    storageKey = "auto",
    label = "Automático (recomendado)",
    description = "Ajusta automáticamente el acabado según tu Android, memoria RAM y batería.",
  ),
  REAL(
    storageKey = "real",
    label = "Transparencia dinámica",
    description = "Desenfoque suave en barras flotantes sobre tus documentos (Android 12+).",
  ),
  LITE(
    storageKey = "lite",
    label = "Translúcido ligero",
    description = "Acabado suave y limpio con consumo mínimo de energía.",
  ),
  FLAT(
    storageKey = "flat",
    label = "Alto contraste sólido",
    description = "Superficies opacas clásicas y máximo ahorro de batería.",
  );

  companion object {
    /** Recupera la preferencia guardada o retorna [AUTO] ante valores nulos o desconocidos. */
    fun fromStorageKey(raw: String?): GlassPreference =
      entries.firstOrNull { it.storageKey == raw } ?: AUTO
  }
}

/** Resultado transparente de la decisión: qué nivel visual se aplica y por qué motivo. */
data class GlassDecision(
  val effectiveTier: GlassTier,
  val reasonEs: String,
)
