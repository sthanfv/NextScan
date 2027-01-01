package com.nextscan.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.domain.model.PdfComparisonReport
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfPageComparisonResult
import com.nextscan.app.domain.model.PdfPageDiffStatus
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings
import java.util.Locale

/**
 * Diálogo a pantalla completa **Comparar 2 PDFs**: permite elegir otro documento de la bóveda,
 * filtra diferencias y muestra cambios visuales y de texto página por página (`+` / `-`).
 */
@Composable
fun PdfCompareDialog(
  baseDocument: PdfDocumentEntry,
  candidates: List<PdfDocumentEntry>,
  isComparing: Boolean,
  report: PdfComparisonReport?,
  errorMessage: String?,
  onSelectTarget: (PdfDocumentEntry) -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  var onlyChanged by remember { mutableStateOf(true) }
  val availableTargets = remember(candidates, baseDocument.id) { candidates.filter { it.id != baseDocument.id } }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    ProvideNextScanDisplayProfile {
      Surface(
        modifier = Modifier.fillMaxSize().testTag("dialogo_comparar_pdfs"),
        color = MaterialTheme.colorScheme.background,
      ) {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
              AdaptiveSingleLineText(
                text = s.tr("Comparar 2 PDFs", "Compare 2 PDFs"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              AdaptiveSingleLineText(
                text = "${s.tr("Base", "Base")}: ${baseDocument.displayName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_cerrar_comparador"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = s.tr("Cerrar comparador", "Close comparator"))
            }
          }

          when {
            isComparing -> {
              Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                  CircularProgressIndicator()
                  Text(s.tr("Comparando páginas y texto…", "Comparing pages & text…"), style = MaterialTheme.typography.bodyMedium)
                }
              }
            }
            report != null -> {
              CompareReportSummary(report, onlyChanged) { onlyChanged = it }
              val shown = if (onlyChanged) report.pages.filter { it.status != PdfPageDiffStatus.IDENTICAL } else report.pages
              if (shown.isEmpty()) {
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = s.tr("¡Los documentos son idénticos en texto y apariencia!", "Documents are identical in text & appearance!"),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                  )
                }
              } else {
                LazyColumn(
                  modifier = Modifier.fillMaxWidth().weight(1f).testTag("lista_diferencias_pdf"),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  items(shown, key = { it.page1Based }) { pageRes ->
                    PageDiffCard(pageRes)
                  }
                }
              }
            }
            else -> {
              if (!errorMessage.isNullOrBlank()) {
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = MaterialTheme.colorScheme.errorContainer,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                  )
                }
              }
              Text(
                text = s.tr("Elige el segundo PDF de tu bóveda para comparar:", "Choose the second PDF from your vault to compare:"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
              if (availableTargets.isEmpty()) {
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = s.tr(
                      "Necesitas al menos otro PDF guardado en la bóveda para comparar.",
                      "You need at least one more PDF in your vault to compare.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                  )
                }
              } else {
                LazyColumn(
                  modifier = Modifier.fillMaxWidth().weight(1f),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  items(availableTargets, key = { it.id }) { item ->
                    Row(
                      modifier =
                        Modifier
                          .fillMaxWidth()
                          .heightIn(min = 56.dp)
                          .clip(RoundedCornerShape(14.dp))
                          .background(MaterialTheme.colorScheme.surfaceContainerLow)
                          .clickable { onSelectTarget(item) }
                          .padding(horizontal = 14.dp, vertical = 10.dp)
                          .testTag("item_comparar_${item.displayName}"),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                      Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          item.displayName,
                          style = MaterialTheme.typography.bodyMedium,
                          fontWeight = FontWeight.SemiBold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          "${item.pageCount} ${if (item.pageCount == 1) s.pageSingular else s.pagePlural}",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompareReportSummary(
  report: PdfComparisonReport,
  onlyChanged: Boolean,
  onToggleOnlyChanged: (Boolean) -> Unit,
) {
  val s = nextScanStrings()
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SummaryBadge(
        "${s.tr("Idénticas", "Identical")}: ${report.identicalCount}",
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
      )
      SummaryBadge(
        "${s.tr("Modificadas", "Modified")}: ${report.modifiedCount}",
        MaterialTheme.colorScheme.errorContainer,
        MaterialTheme.colorScheme.onErrorContainer,
      )
      if (report.onlyInFirstCount > 0) {
        SummaryBadge(
          "${s.tr("Solo A", "Only A")}: ${report.onlyInFirstCount}",
          MaterialTheme.colorScheme.tertiaryContainer,
          MaterialTheme.colorScheme.onTertiaryContainer,
        )
      }
      if (report.onlyInSecondCount > 0) {
        SummaryBadge(
          "${s.tr("Solo B", "Only B")}: ${report.onlyInSecondCount}",
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.onSecondaryContainer,
        )
      }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = onlyChanged,
        onClick = { onToggleOnlyChanged(true) },
        label = {
          Text(
            s.tr("Solo cambios (${report.changedCount})", "Changes only (${report.changedCount})"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        modifier = Modifier.heightIn(min = 48.dp).testTag("chip_filtro_solo_cambios"),
      )
      FilterChip(
        selected = !onlyChanged,
        onClick = { onToggleOnlyChanged(false) },
        label = {
          Text(
            s.tr("Todas (${report.pages.size})", "All (${report.pages.size})"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        modifier = Modifier.heightIn(min = 48.dp).testTag("chip_filtro_todas_paginas"),
      )
    }
  }
}

@Composable
private fun SummaryBadge(label: String, bg: Color, fg: Color) {
  Surface(shape = RoundedCornerShape(10.dp), color = bg) {
    Text(
      label,
      color = fg,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
    )
  }
}

@Composable
private fun PageDiffCard(res: PdfPageComparisonResult) {
  val s = nextScanStrings()
  val statusText =
    when (res.status) {
      PdfPageDiffStatus.IDENTICAL -> s.tr("Idéntica", "Identical")
      PdfPageDiffStatus.MODIFIED -> s.tr("Modificada", "Modified")
      PdfPageDiffStatus.ONLY_IN_FIRST -> s.tr("Solo en documento base", "Only in base doc")
      PdfPageDiffStatus.ONLY_IN_SECOND -> s.tr("Solo en segundo documento", "Only in second doc")
    }
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().testTag("card_diff_pagina_${res.page1Based}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("${s.tr("Página", "Page")} ${res.page1Based} · $statusText", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        res.visualDiffPercent?.let { pct ->
          Text(String.format(Locale.US, "%.1f%%", pct), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
      }
      res.diffPreviewBitmap?.let { bmp ->
        Image(
          bitmap = bmp.asImageBitmap(),
          contentDescription = s.tr("Diferencia visual de la página ${res.page1Based}", "Visual diff for page ${res.page1Based}"),
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(10.dp)),
        )
      }
      res.removedLines.forEach { line ->
        Text(
          text = "− $line",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      res.addedLines.forEach { line ->
        Text(
          text = "+ $line",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
