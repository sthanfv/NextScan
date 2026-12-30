package com.nextscan.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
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
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import com.nextscan.app.core.GlassTier
import com.nextscan.app.data.ocr.PageSelectionMode
import com.nextscan.app.domain.model.PageComposerLayer
import com.nextscan.app.ui.theme.LocalGlassTier
import com.nextscan.app.ui.theme.NextScanGlassSurface
import com.nextscan.app.ui.theme.tr
import java.util.Locale

/** Cabecera compacta única del Compositor Visual con cierre, deshacer/rehacer, páginas y botón Guardar/Aplicar. */
@Composable
internal fun PageComposerHeaderBar(
  documentName: String,
  detectedLineCount: Int,
  detectedParagraphCount: Int,
  selectionMode: PageSelectionMode,
  page: Int,
  totalPages: Int,
  onDismiss: () -> Unit,
  onSelectMode: (PageSelectionMode) -> Unit,
  onSelectAllPageText: () -> Unit,
  onChangePage: (Int) -> Unit,
  canUndo: Boolean = false,
  canRedo: Boolean = false,
  onUndo: (() -> Unit)? = null,
  onRedo: (() -> Unit)? = null,
  applicableCount: Int = 0,
  isBusyApplying: Boolean = false,
  onConfirmApply: (() -> Unit)? = null,
  onOpenQuickGuide: (() -> Unit)? = null,
) {
  val headerGlassTier = if (LocalGlassTier.current == GlassTier.FLAT) GlassTier.FLAT else GlassTier.LITE
  NextScanGlassSurface(
    shape = RoundedCornerShape(20.dp),
    overrideTier = headerGlassTier,
    modifier = Modifier.fillMaxWidth().testTag("cabecera_cristal_compositor"),
  ) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    IconButton(onClick = onDismiss) {
      Icon(Icons.Rounded.Close, contentDescription = tr("Cerrar compositor", "Close editor"))
    }
    if (onUndo != null && onRedo != null) {
      IconButton(
        enabled = canUndo,
        onClick = onUndo,
        modifier = Modifier.size(38.dp).testTag("btn_composer_undo"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = tr("Deshacer cambio", "Undo"), modifier = Modifier.size(19.dp))
      }
      IconButton(
        enabled = canRedo,
        onClick = onRedo,
        modifier = Modifier.size(38.dp).testTag("btn_composer_redo"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = tr("Rehacer cambio", "Redo"), modifier = Modifier.size(19.dp))
      }
    }
    if (detectedLineCount > 0) {
      Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
        PageSelectionModeMenuChip(
          selectionMode = selectionMode,
          paragraphCount = detectedParagraphCount.coerceAtLeast(1),
          lineCount = detectedLineCount,
          onSelectMode = onSelectMode,
          onSelectAllPageText = onSelectAllPageText,
        )
      }
    } else {
      Text(
        text = documentName,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    }
    PageStepper(page = page, total = totalPages, onChange = onChangePage)
    if (onOpenQuickGuide != null) {
      IconButton(
        onClick = onOpenQuickGuide,
        modifier = Modifier.size(38.dp).testTag("btn_composer_guia"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.HelpOutline,
          contentDescription = tr("Guía rápida del editor", "Quick editor guide"),
          modifier = Modifier.size(19.dp),
        )
      }
    }
    if (onConfirmApply != null) {
      Button(
        enabled = applicableCount > 0 && !isBusyApplying,
        onClick = onConfirmApply,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_aplicar_texto_pdf"),
      ) {
        val label =
          if (applicableCount > 1) tr("Guardar ($applicableCount)", "Save ($applicableCount)")
          else tr("Guardar", "Save")
        Text(text = label, fontWeight = FontWeight.SemiBold, maxLines = 1)
      }
    }
  }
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
        label = { Text(tr("+ Texto", "+ Text")) },
        modifier = Modifier.testTag("btn_composer_add_text"),
      )
      AssistChip(
        onClick = onAddShapeOrStamp,
        leadingIcon = { Icon(Icons.Rounded.Category, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("+ Formas", "+ Shapes")) },
        modifier = Modifier.testTag("btn_composer_add_shape"),
      )
      AssistChip(
        onClick = onAddImage,
        leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("+ Imagen", "+ Image")) },
        modifier = Modifier.testTag("btn_composer_add_image"),
      )
      AssistChip(
        onClick = onAddSignature,
        leadingIcon = { Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("+ Firma", "+ Sign")) },
        modifier = Modifier.testTag("btn_composer_add_signature"),
      )
      AssistChip(
        onClick = onAddHighlight,
        leadingIcon = { Icon(Icons.Rounded.BorderColor, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text(tr("+ Resaltar", "+ Highlight")) },
        modifier = Modifier.testTag("btn_composer_add_highlight"),
      )
      if (canAddBlankPage) {
        AssistChip(
          onClick = onAddBlankPage,
          leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
          label = { Text(tr("+ Hoja", "+ Page")) },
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
                is PageComposerLayer.TextBox -> if (selectedLayer.isErasePatch) tr("Zona borrada", "Erased area") else tr("Texto", "Text")
                is PageComposerLayer.ImageBox -> tr("Imagen", "Image")
                is PageComposerLayer.SignatureBox -> tr("Firma", "Signature")
                is PageComposerLayer.HighlightBox -> tr("Resaltado", "Highlight")
                is PageComposerLayer.ShapeBox -> tr(selectedLayer.kind.labelEs, selectedLayer.kind.labelEn)
                is PageComposerLayer.StampBox -> tr("Sello «${selectedLayer.label}»", "Stamp \"${selectedLayer.label}\"")
                null -> tr("$layerCount elemento(s)", "$layerCount item(s)")
              }
            val depthSuffix =
              if (selectedLayer != null && layerCount > 1 && selectedLayerPosition1Based > 0) {
                tr(" • Capa $selectedLayerPosition1Based/$layerCount", " • Layer $selectedLayerPosition1Based/$layerCount")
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
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = tr("Deshacer cambio", "Undo"), modifier = Modifier.size(20.dp))
              }
              IconButton(
                enabled = canRedoLayer,
                onClick = onRedoLayer,
                modifier = Modifier.testTag("btn_composer_redo"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = tr("Rehacer cambio", "Redo"), modifier = Modifier.size(20.dp))
              }
              if (selectedLayer != null) {
                IconButton(
                  onClick = onDuplicateSelected,
                  modifier = Modifier.testTag("btn_composer_duplicate"),
                ) {
                  Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Duplicar elemento", "Duplicate item"), modifier = Modifier.size(19.dp))
                }
                IconButton(
                  enabled = true,
                  onClick = onDeleteSelected,
                  modifier = Modifier.testTag("btn_composer_delete"),
                ) {
                  Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = tr("Quitar elemento", "Remove item"),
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
                text = tr("Orden de capa:", "Layer order:"),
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
                Text(tr("Atrás", "Send back"), maxLines = 1)
              }
              TextButton(
                enabled = canBringForward,
                onClick = onBringForward,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_composer_bring_front"),
              ) {
                Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text(tr("Al frente", "Bring front"), maxLines = 1)
              }
            }
          }
        }
      }
    }
  }
}
