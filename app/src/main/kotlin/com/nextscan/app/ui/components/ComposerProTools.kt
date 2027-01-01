package com.nextscan.app.ui.components

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.core.GlassTier
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr
import kotlin.math.abs

/** Determina si una capa admite girar y escalar con dos dedos (imágenes, sellos y firmas). */
fun supportsTwoFingerTransform(layer: PageComposerLayer): Boolean =
  layer is PageComposerLayer.ImageBox ||
    layer is PageComposerLayer.SignatureBox ||
    layer is PageComposerLayer.StampBox

/** Devuelve el ángulo visual efectivo en grados (respeta la inclinación clásica de sellos). */
fun effectiveLayerRotationDeg(layer: PageComposerLayer): Float =
  when (layer) {
    is PageComposerLayer.ImageBox -> layer.rotationDeg
    is PageComposerLayer.SignatureBox -> layer.rotationDeg
    is PageComposerLayer.StampBox -> if (abs(layer.rotationDeg) > 0.1f) layer.rotationDeg else if (layer.tilted) -12f else 0f
    else -> 0f
  }

/** Normaliza cualquier ángulo en grados al rango `[-180, 180)`. */
fun normalizeAngleDeg(deg: Float): Float {
  var a = deg % 360f
  if (a >= 180f) a -= 360f
  if (a < -180f) a += 360f
  return a
}

/**
 * Aplica escala y rotación con dos dedos alrededor del centro de una imagen, sello o firma.
 * Para capas de texto, resaltado o forma devuelve la misma capa sin modificar.
 */
fun applyTwoFingerTransformToLayer(
  layer: PageComposerLayer,
  zoomFactor: Float,
  deltaAngleDeg: Float,
): PageComposerLayer {
  if (!supportsTwoFingerTransform(layer)) return layer
  val clampedZoom = zoomFactor.coerceIn(0.65f, 1.6f)
  val cx = layer.xNorm + layer.widthNorm * 0.5f
  val cy = layer.yNorm + layer.heightNorm * 0.5f
  val minW = 0.06f
  val minH = 0.03f
  val nextW = (layer.widthNorm * clampedZoom).coerceIn(minW, 0.96f)
  val nextH = (layer.heightNorm * clampedZoom).coerceIn(minH, 0.88f)
  val nextX = (cx - nextW * 0.5f).coerceIn(0.01f, (0.99f - nextW).coerceAtLeast(0.01f))
  val nextY = (cy - nextH * 0.5f).coerceIn(0.01f, (0.99f - nextH).coerceAtLeast(0.01f))
  val baseAngle = effectiveLayerRotationDeg(layer)
  val nextAngle = normalizeAngleDeg(baseAngle + deltaAngleDeg)
  return when (layer) {
    is PageComposerLayer.ImageBox ->
      layer.copy(xNorm = nextX, yNorm = nextY, widthNorm = nextW, heightNorm = nextH, rotationDeg = nextAngle)
    is PageComposerLayer.SignatureBox ->
      layer.copy(xNorm = nextX, yNorm = nextY, widthNorm = nextW, heightNorm = nextH, rotationDeg = nextAngle)
    is PageComposerLayer.StampBox ->
      layer.copy(xNorm = nextX, yNorm = nextY, widthNorm = nextW, heightNorm = nextH, rotationDeg = nextAngle)
    else -> layer
  }
}

/** Mueve en grupo todas las capas seleccionadas conservando sus distancias relativas. */
fun moveLayersGroupNorm(
  layers: List<PageComposerLayer>,
  targetIds: Set<String>,
  dxN: Float,
  dyN: Float,
): List<PageComposerLayer> =
  if (targetIds.isEmpty()) layers
  else layers.map { layer -> if (layer.id in targetIds) moveComposerLayerNorm(layer, dxN, dyN) else layer }

/** Duplica un grupo de capas seleccionadas y devuelve `(nuevaLista, idsDeCopias)`. */
fun duplicateLayersGroup(
  layers: List<PageComposerLayer>,
  targetIds: Set<String>,
): Pair<List<PageComposerLayer>, Set<String>> {
  val selected = layers.filter { it.id in targetIds && !(it is PageComposerLayer.TextBox && it.isErasePatch) }
  if (selected.isEmpty()) return layers to emptySet()
  val copies = selected.map { duplicateComposerLayer(it) }
  return (layers + copies) to copies.mapTo(LinkedHashSet()) { it.id }
}

/** Elimina un grupo de capas preservando los parches de borrado cuando provienen de texto PDF original. */
fun deleteLayersGroup(
  layers: List<PageComposerLayer>,
  targetIds: Set<String>,
  effectiveCoverRgb: Int,
): List<PageComposerLayer> {
  var current = layers
  for (id in targetIds) {
    val (updated, _) = DirectStudioFontActions.deleteLayerWithOriginCleanup(current, id, effectiveCoverRgb)
    current = updated
  }
  return current
}

