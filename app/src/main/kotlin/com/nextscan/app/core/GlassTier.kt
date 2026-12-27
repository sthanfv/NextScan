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

/** Perfil transparente de impacto estimado en CPU y GPU de cada modo visual (solo con la app abierta). */
data class VisualModeImpactProfile(
  val cpuLabelEs: String,
  val gpuLabelEs: String,
  val guidanceEs: String,
  val elevatedGpuLoad: Boolean = false,
)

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

  /** Calcula el consumo promedio estimado de CPU/GPU y la guía específica para el equipo actual. */
  fun estimateImpactForDevice(
    activeDecision: GlassDecision,
    supportsRealBlur: Boolean = true,
  ): VisualModeImpactProfile =
    when (this) {
      AUTO ->
        VisualModeImpactProfile(
          cpuLabelEs = "CPU: Bajo",
          gpuLabelEs = "GPU: Adaptativo",
          guidanceEs = "En este teléfono aplica «${activeDecision.effectiveTier.shortLabel}» equilibrando nitidez y batería.",
        )
      REAL ->
        VisualModeImpactProfile(
          cpuLabelEs = "CPU: Bajo",
          gpuLabelEs = "GPU: Medio-Alto",
          guidanceEs =
            if (supportsRealBlur) {
              "Usa shader de desenfoque en vivo al desplazarte; ideal para equipos de gama media o alta."
            } else {
              "Tu versión de Android no admite desenfoque dinámico; se mantendrá en Translúcido ligero."
            },
          elevatedGpuLoad = true,
        )
      LITE ->
        VisualModeImpactProfile(
          cpuLabelEs = "CPU: Muy bajo",
          gpuLabelEs = "GPU: Bajo",
          guidanceEs = "Sin cálculo de desenfoque en tiempo real; fluido incluso en teléfonos con RAM ajustada.",
        )
      FLAT ->
        VisualModeImpactProfile(
          cpuLabelEs = "CPU: Mínimo",
          gpuLabelEs = "GPU: Mínimo",
          guidanceEs = "Superficies sólidas de alto contraste; máximo rendimiento y menor uso de batería.",
        )
    }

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
