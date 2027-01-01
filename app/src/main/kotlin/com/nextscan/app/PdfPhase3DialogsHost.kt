package com.nextscan.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nextscan.app.ui.components.PdfAcroFormDialog
import com.nextscan.app.ui.components.PdfReviewToolsDialog
import com.nextscan.app.ui.components.StampStudioDialog
import com.nextscan.app.ui.viewmodel.PdfPhase3Controller

/**
 * Hospeda los diálogos de la **Fase 3** (anotaciones y dibujo libre, formularios `AcroForm` +
 * datos frecuentes, y Estudio de Sellos y Firmas Limpias) fuera de `NextScanRootScreen`.
 */
@Composable
internal fun PdfPhase3DialogsHost(controller: PdfPhase3Controller?) {
  val phase3 = controller ?: return
  val context = LocalContext.current
  LaunchedEffect(phase3) { phase3.attachContext(context) }

  val st = phase3.state.collectAsStateWithLifecycle().value
  val doc = st.activeDocument ?: return

  if (st.showReviewDialog) {
    PdfReviewToolsDialog(
      document = doc,
      onApply = { spec -> phase3.applyReviewAnnotation(doc, spec) },
      onDismiss = phase3::dismissReview,
    )
  }

  if (st.showAcroFormDialog) {
    PdfAcroFormDialog(
      document = doc,
      isLoading = st.isLoadingForm,
      fields = st.formFields,
      frequentProfile = st.frequentProfile,
      onSaveProfile = phase3::saveFrequentProfile,
      onSaveForm = { updates -> phase3.saveFilledForm(doc, updates) },
      onDismiss = phase3::dismissAcroForm,
    )
  }

  if (st.showStampStudioDialog) {
    StampStudioDialog(
      document = doc,
      savedStamps = st.savedStamps,
      onSaveStamp = phase3::saveStampAsset,
      onDeleteStamp = phase3::deleteStampAsset,
      onStampOntoPdf = { stamp, page1 -> phase3.stampAssetOntoDocument(doc, stamp, page1) },
      onDismiss = phase3::dismissStampStudio,
    )
  }
}