/** Entrada simétrica del historial multi-página para Deshacer / Rehacer saltando a la hoja exacta. */
@Immutable
data class MultiPageHistoryEntry(
  val page: Int,
  val beforeLayers: Map<Int, List<PageComposerLayer>>,
  val afterLayers: Map<Int, List<PageComposerLayer>>,
)

/**
 * Estado inmutable de capas por página con pila Deshacer/Rehacer unificada entre hojas
 * (máximo 30 pasos). Al deshacer o rehacer una acción de otra hoja, regresa a esa página.
 */
@Immutable
data class MultiPageComposerHistory(
  val currentPage: Int = 1,
  val pagesLayers: Map<Int, List<PageComposerLayer>> = emptyMap(),
  val undoStack: List<MultiPageHistoryEntry> = emptyList(),
  val redoStack: List<MultiPageHistoryEntry> = emptyList(),
) {
  val canUndo: Boolean get() = undoStack.isNotEmpty()
  val canRedo: Boolean get() = redoStack.isNotEmpty()
  val hasAnyUnappliedWork: Boolean get() = undoStack.isNotEmpty() || pagesLayers.values.any { it.isNotEmpty() }

  fun layersFor(page: Int): List<PageComposerLayer> = pagesLayers[page].orEmpty()

  fun commitPageLayers(
    page: Int,
    updated: List<PageComposerLayer>,
    recordHistory: Boolean = true,
  ): MultiPageComposerHistory {
    val nextMap =
      if (updated.isEmpty()) pagesLayers - page
      else pagesLayers + (page to updated)
    return if (recordHistory) {
      val entry = MultiPageHistoryEntry(page = page, beforeLayers = pagesLayers, afterLayers = nextMap)
      copy(
        currentPage = page,
        pagesLayers = nextMap,
        undoStack = (undoStack + entry).takeLast(MAX_HISTORY_STEPS),
        redoStack = emptyList(),
      )
    } else {
      copy(currentPage = page, pagesLayers = nextMap)
    }
  }

  fun switchPage(targetPage: Int): MultiPageComposerHistory =
    if (targetPage == currentPage) this else copy(currentPage = targetPage)

  /** Desplaza `+1` las claves de página `>= insertAt1Based` en capas e historial tras insertar una hoja. */
  fun remapPagesAfterInsert(insertAt1Based: Int, jumpToPage: Int? = null): MultiPageComposerHistory {
    if (insertAt1Based <= 0) return this
    fun shiftLayers(map: Map<Int, List<PageComposerLayer>>): Map<Int, List<PageComposerLayer>> =
      buildMap { map.forEach { (p, list) -> put(if (p >= insertAt1Based) p + 1 else p, list) } }
    fun shiftEntry(e: MultiPageHistoryEntry): MultiPageHistoryEntry =
      e.copy(
        page = if (e.page >= insertAt1Based) e.page + 1 else e.page,
        beforeLayers = shiftLayers(e.beforeLayers),
        afterLayers = shiftLayers(e.afterLayers),
      )
    val nextCurrent = jumpToPage ?: if (currentPage >= insertAt1Based) currentPage + 1 else currentPage
    return copy(
      currentPage = nextCurrent,
      pagesLayers = shiftLayers(pagesLayers),
      undoStack = undoStack.map(::shiftEntry),
      redoStack = redoStack.map(::shiftEntry),
    )
  }

  fun undo(): MultiPageComposerHistory? {
    val entry = undoStack.lastOrNull() ?: return null
    return copy(
      currentPage = entry.page,
      pagesLayers = entry.beforeLayers,
      undoStack = undoStack.dropLast(1),
      redoStack = (redoStack + entry).takeLast(MAX_HISTORY_STEPS),
    )
  }

  fun redo(): MultiPageComposerHistory? {
    val entry = redoStack.lastOrNull() ?: return null
    return copy(
      currentPage = entry.page,
      pagesLayers = entry.afterLayers,
      undoStack = (undoStack + entry).takeLast(MAX_HISTORY_STEPS),
      redoStack = redoStack.dropLast(1),
    )
  }

  companion object {
    const val MAX_HISTORY_STEPS = 30
  }
}

/** Preferencia local persistente para recordar si el usuario ya cerró la guía rápida de 3 pasos. */
object ComposerGuidePreferences {
  private const val PREFS_NAME = "nextscan_composer_prefs"
  private const val KEY_DISMISSED = "quick_guide_dismissed"

  fun isDismissed(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_DISMISSED, false)

  fun setDismissed(context: Context, dismissed: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_DISMISSED, dismissed).apply()
  }
}

