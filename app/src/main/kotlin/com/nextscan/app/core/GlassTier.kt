package com.nextscan.app.core

/** Nivel efectivo de acabado visual adaptativo en las barras y superficies de la aplicación. */
enum class GlassTier(val shortLabel: String, val shortLabelEn: String) {
  /** Desenfoque GPU dinámico en barras flotantes sobre documentos (Android 12+, RAM suficiente). */
  REAL("Dinámico", "Dynamic"),

  /** Superficie translúcida suave sin costo de shader de desenfoque. */
  LITE("Translúcido", "Translucent"),

  /** Superficies opacas Material 3 de alto contraste y máximo ahorro energético. */
  FLAT("Sólido", "Solid"),
}

/** Perfil transparente de impacto estimado en CPU y GPU de cada modo visual (solo con la app abierta). */
data class VisualModeImpactProfile(
  val cpuLabelEs: String,
  val gpuLabelEs: String,
  val guidanceEs: String,
  val elevatedGpuLoad: Boolean = false,
  val cpuLabelEn: String = cpuLabelEs,
  val gpuLabelEn: String = gpuLabelEs,
  val guidanceEn: String = guidanceEs,
)

/** Preferencia elegida por el usuario en «Ajustes → Apariencia de la interfaz». */
enum class GlassPreference(
  val storageKey: String,
  val label: String,
  val description: String,
  val labelEn: String,
  val descriptionEn: String,
) {
  AUTO(
    storageKey = "auto",
    label = "Automático (recomendado)",
    description = "Ajusta automáticamente el acabado según tu Android, memoria RAM y batería.",
    labelEn = "Automatic (recommended)",
    descriptionEn = "Automatically adapts visual finish based on Android version, RAM, and battery.",
  ),
  REAL(
    storageKey = "real",
    label = "Transparencia dinámica",
    description = "Desenfoque suave en barras flotantes sobre tus documentos (Android 12+).",
    labelEn = "Dynamic transparency",
    descriptionEn = "Soft blur on floating bars over your documents (Android 12+).",
  ),
  LITE(
    storageKey = "lite",
    label = "Translúcido ligero",
    description = "Acabado suave y limpio con consumo mínimo de energía.",
    labelEn = "Light translucent",
    descriptionEn = "Clean, soft finish with minimal power usage.",
  ),
  FLAT(
    storageKey = "flat",
    label = "Alto contraste sólido",
    description = "Superficies opacas clásicas y máximo ahorro de batería.",
    labelEn = "Solid high contrast",
    descriptionEn = "Classic opaque surfaces and maximum battery savings.",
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
          cpuLabelEn = "CPU: Low",
          gpuLabelEn = "GPU: Adaptive",
          guidanceEn = "Applies \"${activeDecision.effectiveTier.shortLabelEn}\" on this device, balancing clarity and battery.",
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
          cpuLabelEn = "CPU: Low",
          gpuLabelEn = "GPU: Med-High",
          guidanceEn =
            if (supportsRealBlur) "Uses live blur shader while scrolling; ideal for mid-range or flagship devices."
            else "Your Android version does not support live blur; it will use Light translucent.",
        )
      LITE ->
        VisualModeImpactProfile(
          cpuLabelEs = "CPU: Muy bajo",
          gpuLabelEs = "GPU: Bajo",
          guidanceEs = "Sin cálculo de desenfoque en tiempo real; fluido incluso en teléfonos con RAM ajustada.",
          cpuLabelEn = "CPU: Very low",
          gpuLabelEn = "GPU: Low",
          guidanceEn = "No real-time blur calculation; smooth even on low-RAM phones.",
        )
      FLAT ->
        VisualModeImpactProfile(
          cpuLabelEs = "CPU: Mínimo",
          gpuLabelEs = "GPU: Mínimo",
          guidanceEs = "Superficies sólidas de alto contraste; máximo rendimiento y menor uso de batería.",
          cpuLabelEn = "CPU: Minimal",
          gpuLabelEn = "GPU: Minimal",
          guidanceEn = "High-contrast solid surfaces; peak responsiveness and lowest battery drain.",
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
