package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.ui.theme.nextScanSheetContainerColor
import com.nextscan.app.ui.theme.nextScanStrings
import com.nextscan.app.ui.theme.tr

/**
 * Bandeja táctil compacta incrustada sobre el teclado virtual para deslizar día, mes, año, hora y
 * minuto con inercia suave y háptica sin abandonar la edición directa sobre la hoja.
 */
@Composable
internal fun TactileDateTimeInlineTray(
  initial: TactileDateTimeSelection = remember { TactileDateTimeSelection.now(includeTime = false) },
  onApplyText: (String) -> Unit,
  onClose: () -> Unit,
) {
  var selection by remember { mutableStateOf(initial.coerceValid()) }
  val isEn = nextScanStrings().isEnglish

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).testTag("bandeja_fecha_hora_tactil"),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        ) {
          Text(
            text = selection.formatCompact(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).testTag("preview_fecha_hora_tactil"),
          )
        }
        FilterChip(
          selected = selection.includeTime,
          onClick = { selection = selection.copy(includeTime = !selection.includeTime) },
          leadingIcon = { Icon(Icons.Rounded.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("Hora", "Time"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("chip_incluir_hora"),
        )
        AssistChip(
          onClick = { selection = TactileDateTimeSelection.now(includeTime = selection.includeTime) },
          leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("Ahora", "Now"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_fecha_ahora"),
        )
      }
      Button(
        onClick = { onApplyText(selection.formatCompact()) },
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_aplicar_fecha_hora"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
        Text(tr(" Insertar", " Insert"), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      IconButton(onClick = onClose, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
        Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar selector", "Close picker"), modifier = Modifier.size(18.dp))
      }
    }

    TactileDateTimeWheelsRow(
      selection = selection,
      isEnglish = isEn,
      onSelectionChange = { selection = it.coerceValid() },
    )
  }
}

/**
 * Hoja modal Material 3 adaptativa con tambores táctiles deslizables para ajustar fecha y hora en
 * sellos vectoriales, firmas manuscritas y párrafos del redactor profesional.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TactileDateTimePickerSheet(
  title: String,
  initial: TactileDateTimeSelection,
  useLongFormat: Boolean = false,
  confirmLabel: String = tr("Aplicar", "Apply"),
  onDismiss: () -> Unit,
  onConfirm: (TactileDateTimeSelection, String) -> Unit,
) {
  @Suppress("DEPRECATION")
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val isEn = nextScanStrings().isEnglish
  var selection by remember(initial) { mutableStateOf(initial.coerceValid()) }
  val previewText = if (useLongFormat) selection.formatLongDocument(isEn) else selection.formatCompact()

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = nextScanSheetContainerColor(),
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("sheet_fecha_hora_tactil"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 560.dp)
          .align(Alignment.CenterHorizontally)
          .padding(horizontal = 20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
          Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar selector", "Close picker"))
        }
      }

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
          Text(
            text = tr("Desliza cada columna con el dedo para ajustar", "Slide each wheel smoothly with your finger"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = previewText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("preview_fecha_hora_tactil"),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilterChip(
          selected = selection.includeTime,
          onClick = { selection = selection.copy(includeTime = !selection.includeTime) },
          leadingIcon = { Icon(Icons.Rounded.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("Incluir hora", "Include time"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("chip_incluir_hora"),
        )
        AssistChip(
          onClick = { selection = TactileDateTimeSelection.now(includeTime = selection.includeTime) },
          leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("Hoy / Ahora", "Today / Now"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_fecha_ahora"),
        )
      }

      TactileDateTimeWheelsRow(
        selection = selection,
        isEnglish = isEn,
        onSelectionChange = { selection = it.coerceValid() },
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
          Text(tr("Cancelar", "Cancel"))
        }
        Button(
          onClick = { onConfirm(selection, previewText) },
          modifier = Modifier.heightIn(min = 48.dp).testTag("btn_aplicar_fecha_hora"),
        ) {
          Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
          Text(" $confirmLabel")
        }
      }
      Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}
