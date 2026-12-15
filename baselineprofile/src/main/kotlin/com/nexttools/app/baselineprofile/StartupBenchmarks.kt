package com.nexttools.app.baselineprofile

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
 * Macrobenchmarks reproducibles para medir el impacto real del Baseline Profile en:
 * - Tiempo de arranque en frío ([StartupTimingMetric]).
 * - Estabilidad de fotogramas a 120 FPS en desplazamiento y cambio de pestañas ([FrameTimingMetric]).
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class StartupBenchmarks {

  @get:Rule val benchmarkRule = MacrobenchmarkRule()

  @Test
  fun arranqueEnFrioSinCompilacionAot() = medirArranque(CompilationMode.None())

  @Test
  fun arranqueEnFrioConBaselineProfile() =
    medirArranque(CompilationMode.Partial(BaselineProfileMode.Require))

  @Test
  fun fluidezAnimacionesYScrollConBaselineProfile() {
    benchmarkRule.measureRepeated(
      packageName = PACKAGE_NAME,
      metrics = listOf(FrameTimingMetric()),
      compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
      iterations = 5,
      startupMode = StartupMode.WARM,
      setupBlock = {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("NextTools")), TIMEOUT_MS)
      },
    ) {
      device.findObject(By.scrollable(true))?.apply {
        setGestureMargin(device.displayWidth / 5)
        fling(Direction.DOWN)
        device.waitForIdle()
        fling(Direction.UP)
        device.waitForIdle()
      }
      listOf("Herramientas", "Internet", "Historial", "Mi Equipo").forEach { tab ->
        device.findObject(By.text(tab))?.click()
        device.waitForIdle()
      }
    }
  }

  private fun medirArranque(compilationMode: CompilationMode) {
    benchmarkRule.measureRepeated(
      packageName = PACKAGE_NAME,
      metrics = listOf(StartupTimingMetric()),
      compilationMode = compilationMode,
      iterations = 5,
      startupMode = StartupMode.COLD,
    ) {
      pressHome()
      startActivityAndWait()
      device.wait(Until.hasObject(By.text("NextTools")), TIMEOUT_MS)
    }
  }

  private companion object {
    const val PACKAGE_NAME = "com.nexttools.app"
    const val TIMEOUT_MS = 5_000L
  }
}
