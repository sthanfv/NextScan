package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Segment
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nextscan.app.domain.model.PageComposerLayer
import java.util.Locale

/** Cabecera compacta del Compositor Visual con título, renglones detectados y selector de página. */
@Composable
internal fun PageComposerHeaderBar(
  documentName: String,
  detectedLineCount: Int,
  showLineGuides: Boolean,
  page: Int,
  totalPages: Int,
  onDismiss: () -> Unit,
  onToggleGuides: () -> Unit,
  onChangePage: (Int) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar compositor") }
    Text(
      text = documentName,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (detectedLineCount > 0) {
      FilterChip(
        selected = showLineGuides,
        onClick = onToggleGuides,
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Segment, contentDescription = null, modifier = Modifier.size(15.dp)) },
        label = { Text("Renglones ($detectedLineCount)", maxLines = 1) },
        modifier = Modifier.testTag("chip_guias_renglones"),
      )
    }
    PageStepper(page = page, total = totalPages, onChange = onChangePage)
  }
}

/**
 * Barra compacta del **Compositor Visual Multi-Capa**:
 * permite agregar textos, imágenes, firmas, formas/sellos, resaltados y nuevas hojas,
 * además de ordenar capas con botones claros (**Atrás** / **Al frente**), duplicar, borrar y deshacer/rehacer (`>= 48 dp`).
 */
@Composable
internal fun PageComposerLayerActionStrip(
  layerCount: Int,
  selectedLayer: PageComposerLayer?,
  selectedLayerPosition1Based: Int = 0,
  canUndoLayer: Boolean,
  canRedoLayer: Boolean,
  canAddBlankPage: Boolean,
  canBringForward: Boolean = false,
  canSendBackward: Boolean = false,
  canSelectAllPageText: Boolean = false,
  onSelectAllPageText: () -> Unit = {},
  onAddText: () -> Unit,
  onAddImage: () -> Unit,
  onAddSignature: () -> Unit,
  onAddShapeOrStamp: () -> Unit = {},
  onAddHighlight: () -> Unit,
  onAddBlankPage: () -> Unit,
  onBringForward: () -> Unit = {},
  onSendBackward: () -> Unit = {},
  onDuplicateSelected: () -> Unit,
  onDeleteSelected: () -> Unit,
  onUndoLayer: () -> Unit,
  onRedoLayer: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      AssistChip(
        onClick = onAddText,
        leadingIcon = { Icon(Icons.Rounded.Title, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("+ Texto") },
        modifier = Modifier.testTag("btn_composer_add_text"),
      )
      if (canSelectAllPageText) {
        AssistChip(
          onClick = onSelectAllPageText,
          leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text("Todo") },
          modifier = Modifier.testTag("btn_composer_select_all"),
        )
      }
      AssistChip(
        onClick = onAddShapeOrStamp,
        leadingIcon = { Icon(Icons.Rounded.Category, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("+ Formas") },
        modifier = Modifier.testTag("btn_composer_add_shape"),
      )
      AssistChip(
        onClick = onAddImage,
        leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("+ Imagen") },
        modifier = Modifier.testTag("btn_composer_add_image"),
      )
      AssistChip(
        onClick = onAddSignature,
        leadingIcon = { Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("+ Firma") },
        modifier = Modifier.testTag("btn_composer_add_signature"),
      )
      AssistChip(
        onClick = onAddHighlight,
        leadingIcon = { Icon(Icons.Rounded.BorderColor, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("+ Resaltar") },
        modifier = Modifier.testTag("btn_composer_add_highlight"),
      )
      if (canAddBlankPage) {
        AssistChip(
          onClick = onAddBlankPage,
          leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text("+ Hoja") },
          modifier = Modifier.testTag("btn_composer_add_page"),
        )
      }
    }

    if (selectedLayer != null || canUndoLayer || canRedoLayer || layerCount > 1) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            val selectedLabel =
              when (selectedLayer) {
                is PageComposerLayer.TextBox -> "Texto"
                is PageComposerLayer.ImageBox -> "Imagen"
                is PageComposerLayer.SignatureBox -> "Firma"
                is PageComposerLayer.HighlightBox -> "Resaltado"
                is PageComposerLayer.ShapeBox -> selectedLayer.kind.labelEs
                is PageComposerLayer.StampBox -> "Sello «${selectedLayer.label}»"
                null -> "$layerCount elemento(s)"
              }
            val depthSuffix =
              if (selectedLayer != null && layerCount > 1 && selectedLayerPosition1Based > 0) {
                " • Capa $selectedLayerPosition1Based/$layerCount"
              } else if (selectedLayer != null) {
                " ($layerCount)"
              } else {
                ""
              }
            Text(
              text = "$selectedLabel$depthSuffix",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                enabled = canUndoLayer,
                onClick = onUndoLayer,
                modifier = Modifier.testTag("btn_composer_undo"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer cambio", modifier = Modifier.size(20.dp))
              }
              IconButton(
                enabled = canRedoLayer,
                onClick = onRedoLayer,
                modifier = Modifier.testTag("btn_composer_redo"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer cambio", modifier = Modifier.size(20.dp))
              }
              if (selectedLayer != null) {
                IconButton(
                  onClick = onDuplicateSelected,
                  modifier = Modifier.testTag("btn_composer_duplicate"),
                ) {
                  Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicar elemento", modifier = Modifier.size(19.dp))
                }
                IconButton(
                  enabled = true,
                  onClick = onDeleteSelected,
                  modifier = Modifier.testTag("btn_composer_delete"),
                ) {
                  Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Quitar elemento",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }
          }

          if (selectedLayer != null && layerCount > 1) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                Icons.Rounded.Layers,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = "Orden de capa:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                enabled = canSendBackward,
                onClick = onSendBackward,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_composer_send_back"),
              ) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Atrás", maxLines = 1)
              }
              TextButton(
                enabled = canBringForward,
                onClick = onBringForward,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_composer_bring_front"),
              ) {
                Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Al frente", maxLines = 1)
              }
            }
          }
        }
      }
    }
  }
}

