package com.nextscan.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
import com.nextscan.app.domain.model.AutoPaginationLimits
import com.nextscan.app.domain.model.ComposerTextAlignment
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.domain.model.TextSpanStyleEngine
import com.nextscan.app.ui.theme.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Nodo visual interactivo de una capa dentro del lienzo del **Compositor Visual Multi-Capa**:
 * renderiza resaltados, cuadros de texto con fuente/alineación real, imágenes de galería y firmas.
 */
@Composable
internal fun ComposerLayerNode(
  layer: PageComposerLayer,
  isSelected: Boolean,
  fittedRect: Rect,
  primary: Color,
  resolveTextFont: (PageComposerLayer.TextBox) -> FontFamily,
  resolveStampFont: (PageComposerLayer.StampBox) -> FontFamily = { FontFamily.Default },
  layerZIndex: Float = 1f,
  pageHeightPt: Float = 842f,
  isMultiSelected: Boolean = false,
  isEditingInline: Boolean = false,
  onInlineTextChange: (String) -> Unit = {},
  onInlineSelectionChange: (TextRange) -> Unit = {},
  onInlineCursorRectChange: (Rect) -> Unit = {},
  onTap: () -> Unit,
  onDragStart: () -> Unit,
  onDragEnd: () -> Unit,
  onDragDelta: (Float, Float) -> Unit,
) {
  val density = LocalDensity.current
  val leftPx = fittedRect.left + layer.xNorm * fittedRect.width
  val topPx = fittedRect.top + layer.yNorm * fittedRect.height
  val widthPx = (fittedRect.width * layer.widthNorm).coerceAtLeast(24f)
  val heightPx = (fittedRect.height * layer.heightNorm).coerceAtLeast(12f)
  val boxW = with(density) { widthPx.toDp() }
  val boxH = with(density) { heightPx.toDp() }

  // Las zonas borradas de texto PDF son parches silenciosos e intocables (reversibles con Deshacer)
  if (layer is PageComposerLayer.TextBox && layer.isErasePatch) {
    Box(
      modifier =
        Modifier
          .zIndex(0.25f)
          .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
          .size(width = boxW, height = boxH)
          .background(Color(0xFF000000L or layer.coverRgb.toLong())),
    )
    return
  }

  val borderColor =
    when {
      isMultiSelected -> MaterialTheme.colorScheme.tertiary
      isSelected -> primary
      else -> primary.copy(alpha = 0.35f)
    }
  val borderWidth = if (isSelected || isMultiSelected) 2.dp else 0.9.dp
  val sizeModifier =
    if (layer is PageComposerLayer.TextBox && layer.text.isNotBlank()) {
      Modifier.width(boxW).heightIn(min = boxH)
    } else {
      Modifier.size(width = boxW, height = boxH)
    }
  val currentOnTap by rememberUpdatedState(onTap)
  val currentOnDragStart by rememberUpdatedState(onDragStart)
  val currentOnDragEnd by rememberUpdatedState(onDragEnd)
  val currentOnDragDelta by rememberUpdatedState(onDragDelta)

  val baseModifier =
    Modifier
      .zIndex(if (isEditingInline) 1001f else layerZIndex)
      .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
      .then(sizeModifier)
      .then(
        if (supportsTwoFingerTransform(layer)) {
          Modifier.graphicsLayer { rotationZ = effectiveLayerRotationDeg(layer) }
        } else {
          Modifier
        },
      )
      .border(borderWidth, borderColor, RoundedCornerShape(3.dp))
      .then(
        if (isEditingInline) {
          Modifier
        } else {
          Modifier
            .clickable { currentOnTap() }
            .pointerInput(layer.id) {
              detectDragGestures(
                onDragStart = { currentOnDragStart() },
                onDragEnd = { currentOnDragEnd() },
                onDragCancel = { currentOnDragEnd() },
                onDrag = { change, drag ->
                  change.consume()
                  currentOnDragDelta(drag.x, drag.y)
                },
              )
            }
        },
      )
      .then(if (isSelected) Modifier.testTag("caja_activa_estudio") else Modifier.testTag("capa_${layer.id}"))

  when (layer) {
    is PageComposerLayer.HighlightBox -> {
      Box(
        modifier =
          baseModifier.background(
            color = Color(0xFF000000L or layer.colorRgb.toLong()).copy(alpha = layer.alpha),
            shape = RoundedCornerShape(3.dp),
          ),
      )
    }

    is PageComposerLayer.TextBox -> {
      val safePageHPt = pageHeightPt.coerceIn(144f, 2384f)
      // Compensa fontScale del sistema para mantener paridad 1:1 WYSIWYG frente a los puntos PDF reales
      val fontPx = (layer.fontSizePt / safePageHPt) * fittedRect.height
      val scaledSp = (fontPx / (density.density * density.fontScale.coerceAtLeast(0.5f))).sp
      val safeFontSp = if (scaledSp.value >= 6f) scaledSp else 7.sp
      val letterPx = (layer.charSpacingPt / safePageHPt) * fittedRect.height
      val safeLetterSp = (letterPx / (density.density * density.fontScale.coerceAtLeast(0.5f))).sp
      val textAlign =
        when (layer.alignment) {
          ComposerTextAlignment.LEFT -> TextAlign.Start
          ComposerTextAlignment.CENTER -> TextAlign.Center
          ComposerTextAlignment.RIGHT -> TextAlign.End
          ComposerTextAlignment.JUSTIFY -> TextAlign.Justify
        }
      val textColor = Color(0xFF000000L or layer.textRgb.toLong())
      val fontFamily = resolveTextFont(layer)
      val fontWeight = if (layer.isBold) FontWeight.Bold else FontWeight.Normal
      val fontStyle = if (layer.isItalic) FontStyle.Italic else FontStyle.Normal
      val annotatedText =
        remember(layer.text, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb) {
          TextSpanStyleEngine.toAnnotatedString(layer.text, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb)
        }
      Box(
        modifier =
          baseModifier
            .background(
              color = if (layer.coverBackground) Color(0xFF000000L or layer.coverRgb.toLong()) else Color.Transparent,
              shape = RoundedCornerShape(3.dp),
            )
            .padding(horizontal = 2.dp),
      ) {
        if (isEditingInline) {
          val focusRequester = remember(layer.id) { FocusRequester() }
          val keyboardController = LocalSoftwareKeyboardController.current
          val currentOnSelectionChange by rememberUpdatedState(onInlineSelectionChange)
          var fieldValue by remember(layer.id) {
            mutableStateOf(TextFieldValue(annotatedString = annotatedText, selection = TextRange(layer.text.length)))
          }
          var lastTextLayout by remember(layer.id) { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
          var lastReportedCursorY by remember(layer.id) { mutableFloatStateOf(-1f) }
          var lastReportedCanvasH by remember(layer.id) { mutableFloatStateOf(-1f) }
          LaunchedEffect(annotatedText) {
            if (fieldValue.annotatedString != annotatedText) {
              val maxLen = annotatedText.length
              val sel = TextRange(fieldValue.selection.start.coerceIn(0, maxLen), fieldValue.selection.end.coerceIn(0, maxLen))
              fieldValue = fieldValue.copy(annotatedString = annotatedText, selection = sel)
            }
          }
          LaunchedEffect(layer.id) {
            focusRequester.requestFocus()
            keyboardController?.show()
          }
          LaunchedEffect(fieldValue.selection) {
            currentOnSelectionChange(fieldValue.selection)
          }
          LaunchedEffect(fieldValue.selection, lastTextLayout, fittedRect.height) {
            val layout = lastTextLayout ?: return@LaunchedEffect
            if (!fieldValue.selection.collapsed) return@LaunchedEffect
            val cursorOffset = fieldValue.selection.end.coerceIn(0, layout.layoutInput.text.length)
            val rect = layout.getCursorRect(cursorOffset)
            val cursorMoved = kotlin.math.abs(rect.center.y - lastReportedCursorY) > 1f
            val viewportResized = kotlin.math.abs(fittedRect.height - lastReportedCanvasH) > 1f
            if (cursorMoved || viewportResized) {
              lastReportedCursorY = rect.center.y
              lastReportedCanvasH = fittedRect.height
              onInlineCursorRectChange(rect)
            }
          }
          BasicTextField(
            value = fieldValue,
            onValueChange = { next ->
              val bounded =
                if (next.text.length <= AutoPaginationLimits.MAX_TOTAL_CHARS) {
                  next
                } else {
                  val clipped = next.text.take(AutoPaginationLimits.MAX_TOTAL_CHARS)
                  TextFieldValue(clipped, TextRange(next.selection.end.coerceAtMost(clipped.length)))
                }
              val textChanged = bounded.text != fieldValue.text
              val styledAnnotated =
                if (textChanged) {
                  val adj = TextSpanStyleEngine.adjustSpansForTextEdit(
                    fieldValue.text, bounded.text, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb,
                  )
                  TextSpanStyleEngine.toAnnotatedString(bounded.text, adj, layer.isBold, layer.isItalic, layer.textRgb)
                } else {
                  annotatedText
                }
              fieldValue = bounded.copy(annotatedString = styledAnnotated)
              if (textChanged) onInlineTextChange(bounded.text)
            },
            textStyle =
              TextStyle(
                color = textColor,
                fontFamily = fontFamily,
                fontSize = safeFontSp,
                letterSpacing = safeLetterSp,
                lineHeight = safeFontSp * layer.lineSpacingMult,
                fontWeight = fontWeight,
                fontStyle = fontStyle,
                textAlign = textAlign,
              ),
            cursorBrush = SolidColor(primary),
            onTextLayout = { layout ->
              if (lastTextLayout != layout) lastTextLayout = layout
            },
            decorationBox = { innerTextField ->
              Box(modifier = Modifier.fillMaxWidth()) {
                if (fieldValue.text.isEmpty()) {
                  Text(
                    text = tr("Escribe aquí…", "Type here…"),
                    color = textColor.copy(alpha = 0.42f),
                    fontFamily = fontFamily,
                    fontSize = safeFontSp,
                    lineHeight = safeFontSp * layer.lineSpacingMult,
                    fontStyle = FontStyle.Italic,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
                innerTextField()
              }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).testTag("input_inline_lienzo"),
          )
        } else if (layer.text.isNotBlank()) {
          Text(
            text = annotatedText,
            color = textColor,
            fontFamily = fontFamily,
            fontSize = safeFontSp,
            letterSpacing = safeLetterSp,
            lineHeight = safeFontSp * layer.lineSpacingMult,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }

    is PageComposerLayer.ImageBox -> {
      val bmp by produceState<Bitmap?>(initialValue = null, layer.id, layer.imageBytes) {
        value = withContext(Dispatchers.IO) { decodeSampledOverlayBitmap(layer.imageBytes, maxSidePx = 1024) }
      }
      Box(modifier = baseModifier) {
        bmp?.let { decoded ->
          Image(
            bitmap = decoded.asImageBitmap(),
            contentDescription = tr("Imagen insertada en la hoja", "Image inserted on page"),
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }

    is PageComposerLayer.SignatureBox -> {
      val sigBmp by produceState<Bitmap?>(initialValue = null, layer.id, layer.signaturePng) {
        value = withContext(Dispatchers.IO) { decodeSampledOverlayBitmap(layer.signaturePng, maxSidePx = 1024) }
      }
      Column(modifier = baseModifier.padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        sigBmp?.let { decoded ->
          Image(
            bitmap = decoded.asImageBitmap(),
            contentDescription = tr("Firma manuscrita en la hoja", "Handwritten signature on page"),
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth(),
          )
        }
        if (!layer.dateLabel.isNullOrBlank()) {
          Text(
            text = layer.dateLabel,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF333333),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    is PageComposerLayer.ShapeBox -> {
      Box(modifier = baseModifier) {
        ComposerShapeLayerContent(shape = layer, pageHeightPx = fittedRect.height)
      }
    }

    is PageComposerLayer.StampBox -> {
      Box(modifier = baseModifier) {
        ComposerStampLayerContent(
          stamp = layer,
          boxHeightPx = heightPx,
          fontFamily = resolveStampFont(layer),
          rotationOverrideDeg = 0f,
        )
      }
    }
  }
}

private fun decodeSampledOverlayBitmap(bytes: ByteArray, maxSidePx: Int): Bitmap? {
  if (bytes.isEmpty()) return null
  return runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
      inSampleSize = LocalMultiPagePdfCompiler.computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
  }.getOrNull()
}
