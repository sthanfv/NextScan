package com.nextscan.app.ui.components

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BuildCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr

/** Categorías semánticas orientadas al usuario para presentar las notas de versión en Material 3. */
internal enum class ReleaseNoteCategory(
  val labelEs: String,
  val labelEn: String,
  val tagKey: String,
  val icon: ImageVector,
) {
  NOVEDADES("Novedades", "What's new", "novedades", Icons.Rounded.AutoAwesome),
  DISENO("Diseño y experiencia", "Design & UX", "diseno", Icons.Rounded.Palette),
  SEGURIDAD("Seguridad y privacidad", "Security & privacy", "seguridad", Icons.Rounded.Shield),
  RENDIMIENTO("Rendimiento", "Performance", "rendimiento", Icons.Rounded.Speed),
  ESTABILIDAD("Estabilidad y correcciones", "Stability & fixes", "estabilidad", Icons.Rounded.BuildCircle),
}

/** Elemento individual limpio para presentar en tarjeta sin ruido de nombres internos de archivo. */
internal data class ReleaseNoteItem(
  val title: String,
  val detail: String,
  val category: ReleaseNoteCategory,
)

internal data class ChangelogEntry(
  val version: String,
  val date: String,
  val summary: String,
  val sections: List<Pair<String, List<String>>>,
) {
  /** Agrupa los cambios en categorías visuales claras ordenadas por importancia para el usuario. */
  val categorizedItems: Map<ReleaseNoteCategory, List<ReleaseNoteItem>>
    get() {
      val grouped = LinkedHashMap<ReleaseNoteCategory, MutableList<ReleaseNoteItem>>()
      sections.forEach { (rawHeading, bullets) ->
        bullets.forEach { bullet ->
          val item = ChangelogMarkdownParser.toReleaseNoteItem(rawHeading, bullet)
          grouped.getOrPut(item.category) { mutableListOf() }.add(item)
        }
      }
      return ReleaseNoteCategory.entries.mapNotNull { cat ->
        grouped[cat]?.takeIf { it.isNotEmpty() }?.let { cat to it }
      }.toMap()
    }
}

internal object ChangelogMarkdownParser {
  private val headerRegex = Regex("""^## \[([0-9]+\.[0-9]+\.[0-9]+)]\s*-\s*(.+)$""")
  private val internalFileParensRegex =
    Regex("""\s*\([^)]*(?:\.kt|\.rs|\.xml|\.toml|\.pro|\.json|\.md|assets/|jniLibs/)[^)]*\)""")

