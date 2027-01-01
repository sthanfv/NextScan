package com.nextscan.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.tr
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val WHEEL_ROW_HEIGHT = 48.dp

/**
 * Fila de tambores táctiles deslizables para Día, Mes, Año y (cuando está activo) Hora y Minuto,
 * con inercia magnética (`rememberSnapFlingBehavior`), háptica y toque directo de `48 dp`.
 */
@Composable
internal fun TactileDateTimeWheelsRow(
  selection: TactileDateTimeSelection,
  isEnglish: Boolean,
  onSelectionChange: (TactileDateTimeSelection) -> Unit,
) {
  val dayCount = TactileDateTimeSelection.daysInMonth(selection.year, selection.month)
  val dayItems = remember(dayCount) { (1..dayCount).map { String.format(Locale.US, "%02d", it) } }
  val monthItems = if (isEnglish) MONTHS_SHORT_EN else MONTHS_SHORT_ES
  val yearItems = remember { (MIN_PICKER_YEAR..MAX_PICKER_YEAR).map { it.toString() } }
  val hourItems = remember { (0..23).map { String.format(Locale.US, "%02d", it) } }
  val minuteItems = remember { (0..59).map { String.format(Locale.US, "%02d", it) } }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    TactileWheelColumn(
      title = tr("Día", "Day"),
      items = dayItems,
      selectedIndex = (selection.day - 1).coerceIn(0, dayItems.lastIndex),
      onSelectedIndexChange = { idx -> onSelectionChange(selection.copy(day = idx + 1)) },
      modifier = Modifier.weight(1f).testTag("wheel_fecha_dia"),
    )
    TactileWheelColumn(
      title = tr("Mes", "Month"),
      items = monthItems,
      selectedIndex = (selection.month - 1).coerceIn(0, 11),
      onSelectedIndexChange = { idx -> onSelectionChange(selection.copy(month = idx + 1)) },
      modifier = Modifier.weight(1.1f).testTag("wheel_fecha_mes"),
    )
    TactileWheelColumn(
      title = tr("Año", "Year"),
      items = yearItems,
      selectedIndex = (selection.year - MIN_PICKER_YEAR).coerceIn(0, yearItems.lastIndex),
      onSelectedIndexChange = { idx -> onSelectionChange(selection.copy(year = MIN_PICKER_YEAR + idx)) },
      modifier = Modifier.weight(1.2f).testTag("wheel_fecha_anio"),
    )
    AnimatedVisibility(
      visible = selection.includeTime,
      enter = fadeIn() + expandHorizontally(),
      exit = fadeOut() + shrinkHorizontally(),
    ) {
      Row(
        modifier = Modifier.widthIn(min = 112.dp, max = 148.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TactileWheelColumn(
          title = tr("Hora", "Hour"),
          items = hourItems,
          selectedIndex = selection.hour.coerceIn(0, 23),
          onSelectedIndexChange = { idx -> onSelectionChange(selection.copy(hour = idx)) },
          modifier = Modifier.weight(1f).testTag("wheel_hora_h"),
        )
        Text(
          text = ":",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(top = 16.dp),
        )
        TactileWheelColumn(
          title = tr("Min", "Min"),
          items = minuteItems,
          selectedIndex = selection.minute.coerceIn(0, 59),
          onSelectedIndexChange = { idx -> onSelectionChange(selection.copy(minute = idx)) },
          modifier = Modifier.weight(1f).testTag("wheel_hora_m"),
        )
      }
    }
  }
}

@Composable
private fun TactileWheelColumn(
  title: String,
  items: List<String>,
  selectedIndex: Int,
  onSelectedIndexChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val safeSelected = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
  val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeSelected)
  val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val latestOnChange by rememberUpdatedState(onSelectedIndexChange)
  val latestSelected by rememberUpdatedState(safeSelected)
  val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow

  LaunchedEffect(safeSelected, items.size) {
    if (!listState.isScrollInProgress && listState.firstVisibleItemIndex != safeSelected) {
      listState.scrollToItem(safeSelected)
    }
  }

  LaunchedEffect(listState, items.size) {
    snapshotFlow {
      val idx = listState.firstVisibleItemIndex
      val offset = listState.firstVisibleItemScrollOffset
      val halfRowPx = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.div(2) ?: 24
      val centered = if (offset > halfRowPx) idx + 1 else idx
      centered.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    }.distinctUntilChanged().collect { centeredIdx ->
      if (centeredIdx != latestSelected) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        latestOnChange(centeredIdx)
      }
    }
  }

  Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(WHEEL_ROW_HEIGHT * 3)
          .clip(RoundedCornerShape(14.dp))
          .background(surfaceBg.copy(alpha = 0.65f))
          .semantics { contentDescription = title },
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .height(WHEEL_ROW_HEIGHT)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
      )
      LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = WHEEL_ROW_HEIGHT),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(WHEEL_ROW_HEIGHT * 3)
            .drawWithContent {
              drawContent()
              drawRect(
                brush =
                  Brush.verticalGradient(
                    0.0f to surfaceBg.copy(alpha = 0.88f),
                    0.28f to Color.Transparent,
                    0.72f to Color.Transparent,
                    1.0f to surfaceBg.copy(alpha = 0.88f),
                  ),
              )
            },
      ) {
        items(items.size) { index ->
          val isCenter = index == safeSelected
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(WHEEL_ROW_HEIGHT)
                .clickable {
                  if (index != safeSelected) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnChange(index)
                    scope.launch { listState.animateScrollToItem(index) }
                  }
                },
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = items[index],
              style = if (isCenter) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
              fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Normal,
              color =
                if (isCenter) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
