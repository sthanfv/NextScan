package com.nextscan.app.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.core.runCancelSafeCatching
import com.nextscan.app.data.pdf.PdfThumbnailLoader
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.PdfSignaturePlacement
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.tr
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val INK_BLACK = Color(0xFF0F172A)
private val INK_BLUE = Color(0xFF1D4ED8)
internal const val MAX_SIGNATURE_PHOTO_BYTES = 12 * 1024 * 1024

/**
 * Diálogo de firma manuscrita caligráfica HD (curvas Bézier suaves) con soporte de importación
 * de foto en papel blanco (plan B si falla el táctil) y colocación precisa sin tapar con el dedo.
 */
@Composable
fun SignaturePadDialog(
  document: PdfDocumentEntry,
  savedSignaturePng: ByteArray?,
  thumbnailLoader: PdfThumbnailLoader,
  onDismiss: () -> Unit,
  onConfirmStamp: (ByteArray, PdfSignaturePlacement) -> Unit,
  onSystemPickerLaunching: () -> Unit = {},
) {
  val context = LocalContext.current
  val s = nextScanStrings()
  val scope = rememberCoroutineScope()
  var step by remember { mutableIntStateOf(0) }
  val strokes = remember { mutableStateListOf<List<Offset>>() }
  var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
  var canvasSize by remember { mutableStateOf(IntSize(640, 260)) }
  var inkColor by remember { mutableStateOf(INK_BLACK) }
  var includeDate by remember { mutableStateOf(true) }
  var signatureDateTime by remember { mutableStateOf(TactileDateTimeSelection.now(includeTime = false)) }
  var showDatePickerSheet by remember { mutableStateOf(false) }
  var activeSignaturePng by remember { mutableStateOf<ByteArray?>(null) }
  var photoError by remember { mutableStateOf<String?>(null) }
  var isImportingPhoto by remember { mutableStateOf(false) }
  var isAdvancingStep by remember { mutableStateOf(false) }

  var targetPage by remember(document.pageCount) { mutableIntStateOf(1) }
  var posX by remember { mutableFloatStateOf(0.54f) }
  var posY by remember { mutableFloatStateOf(0.76f) }
  var sigWidth by remember { mutableFloatStateOf(0.34f) }

  val formattedDate = signatureDateTime.formatCompact()
  val todayText = tr("Firmado $formattedDate", "Signed $formattedDate")

  val handlePickedSignatureUri: (android.net.Uri?) -> Unit = { uri ->
    if (uri != null && !isImportingPhoto) {
      isImportingPhoto = true
      scope.launch {
        try {
          val result =
            withContext(Dispatchers.IO) {
              runCancelSafeCatching {
                DocumentSecurityValidator.validateIncomingUris(context, listOf(uri), maxCount = 1).getOrThrow()
                val rawBytes =
                  context.contentResolver.openInputStream(uri)?.let { stream ->
                    DocumentSecurityValidator.readStreamBounded(
                      input = stream,
                      maxBytes = MAX_SIGNATURE_PHOTO_BYTES,
                      overflowMessage = s.tr("La foto de firma supera el límite seguro de 12 MB.", "Signature photo exceeds the 12 MB limit."),
                    )
                  } ?: throw IllegalArgumentException(s.tr("No se pudo leer la imagen seleccionada.", "Could not read selected image."))
                DocumentSecurityValidator.validateImageBytes(rawBytes, maxBytes = MAX_SIGNATURE_PHOTO_BYTES).getOrThrow()
                SignatureInkProcessor.extractSignaturePngFromPhoto(rawBytes, inkColor.toArgb()).getOrThrow()
              }
            }
          result.fold(
            onSuccess = { png ->
              photoError = null
              activeSignaturePng = png
              step = 1
            },
            onFailure = { err -> photoError = err.message ?: s.tr("No se pudo extraer la firma de la imagen.", "Could not extract signature from image.") },
          )
        } finally {
          isImportingPhoto = false
        }
      }
    }
  }

  val pickPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), handlePickedSignatureUri)
  val pickPhotoFallback = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), handlePickedSignatureUri)

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = MaterialTheme.colorScheme.background) {
      Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar firma", "Close signature"))
          }
          Text(
            text =
              if (step == 0) tr("Paso 1: Crear o importar tu firma", "Step 1: Create or import your signature")
              else tr("Paso 2: Ubicar firma sobre la hoja", "Step 2: Position signature on page"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
          )
        }

        if (step == 0) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilterChip(
              selected = inkColor == INK_BLACK, onClick = { inkColor = INK_BLACK },
              label = { Text(tr("Tinta negra", "Black ink"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
            FilterChip(
              selected = inkColor == INK_BLUE, onClick = { inkColor = INK_BLUE },
              label = { Text(tr("Tinta azul", "Blue ink"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
            if (strokes.isNotEmpty()) {
              IconButton(onClick = { strokes.removeAt(strokes.lastIndex) }) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = tr("Deshacer último trazo", "Undo last stroke"))
              }
            }
          }

          Surface(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(225.dp)
                .onSizeChanged { canvasSize = it },
            shape = MaterialTheme.shapes.medium,
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Canvas(
              modifier =
                Modifier
                  .fillMaxSize()
                  .pointerInput(Unit) {
                    detectDragGestures(
                      onDragStart = { start -> currentStroke = listOf(start) },
                      onDrag = { change, _ ->
                        change.consume()
                        val last = currentStroke.lastOrNull()
                        if (last == null || hypot(change.position.x - last.x, change.position.y - last.y) >= 1.8f) {
                          currentStroke = currentStroke + change.position
                        }
                      },
                      onDragEnd = {
                        if (currentStroke.isNotEmpty()) strokes.add(currentStroke)
                        currentStroke = emptyList()
                      },
                      onDragCancel = { currentStroke = emptyList() },
                    )
                  },
            ) {
              // Línea base punteada de apoyo caligráfico (no se exporta al PNG)
              val guideY = size.height * 0.74f
              drawLine(
                color = Color(0xFFCBD5E1),
                start = Offset(size.width * 0.08f, guideY),
                end = Offset(size.width * 0.92f, guideY),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
              )

              val strokeWidthPx = 4.2.dp.toPx()
              (strokes + listOf(currentStroke)).forEach { pts ->
                if (pts.size == 1) {
                  drawCircle(color = inkColor, radius = strokeWidthPx * 0.55f, center = pts.first())
                } else if (pts.size >= 2) {
                  drawPath(
                    path = SignatureInkProcessor.buildSmoothComposePath(pts),
                    color = inkColor,
                    style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                  )
                }
              }
            }
          }

          Text(
            text =
              photoError
                ?: tr(
                  "¿Tu pantalla falla o prefieres tu firma en papel? Usa «Foto de firma» para quitarle el fondo blanco automáticamente.",
                  "Prefer signing on paper? Use \"Signature photo\" to remove the white background automatically.",
                ),
            style = MaterialTheme.typography.bodySmall,
            color = if (photoError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Checkbox(checked = includeDate, onCheckedChange = { includeDate = it })
            Text(
              text = tr("Sello:", "Stamp:"),
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
            )
            if (includeDate) {
              AssistChip(
                onClick = { showDatePickerSheet = true },
                leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(formattedDate, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_firma_ajustar_fecha_hora"),
              )
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = {
                strokes.clear()
                currentStroke = emptyList()
                photoError = null
              },
              enabled = !isImportingPhoto,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(tr("Limpiar", "Clear"), maxLines = 1, overflow = TextOverflow.Ellipsis) }

            OutlinedButton(
              onClick = {
                if (!isImportingPhoto) {
                  onSystemPickerLaunching()
                  runCatching { pickPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .recoverCatching { pickPhotoFallback.launch("image/*") }
                    .onFailure { photoError = s.tr("No se pudo abrir la galería en este teléfono.", "Could not open gallery on this device.") }
                }
              },
              enabled = !isImportingPhoto,
              modifier = Modifier.weight(1.3f).heightIn(min = 48.dp).testTag("btn_importar_foto_firma"),
            ) {
              Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(17.dp))
              Text(tr(" Foto de firma", " Signature photo"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            if (savedSignaturePng != null) {
              OutlinedButton(
                onClick = {
                  activeSignaturePng = savedSignaturePng
                  step = 1
                },
                enabled = !isImportingPhoto,
                modifier = Modifier.weight(1.1f).heightIn(min = 48.dp),
              ) { Text(tr("Guardada", "Saved"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
          }

          Button(
            onClick = {
              if (!isAdvancingStep) {
                isAdvancingStep = true
                val png = SignatureInkProcessor.renderStrokesToHdPng(strokes.toList(), canvasSize, inkColor.toArgb())
                if (png != null) {
                  activeSignaturePng = png
                  step = 1
                }
                isAdvancingStep = false
              }
            },
            enabled = strokes.isNotEmpty() && !isImportingPhoto && !isAdvancingStep,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_continuar_ubicacion_firma"),
          ) { Text(tr("Siguiente: ubicar firma en la hoja →", "Next: position signature on page →")) }
        } else {
          SignaturePlacementStep(
            document = document,
            signaturePng = activeSignaturePng,
            thumbnailLoader = thumbnailLoader,
            targetPage = targetPage,
            posX = posX,
            posY = posY,
            sigWidth = sigWidth,
            dateText = if (includeDate) todayText else null,
            onChangePage = { targetPage = it },
            onDragSignature = { dx, dy ->
              posX = (posX + dx).coerceIn(0.02f, (0.98f - sigWidth).coerceAtLeast(0.02f))
              posY = (posY + dy).coerceIn(0.02f, 0.90f)
            },
            onChangeWidth = { sigWidth = it },
            onBack = { step = 0 },
            onConfirm = { aspect ->
              val png = activeSignaturePng ?: return@SignaturePlacementStep
              val sigHeight = (sigWidth * aspect).coerceIn(0.04f, 0.42f)
              onConfirmStamp(
                png,
                PdfSignaturePlacement(
                  page1Based = targetPage,
                  xNorm = posX.coerceIn(0.02f, (0.98f - sigWidth).coerceAtLeast(0.02f)),
                  yNorm = posY.coerceIn(0.02f, (0.96f - sigHeight).coerceAtLeast(0.02f)),
                  widthNorm = sigWidth.coerceIn(0.12f, 0.65f),
                  heightNorm = sigHeight,
                  dateLabel = if (includeDate) todayText else null,
                ),
              )
            },
          )
        }
      }
    }
    if (showDatePickerSheet) {
      TactileDateTimePickerSheet(
        title = tr("Fecha y hora de la firma", "Signature date and time"),
        initial = signatureDateTime,
        onDismiss = { showDatePickerSheet = false },
        onConfirm = { picked, _ ->
          signatureDateTime = picked
          showDatePickerSheet = false
        },
      )
    }
  }
}

/** Compatibilidad interna para pruebas unitarias existentes de rasterizado de firma PNG. */
internal fun renderSignatureToPng(
  strokes: List<List<Offset>>,
  sourceSize: IntSize,
  inkColorArgb: Int,
): ByteArray? = SignatureInkProcessor.renderStrokesToHdPng(strokes, sourceSize, inkColorArgb)
