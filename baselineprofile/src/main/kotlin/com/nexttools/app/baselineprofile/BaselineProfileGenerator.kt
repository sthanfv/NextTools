package com.nexttools.app.baselineprofile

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
 * Generador oficial de Baseline Profiles y Startup Profiles de NextTools.
 *
 * Recorre el arranque en frío y las rutas críticas de interacción (cambio de pestañas en HorizontalPager,
 * cambio de sub-pestañas, desplazamiento vertical con ocultamiento de barra a 120 FPS y buscador rápido)
 * para compilar AOT dichos métodos en tiempo de instalación.
 *
 * Ejecución en dispositivo conectado o emulador:
 * `./gradlew :app:generateReleaseBaselineProfile`
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

  @get:Rule val baselineProfileRule = BaselineProfileRule()

  @Test
  fun generarPerfilBaseYArranqueNextTools() {
    baselineProfileRule.collect(
      packageName = PACKAGE_NAME,
      includeInStartupProfile = true,
    ) {
      // 1. Arranque en frío, salida del SplashScreen y primer cuadro interactivo de Jetpack Compose
      pressHome()
      startActivityAndWait()
      device.wait(Until.hasObject(By.text("NextTools")), TIMEOUT_MS)
      device.wait(Until.hasObject(By.text("Salud")), TIMEOUT_MS)

      // 2. Desplazamiento vertical a 120 FPS en Mi Equipo (activa auto-ocultamiento de barra y LazyColumn)
      device.findObject(By.scrollable(true))?.apply {
        setGestureMargin(device.displayWidth / 5)
        fling(Direction.DOWN)
        device.waitForIdle()
        fling(Direction.UP)
        device.waitForIdle()
      }

      // 3. Recorrido por sub-pestañas de Mi Equipo (Escudo, Limpieza, Ficha y regreso a Salud)
      listOf("Escudo", "Limpieza", "Ficha", "Salud").forEach { subTab ->
        device.findObject(By.text(subTab))?.click()
        device.waitForIdle()
      }

      // 4. Navegación horizontal entre las 4 pestañas principales del dock inferior
      listOf("Herramientas", "Internet", "Historial", "Mi Equipo").forEach { tab ->
        device.findObject(By.text(tab))?.click()
        device.waitForIdle()
      }

      // 5. Apertura del buscador rápido superior y filtrado instantáneo
      device.findObject(By.desc("Buscar herramienta"))?.click()
      device.waitForIdle()
      device.pressBack()
      device.waitForIdle()
    }
  }

  private companion object {
    const val PACKAGE_NAME = "com.nexttools.app"
    const val TIMEOUT_MS = 5_000L
  }
}
