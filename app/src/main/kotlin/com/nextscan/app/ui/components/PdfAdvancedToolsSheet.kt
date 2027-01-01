package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.Straighten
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfImpositionMode
import com.nextscan.app.domain.model.PdfStandardPageSize
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings

/**
 * Hoja Material 3 del **Arsenal Avanzado PDF (Fase 2)** con todas las herramientas 100 % offline:
 * comparación página a página, aplanado permanente, división inteligente (peso, cada N, pares/impares),
 * normalización A4/Carta, N-Up, folleto (Booklet), escala de grises y reparador `xref`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfAdvancedToolsSheet(
  document: PdfDocumentEntry,
  onDismiss: () -> Unit,
  onOpenCompare: () -> Unit,
  onFlattenPdf: () -> Unit,
  onSplitByMaxSizeMb: (Int) -> Unit,
  onSplitEveryNPages: (Int) -> Unit,
  onSplitOddEven: () -> Unit,
  onNormalizeSize: (PdfStandardPageSize) -> Unit,
  onImpose: (PdfImpositionMode, PdfStandardPageSize) -> Unit,
  onConvertGrayscale: () -> Unit,
  onRepairPdf: () -> Unit,
  onOpenReviewTools: (() -> Unit)? = null,
  onOpenAcroForm: (() -> Unit)? = null,
  onOpenStampStudio: (() -> Unit)? = null,
  onExtractAllImages: (() -> Unit)? = null,
) {
  val s = nextScanStrings()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var targetSize by remember { mutableStateOf(PdfStandardPageSize.A4) }
  var maxSizeMb by remember { mutableIntStateOf(2) }
  var chunkPages by remember { mutableIntStateOf(2) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    modifier = Modifier.testTag("sheet_arsenal_pdf_fase2"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column {
        AdaptiveSingleLineText(
          text = s.tr("Arsenal PDF Avanzado", "Advanced PDF Arsenal"),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = document.displayName,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      // Grupo 1: Revisión e integridad
      Phase2Card(title = s.tr("Revisión e integridad", "Review & integrity")) {
        SheetActionRow(
          icon = Icons.AutoMirrored.Rounded.CompareArrows,
          title = s.tr("Comparar con otro PDF", "Compare with another PDF"),
          subtitle = s.tr("Detecta texto y diferencias visuales página por página", "Detect text & visual diffs page by page"),
          modifier = Modifier.testTag("btn_fase2_comparar"),
        ) {
          onDismiss()
          onOpenCompare()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        SheetActionRow(
          icon = Icons.Rounded.LayersClear,
          title = s.tr("Aplanar PDF (Flatten)", "Flatten PDF"),
          subtitle = s.tr("Fija firmas, sellos y formularios para impedir cambios", "Bake signatures, stamps & forms permanently"),
          modifier = Modifier.testTag("btn_fase2_aplanar"),
        ) {
          onDismiss()
          onFlattenPdf()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        SheetActionRow(
          icon = Icons.Rounded.AutoFixHigh,
          title = s.tr("Reparar PDF dañado", "Repair damaged PDF"),
          subtitle = s.tr("Reconstruye tabla xref, catálogo y páginas sobrevivientes", "Rebuild xref table, catalog & surviving pages"),
          modifier = Modifier.testTag("btn_fase2_reparar"),
        ) {
          onDismiss()
          onRepairPdf()
        }
      }

      // Grupo 2: División inteligente
      Phase2Card(title = s.tr("División inteligente", "Smart split")) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(1, 2, 5, 10).forEach { mb ->
            FilterChip(
              selected = maxSizeMb == mb,
              onClick = { maxSizeMb = mb },
              label = { Text("< $mb MB", maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.heightIn(min = 48.dp).testTag("chip_peso_${mb}mb"),
            )
          }
        }
        SheetActionRow(
          icon = Icons.AutoMirrored.Rounded.CallSplit,
          title = s.tr("Dividir por peso máximo (< $maxSizeMb MB)", "Split by max size (< $maxSizeMb MB)"),
          subtitle = s.tr("Ideal para portales de trámites y correos con límite", "Ideal for upload portals & email limits"),
          modifier = Modifier.testTag("btn_fase2_dividir_peso"),
        ) {
          onDismiss()
          onSplitByMaxSizeMb(maxSizeMb)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(1, 2, 5, 10).forEach { n ->
            FilterChip(
              selected = chunkPages == n,
              onClick = { chunkPages = n },
              label = { Text(s.tr("Cada $n pág.", "Every $n pg"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.heightIn(min = 48.dp).testTag("chip_cada_${n}p"),
            )
          }
        }
        SheetActionRow(
          icon = Icons.AutoMirrored.Rounded.CallSplit,
          title = s.tr("Dividir cada $chunkPages página(s)", "Split every $chunkPages page(s)"),
          subtitle = s.tr("Genera archivos consecutivos numerados", "Generates consecutive numbered files"),
          modifier = Modifier.testTag("btn_fase2_dividir_cada_n"),
        ) {
          onDismiss()
          onSplitEveryNPages(chunkPages)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        SheetActionRow(
          icon = Icons.AutoMirrored.Rounded.CallSplit,
          title = s.tr("Separar impares y pares", "Split odd & even pages"),
          subtitle = s.tr("Divide 1,3,5… y 2,4,6… en dos PDFs", "Splits 1,3,5… and 2,4,6… into two PDFs"),
          modifier = Modifier.testTag("btn_fase2_dividir_pares_impares"),
        ) {
          onDismiss()
          onSplitOddEven()
        }
      }

      // Grupo 3: Normalización e impresión profesional
      Phase2Card(title = s.tr("Normalización e impresión pro", "Normalization & pro print")) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PdfStandardPageSize.entries.forEach { sz ->
            FilterChip(
              selected = targetSize == sz,
              onClick = { targetSize = sz },
              label = {
                Text(
                  if (sz == PdfStandardPageSize.A4) "A4" else s.tr("Carta", "Letter"),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier.heightIn(min = 48.dp).testTag("chip_formato_${sz.name.lowercase()}"),
            )
          }
        }
        SheetActionRow(
          icon = Icons.Rounded.Straighten,
          title = s.tr("Normalizar todas las hojas a ${targetSize.labelEs}", "Normalize pages to ${targetSize.labelEn}"),
          subtitle = s.tr("Unifica tamaños mixtos centrando sin recortar", "Unifies mixed page sizes cleanly"),
          modifier = Modifier.testTag("btn_fase2_normalizar"),
        ) {
          onDismiss()
          onNormalizeSize(targetSize)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        SheetActionRow(
          icon = Icons.Rounded.GridView,
          title = s.tr("2 páginas por hoja (N-Up)", "2 pages per sheet (N-Up)"),
          subtitle = s.tr("Ahorra papel en lectura e impresión apaisada", "Saves paper in landscape layout"),
          modifier = Modifier.testTag("btn_fase2_nup_2"),
        ) {
          onDismiss()
          onImpose(PdfImpositionMode.N_UP_2, targetSize)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        SheetActionRow(
          icon = Icons.Rounded.GridView,
          title = s.tr("4 páginas por hoja (N-Up)", "4 pages per sheet (N-Up)"),
          subtitle = s.tr("Cuadrícula 2×2 compacta para apuntes y revisiones", "Compact 2×2 grid for handouts"),
          modifier = Modifier.testTag("btn_fase2_nup_4"),
        ) {
          onDismiss()
          onImpose(PdfImpositionMode.N_UP_4, targetSize)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        SheetActionRow(
          icon = Icons.Rounded.AutoStories,
          title = s.tr("Imposición de Folleto (Booklet)", "Booklet imposition"),
          subtitle = s.tr("Orden exacto para imprimir a doble cara y doblar", "Exact saddle-stitch spread ordering"),
          modifier = Modifier.testTag("btn_fase2_folleto"),
        ) {
          onDismiss()
          onImpose(PdfImpositionMode.BOOKLET, targetSize)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
        SheetActionRow(
          icon = Icons.Rounded.FilterBAndW,
          title = s.tr("Convertir a Escala de Grises", "Convert to Grayscale"),
          subtitle = s.tr("Elimina color para ahorrar tinta al imprimir", "Removes color to save printer ink"),
          modifier = Modifier.testTag("btn_fase2_grises"),
        ) {
          onDismiss()
          onConvertGrayscale()
        }
      }

      if (onOpenReviewTools != null || onOpenAcroForm != null || onOpenStampStudio != null || onExtractAllImages != null) {
        Phase2Card(title = s.tr("Revisión, formularios y sellos", "Review, forms & stamps")) {
          onOpenReviewTools?.let { act ->
            SheetActionRow(
              icon = Icons.Rounded.Draw,
              title = s.tr("Anotar y dibujar en PDF", "Annotate & draw on PDF"),
              subtitle = s.tr("Subrayado, tachado, notas adhesivas y trazo libre /Ink", "Underline, strikeout, sticky notes & freehand ink"),
              modifier = Modifier.testTag("btn_fase3_anotar"),
            ) {
              onDismiss()
              act()
            }
          }
          onOpenAcroForm?.let { act ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
            SheetActionRow(
              icon = Icons.Rounded.Description,
              title = s.tr("Rellenar formulario (AcroForm)", "Fill PDF form (AcroForm)"),
              subtitle = s.tr("Texto, casillas y listas con autorrelleno frecuente", "Text, checkboxes & choice autofill"),
              modifier = Modifier.testTag("btn_fase3_acroform"),
            ) {
              onDismiss()
              act()
            }
          }
          onOpenStampStudio?.let { act ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
            SheetActionRow(
              icon = Icons.Rounded.Approval,
              title = s.tr("Estudio de Sellos («Mis sellos»)", "Stamps Studio (My stamps)"),
              subtitle = s.tr("Quita el fondo blanco con umbral y reutiliza tus sellos", "Remove white background & reuse clean stamps"),
              modifier = Modifier.testTag("btn_fase3_sellos"),
            ) {
              onDismiss()
              act()
            }
          }
          onExtractAllImages?.let { act ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
            SheetActionRow(
              icon = Icons.Rounded.PermMedia,
              title = s.tr("Extraer todas las imágenes (ZIP)", "Extract all images (ZIP)"),
              subtitle = s.tr("Guarda todas las imágenes incrustadas del PDF", "Saves all embedded PDF images as a ZIP"),
              modifier = Modifier.testTag("btn_fase3_extraer_imagenes"),
            ) {
              onDismiss()
              act()
            }
          }
        }
      }

      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun Phase2Card(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(start = 4.dp),
    )
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) { content() }
    }
  }
}
