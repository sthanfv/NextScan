package com.nextscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.ScanFilterMode
import com.nextscan.app.domain.model.ScannedPageItem
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.LocalNextScanDisplay
import com.nextscan.app.ui.theme.NextScanMotion
import com.nextscan.app.ui.theme.nextScanGlass
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.rememberMotionPerformanceTier

/** Barra superior flotante sobre la cámara: volver, píldoras Lote/Auto/Libro, aviso y linterna. */
@Composable
fun ScannerTopFloatingBar(
  opticalAdvice: String,
  torchEnabled: Boolean,
  onBack: () -> Unit,
  onToggleTorch: () -> Unit,
  batchModeEnabled: Boolean = true,
  bookModeEnabled: Boolean = false,
  autoCaptureEnabled: Boolean = false,
  retakingPageNumber1Based: Int? = null,
  onToggleBatchMode: () -> Unit = {},
  onToggleBookMode: () -> Unit = {},
  onToggleAutoCapture: () -> Unit = {},
  onCancelRetake: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val display = LocalNextScanDisplay.current
  val motionTier = rememberMotionPerformanceTier()
  val scannerGlassTier = if (LocalGlassTier.current == GlassTier.FLAT) GlassTier.FLAT else GlassTier.LITE
  val topScrim = remember { Brush.verticalGradient(listOf(Color(0xC8000000), Color.Transparent)) }
  var lastRetakePage by remember { mutableIntStateOf(1) }
  var lastAdvice by remember { mutableStateOf("") }
  if (retakingPageNumber1Based != null) lastRetakePage = retakingPageNumber1Based
  if (opticalAdvice.isNotBlank()) lastAdvice = opticalAdvice
  Column(
    modifier =
      modifier.fillMaxWidth().background(topScrim).statusBarsPadding()
        .padding(horizontal = if (display.useUltraCompactChrome) 6.dp else 10.dp, vertical = if (display.isShortHeight) 4.dp else 8.dp),
    verticalArrangement = Arrangement.spacedBy(if (display.isShortHeight) 4.dp else 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(modifier = Modifier.nextScanGlass(shape = CircleShape, overrideTier = scannerGlassTier, forceDark = true)) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("btn_volver_documentos")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.tr("Volver a Documentos", "Back to Documents"), tint = Color.White)
        }
      }
      Row(
        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ScannerModePill(
          label = if (batchModeEnabled) s.tr("Lote", "Batch") else s.tr("1 pág.", "1 p."),
          active = batchModeEnabled, activeColor = MaterialTheme.colorScheme.primary,
          activeContentColor = MaterialTheme.colorScheme.onPrimary,
          icon = Icons.Rounded.BurstMode, testTag = "chip_modo_lote", onClick = onToggleBatchMode,
        )
        ScannerModePill(
          label = "Auto", active = autoCaptureEnabled, activeColor = MaterialTheme.colorScheme.secondary,
          activeContentColor = MaterialTheme.colorScheme.onSecondary,
          icon = Icons.Rounded.AutoAwesome, testTag = "chip_autocaptura", onClick = onToggleAutoCapture,
        )
        ScannerModePill(
          label = s.tr("Libro", "Book"), active = bookModeEnabled, activeColor = MaterialTheme.colorScheme.tertiary,
          activeContentColor = MaterialTheme.colorScheme.onTertiary,
          icon = Icons.AutoMirrored.Rounded.MenuBook, testTag = "chip_modo_libro", onClick = onToggleBookMode,
        )
      }
      Box(modifier = Modifier.nextScanGlass(shape = CircleShape, overrideTier = scannerGlassTier, forceDark = true)) {
        ThemeModeQuickToggleButton(testTag = "btn_tema_escaner", tint = Color.White)
      }
      Box(modifier = Modifier.nextScanGlass(shape = CircleShape, overrideTier = scannerGlassTier, forceDark = true)) {
        IconButton(onClick = onToggleTorch, modifier = Modifier.testTag("btn_linterna_escaner")) {
          Icon(
            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
            contentDescription = s.tr("Linterna", "Flashlight"),
            tint = if (torchEnabled) Color(0xFFFACC15) else Color.White,
          )
        }
      }
    }

    val bannerState = if (retakingPageNumber1Based != null) 2 else if (opticalAdvice.isNotBlank()) 1 else 0
    AnimatedContent(
      targetState = bannerState,
      transitionSpec = { NextScanMotion.sharedAxisYTransform(targetState > initialState, performanceTier = motionTier, useSizeTransform = false) },
      label = "transicion_banner_escaner",
    ) { stateKey ->
      when (stateKey) {
        2 -> Surface(
          shape = RoundedCornerShape(50), color = Color(0xE6D97706),
          modifier = Modifier.padding(horizontal = 8.dp).testTag("banner_retomar_pagina"),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)) {
            val retakeText = s.tr("Retomando página $lastRetakePage · Captura para reemplazar", "Retaking page $lastRetakePage · Capture to replace")
            AdaptiveSingleLineText(
              retakeText, style = MaterialTheme.typography.labelSmall, color = Color.White,
              fontWeight = FontWeight.SemiBold, minFontSize = 9.sp, modifier = Modifier.weight(1f, fill = false),
            )
            IconButton(onClick = onCancelRetake, modifier = Modifier.testTag("btn_cancelar_retoma")) {
              Icon(Icons.Rounded.Close, s.tr("Cancelar retoma", "Cancel retake"), tint = Color.White, modifier = Modifier.size(18.dp))
            }
          }
        }
        1 -> Box(
          modifier = Modifier.padding(horizontal = 8.dp)
            .nextScanGlass(shape = RoundedCornerShape(50), overrideTier = scannerGlassTier, forceDark = true),
        ) {
          AdaptiveSingleLineText(
            lastAdvice, style = MaterialTheme.typography.labelSmall, color = Color.White,
            minFontSize = 9.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun ScannerModePill(
  label: String,
  active: Boolean,
  activeColor: Color,
  activeContentColor: Color,
  icon: ImageVector,
  testTag: String,
  onClick: () -> Unit,
) {
  val pillShape = remember { RoundedCornerShape(50) }
  val scannerGlassTier = if (LocalGlassTier.current == GlassTier.FLAT) GlassTier.FLAT else GlassTier.LITE
  val contentTint = if (active) activeContentColor else Color.White
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.heightIn(min = 48.dp).clip(pillShape).toggleable(value = active, role = Role.Checkbox, onValueChange = { onClick() }).testTag(testTag),
  ) {
    Row(
      modifier =
        Modifier
          .then(
            if (active) Modifier.clip(pillShape).background(activeColor, pillShape)
            else Modifier.nextScanGlass(shape = pillShape, overrideTier = scannerGlassTier, forceDark = true),
          )
          .padding(horizontal = 10.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(icon, contentDescription = null, tint = contentTint, modifier = Modifier.size(14.dp))
      AdaptiveSingleLineText(
        text = label, style = MaterialTheme.typography.labelSmall, color = contentTint,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, minFontSize = 9.sp,
      )
    }
  }
}

/** Panel inferior flotante del escáner: tira viva del lote, chips accesibles `≥ 48 dp` y obturador. */
@Composable
fun ScannerBottomControlBar(
  activeFilter: ScanFilterMode,
  scannedPages: List<ScannedPageItem>,
  pendingCaptures: Int,
  lastThumb: Bitmap?,
  hasCameraPermission: Boolean,
  canCaptureNow: Boolean,
  isBusy: Boolean,
  isWideLayout: Boolean,
  thumbnailLoader: PdfThumbnailLoader,
  onSelectFilter: (ScanFilterMode) -> Unit,
  onImportFromGallery: () -> Unit,
  onCaptureClick: () -> Unit,
  onInspectPage: (String) -> Unit,
  onOpenBatchReview: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val s = nextScanStrings()
  val motionTier = rememberMotionPerformanceTier()
  val scannerGlassTier = if (LocalGlassTier.current == GlassTier.FLAT) GlassTier.FLAT else GlassTier.LITE
  val chipShape = remember { RoundedCornerShape(50) }
  val bottomScrim = remember { Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000), Color(0xF5000000))) }
  val scannedCount = scannedPages.size
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .background(bottomScrim)
        .navigationBarsPadding()
        .padding(top = 14.dp, bottom = if (isWideLayout) 14.dp else 16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    ScannerLiveBatchFilmstrip(
      scannedPages = scannedPages,
      pendingCaptures = pendingCaptures,
      thumbnailLoader = thumbnailLoader,
      onInspectPage = onInspectPage,
      onOpenBatchReview = onOpenBatchReview,
    )

    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(ScanFilterMode.entries.size) { i ->
        val mode = ScanFilterMode.entries[i]
        val selected = activeFilter == mode
        val filterLabel = when {
          !s.isEnglish -> mode.label
          mode == ScanFilterMode.MODO_LENTE_DIFICIL -> "Pro Enhance"
          mode == ScanFilterMode.DOCUMENTO_BLANCO_NEGRO -> "Black & White"
          mode == ScanFilterMode.ESCALA_GRISES -> "Grayscale"
          else -> mode.label
        }
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(chipShape)
            .selectable(selected = selected, role = Role.RadioButton) { onSelectFilter(mode) }
            .testTag("chip_filtro_${mode.name.lowercase()}"),
        ) {
          Box(
            modifier =
              if (selected) Modifier.clip(chipShape).background(MaterialTheme.colorScheme.primary, chipShape)
              else Modifier.nextScanGlass(shape = chipShape, overrideTier = scannerGlassTier, forceDark = true),
          ) {
            AdaptiveSingleLineText(
              text = filterLabel, style = MaterialTheme.typography.labelMedium,
              color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
              minFontSize = 9.5.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }
      }
    }

    val display = LocalNextScanDisplay.current
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = if (display.useUltraCompactChrome) 18.dp else 28.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(52.dp).nextScanGlass(shape = CircleShape, overrideTier = scannerGlassTier, forceDark = true),
      ) {
        IconButton(onClick = onImportFromGallery, enabled = !isBusy, modifier = Modifier.testTag("btn_galeria_escaner")) {
          Icon(Icons.Rounded.PhotoLibrary, contentDescription = s.tr("Importar de galería", "Import from gallery"), tint = Color.White)
        }
      }

      val captureLabel = s.tr("Capturar página", "Capture page")
      Box(
        modifier =
          Modifier
            .size(76.dp)
            .clip(CircleShape)
            .border(3.dp, Color.White, CircleShape)
            .padding(6.dp)
            .clip(CircleShape)
            .background(if (!canCaptureNow || !hasCameraPermission) Color.White.copy(alpha = 0.45f) else Color.White)
            .semantics { contentDescription = captureLabel }
            .clickable(enabled = canCaptureNow && hasCameraPermission, onClickLabel = captureLabel, role = Role.Button, onClick = onCaptureClick)
            .testTag("btn_capturar_camara"),
      )

      AnimatedContent(
        targetState = scannedCount > 0 || pendingCaptures > 0,
        transitionSpec = { NextScanMotion.sharedAxisZTransform(targetState, performanceTier = motionTier, clipContent = false, useSizeTransform = false) },
        label = "transicion_boton_lote",
      ) { hasPages ->
        if (!hasPages) {
          Box(modifier = Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            Text("0", color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
          }
        } else {
          BatchReviewThumbButton(scannedCount, pendingCaptures, lastThumb, onOpenBatchReview)
        }
      }
    }
  }
}

