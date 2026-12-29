@file:Suppress("MatchingDeclarationName")

package com.nextscan.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.nextscan.app.core.AppLanguagePreferences
import com.nextscan.app.domain.model.AppLanguageOption

/**
 * Diccionario reactivo bilingüe (Español por defecto / Inglés completo) provisto mediante
 * `CompositionLocal` para cambiar el idioma en tiempo real sin recrear ni destruir flujos activos.
 */
@Immutable
data class NextScanStrings(
  val isEnglish: Boolean,
  val tabDocuments: String,
  val tabScan: String,
  val tabEditor: String,
  val actionCreate: String,
  val settingsTitle: String,
  val settingsAppearanceSection: String,
  val settingsLanguageSection: String,
  val settingsLanguageTitle: String,
  val settingsOcrLanguagesTitle: String,
  val settingsOcrLanguagesSubtitle: String,
  val settingsFontsSection: String,
  val settingsAboutSection: String,
  val languagePickerTitle: String,
  val languageSystem: String,
  val languageSpanish: String,
  val languageEnglish: String,
  val ocrManagerTitle: String,
  val ocrManagerHint: String,
  val ocrImportButton: String,
  val ocrBundledBadge: String,
  val ocrActiveBadge: String,
  val batchSearchableSwitchTitle: String,
  val batchSearchableSwitchSubtitle: String,
  val toolMakeSearchableTitle: String,
  val toolMakeSearchableSubtitle: String,
  val toolRedactTitle: String,
  val toolRedactSubtitle: String,
  val toolProtectPdfTitle: String,
  val toolProtectPdfSubtitle: String,
  val unlockDialogTitle: String,
  val unlockDialogSubtitle: String,
  val unlockPasswordLabel: String,
  val unlockConfirmButton: String,
  val safeReadTitle: String,
  val safeReadSubtitle: String,
  val safeReadConfirmButton: String,
  val protectDialogTitle: String,
  val protectDialogWarning: String,
  val protectPasswordLabel: String,
  val protectConfirmLabel: String,
  val protectMismatchError: String,
  val protectTooShortError: String,
  val protectConfirmButton: String,
  val redactDialogTitle: String,
  val redactDialogWarning: String,
  val redactConfirmButton: String,
  val cancelButton: String,
  val closeLabel: String,
  val saveLabel: String,
  val pageSingular: String,
  val pagePlural: String,
  val searchPlaceholder: String,
  val biometricLockedTitle: String,
  val biometricLockedSubtitle: String,
  val biometricUnlockButton: String,
  val ocrDialogTitle: String,
  val ocrPagePrefix: String,
  val ocrCopyButton: String,
  val ocrShareButton: String,
  val ocrCopiedNotice: String,
  val zoneTop: String,
  val zoneCenter: String,
  val zoneBottom: String,
  val verticalPositionLabel: String,
  val stripHeightLabel: String,
  val actionEditPdf: String,
  val actionConvert: String,
  val actionRename: String,
  val actionMoveFolder: String,
  val actionCompress: String,
  val actionSaveCopy: String,
  val actionShare: String,
  val actionMoveToTrash: String,
  val themeSectionTitle: String,
  val dynamicColorTitle: String,
  val dynamicColorSubtitle: String,
  val switchToLightTheme: String,
  val switchToDarkTheme: String,
) {
  /** Selecciona al instante el texto en español o inglés según el idioma activo. */
  fun tr(es: String, en: String): String = if (isEnglish) en else es
}

/** Proveedor Compose del diccionario de cadenas activo. */
val LocalNextScanStrings = staticCompositionLocalOf { SpanishNextScanStrings }

/** Resuelve el diccionario adecuado para una opción de idioma dada. */
fun provideNextScanStrings(option: AppLanguageOption): NextScanStrings =
  if (AppLanguagePreferences.resolveIsEnglish(option)) EnglishNextScanStrings else SpanishNextScanStrings

/** Acceso rápido al diccionario bilingüe activo dentro de composables. */
@Composable
fun nextScanStrings(): NextScanStrings = LocalNextScanStrings.current

/** Atajo reactivo bilingüe directo para cualquier composable de la interfaz. */
@Composable
fun tr(es: String, en: String): String = LocalNextScanStrings.current.tr(es, en)
