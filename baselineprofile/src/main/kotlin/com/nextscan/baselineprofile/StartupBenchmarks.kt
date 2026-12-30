package com.nextscan.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Benchmarks de arranque en frío y fluidez de desplazamiento para comparar NextScan
 * sin perfil AOT frente al uso obligatorio del Baseline Profile generado.
 *
 * Requiere un dispositivo físico Android (idealmente no depurable) o emulador compatible:
 * `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest`
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class StartupBenchmarks {

  @get:Rule
  val benchmarkRule = MacrobenchmarkRule()

  @Test
  fun startupCompilationNone() = measureStartup(CompilationMode.None())

  @Test
  fun startupCompilationBaselineProfiles() =
    measureStartup(CompilationMode.Partial(BaselineProfileMode.Require))

  @Test
  fun scrollLibraryCompilationBaselineProfiles() =
    benchmarkRule.measureRepeated(
      packageName = TARGET_PACKAGE,
      metrics = listOf(FrameTimingMetric()),
      compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
      iterations = ITERATIONS,
      startupMode = StartupMode.WARM,
      setupBlock = {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.res(CREATE_MENU_TAG)), WAIT_TIMEOUT_MS)
      },
    ) {
      val scrollable = device.findObject(By.scrollable(true))
      if (scrollable != null) {
        scrollable.setGestureMargin(device.displayWidth / GESTURE_MARGIN_DIVISOR)
        scrollable.fling(Direction.DOWN)
        device.waitForIdle()
        scrollable.fling(Direction.UP)
        device.waitForIdle()
      }
    }

  private fun measureStartup(compilationMode: CompilationMode) {
    benchmarkRule.measureRepeated(
      packageName = TARGET_PACKAGE,
      metrics = listOf(StartupTimingMetric()),
      compilationMode = compilationMode,
      iterations = ITERATIONS,
      startupMode = StartupMode.COLD,
      setupBlock = {
        pressHome()
      },
    ) {
      startActivityAndWait()
      device.wait(Until.hasObject(By.res(CREATE_MENU_TAG)), WAIT_TIMEOUT_MS)
    }
  }

  private companion object {
    const val TARGET_PACKAGE = "com.nextscan.app"
    const val CREATE_MENU_TAG = "btn_crear_menu"
    const val ITERATIONS = 5
    const val WAIT_TIMEOUT_MS = 10_000L
    const val GESTURE_MARGIN_DIVISOR = 5
  }
}