/** Barra contextual para manipular varias capas simultáneamente en el Compositor Visual. */
@Composable
internal fun ComposerMultiLayerBar(
  selectedCount: Int,
  allSelected: Boolean,
  onToggleSelectAll: () -> Unit,
  onDuplicateSelected: () -> Unit,
  onDeleteSelected: () -> Unit,
  onClearMultiSelect: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tier = if (LocalGlassTier.current == GlassTier.FLAT) GlassTier.FLAT else GlassTier.LITE
  NextScanGlassSurface(shape = RoundedCornerShape(16.dp), overrideTier = tier, modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
      Text(
        text = if (selectedCount == 1) tr("1 capa", "1 layer") else tr("$selectedCount capas", "$selectedCount layers"),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 4.dp).testTag("txt_conteo_capas_lote"),
      )
      TextButton(onClick = onToggleSelectAll, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_capas_seleccionar_todas")) {
        Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(if (allSelected) tr("Ninguna", "None") else tr("Todas", "All"), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      FilledTonalButton(
        enabled = selectedCount > 0,
        onClick = onDuplicateSelected,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_capas_duplicar_lote"),
      ) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(tr("Duplicar", "Duplicate"), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      FilledTonalButton(
        enabled = selectedCount > 0,
        onClick = onDeleteSelected,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_capas_borrar_lote"),
      ) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(tr("Borrar", "Delete"), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      IconButton(onClick = onClearMultiSelect, modifier = Modifier.testTag("btn_capas_salir_lote")) {
        Icon(Icons.Rounded.Close, contentDescription = tr("Salir de selección de capas", "Exit multi-layer selection"))
      }
    }
  }
}

/** Franja superior no bloqueante que ofrece abrir la guía rápida de 3 pasos para nuevos usuarios. */
@Composable
internal fun ComposerQuickGuideBanner(
  onOpenGuide: () -> Unit,
  onDismissBanner: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tier = if (LocalGlassTier.current == GlassTier.FLAT) GlassTier.FLAT else GlassTier.LITE
  NextScanGlassSurface(shape = RoundedCornerShape(14.dp), overrideTier = tier, modifier = modifier.fillMaxWidth().testTag("banner_guia_rapida")) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
      Text(
        text = tr("Guía rápida (3 pasos) del editor", "Quick 3-step editor guide"),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      TextButton(onClick = onOpenGuide, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_abrir_guia_rapida")) {
        Text(tr("Ver", "View"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      IconButton(onClick = onDismissBanner, modifier = Modifier.testTag("btn_ocultar_banner_guia")) {
        Icon(Icons.Rounded.Close, contentDescription = tr("Ocultar guía rápida", "Hide quick guide"), modifier = Modifier.size(18.dp))
      }
    }
  }
}

/** Diálogo opcional y claro de 3 pasos sobre gestos, capas e historial entre páginas. */
@Composable
internal fun ComposerQuickGuideDialog(
  onFinishOrDismiss: () -> Unit,
) {
  var step by remember { mutableIntStateOf(0) }
  val steps =
    listOf(
      tr("1/3 · Toca y edita", "1/3 · Tap and edit") to
        tr(
          "Toca cualquier párrafo, renglón o botón de la barra inferior para añadir texto, firmas, imágenes, sellos o resaltados.",
          "Tap any paragraph, line, or bottom dock button to add text, signatures, images, stamps, or highlights.",
        ),
      tr("2/3 · Gira y escala con 2 dedos", "2/3 · Rotate & scale with 2 fingers") to
        tr(
          "Selecciona una imagen, sello o firma y usa dos dedos para girarla o cambiar su tamaño con precisión. También puedes seleccionar varias capas.",
          "Select an image, stamp, or signature and use two fingers to rotate or resize it precisely. You can also select multiple layers.",
        ),
      tr("3/3 · Deshacer entre páginas", "3/3 · Cross-page undo") to
        tr(
          "Tus cambios se conservan al cambiar de hoja. Pulsa Deshacer o Rehacer en la barra superior para retroceder o avanzar incluso entre páginas.",
          "Your edits stay intact when switching pages. Tap Undo or Redo in the top bar to step backward or forward across pages.",
        ),
    )
  val (title, body) = steps[step]

  AlertDialog(
    onDismissRequest = onFinishOrDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 460.dp).testTag("dialog_guia_rapida"),
    icon = { Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
    title = { Text(title, fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(body, style = MaterialTheme.typography.bodyMedium)
        Text(
          text = tr("Puedes volver a abrir esta guía con el botón ? arriba.", "You can reopen this guide anytime with the ? button above."),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onFinishOrDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("btn_guia_omitir")) {
        Text(tr("Omitir", "Skip"))
      }
    },
    confirmButton = {
      Button(
        onClick = { if (step < steps.lastIndex) step++ else onFinishOrDismiss() },
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_guia_siguiente"),
      ) {
        Text(if (step < steps.lastIndex) tr("Siguiente", "Next") else tr("Empezar", "Get started"))
      }
    },
  )
}
