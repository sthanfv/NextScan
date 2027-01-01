package com.nextscan.app

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nextscan.app.domain.model.PdfDocumentEntry
import com.nextscan.app.ui.components.PdfAdvancedToolsSheet
import com.nextscan.app.ui.components.PdfCompareDialog
import com.nextscan.app.ui.viewmodel.PdfPhase2ToolkitController

/**
 * Hospeda la hoja **Arsenal PDF Avanzado** y el diálogo **Comparar 2 PDFs** de la Fase 2
 * fuera de `NextScanRootScreen` para mantener el árbol principal limpio y modular (`≤ 400` líneas).
 */
@Composable
internal fun PdfPhase2DialogsHost(
  controller: PdfPhase2ToolkitController?,
  allDocuments: List<PdfDocumentEntry>,
) {
  val toolkit = controller ?: return
  val st = toolkit.state.collectAsStateWithLifecycle().value
  val doc = st.activeDocument ?: return

  if (st.showToolkitSheet) {
    PdfAdvancedToolsSheet(
      document = doc,
      onDismiss = toolkit::dismissToolkit,
      onOpenCompare = { toolkit.openCompare(doc) },
      onFlattenPdf = { toolkit.flattenDocument(doc) },
      onSplitByMaxSizeMb = { mb -> toolkit.splitByMaxSizeMb(doc, mb) },
      onSplitEveryNPages = { n -> toolkit.splitEveryNPages(doc, n) },
      onSplitOddEven = { toolkit.splitOddEven(doc) },
      onNormalizeSize = { sz -> toolkit.normalizePageSize(doc, sz) },
      onImpose = { mode, sz -> toolkit.imposeDocument(doc, mode, sz) },
      onConvertGrayscale = { toolkit.convertToGrayscale(doc) },
      onRepairPdf = { toolkit.repairDocument(doc) },
      onOpenReviewTools = { toolkit.phase3.openReview(doc) },
      onOpenAcroForm = { toolkit.phase3.openAcroForm(doc) },
      onOpenStampStudio = { toolkit.phase3.openStampStudio(doc) },
      onExtractAllImages = { toolkit.phase3.extractAllImages(doc) },
    )
  }

  if (st.showCompareDialog) {
    PdfCompareDialog(
      baseDocument = doc,
      candidates = allDocuments,
      isComparing = st.isComparing,
      report = st.comparisonReport,
      errorMessage = st.comparisonError,
      onSelectTarget = { target -> toolkit.runComparison(doc, target) },
      onDismiss = toolkit::dismissCompare,
    )
  }

  PdfPhase3DialogsHost(controller = toolkit.phase3)
}
