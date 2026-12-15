package com.nexttools.app.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Suite oficial de pruebas Macrobenchmark para NextTools (estándar Android Jetpack Benchmark).
 *
 * Mide automáticamente tres categorías críticas de rendimiento en compilación `benchmarkRelease`:
 * 1. **Startup ([StartupTimingMetric]):** captura `timeToInitialDisplayMs` (TTID) y
 *    `timeToFullDisplayMs` (TTFD sincronizado con `ReportDrawnWhen` y `AndroidX Core SplashScreen`),
 *    comparando compilación sin perfil (`CompilationMode.None`) frente al Baseline Profile AOT.
 * 2. **Frame Timing ([FrameTimingMetric]):** captura `frameDurationCpuMs` (P50/P90/P95/P99) y
 *    `frameOverrunMs` validando la fluidez a 120 FPS en desplazamiento vertical con auto-ocultamiento
 *    de barras, navegación horizontal en `HorizontalPager` y apertura del Buscador Rápido.
 * 3. **Traza Diagnóstica de Cambio de Tema a 120 FPS ([TraceSectionMetric] + [FrameTimingMetric]):**
 *    mide el costo exacto por fotograma y las secciones Perfetto (`NextToolsThemeStateMutation`,
 *    `NextToolsThemeApply` y `NextToolsThemeTransitionFrame`) durante ciclos completos
 *    `Sistema -> Claro -> Oscuro -> Sistema` (presupuesto de fotograma <= 8.33 ms a 120 Hz).
 *
 * Ejecución en dispositivo conectado:
 * - Suite completa: `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest`
 * - Solo traza de tema 120 FPS: `./gradlew runThemeTransitionBenchmark`
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class NextToolsMacrobenchmarkTest {

  @get:Rule val benchmarkRule = MacrobenchmarkRule()

  @Test
  fun arranqueFrioSinBaselineProfile() =
    medirArranque(
      compilationMode = CompilationMode.None(),
      startupMode = StartupMode.COLD,
    )

  @Test
  fun arranqueFrioConBaselineProfile() =
    medirArranque(
      compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
      startupMode = StartupMode.COLD,
    )

  @Test
  fun arranqueCalienteConBaselineProfile() =
    medirArranque(
      compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
      startupMode = StartupMode.WARM,
    )

  @Test
  fun frameTimingScrollYAutoOcultamientoDock() {
    benchmarkRule.measureRepeated(
      packageName = PACKAGE_NAME,
      metrics = listOf(FrameTimingMetric()),
      compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
      iterations = FRAME_TIMING_ITERATIONS,
      startupMode = StartupMode.WARM,
      setupBlock = {
        pressHome()
        startActivityAndWait()
        esperarInterfazComposeLista()
      },
    ) {
      // Estresa el reciclaje LazyColumn y la animación graphicsLayer del dock inferior y TopAppBar
      val listaDesplazable = device.findObject(By.scrollable(true))
      if (listaDesplazable != null) {
        listaDesplazable.setGestureMargin(device.displayWidth / 5)
        repeat(2) {
          listaDesplazable.fling(Direction.DOWN)
          device.waitForIdle()
          listaDesplazable.fling(Direction.UP)
          device.waitForIdle()
        }
      }
    }
  }

  @Test
  fun frameTimingNavegacionHorizontalYSubPestanas() {
    benchmarkRule.measureRepeated(
      packageName = PACKAGE_NAME,
      metrics = listOf(FrameTimingMetric()),
      compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
      iterations = FRAME_TIMING_ITERATIONS,
      startupMode = StartupMode.WARM,
      setupBlock = {
        pressHome()
        startActivityAndWait()
        esperarInterfazComposeLista()
      },
    ) {
      // 1. Sub-pestañas de Mi Equipo (recomposiciones rápidas y reciclaje LazyColumn)
      listOf("Escudo", "Limpieza", "Ficha", "Salud").forEach { subTab ->
        device.findObject(By.text(subTab))?.click()
        device.waitForIdle()
      }

      // 2. Navegación en HorizontalPager entre las 4 pestañas principales del dock inferior
      listOf("Útiles", "Red", "Historial", "Equipo").forEach { tab ->
        device.findObject(By.text(tab))?.click()
        device.waitForIdle()
      }

      // 3. Apertura y cierre del Buscador Rápido (ModalBottomSheet)
      device.findObject(By.desc("Buscar herramienta"))?.click()
      device.wait(Until.hasObject(By.text("Buscar herramienta o utilidad")), INTERACTION_TIMEOUT_MS)
      device.pressBack()
      device.waitForIdle()
    }
  }

  /**
   * Objetivo diagnóstico Macrobenchmark a 120 FPS para transiciones de tema Material Design 3.
   * Captura tiempos exactos de renderizado de fotograma (`frameDurationCpuMs`, `frameOverrunMs`)
   * junto con las trazas Perfetto de mutación de estado, aplicación Compose y confirmación
   * extremo a extremo en Choreographer durante 2 ciclos completos (`Sistema -> Claro -> Oscuro`).
   */
  @OptIn(ExperimentalMetricApi::class)
  @Test
  fun frameTimingYTrazaDiagnosticaCambioTema120Fps() {
    benchmarkRule.measureRepeated(
      packageName = PACKAGE_NAME,
      metrics =
        listOf(
          FrameTimingMetric(),
          TraceSectionMetric(
            sectionName = TRACE_THEME_STATE_MUTATION,
            mode = TraceSectionMetric.Mode.Average,
          ),
          TraceSectionMetric(
            sectionName = TRACE_THEME_APPLY,
            mode = TraceSectionMetric.Mode.Average,
          ),
          TraceSectionMetric(
            sectionName = TRACE_THEME_TRANSITION_FRAME,
            mode = TraceSectionMetric.Mode.Average,
          ),
        ),
      compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
      iterations = THEME_TRANSITION_ITERATIONS,
      startupMode = StartupMode.WARM,
      setupBlock = {
        pressHome()
        startActivityAndWait()
        esperarInterfazComposeLista()
      },
    ) {
      val initialToggle = localizarBotonCambioTema()
      assertNotNull(
        "No se encontró el botón de cambio de tema ('$THEME_TOGGLE_TEST_TAG') en la barra superior.",
        initialToggle,
      )

      // 6 transiciones consecutivas = 2 ciclos completos Sistema -> Claro -> Oscuro -> Sistema
      repeat(THEME_TRANSITIONS_PER_ITERATION) {
        val toggleButton = localizarBotonCambioTema()
        assertNotNull(
          "El botón de cambio de tema dejó de estar disponible durante la secuencia de 120 FPS.",
          toggleButton,
        )
        toggleButton!!.click()
        device.waitForIdle()
      }
    }
  }

  private fun MacrobenchmarkScope.localizarBotonCambioTema() =
    device.findObject(By.res(THEME_TOGGLE_TEST_TAG))
      ?: device.findObject(By.descContains("Cambiar tema"))

  private fun medirArranque(
    compilationMode: CompilationMode,
    startupMode: StartupMode,
  ) {
    benchmarkRule.measureRepeated(
      packageName = PACKAGE_NAME,
      metrics = listOf(StartupTimingMetric()),
      compilationMode = compilationMode,
      iterations = STARTUP_ITERATIONS,
      startupMode = startupMode,
    ) {
      pressHome()
      startActivityAndWait()
      esperarInterfazComposeLista()
    }
  }

  private fun MacrobenchmarkScope.esperarInterfazComposeLista() {
    val tituloVisible = device.wait(Until.hasObject(By.text("NextTools")), STARTUP_TIMEOUT_MS)
    val contenidoVisible = device.wait(Until.hasObject(By.text("Salud")), STARTUP_TIMEOUT_MS)
    assertTrue(
      "La transición desde SplashScreen hacia Jetpack Compose no completó dentro de ${STARTUP_TIMEOUT_MS}ms",
      tituloVisible && contenidoVisible,
    )
  }

  private companion object {
    const val PACKAGE_NAME = "com.nexttools.app"
    const val STARTUP_ITERATIONS = 5
    const val FRAME_TIMING_ITERATIONS = 5
    const val THEME_TRANSITION_ITERATIONS = 6
    const val THEME_TRANSITIONS_PER_ITERATION = 6
    const val STARTUP_TIMEOUT_MS = 5_000L
    const val INTERACTION_TIMEOUT_MS = 2_500L
    const val THEME_TOGGLE_TEST_TAG = "nexttools_theme_toggle"
    const val TRACE_THEME_STATE_MUTATION = "NextToolsThemeStateMutation"
    const val TRACE_THEME_APPLY = "NextToolsThemeApply"
    const val TRACE_THEME_TRANSITION_FRAME = "NextToolsThemeTransitionFrame"
  }
}
