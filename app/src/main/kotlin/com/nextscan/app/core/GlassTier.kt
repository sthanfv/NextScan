package com.nextscan.app.core

/** Nivel efectivo de renderizado del skin visual Mica / Cristal en el dispositivo actual. */
enum class GlassTier(val shortLabel: String) {
  /** Desenfoque GPU real (Android 12+, RAM suficiente y sin ahorro de batería). */
  REAL("Cristal"),

  /** Degradado translúcido estilo Mica sin shader de desenfoque (costo casi cero). */
  LITE("Ligero"),

  /** Superficies sólidas Material 3 sin transparencias (ahorro máximo). */
  FLAT("Plano"),
}

/** Preferencia elegida por el usuario en el selector «Apariencia / Efectos visuales». */
enum class GlassPreference(
  val storageKey: String,
  val label: String,
  val description: String,
) {
  AUTO(
    storageKey = "auto",
    label = "Automático (recomendado)",
    description = "Adapta el efecto según tu Android, memoria RAM y batería.",
  ),
  REAL(
    storageKey = "real",
    label = "Cristal (Mica GPU)",
    description = "Desenfoque real en barras y tarjetas. En Android 8–11 usa modo ligero.",
  ),
  LITE(
    storageKey = "lite",
    label = "Ligero (sin desenfoque)",
    description = "Mismo estilo translúcido con degradado suave y mínimo consumo.",
  ),
  FLAT(
    storageKey = "flat",
    label = "Plano clásico",
    description = "Colores sólidos de alto contraste y máximo ahorro de batería.",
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
