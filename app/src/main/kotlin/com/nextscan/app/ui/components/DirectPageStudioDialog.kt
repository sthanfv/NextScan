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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.data.fonts.PdfFontCatalogManager
import com.nextscan.app.data.fonts.SecureGoogleFontGateway
import com.nextscan.app.data.ocr.DocumentSmartDiagnosis
import com.nextscan.app.data.ocr.PageLayoutAnalyzer
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.DetectedPdfTextLine
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfRichTextBoxSpec
import kotlinx.coroutines.launch

/**
 * Estudio Directo sobre la Página (`v1.12.0` — estándar oficial Material 3 Document Editor):
 * - **85 % del espacio dedicado a la hoja** con pellizco de zoom (`1×..3.5×`) y doble toque.
 * - **Diagnóstico automático al abrir:** detecta y preselecciona la fuente y tamaño dominantes del
 *   PDF desde el primer segundo, avisando si la fuente original puede descargarse.
 * - **Cero barras horizontales cortadas y cero formulario gigante fijo:** el texto se edita en una
 *   burbuja bajo demanda y todas las opciones tipográficas viven en el panel ordenado **`Aa Estilo`**.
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
  var userManuallyPickedStyle by remember(page) { mutableStateOf(false) }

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
  var heightNorm by remember { mutableFloatStateOf(0.030f) }
  var showLineGuides by remember { mutableStateOf(true) }
  var showTextBubble by remember { mutableStateOf(false) }
  var showStyleSheet by remember { mutableStateOf(false) }
  var showAddFontDialog by remember { mutableStateOf(false) }

  val pageBmp by produceState<Bitmap?>(initialValue = null, document.filePath, page, document.updatedAtMs) {
    value = thumbnailLoader.loadPdfPageThumbnail(document.filePath, page - 1, document.updatedAtMs, targetWidthPx = 1360)
  }

  val detectedLines by produceState<List<DetectedPdfTextLine>>(
    initialValue = emptyList(),
    document.filePath,
    page,
    pageBmp,
  ) {
    value = layoutAnalyzer?.detectEditableLines(document.filePath, page, pageBmp).orEmpty()
  }

  val smartProfile =
    remember(document, detectedLines, availableFonts) {
      if (detectedLines.isEmpty()) null
      else DocumentSmartDiagnosis.analyzePage(document, detectedLines, isDigitalLayer = true, fontCatalog = fontCatalog)
    }

  // Preconfiguración inteligente apenas carga la hoja (antes siquiera de tocar un renglón)
  LaunchedEffect(smartProfile) {
    val prof = smartProfile ?: return@LaunchedEffect
    if (!userManuallyPickedStyle) {
      selectedFont = prof.matchedFont
      fontSizePt = prof.dominantFontSizePt
      missingExternalFont = prof.missingExternalFont
    }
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
            userManuallyPickedStyle = true
            onNotice("Fuente «${desc.displayName}» verificada y activada.", false)
          },
          onFailure = { e -> onNotice(e.message ?: "Archivo de fuente inválido.", true) },
        )
      }
    }
  }

  val triggerFontDownload: (String) -> Unit = { fam ->
    isDownloadingFont = true
    scope.launch {
      fontGateway.downloadAndVerifyFontFamily(fam, selectedFont.familyClass).fold(
        onSuccess = { desc ->
          availableFonts = fontCatalog.listAvailableFonts()
          selectedFont = desc
          missingExternalFont = null
          userManuallyPickedStyle = true
          onNotice("Fuente «${desc.displayName}» descargada y verificada.", false)
        },
        onFailure = { e -> onNotice(e.message ?: "No se pudo descargar la fuente.", true) },
      )
      isDownloadingFont = false
    }
  }

  val composeFontFamily = remember(selectedFont, isBold) { fontCatalog.loadComposeFontFamily(selectedFont, isBold) }
  val effectiveCoverRgb = if (useSampledPaper) sampledPaperRgb else 0xFFFFFF

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(),
      color = MaterialTheme.colorScheme.background,
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Cabecera compacta de 1 sola línea (cero saltos feos de título)
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar estudio") }
          Text(
            text = document.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          if (detectedLines.isNotEmpty()) {
            FilterChip(
              selected = showLineGuides,
              onClick = { showLineGuides = !showLineGuides },
              label = { Text("Guías (${detectedLines.size})") },
              modifier = Modifier.testTag("chip_guias_renglones"),
            )
          }
          PageStepper(page = page, total = document.pageCount, onChange = { page = it })
        }

        SmartFontDiagnosisBanner(
          smartProfile = smartProfile,
          activeFont = selectedFont,
          activeFontSizePt = fontSizePt,
          missingExternalFont = missingExternalFont,
          isDownloadingFont = isDownloadingFont,
          onDownloadMissingFont = triggerFontDownload,
        )

        // Hoja protagonista (~85 % de la altura) con pellizco de zoom y Tap-to-Edit exacto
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
            userManuallyPickedStyle = true
            posX = (ln.xNorm - 0.002f).coerceAtLeast(0.003f)
            posY = (ln.yNorm - 0.002f).coerceAtLeast(0.003f)
            widthNorm = (ln.widthNorm + 0.006f).coerceIn(0.04f, (0.995f - posX).coerceAtLeast(0.04f))
            heightNorm = (ln.heightNorm + 0.004f).coerceIn(0.014f, (0.94f - posY).coerceAtLeast(0.014f))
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
          onTapActiveBox = { showTextBubble = true },
          onMoveNorm = { dxN, dyN ->
            posX = (posX + dxN).coerceIn(0.003f, (0.995f - widthNorm).coerceAtLeast(0.003f))
            posY = (posY + dyN).coerceIn(0.003f, (0.995f - heightNorm).coerceAtLeast(0.003f))
          },
          onResizeNorm = { dwN, dhN ->
            widthNorm = (widthNorm + dwN).coerceIn(0.03f, (0.995f - posX).coerceAtLeast(0.03f))
            heightNorm = (heightNorm + dhN).coerceIn(0.012f, (0.94f - posY).coerceAtLeast(0.012f))
          },
          modifier = Modifier.weight(1f),
        )

        DirectStudioBottomBar(
          hasText = text.isNotBlank(),
          coverBackground = coverBg,
          fontSizePt = fontSizePt,
          isDownloadingFont = isDownloadingFont,
          onOpenTextBubble = { showTextBubble = true },
          onOpenStyleSheet = { showStyleSheet = true },
          onConfirmApply = {
            scope.launch {
              val ttfBytes = if (text.isNotBlank()) fontCatalog.loadFontBytesForPdf(selectedFont, isBold) else null
              onConfirm(
                PdfRichTextBoxSpec(
                  page1Based = page, xNorm = posX, yNorm = posY, widthNorm = widthNorm, heightNorm = heightNorm,
                  fontSizePt = fontSizePt, lineSpacingMult = lineSpacingMult,
                  charSpacingPt = charSpacingPt, wordSpacingPt = wordSpacingPt,
                  textRgb = textRgb, coverBackground = coverBg, coverRgb = effectiveCoverRgb,
                  familyClass = selectedFont.familyClass, isBold = isBold, isItalic = isItalic,
                  customTtfBytes = ttfBytes, text = text,
                ),
              )
            }
          },
        )
      }
    }
  }

  if (showTextBubble) {
    FloatingInlineTextEditorDialog(
      initialText = text,
      coverBackground = coverBg,
      onDismiss = { showTextBubble = false },
      onApplyText = { updated ->
        text = updated
        showTextBubble = false
      },
    )
  }

  if (showStyleSheet) {
    DirectStudioStyleBottomSheet(
      availableFonts = availableFonts,
      selectedFont = selectedFont,
      fontSizePt = fontSizePt,
      isBold = isBold,
      isItalic = isItalic,
      lineSpacingMult = lineSpacingMult,
      textRgb = textRgb,
      detectedInkRgb = detectedInkRgb,
      coverBackground = coverBg,
      useSampledPaperColor = useSampledPaper,
      onSelectFont = {
        userManuallyPickedStyle = true
        selectedFont = it
      },
      onOpenAddFontDialog = {
        showStyleSheet = false
        showAddFontDialog = true
      },
      onChangeFontSizePt = {
        userManuallyPickedStyle = true
        fontSizePt = it
      },
      onToggleBold = {
        userManuallyPickedStyle = true
        isBold = !isBold
      },
      onToggleItalic = {
        userManuallyPickedStyle = true
        isItalic = !isItalic
      },
      onSelectLineSpacing = { lineSpacingMult = it },
      onSelectTextRgb = { textRgb = it },
      onToggleCoverBackground = { coverBg = it },
      onToggleUseSampledPaper = { useSampledPaper = it },
      onApplyBoxPreset = { pw, ph ->
        widthNorm = pw.coerceAtMost((0.995f - posX).coerceAtLeast(0.05f))
        heightNorm = ph.coerceAtMost((0.94f - posY).coerceAtLeast(0.015f))
      },
      onDismiss = { showStyleSheet = false },
    )
  }

  if (showAddFontDialog) {
    AddFontChoiceDialog(
      initialQuery = missingExternalFont.orEmpty(),
      onDismiss = { showAddFontDialog = false },
      onImportLocalFile = {
        showAddFontDialog = false
        onSystemPickerLaunching()
        runCatching { importFontLauncher.launch(arrayOf("font/*", "application/x-font-ttf", "*/*")) }
          .onFailure { onNotice("No se pudo abrir el selector de archivos.", true) }
      },
      onDownloadFromGoogleFonts = { fam ->
        showAddFontDialog = false
        triggerFontDownload(fam)
      },
    )
  }
}
