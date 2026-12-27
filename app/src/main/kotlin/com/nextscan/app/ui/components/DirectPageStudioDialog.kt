package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import kotlinx.coroutines.launch

/**
 * Estudio Directo de Página (`v1.11.0`):
 * - **Tap-to-Edit real:** detecta los renglones de la hoja (digitales o escaneados) con su fuente,
 *   tamaño en `pt`, interlineado, espaciado y color del papel; al tocar cualquier renglón, copia su
 *   geometría y estilo para editarlo encima.
 * - **Corrector elástico redimensionable (`⤡`):** se estira libremente en ancho y alto, permitiendo
 *   aplicar **solo corrector** (sin texto) o **párrafos multilínea** con manija desplazada y lupa HD.
 */
@Composable
fun DirectPageStudioDialog(
  document: PdfDocumentEntry,
  initialPage1Based: Int,
  thumbnailLoader: PdfThumbnailLoader,
  fontCatalog: PdfFontCatalogManager,
  fontGateway: SecureGoogleFontGateway,
  layoutAnalyzer: PageLayoutAnalyzer? = null,
  onSystemPickerLaunching: () -> Unit = {},
  onNotice: (String, Boolean) -> Unit = { _, _ -> },
  onDismiss: () -> Unit,
  onConfirm: (PdfRichTextBoxSpec) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var page by remember { mutableIntStateOf(initialPage1Based.coerceIn(1, document.pageCount.coerceAtLeast(1))) }
  var availableFonts by remember { mutableStateOf(fontCatalog.listAvailableFonts()) }
  var selectedFont by remember { mutableStateOf(availableFonts.first()) }
  var missingExternalFont by remember { mutableStateOf<String?>(null) }
  var isDownloadingFont by remember { mutableStateOf(false) }

  var text by remember { mutableStateOf("") }
  var coverBg by remember { mutableStateOf(true) }
  var useSampledPaper by remember { mutableStateOf(true) }
  var sampledPaperRgb by remember { mutableIntStateOf(0xFFFFFF) }
  var detectedInkRgb by remember { mutableIntStateOf(0x111114) }
  var textRgb by remember { mutableIntStateOf(0x111114) }

  var fontSizePt by remember { mutableFloatStateOf(11.5f) }
  var lineSpacingMult by remember { mutableFloatStateOf(1.22f) }
  var charSpacingPt by remember { mutableFloatStateOf(0f) }
  var wordSpacingPt by remember { mutableFloatStateOf(0f) }
  var isBold by remember { mutableStateOf(false) }
  var isItalic by remember { mutableStateOf(false) }

  var posX by remember { mutableFloatStateOf(0.12f) }
  var posY by remember { mutableFloatStateOf(0.26f) }
  var widthNorm by remember { mutableFloatStateOf(0.64f) }
  var heightNorm by remember { mutableFloatStateOf(0.032f) }
  var showLineGuides by remember { mutableStateOf(true) }

  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, page, document.updatedAtMs) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 1280)
  }

  val detectedLines by produceState<List<DetectedPdfTextLine>>(
    initialValue = emptyList(),
    document.filePath,
    page,
    pageBmp,
  ) {
    value = layoutAnalyzer?.detectEditableLines(document.filePath, page, pageBmp).orEmpty()
  }

  LaunchedEffect(pageBmp, posX, posY, widthNorm, heightNorm) {
    sampledPaperRgb = PageLayoutAnalyzer.samplePaperBackgroundRgb(pageBmp, posX, posY, widthNorm, heightNorm)
  }

  val importFontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      scope.launch {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null) { onNotice("No se pudo leer el archivo de fuente.", true); return@launch }
        fontCatalog.registerVerifiedFont(bytes).fold(
          onSuccess = { desc ->
            availableFonts = fontCatalog.listAvailableFonts()
            selectedFont = desc
            missingExternalFont = null
            onNotice("Fuente «${desc.displayName}» verificada y activada.", false)
          },
          onFailure = { e -> onNotice(e.message ?: "Archivo de fuente inválido.", true) },
        )
      }
    }
  }

  val composeFontFamily = remember(selectedFont, isBold) { fontCatalog.loadComposeFontFamily(selectedFont, isBold) }
  val effectiveCoverRgb = if (useSampledPaper) sampledPaperRgb else 0xFFFFFF

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(),
      color = MaterialTheme.colorScheme.background,
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar estudio") }
          Column(modifier = Modifier.weight(1f)) {
            Text("Editar sobre la página", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              text =
                if (detectedLines.isNotEmpty()) "Toca cualquier renglón del PDF para copiar su fuente y tamaño"
                else "Estira el recuadro para tapar con corrector o escribir encima",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
            )
          }
          if (detectedLines.isNotEmpty()) {
            FilterChip(
              selected = showLineGuides,
              onClick = { showLineGuides = !showLineGuides },
              label = { Text("Renglones (${detectedLines.size})") },
              modifier = Modifier.padding(end = 4.dp).testTag("chip_guias_renglones"),
            )
          }
          PageStepper(page = page, total = document.pageCount, onChange = { page = it })
        }

        OutlinedTextField(
          value = text,
          onValueChange = { text = it.take(1800) },
          maxLines = 3,
          label = {
            Text(
              if (coverBg) "Texto nuevo (o déjalo vacío para aplicar solo corrector)"
              else "Texto a escribir sobre la página",
            )
          },
          modifier = Modifier.fillMaxWidth().testTag("input_texto_pdf"),
        )

        DirectStudioTypographyBar(
          availableFonts = availableFonts,
          selectedFont = selectedFont,
          missingExternalFont = missingExternalFont,
          isDownloadingFont = isDownloadingFont,
          fontSizePt = fontSizePt,
          isBold = isBold,
          isItalic = isItalic,
          lineSpacingMult = lineSpacingMult,
          textRgb = textRgb,
          detectedInkRgb = detectedInkRgb,
          coverBackground = coverBg,
          useSampledPaperColor = useSampledPaper,
          onSelectFont = { selectedFont = it },
          onRequestGoogleFontDownload = { fam ->
            isDownloadingFont = true
            scope.launch {
              fontGateway.downloadAndVerifyFontFamily(fam, selectedFont.familyClass).fold(
                onSuccess = { desc ->
                  availableFonts = fontCatalog.listAvailableFonts()
                  selectedFont = desc
                  missingExternalFont = null
                  onNotice("Fuente «${desc.displayName}» descargada y verificada.", false)
                },
                onFailure = { e -> onNotice(e.message ?: "No se pudo descargar la fuente.", true) },
              )
              isDownloadingFont = false
            }
          },
          onRequestLocalFontImport = {
            onSystemPickerLaunching()
            runCatching { importFontLauncher.launch(arrayOf("font/*", "application/x-font-ttf", "*/*")) }
              .onFailure { onNotice("No se pudo abrir el selector de archivos.", true) }
          },
          onChangeFontSizePt = { fontSizePt = it },
          onToggleBold = { isBold = !isBold },
          onToggleItalic = { isItalic = !isItalic },
          onSelectLineSpacing = { lineSpacingMult = it },
          onSelectTextRgb = { textRgb = it },
          onToggleCoverBackground = { coverBg = it },
          onToggleUseSampledPaper = { useSampledPaper = it },
          onApplyBoxPreset = { pw, ph ->
            widthNorm = pw.coerceAtMost((0.99f - posX).coerceAtLeast(0.05f))
            heightNorm = ph.coerceAtMost((0.92f - posY).coerceAtLeast(0.015f))
          },
        )

        DirectPageInteractiveCanvas(
          pageNumber = page,
          pageBmp = pageBmp,
          detectedLines = detectedLines,
          showLineGuides = showLineGuides,
          posX = posX,
          posY = posY,
          widthNorm = widthNorm,
          heightNorm = heightNorm,
          text = text,
          coverBg = coverBg,
          effectiveCoverRgb = effectiveCoverRgb,
          textRgb = textRgb,
          composeFontFamily = composeFontFamily,
          fontSizePt = fontSizePt,
          lineSpacingMult = lineSpacingMult,
          isBold = isBold,
          isItalic = isItalic,
          onSelectDetectedLine = { ln ->
            posX = (ln.xNorm - 0.003f).coerceAtLeast(0.004f)
            posY = (ln.yNorm - 0.002f).coerceAtLeast(0.004f)
            widthNorm = (ln.widthNorm + 0.010f).coerceIn(0.04f, (0.99f - posX).coerceAtLeast(0.04f))
            heightNorm = (ln.heightNorm + 0.005f).coerceIn(0.014f, (0.92f - posY).coerceAtLeast(0.014f))
            text = ln.text
            fontSizePt = ln.fontSizePt
            lineSpacingMult = ln.lineSpacingMultiplier
            charSpacingPt = ln.charSpacingPt
            wordSpacingPt = ln.wordSpacingPt
            isBold = ln.isBold
            isItalic = ln.isItalic
            detectedInkRgb = ln.colorRgb
            textRgb = ln.colorRgb
            coverBg = true
            val (matched, missing) = fontCatalog.matchDetectedPdfFont(ln.fontFamily, ln.familyClass)
            selectedFont = matched
            missingExternalFont = missing
          },
          onMoveNorm = { dxN, dyN ->
            posX = (posX + dxN).coerceIn(0.005f, (0.99f - widthNorm).coerceAtLeast(0.005f))
            posY = (posY + dyN).coerceIn(0.005f, (0.99f - heightNorm).coerceAtLeast(0.005f))
          },
          onResizeNorm = { dwN, dhN ->
            widthNorm = (widthNorm + dwN).coerceIn(0.03f, (0.99f - posX).coerceAtLeast(0.03f))
            heightNorm = (heightNorm + dhN).coerceIn(0.012f, (0.92f - posY).coerceAtLeast(0.012f))
          },
          modifier = Modifier.weight(1f),
        )

        val canApply = coverBg || text.isNotBlank()
        Button(
          enabled = canApply && !isDownloadingFont,
          onClick = {
            scope.launch {
              val ttfBytes = if (text.isNotBlank()) fontCatalog.loadFontBytesForPdf(selectedFont, isBold) else null
              onConfirm(
                PdfRichTextBoxSpec(
                  page1Based = page,
                  xNorm = posX,
                  yNorm = posY,
                  widthNorm = widthNorm,
                  heightNorm = heightNorm,
                  fontSizePt = fontSizePt,
                  lineSpacingMult = lineSpacingMult,
                  charSpacingPt = charSpacingPt,
                  wordSpacingPt = wordSpacingPt,
                  textRgb = textRgb,
                  coverBackground = coverBg,
                  coverRgb = effectiveCoverRgb,
                  familyClass = selectedFont.familyClass,
                  isBold = isBold,
                  isItalic = isItalic,
                  customTtfBytes = ttfBytes,
                  text = text,
                ),
              )
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("btn_aplicar_texto_pdf"),
        ) {
          Text(
            if (text.isBlank() && coverBg) "Aplicar parche corrector en página $page"
            else "Aplicar edición en página $page",
          )
        }
      }
    }
  }
}
