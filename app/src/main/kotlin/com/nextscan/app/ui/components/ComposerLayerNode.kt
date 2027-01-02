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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.nextscan.app.data.pdf.LocalMultiPagePdfCompiler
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
 *
 * La edición de texto vive fuera del lienzo en [ComposerFocusedTextCard] sin escala
 * (`1:1`) para garantizar que las dos gotas nativas de Android funcionen sin desfase.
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
  onTap: () -> Unit,
  onDragStart: () -> Unit,
  onDragEnd: () -> Unit,
  onDragDelta: (Float, Float) -> Unit,
  isDraggingLayer: Boolean = false,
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

  val isEmptyTextBox = layer is PageComposerLayer.TextBox && layer.text.isBlank()
  val borderColor =
    when {
      isMultiSelected -> MaterialTheme.colorScheme.tertiary
      isSelected -> primary
      isEmptyTextBox -> primary.copy(alpha = 0.22f)
      else -> Color.Transparent
    }
  val borderWidth =
    when {
      isSelected || isMultiSelected -> 2.dp
      isEmptyTextBox -> 0.75.dp
      else -> 0.dp
    }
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
      .zIndex(layerZIndex)
      .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
      .then(sizeModifier)
      .graphicsLayer {
        if (supportsTwoFingerTransform(layer)) rotationZ = effectiveLayerRotationDeg(layer)
        alpha = if (isDraggingLayer) 0.82f else 1f
      }
      .border(borderWidth, borderColor, RoundedCornerShape(3.dp))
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
        remember(layer.text, layer.richSpans, layer.isBold, layer.isItalic, layer.textRgb, safeFontSp) {
          TextSpanStyleEngine.toAnnotatedString(
            text = layer.text,
            spans = layer.richSpans,
            baseBold = layer.isBold,
            baseItalic = layer.isItalic,
            baseRgb = layer.textRgb,
            baseFontSp = safeFontSp.value,
          )
        }
      val showOpaqueCover = layer.coverBackground && !isDraggingLayer && !DirectStudioFontActions.hasMovedFromOriginBounds(layer)
      Box(
        modifier =
          baseModifier
            .background(
              color = if (showOpaqueCover) Color(0xFF000000L or layer.coverRgb.toLong()) else Color.Transparent,
              shape = RoundedCornerShape(3.dp),
            )
            .padding(horizontal = 2.dp),
      ) {
        if (layer.text.isNotBlank()) {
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
