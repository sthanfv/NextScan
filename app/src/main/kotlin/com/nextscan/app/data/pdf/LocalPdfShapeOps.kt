package com.nextscan.app.data.pdf

import com.nextscan.app.domain.model.ComposerShapeKind
import com.nextscan.app.domain.model.PageComposerLayer
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Generador de operadores PDF 1.4 puramente vectoriales (`re`, curvas Bézier `c`, `m`/`l`/`S`/`f`,
 * transformaciones `cm` y tipografía `WinAnsiEncoding`) para capas de **Formas / Casillas**
 * (`ShapeBox`) y **Sellos Rápidos** (`StampBox`) en el respaldo puro Kotlin.
 */
internal object LocalPdfShapeOps {

  private const val BEZIER_KAPPA = 0.55228475f

  fun appendShapeOps(
    ops: StringBuilder,
    shape: PageComposerLayer.ShapeBox,
    pageW: Float,
    pageH: Float,
    strokeGsName: String? = null,
    fillGsName: String = "GSFill",
  ) {
    val boxW = (pageW * shape.widthNorm).coerceAtLeast(10f)
    val boxH = (pageH * shape.heightNorm).coerceAtLeast(10f)
    val x = (pageW * shape.xNorm).coerceIn(0f, (pageW - boxW).coerceAtLeast(0f))
    val y = (pageH * (1f - shape.yNorm) - boxH).coerceIn(0f, (pageH - boxH).coerceAtLeast(0f))
    val strokeW = shape.strokeWidthPt.coerceIn(1f, 8f)
    val pad = (strokeW * 0.7f + 1.5f).coerceAtMost(min(boxW, boxH) * 0.25f)
    val rx = x + pad
    val ry = y + pad
    val rw = (boxW - pad * 2f).coerceAtLeast(4f)
    val rh = (boxH - pad * 2f).coerceAtLeast(4f)
    val (r, g, b) = rgb(shape.strokeRgb)

    ops.append("q ")
    if (!strokeGsName.isNullOrBlank()) ops.append("/$strokeGsName gs ")
    ops.append(fmt("%.2f w 1 J 1 j %.3f %.3f %.3f RG %.3f %.3f %.3f rg\n", strokeW, r, g, b, r, g, b))
    when (shape.kind) {
      ComposerShapeKind.RECTANGLE -> {
        if (shape.filled) {
          ops.append(fmt("q /%s gs %.2f %.2f %.2f %.2f re f Q\n", fillGsName, rx, ry, rw, rh))
        }
        ops.append(fmt("%.2f %.2f %.2f %.2f re S\n", rx, ry, rw, rh))
      }

      ComposerShapeKind.ELLIPSE -> {
        val path = buildEllipsePath(rx + rw * 0.5f, ry + rh * 0.5f, rw * 0.5f, rh * 0.5f)
        if (shape.filled) {
          ops.append("q /$fillGsName gs ").append(path).append(" f Q\n")
        }
        ops.append(path).append(" S\n")
      }

      ComposerShapeKind.LINE -> {
        val midY = ry + rh * 0.5f
        ops.append(fmt("%.2f %.2f m %.2f %.2f l S\n", rx, midY, rx + rw, midY))
      }

      ComposerShapeKind.ARROW -> {
        val midY = ry + rh * 0.5f
        val headLen = min(rw * 0.28f, maxOf(rh * 0.85f, strokeW * 3.8f)).coerceAtLeast(8f)
        val headHalfH = min(rh * 0.44f, headLen * 0.65f).coerceAtLeast(4f)
        val tipX = rx + rw
        val shaftEndX = (tipX - headLen * 0.72f).coerceAtLeast(rx)
        ops.append(fmt("%.2f %.2f m %.2f %.2f l S\n", rx, midY, shaftEndX, midY))
        ops.append(
          fmt(
            "%.2f %.2f m %.2f %.2f l %.2f %.2f l h f\n",
            tipX, midY,
            tipX - headLen, midY + headHalfH,
            tipX - headLen, midY - headHalfH,
          ),
        )
      }

      ComposerShapeKind.CHECK_MARK -> {
        ops.append(
          fmt(
            "%.2f %.2f m %.2f %.2f l %.2f %.2f l S\n",
            rx + rw * 0.14f, ry + rh * 0.46f,
            rx + rw * 0.40f, ry + rh * 0.16f,
            rx + rw * 0.88f, ry + rh * 0.82f,
          ),
        )
      }

      ComposerShapeKind.CROSS_MARK -> {
        ops.append(
          fmt(
            "%.2f %.2f m %.2f %.2f l S %.2f %.2f m %.2f %.2f l S\n",
            rx + rw * 0.16f, ry + rh * 0.84f, rx + rw * 0.84f, ry + rh * 0.16f,
            rx + rw * 0.84f, ry + rh * 0.84f, rx + rw * 0.16f, ry + rh * 0.16f,
          ),
        )
      }

      ComposerShapeKind.CHECKBOX_CHECKED -> {
        val side = min(rw, rh)
        val bx = rx + (rw - side) * 0.5f
        val by = ry + (rh - side) * 0.5f
        if (shape.filled) {
          ops.append(fmt("q /%s gs %.2f %.2f %.2f %.2f re f Q\n", fillGsName, bx, by, side, side))
        }
        ops.append(fmt("%.2f %.2f %.2f %.2f re S\n", bx, by, side, side))
        ops.append(
          fmt(
            "%.2f %.2f m %.2f %.2f l %.2f %.2f l S\n",
            bx + side * 0.22f, by + side * 0.46f,
            bx + side * 0.43f, by + side * 0.24f,
            bx + side * 0.79f, by + side * 0.72f,
          ),
        )
      }
    }
    ops.append("Q\n")
  }

