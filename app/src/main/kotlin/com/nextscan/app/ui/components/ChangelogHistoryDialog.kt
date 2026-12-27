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
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal data class ChangelogEntry(
  val version: String,
  val date: String,
  val summary: String,
  val sections: List<Pair<String, List<String>>>,
)

internal object ChangelogMarkdownParser {
  private val headerRegex = Regex("""^## \[([0-9]+\.[0-9]+\.[0-9]+)]\s*-\s*(.+)$""")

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
      curCat = null; curBullets = mutableListOf()
    }

    fun flushRelease() {
      flushCategory()
      curVer?.let { v -> result.add(ChangelogEntry(v, curDate, curSummary, curSections.toList())) }
      curVer = null; curDate = ""; curSummary = ""; curSections = mutableListOf()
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
}

/**
 * Visor interactivo 100 % local del Historial de Versiones (`assets/CHANGELOG.md`), permitiendo
 * saltar entre la versión actual y cualquier versión o parche anterior desde `v1.0.0`.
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
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    modifier = Modifier.testTag("sheet_changelog_historial"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("Historial de versiones (Changelog)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      Text(
        text = "Toca cualquier versión para revisar sus funciones, mejoras y parches aplicados.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        entries.forEachIndexed { idx, item ->
          FilterChip(
            selected = idx == selectedIdx,
            onClick = { selectedIdx = idx },
            label = { Text("v${item.version}") },
          )
        }
      }

      if (active != null) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Versión ${active.version}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              Text(active.date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (active.summary.isNotBlank()) {
              Text(active.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            active.sections.forEach { (category, bullets) ->
              HorizontalDivider()
              Text(
                text = category,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
              bullets.forEach { line ->
                Text(
                  text = "• $line",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

internal fun loadChangelogEntries(context: Context): List<ChangelogEntry> =
  ChangelogMarkdownParser.loadFromAssets(context)
