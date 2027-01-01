package com.nextscan.app.ui.theme

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * Calcula el rango seguro `(minFontSizeSp, maxFontSizeSp)` para un texto adaptable de una línea
 * considerando el perfil del dispositivo (`typographyScale`), garantizando siempre legibilidad y
 * evitando saltos indeseados a dos líneas o recortes prematuros.
 */
fun computeAdaptiveFontBoundsSp(
  baseFontSizeSp: Float,
  typographyScale: Float,
  minRatio: Float = 0.72f,
  absoluteMinSp: Float = 8.5f,
): Pair<Float, Float> {
  val safeAbsMin = absoluteMinSp.takeIf { it.isFinite() }?.coerceIn(7.5f, 20f) ?: 8.5f
  val safeBase = (baseFontSizeSp.takeIf { it.isFinite() } ?: 14f).coerceIn(9f, 40f)
  val safeScale = (typographyScale.takeIf { it.isFinite() } ?: 1f).coerceIn(0.80f, 1.05f)
  val safeMinRatio = (minRatio.takeIf { it.isFinite() } ?: 0.72f).coerceIn(0.55f, 0.95f)
  val scaledMax = (safeBase * safeScale).coerceAtLeast(safeAbsMin)
  val computedMin = (scaledMax * safeMinRatio).coerceAtLeast(safeAbsMin)
  return computedMin.coerceAtMost(scaledMax) to scaledMax
}

/**
 * Texto inteligente de una sola línea que ajusta automáticamente su tamaño de fuente en un único
 * pase de diseño (`TextAutoSize.StepBased`) para caber íntegro dentro del espacio disponible de
 * cualquier pantalla (`320 dp` hasta tablets y `fontScale` elevado), evitando saltos a dos líneas,
 * solapamientos o cortes feos. Solo aplica elipsis si el texto excede incluso el mínimo legible.
 */
@Composable
fun AdaptiveSingleLineText(
  text: String,
  modifier: Modifier = Modifier,
  style: TextStyle = LocalTextStyle.current,
  color: Color = Color.Unspecified,
  fontSize: TextUnit = TextUnit.Unspecified,
  minFontSize: TextUnit = TextUnit.Unspecified,
  stepGranularity: TextUnit = 0.5.sp,
  fontWeight: FontWeight? = null,
  fontStyle: FontStyle? = null,
  textAlign: TextAlign? = null,
  respectDisplayScale: Boolean = true,
) {
  val display = LocalNextScanDisplay.current
  val contentColor = LocalContentColor.current
  val resolvedColor = color.takeOrElse { style.color.takeOrElse { contentColor } }

  val rawBaseSp =
    when {
      fontSize.isSpecified && fontSize.value.isFinite() -> fontSize.value
      style.fontSize.isSpecified && style.fontSize.value.isFinite() -> style.fontSize.value
      else -> 14f
    }
  val scale = if (respectDisplayScale) display.typographyScale else 1f
  val (autoMinSp, autoMaxSp) = computeAdaptiveFontBoundsSp(rawBaseSp, scale)
  val finalMaxSp = autoMaxSp
  val finalMinSp =
    if (minFontSize.isSpecified && minFontSize.value.isFinite()) minFontSize.value.coerceIn(7.5f, finalMaxSp)
    else autoMinSp

  // Restablece lineHeight con copy() para que escale proporcionalmente al tamaño elegido por TextAutoSize
  val mergedStyle =
    style.copy(
      fontSize = finalMaxSp.sp,
      lineHeight = TextUnit.Unspecified,
      fontWeight = fontWeight ?: style.fontWeight,
      fontStyle = fontStyle ?: style.fontStyle,
      textAlign = textAlign ?: style.textAlign,
    )

  BasicText(
    text = text,
    modifier = modifier,
    style = mergedStyle,
    color = { resolvedColor },
    softWrap = false,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    autoSize =
      TextAutoSize.StepBased(
        minFontSize = finalMinSp.sp,
        maxFontSize = finalMaxSp.sp,
        stepSize = stepGranularity,
      ),
  )
}
