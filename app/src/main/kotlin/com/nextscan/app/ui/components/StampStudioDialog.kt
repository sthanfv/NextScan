package com.nextscan.app.ui.components

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nextscan.app.core.DocumentSecurityValidator
import com.nextscan.app.data.storage.StampLibraryStore
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.domain.model.SavedStampAsset
import com.nextscan.app.ui.theme.AdaptiveSingleLineText
import com.nextscan.app.ui.theme.ProvideNextScanDisplayProfile
import com.nextscan.app.ui.theme.nextScanStrings
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Diálogo a pantalla completa **Estudio de Sellos y Firmas Limpias (Fase 3)**:
 * importa una foto mediante Android Photo Picker (cero permisos), elimina el fondo blanco con
 * deslizador de umbral (`60..245`) a PNG transparente y administra la biblioteca **«Mis sellos»**.
 */
@Composable
fun StampStudioDialog(
  document: PdfDocumentEntry,
  savedStamps: List<SavedStampAsset>,
  onSaveStamp: (String, ByteArray) -> Unit,
  onDeleteStamp: (String) -> Unit,
  onStampOntoPdf: (SavedStampAsset, Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val s = nextScanStrings()
  val context = LocalContext.current
  var rawPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
  var threshold by remember { mutableIntStateOf(205) }
  var tintMode by remember { mutableIntStateOf(0) }
  var stampLabel by remember { mutableStateOf("") }
  var page1 by remember { mutableIntStateOf(1) }
  var errorMsg by remember { mutableStateOf<String?>(null) }

  var cleanedPng by remember { mutableStateOf<ByteArray?>(null) }
  var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
  var isProcessingPreview by remember { mutableStateOf(false) }

  val tintArgb =
    when (tintMode) {
      1 -> 0xFF0A3D91.toInt()
      2 -> 0xFF111827.toInt()
      3 -> 0xFFB91C1C.toInt()
      else -> null
    }
  LaunchedEffect(rawPhotoBytes, threshold, tintArgb) {
    val bytes = rawPhotoBytes
    if (bytes == null) {
      cleanedPng = null
      previewBitmap = null
      isProcessingPreview = false
      return@LaunchedEffect
    }
    isProcessingPreview = true
    errorMsg = null
    delay(60L)
    val computed = withContext(Dispatchers.Default) {
      StampLibraryStore.extractTransparentStampPng(bytes, threshold, tintArgb).map { png ->
        png to BitmapFactory.decodeByteArray(png, 0, png.size)?.asImageBitmap()
      }
    }
    cleanedPng = computed.getOrNull()?.first
    previewBitmap = computed.getOrNull()?.second
    errorMsg = computed.exceptionOrNull()?.message
    isProcessingPreview = false
  }

  val scope = rememberCoroutineScope()
  val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    errorMsg = null
    scope.launch {
      val loaded = withContext(Dispatchers.IO) {
        runCatching {
          context.contentResolver.openInputStream(uri)?.use { stream ->
            DocumentSecurityValidator.readStreamBounded(stream, 12 * 1024 * 1024)
          } ?: throw IllegalArgumentException("No se pudo abrir la imagen seleccionada.")
        }
      }
      loaded.onSuccess { bytes -> rawPhotoBytes = bytes }
        .onFailure { err -> errorMsg = err.message ?: "No se pudo leer la imagen." }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    ProvideNextScanDisplayProfile {
      Surface(
        modifier = Modifier.fillMaxSize().testTag("dialogo_estudio_sellos_fase3"),
        color = MaterialTheme.colorScheme.background,
      ) {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Approval, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
              AdaptiveSingleLineText(
                text = s.tr("Estudio de Sellos y Firmas", "Stamps & Clean Signatures"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              AdaptiveSingleLineText(
                text = document.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_cerrar_sellos"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = s.tr("Cerrar estudio", "Close studio"))
            }
          }

          LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("lista_estudio_sellos"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            item {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                  OutlinedButton(
                    onClick = {
                      photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_importar_foto_sello"),
                  ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                    Text(
                      s.tr("Elegir foto de sello o firma", "Pick stamp or signature photo"),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(start = 8.dp),
                    )
                  }

                  errorMsg?.let { msg ->
                    Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                  }

                  if (isProcessingPreview || previewBitmap != null) {
                    Box(
                      modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFE2E8F0)),
                      contentAlignment = Alignment.Center,
                    ) {
                      previewBitmap?.let { bmp ->
                        Image(
                          bitmap = bmp,
                          contentDescription = s.tr("Vista previa del sello sin fondo", "Transparent stamp preview"),
                          contentScale = ContentScale.Fit,
                          modifier = Modifier.fillMaxSize().padding(8.dp),
                        )
                      }
                      if (isProcessingPreview) {
                        CircularProgressIndicator(
                          modifier = Modifier.size(28.dp).testTag("sello_procesando_preview"),
                          strokeWidth = 2.5.dp,
                        )
                      }
                    }
                  }

                  Text(s.tr("Umbral de limpieza de fondo: $threshold", "Background cleanup threshold: $threshold"), style = MaterialTheme.typography.labelLarge)
                  Box(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("slider_umbral_sello"), contentAlignment = Alignment.Center) {
                    Slider(
                      value = threshold.toFloat(),
                      onValueChange = { threshold = it.toInt().coerceIn(60, 245) },
                      valueRange = 60f..245f,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                  Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(s.tr("Original", "Original"), s.tr("Azul", "Blue"), s.tr("Negro", "Black"), s.tr("Rojo", "Red")).forEachIndexed { idx, lbl ->
                      FilterChip(
                        selected = tintMode == idx,
                        onClick = { tintMode = idx },
                        label = { Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("chip_tinta_sello_$idx"),
                      )
                    }
                  }
                  OutlinedTextField(
                    value = stampLabel,
                    onValueChange = { stampLabel = it.take(40) },
                    label = { Text(s.tr("Nombre para «Mis sellos»", "Name for My stamps")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_nombre_sello"),
                  )
                  Button(
                    onClick = {
                      cleanedPng?.let { bytes ->
                        onSaveStamp(stampLabel.ifBlank { s.tr("Sello", "Stamp") }, bytes)
                        stampLabel = ""
                      }
                    },
                    enabled = cleanedPng != null && !isProcessingPreview,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_guardar_sello_biblioteca"),
                  ) {
                    Text(s.tr("Guardar en «Mis sellos»", "Save to My stamps"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                }
              }
            }

            item {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  s.tr("Mis sellos (${savedStamps.size})", "My stamps (${savedStamps.size})"),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.weight(1f),
                )
                if (document.pageCount > 1) {
                  Text(s.tr("Pág. $page1", "Pg $page1"), style = MaterialTheme.typography.labelLarge)
                }
              }
              if (document.pageCount > 1) {
                Slider(
                  value = page1.toFloat(),
                  onValueChange = { page1 = it.toInt().coerceIn(1, document.pageCount) },
                  valueRange = 1f..document.pageCount.toFloat(),
                  steps = (document.pageCount - 2).coerceAtLeast(0),
                  modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                )
              }
            }

            if (savedStamps.isEmpty()) {
              item {
                Text(
                  s.tr("Aún no tienes sellos guardados. Importa una foto arriba para limpiar su fondo.", "No saved stamps yet."),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(vertical = 6.dp),
                )
              }
            } else {
              items(savedStamps, key = { it.id }) { stamp ->
                SavedStampRow(
                  stamp = stamp,
                  onApply = { onStampOntoPdf(stamp, page1) },
                  onDelete = { onDeleteStamp(stamp.id) },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SavedStampRow(
  stamp: SavedStampAsset,
  onApply: () -> Unit,
  onDelete: () -> Unit,
) {
  val s = nextScanStrings()
  val thumb by
    produceState<ImageBitmap?>(initialValue = null, key1 = stamp.filePath) {
      value =
        withContext(Dispatchers.IO) {
          runCatching {
            val f = File(stamp.filePath)
            if (!f.isFile) return@runCatching null
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, b)
            var sample = 1
            val longest = maxOf(b.outWidth, b.outHeight)
            while (longest / (sample * 2) >= 192) sample *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
          }.getOrNull()
        }
    }
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().testTag("item_sello_${stamp.label}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE2E8F0)),
        contentAlignment = Alignment.Center,
      ) {
        thumb?.let { bmp ->
          Image(bmp, contentDescription = stamp.label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
        }
      }
      Text(
        stamp.label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      OutlinedButton(
        onClick = onApply,
        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_estampar_sello_${stamp.label}"),
      ) {
        Text(s.tr("Estampar", "Stamp"), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      IconButton(
        onClick = onDelete,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("btn_borrar_sello_${stamp.label}"),
      ) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = s.tr("Eliminar sello", "Delete stamp"))
      }
    }
  }
}
