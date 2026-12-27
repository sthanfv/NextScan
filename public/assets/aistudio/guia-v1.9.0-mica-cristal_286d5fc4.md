# Guía Completa Paso a Paso — «Skin Mica / Cristal» para NextScan `v1.9.0`

> **Modalidad:** esta guía trae el **código exacto verificado** para que tú lo agregues en `C:\workspace\NextScan`, y cuando termines me avisas para auditar, corregir cualquier detalle, validar y publicar el Release `v1.9.0` (`versionCode = 14`).
> **Maqueta de referencia:** [nextscan-maqueta-mica-cristal.html](file:///C:/Users/Sthan/.gemini/antigravity/brain/c8d2b4e1-a396-4287-b8de-5692e23337ea/nextscan-maqueta-mica-cristal.html)
> **Versión verificada de Haze:** **`dev.chrisbanes.haze:haze:1.7.3`** + **`haze-materials:1.7.3`** (Apache-2.0, compatible con F-Droid).

> [!IMPORTANT]
> **Por qué `1.7.3` y NO `2.3.0`:** revisé los POM oficiales en Maven Central:
> - `haze:2.3.0` exige **`kotlin-stdlib: 2.4.21`** (rompería la compatibilidad con tu stack `Kotlin 2.3.20`).
> - `haze:1.7.3` exige exactamente **`kotlin-stdlib: 2.3.20`** (coincidencia exacta 1:1 con tu proyecto) e incluye **`FluentMaterials`** (Mica y Acrílico basados en el Figma oficial de Microsoft WinUI 3).

---

## Arquitectura del Skin Adaptativo

```text
app/src/main/kotlin/com/nextscan/app/
├── core/
│   ├── GlassTier.kt                     # [NUEVO] Niveles reales (REAL, LITE, FLAT) + preferencia (AUTO, REAL, LITE, FLAT)
│   ├── GlassCapabilityDetector.kt       # [NUEVO] Motor puro de decisión según hardware/batería/preferencia
│   └── VisualEffectsPreferences.kt      # [NUEVO] Persistencia local SharedPreferences del «Skin»
├── ui/
│   ├── theme/
│   │   ├── NextScanGlassTokens.kt       # [NUEVO] Tokens de color/alfa/borde/desenfoque (claro y oscuro)
│   │   ├── NextScanGlass.kt             # [NUEVO] Modifier.nextScanGlass(...) + CompositionLocal único
│   │   └── NextScanTheme.kt             # [EDITAR] Provee LocalGlassTier y fondo Mica opcional
│   └── components/
│       └── VisualEffectsDialog.kt       # [NUEVO] Selector «Apariencia / Skin» para el usuario
```

### Regla de oro (Zonas)
- **Sí llevan cristal:** cabecera y buscador de Documentos, tarjetas de documentos, cápsulas flotantes del **Visor HD**, cabecera y barra flotante del **Editor PDF**.
- **Cristal ligero (sin desenfoque costoso):** `ModalBottomSheet` (vive en otra ventana del sistema) y barra superior del **Escáner** (la vista previa de cámara `SurfaceView` no se captura en `hazeSource`).
- **Nunca llevan cristal (siempre 100 % planos y nítidos):** hojas del PDF, miniaturas, recorte de 4 esquinas, área de firma y lupa.

### Línea base actual de `v1.8.0` (tu Redmi Note 10 Pro `583dcc77`)
Para comparar de forma justa después de implementar:
- **Arranque en frío:** `339 ms`
- **Memoria `TOTAL PSS`:** `32.4 MB` (`Native Heap` `6.8 MB`, `Dalvik Heap` `4.1 MB`)
- **Crashes:** `0`

---

## Paso 1 — Actualizar versión y dependencias

### 1.1 `version.properties`
```properties
VERSION_MAJOR=1
VERSION_MINOR=9
VERSION_PATCH=0
VERSION_CODE=14
```

### 1.2 `rust/nextscan-core/Cargo.toml`
Cambia solo la línea de versión:
```toml
version = "1.9.0"
```

### 1.3 `gradle/libs.versions.toml`
Agrega en `[versions]`:
```toml
haze = "1.7.3"
```
Agrega en `[libraries]`:
```toml
haze = { group = "dev.chrisbanes.haze", name = "haze", version.ref = "haze" }
haze-materials = { group = "dev.chrisbanes.haze", name = "haze-materials", version.ref = "haze" }
```

### 1.4 `app/build.gradle.kts`
Dentro de `dependencies { ... }`:
```kotlin
implementation(libs.haze)
implementation(libs.haze.materials)
```

### 1.5 `NOTICE.md`
Añade bajo `## Dependencias Android / Kotlin`:
```markdown
- **Haze & Haze Materials (`dev.chrisbanes.haze:haze`, `haze-materials`)** — Apache License 2.0 (desenfoque GPU y materiales Fluent/Mica en Android 12+ con respaldo translúcido).
```

> **Checkpoint:** ejecuta `.\gradlew.bat :app:compileDebugKotlin --console=plain` para confirmar que Maven Central descarga `haze:1.7.3` sin conflictos de Kotlin.

---

## Paso 2 — Crear los 3 archivos de `core/` (cero dependencias de UI)

### 2.1 `app/src/main/kotlin/com/nextscan/app/core/GlassTier.kt`
```kotlin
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

/** Preferencia elegida por el usuario en el selector «Apariencia / Skin». */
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
    fun fromStorageKey(raw: String?): GlassPreference =
      entries.firstOrNull { it.storageKey == raw } ?: AUTO
  }
}

/** Resultado transparente de la decisión: qué nivel se aplica y por qué motivo. */
data class GlassDecision(
  val effectiveTier: GlassTier,
  val reasonEs: String,
)
```

### 2.2 `app/src/main/kotlin/com/nextscan/app/core/GlassCapabilityDetector.kt`
```kotlin
package com.nextscan.app.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** Instantánea inmutable de capacidades del equipo (permite probar todas las reglas en JVM). */
data class GlassHardwareSnapshot(
  val sdkInt: Int,
  val isLowRamDevice: Boolean,
  val isLowRamProfile: Boolean,
  val isPowerSaveMode: Boolean,
  val batteryPercent: Int,
  val isCharging: Boolean,
  val isReduceAnimations: Boolean = false,
  val userPreference: GlassPreference = GlassPreference.AUTO,
)

/**
 * Detector determinista del skin visual: se ejecuta solo al iniciar o reanudar (`onResume`),
 * nunca en segundo plano ni con temporizadores. Siempre explica el motivo en español claro.
 */
object GlassCapabilityDetector {

  const val MIN_SDK_FOR_REAL_BLUR = Build.VERSION_CODES.S // API 31 (Android 12)
  const val LOW_BATTERY_THRESHOLD = 15

  /** Regla pura (100 % testeable sin Android). */
  fun decide(input: GlassHardwareSnapshot): GlassDecision {
    val supportsRealBlur = input.sdkInt >= MIN_SDK_FOR_REAL_BLUR

    // 1. Preferencia manual del usuario (nunca se fuerza blur GPU en API < 31).
    when (input.userPreference) {
      GlassPreference.FLAT ->
        return GlassDecision(GlassTier.FLAT, "Modo plano elegido manualmente.")
      GlassPreference.LITE ->
        return GlassDecision(GlassTier.LITE, "Modo ligero elegido manualmente.")
      GlassPreference.REAL ->
        return if (supportsRealBlur) {
          GlassDecision(GlassTier.REAL, "Cristal activo por elección manual.")
        } else {
          GlassDecision(GlassTier.LITE, "Tu versión de Android no soporta desenfoque GPU; usando modo ligero.")
        }
      GlassPreference.AUTO -> Unit
    }

    // 2. Selección automática transparente según hardware y estado actual.
    return when {
      input.isPowerSaveMode ->
        GlassDecision(GlassTier.FLAT, "Ahorro de batería activo: se usa modo plano.")
      input.isReduceAnimations ->
        GlassDecision(GlassTier.FLAT, "Animaciones desactivadas en el sistema: se usa modo plano.")
      input.isLowRamDevice || input.isLowRamProfile ->
        GlassDecision(GlassTier.LITE, "Memoria RAM ajustada: se usa modo ligero para mantener fluidez.")
      input.batteryPercent in 0 until LOW_BATTERY_THRESHOLD && !input.isCharging ->
        GlassDecision(GlassTier.LITE, "Batería baja (${input.batteryPercent}%): se usa modo ligero.")
      !supportsRealBlur ->
        GlassDecision(GlassTier.LITE, "Android 8–11 detectado: se usa modo ligero compatible.")
      else ->
        GlassDecision(GlassTier.REAL, "Equipo compatible: desenfoque Mica/Cristal real activo.")
    }
  }

  /** Recolecta la instantánea real del teléfono en un instante (cero polling ni procesos extra). */
  fun captureSnapshot(
    context: Context,
    perfProfile: DevicePerformanceProfile,
    userPreference: GlassPreference,
  ): GlassHardwareSnapshot {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryIntent = runCatching {
      context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging =
      status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL

    val reduceAnim = runCatching {
      android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
      ) == 0f
    }.getOrDefault(false)

    return GlassHardwareSnapshot(
      sdkInt = Build.VERSION.SDK_INT,
      isLowRamDevice = am?.isLowRamDevice == true,
      isLowRamProfile = perfProfile.isLowRamTier,
      isPowerSaveMode = pm?.isPowerSaveMode == true,
      batteryPercent = pct,
      isCharging = charging,
      isReduceAnimations = reduceAnim,
      userPreference = userPreference,
    )
  }
}
```

### 2.3 `app/src/main/kotlin/com/nextscan/app/core/VisualEffectsPreferences.kt`
```kotlin
package com.nextscan.app.core

import android.content.Context

/** Persistencia local del skin visual elegido por el usuario (sin red ni servicios). */
object VisualEffectsPreferences {
  private const val PREFS_NAME = "nextscan_appearance"
  private const val KEY_GLASS_PREF = "glass_preference"

  fun getPreference(context: Context): GlassPreference {
    val raw =
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_GLASS_PREF, GlassPreference.AUTO.storageKey)
    return GlassPreference.fromStorageKey(raw)
  }

  fun setPreference(context: Context, preference: GlassPreference) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_GLASS_PREF, preference.storageKey)
      .apply()
  }
}
```

---

## Paso 3 — Tokens y modificador único de cristal (`ui/theme/`)

### 3.1 `app/src/main/kotlin/com/nextscan/app/ui/theme/NextScanGlassTokens.kt`
> [!TIP]
> Los valores de `tintAlpha` y `blurRadius` están **calibrados para cumplir contraste WCAG AA (`≥ 4.5:1`)** incluso cuando una hoja PDF completamente blanca pasa por debajo del panel en modo oscuro.

```kotlin
package com.nextscan.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassTier
import kotlin.math.max
import kotlin.math.min

/** Tokens visuales de Mica / Cristal separados para tema oscuro y claro. */
@Immutable
data class NextScanGlassTokens(
  val blurRadius: Dp,
  val baseBackground: Color,
  val tintColor: Color,
  val fallbackColor: Color,
  val liteBrush: Brush,
  val borderBrush: Brush,
  val noiseFactor: Float,
  val borderWidth: Dp = 0.9.dp,
)

object NextScanGlassPalette {

  // Fondos de superficie y tintes calibrados contra WCAG AA (>= 4.5:1) sobre texto F5F5F7 / 111114
  val DARK_TINT_REAL = Color(0xFF1A223A).copy(alpha = 0.72f)
  val DARK_FALLBACK_LITE = Color(0xFF1E2642).copy(alpha = 0.92f)
  val DARK_BASE = Color(0xFF0E1326)
  val DARK_TEXT_PRIMARY = Color(0xFFF5F5F7)

  val LIGHT_TINT_REAL = Color(0xFFF3F6FC).copy(alpha = 0.78f)
  val LIGHT_FALLBACK_LITE = Color(0xFFF1F5FB).copy(alpha = 0.94f)
  val LIGHT_BASE = Color(0xFFEAF0FA)
  val LIGHT_TEXT_PRIMARY = Color(0xFF111114)

  val BLUR_RADIUS_REAL: Dp = 22.dp
  const val NOISE_FACTOR_REAL: Float = 0.04f

  fun forTier(tier: GlassTier, isDark: Boolean): NextScanGlassTokens =
    when {
      isDark && tier == GlassTier.REAL ->
        NextScanGlassTokens(
          blurRadius = BLUR_RADIUS_REAL,
          baseBackground = DARK_BASE,
          tintColor = DARK_TINT_REAL,
          fallbackColor = DARK_FALLBACK_LITE,
          liteBrush = Brush.linearGradient(listOf(Color(0xEB222D4E), Color(0xEE181F38))),
          borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.07f))),
          noiseFactor = NOISE_FACTOR_REAL,
        )
      isDark && tier == GlassTier.LITE ->
        NextScanGlassTokens(
          blurRadius = 0.dp,
          baseBackground = DARK_BASE,
          tintColor = DARK_FALLBACK_LITE,
          fallbackColor = DARK_FALLBACK_LITE,
          liteBrush = Brush.linearGradient(listOf(Color(0xEB232D4F), Color(0xF0171D34))),
          borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f))),
          noiseFactor = 0f,
        )
      isDark ->
        NextScanGlassTokens(
          blurRadius = 0.dp,
          baseBackground = Color(0xFF16161A),
          tintColor = Color(0xFF16161A),
          fallbackColor = Color(0xFF16161A),
          liteBrush = Brush.linearGradient(listOf(Color(0xFF16161A), Color(0xFF16161A))),
          borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.06f))),
          noiseFactor = 0f,
        )
      tier == GlassTier.REAL ->
        NextScanGlassTokens(
          blurRadius = BLUR_RADIUS_REAL,
          baseBackground = LIGHT_BASE,
          tintColor = LIGHT_TINT_REAL,
          fallbackColor = LIGHT_FALLBACK_LITE,
          liteBrush = Brush.linearGradient(listOf(Color(0xF2FFFFFF), Color(0xEBECF2FC))),
          borderBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.08f))),
          noiseFactor = NOISE_FACTOR_REAL,
        )
      tier == GlassTier.LITE ->
        NextScanGlassTokens(
          blurRadius = 0.dp,
          baseBackground = LIGHT_BASE,
          tintColor = LIGHT_FALLBACK_LITE,
          fallbackColor = LIGHT_FALLBACK_LITE,
          liteBrush = Brush.linearGradient(listOf(Color(0xF5FFFFFF), Color(0xF0EEF3FC))),
          borderBrush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.09f), Color.Black.copy(alpha = 0.05f))),
          noiseFactor = 0f,
        )
      else ->
        NextScanGlassTokens(
          blurRadius = 0.dp,
          baseBackground = Color.White,
          tintColor = Color.White,
          fallbackColor = Color.White,
          liteBrush = Brush.linearGradient(listOf(Color.White, Color.White)),
          borderBrush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.06f))),
          noiseFactor = 0f,
        )
    }

  /** Compone `foreground` translúcido sobre `backdrop` opaco (usado en las pruebas WCAG AA). */
  fun compositeOver(foreground: Color, backdrop: Color): Color {
    val a = foreground.alpha.coerceIn(0f, 1f)
    return Color(
      red = foreground.red * a + backdrop.red * (1f - a),
      green = foreground.green * a + backdrop.green * (1f - a),
      blue = foreground.blue * a + backdrop.blue * (1f - a),
      alpha = 1f,
    )
  }

  /** Razón de contraste WCAG 2.1 entre dos colores opacos (`1.0` a `21.0`). */
  fun contrastRatio(fg: Color, bg: Color): Double {
    val l1 = fg.luminance().toDouble()
    val l2 = bg.luminance().toDouble()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
  }
}
```

### 3.2 `app/src/main/kotlin/com/nextscan/app/ui/theme/NextScanGlass.kt`
```kotlin
package com.nextscan.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.nextscan.app.core.GlassTier
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** Nivel visual activo en toda la jerarquía Compose (provisto por `NextScanTheme`). */
val LocalGlassTier = staticCompositionLocalOf { GlassTier.FLAT }

/**
 * Modificador único del skin Mica / Cristal para NextScan (API verificada de Haze `1.7.3`):
 * - `REAL` + `hazeState != null`: desenfoque GPU nativo sobre el contenido trasero.
 * - `LITE` (o ventanas separadas como `ModalBottomSheet` sin `hazeState`): degradado Mica suave.
 * - `FLAT`: color sólido Material 3 actual sin transparencias.
 */
@Composable
fun Modifier.nextScanGlass(
  shape: Shape,
  hazeState: HazeState? = null,
  overrideTier: GlassTier? = null,
): Modifier {
  val tier = overrideTier ?: LocalGlassTier.current
  val isDark = LocalIsDarkTheme.current
  val tokens = NextScanGlassPalette.forTier(tier, isDark)
  return when {
    tier == GlassTier.REAL && hazeState != null -> {
      val style =
        HazeStyle(
          backgroundColor = tokens.baseBackground,
          tint = HazeTint(tokens.tintColor),
          blurRadius = tokens.blurRadius,
          noiseFactor = tokens.noiseFactor,
          fallbackTint = HazeTint(tokens.fallbackColor),
        )
      this
        .clip(shape)
        .hazeEffect(state = hazeState, style = style) {
          blurEnabled = true
        }
        .border(tokens.borderWidth, tokens.borderBrush, shape)
    }
    tier == GlassTier.LITE || (tier == GlassTier.REAL && hazeState == null) -> {
      val liteTokens = NextScanGlassPalette.forTier(GlassTier.LITE, isDark)
      this
        .clip(shape)
        .background(liteTokens.liteBrush, shape)
        .border(liteTokens.borderWidth, liteTokens.borderBrush, shape)
    }
    else ->
      this
        .clip(shape)
        .background(tokens.baseBackground, shape)
        .border(tokens.borderWidth, tokens.borderBrush, shape)
  }
}

/** Fondo ambiental estilo Windows 11 Mica (se usa solo detrás de paneles en `REAL` o `LITE`). */
fun micaBackdropGradient(isDark: Boolean): List<Color> =
  if (isDark) {
    listOf(Color(0xFF0A1128), Color(0xFF10193F), Color(0xFF18113E))
  } else {
    listOf(Color(0xFFEAF1FC), Color(0xFFF0ECFB), Color(0xFFE6F4FA))
  }
```

### 3.3 Ediciones mínimas en `NextScanTheme.kt`
1. En `NextScanTheme(...)`, agrega el parámetro `glassTier: GlassTier = if (glassEnabled) GlassTier.REAL else GlassTier.FLAT` (mantiene compatibilidad con todas las pruebas existentes que no pasan `glassTier`):
   ```kotlin
   CompositionLocalProvider(
     LocalGlassEffectsEnabled provides (glassTier != GlassTier.FLAT),
     LocalGlassTier provides glassTier,
     LocalIsDarkTheme provides darkTheme,
   ) { ... }
   ```
2. En `NextScanLiquidBackdrop(...)`, dibuja el degradado suave Mica **solo** cuando `LocalGlassTier.current != GlassTier.FLAT` (en `FLAT` queda exactamente el fondo sólido actual `#0B0B0D` / `#F4F4F6`):
   ```kotlin
   val tier = LocalGlassTier.current
   val isDark = LocalIsDarkTheme.current
   val bgModifier =
     if (tier == GlassTier.FLAT) {
       modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
     } else {
       modifier.fillMaxSize().background(Brush.linearGradient(micaBackdropGradient(isDark)))
     }
   ```
3. En `NextScanGlassCard(...)`, si `LocalGlassTier.current != GlassTier.FLAT && !selected`, delega a `Modifier.nextScanGlass(shape = shape, hazeState = hazeState)` (añadiendo parámetro opcional `hazeState: HazeState? = null`). Si está seleccionada o en `FLAT`, conserva el aspecto sólido actual.

---

## Paso 4 — Selector «Apariencia / Skin» para el usuario

### 4.1 `app/src/main/kotlin/com/nextscan/app/ui/components/VisualEffectsDialog.kt`
```kotlin
package com.nextscan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassPreference

/** Panel inferior para elegir el skin visual (Automático, Cristal, Ligero o Plano). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualEffectsBottomSheet(
  selectedPreference: GlassPreference,
  activeDecision: GlassDecision,
  onSelectPreference: (GlassPreference) -> Unit,
  onDismiss: () -> Unit,
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    modifier = Modifier.testTag("sheet_efectos_visuales"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text("Apariencia / Efectos visuales", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Activo ahora: ${activeDecision.effectiveTier.shortLabel} — ${activeDecision.reasonEs}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }

      GlassPreference.entries.forEach { option ->
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.RadioButton) { onSelectPreference(option) }
              .padding(horizontal = 6.dp, vertical = 10.dp)
              .testTag("opcion_skin_${option.storageKey}"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          RadioButton(selected = selectedPreference == option, onClick = null)
          Column(modifier = Modifier.weight(1f)) {
            Text(option.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(option.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(20.dp))
    }
  }
}
```

### 4.2 Cableado en `MainActivity.kt`
1. Guarda dos estados en `MainActivity`:
   ```kotlin
   private var glassPreference by mutableStateOf(GlassPreference.AUTO)
   private var glassDecision by mutableStateOf(GlassDecision(GlassTier.FLAT, "Evaluando dispositivo…"))
   ```
2. Crea un helper privado:
   ```kotlin
   private fun refreshGlassDecision() {
     val container = (application as NextScanApplication).container
     val snap = GlassCapabilityDetector.captureSnapshot(this, container.performanceProfile, glassPreference)
     glassDecision = GlassCapabilityDetector.decide(snap)
   }
   ```
3. Llámalo en `onCreate` (después de leer `glassPreference = VisualEffectsPreferences.getPreference(this)`) y en `onResume` (para reaccionar si el usuario activó ahorro de batería o bajó de `15 %`).
4. Pasa `glassTier = glassDecision.effectiveTier` a `NextScanTheme(glassTier = glassDecision.effectiveTier)` y pasa `glassPreference`, `glassDecision` y `onSelectGlassPreference` hasta `DocumentsLibraryScreen` (ábrelo desde un ícono `Icons.Rounded.AutoAwesome` o una fila al final de un menú de cabecera para **no apretar la cabecera en `360 dp`**).

---

## Paso 5 — Aplicar el desenfoque real (piloto primero, luego el resto)

### 5.1 Piloto obligatorio: Visor HD (`PdfViewerDialog.kt`)
Las cápsulas viven en la **misma ventana `Dialog`** que el `HorizontalPager`, así que el desenfoque real funciona de forma nativa:
```kotlin
val viewerHazeState = rememberHazeState(blurEnabled = LocalGlassTier.current == GlassTier.REAL)

// En HorizontalPager:
HorizontalPager(
  ...,
  modifier = Modifier.fillMaxSize().hazeSource(state = viewerHazeState).clipToBounds()...
)
```
Y en `ViewerTopGlassCapsule` / `ViewerBottomGlassCapsule`, reemplaza `color = Color(0xE01A1A1F)` + `border = liquidGlassBorder(...)` por:
```kotlin
Surface(
  shape = shape,
  color = Color.Transparent,
  shadowElevation = 6.dp,
  modifier = Modifier.nextScanGlass(shape = shape, hazeState = viewerHazeState),
)
```
**La hoja del PDF dentro del `HorizontalPager` queda 100 % plana.**

### 5.2 Extender solo a las zonas aprobadas
1. **Documentos:** envuelve el fondo `NextScanLiquidBackdrop` (no la lista entera de inicio) en `Modifier.hazeSource(state = libraryHazeState)` para que las tarjetas muestren el Mica azul/violeta real con **mínimo costo de GPU** al desplazarse.
2. **Editor PDF:** `LazyVerticalGrid` es el `hazeSource(editorHazeState)` y `EditorFloatingActionBar` + `EditorMinimalHeader` usan `Modifier.nextScanGlass(shape, editorHazeState)`.
3. **Menús inferiores (`EditorToolsBottomSheet`, `DocumentActionsBottomSheet`):** usa **`hazeState = null`** (cae automáticamente a `LITE` degradado Mica sin reimplementar `ModalBottomSheet`).
4. **Escáner (`ScannerScreen`):** usa **`overrideTier = GlassTier.LITE`** en controles flotantes si la cámara usa `SurfaceView`.
5. **Corrector, Resaltador, Firma y Recorte:** la vista de la página, la manija y la lupa quedan **100 % planas**; solo el botón principal/barra superior puede llevar `LITE`.

---

## Paso 6 — Suite de Pruebas Exigentes (Estándar Android / Google)

> Crea **`app/src/test/kotlin/com/nextscan/app/GlassSkinStandardsTest.kt`**. Verifica lógica pura, accesibilidad WCAG AA real, persistencia, UI Compose y presupuesto de arquitectura.

```kotlin
package com.nextscan.app

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nextscan.app.core.GlassCapabilityDetector
import com.nextscan.app.core.GlassDecision
import com.nextscan.app.core.GlassHardwareSnapshot
import com.nextscan.app.core.GlassPreference
import com.nextscan.app.core.GlassTier
import com.nextscan.app.core.VisualEffectsPreferences
import com.nextscan.app.ui.components.VisualEffectsBottomSheet
import com.nextscan.app.ui.theme.NextScanGlassPalette
import com.nextscan.app.ui.theme.NextScanTheme
import com.nextscan.app.ui.theme.nextScanGlass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite exigente v1.9.0 bajo estándares Android / Google:
 * 1. Tabla completa de decisión del detector de hardware y batería (cero regresiones silenciosas).
 * 2. Contraste WCAG 2.1 AA (>= 4.5:1) en el peor escenario (hoja blanca detrás en oscuro, negra en claro).
 * 3. Persistencia segura de preferencias y recuperación ante valores corruptos.
 * 4. Pruebas reales Compose de UI, propagación de tier y objetivos táctiles >= 48 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class GlassSkinStandardsTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun baseHighEndSnapshot(pref: GlassPreference = GlassPreference.AUTO) =
    GlassHardwareSnapshot(
      sdkInt = Build.VERSION_CODES.S,
      isLowRamDevice = false,
      isLowRamProfile = false,
      isPowerSaveMode = false,
      batteryPercent = 80,
      isCharging = false,
      isReduceAnimations = false,
      userPreference = pref,
    )

  @Test
  fun detectorDeHardwareRespetaTodasLasReglasDePotenciaBateriaYPreferenciaManual() {
    // 1. Equipo Android 12+ sano -> REAL
    assertEquals(GlassTier.REAL, GlassCapabilityDetector.decide(baseHighEndSnapshot()).effectiveTier)

    // 2. Android 11 (API 30) -> LITE incluso si el usuario pide REAL
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(sdkInt = 30)).effectiveTier)
    assertEquals(
      GlassTier.LITE,
      GlassCapabilityDetector.decide(baseHighEndSnapshot(GlassPreference.REAL).copy(sdkInt = 30)).effectiveTier,
    )

    // 3. RAM baja -> LITE
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isLowRamDevice = true)).effectiveTier)
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isLowRamProfile = true)).effectiveTier)

    // 4. Ahorro de batería o animaciones reducidas -> FLAT
    assertEquals(GlassTier.FLAT, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isPowerSaveMode = true)).effectiveTier)
    assertEquals(GlassTier.FLAT, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(isReduceAnimations = true)).effectiveTier)

    // 5. Batería < 15 % sin cargador -> LITE; cargando -> REAL; en 15 % exacto -> REAL (límite)
    assertEquals(GlassTier.LITE, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(batteryPercent = 14, isCharging = false)).effectiveTier)
    assertEquals(GlassTier.REAL, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(batteryPercent = 14, isCharging = true)).effectiveTier)
    assertEquals(GlassTier.REAL, GlassCapabilityDetector.decide(baseHighEndSnapshot().copy(batteryPercent = 15, isCharging = false)).effectiveTier)

    // 6. Overrides manuales explícitos y explicación no vacía
    val manualFlat = GlassCapabilityDetector.decide(baseHighEndSnapshot(GlassPreference.FLAT))
    assertEquals(GlassTier.FLAT, manualFlat.effectiveTier)
    assertTrue("Debe explicar el motivo al usuario", manualFlat.reasonEs.isNotBlank())
  }

  @Test
  fun contrasteWcagAACumpleMinimo4Punto5Contra1InclusoSobrePeorFondoPdf() {
    // Peor escenario oscuro: PDF completamente blanco pasando detrás del panel translúcido
    GlassTier.entries.forEach { tier ->
      val dark = NextScanGlassPalette.forTier(tier, isDark = true)
      val darkBgWorst = NextScanGlassPalette.compositeOver(dark.tintColor, Color.White)
      val darkRatio = NextScanGlassPalette.contrastRatio(NextScanGlassPalette.DARK_TEXT_PRIMARY, darkBgWorst)
      assertTrue(
        "Tema oscuro tier $tier sobre fondo blanco debe cumplir WCAG AA (>= 4.5), obtuvo $darkRatio",
        darkRatio >= 4.5,
      )

      // Peor escenario claro: imagen oscura pasando detrás del panel translúcido
      val light = NextScanGlassPalette.forTier(tier, isDark = false)
      val lightBgWorst = NextScanGlassPalette.compositeOver(light.tintColor, Color.Black)
      val lightRatio = NextScanGlassPalette.contrastRatio(NextScanGlassPalette.LIGHT_TEXT_PRIMARY, lightBgWorst)
      assertTrue(
        "Tema claro tier $tier sobre fondo oscuro debe cumplir WCAG AA (>= 4.5), obtuvo $lightRatio",
        lightRatio >= 4.5,
      )
    }
  }

  @Test
  fun preferenciasDeSkinPersistenYSeRecuperanAnteValoresDesconocidos() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    ctx.getSharedPreferences("nextscan_appearance", Context.MODE_PRIVATE).edit().clear().commit()

    assertEquals(GlassPreference.AUTO, VisualEffectsPreferences.getPreference(ctx))
    VisualEffectsPreferences.setPreference(ctx, GlassPreference.FLAT)
    assertEquals(GlassPreference.FLAT, VisualEffectsPreferences.getPreference(ctx))

    // Dato corrupto o versión antigua -> cae limpiamente a AUTO sin crash
    ctx.getSharedPreferences("nextscan_appearance", Context.MODE_PRIVATE)
      .edit()
      .putString("glass_preference", "valor_inexistente_99")
      .commit()
    assertEquals(GlassPreference.AUTO, VisualEffectsPreferences.getPreference(ctx))
  }

  @Test
  fun selectorDeSkinCumpleTouchTarget48DpYNotificaSeleccion() {
    var chosen: GlassPreference? = null
    composeRule.setContent {
      NextScanTheme(darkTheme = true, glassTier = GlassTier.LITE) {
        Box(modifier = Modifier.size(120.dp).nextScanGlass(RoundedCornerShape(16.dp)))
        VisualEffectsBottomSheet(
          selectedPreference = GlassPreference.AUTO,
          activeDecision = GlassDecision(GlassTier.LITE, "Android 8–11 detectado."),
          onSelectPreference = { chosen = it },
          onDismiss = {},
        )
      }
    }

    val minTouchPx = with(composeRule.density) { 48.dp.toPx() }
    GlassPreference.entries.forEach { pref ->
      val node = composeRule.onNodeWithTag("opcion_skin_${pref.storageKey}").assertIsDisplayed()
      val height = node.fetchSemanticsNode().size.height.toFloat()
      assertTrue("Opción ${pref.name} debe medir >= 48 dp de alto ($height < $minTouchPx)", height >= minTouchPx - 1f)
    }
    composeRule.onNodeWithTag("opcion_skin_flat").performClick()
    assertEquals(GlassPreference.FLAT, chosen)
  }
}
```

### Benchmark y auditoría real en Redmi Note 10 Pro (`583dcc77`)
Ejecútalo en un **build Release** (nunca Debug, porque Debug falsea los tiempos de Compose por un factor de 3–5×):

```powershell
# 1. Instalar APK Release y limpiar métricas
adb -s 583dcc77 install -r C:\workspace\NextScan\app\build\outputs\apk\release\NextScan-v1.9.0-R8-instalable.apk
adb -s 583dcc77 shell dumpsys gfxinfo com.nextscan.app reset
adb -s 583dcc77 logcat -c

# 2. Arranque en frío
adb -s 583dcc77 shell am start -W -n com.nextscan.app/.MainActivity

# 3. Usar la app 60 s: scroll en Documentos, abrir Visor HD, deslizar páginas, abrir menús, cambiar Skin
adb -s 583dcc77 shell dumpsys gfxinfo com.nextscan.app | Select-String "Total frames|Janky frames|50th|90th|95th|99th"
adb -s 583dcc77 shell dumpsys meminfo com.nextscan.app | Select-Object -First 28
adb -s 583dcc77 logcat -d -b crash
```

| Métrica | Línea base `v1.8.0` | Meta máxima `v1.9.0` (`REAL`) |
|---|---|---|
| Arranque en frío (`TotalTime`) | `339 ms` | **`≤ 450 ms`** |
| `Janky frames` | — | **`< 5 %`** (y en `LITE`/`FLAT` `< 2 %`) |
| `95th percentile` | — | **`≤ 16 ms`** (o `≤ 8.3 ms` a `120 Hz` en Redmi) |
| `TOTAL PSS` | `32.4 MB` | **`≤ 47 MB`** (`+15 MB` máx.) |
| Crashes (`logcat -b crash`) | `0` | **`0`** |

*(Nota avanzada de Google: si tras esto quieres telemetría automática de frames dentro de sesiones reales, el siguiente nivel es añadir un módulo separado `:macrobenchmark` con `androidx.benchmark:benchmark-macro-junit4` y `FrameTimingMetric`, o `androidx.metrics:metrics-performance` / `JankStats` para registrar si hubo jank excesivo en un equipo antiguo.)*

---

## Paso 7 — Documentación, validaciones y publicación

1. Sincroniza `CHANGELOG.md` (copiándolo a `app/src/main/assets/CHANGELOG.md`), `README.md`, `ARCHITECTURE.md` y `MEMORY.md`.
2. Ejecuta:
   ```powershell
   Set-Location C:\workspace\NextScan
   .\gradlew.bat verifyAll :app:assembleRelease --console=plain
   ```
3. Verifica `0` incidencias en Detekt, `0` warnings en Kotlin, `100 %` de pruebas en verde y límite `≤ 400` líneas en cada `.kt` y `.rs`.
4. Commit en español (`característica: skin adaptativo Mica/Cristal con Haze 1.7.3 y selector de efectos v1.9.0`).

---

## Qué revisaré cuando me digas «ya lo agregué, revísalo»

1. **`git diff` completo** archivo por archivo (sin código muerto, sin imports sobrantes, sin `.kt`/`.rs` `> 400` líneas).
2. Que **ninguna hoja del PDF**, miniatura ni lupa lleve desenfoque.
3. Que `ModalBottomSheet` y `Dialog` con teclado no tengan bugs de `WindowInsets`.
4. **Haze `1.7.3` + R8 Full Mode** (`minifyReleaseWithR8` y `lintVitalRelease`).
5. Ejecución de `GlassSkinStandardsTest` + `verifyAll` + auditoría real (`gfxinfo`, `meminfo`, `logcat -b crash`) en tu **Redmi Note 10 Pro**.
6. Publicación de **`v1.9.0`** en GitHub con Release y enlace directo del APK.