  fun appendStampOps(
    ops: StringBuilder,
    stamp: PageComposerLayer.StampBox,
    pageW: Float,
    pageH: Float,
    fillGsName: String = "GSFill",
    resolveFontResource: (familyClass: String, bold: Boolean, italic: Boolean) -> String = { fam, bold, italic ->
      LocalPdfLayerOpsEmitter.resolveFontResource(fam, bold, italic)
    },
  ) {
    val cleanLabel = stamp.label.trim().uppercase().take(24).ifBlank { "APROBADO" }
    val cleanDate = stamp.dateLabel?.trim()?.take(18)?.takeIf { it.isNotBlank() }
    val boxW = (pageW * stamp.widthNorm).coerceAtLeast(48f)
    val boxH = (pageH * stamp.heightNorm).coerceAtLeast(24f)
    val x = (pageW * stamp.xNorm).coerceIn(0f, (pageW - boxW).coerceAtLeast(0f))
    val y = (pageH * (1f - stamp.yNorm) - boxH).coerceIn(0f, (pageH - boxH).coerceAtLeast(0f))
    val cx = x + boxW * 0.5f
    val cy = y + boxH * 0.5f
    val (r, g, b) = rgb(stamp.colorRgb)

    // Inclinación clásica de sello (-12° en pantalla equivale a +12° antihorario en eje Y ascendente PDF)
    val effectiveDeg = if (kotlin.math.abs(stamp.rotationDeg) > 0.1f) -stamp.rotationDeg.toDouble() else if (stamp.tilted) 12.0 else 0.0
    val angleRad = Math.toRadians(effectiveDeg)
    val c = cos(angleRad).toFloat()
    val s = sin(angleRad).toFloat()
    val hw = boxW * 0.5f
    val hh = boxH * 0.5f
    val inset = min(boxW, boxH) * 0.085f

    ops.append(fmt("q %.4f %.4f %.4f %.4f %.2f %.2f cm\n", c, s, -s, c, cx, cy))
    ops.append(fmt("%.3f %.3f %.3f RG %.3f %.3f %.3f rg\n", r, g, b, r, g, b))
    ops.append(fmt("q /%s gs %.2f %.2f %.2f %.2f re f Q\n", fillGsName, -hw, -hh, boxW, boxH))
    ops.append(fmt("2.2 w 1 j %.2f %.2f %.2f %.2f re S\n", -hw, -hh, boxW, boxH))
    ops.append(fmt("0.9 w %.2f %.2f %.2f %.2f re S\n", -hw + inset, -hh + inset, boxW - inset * 2f, boxH - inset * 2f))

    val boldFont = resolveFontResource(stamp.familyClass, true, false)
    val regFont = resolveFontResource(stamp.familyClass, false, false)
    val targetTitlePt = (boxH * (if (cleanDate != null) 0.34f else 0.44f)).coerceIn(8f, 26f)
    val maxTitleW = (boxW - inset * 3.2f).coerceAtLeast(24f)
    val rawEstW = LocalPdfStreamBuilder.estimateLineWidthPt(cleanLabel, targetTitlePt).coerceAtLeast(1f)
    val titlePt = if (rawEstW > maxTitleW) (targetTitlePt * (maxTitleW / rawEstW)).coerceAtLeast(6.5f) else targetTitlePt
    val titleW = LocalPdfStreamBuilder.estimateLineWidthPt(cleanLabel, titlePt)
    val titleY = if (cleanDate != null) boxH * 0.04f else -titlePt * 0.34f
    ops.append(fmt("BT /%s %.2f Tf %.2f %.2f Td ", boldFont, titlePt, -titleW * 0.5f, titleY))
    ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(cleanLabel)).append(" Tj ET\n")

    if (cleanDate != null) {
      val datePt = (boxH * 0.21f).coerceIn(6.5f, 13f)
      val dateW = LocalPdfStreamBuilder.estimateLineWidthPt(cleanDate, datePt)
      val dateY = -hh + inset + datePt * 0.42f
      ops.append(fmt("BT /%s %.2f Tf %.2f %.2f Td ", regFont, datePt, -dateW * 0.5f, dateY))
      ops.append(LocalPdfStreamBuilder.pdfWinAnsiLiteral(cleanDate)).append(" Tj ET\n")
    }
    ops.append("Q\n")
  }

  private fun buildEllipsePath(cx: Float, cy: Float, rx: Float, ry: Float): String {
    val ox = rx * BEZIER_KAPPA
    val oy = ry * BEZIER_KAPPA
    return fmt(
      "%.2f %.2f m %.2f %.2f %.2f %.2f %.2f %.2f c %.2f %.2f %.2f %.2f %.2f %.2f c " +
        "%.2f %.2f %.2f %.2f %.2f %.2f c %.2f %.2f %.2f %.2f %.2f %.2f c h",
      cx + rx, cy,
      cx + rx, cy + oy, cx + ox, cy + ry, cx, cy + ry,
      cx - ox, cy + ry, cx - rx, cy + oy, cx - rx, cy,
      cx - rx, cy - oy, cx - ox, cy - ry, cx, cy - ry,
      cx + ox, cy - ry, cx + rx, cy - oy, cx + rx, cy,
    )
  }

  private fun rgb(value: Int): Triple<Float, Float, Float> =
    Triple(((value shr 16) and 0xFF) / 255f, ((value shr 8) and 0xFF) / 255f, (value and 0xFF) / 255f)

  private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)
}