/** Barra inferior Material 3 del Compositor de Página con botones contextuales accesibles (`>= 48 dp`). */
@Composable
internal fun PageComposerBottomBar(
  selectedTextLayer: PageComposerLayer.TextBox?,
  selectedLayer: PageComposerLayer? = selectedTextLayer,
  applicableLayerCount: Int,
  fontSizePt: Float,
  isDownloadingFont: Boolean,
  onOpenTextBubble: () -> Unit,
  onOpenStyleSheet: () -> Unit,
  onOpenVectorStyleSheet: () -> Unit = {},
  onConfirmApply: () -> Unit,
) {
  val hasText = selectedTextLayer?.text?.isNotBlank() == true
  val coverBg = selectedTextLayer?.coverBackground == true
  val isVectorSelected = selectedLayer is PageComposerLayer.ShapeBox || selectedLayer is PageComposerLayer.StampBox

  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedButton(
      onClick = onOpenTextBubble,
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
      modifier = Modifier.testTag("btn_abrir_burbuja_texto"),
    ) {
      Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(5.dp))
      Text(if (!hasText) "Escribir" else "Editar texto", maxLines = 1)
    }

    FilledTonalButton(
      onClick = if (isVectorSelected) onOpenVectorStyleSheet else onOpenStyleSheet,
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
      modifier = Modifier.testTag("btn_abrir_panel_estilo"),
    ) {
      Icon(
        imageVector = if (isVectorSelected) Icons.Rounded.Palette else Icons.Rounded.FormatSize,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      val styleLabel =
        when (selectedLayer) {
          is PageComposerLayer.ShapeBox -> "Forma"
          is PageComposerLayer.StampBox -> "Sello"
          else -> {
            val ptShort = String.format(Locale.US, "%.1f", fontSizePt).removeSuffix(".0")
            "Estilo (${ptShort}pt)"
          }
        }
      Text(styleLabel, maxLines = 1)
    }

    Button(
      enabled = applicableLayerCount > 0 && !isDownloadingFont,
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
      onClick = onConfirmApply,
      modifier = Modifier.weight(1f).testTag("btn_aplicar_texto_pdf"),
    ) {
      val label =
        when {
          applicableLayerCount > 1 -> "Aplicar ($applicableLayerCount)"
          !hasText && coverBg -> "Aplicar corrector"
          else -> "Aplicar"
        }
      Text(text = label, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
  }
}
