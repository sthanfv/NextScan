package com.nextscan.app.ui.components

import androidx.compose.runtime.Immutable
import com.nextscan.app.domain.model.PageComposerLayer
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Retraso estándar de autoguardado (`3 s`) tras la última edición sobre una página. */
internal const val AUTOSAVE_DEBOUNCE_MS = 3_000L

/** Estado discreto y comprensible del autoguardado mostrado en la cabecera del editor. */
@Immutable
internal sealed interface AutoSaveUiState {
  data object Idle : AutoSaveUiState

  data class Pending(val pageNumber: Int) : AutoSaveUiState

  data class Saving(val pageNumber: Int) : AutoSaveUiState

  data class Saved(val savedAtMs: Long, val pageNumber: Int) : AutoSaveUiState

  data class Error(val message: String, val pageNumber: Int) : AutoSaveUiState
}

/**
 * Coordinador serializado de autoguardado con debounce (`3 s`) y fusión por página:
 * - Si el usuario edita varias veces la misma página dentro de la ventana de espera (o mientras
 *   se está escribiendo un guardado anterior), solo se persiste la **última revisión** sin apilar
 *   ni duplicar acciones.
 * - Mantiene firma SHA-256 por página para omitir escrituras redundantes y bloqueos de doble toque.
 */