@Composable
private fun BatchReviewThumbButton(scannedCount: Int, pendingCaptures: Int, lastThumb: Bitmap?, onClick: () -> Unit) {
  val s = nextScanStrings()
  val thumbShape = remember { RoundedCornerShape(12.dp) }
  val total = scannedCount + pendingCaptures
  val batchDesc = s.tr("Revisar y guardar lote de $total páginas", "Review and save batch of $total pages")
  Box(
    modifier = Modifier
      .size(54.dp)
      .clip(thumbShape)
      .background(Color.White)
      .border(2.dp, MaterialTheme.colorScheme.primary, thumbShape)
      .semantics { contentDescription = batchDesc }
      .clickable(enabled = scannedCount > 0, onClickLabel = batchDesc, role = Role.Button, onClick = onClick)
      .testTag("btn_revisar_lote"),
    contentAlignment = Alignment.Center,
  ) {
    lastThumb?.let { bmp ->
      val imgDesc = s.tr("Revisar lote de $scannedCount páginas", "Review batch of $scannedCount pages")
      Image(bmp.asImageBitmap(), imgDesc, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Text("$total", color = MaterialTheme.colorScheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
      }
    }
    Surface(
      shape = RoundedCornerShape(topStart = 6.dp),
      color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
      modifier = Modifier.align(Alignment.BottomEnd),
    ) {
      Icon(Icons.Rounded.Check, s.tr("Guardar lote", "Save batch"), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
    }
  }
}
