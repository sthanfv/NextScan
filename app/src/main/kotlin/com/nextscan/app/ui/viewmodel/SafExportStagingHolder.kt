package com.nextscan.app.ui.viewmodel

import com.nextscan.app.data.export.ExportConversionFormat
import com.nextscan.app.domain.model.PdfDocumentEntry

/**
 * Almacén de estado transitorio ligado al ciclo de vida del [NextScanViewModel] para operaciones
 * SAF externas (exportar PDF, cifrar con contraseña AES-128, convertir o insertar imagen).
 * Sobrevive rotaciones y recomposiciones mientras el selector del sistema está abierto, y borra
 * explícitamente la contraseña en `CharArray` al consumir, cancelar o destruir el ViewModel.
 */
class SafExportStagingHolder {

  private val lock = Any()
  private var protectPayload: Pair<PdfDocumentEntry, CharArray>? = null
  private var exportDocument: PdfDocumentEntry? = null
  private var conversionSpec: Pair<PdfDocumentEntry, ExportConversionFormat>? = null
  private var editorImageSpec: Pair<Float, Boolean> = 0.94f to true

  fun stageProtectPayload(doc: PdfDocumentEntry, passwordChars: CharArray) {
    synchronized(lock) {
      protectPayload?.second?.fill('\u0000')
      protectPayload = doc to passwordChars
    }
  }

  fun consumeProtectPayload(): Pair<PdfDocumentEntry, CharArray>? =
    synchronized(lock) {
      val current = protectPayload
      protectPayload = null
      current
    }

  fun clearProtectPayload() {
    synchronized(lock) {
      protectPayload?.second?.fill('\u0000')
      protectPayload = null
    }
  }

  fun stageExportDocument(doc: PdfDocumentEntry) {
    synchronized(lock) { exportDocument = doc }
  }

  fun consumeExportDocument(): PdfDocumentEntry? =
    synchronized(lock) {
      val current = exportDocument
      exportDocument = null
      current
    }

  fun clearExportDocument() {
    synchronized(lock) { exportDocument = null }
  }

  fun stageConversion(doc: PdfDocumentEntry, format: ExportConversionFormat) {
    synchronized(lock) { conversionSpec = doc to format }
  }

  fun consumeConversion(): Pair<PdfDocumentEntry, ExportConversionFormat>? =
    synchronized(lock) {
      val current = conversionSpec
      conversionSpec = null
      current
    }

  fun clearConversion() {
    synchronized(lock) { conversionSpec = null }
  }

  fun stageEditorImageSpec(scale: Float, keepOriginal: Boolean) {
    synchronized(lock) { editorImageSpec = scale to keepOriginal }
  }

  fun currentEditorImageSpec(): Pair<Float, Boolean> =
    synchronized(lock) { editorImageSpec }

  /** Limpia cualquier estado pendiente y sobrescribe contraseñas en memoria RAM con ceros. */
  fun clearAll() {
    synchronized(lock) {
      protectPayload?.second?.fill('\u0000')
      protectPayload = null
      exportDocument = null
      conversionSpec = null
    }
  }
}
