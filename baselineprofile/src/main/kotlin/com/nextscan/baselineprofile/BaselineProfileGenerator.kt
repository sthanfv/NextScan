package com.nextscan.baselineprofile

import android.graphics.Point
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generador de Baseline Profile ART para NextScan.
 *
 * Cubre los recorridos críticos de usuario (CUJ):
 * 1. Arranque en frío y primer fotograma de la Biblioteca de Documentos.
 * 2. Cambio de filtros de biblioteca y desplazamiento vertical en Compose.
 * 3. Apertura y cierre de la hoja de creación de documentos.
 *
 * Para regenerar el perfil en un dispositivo físico o emulador API 33+:
 * `./gradlew :app:generateBaselineProfile`
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

  @get:Rule
  val baselineProfileRule = BaselineProfileRule()

  @Test
  fun generateStartupAndLibraryProfile() {
    baselineProfileRule.collect(
      packageName = TARGET_PACKAGE,
      includeInStartupProfile = true,
    ) {
      pressHome()
      startActivityAndWait()

      // Espera la aparición de la cabecera de Biblioteca o del botón principal de creación.
      device.wait(Until.hasObject(By.res(CREATE_MENU_TAG)), WAIT_TIMEOUT_MS)

      // Recorre los filtros principales si están visibles en el primer fotograma.
      device.findObject(By.res(RECENT_FILTER_TAG))?.click()
      device.waitForIdle()
      device.findObject(By.res(ALL_FILTER_TAG))?.click()
      device.waitForIdle()

      // Desplaza la lista o cuadrícula vertical de Compose para calentar las rutas de renderizado.
      val listArea = device.findObject(By.scrollable(true))
      if (listArea != null) {
        listArea.setGestureMargin(device.displayWidth / GESTURE_MARGIN_DIVISOR)
        listArea.fling(Direction.DOWN)
        device.waitForIdle()
        listArea.fling(Direction.UP)
        device.waitForIdle()
      } else {
        val centerX = device.displayWidth / 2
        val startY = (device.displayHeight * SWIPE_START_RATIO).toInt()
        val endY = (device.displayHeight * SWIPE_END_RATIO).toInt()
        device.swipe(arrayOf(Point(centerX, startY), Point(centerX, endY)), SWIPE_STEPS)
        device.waitForIdle()
      }

      // Abre la hoja inferior de creación para precompilar transiciones y Material 3.
      device.findObject(By.res(CREATE_MENU_TAG))?.click()
      device.wait(Until.hasObject(By.res(CREATE_SHEET_TAG)), SHORT_WAIT_TIMEOUT_MS)
      device.pressBack()
      device.waitForIdle()
    }
  }

  private companion object {
    const val TARGET_PACKAGE = "com.nextscan.app"
    const val CREATE_MENU_TAG = "btn_crear_menu"
    const val CREATE_SHEET_TAG = "sheet_menu_crear"
    const val RECENT_FILTER_TAG = "chip_filtro_recientes"
    const val ALL_FILTER_TAG = "chip_carpeta_todos"
    const val WAIT_TIMEOUT_MS = 10_000L
    const val SHORT_WAIT_TIMEOUT_MS = 3_000L
    const val GESTURE_MARGIN_DIVISOR = 5
    const val SWIPE_START_RATIO = 0.75
    const val SWIPE_END_RATIO = 0.25
    const val SWIPE_STEPS = 12
  }
}