internal class DirectStudioAutoSaveController(
  private val scope: CoroutineScope,
  private val debounceMs: Long = AUTOSAVE_DEBOUNCE_MS,
  private val clockMs: () -> Long = { System.currentTimeMillis() },
  private val onPersist: suspend (Map<Int, List<PageComposerLayer>>) -> Result<Unit>,
) {
  private val mutex = Mutex()
  private val pendingByPage = LinkedHashMap<Int, List<PageComposerLayer>>()
  private val lastSavedSignatures = HashMap<Int, String>()
  private val lastCommittedPdfSignatures = HashMap<Int, String>()
  private val revisionByPage = HashMap<Int, Long>()
  private var debounceJob: Job? = null
  private var activeSnapshot: Map<Int, List<PageComposerLayer>> = emptyMap()

  private val _uiState = MutableStateFlow<AutoSaveUiState>(AutoSaveUiState.Idle)
  val uiState: StateFlow<AutoSaveUiState> = _uiState.asStateFlow()

  private val _pendingPageCount = MutableStateFlow(0)
  val pendingPageCount: StateFlow<Int> = _pendingPageCount.asStateFlow()

  /** Precarga la firma ya guardada al restaurar un borrador para evitar un guardado inmediato redundante. */
  fun seedRestoredPages(restoredPages: Map<Int, List<PageComposerLayer>>) {
    activeSnapshot = restoredPages.toMap()
    restoredPages.forEach { (page, list) ->
      lastSavedSignatures[page] = computeLayersSignature(list)
      revisionByPage[page] = (revisionByPage[page] ?: 0L) + 1L
    }
    if (restoredPages.isNotEmpty()) {
      _uiState.value = AutoSaveUiState.Saved(clockMs(), restoredPages.keys.first())
    }
  }

  /** Registra cambios en [pageNumber], fusionando con cualquier revisión pendiente y reiniciando el debounce. */
  fun notifyPageChanged(pageNumber: Int, layers: List<PageComposerLayer>) {
    val sig = computeLayersSignature(layers)
    val updatedAll = activeSnapshot.toMutableMap()
    if (layers.isEmpty()) updatedAll.remove(pageNumber) else updatedAll[pageNumber] = layers
    activeSnapshot = updatedAll

    if (lastSavedSignatures[pageNumber] == sig) {
      pendingByPage.remove(pageNumber)
      _pendingPageCount.value = pendingByPage.size
      if (pendingByPage.isEmpty()) {
        debounceJob?.cancel()
        if (_uiState.value is AutoSaveUiState.Pending) {
          _uiState.value =
            if (lastSavedSignatures.values.any { it != EMPTY_SIG }) {
              AutoSaveUiState.Saved(clockMs(), pageNumber)
            } else {
              AutoSaveUiState.Idle
            }
        }
      }
      return
    }

    pendingByPage[pageNumber] = layers
    revisionByPage[pageNumber] = (revisionByPage[pageNumber] ?: 0L) + 1L
    _pendingPageCount.value = pendingByPage.size
    _uiState.value = AutoSaveUiState.Pending(pageNumber)
    debounceJob?.cancel()
    debounceJob =
      scope.launch {
        delay(debounceMs)
        flushPendingInternal()
      }
  }

  /** Ejecuta de inmediato el guardado de las páginas pendientes sin esperar al temporizador. */
  fun flushNow() {
    debounceJob?.cancel()
    if (pendingByPage.isEmpty()) return
    scope.launch { flushPendingInternal() }
  }

  /**
   * Fuerza y **espera** el volcado completo de todas las páginas pendientes a disco antes de salir
   * del editor o de insertar una hoja estructural, eliminando pérdidas por debounce.
   */
  suspend fun flushAndWait(fallbackSnapshot: Map<Int, List<PageComposerLayer>>? = null): Boolean {
    debounceJob?.cancel()
    if (fallbackSnapshot != null) {
      activeSnapshot = fallbackSnapshot.filterValues { it.isNotEmpty() }
      fallbackSnapshot.forEach { (p, list) ->
        val sig = computeLayersSignature(list)
        if (list.isNotEmpty() && lastSavedSignatures[p] != sig && lastCommittedPdfSignatures[p] != sig) {
          pendingByPage[p] = list
          revisionByPage[p] = (revisionByPage[p] ?: 0L) + 1L
        }
      }
      _pendingPageCount.value = pendingByPage.size
    }
    if (pendingByPage.isEmpty()) return true
    flushPendingInternal()
    return _uiState.value !is AutoSaveUiState.Error
  }

  /** Desplaza `+1` las claves de página `>= insertAt1Based` al insertar una hoja antes de la actual. */
  fun remapPagesAfterInsert(insertAt1Based: Int) {
    if (insertAt1Based <= 0) return
    fun <V> shiftMap(src: Map<Int, V>): LinkedHashMap<Int, V> {
      val out = LinkedHashMap<Int, V>()
      src.forEach { (p, v) -> out[if (p >= insertAt1Based) p + 1 else p] = v }
      return out
    }
    val nextPending = shiftMap(pendingByPage)
    pendingByPage.clear()
    pendingByPage.putAll(nextPending)
    val nextSaved = shiftMap(lastSavedSignatures)
    lastSavedSignatures.clear()
    lastSavedSignatures.putAll(nextSaved)
    val nextCommitted = shiftMap(lastCommittedPdfSignatures)
    lastCommittedPdfSignatures.clear()
    lastCommittedPdfSignatures.putAll(nextCommitted)
    val nextRev = shiftMap(revisionByPage)
    revisionByPage.clear()
    revisionByPage.putAll(nextRev)
    activeSnapshot = shiftMap(activeSnapshot)
    _pendingPageCount.value = pendingByPage.size
  }

  /**
   * Captura y limpia las páginas pendientes para volcarlas en un scope independiente al cerrar
   * la pantalla (`onDispose`), evitando que la cancelación de Compose pierda cambios recientes.
   */
  fun drainSnapshotForDisposal(): Map<Int, List<PageComposerLayer>>? {
    debounceJob?.cancel()
    if (pendingByPage.isEmpty()) return null
    val snapshot = activeSnapshot.toMap()
    pendingByPage.clear()
    _pendingPageCount.value = 0
    return snapshot
  }

  /** Reintenta el guardado tras un fallo previo de disco. */
  fun retryLastSave() {
    val err = _uiState.value as? AutoSaveUiState.Error ?: return
    if (pendingByPage.isEmpty()) {
      pendingByPage[err.pageNumber] = activeSnapshot[err.pageNumber].orEmpty()
      _pendingPageCount.value = pendingByPage.size
    }
    flushNow()
  }

  /** Verifica si el lote PDF de [pageNumber] aporta cambios reales frente al último `Guardar` exitoso. */
  fun shouldCommitToPdf(pageNumber: Int, applicableLayers: List<PageComposerLayer>): Boolean {
    if (applicableLayers.isEmpty()) return false
    return lastCommittedPdfSignatures[pageNumber] != computeLayersSignature(applicableLayers)
  }

  /** Marca la página como aplicada al PDF definitivo y limpia cualquier autoguardado obsoleto. */
  fun markPdfCommitted(pageNumber: Int, applicableLayers: List<PageComposerLayer>) {
    val sig = computeLayersSignature(applicableLayers)
    lastCommittedPdfSignatures[pageNumber] = sig
    lastSavedSignatures[pageNumber] = sig
    revisionByPage[pageNumber] = (revisionByPage[pageNumber] ?: 0L) + 1L
    pendingByPage.remove(pageNumber)
    activeSnapshot = activeSnapshot.toMutableMap().apply { remove(pageNumber) }
    _pendingPageCount.value = pendingByPage.size
    if (pendingByPage.isEmpty()) debounceJob?.cancel()
    _uiState.value = AutoSaveUiState.Saved(clockMs(), pageNumber)
  }

  /** Cancela cualquier temporizador activo al desmontar la pantalla. */
  fun cancelTimer() {
    debounceJob?.cancel()
  }

  private suspend fun flushPendingInternal() {
    mutex.withLock {
      while (pendingByPage.isNotEmpty()) {
        val lastPage = pendingByPage.keys.last()
        val batchCopy = pendingByPage.toMap()
        val snapshotToSave = activeSnapshot.toMap()
        val batchSignatures = batchCopy.mapValues { (_, list) -> computeLayersSignature(list) }
        val batchRevisions = batchCopy.keys.associateWith { p -> revisionByPage[p] ?: 0L }
        pendingByPage.clear()
        _pendingPageCount.value = 0
        _uiState.value = AutoSaveUiState.Saving(lastPage)

        val result = onPersist(snapshotToSave)
        result.fold(
          onSuccess = {
            // Solo confirma firmas de páginas que no hayan cambiado ni sido confirmadas en PDF durante el suspend
            batchSignatures.forEach { (p, sig) ->
              if ((revisionByPage[p] ?: 0L) == batchRevisions[p]) {
                lastSavedSignatures[p] = sig
              }
            }
            if (pendingByPage.isEmpty()) {
              _uiState.value = AutoSaveUiState.Saved(clockMs(), lastPage)
            }
          },
          onFailure = { err ->
            // Restaura únicamente páginas que no hayan recibido una revisión más reciente durante el fallo
            batchCopy.forEach { (p, layers) ->
              if (!pendingByPage.containsKey(p) && (revisionByPage[p] ?: 0L) == batchRevisions[p]) {
                pendingByPage[p] = layers
              }
            }
            _pendingPageCount.value = pendingByPage.size
            _uiState.value = AutoSaveUiState.Error(err.message ?: "Error al autoguardar.", lastPage)
            return@withLock
          },
        )
      }
    }
  }

  companion object {
    private val EMPTY_SIG = computeLayersSignature(emptyList())

    private fun updateField(digest: MessageDigest, value: String) {
      val bytes = value.toByteArray(Charsets.UTF_8)
      updateInt(digest, bytes.size)
      digest.update(bytes)
    }

    private fun updateInt(digest: MessageDigest, v: Int) {
      digest.update(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()))
    }

    private fun updateBytes(digest: MessageDigest, bytes: ByteArray) {
      updateInt(digest, bytes.size)
      digest.update(bytes)
    }

    /** Calcula una firma SHA-256 determinista con prefijo de longitud y contenido binario completo. */
    fun computeLayersSignature(layers: List<PageComposerLayer>): String {
      val digest = MessageDigest.getInstance("SHA-256")
      updateInt(digest, layers.size)
      layers.forEach { l ->
        updateField(digest, l.id)
        updateField(digest, "${l.xNorm}:${l.yNorm}:${l.widthNorm}:${l.heightNorm}")
        when (l) {
          is PageComposerLayer.TextBox -> {
            updateField(digest, "T")
            updateField(digest, l.text)
            updateField(digest, l.fontId)
            updateField(digest, l.familyClass)
            updateField(digest, "${l.fontSizePt}:${l.lineSpacingMult}:${l.charSpacingPt}:${l.wordSpacingPt}")
            updateField(digest, "${l.textRgb}:${l.coverBackground}:${l.coverRgb}:${l.isBold}:${l.isItalic}:${l.alignment.name}:${l.isErasePatch}")
            val origin = l.originBounds
            updateField(digest, if (origin == null) "" else "${origin.xNorm}:${origin.yNorm}:${origin.widthNorm}:${origin.heightNorm}")
            updateInt(digest, l.richSpans.size)
            l.richSpans.forEach { sp ->
              updateField(digest, "${sp.start}:${sp.end}:${sp.isBold}:${sp.isItalic}:${sp.textRgb}:${sp.fontScale}")
            }
          }
          is PageComposerLayer.HighlightBox -> {
            updateField(digest, "H")
            updateField(digest, "${l.colorRgb}:${l.alpha}")
          }
          is PageComposerLayer.ShapeBox -> {
            updateField(digest, "S")
            updateField(digest, "${l.kind.name}:${l.strokeRgb}:${l.strokeWidthPt}:${l.filled}:${l.fillAlpha}:${l.opacity}")
          }
          is PageComposerLayer.StampBox -> {
            updateField(digest, "ST")
            updateField(digest, l.label)
            updateField(digest, l.dateLabel.orEmpty())
            updateField(digest, l.fontId.orEmpty())
            updateField(digest, l.familyClass)
            updateField(digest, "${l.colorRgb}:${l.tilted}:${l.rotationDeg}")
          }
          is PageComposerLayer.ImageBox -> {
            updateField(digest, "I")
            updateBytes(digest, l.imageBytes)
            updateField(digest, "${l.keepAspectRatio}:${l.rotationDeg}")
          }
          is PageComposerLayer.SignatureBox -> {
            updateField(digest, "SG")
            updateBytes(digest, l.signaturePng)
            updateField(digest, l.dateLabel.orEmpty())
            updateField(digest, "${l.rotationDeg}")
          }
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }
  }
}