  fun loadFromAssets(context: Context): List<ChangelogEntry> {
    val raw =
      runCatching {
        context.assets.open("CHANGELOG.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
      }.getOrDefault("")
    return parse(raw)
  }

  fun parse(markdown: String): List<ChangelogEntry> {
    if (markdown.isBlank()) return emptyList()
    val result = mutableListOf<ChangelogEntry>()
    var curVer: String? = null
    var curDate = ""
    var curSummary = ""
    var curCat: String? = null
    var curBullets = mutableListOf<String>()
    var curSections = mutableListOf<Pair<String, List<String>>>()

    fun flushCategory() {
      val c = curCat
      if (c != null && curBullets.isNotEmpty()) curSections.add(c to curBullets.toList())
      curCat = null
      curBullets = mutableListOf()
    }

    fun flushRelease() {
      flushCategory()
      curVer?.let { v -> result.add(ChangelogEntry(v, curDate, curSummary, curSections.toList())) }
      curVer = null
      curDate = ""
      curSummary = ""
      curSections = mutableListOf()
    }

    markdown.lineSequence().forEach { rawLine ->
      val line = rawLine.trim()
      val match = headerRegex.matchEntire(line)
      when {
        match != null -> {
          flushRelease()
          curVer = match.groupValues[1]
          curDate = match.groupValues[2].trim()
        }
        curVer != null && line.startsWith("### ") -> {
          flushCategory()
          curCat = line.removePrefix("### ").trim()
        }
        curVer != null && curCat != null && line.startsWith("- ") -> {
          curBullets.add(line.removePrefix("- ").replace("**", "").replace("`", ""))
        }
        curVer != null && curCat == null && curSummary.isEmpty() &&
          line.isNotEmpty() && !line.startsWith("---") && !line.startsWith("[") -> {
          curSummary = line.replace("**", "").replace("`", "")
        }
      }
    }
    flushRelease()
    return result
  }

  /** Limpia referencias internas de archivos y clasifica la mejora en su categoría visual en español. */
  fun toReleaseNoteItem(rawHeading: String, rawBullet: String): ReleaseNoteItem {
    val cleaned =
      rawBullet
        .replace(internalFileParensRegex, "")
        .replace(Regex("""\s{2,}"""), " ")
        .replace(" :", ":")
        .trim()
    val colonIdx = cleaned.indexOf(':')
    val (title, detail) =
      if (colonIdx in 4..96 && colonIdx < cleaned.lastIndex) {
        cleaned.substring(0, colonIdx).trim() to cleaned.substring(colonIdx + 1).trim()
      } else {
        cleaned to ""
      }
    val category = classifyNote(rawHeading, "$title $detail")
    return ReleaseNoteItem(title = title, detail = detail, category = category)
  }

  private val securityKeys = listOf("seguridad", "privacidad", "biométri", "cifrad", "sfnt", "zip slip", "https", "malicioso")
  private val stabilityKeys = listOf("parpadeo", "fallo", "pérdida", "recuperación", "guardia", "error", "duplicad")
  private val perfKeys = listOf("cpu", "gpu", "memoria", "ram", "latencia", "concurrencia", "streaming", "batería")
  private val designKeys = listOf("interfaz", "material 3", "apariencia", "accesibilidad", "48 dp", "cabecera", "etiqueta", "visual")

  internal fun classifyNote(rawHeading: String, text: String): ReleaseNoteCategory {
    val h = rawHeading.lowercase()
    val t = text.lowercase()
    return when {
      "seguridad" in h || securityKeys.any { it in t } -> ReleaseNoteCategory.SEGURIDAD
      "estabilidad" in h || "corregido" in h || stabilityKeys.any { it in t } -> ReleaseNoteCategory.ESTABILIDAD
      "rendimiento" in h || perfKeys.any { it in t } -> ReleaseNoteCategory.RENDIMIENTO
      "diseño" in h || "cambiado" in h || designKeys.any { it in t } -> ReleaseNoteCategory.DISENO
      else -> ReleaseNoteCategory.NOVEDADES
    }
  }
}

/**
 * Visor profesional 100 % en español del Historial de versiones con tarjetas Material 3 clasificadas
 * por categoría (*Novedades*, *Diseño*, *Seguridad*, *Rendimiento* y *Estabilidad*).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogHistoryDialog(
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val entries = remember { ChangelogMarkdownParser.loadFromAssets(context) }
  var selectedIdx by remember { mutableIntStateOf(0) }
  val active = entries.getOrNull(selectedIdx)
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_changelog_historial"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = tr("Historial de versiones", "Release history"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag("titulo_historial_versiones"),
          )
          Text(
            text = tr("Novedades, diseño, seguridad y estabilidad en cada versión.", "Features, design, security and stability in each release."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar historial de versiones", "Close release history"))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        entries.forEachIndexed { idx, item ->
          val chipText = if (idx == 0) tr("v${item.version} · Actual", "v${item.version} · Current") else "v${item.version}"
          FilterChip(
            selected = idx == selectedIdx,
            onClick = { selectedIdx = idx },
            label = { Text(chipText, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.testTag("chip_version_${item.version}"),
          )
        }
      }

      if (active != null) {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Versión ${active.version}", "Version ${active.version}"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (selectedIdx == 0) {
                  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primary) {
                    Text(
                      text = tr("Actual", "Current"),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimary,
                      fontWeight = FontWeight.SemiBold,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
              }
              Text(active.date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (active.summary.isNotBlank()) {
              Text(
                text = active.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
          }
        }

        val categorized = remember(active) { active.categorizedItems }
        categorized.forEach { (category, items) ->
          ReleaseCategoryCard(category = category, items = items)
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

@Composable
private fun ReleaseCategoryCard(
  category: ReleaseNoteCategory,
  items: List<ReleaseNoteItem>,
) {
  val (badgeBg, badgeFg) = categoryBadgeColors(category)
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth().testTag("tarjeta_categoria_${category.tagKey}"),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Surface(shape = RoundedCornerShape(10.dp), color = badgeBg) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(category.icon, contentDescription = null, tint = badgeFg, modifier = Modifier.size(16.dp))
          Text(
            text = "${tr(category.labelEs, category.labelEn)} (${items.size})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = badgeFg,
          )
        }
      }
      items.forEach { note ->
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = note.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          if (note.detail.isNotBlank()) {
            Text(
              text = note.detail,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun categoryBadgeColors(category: ReleaseNoteCategory): Pair<Color, Color> =
  when (category) {
    ReleaseNoteCategory.NOVEDADES ->
      MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    ReleaseNoteCategory.DISENO ->
      MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    ReleaseNoteCategory.SEGURIDAD ->
      MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ReleaseNoteCategory.RENDIMIENTO ->
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f) to MaterialTheme.colorScheme.onPrimaryContainer
    ReleaseNoteCategory.ESTABILIDAD ->
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f) to MaterialTheme.colorScheme.onErrorContainer
  }

internal fun loadChangelogEntries(context: Context): List<ChangelogEntry> =
  ChangelogMarkdownParser.loadFromAssets(context)
