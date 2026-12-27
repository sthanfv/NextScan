@file:Suppress("MatchingDeclarationName")

package com.nextscan.app.ui.components

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import com.nextscan.app.domain.model.EditablePdfPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Estado interactivo de reordenamiento táctil (*drag-and-drop* tras pulsación prolongada) sobre
 * la cuadrícula de páginas del Editor PDF. Mantiene una vista previa fluida durante el gesto,
 * ofrece vibración háptica al tomar y cambiar de casilla, realiza auto-scroll en los bordes y
 * confirma un único paso atómico en Undo/Redo al soltar la tarjeta.
 */
@Stable
class EditorGridDragState(
  val gridState: LazyGridState,
  private val scope: CoroutineScope,
  private val haptic: HapticFeedback,
  private val onCommitReorder: (Int, Int) -> Unit,
) {
  var draggedUid by mutableStateOf<String?>(null)
    private set

  var dragOffset by mutableStateOf(Offset.Zero)
    private set

  var previewPages by mutableStateOf<List<EditablePdfPage>?>(null)
    private set

  private var initialIndex by mutableIntStateOf(-1)
  private var currentIndex by mutableIntStateOf(-1)
  private var autoScrollSpeedPx: Float = 0f
  private var autoScrollJob: Job? = null

  val isDragging: Boolean
    get() = draggedUid != null

  /** Lista efectiva a renderizar: usa la vista previa durante el arrastre y [committedPages] en reposo. */
  fun displayedPages(committedPages: List<EditablePdfPage>): List<EditablePdfPage> =
    previewPages ?: committedPages

  fun startDrag(position: Offset, pages: List<EditablePdfPage>) {
    if (pages.size <= 1) return
    val hit = findItemAt(position) ?: return
    val page = pages.getOrNull(hit.index) ?: return
    initialIndex = hit.index
    currentIndex = hit.index
    draggedUid = page.uid
    dragOffset = Offset.Zero
    previewPages = pages
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
  }

  fun onDragBy(delta: Offset) {
    val activeUid = draggedUid ?: return
    val list = previewPages ?: return
    dragOffset += delta

    val visible = gridState.layoutInfo.visibleItemsInfo
    val draggedInfo = visible.firstOrNull { it.key == activeUid || it.index == currentIndex } ?: return
    val centerX = draggedInfo.offset.x + draggedInfo.size.width * 0.5f + dragOffset.x
    val centerY = draggedInfo.offset.y + draggedInfo.size.height * 0.5f + dragOffset.y

    updateAutoScroll(centerY)

    val target =
      visible.firstOrNull { item ->
        item.index != currentIndex &&
          item.index in list.indices &&
          centerX >= item.offset.x &&
          centerX <= item.offset.x + item.size.width &&
          centerY >= item.offset.y &&
          centerY <= item.offset.y + item.size.height
      }

    if (target != null) {
      val from = currentIndex
      val to = target.index
      val next = list.toMutableList().apply { add(to, removeAt(from)) }
      // Compensa el desplazamiento acumulado al intercambiar casillas para evitar saltos bajo el dedo
      val offsetDeltaX = (target.offset.x - draggedInfo.offset.x).toFloat()
      val offsetDeltaY = (target.offset.y - draggedInfo.offset.y).toFloat()
      dragOffset = Offset(dragOffset.x - offsetDeltaX, dragOffset.y - offsetDeltaY)
      currentIndex = to
      previewPages = next
      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
  }

  fun finishDrag() {
    val from = initialIndex
    val to = currentIndex
    resetDragState()
    if (from >= 0 && to >= 0 && from != to) {
      onCommitReorder(from, to)
    }
  }

  fun cancelDrag() {
    resetDragState()
  }

  private fun resetDragState() {
    stopAutoScroll()
    draggedUid = null
    dragOffset = Offset.Zero
    previewPages = null
    initialIndex = -1
    currentIndex = -1
  }

  private fun findItemAt(position: Offset): LazyGridItemInfo? {
    val layoutInfo = gridState.layoutInfo
    val yAdjusted = position.y - layoutInfo.beforeContentPadding
    return layoutInfo.visibleItemsInfo.firstOrNull { item ->
      position.x >= item.offset.x &&
        position.x <= item.offset.x + item.size.width &&
        yAdjusted >= item.offset.y &&
        yAdjusted <= item.offset.y + item.size.height
    } ?: layoutInfo.visibleItemsInfo.firstOrNull { item ->
      position.x >= item.offset.x &&
        position.x <= item.offset.x + item.size.width &&
        position.y >= item.offset.y &&
        position.y <= item.offset.y + item.size.height
    }
  }

  private fun updateAutoScroll(centerY: Float) {
    val viewportEnd = gridState.layoutInfo.viewportEndOffset.toFloat()
    val viewportStart = gridState.layoutInfo.viewportStartOffset.toFloat()
    val edgeThreshold = 110f
    val speed =
      when {
        centerY < viewportStart + edgeThreshold -> -18f
        centerY > viewportEnd - edgeThreshold -> 18f
        else -> 0f
      }
    autoScrollSpeedPx = speed
    if (speed == 0f) {
      stopAutoScroll()
    } else if (autoScrollJob == null) {
      autoScrollJob =
        scope.launch {
          while (isActive && autoScrollSpeedPx != 0f && draggedUid != null) {
            gridState.scrollBy(autoScrollSpeedPx)
            delay(16L)
          }
        }
    }
  }

  private fun stopAutoScroll() {
    autoScrollSpeedPx = 0f
    autoScrollJob?.cancel()
    autoScrollJob = null
  }
}

/** Recuerda el coordinador de arrastre de páginas sincronizado con la cuadrícula del Editor PDF. */
@Composable
fun rememberEditorGridDragState(
  gridState: LazyGridState,
  onCommitReorder: (Int, Int) -> Unit,
): EditorGridDragState {
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  val latestCommit by rememberUpdatedState(onCommitReorder)
  return remember(gridState, scope, haptic) {
    EditorGridDragState(
      gridState = gridState,
      scope = scope,
      haptic = haptic,
      onCommitReorder = { from, to -> latestCommit(from, to) },
    )
  }
}

/** Modificador reutilizable que habilita el reordenamiento por pulsación larga y arrastre. */
@Composable
fun Modifier.editorGridDragReorder(
  dragState: EditorGridDragState,
  pages: List<EditablePdfPage>,
  enabled: Boolean,
): Modifier {
  val latestPages by rememberUpdatedState(pages)
  val latestEnabled by rememberUpdatedState(enabled)
  return this.pointerInput(dragState, enabled) {
    if (!enabled) return@pointerInput
    detectDragGesturesAfterLongPress(
      onDragStart = { startOffset ->
        if (latestEnabled) dragState.startDrag(startOffset, latestPages)
      },
      onDrag = { change, dragAmount ->
        if (dragState.isDragging) {
          change.consume()
          dragState.onDragBy(dragAmount)
        }
      },
      onDragEnd = { dragState.finishDrag() },
      onDragCancel = { dragState.cancelDrag() },
    )
  }
}
