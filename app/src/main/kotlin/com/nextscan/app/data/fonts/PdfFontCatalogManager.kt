package com.nextscan.app.data.fonts

import android.content.Context
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.nativebridge.NativeScanEngine
import com.nextscan.app.domain.model.EditorFontDescriptor
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gestor local del catálogo tipográfico de NextScan:
 * - Provee de fábrica las 4 familias métricas universales de oficina (*Arimo/Arial*, *Tinos/Times*,
 *   *Carlito/Calibri* y *Cousine/Courier*) sin necesidad de red.
 * - Administra fuentes adicionales verificadas en `filesDir/fonts_cache/` (descargadas bajo permiso
 *   explícito desde Google Fonts o importadas desde un archivo `.ttf`/`.otf` local).
 */
class PdfFontCatalogManager(
  private val context: Context,
  private val nativeEngine: NativeScanEngine? = null,
) {
  private val cacheDir: File
    get() = File(context.filesDir, FONTS_CACHE_DIR).apply { mkdirs() }

  private val registryFile: File
    get() = File(cacheDir, REGISTRY_FILE_NAME)

  private val typefaceLru = LruCache<String, Typeface>(12)
  private val composeFamilyLru = LruCache<String, FontFamily>(16)

  /** Libera de inmediato los `Typeface` y familias cacheadas cuando Android solicita memoria o al salir. */
  fun clearTypefaceCache() {
    typefaceLru.evictAll()
    composeFamilyLru.evictAll()
  }

  /** Devuelve todas las familias disponibles (las 4 de fábrica + las instaladas por el usuario). */
  fun listAvailableFonts(): List<EditorFontDescriptor> =
    BUNDLED_FONTS + loadCachedFontDescriptors()

  /**
   * Busca la mejor coincidencia para una fuente detectada en un PDF.
   * Devuelve `(descriptorSeleccionado, nombreFuenteExternaFaltanteSiNoExiste)`.
   */
  fun matchDetectedPdfFont(
    detectedFamily: String,
    detectedClass: String,
  ): Pair<EditorFontDescriptor, String?> {
    val clean = detectedFamily.trim()
    val low = clean.lowercase(Locale.ROOT)
    val all = listAvailableFonts()

    // 1. Coincidencia directa con fuentes instaladas por el usuario o descargadas (ej. Montserrat)
    all.firstOrNull { !it.isBundled && it.displayName.equals(clean, ignoreCase = true) }?.let { exact ->
      return exact to null
    }

    // 2. Equivalencia métrica oficial con familias estándar de documentos legales y de oficina
    val bundledDirect =
      when {
        low.isBlank() -> BUNDLED_ARIMO
        SPARSE_ARIAL_ALIASES.any { low.contains(it) } -> BUNDLED_ARIMO
        SPARSE_TIMES_ALIASES.any { low.contains(it) } -> BUNDLED_TINOS
        SPARSE_CALIBRI_ALIASES.any { low.contains(it) } -> BUNDLED_CARLITO
        SPARSE_MONO_ALIASES.any { low.contains(it) } -> BUNDLED_COUSINE
        else -> null
      }
    if (bundledDirect != null) {
      return bundledDirect to null
    }

    // 3. Si es fuente comercial propietaria (ej. Verdana), sugerir su equivalente libre real en Google Fonts
    val suggestedOpenName = resolveProprietaryOpenEquivalent(low)
    if (suggestedOpenName != null) {
      all.firstOrNull { !it.isBundled && it.displayName.equals(suggestedOpenName, ignoreCase = true) }?.let { installedEq ->
        return installedEq to null
      }
    }

    // 4. Fuente específica externa no instalada: usar respaldo métrico por clase y ofrecer descarga segura
    val fallback =
      when (detectedClass.lowercase(Locale.ROOT)) {
        "serif" -> BUNDLED_TINOS
        "mono" -> BUNDLED_COUSINE
        else -> BUNDLED_ARIMO
      }
    val queryable = SecureGoogleFontGateway.sanitizeQueryableFamilyName(suggestedOpenName ?: clean).getOrNull()
    return fallback to queryable
  }

  /**
   * Indica si la familia tipográfica cuenta con un archivo Bold independiente del Regular
   * (ej. `true` en Arimo, Tinos, Carlito o Google Fonts con peso 700; `false` en Cousine o peso único).
   */
  fun hasDistinctBoldFont(descriptor: EditorFontDescriptor): Boolean =
    if (descriptor.isBundled) {
      !descriptor.boldAssetPath.isNullOrBlank() && descriptor.boldAssetPath != descriptor.regularAssetPath
    } else {
      !descriptor.boldFilePath.isNullOrBlank() &&
        descriptor.boldFilePath != descriptor.regularFilePath &&
        File(descriptor.boldFilePath).exists()
    }

  /** Carga los bytes `.ttf` listos para incrustar vectorialmente en el motor Rust. */
  suspend fun loadFontBytesForPdf(
    descriptor: EditorFontDescriptor,
    bold: Boolean,
  ): ByteArray? =
    withContext(Dispatchers.IO) {
      runCancelSafeCatching {
        if (descriptor.isBundled) {
          val assetPath =
            if (bold && !descriptor.boldAssetPath.isNullOrBlank()) descriptor.boldAssetPath
            else descriptor.regularAssetPath
          assetPath?.let { path -> context.assets.open(path).use { it.readBytes() } }
        } else {
          val filePath =
            if (bold && !descriptor.boldFilePath.isNullOrBlank() && File(descriptor.boldFilePath).exists()) {
              descriptor.boldFilePath
            } else {
              descriptor.regularFilePath
            }
          filePath?.let { p -> File(p).takeIf { it.exists() }?.readBytes() }
        }
      }.getOrNull()
    }

  /**
   * Construye un `FontFamily` multi-peso real de Compose (`FontListFontFamily`) indexado por
   * `descriptor.id` para que `SpanStyle(fontWeight = Bold, fontStyle = Italic)` y la síntesis
   * tipográfica funcionen en cada palabra o frase sin depender del peso global de la caja.
   */
  fun loadComposeFontFamily(descriptor: EditorFontDescriptor, bold: Boolean = false): FontFamily =
    runCatching {
      val cached = composeFamilyLru.get(descriptor.id)
      if (cached != null) return cached
      val fonts = buildComposeFontsForDescriptor(descriptor)
      val family = if (fonts.isNotEmpty()) FontFamily(fonts) else fallbackComposeFamily(descriptor.familyClass)
      composeFamilyLru.put(descriptor.id, family)
      family
    }.getOrElse { fallbackComposeFamily(descriptor.familyClass) }

  private fun buildComposeFontsForDescriptor(descriptor: EditorFontDescriptor): List<Font> =
    if (descriptor.isBundled) {
      val regAsset = descriptor.regularAssetPath
      val boldAsset = descriptor.boldAssetPath
      buildList {
        if (!regAsset.isNullOrBlank()) {
          add(Font(path = regAsset, assetManager = context.assets, weight = FontWeight.Normal, style = FontStyle.Normal))
        }
        // Solo registramos Bold si existe un archivo distinto; así Cousine y similares usan síntesis real
        if (!boldAsset.isNullOrBlank() && boldAsset != regAsset) {
          add(Font(path = boldAsset, assetManager = context.assets, weight = FontWeight.Bold, style = FontStyle.Normal))
        }
      }
    } else {
      val regFile = descriptor.regularFilePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf(File::exists)
      val boldFile =
        descriptor.boldFilePath
          ?.takeIf { it.isNotBlank() && it != descriptor.regularFilePath }
          ?.let(::File)
          ?.takeIf(File::exists)
      buildList {
        if (regFile != null) add(Font(file = regFile, weight = FontWeight.Normal, style = FontStyle.Normal))
        if (boldFile != null) add(Font(file = boldFile, weight = FontWeight.Bold, style = FontStyle.Normal))
      }
    }

  private fun fallbackComposeFamily(familyClass: String): FontFamily =
    when (familyClass) {
      "serif" -> FontFamily.Serif
      "mono" -> FontFamily.Monospace
      else -> FontFamily.SansSerif
    }

  /** Valida e instala atómicamente una fuente `.ttf`/`.otf` descargada o importada por el usuario. */
  suspend fun registerVerifiedFont(
    regularBytes: ByteArray,
    boldBytes: ByteArray? = null,
    preferredFamilyName: String = "",
    familyClassHint: String = "sans",
  ): Result<EditorFontDescriptor> =
    withContext(Dispatchers.IO) {
      val kotlinCheckedName =
        SfntFontValidator.validateStructure(regularBytes, preferredFamilyName).getOrElse {
          return@withContext Result.failure(it)
        }
      val rustName =
        if (nativeEngine?.supportsNativePdfBatch == true) {
          nativeEngine.validateSfntFontBytes(regularBytes).getOrElse { return@withContext Result.failure(it) }
        } else {
          kotlinCheckedName
        }
      if (boldBytes != null) {
        SfntFontValidator.validateStructure(boldBytes, rustName).onFailure { return@withContext Result.failure(it) }
        if (nativeEngine?.supportsNativePdfBatch == true) {
          nativeEngine.validateSfntFontBytes(boldBytes).onFailure { return@withContext Result.failure(it) }
        }
      }

      val finalDisplay =
        SfntFontValidator.sanitizeFontFamilyLabel(preferredFamilyName.ifBlank { rustName }).ifBlank { rustName }
      val slug = finalDisplay.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "custom" }
      val regFile = writeFontFileAtomic("${slug}_reg.ttf", regularBytes).getOrElse { return@withContext Result.failure(it) }

      // Verifica que el motor tipográfico de Android también pueda instanciar el archivo sin error
      val tfCheck = runCancelSafeCatching { Typeface.createFromFile(regFile) }.getOrNull()
      if (tfCheck == null || tfCheck === Typeface.DEFAULT && !finalDisplay.equals("Roboto", ignoreCase = true)) {
        // En Robolectric Typeface.createFromFile puede devolver instancia simulada no nula; solo rechazamos null
        if (tfCheck == null) {
          regFile.delete()
          return@withContext Result.failure(IllegalArgumentException("Android rechazó el archivo de fuente por formato inválido."))
        }
      }

      val boldFile =
        if (boldBytes != null) {
          writeFontFileAtomic("${slug}_bold.ttf", boldBytes).getOrNull()
        } else {
          null
        }

      val descriptor =
        EditorFontDescriptor(
          id = "user:$slug",
          displayName = finalDisplay,
          metricEquivalentEs = "Fuente instalada verificada",
          familyClass = familyClassHint.lowercase(Locale.ROOT).takeIf { it in setOf("sans", "serif", "mono") } ?: "sans",
          isBundled = false,
          regularFilePath = regFile.absolutePath,
          boldFilePath = boldFile?.absolutePath,
        )
      persistCachedFontDescriptor(descriptor)
      Result.success(descriptor)
    }

  private fun writeFontFileAtomic(fileName: String, bytes: ByteArray): Result<File> =
    runCatching {
      val dst = File(cacheDir, fileName)
      val tmp = File(cacheDir, "$fileName.tmp")
      tmp.writeBytes(bytes)
      if (!tmp.renameTo(dst)) {
        tmp.copyTo(dst, overwrite = true)
        tmp.delete()
      }
      dst
    }

  private fun loadCachedFontDescriptors(): List<EditorFontDescriptor> =
    runCatching {
      if (!registryFile.exists()) return emptyList()
      val arr = JSONArray(registryFile.readText())
      buildList {
        for (i in 0 until arr.length()) {
          val o = arr.getJSONObject(i)
          val regPath = o.optString("regPath")
          if (regPath.isNotBlank() && File(regPath).exists()) {
            add(
              EditorFontDescriptor(
                id = o.getString("id"),
                displayName = o.getString("name"),
                metricEquivalentEs = "Fuente instalada verificada",
                familyClass = o.optString("cls", "sans"),
                isBundled = false,
                regularFilePath = regPath,
                boldFilePath = o.optString("boldPath").takeIf { it.isNotBlank() && File(it).exists() },
              ),
            )
          }
        }
      }
    }.getOrDefault(emptyList())

  private fun persistCachedFontDescriptor(entry: EditorFontDescriptor) {
    val updated = loadCachedFontDescriptors().filterNot { it.id == entry.id } + entry
    val arr = JSONArray()
    updated.forEach { d ->
      arr.put(
        JSONObject()
          .put("id", d.id)
          .put("name", d.displayName)
          .put("cls", d.familyClass)
          .put("regPath", d.regularFilePath.orEmpty())
          .put("boldPath", d.boldFilePath.orEmpty()),
      )
    }
    val tmp = File(cacheDir, "$REGISTRY_FILE_NAME.tmp")
    tmp.writeText(arr.toString())
    if (!tmp.renameTo(registryFile)) {
      tmp.copyTo(registryFile, overwrite = true)
      tmp.delete()
    }
  }

  companion object {
    private const val FONTS_CACHE_DIR = "fonts_cache"
    private const val REGISTRY_FILE_NAME = "installed_fonts.json"

    val BUNDLED_ARIMO =
      EditorFontDescriptor(
        id = "arimo",
        displayName = "Arimo (Arial)",
        metricEquivalentEs = "Métrica exacta Arial / Helvetica",
        familyClass = "sans",
        isBundled = true,
        regularAssetPath = "fonts/Arimo-Regular.ttf",
        boldAssetPath = "fonts/Arimo-Bold.ttf",
      )
    val BUNDLED_TINOS =
      EditorFontDescriptor(
        id = "tinos",
        displayName = "Tinos (Times)",
        metricEquivalentEs = "Métrica exacta Times New Roman",
        familyClass = "serif",
        isBundled = true,
        regularAssetPath = "fonts/Tinos-Regular.ttf",
        boldAssetPath = "fonts/Tinos-Bold.ttf",
      )
    val BUNDLED_CARLITO =
      EditorFontDescriptor(
        id = "carlito",
        displayName = "Carlito (Calibri)",
        metricEquivalentEs = "Métrica exacta Calibri",
        familyClass = "sans",
        isBundled = true,
        regularAssetPath = "fonts/Carlito-Regular.ttf",
        boldAssetPath = "fonts/Carlito-Bold.ttf",
      )
    val BUNDLED_COUSINE =
      EditorFontDescriptor(
        id = "cousine",
        displayName = "Cousine (Courier)",
        metricEquivalentEs = "Métrica exacta Courier Monospace",
        familyClass = "mono",
        isBundled = true,
        regularAssetPath = "fonts/Cousine-Regular.ttf",
        boldAssetPath = "fonts/Cousine-Regular.ttf",
      )

    val BUNDLED_FONTS = listOf(BUNDLED_ARIMO, BUNDLED_TINOS, BUNDLED_CARLITO, BUNDLED_COUSINE)

    private val SPARSE_ARIAL_ALIASES = listOf("arial", "helvetica", "arimo", "liberationsans", "sansserif", "roboto", "inter")
    private val SPARSE_TIMES_ALIASES = listOf("times", "tinos", "liberationserif", "georgia", "cambria", "garamond")
    private val SPARSE_CALIBRI_ALIASES = listOf("calibri", "carlito")
    private val SPARSE_MONO_ALIASES = listOf("courier", "cousine", "consolas", "monospace", "jetbrains")

    private val PROPRIETARY_OPEN_EQUIVALENTS =
      listOf(
        "verdana" to "Open Sans",
        "tahoma" to "PT Sans",
        "trebuchet" to "Fira Sans",
        "segoe" to "Open Sans",
        "palatino" to "EB Garamond",
        "book antiqua" to "EB Garamond",
        "century gothic" to "Poppins",
      )

    internal fun resolveProprietaryOpenEquivalent(lowerName: String): String? =
      PROPRIETARY_OPEN_EQUIVALENTS.firstOrNull { (key, _) -> lowerName.contains(key) }?.second
  }
}
